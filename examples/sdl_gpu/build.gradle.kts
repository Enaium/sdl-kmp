import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.gradle.internal.os.OperatingSystem

plugins {
    alias(libs.plugins.kotlin.multiplatform)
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

    // Android native targets build libmain.so with an exported SDL_main entry
    // point; SDLActivity (from the SDL3 AAR) loads and calls it. The SDL3
    // static library and its Android linker options live in the sdl-kmp klib.
    androidNativeArm64 {
        binaries.sharedLib("main")
    }
    androidNativeArm32 {
        binaries.sharedLib("main")
    }
    androidNativeX64 {
        binaries.sharedLib("main")
    }
    androidNativeX86 {
        binaries.sharedLib("main")
    }

    sourceSets {
        // Kotlin 2.4's default hierarchy template does not create nativeMain
        // automatically; declare it and attach the native targets.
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

        val androidMain = create("androidMain") {
            dependsOn(getByName("commonMain"))
        }
        androidNativeArm64Main {
            dependsOn(androidMain)
        }
        androidNativeArm32Main {
            dependsOn(androidMain)
        }
        androidNativeX64Main {
            dependsOn(androidMain)
        }
        androidNativeX86Main {
            dependsOn(androidMain)
        }

        jvm {
            mainRun {
                mainClass = "cn.enaium.sdl.example.gpu.Main_jvmKt"
            }
        }

        commonMain {
            dependencies {
                implementation(project(":sdl-kmp"))
            }
        }
    }
}

tasks.withType(JavaExec::class.java).configureEach {
    if (OperatingSystem.current().isMacOsX && name == "jvmRun") {
        jvmArgs("--enable-native-access=ALL-UNNAMED", "-XstartOnFirstThread")
    }
}
