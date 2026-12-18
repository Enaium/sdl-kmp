/*
 * Copyright (c) 2026 Enaium
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package cn.enaium.sdl

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Tests that exercise Windows-only backends (win32 video, WASAPI audio,
 * Direct3D 12 / Vulkan GPU, Win32 clipboard) on the MinGW x64 target.
 */
class SDLWindowsTest {

    @Test
    fun videoDriverAndDisplayEnumerationRepeated() {
        SDL.setMainReady()
        assertTrue(SDL.setHint("SDL_VIDEO_DRIVER", "windows"))
        assertTrue(SDL.init(SDLInitFlags.VIDEO), "SDL_Init(VIDEO) failed: ${SDL.error()}")
        assertEquals("windows", SDL.getCurrentVideoDriver())

        val count = SDL.numDisplays
        assertTrue(count >= 1, "expected at least one display, got $count")
        val displays = (0 until count).map { SDL.getDisplay(it) }
        for (display in displays) {
            assertTrue(display.id != 0)
            assertNotNull(display.name)
            assertTrue(display.bounds.width > 0 && display.bounds.height > 0)
            assertTrue(display.currentMode.width > 0 && display.currentMode.height > 0)
            assertTrue(display.desktopMode.width > 0 && display.desktopMode.height > 0)
        }
        assertEquals(count, displays.map { it.id }.distinct().size)
        assertTrue(displays.any { it.primary })

        // Regression: every SDL_GetDisplays call returns a fresh array that
        // SDL allocated with SDL_malloc. Releasing it with nativeHeap.free
        // corrupted the heap on Windows (different allocators) and crashed
        // within a few calls.
        repeat(2000) { i ->
            assertEquals(count, SDL.numDisplays)
            val display = SDL.getDisplay(i % count)
            assertTrue(display.id != 0)
            assertTrue(display.bounds.width > 0)
        }
        val primary = SDL.getPrimaryDisplay()
        assertTrue(primary.primary)
        assertTrue(displays.any { it.id == primary.id })

        SDL.quit()
        assertTrue(SDL.init(SDLInitFlags.VIDEO), "second SDL_Init(VIDEO) failed: ${SDL.error()}")
        assertEquals(count, SDL.numDisplays)
        SDL.quit()
    }

    @Test
    fun audioDevicesAndDefaultStream() {
        SDL.setMainReady()
        assertTrue(SDL.init(SDLInitFlags.AUDIO), "SDL_Init(AUDIO) failed: ${SDL.error()}")

        val playback = SDL.audioPlaybackDevices
        val recording = SDL.audioRecordingDevices
        assertTrue(playback.isNotEmpty(), "expected at least one WASAPI playback device")
        repeat(500) {
            assertEquals(playback, SDL.audioPlaybackDevices)
            assertEquals(recording, SDL.audioRecordingDevices)
        }
        val names = playback.mapNotNull { SDL.getAudioDeviceName(it) }
        assertTrue(names.isNotEmpty(), "expected playback device names")

        val spec = SDLAudioSpec(format = SDLAudioFormat.S16, channels = 2, freq = 48000)

        // Device-level pause/resume acts on the logical device ID.
        SDL.openAudioDevice(SDLAudioDeviceID.DEFAULT_PLAYBACK, spec).use { device ->
            assertTrue(device.id != 0)
            device.pause()
            assertTrue(SDL.isAudioDevicePaused(device.id))
            SDL.resumeAudioDevice(device.id)
            assertTrue(!SDL.isAudioDevicePaused(device.id))
        }

        SDL.openAudioDeviceStream(SDLAudioDeviceID.DEFAULT_PLAYBACK, spec).use { stream ->
            // ~100 ms of silence, then exercise pause/resume transitions.
            assertTrue(stream.putData(ByteArray(48000 / 10 * 2 * 2)))
            stream.resume()
            assertTrue(!stream.devicePaused)
            stream.pause()
            assertTrue(stream.devicePaused)
            stream.resume()
            assertTrue(!stream.devicePaused)
            stream.flush()
        }
        SDL.quit()
    }

    @Test
    fun clipboardRoundTrip() {
        SDL.setMainReady()
        assertTrue(SDL.init(SDLInitFlags.VIDEO), "SDL_Init(VIDEO) failed: ${SDL.error()}")
        val text = "sdl-kmp windows clipboard"
        if (SDL.setClipboardText(text)) {
            assertEquals(text, SDL.getClipboardText())
        } else {
            // Session 0/SSH may have no clipboard access; must not crash.
            SDL.getClipboardText()
        }
        SDL.quit()
    }

    @Test
    fun windowRenderer() {
        SDL.setMainReady()
        assertTrue(SDL.setHint("SDL_VIDEO_DRIVER", "windows"))
        assertTrue(SDL.init(SDLInitFlags.VIDEO), "SDL_Init(VIDEO) failed: ${SDL.error()}")
        SDL.createWindow("sdl-kmp windows test", 320, 240).use { window ->
            assertEquals("sdl-kmp windows test", window.title)
            assertEquals(SDLPoint(320, 240), window.sizeInPixels)
            SDL.createRenderer(window).use { renderer ->
                assertNotNull(renderer.name)
                renderer.drawColor = SDLColor(255, 0, 0, 255)
                assertTrue(renderer.clear())
                renderer.drawColor = SDLColor(0, 255, 0, 255)
                assertTrue(renderer.fillRect(10, 10, 50, 50))
                renderer.present()
            }
        }
        SDL.quit()
    }

    @Test
    fun cameraSensorHapticLists() {
        SDL.setMainReady()
        assertTrue(SDL.init(0), "SDL_Init(0) failed: ${SDL.error()}")

        if (SDL.initSubSystem(SDLInitFlags.CAMERA)) {
            repeat(200) {
                for (id in SDLCameras.devices) {
                    SDLCameras.getDeviceName(id)
                    SDLCameras.getDevicePosition(id)
                    SDLCameras.getSupportedFormats(id)
                }
            }
        }
        if (SDL.initSubSystem(SDLInitFlags.SENSOR)) {
            repeat(200) {
                for (id in SDLSensors.devices) {
                    SDLSensors.getDeviceName(id)
                    SDLSensors.getDeviceType(id)
                }
            }
        }
        if (SDL.initSubSystem(SDLInitFlags.HAPTIC)) {
            repeat(200) {
                for (id in SDLHaptics.devices) {
                    SDLHaptics.getDeviceName(id)
                }
            }
        }
        SDL.quit()
    }

    @Test
    fun gpuDevices() {
        SDL.setMainReady()
        assertTrue(SDL.setHint("SDL_VIDEO_DRIVER", "windows"))
        assertTrue(SDL.init(SDLInitFlags.VIDEO), "SDL_Init(VIDEO) failed: ${SDL.error()}")

        val drivers = SDLGPU.drivers
        assertTrue(drivers.isNotEmpty(), "expected at least one GPU driver")

        // Default request (all supported shader formats) picks Direct3D 12 here.
        val device = assertNotNull(SDLGPU.createDevice(), "SDL_CreateGPUDevice failed: ${SDL.error()}")
        device.use { assertTrue(it.shaderFormats != 0) }

        // Requesting only shader formats our shaders actually ship forces a
        // compatible backend (Vulkan when Direct3D 12 is the default driver).
        if ("vulkan" in drivers) {
            val vulkan = assertNotNull(
                SDLGPU.createDevice(shaderFormats = SDLGPUShaderFormat.SPIRV),
                "Vulkan GPU device creation failed: ${SDL.error()}",
            )
            vulkan.use { assertEquals(SDLGPUShaderFormat.SPIRV, it.shaderFormats) }
        }
        SDL.quit()
    }
}
