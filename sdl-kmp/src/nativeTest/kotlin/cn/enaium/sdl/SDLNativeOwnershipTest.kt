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
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Regression tests for SDL-allocated memory crossing the cinterop boundary.
 *
 * SDL3 hands out arrays (SDL_GetDisplays, SDL_GetAudioPlaybackDevices,
 * SDL_GetJoysticks, SDL_GetTouchFingers, ...) allocated with SDL_malloc;
 * they must be released with SDL_free, not Kotlin/Native's nativeHeap.free.
 * On Windows the two allocators are different CRT heaps, and freeing across
 * them corrupts the heap. Repeated calls make a mismatch fail loudly.
 */
class SDLNativeOwnershipTest {

    @Test
    fun displayEnumerationRepeated() {
        SDL.setMainReady()
        assertTrue(SDL.setHint("SDL_VIDEO_DRIVER", "dummy"))
        assertTrue(SDL.init(SDLInitFlags.VIDEO), "SDL_Init(VIDEO) failed: ${SDL.error()}")

        val count = SDL.numDisplays
        assertTrue(count >= 1, "expected at least one display, got $count")
        val first = SDL.getDisplay(0)
        assertTrue(first.id != 0)
        assertTrue(first.bounds.width > 0 && first.bounds.height > 0)
        assertTrue(first.currentMode.width > 0 && first.currentMode.height > 0)
        assertTrue((0 until count).any { SDL.getDisplay(it).primary })

        // SDL_GetDisplays allocates a fresh array on every call.
        repeat(1000) { i ->
            assertEquals(count, SDL.numDisplays)
            val display = SDL.getDisplay(i % count)
            assertTrue(display.id != 0)
            assertTrue(display.usableBounds.width > 0)
        }
        assertTrue(SDL.getPrimaryDisplay().id != 0)

        SDL.quit()
    }

    @Test
    fun audioDeviceListsRepeated() {
        SDL.setMainReady()
        assertTrue(SDL.setHint("SDL_AUDIO_DRIVER", "dummy"))
        assertTrue(SDL.init(SDLInitFlags.AUDIO), "SDL_Init(AUDIO) failed: ${SDL.error()}")

        val playback = SDL.audioPlaybackDevices
        val recording = SDL.audioRecordingDevices
        assertTrue(playback.isNotEmpty(), "dummy driver should expose a playback device")
        assertTrue(recording.isNotEmpty(), "dummy driver should expose a recording device")

        repeat(500) {
            val p = SDL.audioPlaybackDevices
            val r = SDL.audioRecordingDevices
            assertEquals(playback, p)
            assertEquals(recording, r)
        }
        for (id in playback) SDL.getAudioDeviceName(id)
        for (id in recording) SDL.getAudioDeviceName(id)

        val spec = SDLAudioSpec(format = SDLAudioFormat.S16, channels = 1, freq = 48000)

        // Device-level control uses the logical device ID returned by openAudioDevice.
        SDL.openAudioDevice(SDLAudioDeviceID.DEFAULT_PLAYBACK, spec).use { device ->
            assertTrue(device.id != 0)
            assertFalse(device.isRecording)
            device.pause()
            assertTrue(SDL.isAudioDevicePaused(device.id))
            device.resume()
            assertFalse(SDL.isAudioDevicePaused(device.id))
            SDL.pauseAudioDevice(device.id)
            assertTrue(SDL.isAudioDevicePaused(device.id))
            SDL.resumeAudioDevice(device.id)
            assertFalse(SDL.isAudioDevicePaused(device.id))
            assertTrue(device.format.freq > 0)
        }

        // Stream ownership controls its own (internally created) device.
        SDL.openAudioDeviceStream(SDLAudioDeviceID.DEFAULT_PLAYBACK, spec).use { stream ->
            assertTrue(stream.putData(ByteArray(4800) { 1 }))
            stream.resume()
            assertFalse(stream.devicePaused)
            stream.pause()
            assertTrue(stream.devicePaused)
            stream.resume()
            assertFalse(stream.devicePaused)
            stream.flush()
        }

        SDL.quit()
    }

    @Test
    fun inputDeviceListsRepeated() {
        SDL.setMainReady()
        assertTrue(SDL.setHint("SDL_VIDEO_DRIVER", "dummy"))
        assertTrue(
            SDL.init(SDLInitFlags.VIDEO or SDLInitFlags.JOYSTICK or SDLInitFlags.GAMEPAD),
            "SDL_Init failed: ${SDL.error()}",
        )

        repeat(500) {
            SDL.joysticks
            SDL.gamepads
            SDL.touchDevices
        }
        for (id in SDL.touchDevices) {
            SDL.getTouchDeviceName(id)
            SDL.getTouchDeviceType(id)
            SDL.getTouchFingers(id)
        }

        SDL.quit()
    }

    @Test
    fun ioStreamsAndProperties() {
        SDL.setMainReady()
        assertTrue(SDL.init(0), "SDL_Init(0) failed: ${SDL.error()}")

        val payload = "sdl-kmp io test payload 1234567890".encodeToByteArray()

        // Memory streams: SDL owns a private copy of the buffer.
        SDLIO.fromConstMem(payload)?.use { stream ->
            assertEquals(payload.size, stream.size())
            assertEquals(0, stream.tell())
            assertContentEquals(payload, stream.read(payload.size))
            assertEquals(payload.size, stream.tell())
            assertEquals(0, stream.seek(0, SDLIOWhence.SET))
            assertContentEquals(payload.copyOfRange(0, 4), stream.read(4))
            assertEquals(4, stream.seek(4, SDLIOWhence.SET))
            assertContentEquals(payload.copyOfRange(4, 8), stream.read(4))
            assertEquals(payload.size, stream.seek(0, SDLIOWhence.END))
            assertEquals(payload.size, stream.tell())
            assertEquals(0, stream.read(1).size)
        }
        SDLIO.fromMem(ByteArray(16))?.use { stream ->
            val data = byteArrayOf(1, 2, 3, 4, 5)
            assertEquals(data.size, stream.write(data))
            assertEquals(0, stream.seek(0, SDLIOWhence.SET))
            assertContentEquals(data, stream.read(data.size))
        }

        // loadFile(stream) consumes and closes the stream.
        val stream = SDLIO.fromConstMem(payload)!!
        assertContentEquals(payload, SDLIO.loadFile(stream))
        assertEquals(0L, stream.ptr)

        // Properties.
        val props = SDLProperties.create()
        assertTrue(props != 0uL)
        try {
            assertTrue(SDLProperties.setStringProperty(props, "str", "value"))
            assertEquals("value", SDLProperties.getStringProperty(props, "str"))
            assertTrue(SDLProperties.setProperty(props, "num", 42L))
            assertEquals(42L, SDLProperties.getProperty(props, "num", 0L))
            assertTrue(SDLProperties.hasProperty(props, "str"))
            assertTrue(SDLProperties.deleteProperty(props, "str"))
            assertFalse(SDLProperties.hasProperty(props, "str"))
            assertEquals(7L, SDLProperties.getProperty(props, "missing", 7L))
        } finally {
            SDLProperties.destroy(props)
        }

        SDL.quit()
    }

    @Test
    fun filesystemPathsAndFiles() {
        SDL.setMainReady()
        assertTrue(SDL.init(0), "SDL_Init(0) failed: ${SDL.error()}")

        assertNotNull(SDL.basePath)
        assertNotNull(SDL.getUserFolder(SDLFolder.HOME))
        val pref = SDL.getPrefPath("sdl-kmp", "native-test")
        assertNotNull(pref)
        assertTrue(SDL.createDirectory(pref))

        val file = pref + "payload.bin"
        val payload = ByteArray(4096) { (it * 31).toByte() }
        SDLIO.openFile(file, "wb")?.use { stream ->
            assertEquals(payload.size, stream.write(payload))
            assertTrue(stream.flush())
        }
        val loaded = SDLIO.loadFile(file)
        assertNotNull(loaded)
        assertContentEquals(payload, loaded)

        val renamed = pref + "payload-renamed.bin"
        assertTrue(SDL.renamePath(file, renamed))
        assertContentEquals(payload, SDLIO.loadFile(renamed))
        assertTrue(SDL.removePath(renamed))

        SDL.quit()
    }

    @Test
    fun clipboardRoundTrip() {
        SDL.setMainReady()
        assertTrue(SDL.setHint("SDL_VIDEO_DRIVER", "dummy"))
        assertTrue(SDL.init(SDLInitFlags.VIDEO or SDLInitFlags.EVENTS), "SDL_Init failed: ${SDL.error()}")
        val text = "sdl-kmp clipboard roundtrip"
        if (SDL.setClipboardText(text)) {
            assertEquals(text, SDL.getClipboardText())
        } else {
            // No clipboard implementation (e.g. dummy video driver).
            SDL.getClipboardText()
        }
        SDL.quit()
    }

    @Test
    fun logCallback() {
        val messages = mutableListOf<String>()
        SDLLog.setOutputFunction { priority, category, message ->
            messages.add("$priority:$category:$message")
        }
        try {
            SDLLog.setPriority(SDLLogCategory.APPLICATION, SDLLogPriority.INFO)
            SDLLog.info("native-log-roundtrip")
        } finally {
            SDLLog.setOutputFunction(null)
            SDLLog.resetPriorities()
        }
        assertTrue(
            messages.any { it.contains("native-log-roundtrip") },
            "expected log callback to receive the message, got $messages",
        )
    }

    @Test
    fun surfaceAndTextureWriteBack() {
        SDL.setMainReady()
        assertTrue(SDL.setHint("SDL_VIDEO_DRIVER", "dummy"))
        assertTrue(SDL.init(SDLInitFlags.VIDEO), "SDL_Init(VIDEO) failed: ${SDL.error()}")

        fun littleEndian(value: Int) = byteArrayOf(
            value.toByte(),
            (value shr 8).toByte(),
            (value shr 16).toByte(),
            (value shr 24).toByte(),
        )
        fun readPixel(bytes: ByteArray, offset: Int): Int =
            (bytes[offset].toInt() and 0xFF) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 3].toInt() and 0xFF) shl 24)

        val format = SDLPixelFormat.RGBA8888
        val green = SDL.mapRGBA(format, 0, 255, 0, 255)
        val redPixel = SDL.mapRGBA(format, 255, 0, 0, 255)

        SDL.createWindow("writeback test", 64, 64).use { window ->
            SDL.createRenderer(window).use { renderer ->
                SDL.createSurface(4, 4, format).use { surface ->
                    assertTrue(surface.lock())
                    littleEndian(green).copyInto(surface.pixels, 0)
                    surface.unlock()

                    assertTrue(surface.lock())
                    assertContentEquals(
                        littleEndian(green),
                        surface.pixels.copyOfRange(0, 4),
                    )
                    surface.unlock()

                    assertTrue(surface.fillRect(SDLRect(1, 1, 1, 1), SDLColor(255, 0, 0, 255)))
                    assertTrue(surface.lock())
                    val offset = surface.pitch + 4
                    assertEquals(redPixel, readPixel(surface.pixels, offset))
                    surface.unlock()
                }

                val texture = renderer.createTexture(
                    format = format,
                    access = SDLTextureAccess.STREAMING,
                    width = 4,
                    height = 4,
                )
                try {
                    val lock = texture.lock(null)
                    assertNotNull(lock)
                    for (y in 0 until 4) {
                        for (x in 0 until 4) {
                            littleEndian(green).copyInto(lock.pixels, y * lock.pitch + x * 4)
                        }
                    }
                    texture.unlock()

                    renderer.drawColor = SDLColor(0, 0, 0, 255)
                    assertTrue(renderer.clear())
                    assertTrue(renderer.renderTexture(texture, dst = SDLFRect(0f, 0f, 4f, 4f)))
                    renderer.present()

                    val shot = renderer.renderReadPixels(SDLRect(0, 0, 4, 4))
                    assertNotNull(shot)
                    shot.use {
                        assertEquals(4, it.width)
                        assertEquals(4, it.height)
                        assertTrue(it.lock())
                        val value = readPixel(it.pixels, 0)
                        val color = SDL.getRGBA(it.format, value)
                        it.unlock()
                        assertTrue(
                            color.g > 180 && color.r < 80 && color.b < 80,
                            "expected green texture pixel, got $color (format=0x${it.format.toString(16)})",
                        )
                    }
                } finally {
                    texture.close()
                }
            }
        }
        SDL.quit()
    }

    @Test
    fun threadsAndSynchronization() {
        val mutex = SDLThreads.createMutex()
        assertNotNull(mutex)
        val semaphore = SDLThreads.createSemaphore(0)
        assertNotNull(semaphore)

        var counter = 0
        val workers = 4
        val threads = (0 until workers).map { index ->
            val thread = SDLThreads.createThread("sdl-kmp-worker-$index") {
                repeat(1000) {
                    mutex.lock()
                    counter++
                    mutex.unlock()
                }
                semaphore.post()
            }
            assertNotNull(thread)
            thread
        }
        repeat(workers) {
            assertTrue(semaphore.waitTimeout(10_000), "worker did not finish in time")
        }
        for (thread in threads) {
            assertEquals(0, thread.wait())
            thread.close()
        }
        assertEquals(workers * 1000, counter)

        semaphore.close()
        mutex.close()
    }
}
