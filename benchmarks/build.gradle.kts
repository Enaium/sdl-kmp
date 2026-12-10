import org.gradle.internal.os.OperatingSystem
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

// Micro-benchmarks for the sdl-kmp bindings: 5k randomly sized/coloured
// squares bouncing inside the window, drawn once through SDL_Renderer and
// once through the SDL_GPU API. Run the release binaries to compare the
// Kotlin/Native bindings against the JVM (JNI) bindings:
//
//   ./gradlew :benchmarks:jvmRun -PbenchArgs="-frames 1200"
//   ./gradlew :benchmarks:linkReleaseExecutableMacosArm64
//   ./benchmarks/build/bin/macosArm64/releaseExecutable/benchmarks.kexe -frames 1200
kotlin {
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
        mainRun {
            mainClass = "cn.enaium.sdl.benchmark.Main_jvmKt"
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
        // The build disables Kotlin's default hierarchy template, so the
        // shared native source set has to be declared explicitly.
        val nativeMain = create("nativeMain") {
            dependsOn(getByName("commonMain"))
        }
        macosArm64Main { dependsOn(nativeMain) }
        linuxX64Main { dependsOn(nativeMain) }
        mingwX64Main { dependsOn(nativeMain) }

        commonMain {
            dependencies {
                implementation(project(":sdl-kmp"))
            }
        }
    }
}

// Pass the benchmark CLI arguments straight through to `jvmRun`.
tasks.withType<JavaExec>().configureEach {
    if (name == "jvmRun") {
        // SDL.main / the macOS window server need the app on thread 0 (the
        // same flags the renderer example uses).
        if (OperatingSystem.current().isMacOsX) {
            jvmArgs("--enable-native-access=ALL-UNNAMED", "-XstartOnFirstThread")
        }
        (findProperty("benchArgs") as String?)?.split(' ')?.filter { it.isNotBlank() }?.let { args(it) }
    }
}
