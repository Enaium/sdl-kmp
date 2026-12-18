import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.gradle.internal.os.OperatingSystem

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
}

kotlin {
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
    }

    // The pure-JVM Android target: commonMain compiles to dex and drives SDL
    // through the sdl-kmp JNI bridge. Unlike the androidNative targets below
    // (Kotlin/Native libmain.so with an exported SDL_main), this path needs no
    // application native code at all - the android-jvm-app submodule hosts the
    // Activity, which overrides SDLActivity.main() with the shared loop.
    android {
        namespace = "cn.enaium.sdl.example.renderer"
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

    macosArm64 {
        binaries.executable()
    }

    linuxX64 {
        binaries.executable()
    }

    mingwX64 {
        binaries.executable()
    }

    // The wasmJs target exposes the common demo code to the browser submodule
    // (which provides the actual browser entry point and HTML).
    wasmJs()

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

        // Shared home of the androidNative SDL_main entry point (libmain.so).
        // Named androidNativeMain, not androidMain: the latter belongs to the
        // android (JVM) target declared above, whose sources compile to dex.
        val androidNativeMain = create("androidNativeMain") {
            dependsOn(getByName("commonMain"))
        }
        androidNativeArm64Main {
            dependsOn(androidNativeMain)
        }
        androidNativeArm32Main {
            dependsOn(androidNativeMain)
        }
        androidNativeX64Main {
            dependsOn(androidNativeMain)
        }
        androidNativeX86Main {
            dependsOn(androidNativeMain)
        }

        jvm {
            mainRun {
                mainClass = "cn.enaium.sdl.example.renderer.Main_jvmKt"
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
