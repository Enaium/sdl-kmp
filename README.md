# sdl-kmp

[![License](https://img.shields.io/github/license/Enaium/sdl-kmp)](LICENSE)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.0-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Platforms](https://img.shields.io/badge/platform-JVM%20%7C%20Native%20%7C%20Wasm%20%7C%20Android-6A4C93)]()

Kotlin Multiplatform bindings for [SDL3](https://github.com/libsdl-org/SDL).
One common API (`cn.enaium.sdl`) for JVM, Kotlin/Native, Android and wasmJs,
wrapping upstream SDL 3.4.22 unmodified.

- **Self-contained** — SDL3 is built from the pinned `SDL` submodule and shipped
  inside the artifacts. No LWJGL, no system SDL3, no library-path setup.
- **Native** — the SDL3 static library is embedded in the published klibs, so a
  consumer binary has no dynamic SDL3 dependency.
- **JVM** — a per-OS/arch `sdl-kmp-jni-jvm-*` artifact carries `libsdl_jni`;
  `NativeLoader` extracts and loads it from the classpath automatically.
- **Version scheme** — `<wrapper>-fixed.<SDL release>`, e.g.
  `1.0.17-fixed.3.4.22`.

## Supported platforms

| Platform | Targets |
|---|---|
| JVM | `jvm` (Linux, macOS, Windows) |
| macOS | `macosArm64`, `macosX64` |
| Linux | `linuxX64`, `linuxArm64` |
| Windows | `mingwX64` |
| iOS | `iosArm64`, `iosX64`, `iosSimulatorArm64` |
| tvOS | `tvosArm64`, `tvosSimulatorArm64` |
| Android (native) | `androidNativeArm64`, `androidNativeArm32`, `androidNativeX64`, `androidNativeX86` |
| Android (JVM) | `android` (SDK 36 / minSdk 24; `sdl-kmp-android` + `sdl-kmp-android-jvm` AARs) |
| Web | `wasmJs` |

Not supported: watchOS (no SDL3 support) and visionOS (no Kotlin/Native target).

## Install

```kotlin
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation("cn.enaium.sdl:sdl-kmp:1.0.17-fixed.3.4.22")
        }
    }
}
```

The JVM variant resolves its `sdl-kmp-jni-jvm-{os}-{arch}` runtime dependency
transitively; the Android variant bundles SDL's Java layer and the per-ABI
`libsdl_jni.so`; native klibs carry the SDL3 static library and its linker
flags, so the final binary needs no extra link options. Keep your Kotlin version
in sync with the published klibs (built with Kotlin 2.4.0) — a different
Kotlin/Native version fails at the first SDL call with `IrLinkageError`.

## Quick start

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

## GPU

The SDL3 GPU API lives in `cn.enaium.sdl.SDLGPU`. A device owns every other GPU
object; each object releases itself with `close()`:

```kotlin
SDLGPU.createDevice().use { device ->
    SDL.createWindow("gpu", 800, 600).use { window ->
        device.claimWindow(window)

        val texture = device.createTexture(
            SDLGPUTextureCreateInfo(
                format = SDLGPUTextureFormat.R8G8B8A8_UNORM,
                usage = SDLGPUTextureUsage.SAMPLER,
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
  cancels when neither happened.
- **Passes** — `beginRenderPass(colorTargets)` returns an `SDLGPURenderPass`
  (pipelines, vertex/index buffers, samplers, storage, uniforms, draws);
  `beginComputePass(storageTextures, storageBuffers)` returns an
  `SDLGPUComputePass`.
- **Blit / copy** — `blit(SDLGPUBlitInfo)` scales a source region onto a
  destination region without a pipeline; `copyTextureToTexture(...)` copies
  between textures.
- **Textures** — `upload` writes CPU pixels into a subrectangle (the byte row
  stride is converted to SDL3's pixel-based `pixels_per_row`); `download` reads
  a region back as RGBA8, blocking on a fence; `adoptTexture(rawPtr,
  bytesPerPixel)` wraps a texture created elsewhere (e.g. `SDL_image`).
- **Pipelines** — `createGraphicsPipeline(...)`, `createComputePipeline(...)`,
  shaders from `createShader(code, format, stage, entryPoint, ...)`. The shader
  format must match the device (`device.shaderFormats`): MSL on Metal, SPIR-V
  on Vulkan, DXIL/DXBC on D3D12.
- `SDLGPUTextureCreateInfo.format` and render-pass color targets take an
  `SDLGPUTextureFormat` value, not an SDL pixel format.
- On macOS, selecting `SDL_HINT_GPU_DRIVER=vulkan` works without extra setup:
  when SDL cannot find the loader, the bindings retry Homebrew's
  `/opt/homebrew/lib` and `/usr/local/lib`. Installations elsewhere can point
  SDL at the loader with `SDL_VULKAN_LIBRARY`.

## Platform notes

- **macOS JVM** — start with `-XstartOnFirstThread` (AppKit/Cocoa main thread).
- **Native** — call `SDL.setMainReady()` before `SDL.init`. Required on Apple
  platforms, a harmless no-op on Linux/Windows.
- **Linux headless** — with no reachable display `SDL.init(VIDEO)` can block;
  set `SDL_VIDEO_DRIVER=dummy` (hint or environment variable) before init.
- **Android** — two supported styles: a Kotlin/Native app exporting `SDL_main`
  and launched by `org.libsdl.app.SDLActivity` (building it needs the NDK), or a
  pure Kotlin/JVM app that extends `SDLActivity`, returns `"sdl_jni"` from
  `getLibraries()` and overrides `main()` (no native code).

## Web (wasmJs)

Add the npm package and initialize it before the Kotlin module:

```bash
npm install @enaium/sdl-kmp
```

```html
<script type="module">
    import { initSdlKmp } from '@enaium/sdl-kmp';
    await initSdlKmp();          // instantiate SDL3
    await import('./index.mjs'); // Kotlin module; main() auto-runs
</script>
```

Bundlers resolve the bare specifier; a plain static page can use an import map.
`examples/sdl_renderer/browser` is a complete runnable page.

## Examples

The `examples/` directory contains standalone KMP modules that also serve as
API references:

- `examples/sdl_renderer` — bouncing box: renderer, textures, audio, input.
- `examples/sdl_gpu` — triangle through the SDL3 GPU API, entirely from
  `commonMain`.
- `examples/sdl_vulkan` — Vulkan triangle (an example-only LWJGL dependency on
  the JVM; a small C helper on native).
- `examples/sdl_opengl` — OpenGL 3.3 core triangle.
- `examples/sdl_opengl_es` — GLES 3.0 triangle (WebGL2 on wasm).
- Android apps: `examples/sdl_renderer/android`,
  `examples/sdl_renderer/android-jvm-app`, `examples/sdl_gpu/android`,
  `examples/sdl_opengl_es/android`.

Build and run commands: see [AGENTS.md](AGENTS.md).

## License

MIT. The bundled SDL3 submodule is licensed under the
[zlib license](https://github.com/libsdl-org/SDL/blob/main/LICENSE.txt).
