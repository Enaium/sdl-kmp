import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.gradle.internal.os.OperatingSystem

plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

fun resolveCmakeExecutable(): String {
    val exeName = if (OperatingSystem.current().isWindows) "cmake.exe" else "cmake"
    System.getenv("PATH")?.split(File.pathSeparator).orEmpty().forEach { dir ->
        val candidate = File(dir, exeName)
        if (candidate.isFile && candidate.canExecute()) return candidate.absolutePath
    }
    val extraPaths = listOf("/opt/homebrew/bin", "/usr/local/bin", "/usr/bin", "/opt/local/bin")
    extraPaths.forEach { dir ->
        val candidate = File(dir, exeName)
        if (candidate.isFile && candidate.canExecute()) return candidate.absolutePath
    }
    return exeName
}

val cmakeExecutable: String by lazy { resolveCmakeExecutable() }
val hostOs = OperatingSystem.current()

// The demo C code is compiled per native target into a static library and
// embedded into the cinterop klib, mirroring how sdl-kmp embeds libSDL3.a.
// Apple targets build on macOS; linuxX64 on Linux hosts; mingwX64 is
// cross-compiled with the x86_64-w64-mingw32 toolchain (Linux, or macOS with
// Homebrew mingw-w64).
fun hasMingwCrossToolchain(): Boolean {
    val name = "x86_64-w64-mingw32-gcc"
    return System.getenv("PATH")?.split(File.pathSeparator).orEmpty().any { dir ->
        val f = File(dir, name)
        f.isFile && f.canExecute()
    }
}

fun canBuildNativeTarget(targetName: String): Boolean {
    return when {
        hostOs.isMacOsX && targetName == "macosArm64" -> true
        hostOs.isLinux && targetName == "linuxX64" -> true
        // Homebrew's mingw-w64 provides the same cross toolchain on macOS.
        (hostOs.isLinux || hostOs.isMacOsX) && targetName == "mingwX64" && hasMingwCrossToolchain() -> true
        else -> false
    }
}

kotlin {
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
    }

    macosArm64 {
        binaries.executable()
    }

    linuxX64 {
        binaries.executable()
    }

    mingwX64 {
        binaries.executable()
    }

    sourceSets {
        val nativeMain = create("nativeMain") {
            dependsOn(getByName("commonMain"))
        }
        macosArm64Main {
            dependsOn(nativeMain)
        }
        linuxX64Main {
            dependsOn(nativeMain)
        }
        mingwX64Main {
            dependsOn(nativeMain)
        }
    }

    // cinterop bindings for the Vulkan demo C helper. The static library is
    // built by the CMake tasks registered below and embedded into the
    // produced klib, so final binaries link the demo code.
    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget> {
        val targetName = this.name
        compilations.getByName("main") {
            cinterops.create("vulkan") {
                defFile(project.file("src/nativeMain/cinterop/vulkan.def"))
                includeDirs(
                    project.file("src/nativeMain/cinterop"),
                    rootProject.file("SDL/include"),
                )
                if (canBuildNativeTarget(targetName)) {
                    extraOpts(
                        "-libraryPath", layout.buildDirectory.dir("native/$targetName").get().asFile.absolutePath,
                        "-staticLibrary", "libsdl_kmp_vulkan.a",
                    )
                }
            }
        }
    }

    sourceSets {
        jvm {
            mainRun {
                mainClass = "cn.enaium.sdl.example.vulkan.Main_jvmKt"
            }
        }

        commonMain {
            dependencies {
                implementation(project(":sdl-kmp"))
            }
        }

        jvmMain {
            dependencies {
                val lwjglVersion = libs.versions.lwjgl.get()
                implementation("org.lwjgl:lwjgl-vulkan:$lwjglVersion")
                // LWJGL core natives (the extension modules' loaders need the
                // shared core library, which sdl-kmp no longer pulls in).
                implementation("org.lwjgl:lwjgl:$lwjglVersion")
                listOf("linux", "macos", "macos-arm64", "windows").forEach { classifier ->
                    runtimeOnly("org.lwjgl:lwjgl:$lwjglVersion") {
                        artifact { this.classifier = "natives-$classifier" }
                    }
                }
                // LWJGL only ships macOS natives for Vulkan (Linux/Windows use
                // the system Vulkan driver), while OpenGL ships all platforms.
                listOf("macos", "macos-arm64").forEach { classifier ->
                    runtimeOnly("org.lwjgl:lwjgl-vulkan:$lwjglVersion") {
                        artifact { this.classifier = "natives-$classifier" }
                    }
                }
            }
        }
    }
}

tasks.withType(JavaExec::class.java).configureEach {
    if (OperatingSystem.current().isMacOsX && name == "jvmRun") {
        jvmArgs("--enable-native-access=ALL-UNNAMED", "-XstartOnFirstThread")
    }
}

// ==================== Native: build the demo static library per target ====================
val nativeDir = projectDir.resolve("native")
val sdlDir = rootProject.file("SDL")

fun registerNativeBuildTasks(targetName: String, cmakeFlags: List<String> = emptyList()) {
    val outputDir = layout.buildDirectory.dir("native/$targetName").get().asFile
    val cmakeBuildDir = layout.buildDirectory.dir("cmake-vulkan-$targetName").get().asFile

    val commonFlags = listOf(
        cmakeExecutable, nativeDir.absolutePath,
        "-DCMAKE_BUILD_TYPE=Release",
        "-DSDL_SOURCE_DIR=${sdlDir.absolutePath}",
        "-DSDL3_KMP_OUTPUT_DIR=${outputDir.absolutePath}",
    )

    val configureTask = tasks.register<Exec>("configureVulkan_$targetName") {
        onlyIf { canBuildNativeTarget(targetName) }
        doFirst {
            cmakeBuildDir.mkdirs()
            outputDir.mkdirs()
        }
        workingDir = cmakeBuildDir
        commandLine(commonFlags + cmakeFlags)
    }

    val buildTask = tasks.register<Exec>("buildVulkan_$targetName") {
        onlyIf { canBuildNativeTarget(targetName) }
        dependsOn(configureTask)
        workingDir = cmakeBuildDir
        commandLine(cmakeExecutable, "--build", ".", "--config", "Release")
    }

    if (canBuildNativeTarget(targetName)) {
        tasks.matching {
            it.name.startsWith("cinteropVulkan") &&
                it.name.endsWith(targetName.replaceFirstChar { c -> c.uppercase() })
        }.configureEach {
            dependsOn(buildTask)
            inputs.file(outputDir.resolve("libsdl_kmp_vulkan.a"))
        }
    }
}

if (hostOs.isMacOsX) {
    registerNativeBuildTasks(
        "macosArm64",
        listOf(
            "-DCMAKE_OSX_ARCHITECTURES=arm64",
            "-DCMAKE_SYSTEM_PROCESSOR=arm64",
            "-DCMAKE_OSX_DEPLOYMENT_TARGET=12.0",
        ),
    )
    // Cross-compile the MinGW static library with Homebrew's
    // x86_64-w64-mingw32 toolchain (canBuildNativeTarget gates on it).
    registerNativeBuildTasks(
        "mingwX64",
        listOf(
            "-DCMAKE_SYSTEM_NAME=Windows",
            "-DCMAKE_SYSTEM_PROCESSOR=x86_64",
            "-DCMAKE_C_COMPILER=x86_64-w64-mingw32-gcc",
            "-DCMAKE_CXX_COMPILER=x86_64-w64-mingw32-g++",
        ),
    )
} else if (hostOs.isLinux) {
    registerNativeBuildTasks("linuxX64")
    // Cross-compile the MinGW static library with the
    // x86_64-w64-mingw32 toolchain (canBuildNativeTarget gates on it).
    registerNativeBuildTasks(
        "mingwX64",
        listOf(
            "-DCMAKE_SYSTEM_NAME=Windows",
            "-DCMAKE_SYSTEM_PROCESSOR=x86_64",
            "-DCMAKE_C_COMPILER=x86_64-w64-mingw32-gcc",
            "-DCMAKE_CXX_COMPILER=x86_64-w64-mingw32-g++",
        ),
    )
}
