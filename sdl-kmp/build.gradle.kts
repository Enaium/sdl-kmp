import org.gradle.internal.os.OperatingSystem
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.maven.publish)
}

group = rootProject.group
version = rootProject.version

val sdlDir = rootProject.projectDir.resolve("SDL")

val hostOs = OperatingSystem.current()
val hostArch = System.getProperty("os.arch").lowercase()

// Apple targets build on macOS via Xcode; linuxX64 is built on Linux hosts;
// linuxArm64 is built on Linux aarch64 hosts or cross-compiled from x86_64
// with the aarch64-linux-gnu toolchain; mingwX64 is cross-compiled on Linux
// hosts, or macOS hosts with Homebrew's mingw-w64, using the
// x86_64-w64-mingw32 toolchain (Windows hosts default to MSVC, whose archives
// are incompatible with Kotlin/Native's MinGW linker).
fun hasMingwCrossToolchain(): Boolean {
    val name = "x86_64-w64-mingw32-gcc"
    return System.getenv("PATH")?.split(File.pathSeparator).orEmpty().any { dir ->
        val f = File(dir, name)
        f.isFile && f.canExecute()
    }
}

fun hasAarch64CrossToolchain(): Boolean {
    val name = "aarch64-linux-gnu-gcc"
    return System.getenv("PATH")?.split(File.pathSeparator).orEmpty().any { dir ->
        val f = File(dir, name)
        f.isFile && f.canExecute()
    }
}

// Reads sdk.dir from local.properties (the standard place Gradle's Android
// plugins put the SDK path, e.g. /Users/<user>/Library/Android/sdk).
fun localSdkDir(): String? {
    val f = rootProject.file("local.properties")
    if (!f.isFile) return null
    return f.readLines()
        .firstOrNull { it.trimStart().startsWith("sdk.dir=") }
        ?.substringAfter('=')
        ?.trim()
}

// Locates an installed Android NDK, preferring the highest version under
// $ANDROID_HOME (or $ANDROID_SDK_ROOT, or local.properties' sdk.dir, or
// ~/Android/Sdk). androidNative targets cross-compile the SDL3 static library
// with this toolchain.
fun androidNdkPath(): String? {
    val home = System.getenv("ANDROID_HOME")
        ?: System.getenv("ANDROID_SDK_ROOT")
        ?: localSdkDir()
        ?: System.getProperty("user.home") + "/Android/Sdk"
    val ndkDir = File(home, "ndk")
    if (!ndkDir.isDirectory) return null
    return ndkDir.listFiles()
        ?.filter { it.isDirectory && it.name.matches(Regex("\\d+\\.\\d+\\.\\d+.*")) }
        ?.sortedBy { it.name }
        ?.lastOrNull()
        ?.absolutePath
}

fun canBuildNativeTarget(targetName: String): Boolean {
    return when {
        hostOs.isMacOsX && (
                targetName.startsWith("macos") ||
                        targetName.startsWith("ios") ||
                        targetName.startsWith("tvos")
                ) -> true

        hostOs.isLinux && targetName == "linuxX64" -> true
        hostOs.isLinux && targetName == "linuxArm64" &&
                (hostArch == "aarch64" || hostArch == "arm64" || hasAarch64CrossToolchain()) -> true
        hostOs.isLinux && targetName == "mingwX64" && hasMingwCrossToolchain() -> true
        // Homebrew's mingw-w64 gives macOS the same cross toolchain; the
        // Kotlin/Native compiler ships the matching MinGW sysroot
        // (msys2-mingw-w64) for the target, so the link works on macOS too.
        hostOs.isMacOsX && targetName == "mingwX64" && hasMingwCrossToolchain() -> true
        targetName.startsWith("androidNative") && androidNdkPath() != null -> true
        else -> false
    }
}

fun resolveCmakeExecutable(): String {
    val exeName = if (OperatingSystem.current().isWindows) "cmake.exe" else "cmake"

    System.getenv("PATH")?.split(File.pathSeparator).orEmpty().forEach { dir ->
        val candidate = File(dir, exeName)
        if (candidate.isFile && candidate.canExecute()) return candidate.absolutePath
    }

    val extraPaths = listOf(
        "/opt/homebrew/bin",
        "/usr/local/bin",
        "/usr/bin",
        "/opt/local/bin",
    )
    extraPaths.forEach { dir ->
        val candidate = File(dir, exeName)
        if (candidate.isFile && candidate.canExecute()) return candidate.absolutePath
    }

    return exeName
}

val cmakeExecutable: String by lazy { resolveCmakeExecutable() }

// Minimum deployment targets. These match Kotlin/Native 2.4 defaults
// (macos 12.0, ios/tvos 15.0) so the SDL3 static library objects never
// exceed the final binary's minimum version.
val appleDeploymentTargets = mapOf(
    "macos" to "12.0",
    "ios" to "15.0",
    "tvos" to "15.0",
)

fun deploymentTargetFor(targetName: String): String {
    val prefix = listOf("macos", "ios", "tvos").first { targetName.startsWith(it) }
    return appleDeploymentTargets.getValue(prefix)
}

kotlin {
    // ==================== JVM ====================
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
        testRuns["test"].executionTask.configure {
            useJUnitPlatform()
        }
    }

    // ==================== Android (JVM) ====================
    // The Android target shares the JVM implementation: androidMain reuses
    // src/jvmMain (JNI bridge via libsdl_jni.so) and depends on the
    // sdl-kmp-android-jvm AAR, which bundles SDL's own android-project Java
    // layer (org.libsdl.app.SDLActivity & co) plus the per-ABI native
    // libraries. Consumers therefore get everything from `sdl-kmp` alone.
    android {
        namespace = "cn.enaium.sdl"
        compileSdk = 36
        minSdk = 24

        compilations.configureEach {
            compileTaskProvider.configure {
                compilerOptions {
                    jvmTarget.set(JvmTarget.JVM_21)
                }
            }
        }
    }

    // ==================== Native ====================
    macosArm64()
    macosX64()

    linuxX64()
    linuxArm64()
    androidNativeArm64()
    androidNativeArm32()
    androidNativeX64()
    androidNativeX86()

    mingwX64()

    wasmJs()

    iosArm64()
    iosX64()
    iosSimulatorArm64()

    tvosArm64()
    tvosSimulatorArm64()

    // ==================== cinterop for all native targets ====================
    targets.withType<KotlinNativeTarget> {
        val targetName = this.name
        val canBuild = canBuildNativeTarget(targetName)

        compilations.getByName("main") {
            cinterops {
                create("sdl") {
                    defFile(project.file("src/nativeInterop/cinterop/sdl.def"))
                    includeDirs(
                        project.file("src/nativeInterop/cinterop"),
                        rootProject.file("SDL/include"),
                    )
                    // crc32 intrinsics from the MinGW sysroot's <intrin.h>
                    // (and SDL headers) require SSE4.2 on x86_64.
                    if (targetName.endsWith("X64")) {
                        compilerOpts("-msse4.2")
                    }
                    if (canBuild) {
                        // Embed the per-target static library into the produced
                        // cinterop klib. Targets that can't be built on this host
                        // still get bindings (for klib publishing); the static
                        // library is built and embedded when building on the
                        // matching host.
                        val outputDir = layout.buildDirectory.dir("native/$targetName").get().asFile
                        extraOpts(
                            "-libraryPath", outputDir.absolutePath,
                            "-staticLibrary", "libSDL3.a",
                        )
                    }
                }
            }
            defaultSourceSet.kotlin.srcDir("src/nativeMain/kotlin")
        }
        // Native tests shared by every native target (macos/linux/mingw);
        // target-specific tests still live in src/<target>Test.
        compilations.getByName("test").defaultSourceSet.kotlin.srcDir("src/nativeTest/kotlin")
    }

    // ==================== Source sets ====================
    sourceSets {
        commonMain {
            dependencies {
                implementation(kotlin("stdlib-common"))
            }
        }

        commonTest {
            dependencies {
                implementation(libs.kotlin.test)
            }
        }

        jvmMain {
            dependencies {
                // SDL3 on the JVM comes from our own JNI shared library
                // (libsdl_jni), built from the SDL submodule. Bundle all five
                // JNI artifacts so consumers get the right native binary out
                // of the box; NativeLoader picks one at runtime by
                // os.name/os.arch.
                runtimeOnly(project(":jni-jvm-linux-x86_64"))
                runtimeOnly(project(":jni-jvm-linux-aarch64"))
                runtimeOnly(project(":jni-jvm-darwin-x86_64"))
                runtimeOnly(project(":jni-jvm-darwin-aarch64"))
                runtimeOnly(project(":jni-jvm-windows-x86_64"))
            }
        }

        jvmTest {
            dependencies {
                implementation(libs.junit.jupiter)
                runtimeOnly(libs.junit.platform.launcher)
            }
        }

        getByName("androidMain") {
            // Share the same JNI source code with JVM. On Android the
            // NativeLoader falls back to System.loadLibrary since the .so is
            // bundled inside the sdl-kmp-android-jvm AAR's jniLibs.
            kotlin.srcDir("src/jvmMain/kotlin")
            dependencies {
                // Brings org.libsdl.app.SDLActivity & friends and the per-ABI
                // libsdl_jni.so into the consumer's APK.
                api(project(":android-jvm"))
            }
        }

        wasmJsMain {
            dependsOn(getByName("commonMain"))
            dependencies {
                // Typed arrays (Int32Array etc.) used to marshal data across the
                // JS bridge into the Emscripten-compiled SDL3 module.
                implementation("org.jetbrains.kotlinx:kotlinx-browser:0.5.0")
            }
        }
    }
}

// ==================== Native: build static SDL3 library for each target ====================
val nativeDir = projectDir.resolve("native")

fun registerNativeBuildTasks(targetName: String, cmakeFlags: List<String> = emptyList()) {
    val outputDir = layout.buildDirectory.dir("native/$targetName").get().asFile
    val cmakeBuildDir = layout.buildDirectory.dir("cmake-$targetName").get().asFile

    val commonFlags = listOf(
        cmakeExecutable, nativeDir.absolutePath,
        "-DCMAKE_BUILD_TYPE=Release",
        "-DSDL_SOURCE_DIR=${sdlDir.absolutePath}",
        "-DSDL3_KMP_OUTPUT_DIR=${outputDir.absolutePath}",
    )

    val configureTask = tasks.register<Exec>("configureNative_$targetName") {
        onlyIf { canBuildNativeTarget(targetName) }
        doFirst {
            cmakeBuildDir.mkdirs()
            outputDir.mkdirs()
        }
        workingDir = cmakeBuildDir
        commandLine(commonFlags + cmakeFlags)
    }

    val buildTask = tasks.register<Exec>("buildNative_$targetName") {
        onlyIf { canBuildNativeTarget(targetName) }
        dependsOn(configureTask)
        workingDir = cmakeBuildDir
        commandLine(cmakeExecutable, "--build", ".", "--config", "Release")
    }

    // Only targets that are actually built on this host embed the archive, so
    // only they may depend on it or register it as an input. Doing so for a
    // skipped target fails input validation ("input file does not exist") on
    // hosts without the target toolchain, e.g. mingwX64 on a macOS runner
    // without Homebrew mingw-w64.
    if (canBuildNativeTarget(targetName)) {
        tasks.matching {
            it.name.startsWith("cinteropSdl") &&
                    it.name.endsWith(targetName.replaceFirstChar { c -> c.uppercase() })
        }.configureEach {
            dependsOn(buildTask)
            // The cinterop task's custom up-to-date check only watches headers
            // and the .def file; register the static library as an input so a
            // rebuild of SDL3 re-embeds it (otherwise stale archives would leak
            // into the published klib on incremental builds).
            inputs.file(outputDir.resolve("libSDL3.a"))
        }
    }
}

if (hostOs.isMacOsX) {
    registerNativeBuildTasks(
        "macosArm64",
        listOf(
            "-DCMAKE_OSX_ARCHITECTURES=arm64",
            "-DCMAKE_SYSTEM_PROCESSOR=arm64",
            "-DCMAKE_OSX_DEPLOYMENT_TARGET=${deploymentTargetFor("macosArm64")}",
        ),
    )
    registerNativeBuildTasks(
        "macosX64",
        listOf(
            "-DCMAKE_OSX_ARCHITECTURES=x86_64",
            "-DCMAKE_SYSTEM_PROCESSOR=x86_64",
            "-DCMAKE_OSX_DEPLOYMENT_TARGET=${deploymentTargetFor("macosX64")}",
        ),
    )
    registerNativeBuildTasks(
        "iosArm64",
        listOf(
            "-DCMAKE_SYSTEM_NAME=iOS",
            "-DCMAKE_SYSTEM_PROCESSOR=arm64",
            "-DCMAKE_OSX_ARCHITECTURES=arm64",
            "-DCMAKE_OSX_SYSROOT=iphoneos",
            "-DCMAKE_OSX_DEPLOYMENT_TARGET=${deploymentTargetFor("iosArm64")}",
        ),
    )
    registerNativeBuildTasks(
        "iosX64",
        listOf(
            "-DCMAKE_SYSTEM_NAME=iOS",
            "-DCMAKE_SYSTEM_PROCESSOR=x86_64",
            "-DCMAKE_OSX_ARCHITECTURES=x86_64",
            "-DCMAKE_OSX_SYSROOT=iphonesimulator",
            "-DCMAKE_OSX_DEPLOYMENT_TARGET=${deploymentTargetFor("iosX64")}",
        ),
    )
    registerNativeBuildTasks(
        "iosSimulatorArm64",
        listOf(
            "-DCMAKE_SYSTEM_NAME=iOS",
            "-DCMAKE_SYSTEM_PROCESSOR=arm64",
            "-DCMAKE_OSX_ARCHITECTURES=arm64",
            "-DCMAKE_OSX_SYSROOT=iphonesimulator",
            "-DCMAKE_OSX_DEPLOYMENT_TARGET=${deploymentTargetFor("iosSimulatorArm64")}",
        ),
    )
    registerNativeBuildTasks(
        "tvosArm64",
        listOf(
            "-DCMAKE_SYSTEM_NAME=tvOS",
            "-DCMAKE_SYSTEM_PROCESSOR=arm64",
            "-DCMAKE_OSX_ARCHITECTURES=arm64",
            "-DCMAKE_OSX_SYSROOT=appletvos",
            "-DCMAKE_OSX_DEPLOYMENT_TARGET=${deploymentTargetFor("tvosArm64")}",
        ),
    )
    registerNativeBuildTasks(
        "tvosSimulatorArm64",
        listOf(
            "-DCMAKE_SYSTEM_NAME=tvOS",
            "-DCMAKE_SYSTEM_PROCESSOR=arm64",
            "-DCMAKE_OSX_ARCHITECTURES=arm64",
            "-DCMAKE_OSX_SYSROOT=appletvsimulator",
            "-DCMAKE_OSX_DEPLOYMENT_TARGET=${deploymentTargetFor("tvosSimulatorArm64")}",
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
    // linuxArm64 is cross-compiled on x86_64 hosts with the aarch64-linux-gnu
    // toolchain (canBuildNativeTarget gates on it); SDL3's dlopen-based
    // drivers only need the arch-agnostic headers from /usr/include, so no
    // multiarch sysroot is required.
    registerNativeBuildTasks(
        "linuxArm64",
        listOf(
            "-DCMAKE_SYSTEM_NAME=Linux",
            "-DCMAKE_SYSTEM_PROCESSOR=aarch64",
            "-DCMAKE_C_COMPILER=aarch64-linux-gnu-gcc",
            "-DCMAKE_CXX_COMPILER=aarch64-linux-gnu-g++",
        ),
    )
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

// Android native targets cross-compile SDL3 with the NDK (see
// canBuildNativeTarget); the NDK can be used from any host OS.
androidNdkPath()?.let { ndk ->
    val toolchain = "$ndk/build/cmake/android.toolchain.cmake"
    val androidFlags = { abi: String, platform: String ->
        listOf(
            "-DCMAKE_TOOLCHAIN_FILE=$toolchain",
            "-DANDROID_ABI=$abi",
            "-DANDROID_PLATFORM=$platform",
            "-DANDROID_STL=c++_static",
        )
    }
    registerNativeBuildTasks("androidNativeArm64", androidFlags("arm64-v8a", "android-24"))
    registerNativeBuildTasks("androidNativeArm32", androidFlags("armeabi-v7a", "android-24"))
    registerNativeBuildTasks("androidNativeX64", androidFlags("x86_64", "android-24"))
    registerNativeBuildTasks("androidNativeX86", androidFlags("x86", "android-24"))
}

// ==================== Publishing ====================
mavenPublishing {
    publishToMavenCentral(automaticRelease = true)
    signAllPublications()

    coordinates(
        groupId = group.toString(),
        artifactId = "sdl-kmp",
        // null -> the plugin falls back to project.version
        version = null,
    )

    pom {
        name.set("sdl-kmp")
        description.set(
            "Kotlin Multiplatform bindings for SDL3. " +
                    "JVM uses a self-contained JNI shared library built from the SDL3 source; " +
                    "native targets embed the statically compiled SDL3 library into the published klib.",
        )
        url.set("https://github.com/Enaium/sdl-kmp")
        inceptionYear.set("2026")

        licenses {
            license {
                name.set("MIT")
                url.set("https://opensource.org/license/mit")
                distribution.set("repo")
            }
        }

        developers {
            developer {
                id.set("Enaium")
            }
        }

        scm {
            url.set("https://github.com/Enaium/sdl-kmp")
            connection.set("scm:git:git@github.com:Enaium/sdl-kmp.git")
            developerConnection.set("scm:git:git@github.com:Enaium/sdl-kmp.git")
        }

        issueManagement {
            system.set("GitHub")
            url.set("https://github.com/Enaium/sdl-kmp/issues")
        }
    }
}

// ==================== wasm: build the SDL3 module for the wasmJs target ====================
// Kotlin/Wasm has no cinterop and cannot embed C libraries, so SDL3 is compiled
// to a standalone Emscripten module (sdl_wasm.js + sdl_wasm.wasm) that the
// wasmJs actuals drive through a JS glue layer (see src/wasmJsMain).

fun emsdkPath(): String {
    System.getenv("EMSDK")?.takeIf { it.isNotBlank() }?.let { return it }
    providers.gradleProperty("wasm.emsdk").orNull?.takeIf { it.isNotBlank() }?.let { return it }
    val home = System.getProperty("user.home")
    listOf(File(home, "emsdk"), File(home, "sdk/emsdk"))
        .forEach { if (it.isDirectory()) return it.absolutePath }
    return ""
}

val wasmEmsdk = emsdkPath()
val wasmEmcc: File = run {
    val dir = File(wasmEmsdk, "upstream/emscripten")
    if (hostOs.isWindows) {
        listOf(File(dir, "emcc.bat"), File(dir, "emcc.py"))
            .firstOrNull { it.isFile } ?: File(dir, "emcc.py")
    } else {
        File(dir, "emcc")
    }
}
val wasmToolchain = File(wasmEmsdk, "upstream/emscripten/cmake/Modules/Platform/Emscripten.cmake")
val wasmSdlDir = projectDir.resolve("wasm")
val wasmSdlOutput = layout.buildDirectory.dir("wasmSdl").get().asFile

// Emscripten requires Python >= 3.10; the emsdk ships its own interpreter,
// which may not be on PATH (e.g. macOS ships Python 3.9 as /usr/bin/python3).
fun wasmEnv(): Map<String, String> {
    val pythonDir = File(wasmEmsdk, "python").listFiles()?.firstOrNull { it.isDirectory }
    return if (pythonDir != null) {
        val pythonBin = File(pythonDir, if (hostOs.isWindows) "Scripts" else "bin").takeIf { it.isDirectory }
            ?: File(pythonDir, "bin")
        mapOf("PATH" to "${pythonBin.absolutePath}${File.pathSeparator}${System.getenv("PATH")}")
    } else {
        emptyMap()
    }
}

tasks.register<Exec>("configureWasmSdl") {
    onlyIf { wasmEmsdk.isNotEmpty() }
    doFirst {
        File(wasmSdlOutput, "cmake").mkdirs()
        wasmSdlOutput.mkdirs()
    }
    workingDir = File(wasmSdlOutput, "cmake")
    environment(wasmEnv())
    // A toolchain file disables the generator's normal make discovery, so the
    // make program must be passed explicitly (emcmake does the same).
    val ninjaOnWindows = if (hostOs.isWindows) {
        listOf(
            File(wasmEmsdk, "upstream/emscripten/ninja.exe"),
            File(wasmEmsdk, "ninja/ninja.exe"),
        ).firstOrNull { it.isFile }?.absolutePath
    } else {
        null
    }
    val makeProgram = if (hostOs.isWindows) {
        // Prefer the Ninja that ships with emsdk; fall back to nmake when it
        // is absent (requires an MSVC developer environment).
        ninjaOnWindows ?: "nmake"
    } else {
        "/usr/bin/make"
    }
    commandLine(
        buildList {
            add(cmakeExecutable)
            add(wasmSdlDir.absolutePath)
            if (ninjaOnWindows != null) {
                add("-G")
                add("Ninja")
            }
            add("-DCMAKE_BUILD_TYPE=Release")
            add("-DCMAKE_TOOLCHAIN_FILE=${wasmToolchain.absolutePath}")
            add("-DCMAKE_MAKE_PROGRAM=$makeProgram")
            add("-DSDL_SOURCE_DIR=${sdlDir.absolutePath}")
            add("-DSDL3_KMP_OUTPUT_DIR=${wasmSdlOutput.absolutePath}")
        },
    )
}

tasks.register<Exec>("buildWasmSdl") {
    onlyIf { wasmEmsdk.isNotEmpty() }
    dependsOn("configureWasmSdl")
    workingDir = File(wasmSdlOutput, "cmake")
    environment(wasmEnv())
    commandLine(cmakeExecutable, "--build", ".", "--config", "Release")
}

// Fingerprint the pinned SDL commit. The task inputs below only cover the
// shim and the build script, so without this a submodule bump would leave the
// previously linked sdl_wasm.js/.wasm in place (and publish them as the new
// SDL release).
val sdlRevision = providers.provider {
    ProcessBuilder("git", "-C", sdlDir.absolutePath, "rev-parse", "HEAD")
        .redirectErrorStream(true)
        .start()
        .inputStream.bufferedReader()
        .use { it.readText().trim() }
}

tasks.register<Exec>("linkWasmSdl") {
    onlyIf { wasmEmsdk.isNotEmpty() }
    dependsOn("buildWasmSdl")
    workingDir = wasmSdlDir
    environment(wasmEnv())
    doFirst {
        wasmSdlOutput.mkdirs()
        val exports = Regex("sdl_kmp_\\w+(?=\\()")
            .findAll(wasmSdlDir.resolve("sdl_wasm_shim.c").readText())
            .map { it.value }
            .distinct()
            .joinToString(",") { "_$it" }
        val emccCommand = if (hostOs.isWindows && wasmEmcc.extension.equals("bat", ignoreCase = true)) {
            listOf("cmd", "/c", wasmEmcc.absolutePath)
        } else {
            listOf(wasmEmcc.absolutePath)
        }
        commandLine(
            emccCommand + listOf(
                wasmSdlDir.resolve("sdl_wasm_shim.c").absolutePath,
                File(wasmSdlOutput, "libSDL3.a").absolutePath,
                "-I${sdlDir.absolutePath}/include",
                "-o", File(wasmSdlOutput, "sdl_wasm.js").absolutePath,
                "-sMODULARIZE=1", "-sEXPORT_NAME=SDLModule", "-sEXPORT_ES6=1",
                "-sEXPORTED_FUNCTIONS=${exports},_malloc,_free",
                "-sEXPORTED_RUNTIME_METHODS=ccall,cwrap,UTF8ToString,stringToUTF8,lengthBytesUTF8,HEAPU8,HEAP32,HEAPU32,HEAP16,HEAPU16,HEAPF32,HEAPF64,HEAP8,requestFullscreen",
                "-sALLOW_MEMORY_GROWTH=1", "-sINITIAL_MEMORY=67108864",
                "-sENVIRONMENT=web,worker,node", "-sFILESYSTEM=1", "-sMAX_WEBGL_VERSION=2", "--no-entry",
                "--js-library", wasmSdlDir.resolve("emscripten_overrides.js").absolutePath,
            )
        )
    }
    inputs.file(wasmSdlDir.resolve("sdl_wasm_shim.c"))
    inputs.file(wasmSdlDir.resolve("CMakeLists.txt"))
    inputs.file(wasmSdlDir.resolve("emscripten_overrides.js"))
    inputs.file(File(wasmSdlOutput, "libSDL3.a"))
    inputs.property("sdlRevision", sdlRevision)
    outputs.file(File(wasmSdlOutput, "sdl_wasm.js"))
    outputs.file(File(wasmSdlOutput, "sdl_wasm.wasm"))
}

// ==================== wasm: npm package ====================
// The Emscripten module and the JS glue ship as an npm package
// (@enaium/sdl-kmp) instead of a Maven "assets" jar: web apps depend on
// it like any other npm package and `import { initSdlKmp } from
// "@enaium/sdl-kmp"` before running the Kotlin/Wasm module, so no asset
// extraction step is involved.
//
// The package version is the project version (1.0.17-fixed.3.4.22): the
// wrapper's own version plus `-fixed.<pinned SDL release>`. That string is
// valid semver, so Maven and npm share one version.

val npmPackageVersion: String by lazy { rootProject.version.toString() }

val wasmNpmDir = layout.buildDirectory.dir("npm").get().asFile
val wasmGlue = wasmSdlDir.resolve("sdl_kmp_glue.js")

tasks.register("assembleWasmNpm") {
    group = "build"
    description = "Stages the @enaium/sdl-kmp npm package in build/npm."
    dependsOn("linkWasmSdl")
    inputs.file(wasmGlue)
    // The version comes from the Gradle version, so a bump must re-stage.
    inputs.property("npmPackageVersion", npmPackageVersion)
    inputs.file(File(wasmSdlOutput, "sdl_wasm.js"))
    inputs.file(File(wasmSdlOutput, "sdl_wasm.wasm"))
    outputs.dir(wasmNpmDir)
    doLast {
        wasmNpmDir.deleteRecursively()
        wasmNpmDir.mkdirs()
        wasmGlue.copyTo(wasmNpmDir.resolve("sdl_kmp_glue.js"), overwrite = true)
        File(wasmSdlOutput, "sdl_wasm.js").copyTo(wasmNpmDir.resolve("sdl_wasm.js"), overwrite = true)
        File(wasmSdlOutput, "sdl_wasm.wasm").copyTo(wasmNpmDir.resolve("sdl_wasm.wasm"), overwrite = true)
        wasmNpmDir.resolve("package.json").writeText(
            """
            {
              "name": "@enaium/sdl-kmp",
              "version": "$npmPackageVersion",
              "description": "Emscripten-compiled SDL3 module and JS glue for the sdl-kmp wasmJs target",
              "license": "MIT",
              "type": "module",
              "exports": {
                ".": "./sdl_kmp_glue.js",
                "./sdl_wasm.js": "./sdl_wasm.js",
                "./package.json": "./package.json"
              },
              "files": ["sdl_kmp_glue.js", "sdl_wasm.js", "sdl_wasm.wasm"],
              "homepage": "https://github.com/Enaium/sdl-kmp",
              "repository": {
                "type": "git",
                "url": "git+https://github.com/Enaium/sdl-kmp.git"
              }
            }
            """.trimIndent() + "\n",
        )
    }
}

tasks.register<Exec>("publishWasmNpm") {
    group = "publishing"
    description = "Publishes @enaium/sdl-kmp to npm (token: npm.publish.key)."
    dependsOn("assembleWasmNpm")
    workingDir = wasmNpmDir
    // The token lives in the user-level Gradle properties file
    // (~/.gradle/gradle.properties, next to mavenCentralUsername and the
    // signing.* entries); CI writes the same key there from a repository
    // secret. `-Pnpm.publish.key=<token>` overrides it for one-off runs.
    val npmKey = providers.gradleProperty("npm.publish.key")
    doFirst {
        val key = npmKey.orNull?.takeIf { it.isNotBlank() }
            ?: throw GradleException(
                "npm.publish.key is not set: add it to ~/.gradle/gradle.properties " +
                        "or pass -Pnpm.publish.key=<token>",
            )
        // NODE_AUTH_TOKEN is expanded by npm through the environment, so the
        // token never lands in the package.json/tarball; .npmrc is on npm's
        // never-publish list anyway.
        environment("NODE_AUTH_TOKEN", key)
        wasmNpmDir.resolve(".npmrc").writeText(
            "//registry.npmjs.org/:_authToken=\${NODE_AUTH_TOKEN}\n",
        )
    }
    // The version (1.0.17-fixed.3.4.22) is a semver prerelease, so npm
    // requires an explicit tag; `latest` keeps `npm i @enaium/sdl-kmp` working.
    commandLine("npm", "publish", "--access", "public", "--tag", "latest")
}
