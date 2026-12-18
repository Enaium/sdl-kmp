# AGENTS.md — project & build guide

Repository facts, build system, publishing and CI for maintainers and coding
agents. User-facing documentation lives in [README.md](README.md).

## Layout

```
sdl-kmp/                  the library
  src/commonMain          public API (expect / interfaces)
  src/jvmMain             JNI actuals (cn.enaium.sdl.Jni declares the natives)
  src/nativeMain          cinterop actuals + Kotlin/Native helpers
  src/wasmJsMain          Emscripten-module actuals
  src/nativeInterop       cinterop definition (sdl.def) + helper header
  native/                 C helpers merged into the embedded libSDL3.a
  wasm/                   sdl_wasm_shim.c, sdl_kmp_glue.js, Emscripten overrides
jni/                      JNI bridge (C++), CMakeLists.txt, per-OS Gradle modules
jni/android-jvm           the :android-jvm project (SDL's android-project Java
                          layer + libsdl_jni.so, published as the Android AAR)
examples/                 standalone KMP example modules (renderer, gpu, gl, vulkan)
benchmarks/               SDL_Renderer / SDL_GPU benchmark harness
bench/cpp                 plain-C++ SDL3 counterpart for the benchmark
SDL/                      SDL3 submodule (pinned release, unmodified)
```

Three implementations of one common API:

- **JVM** — `jni/` is built with CMake into `libsdl_jni` and packaged per
  OS/arch by the `jni/jvm/*` Gradle modules (`sdl-kmp-jni-jvm-{os}-{arch}`),
  which `sdl-kmp` depends on at runtime. `NativeLoader` extracts and loads the
  matching binary.
- **Native** — `sdl-kmp/build.gradle.kts` compiles the SDL3 static library for
  each target with CMake (`sdl-kmp/native/CMakeLists.txt`) and embeds it in the
  cinterop klib (`sdl.def` records the platform linker options).
- **wasmJs** — SDL3 is compiled with Emscripten into a standalone
  `sdl_wasm.js`/`sdl_wasm.wasm` module; `sdl_kmp_glue.js` bridges it to the
  Kotlin actuals. Module + glue are published as the `@enaium/sdl-kmp` npm
  package.
- **Android JVM** — the `sdl-kmp` Android target resolves through
  `sdl-kmp-android` + `sdl-kmp-android-jvm`, which carry the Kotlin bindings,
  SDL's `android-project` Java layer and the per-ABI `libsdl_jni.so`.

## Versioning

`<this library>-fixed.<pinned SDL release>`, e.g. `1.0.17-fixed.3.4.22`, in
`build.gradle.kts`. The same string is used for Maven and npm. The `SDL`
submodule pointer is the exact upstream commit; the wrapper version changes
independently.

## Toolchains

| Target | Built on | Requirement |
|---|---|---|
| macOS/iOS/tvOS | macOS | Xcode command line tools |
| linuxX64 | Linux | X11/Wayland/audio dev packages (below) |
| linuxArm64 | Linux aarch64, or x86_64 with `aarch64-linux-gnu-gcc/g++` | |
| mingwX64 | Linux with `x86_64-w64-mingw32-gcc`, or macOS with Homebrew `mingw-w64` | |
| androidNative* | any host with an Android NDK | `$ANDROID_HOME/ndk/<ver>` (or `ANDROID_SDK_ROOT` / `local.properties` `sdk.dir`) |
| wasmJs | any host with the Emscripten SDK | `-Pwasm.emsdk=<emsdk>` (e.g. `$HOME/emsdk`) |
| JVM/JNI | current host | CMake, C/C++ compiler, JDK 21 |

`canBuildNativeTarget()` in `sdl-kmp/build.gradle.kts` gates per-host SDL
builds; tasks for targets that cannot be built on the current host are skipped.

Linux system packages (Debian/Ubuntu):

```bash
sudo apt-get install -y \
  libx11-dev libxext-dev libxcursor-dev libxi-dev libxfixes-dev \
  libxrandr-dev libxrender-dev libxss-dev libxtst-dev \
  libwayland-dev libwayland-bin libxkbcommon-dev libegl-dev libdecor-0-dev \
  libpipewire-0.3-dev libpulse-dev libasound2-dev \
  gcc-mingw-w64-x86-64 g++-mingw-w64-x86-64 \
  gcc-aarch64-linux-gnu g++-aarch64-linux-gnu
```

Without the PipeWire/Pulse/ALSA packages the klib falls back to X11 and has no
audio drivers.

## Build & test

```bash
./gradlew :sdl-kmp:compileKotlinJvm :sdl-kmp:compileKotlinMacosArm64
./gradlew :sdl-kmp:compileKotlinWasmJs
./gradlew :jni-jvm-darwin-aarch64:buildJniLibrary
./gradlew :sdl-kmp:linkWasmSdl -Pwasm.emsdk="$HOME/emsdk"

# Tests (host platform)
./gradlew :sdl-kmp:jvmTest
./gradlew :sdl-kmp:macosArm64Test      # macOS
./gradlew :sdl-kmp:linuxX64Test        # Linux
# Native tests shared by all native targets: sdl-kmp/src/nativeTest (plus
# target-specific src/<target>Test, e.g. src/mingwX64Test for Windows-only
# win32/WASAPI/D3D12 tests). Cross-compile the Windows test binary on
# macOS/Linux (Homebrew mingw-w64) and run it on a Windows host:
./gradlew :sdl-kmp:linkDebugTestMingwX64

# Android AAR
./gradlew :android-jvm:assembleDebug
```

## Publishing

Maven Central artifacts: metadata + JVM + Apple klibs, the per-OS JNI
artifacts, the linuxX64/linuxArm64/mingwX64 klibs, the four androidNative
klibs, and the Android AARs. npm publishes only `@enaium/sdl-kmp`.

Local publishing:

```bash
./gradlew :sdl-kmp:publishToMavenLocal
./gradlew :jni-jvm-darwin-aarch64:publishToMavenLocal :jni-jvm-darwin-x86_64:publishToMavenLocal  # macOS
./gradlew :jni-jvm-linux-x86_64:publishToMavenLocal                                                # Linux
./gradlew :jni-jvm-linux-aarch64:publishToMavenLocal                                               # Linux aarch64
./gradlew :jni-jvm-windows-x86_64:publishToMavenLocal                                              # Windows/MinGW
./gradlew :android-jvm:publishToMavenLocal                                                         # SDK + NDK

# npm package (staged in sdl-kmp/build/npm)
./gradlew :sdl-kmp:assembleWasmNpm
./gradlew :sdl-kmp:publishWasmNpm -Pnpm.publish.key=<token>
```

Credentials:

- Maven Central: `mavenCentralUsername` / `mavenCentralPassword` (Gradle
  properties), signing key via `signing.keyId`, `signing.secretKeyRingFile`,
  `signing.password`.
- npm: `npm.publish.key` in `~/.gradle/gradle.properties` (or
  `-Pnpm.publish.key=<token>`). `.npmrc` is written next to the staged package
  and reads `NODE_AUTH_TOKEN`; the token is never committed.

## CI

- `.github/workflows/test.yml` (manual) — macOS: all Apple klibs + darwin JNI
  artifacts, JVM/native tests, headless examples, benchmark link; Linux:
  linuxX64/linuxArm64/mingwX64 klibs, linux JNI artifacts, tests, headless
  example, benchmark link; Windows: native MinGW JNI artifact + JVM tests;
  Android: NDK, four androidNative klibs, example APKs; Web: Emscripten, wasmJs
  klib, browser example.
- `.github/workflows/publish.yml` (manual) — Maven Central only: metadata/JVM/
  Apple klibs + `sdl-kmp-jni-jvm-darwin-*` from `macos-latest`, Linux +
  mingwX64 klibs + `sdl-kmp-jni-jvm-linux-*` from `ubuntu-latest`, the Windows
  JNI artifact from `windows-latest`, and the androidNative klibs + AARs from
  `ubuntu-latest`. npm is **not** published from CI.

Secrets: `MAVEN_CENTRAL_USERNAME`, `MAVEN_CENTRAL_PASSWORD`, `SIGNING_KEY`
(base64 keyring), `SIGNING_KEY_ID`, `SIGNING_PASSWORD`.

## Examples

```bash
# JVM (pass SDL_VIDEO_DRIVER=dummy for headless)
./gradlew :examples:sdl_renderer:jvmRun
./gradlew :examples:sdl_gpu:jvmRun
./gradlew :examples:sdl_vulkan:jvmRun
./gradlew :examples:sdl_opengl:jvmRun
./gradlew :examples:sdl_opengl_es:jvmRun

# Native
./gradlew :examples:sdl_renderer:runDebugExecutableMacosArm64
./gradlew :examples:sdl_renderer:runDebugExecutableLinuxX64
./gradlew :examples:sdl_gpu:runDebugExecutableMacosArm64
./gradlew :examples:sdl_vulkan:runDebugExecutableLinuxX64

# Android (SDK 36; the Kotlin/Native apps also need the NDK)
./gradlew :examples:sdl_renderer:android:assembleDebug
./gradlew :examples:sdl_renderer:android-jvm-app:assembleDebug
./gradlew :examples:sdl_gpu:android:assembleDebug
./gradlew :examples:sdl_opengl_es:android:assembleDebug
```

`examples/sdl_renderer/browser` is the wasmJs runner; it consumes the npm
package, and `browser-node-test.mjs` runs the demo headlessly in Node.

## Benchmarks

`:benchmarks` measures the bindings, not the demo: one deterministic
simulation (flat arrays), once through `SDL_Renderer` and once through the
SDL_GPU API. Buckets: `sim` (simulation), `submit` (CPU draw cost), `wait`
(swapchain); wall-clock FPS is compositor-bound.

```bash
./gradlew :benchmarks:jvmRun -PbenchArgs="-squares 10000 -collisions -frames 600"
./gradlew :benchmarks:linkReleaseExecutableMacosArm64
./benchmarks/build/bin/macosArm64/releaseExecutable/benchmarks.kexe -squares 10000 -collisions -frames 600

# Options: -variant renderer|gpu|all, -squares N, -frames N, -warmup N,
#          -width/-height, -collisions (uniform-grid square collisions),
#          -batched (one SDL_RenderGeometryRaw call per frame), -verify,
#          -shot <file.bmp>, -gpu-driver <name>
```

`bench/cpp/sdl_bench.cpp` is the plain-SDL3 counterpart (same simulation, same
two draw paths, same `BENCH_RESULT` lines):

```bash
clang++ -O2 -std=c++17 -ISDL/include bench/cpp/sdl_bench.cpp \
  sdl-kmp/build/native/macosArm64/libSDL3.a \
  -framework Foundation -framework CoreVideo -framework CoreGraphics \
  -framework QuartzCore -framework Metal -framework CoreAudio \
  -framework AudioToolbox -framework AVFoundation -framework CoreMedia \
  -framework ForceFeedback -framework Security -framework Cocoa \
  -framework Carbon -framework IOKit -framework GameController \
  -framework CoreBluetooth -framework UserNotifications \
  -weak_framework CoreHaptics -weak_framework UniformTypeIdentifiers \
  -o /tmp/sdl_bench
/tmp/sdl_bench -squares 10000 -collisions -frames 600
```

Last measurement (macOS arm64, 10k squares with collisions, 600 frames,
1280x720; CPU per frame, `sim` + `submit`):

| Draw path | C++ | Kotlin/Native | JVM |
|---|---|---|---|
| per-square | 3.45–3.87 ms | 3.87–4.00 ms | 3.94–3.98 ms |
| batched | 2.42–2.82 ms | 3.00–3.22 ms | 2.94–3.09 ms |

End to end all three sit at 8.33 ms/frame (120 FPS, compositor-bound). Hot
paths are benchmark-local: the collision grid is written with explicit loops,
and the JNI draw/upload paths pin arrays (`GetPrimitiveArrayCritical`) instead
of copying.

## Invariants & gotchas

- The `SDL` submodule is built unmodified; there are no local SDL patches.
- `SDLGPUTextureCreateInfo.format` and render-pass color targets use
  `SDLGPUTextureFormat` values (not `SDL_PixelFormat`).
- Enum-like constants in `commonMain` must match the SDL 3.4.22 numeric values:
  the JVM passes them through to SDL, while the native actuals map them
  symbolically. Check new constants against `SDL/include/SDL3/*.h`.
- JNI: every `external fun` in `sdl-kmp/src/jvmMain/.../Jni.kt` must have a
  matching `SDLJNI_NAME(name)` export with the same arity/types. Arrays that
  are large (vertices, uploads) should be pinned, not copied.
- `Jni.onEventWatch` / `onDialogCallback` / `onLogOutput` are looked up by name
  from C; the Android consumer rules keep `cn.enaium.sdl.Jni`.
- wasm: SDL3 returns `true` on success; the shim must not treat it as an SDL2
  status code. `long long` parameters/returns surface as BigInt in JS, so shim
  functions exposed to Kotlin must use `int`.
- Gradle tasks that consume generated native output must declare it as an input
  (`linkWasmSdl`: shim, CMakeLists, `emscripten_overrides.js`, `libSDL3.a`;
  `PrepareJniLibsTask`: `../build/bin`), otherwise outputs go stale.
- macOS GPU: SDL only searches dyld paths for the Vulkan loader; the bindings
  retry `/opt/homebrew/lib` and `/usr/local/lib`. Other installs set
  `SDL_VULKAN_LIBRARY`.
- User-facing facts (platform support, install, API contracts) belong in
  README.md; build/publishing/CI details belong here.
