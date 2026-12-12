# sdl-kmp

[![License](https://img.shields.io/github/license/Enaium/sdl-kmp)](LICENSE)
[![Maven Central](https://img.shields.io/maven-central/v/cn.enaium.sdl/sdl-kmp)](https://central.sonatype.com/artifact/cn.enaium.sdl/sdl-kmp)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.0-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Platforms](https://img.shields.io/badge/platform-JVM%20%7C%20Native%20%7C%20Wasm%20%7C%20Android-6A4C93)]()

Kotlin Multiplatform bindings for [SDL3](https://github.com/libsdl-org/SDL), with a curated common API backed by three implementations:

- **JVM**: SDL3 is compiled from this repository's `SDL` submodule into a JNI shared library (`libsdl_jni`) that is built by CMake (`jni/`) and shipped as per-OS/arch `sdl-kmp-jni-jvm-*` artifacts. `NativeLoader` extracts the matching binary at runtime, so consumers need nothing beyond the normal dependencies (no LWJGL, no system SDL).
- **Native (Kotlin/Native)**: the SDL3 static library from this repository's `SDL` submodule is compiled per target with CMake and **embedded into the published klib**, so consumers get a fully self-contained binary (no dynamic SDL3 dependency). This includes the Android native targets (`androidNative*`), cross-compiled with the Android NDK.
- **Android (JVM)**: the Android target of `sdl-kmp` plus its `sdl-kmp-android-jvm` companion AAR package the Kotlin bindings, SDL's own `android-project` Java layer (`org.libsdl.app.SDLActivity` and friends) and the per-ABI `libsdl_jni.so` (SDL3 + JNI bridge, built with the NDK from the same `jni/` sources). Depend on `sdl-kmp` alone in `commonMain`; an application written entirely in Kotlin extends `org.libsdl.app.SDLActivity`, returns `"sdl_jni"` from `getLibraries()` and overrides `main()` with its own loop — no native code, no SDL Java code to copy.

All three implementations build SDL3 from the pinned `SDL` submodule, which tracks the upstream SDL 3.4.22 release and is compiled unmodified.

## Supported platforms

| Platform   | Targets                                             | Implementation                     |
|------------|-----------------------------------------------------|------------------------------------|
| JVM        | `jvm` (Linux/macOS/Windows)                         | JNI shared library (`libsdl_jni`), SDL3 compiled from source |
| macOS      | `macosArm64`, `macosX64`                            | cinterop + embedded static SDL3    |
| Linux      | `linuxX64`, `linuxArm64`                             | cinterop + embedded static SDL3    |
| Windows    | `mingwX64`                                          | cinterop + embedded static SDL3    |
| iOS        | `iosArm64`, `iosX64`, `iosSimulatorArm64`           | cinterop + embedded static SDL3    |
| tvOS       | `tvosArm64`, `tvosSimulatorArm64`                   | cinterop + embedded static SDL3    |
| Android (native) | `androidNativeArm64`, `androidNativeArm32`, `androidNativeX64`, `androidNativeX86` | cinterop + embedded static SDL3 (built with the NDK) |
| Android (JVM) | `android` target (`sdl-kmp-android` + `sdl-kmp-android-jvm` AARs; `arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`) | Kotlin/JVM bindings over SDL's `android-project` Java layer + per-ABI `libsdl_jni.so` |
| Web (browser) | `wasmJs`                                        | SDL3 compiled to a standalone Emscripten module, driven through a JS bridge |

Not supported: watchOS (SDL3 has no watchOS support) and visionOS (Kotlin/Native has no visionOS targets yet).

## Usage

Versions are `<this library>-fixed.<pinned SDL release>`: the wrapper is
versioned independently and the suffix records the exact upstream release it
wraps (e.g. `1.0.16-fixed.3.4.22`). The same string is used for the npm
package, so Maven and npm stay aligned.

`build.gradle.kts`:

```kotlin
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation("cn.enaium.sdl:sdl-kmp:1.0.16-fixed.3.4.22")
        }
    }
}
```

```kotlin
import cn.enaium.sdl.*

fun main() {
    SDL.setMainReady()

    if (!SDL.init(SDLInitFlags.VIDEO)) {
        error("SDL_Init failed: ${SDL.error()}")
    }

    SDL.createWindow("hello sdl-kmp", 800, 600).use { window ->
        SDL.createRenderer(window).use { renderer ->
            var running = true
            while (running) {
                while (true) {
                    val event = SDL.pollEvent() ?: break
                    when (event) {
                        is SDLEvent.Quit -> running = false
                        is SDLEvent.Key ->
                            if (event.down && event.keycode == SDLKeycode.ESCAPE) running = false
                        else -> Unit
                    }
                }

                renderer.drawColor = SDLColor(18, 18, 24)
                renderer.clear()

                renderer.drawColor = SDLColor(255, 0, 128)
                renderer.fillRect(SDLRect(100, 100, 200, 200))

                renderer.present()
                SDL.delay(16)
            }
        }
    }

    SDL.quit()
}
```

### GPU

The SDL3 GPU API is bound in `cn.enaium.sdl.SDLGPU` (see `SDLGPU.kt`). A device
owns every other GPU object; each object releases itself with `close()`:

```kotlin
SDLGPU.createDevice().use { device ->
    SDL.createWindow("gpu", 800, 600).use { window ->
        device.claimWindow(window)

        val texture = device.createTexture(
            SDLGPUTextureCreateInfo(
                format = SDLGPUTextureFormat.R8G8B8A8_UNORM,
                usage = SDLGPUTextureUsage.SAMPLE,
                width = 256,
                height = 256,
            ),
        ) ?: error(SDL.error())
        texture.upload(rgbaBytes, bytesPerRow = 256 * 4, x = 0, y = 0, width = 256, height = 256)

        device.beginCommandBuffer()?.use { commandBuffer ->
            val swapchain = device.acquireSwapchainTexture(commandBuffer, window) ?: return@use
            val target = swapchain.texture ?: return@use
            commandBuffer.blit(
                SDLGPUBlitInfo(
                    source = SDLGPUBlitRegion(texture = texture, width = 256, height = 256),
                    destination = SDLGPUBlitRegion(
                        texture = target,
                        width = swapchain.srcRect.width,
                        height = swapchain.srcRect.height,
                    ),
                ),
            )
            device.submit(commandBuffer)
        }

        device.releaseDrawable(window)
    }
}
```

- **Command buffers** — `beginCommandBuffer()` / `submit()` /
  `submitAndAcquireFence()`. A buffer must be submitted or cancelled; `close()`
  cancels when it was neither.
- **Passes** — `beginRenderPass(colorTargets)` returns an `SDLGPURenderPass`
  (pipelines, vertex/index buffers, samplers, storage textures/buffers,
  uniforms, draws); `beginComputePass(storageTextures, storageBuffers)` returns
  an `SDLGPUComputePass` (pipelines, samplers, storage, uniforms, dispatch).
- **Blit and copy** — `blit(SDLGPUBlitInfo)` scales a source region onto a
  destination region in one call (`SDL_BlitGPUTexture`, no pipeline needed);
  `copyTextureToTexture(...)` copies between textures.
- **Textures** — `upload` writes CPU pixels into a subrectangle (bytes-per-row
  is converted to SDL3's pixel-based `pixels_per_row` using the format's texel
  size); `download` reads a region back as RGBA8 (blocking on a fence).
  `adoptTexture(rawPtr, bytesPerPixel)` wraps a texture created by another
  library (e.g. `SDL_image`'s `IMG_LoadGPUTexture`) so it gets the same
  upload/download/close behaviour.
- **Pipelines** — `createGraphicsPipeline(SDLGPUGraphicsPipelineCreateInfo)`
  and `createComputePipeline(SDLGPUComputePipelineCreateInfo)`, with shader
  bytecode from `createShader(code, format, stage, entryPoint, ...)`. The
  shader format (see `SDLGPUShaderFormat`) must match the device
  (`device.shaderFormats`): MSL on Metal, SPIR-V on Vulkan, DXIL/DXBC on
  D3D12.

### Platform notes

- Native: call `SDL.setMainReady()` before `SDL.init` on the main thread. It is only
  **required on Apple platforms** (macOS/iOS/tvOS); on Linux/Windows it is a harmless
  no-op that records the calling thread as the main thread and never blocks.
- **Linux arm64**: the `linuxArm64` target is built on Linux aarch64 hosts or cross-compiled from x86_64 with the `aarch64-linux-gnu` toolchain (`gcc-aarch64-linux-gnu g++-aarch64-linux-gnu`); SDL3's dlopen-based drivers only need the arch-agnostic headers, so no multiarch sysroot is required.
- **Linux headless / CI**: with no (or an unreachable) `DISPLAY`, `SDL.init(SDL_INIT_VIDEO)`
  can block while `XOpenDisplay` tries to connect. Set `SDL_VIDEO_DRIVER=dummy` (hint or
  environment variable) before init, or export `DISPLAY` correctly.
- **Kotlin version compatibility**: the published klibs are built with Kotlin 2.4.0.
  Consuming them with a different Kotlin/Native version produces an `IrLinkageError`
  ("No function found for symbol ...") at the first SDL call. Keep the consumer's
  Kotlin version in sync.
- The `SDL_VIDEO_DRIVER=dummy` hint (environment variable or `SDL.setHint`) makes SDL run headless — useful for CI and servers.
- **macOS JVM**: requires `-XstartOnFirstThread` JVM argument (so AppKit/Cocoa can initialise). The example `runJvm` tasks already set this.
- **JVM native library**: the matching `sdl-kmp-jni-jvm-{os}-{arch}` artifact is a transitive runtime dependency of `sdl-kmp`; `NativeLoader` extracts the bundled `libsdl_jni` from the classpath and `System.load()`s it, so no `java.library.path` setup is needed.
- On Linux the static SDL3 is built with the X11/Wayland drivers loaded dynamically (`dlopen`), so the published klib has no link-time dependency on X11.
- **Android (native)**: building an `androidNative*` target requires an installed Android NDK (found under `$ANDROID_HOME/ndk`); the SDL3 static library is cross-compiled with its CMake toolchain. At runtime the app must be launched through `org.libsdl.app.SDLActivity` (or a subclass), which loads the shared library and calls its exported `SDL_main` (see the `examples/sdl_renderer/android` module).
- **Android (JVM)**: `sdl-kmp`'s Android target resolves through `sdl-kmp-android` + `sdl-kmp-android-jvm`, which bundle the Kotlin bindings, SDL's `android-project` Java layer (matching the statically linked SDL3 version) and `libsdl_jni.so` for all four NDK ABIs — a `commonMain`-only dependency brings everything in. An application written entirely in Kotlin extends `org.libsdl.app.SDLActivity`, returns `"sdl_jni"` from `getLibraries()` (the one shared object that carries SDL3, the JNI bridge and SDL's Java layer) and overrides `main()`: SDL calls it on its dedicated thread, inside SDL's own `nativeInitMainThread`/`nativeCleanupMainThread` handshake, instead of loading a native `SDL_main`, so no native code and no NDK build are needed (see `examples/sdl_renderer/android-jvm-app`).

### Native linking

The SDL3 static library is embedded in each target's published klib (built per target by the `sdl-kmp/native/CMakeLists.txt` wrapper). The required frameworks/system libraries are recorded in the cinterop klib as `linkerOpts` (see `sdl.def`) and are applied automatically when the consumer's final binary is linked.

## Examples

All examples live under `examples/` as standalone KMP modules; each provides
`commonMain` logic and thin platform entry points (`main()` / `SDL_main`).

- **`examples/sdl_renderer`** — "bouncing box" demo using `SDL_Renderer`
  (renderer, textures, audio, input). Runs on JVM, macOS, Linux, Windows
  (MinGW) and Android, with two app submodules: `android` (Kotlin/Native
  `libmain.so`) and `android-jvm-app` (pure Kotlin/JVM, no native code).
- **`examples/sdl_vulkan`** — minimal Vulkan triangle (gradient shaders) on
  JVM, macOS, Linux and Windows. On the JVM the renderer uses the LWJGL
  Vulkan bindings (the example's own dependency - the sdl-kmp library itself
  does not use LWJGL), wired to SDL's `SDL_Vulkan_GetVkGetInstanceProcAddr`;
  on native targets a small C helper builds the pipeline.
- **`examples/sdl_opengl`** — minimal OpenGL 3.3 core / GLES 3 triangle on
  JVM, macOS, Linux and Windows.
- **`examples/sdl_opengl_es`** — minimal OpenGL ES 3.0 gradient triangle
  (the browser-capable GL profile: WebGL2 on wasm). Runs on JVM (GL calls go
  through the LWJGL OpenGL bindings, an example-only dependency), macOS,
  Linux, Windows and Android, with `browser` (wasmJs) and `android`
  submodules.
- **`examples/sdl_gpu`** — triangle rendered through the SDL3 GPU API
  (cross-backend: Metal on macOS, Vulkan on Android) entirely from
  `commonMain`. Runs on JVM, macOS, Linux, Windows and Android (with its
  `android` submodule APK).
- **`examples/sdl_renderer/browser`** — browser (wasmJs) runner for the
  `sdl_renderer` demo. SDL3 is compiled to a standalone Emscripten module
  (`:sdl-kmp:linkWasmSdl`) and loaded before the Kotlin/Wasm module runs.

### WebAssembly (wasmJs)

Kotlin/Wasm cannot embed C libraries (and does not merge library resources
into the web output), so for the `wasmJs` target SDL3 is compiled with
Emscripten into a standalone module (`sdl_wasm.js` + `sdl_wasm.wasm`)
exposing the whole sdl-kmp API as flat functions. A JS glue layer
(`sdl-kmp/wasm/sdl_kmp_glue.js`) instantiates that module and bridges it
to the Kotlin wasmJs actuals. Building it requires the Emscripten SDK (see
`gradle.properties`/the `wasm.emsdk` property; the CI installs it).

The module and the glue are published as the `@enaium/sdl-kmp` npm
package (`:sdl-kmp:assembleWasmNpm` stages it in `build/npm` and
`:sdl-kmp:publishWasmNpm` publishes it; it uses the project version, e.g.
`1.0.16-fixed.3.4.22`). The npm token is read from the user-level Gradle
properties file
(`npm.publish.key` in `~/.gradle/gradle.properties`, or
`-Pnpm.publish.key=<token>`), like the Maven Central and signing
credentials. A wasmJs consumer depends on the package like any other npm
package and loads the glue before the Kotlin module runs:

```bash
npm install @enaium/sdl-kmp
```

```html
<script type="module">
    import { initSdlKmp } from '@enaium/sdl-kmp';
    await initSdlKmp();                                   // instantiate SDL3
    await import('./index.mjs');                          // Kotlin module; main() auto-runs
</script>
```

Bundlers resolve the bare specifier; a plain static page can use an import
map. See `examples/sdl_renderer/browser` for a complete runnable page: its
`package.json` depends on the package, `copyWebAssets` assembles a static
`build/browserApp` around it, and `browser-node-test.mjs` runs the demo
headlessly in Node with the dummy drivers.

```bash
# Publish the library to the local Maven repository first (macOS builds all
# Apple targets + JVM + the darwin JNI artifacts; Linux builds the
# linuxX64/mingwX64 klibs and the linux-x86_64 JNI artifact; macOS with
# Homebrew's mingw-w64 also builds the mingwX64 klib; Windows (or
# Linux with the MinGW x86_64-w64-mingw32 toolchain) builds the
# windows-x86_64 JNI artifact).
./gradlew :sdl-kmp:publishToMavenLocal
./gradlew :jni-jvm-darwin-aarch64:publishToMavenLocal :jni-jvm-darwin-x86_64:publishToMavenLocal   # macOS
./gradlew :jni-jvm-linux-x86_64:publishToMavenLocal                                                 # Linux
./gradlew :jni-jvm-linux-aarch64:publishToMavenLocal                                               # Linux (aarch64 host or cross)
./gradlew :jni-jvm-windows-x86_64:publishToMavenLocal                                               # Windows (MinGW host)
./gradlew :android-jvm:publishToMavenLocal                                                          # Android JVM AAR (SDK + NDK)

# JVM (pass SDL_VIDEO_DRIVER=dummy for headless mode)
./gradlew :examples:sdl_renderer:jvmRun
SDL_VIDEO_DRIVER=dummy ./gradlew :examples:sdl_renderer:jvmRun

# Native
./gradlew :examples:sdl_renderer:runDebugExecutableMacosArm64
SDL_VIDEO_DRIVER=dummy ./gradlew :examples:sdl_renderer:runDebugExecutableLinuxX64

# GPU examples (macOS: needs a display; Vulkan needs a Vulkan driver)
./gradlew :examples:sdl_vulkan:jvmRun
./gradlew :examples:sdl_opengl:jvmRun
./gradlew :examples:sdl_opengl_es:jvmRun
./gradlew :examples:sdl_gpu:jvmRun
./gradlew :examples:sdl_vulkan:runDebugExecutableLinuxX64
./gradlew :examples:sdl_opengl:runDebugExecutableLinuxX64
./gradlew :examples:sdl_opengl_es:runDebugExecutableLinuxX64
./gradlew :examples:sdl_gpu:runDebugExecutableMacosArm64
```

### Android examples

**Kotlin/Native (native `SDL_main`)**: the `sdl_renderer`, `sdl_gpu` and
`sdl_opengl_es` examples each have an `android` submodule. The KMP module
builds `libmain.so` for every `androidNative` ABI (exporting `SDL_main` from
the shared `androidNativeMain` source set); the app copies those into its
`jniLibs` and its `MainActivity` extends `org.libsdl.app.SDLActivity` (loaded
from the SDL submodule so it matches the statically linked SDL3 version),
which loads `libmain.so` and calls `SDL_main`.

**Kotlin/JVM (no native code)**: `examples/sdl_renderer/android-jvm-app` runs
the same `commonMain` demo entirely on the JVM/ART runtime. Its `MainActivity`
extends `org.libsdl.app.SDLActivity`, returns `"sdl_jni"` from
`getLibraries()` and overrides `main()` with the shared blocking loop; SDL, its
Java layer and `libsdl_jni.so` all arrive through `:sdl-kmp`'s Android variant,
and `main()` executes on SDL's dedicated thread — nothing is compiled with
Kotlin/Native or the NDK.

```bash
# Build the APKs (requires Android SDK 36; the Kotlin/Native apps also need an
# Android NDK; install on a device/emulator with adb).
./gradlew :examples:sdl_renderer:android:assembleDebug
./gradlew :examples:sdl_renderer:android-jvm-app:assembleDebug
./gradlew :examples:sdl_gpu:android:assembleDebug
./gradlew :examples:sdl_opengl_es:android:assembleDebug
adb install -r examples/sdl_renderer/android-jvm-app/build/outputs/apk/debug/android-jvm-app-debug.apk
```

## Benchmarks

`:benchmarks` renders 5000 randomly sized/coloured squares that bounce off
the window edges, once through `SDL_Renderer` and once through the SDL_GPU
API, and reports per-frame timings: `sim` (simulation), `submit` (the CPU
cost of the draw calls) and `wait` (swapchain). The simulation is identical
on every platform, so the numbers compare the Kotlin/Native bindings directly
against the JVM (JNI) bindings.

```bash
# JVM (the build adds -XstartOnFirstThread / --enable-native-access on macOS)
./gradlew :benchmarks:jvmRun -PbenchArgs="-frames 1000"

# Kotlin/Native release
./gradlew :benchmarks:linkReleaseExecutableMacosArm64
./benchmarks/build/bin/macosArm64/releaseExecutable/benchmarks.kexe -frames 1000

# Options: -variant renderer|gpu|all, -squares N, -frames N, -warmup N,
#          -width/-height, -verify (read the frame back), -shot <file.bmp>
```

On macOS, selecting the Vulkan driver (`-gpu-driver vulkan`) needs a Vulkan
loader, and SDL only searches dyld's default paths. When the loader is not
found, the bindings retry the common Homebrew locations (`/opt/homebrew/lib`,
`/usr/local/lib`) before giving up, so `SDL_HINT_GPU_DRIVER=vulkan` works out
of the box there; installations elsewhere can point SDL at the loader with
`SDL_VULKAN_LIBRARY`.

`SDLGPUTextureCreateInfo.format` (and render-pass color targets) take an
`SDLGPUTextureFormat` value, not an SDL pixel format.

macOS arm64, 5000 squares, 1280x720, 1000 frames (Metal), per-frame CPU time:

| variant | Kotlin/Native release | JVM |
| --- | --- | --- |
| `SDL_Renderer` (5000 fills + colour changes) | 0.71–0.93 ms | 0.73 ms |
| `SDL_GPU` (30k vertices, one draw call) | 0.45–0.48 ms | 0.52 ms |

Both variants are swapchain-bound in wall time (60–120 fps depending on the
display), so `wait_ms` is excluded from the comparison. The bindings expose
allocation-free draw fast paths (`setDrawColor(r, g, b, a)` and
`fillRect(x, y, w, h)`), and the native `fillRect`/`drawRect` build the
`SDL_FRect` in a C helper instead of allocating a `memScope` per call.

## Vendored SDL

The `SDL` submodule tracks the upstream SDL 3.4.22 release commit and is built unmodified; no local patches are applied. Moving to a newer SDL means updating the submodule pointer and rebuilding the per-target static libraries, which are recompiled from the pinned sources automatically.

## Development

```bash
# Unit + integration tests on the host platform
./gradlew :sdl-kmp:jvmTest :sdl-kmp:macosArm64Test   # macOS
./gradlew :sdl-kmp:jvmTest :sdl-kmp:linuxX64Test     # Linux

# Build the Android JVM library (requires the Android SDK + NDK)
./gradlew :android-jvm:assembleDebug
./gradlew :android-jvm:publishToMavenLocal
```

Building the Linux native SDL3 library (any `linuxX64` task) requires the
Wayland, X11 and audio development packages: on Debian/Ubuntu that is
`libwayland-dev libwayland-bin libxkbcommon-dev libegl-dev libdecor-0-dev`
plus the X11 `libx*` dev packages and
`libpipewire-0.3-dev libpulse-dev libasound2-dev` (these also gate the
PipeWire/Pulse/ALSA audio drivers at build time — without them the published
klib falls back to X11 and has no audio drivers). The GitHub Actions workflows
install these automatically.

## GitHub Actions

- `.github/workflows/test.yml` — manual trigger: macOS builds all Apple klibs and the `darwin` JNI artifacts and runs JVM + native tests; Linux runs `linuxX64Test`, cross-compiles `linuxArm64`/`mingwX64`, builds the `linux-*` JNI artifacts, and runs the renderer example headless; Windows builds the `windows-x86_64` JNI artifact natively (MinGW) and runs JVM tests; Android installs the NDK, builds the four `androidNative` klibs and assembles the `sdl_renderer`, `sdl_gpu` and `sdl_renderer:android-jvm-app` APKs; Web installs the Emscripten SDK, builds the `wasmJs` klib and the browser example.
- `.github/workflows/publish.yml` — manual workflow that publishes the metadata + JVM + Apple klibs and the `sdl-kmp-jni-jvm-darwin-*` artifacts from `macos-14`, the `linuxX64`/`linuxArm64`/`mingwX64` klibs and the `sdl-kmp-jni-jvm-linux-*` artifacts from `ubuntu-latest`, `sdl-kmp-jni-jvm-windows-x86_64` from `windows-latest` (native MinGW build), and the four `androidNative` klibs from `ubuntu-latest` (with the NDK) to Maven Central.

Required secrets: `MAVEN_CENTRAL_USERNAME`, `MAVEN_CENTRAL_PASSWORD`, `SIGNING_KEY` (base64 GPG keyring), `SIGNING_KEY_ID`, `SIGNING_PASSWORD`.

## License

MIT. The bundled SDL3 submodule is licensed under the [zlib license](https://github.com/libsdl-org/SDL/blob/main/LICENSE.txt).
