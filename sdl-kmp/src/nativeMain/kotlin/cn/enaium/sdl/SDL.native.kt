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

@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.experimental.ExperimentalNativeApi::class)

package cn.enaium.sdl

import kotlinx.cinterop.*
import sdl3.*
import platform.posix.memcpy
import cnames.structs.SDL_Gamepad
import cnames.structs.SDL_GLContextState
import cnames.structs.SDL_Joystick
import cnames.structs.SDL_Renderer
import cnames.structs.SDL_Window


private fun CPointer<ByteVar>.toKStringOrNull(): String? = toKString()

/** The host byte order via Kotlin/Native's API. */
internal actual val hostIsLittleEndian: Boolean = kotlin.native.Platform.isLittleEndian

// =========================================================================
// Native (cinterop) window
// =========================================================================

internal class NativeSDLWindow internal constructor(raw: CPointer<SDL_Window>?) : SDLWindow {

    internal var raw: CPointer<SDL_Window>? = raw

    override val ptr: Long
        get() = raw?.rawValue?.toLong() ?: 0L

    internal fun check(): CPointer<SDL_Window> =
        raw ?: throw IllegalStateException("SDL window is closed")

    override val id: Int
        get() = SDL_GetWindowID(check()).toInt()

    override var title: String
        get() = SDL_GetWindowTitle(check())?.toKString() ?: ""
        set(value) {
            SDL_SetWindowTitle(check(), value)
        }

    override var size: SDLPoint
        get() = memScoped {
            val w = alloc<IntVar>()
            val h = alloc<IntVar>()
            SDL_GetWindowSize(check(), w.ptr, h.ptr)
            SDLPoint(w.value, h.value)
        }
        set(value) {
            SDL_SetWindowSize(check(), value.x, value.y)
        }

    override val flags: ULong
        get() = SDL_GetWindowFlags(check())

    override var position: SDLPoint
        get() = memScoped {
            val x = alloc<IntVar>()
            val y = alloc<IntVar>()
            SDL_GetWindowPosition(check(), x.ptr, y.ptr)
            SDLPoint(x.value, y.value)
        }
        set(value) {
            SDL_SetWindowPosition(check(), value.x, value.y)
        }

    override val sizeInPixels: SDLPoint
        get() = memScoped {
            val w = alloc<IntVar>()
            val h = alloc<IntVar>()
            SDL_GetWindowSizeInPixels(check(), w.ptr, h.ptr)
            SDLPoint(w.value, h.value)
        }

    override val displayId: Int
        get() = SDL_GetDisplayForWindow(check()).toInt()

    override var opacity: Float
        get() = SDL_GetWindowOpacity(check())
        set(value) {
            SDL_SetWindowOpacity(check(), value)
        }

    override var fullscreen: Boolean
        get() = (flags and SDLWindowFlags.FULLSCREEN) != 0uL
        set(value) {
            SDL_SetWindowFullscreen(check(), value)
        }

    override var bordered: Boolean
        get() = (flags and SDLWindowFlags.BORDERLESS) == 0uL
        set(value) {
            SDL_SetWindowBordered(check(), value)
        }

    override var resizable: Boolean
        get() = (flags and SDLWindowFlags.RESIZABLE) != 0uL
        set(value) {
            SDL_SetWindowResizable(check(), value)
        }

    override var alwaysOnTop: Boolean
        get() = (flags and SDLWindowFlags.ALWAYS_ON_TOP) != 0uL
        set(value) {
            SDL_SetWindowAlwaysOnTop(check(), value)
        }

    override var mouseGrab: Boolean
        get() = SDL_GetWindowMouseGrab(check())
        set(value) {
            SDL_SetWindowMouseGrab(check(), value)
        }

    override var keyboardGrab: Boolean
        get() = SDL_GetWindowKeyboardGrab(check())
        set(value) {
            SDL_SetWindowKeyboardGrab(check(), value)
        }

    override var relativeMouseMode: Boolean
        get() = SDL_GetWindowRelativeMouseMode(check())
        set(value) {
            SDL_SetWindowRelativeMouseMode(check(), value)
        }

    override var minimumSize: SDLPoint?
        get() = memScoped {
            val w = alloc<IntVar>()
            val h = alloc<IntVar>()
            if (!SDL_GetWindowMinimumSize(check(), w.ptr, h.ptr) || (w.value == 0 && h.value == 0)) {
                null
            } else {
                SDLPoint(w.value, h.value)
            }
        }
        set(value) {
            if (value == null) {
                SDL_SetWindowMinimumSize(check(), 0, 0)
            } else {
                SDL_SetWindowMinimumSize(check(), value.x, value.y)
            }
        }

    override var maximumSize: SDLPoint?
        get() = memScoped {
            val w = alloc<IntVar>()
            val h = alloc<IntVar>()
            if (!SDL_GetWindowMaximumSize(check(), w.ptr, h.ptr) || (w.value == 0 && h.value == 0)) {
                null
            } else {
                SDLPoint(w.value, h.value)
            }
        }
        set(value) {
            if (value == null) {
                SDL_SetWindowMaximumSize(check(), 0, 0)
            } else {
                SDL_SetWindowMaximumSize(check(), value.x, value.y)
            }
        }

    override fun maximize() {
        SDL_MaximizeWindow(check())
    }

    override fun minimize() {
        SDL_MinimizeWindow(check())
    }

    override fun restore() {
        SDL_RestoreWindow(check())
    }

    override fun flash() {
        SDL_FlashWindow(check(), SDL_FlashOperation.SDL_FLASH_BRIEFLY)
    }

    override val surface: SDLSurface?
        get() {
            val ptr = SDL_GetWindowSurface(check()) ?: return null
            return NativeSDLSurface(ptr, owned = false)
        }

    override fun setIcon(icon: SDLSurface): Boolean {
        val iconPtr = (icon as? NativeSDLSurface)?.check()
            ?: throw IllegalArgumentException("icon is not a native SDL surface")
        return SDL_SetWindowIcon(check(), iconPtr)
    }

    override var aspectRatio: SDLFloatPoint?
        get() = memScoped {
            val min = alloc<FloatVar>()
            val max = alloc<FloatVar>()
            if (SDL_GetWindowAspectRatio(check(), min.ptr, max.ptr) && (min.value != 0f || max.value != 0f)) {
                SDLFloatPoint(min.value, max.value)
            } else {
                null
            }
        }
        set(value) {
            if (value == null) {
                SDL_SetWindowAspectRatio(check(), 0f, 0f)
            } else {
                SDL_SetWindowAspectRatio(check(), value.x, value.y)
            }
        }

    override fun show() {
        SDL_ShowWindow(check())
    }

    override fun hide() {
        SDL_HideWindow(check())
    }

    override fun raise() {
        SDL_RaiseWindow(check())
    }

    override fun close() {
        val window = raw ?: return
        raw = null
        SDL_DestroyWindow(window)
    }
}

// =========================================================================
// Native (cinterop) renderer
// =========================================================================

internal class NativeSDLRenderer internal constructor(raw: CPointer<SDL_Renderer>?) : SDLRenderer {

    internal var raw: CPointer<SDL_Renderer>? = raw

    override val ptr: Long
        get() = raw?.rawValue?.toLong() ?: 0L

    internal fun check(): CPointer<SDL_Renderer> =
        raw ?: throw IllegalStateException("SDL renderer is closed")

    override val name: String?
        get() = SDL_GetRendererName(check())?.toKString()

    override var drawColor: SDLColor
        get() = memScoped {
            val r = alloc<UByteVar>()
            val g = alloc<UByteVar>()
            val b = alloc<UByteVar>()
            val a = alloc<UByteVar>()
            SDL_GetRenderDrawColor(check(), r.ptr, g.ptr, b.ptr, a.ptr)
            SDLColor(r.value.toInt(), g.value.toInt(), b.value.toInt(), a.value.toInt())
        }
        set(value) = setDrawColor(value.r, value.g, value.b, value.a)

    override val outputSize: SDLPoint
        get() = memScoped {
            val w = alloc<IntVar>()
            val h = alloc<IntVar>()
            SDL_GetRenderOutputSize(check(), w.ptr, h.ptr)
            SDLPoint(w.value, h.value)
        }

    override val currentOutputSize: SDLPoint
        get() = memScoped {
            val w = alloc<IntVar>()
            val h = alloc<IntVar>()
            SDL_GetCurrentRenderOutputSize(check(), w.ptr, h.ptr)
            SDLPoint(w.value, h.value)
        }

    override var viewport: SDLRect?
        get() = memScoped {
            val r = alloc<SDL_Rect>()
            SDL_GetRenderViewport(check(), r.ptr)
            SDLRect(r.x, r.y, r.w, r.h)
        }
        set(value) {
            if (value == null) {
                SDL_SetRenderViewport(check(), null)
            } else {
                memScoped {
                    val r = alloc<SDL_Rect>()
                    r.x = value.x
                    r.y = value.y
                    r.w = value.width
                    r.h = value.height
                    SDL_SetRenderViewport(check(), r.ptr)
                }
            }
        }

    override var clipRect: SDLRect?
        get() = memScoped {
            val r = alloc<SDL_Rect>()
            SDL_GetRenderClipRect(check(), r.ptr)
            if (SDL_RenderClipEnabled(check())) SDLRect(r.x, r.y, r.w, r.h) else null
        }
        set(value) {
            if (value == null) {
                SDL_SetRenderClipRect(check(), null)
            } else {
                memScoped {
                    val r = alloc<SDL_Rect>()
                    r.x = value.x
                    r.y = value.y
                    r.w = value.width
                    r.h = value.height
                    SDL_SetRenderClipRect(check(), r.ptr)
                }
            }
        }

    override var scale: SDLFloatPoint
        get() = memScoped {
            val x = alloc<FloatVar>()
            val y = alloc<FloatVar>()
            SDL_GetRenderScale(check(), x.ptr, y.ptr)
            SDLFloatPoint(x.value, y.value)
        }
        set(value) {
            SDL_SetRenderScale(check(), value.x, value.y)
        }

    override var blendMode: Int
        get() = memScoped {
            val mode = alloc<SDL_BlendModeVar>()
            SDL_GetRenderDrawBlendMode(check(), mode.ptr)
            mode.value.toInt()
        }
        set(value) {
            SDL_SetRenderDrawBlendMode(check(), value.toUInt())
        }

    override var vsync: Boolean
        get() = memScoped {
            val vsync = alloc<IntVar>()
            SDL_GetRenderVSync(check(), vsync.ptr)
            vsync.value != 0
        }
        set(value) {
            SDL_SetRenderVSync(check(), if (value) 1 else 0)
        }

    override var target: SDLTexture?
        get() {
            val ptr = SDL_GetRenderTarget(check()) ?: return null
            // SDL_GetRenderTarget returns a borrowed handle; closing the
            // wrapper must not destroy the caller's texture.
            return NativeSDLTexture(ptr, this, owned = false)
        }
        set(value) {
            val ptr = (value as? NativeSDLTexture)?.raw
            SDL_SetRenderTarget(check(), ptr)
        }

    override fun clear(): Boolean = SDL_RenderClear(check())

    override fun present() {
        SDL_RenderPresent(check())
    }

    override fun setDrawColor(r: Int, g: Int, b: Int, a: Int) {
        SDL_SetRenderDrawColor(check(), r.toUByte(), g.toUByte(), b.toUByte(), a.toUByte())
    }

    override fun fillRect(rect: SDLRect): Boolean = fillRect(rect.x, rect.y, rect.width, rect.height)

    // The C helper builds the SDL_FRect on the stack; a memScoped struct per
    // call was the dominant cost of fill-heavy render loops.
    override fun fillRect(x: Int, y: Int, width: Int, height: Int): Boolean =
        SDL_kmp_RenderFillRect(check(), x.toFloat(), y.toFloat(), width.toFloat(), height.toFloat())

    override fun drawRect(rect: SDLRect): Boolean =
        SDL_kmp_RenderDrawRect(check(), rect.x.toFloat(), rect.y.toFloat(), rect.width.toFloat(), rect.height.toFloat())

    override fun drawLine(x1: Int, y1: Int, x2: Int, y2: Int): Boolean =
        SDL_RenderLine(check(), x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat())

    override fun drawPoint(x: Int, y: Int): Boolean =
        SDL_RenderPoint(check(), x.toFloat(), y.toFloat())

    override fun drawPoints(points: List<SDLPoint>): Boolean = memScoped {
        val arr = allocArray<SDL_FPoint>(points.size)
        for (i in points.indices) {
            arr[i].x = points[i].x.toFloat()
            arr[i].y = points[i].y.toFloat()
        }
        SDL_RenderPoints(check(), arr, points.size)
    }

    override fun createTexture(format: Int, access: Int, width: Int, height: Int): SDLTexture {
        val ptr = SDL_CreateTexture(check(), format.toUInt(), textureAccessOf(access), width, height)
            ?: throw IllegalStateException("SDL_CreateTexture failed: ${SDL.error()}")
        return NativeSDLTexture(ptr, this)
    }

    override fun createTextureFromSurface(surface: SDLSurface): SDLTexture {
        val surfacePtr = (surface as? NativeSDLSurface)?.check()
            ?: throw IllegalArgumentException("surface is not a native SDL surface")
        val ptr = SDL_CreateTextureFromSurface(check(), surfacePtr)
            ?: throw IllegalStateException("SDL_CreateTextureFromSurface failed: ${SDL.error()}")
        return NativeSDLTexture(ptr, this)
    }

    override fun renderTexture(texture: SDLTexture, src: SDLFRect?, dst: SDLFRect?): Boolean =
        memScoped {
            val texturePtr = (texture as? NativeSDLTexture)?.raw
                ?: throw IllegalArgumentException("texture is not a native SDL texture")
            val srcPtr = src?.let {
                val r = alloc<SDL_FRect>()
                r.x = it.x
                r.y = it.y
                r.w = it.width
                r.h = it.height
                r.ptr
            }
            val dstPtr = dst?.let {
                val r = alloc<SDL_FRect>()
                r.x = it.x
                r.y = it.y
                r.w = it.width
                r.h = it.height
                r.ptr
            }
            SDL_RenderTexture(check(), texturePtr, srcPtr, dstPtr)
        }

    override fun renderTextureRotated(
        texture: SDLTexture,
        src: SDLFRect?,
        dst: SDLFRect?,
        angle: Double,
        center: SDLFloatPoint?,
        flip: Int,
    ): Boolean = memScoped {
        val texturePtr = (texture as? NativeSDLTexture)?.raw
            ?: throw IllegalArgumentException("texture is not a native SDL texture")
        val srcPtr = src?.let {
            val r = alloc<SDL_FRect>()
            r.x = it.x
            r.y = it.y
            r.w = it.width
            r.h = it.height
            r.ptr
        }
        val dstPtr = dst?.let {
            val r = alloc<SDL_FRect>()
            r.x = it.x
            r.y = it.y
            r.w = it.width
            r.h = it.height
            r.ptr
        }
        val centerPtr = center?.let {
            val p = alloc<SDL_FPoint>()
            p.x = it.x
            p.y = it.y
            p.ptr
        }
        SDL_RenderTextureRotated(check(), texturePtr, srcPtr, dstPtr, angle, centerPtr, flip.toUInt())
    }

    override fun renderTexture9Grid(
        texture: SDLTexture,
        src: SDLFRect,
        leftWidth: Float,
        rightWidth: Float,
        topHeight: Float,
        bottomHeight: Float,
        scale: Float,
        dst: SDLFRect,
    ): Boolean = memScoped {
        val texturePtr = (texture as? NativeSDLTexture)?.raw
            ?: throw IllegalArgumentException("texture is not a native SDL texture")
        val srcPtr = alloc<SDL_FRect>()
        srcPtr.x = src.x
        srcPtr.y = src.y
        srcPtr.w = src.width
        srcPtr.h = src.height
        val dstPtr = alloc<SDL_FRect>()
        dstPtr.x = dst.x
        dstPtr.y = dst.y
        dstPtr.w = dst.width
        dstPtr.h = dst.height
        SDL_RenderTexture9Grid(check(), texturePtr, srcPtr.ptr, leftWidth, rightWidth, topHeight, bottomHeight, scale, dstPtr.ptr)
    }

    override fun renderGeometry(texture: SDLTexture?, vertices: List<SDLVertex>, indices: IntArray?): Boolean = memScoped {
        val texturePtr = (texture as? NativeSDLTexture)?.raw
        val vertexArr = allocArray<SDL_Vertex>(vertices.size)
        for (i in vertices.indices) {
            vertexArr[i].position.x = vertices[i].position.x
            vertexArr[i].position.y = vertices[i].position.y
            vertexArr[i].color.r = vertices[i].color.r / 255f
            vertexArr[i].color.g = vertices[i].color.g / 255f
            vertexArr[i].color.b = vertices[i].color.b / 255f
            vertexArr[i].color.a = vertices[i].color.a / 255f
            vertexArr[i].tex_coord.x = vertices[i].texCoord.x
            vertexArr[i].tex_coord.y = vertices[i].texCoord.y
        }
        val indexPtr = indices?.let {
            val arr = allocArray<IntVar>(it.size)
            for (i in it.indices) arr[i] = it[i]
            arr
        }
        SDL_RenderGeometry(check(), texturePtr, vertexArr, vertices.size, indexPtr, indices?.size ?: 0)
    }

    override fun renderGeometryRaw(
        texture: SDLTexture?,
        xy: FloatArray,
        colors: FloatArray,
        texCoords: FloatArray,
        indices: IntArray?,
    ): Boolean {
        if (xy.size < 2) return true
        val vertexCount = xy.size / 2
        val renderer = check()
        val texturePtr = (texture as? NativeSDLTexture)?.raw
        return xy.usePinned { xyPinned ->
            colors.usePinned { colorPinned ->
                texCoords.usePinned { uvPinned ->
                    val xyPtr = xyPinned.addressOf(0).reinterpret<FloatVar>()
                    val colorPtr = if (colors.size >= vertexCount * 4) {
                        colorPinned.addressOf(0).reinterpret<SDL_FColor>()
                    } else {
                        null
                    }
                    val uvPtr = if (texCoords.size >= vertexCount * 2) uvPinned.addressOf(0).reinterpret<FloatVar>() else null
                    if (indices != null && indices.isNotEmpty()) {
                        indices.usePinned { idxPinned ->
                            SDL_RenderGeometryRaw(
                                renderer, texturePtr,
                                xyPtr, 2 * Int.SIZE_BYTES,
                                colorPtr, 4 * Int.SIZE_BYTES,
                                uvPtr, 2 * Int.SIZE_BYTES,
                                vertexCount,
                                idxPinned.addressOf(0), indices.size, Int.SIZE_BYTES,
                            )
                        }
                    } else {
                        SDL_RenderGeometryRaw(
                            renderer, texturePtr,
                            xyPtr, 2 * Int.SIZE_BYTES,
                            colorPtr, 4 * Int.SIZE_BYTES,
                            uvPtr, 2 * Int.SIZE_BYTES,
                            vertexCount, null, 0, Int.SIZE_BYTES,
                        )
                    }
                }
            }
        }
    }

    override fun renderReadPixels(rect: SDLRect?): SDLSurface? {
        val surface = memScoped {
            val r = rect?.let {
                val sr = alloc<SDL_Rect>()
                sr.x = it.x
                sr.y = it.y
                sr.w = it.width
                sr.h = it.height
                sr.ptr
            }
            SDL_RenderReadPixels(check(), r)
        } ?: return null
        return NativeSDLSurface(surface, owned = true)
    }

    override fun setLogicalPresentation(width: Int, height: Int, mode: Int): Boolean =
        SDL_SetRenderLogicalPresentation(check(), width, height, rendererLogicalPresentationOf(mode))

    override val logicalPresentationRect: SDLFRect?
        get() = memScoped {
            val r = alloc<SDL_FRect>()
            if (SDL_GetRenderLogicalPresentationRect(check(), r.ptr)) {
                SDLFRect(r.x, r.y, r.w, r.h)
            } else {
                null
            }
        }

    override fun close() {
        val renderer = raw ?: return
        raw = null
        SDL_DestroyRenderer(renderer)
    }
}

// =========================================================================
// Event translation
// =========================================================================

private fun SDL_Event.toSDLEvent(): SDLEvent {
    val type = this.type.toInt()
    return when (type) {
        SDLEventType.QUIT -> SDLEvent.Quit(quit.timestamp)
        in SDLEventType.WINDOW_FIRST until SDLEventType.KEY_FIRST ->
            SDLEvent.Window(
                timestamp = window.timestamp,
                windowId = window.windowID.toInt(),
                type = type,
                data1 = window.data1,
                data2 = window.data2,
            )
        SDLEventType.KEY_DOWN, SDLEventType.KEY_UP ->
            SDLEvent.Key(
                timestamp = key.timestamp,
                windowId = key.windowID.toInt(),
                down = key.down,
                repeat = key.repeat,
                keycode = key.key.toInt(),
                scancode = key.scancode.toInt(),
                modifiers = key.mod.toInt(),
            )
        SDLEventType.TEXT_INPUT ->
            SDLEvent.TextInput(
                timestamp = text.timestamp,
                windowId = text.windowID.toInt(),
                text = text.text?.toKString() ?: "",
            )
        SDLEventType.MOUSE_MOTION ->
            SDLEvent.MouseMotion(
                timestamp = motion.timestamp,
                windowId = motion.windowID.toInt(),
                x = motion.x,
                y = motion.y,
                dx = motion.xrel,
                dy = motion.yrel,
            )
        SDLEventType.MOUSE_BUTTON_DOWN, SDLEventType.MOUSE_BUTTON_UP ->
            SDLEvent.MouseButton(
                timestamp = button.timestamp,
                windowId = button.windowID.toInt(),
                down = button.down,
                button = button.button.toInt(),
                clicks = button.clicks.toInt(),
                x = button.x,
                y = button.y,
            )
        SDLEventType.MOUSE_WHEEL ->
            SDLEvent.MouseWheel(
                timestamp = wheel.timestamp,
                windowId = wheel.windowID.toInt(),
                x = wheel.x,
                y = wheel.y,
                direction = wheel.direction.value.toInt(),
            )
        in SDLEventType.DISPLAY_FIRST..SDLEventType.DISPLAY_LAST ->
            SDLEvent.Display(
                timestamp = display.timestamp,
                displayId = display.displayID.toInt(),
                type = type,
                data1 = display.data1,
                data2 = display.data2,
            )
        SDLEventType.DROP_FILE, SDLEventType.DROP_TEXT ->
            SDLEvent.Drop(
                timestamp = drop.timestamp,
                windowId = drop.windowID.toInt(),
                type = type,
                file = drop.data?.toKString() ?: "",
            )
        SDLEventType.JOYSTICK_ADDED, SDLEventType.JOYSTICK_REMOVED ->
            SDLEvent.JoyDevice(
                timestamp = jdevice.timestamp,
                deviceId = jdevice.which.toInt(),
                type = type,
            )
        SDLEventType.JOYSTICK_AXIS_MOTION ->
            SDLEvent.JoyAxis(
                timestamp = jaxis.timestamp,
                deviceId = jaxis.which.toInt(),
                axis = jaxis.axis.toInt(),
                value = jaxis.value,
            )
        SDLEventType.JOYSTICK_BALL_MOTION ->
            SDLEvent.JoyBall(
                timestamp = jball.timestamp,
                deviceId = jball.which.toInt(),
                ball = jball.ball.toInt(),
                dx = jball.xrel.toInt(),
                dy = jball.yrel.toInt(),
            )
        SDLEventType.JOYSTICK_HAT_MOTION ->
            SDLEvent.JoyHat(
                timestamp = jhat.timestamp,
                deviceId = jhat.which.toInt(),
                hat = jhat.hat.toInt(),
                value = jhat.value,
            )
        SDLEventType.JOYSTICK_BUTTON_DOWN, SDLEventType.JOYSTICK_BUTTON_UP ->
            SDLEvent.JoyButton(
                timestamp = jbutton.timestamp,
                deviceId = jbutton.which.toInt(),
                button = jbutton.button.toInt(),
                down = jbutton.down,
            )
        SDLEventType.GAMEPAD_ADDED, SDLEventType.GAMEPAD_REMOVED ->
            SDLEvent.GamepadDevice(
                timestamp = gdevice.timestamp,
                deviceId = gdevice.which.toInt(),
                type = type,
            )
        SDLEventType.GAMEPAD_AXIS_MOTION ->
            SDLEvent.GamepadAxis(
                timestamp = gaxis.timestamp,
                deviceId = gaxis.which.toInt(),
                axis = gaxis.axis.toInt(),
                value = gaxis.value,
            )
        SDLEventType.GAMEPAD_BUTTON_DOWN, SDLEventType.GAMEPAD_BUTTON_UP ->
            SDLEvent.GamepadButton(
                timestamp = gbutton.timestamp,
                deviceId = gbutton.which.toInt(),
                button = gbutton.button.toInt(),
                down = gbutton.down,
            )
        SDLEventType.FINGER_DOWN, SDLEventType.FINGER_UP, SDLEventType.FINGER_MOTION ->
            SDLEvent.TouchFinger(
                timestamp = tfinger.timestamp,
                touchId = tfinger.touchID,
                fingerId = tfinger.fingerID,
                type = type,
                x = tfinger.x,
                y = tfinger.y,
                dx = tfinger.dx,
                dy = tfinger.dy,
                pressure = tfinger.pressure,
            )
        SDLEventType.CLIPBOARD_UPDATE ->
            SDLEvent.ClipboardUpdate(
                timestamp = clipboard.timestamp,
                owner = clipboard.owner,
            )
        SDLEventType.RENDER_TARGETS_RESET ->
            SDLEvent.RenderTargetsReset(timestamp = common.timestamp)
        SDLEventType.AUDIO_DEVICE_ADDED, SDLEventType.AUDIO_DEVICE_REMOVED, SDLEventType.AUDIO_DEVICE_FORMAT_CHANGED ->
            SDLEvent.AudioDevice(
                timestamp = adevice.timestamp,
                deviceId = adevice.which.toInt(),
                isCapture = adevice.recording,
                type = type,
            )
        SDLEventType.JOYSTICK_BATTERY_UPDATED ->
            SDLEvent.JoyBattery(
                timestamp = jbattery.timestamp,
                deviceId = jbattery.which.toInt(),
                state = jbattery.state,
                percent = jbattery.percent,
            )
        SDLEventType.GAMEPAD_TOUCHPAD_DOWN, SDLEventType.GAMEPAD_TOUCHPAD_MOTION, SDLEventType.GAMEPAD_TOUCHPAD_UP ->
            SDLEvent.GamepadTouchpad(
                timestamp = gtouchpad.timestamp,
                deviceId = gtouchpad.which.toInt(),
                touchpad = gtouchpad.touchpad,
                finger = gtouchpad.finger,
                down = type == SDLEventType.GAMEPAD_TOUCHPAD_DOWN,
                x = gtouchpad.x,
                y = gtouchpad.y,
                pressure = gtouchpad.pressure,
            )
        SDLEventType.GAMEPAD_SENSOR_UPDATE ->
            SDLEvent.GamepadSensor(
                timestamp = gsensor.timestamp,
                deviceId = gsensor.which.toInt(),
                sensor = gsensor.sensor,
                data = floatArrayOf(gsensor.data[0], gsensor.data[1], gsensor.data[2]),
            )
        SDLEventType.SENSOR_UPDATE ->
            SDLEvent.SensorUpdate(
                timestamp = sensor.timestamp,
                sensorId = sensor.which.toULong(),
                data = (0 until 6).map { sensor.data[it] }.toFloatArray(),
            )
        SDLEventType.CAMERA_DEVICE_ADDED, SDLEventType.CAMERA_DEVICE_REMOVED,
        SDLEventType.CAMERA_DEVICE_APPROVED, SDLEventType.CAMERA_DEVICE_DENIED ->
            SDLEvent.CameraDevice(
                timestamp = cdevice.timestamp,
                deviceId = cdevice.which.toInt(),
                type = type,
            )
        else -> SDLEvent.Unknown(timestamp = common.timestamp, type = type)
    }
}

// =========================================================================
// Raw event (owns the native SDL_Event storage)
// =========================================================================

internal class NativeSDLEventRaw internal constructor(raw: CPointer<SDL_Event>) : SDLEventRaw {

    private var raw: CPointer<SDL_Event>? = raw

    override val ptr: Long
        get() = raw?.rawValue?.toLong() ?: 0L

    override fun close() {
        val event = raw ?: return
        raw = null
        nativeHeap.free(event)
    }
}

// =========================================================================
// Enum mappings (cinterop generates enums; the common API uses ints)
// =========================================================================

private fun <T : kotlinx.cinterop.CEnum> enumValueOf(
    entries: List<T>,
    value: Int,
    defaultValue: () -> T,
): T {
    // UInt does not implement Number on Kotlin/Native, so match per type.
    val target = value.toLong()
    entries.forEach {
        val matches = when (val v = it.value) {
            is UInt -> v.toLong() == target
            is Int -> v.toLong() == target
            is UByte -> v.toLong() == target
            is UShort -> v.toLong() == target
            is Long -> v == target
            else -> false
        }
        if (matches) return it
    }
    return defaultValue()
}

private fun textureAccessOf(value: Int): SDL_TextureAccess = enumValueOf(
    SDL_TextureAccess.entries,
    value,
) { SDL_TextureAccess.SDL_TEXTUREACCESS_STATIC }

private fun folderOf(value: Int): SDL_Folder = enumValueOf(
    SDL_Folder.entries,
    value,
) { SDL_Folder.SDL_FOLDER_HOME }

private fun glAttrOf(value: Int): SDL_GLAttr = enumValueOf(
    SDL_GLAttr.entries,
    value,
) { SDL_GLAttr.SDL_GL_RED_SIZE }

private fun rendererLogicalPresentationOf(value: Int): SDL_RendererLogicalPresentation = when (value) {
    SDLLogicalPresentation.STRETCH -> SDL_RendererLogicalPresentation.SDL_LOGICAL_PRESENTATION_STRETCH
    SDLLogicalPresentation.LETTERBOX -> SDL_RendererLogicalPresentation.SDL_LOGICAL_PRESENTATION_LETTERBOX
    SDLLogicalPresentation.OVERSCAN -> SDL_RendererLogicalPresentation.SDL_LOGICAL_PRESENTATION_OVERSCAN
    SDLLogicalPresentation.INTEGER_SCALE -> SDL_RendererLogicalPresentation.SDL_LOGICAL_PRESENTATION_INTEGER_SCALE
    else -> SDL_RendererLogicalPresentation.SDL_LOGICAL_PRESENTATION_DISABLED
}

private fun sensorTypeOf(value: Int): Int = when (value) {
    SDLSensorType.GYRO -> SDL_SENSOR_GYRO
    SDLSensorType.ACCEL_L -> SDL_SENSOR_ACCEL_L
    SDLSensorType.GYRO_L -> SDL_SENSOR_GYRO_L
    SDLSensorType.ACCEL_R -> SDL_SENSOR_ACCEL_R
    SDLSensorType.GYRO_R -> SDL_SENSOR_GYRO_R
    SDLSensorType.UNKNOWN -> SDL_SENSOR_UNKNOWN
    SDLSensorType.INVALID -> SDL_SENSOR_INVALID
    else -> SDL_SENSOR_ACCEL
}

// =========================================================================
// Native (cinterop) display
// =========================================================================

internal class NativeSDLDisplay(override val id: Int) : SDLDisplay {

    override val name: String?
        get() = SDL_GetDisplayName(id.toUInt())?.toKString()

    override val bounds: SDLRect
        get() = memScoped {
            val r = alloc<SDL_Rect>()
            SDL_GetDisplayBounds(id.toUInt(), r.ptr)
            SDLRect(r.x, r.y, r.w, r.h)
        }

    override val usableBounds: SDLRect
        get() = memScoped {
            val r = alloc<SDL_Rect>()
            SDL_GetDisplayUsableBounds(id.toUInt(), r.ptr)
            SDLRect(r.x, r.y, r.w, r.h)
        }

    override val currentMode: SDLDisplayMode
        get() {
            val mode = SDL_GetCurrentDisplayMode(id.toUInt())
                ?: throw IllegalStateException("SDL_GetCurrentDisplayMode failed: ${SDL.error()}")
            return SDLDisplayMode(
                format = mode.pointed.format.toInt(),
                width = mode.pointed.w,
                height = mode.pointed.h,
                refreshRate = mode.pointed.refresh_rate,
                pixelDensity = mode.pointed.pixel_density,
            )
        }

    override val desktopMode: SDLDisplayMode
        get() {
            val mode = SDL_GetDesktopDisplayMode(id.toUInt())
                ?: throw IllegalStateException("SDL_GetDesktopDisplayMode failed: ${SDL.error()}")
            return SDLDisplayMode(
                format = mode.pointed.format.toInt(),
                width = mode.pointed.w,
                height = mode.pointed.h,
                refreshRate = mode.pointed.refresh_rate,
                pixelDensity = mode.pointed.pixel_density,
            )
        }

    override val primary: Boolean
        get() = SDL_GetPrimaryDisplay().toInt() == id
}

// =========================================================================
// Native (cinterop) texture
// =========================================================================

internal class NativeSDLTexture internal constructor(
    raw: CPointer<SDL_Texture>?,
    internal val renderer: NativeSDLRenderer,
    private val owned: Boolean = true,
) : SDLTexture {

    internal var raw: CPointer<SDL_Texture>? = raw

    override val ptr: Long
        get() = raw?.rawValue?.toLong() ?: 0L

    private fun check(): CPointer<SDL_Texture> =
        raw ?: throw IllegalStateException("SDL texture is closed")

    override val format: Int
        get() {
            val props = SDL_GetTextureProperties(check())
            if (props == 0u) return 0
            return SDL_GetNumberProperty(props, SDL_PROP_TEXTURE_FORMAT_NUMBER, 0).toInt()
        }

    override val access: Int
        get() {
            val props = SDL_GetTextureProperties(check())
            if (props == 0u) return 0
            return SDL_GetNumberProperty(props, SDL_PROP_TEXTURE_ACCESS_NUMBER, 0).toInt()
        }

    override val size: SDLFloatPoint
        get() = memScoped {
            val w = alloc<FloatVar>()
            val h = alloc<FloatVar>()
            SDL_GetTextureSize(check(), w.ptr, h.ptr)
            SDLFloatPoint(w.value, h.value)
        }

    override var colorMod: SDLColor
        get() = memScoped {
            val r = alloc<UByteVar>()
            val g = alloc<UByteVar>()
            val b = alloc<UByteVar>()
            SDL_GetTextureColorMod(check(), r.ptr, g.ptr, b.ptr)
            SDLColor(r.value.toInt(), g.value.toInt(), b.value.toInt())
        }
        set(value) {
            SDL_SetTextureColorMod(
                check(),
                value.r.toUByte(),
                value.g.toUByte(),
                value.b.toUByte(),
            )
        }

    override var alphaMod: Int
        get() = memScoped {
            val a = alloc<UByteVar>()
            SDL_GetTextureAlphaMod(check(), a.ptr)
            a.value.toInt()
        }
        set(value) {
            SDL_SetTextureAlphaMod(check(), value.toUByte())
        }

    override var blendMode: Int
        get() = memScoped {
            val mode = alloc<SDL_BlendModeVar>()
            SDL_GetTextureBlendMode(check(), mode.ptr)
            mode.value.toInt()
        }
        set(value) {
            SDL_SetTextureBlendMode(check(), value.toUInt())
        }

    override var scaleMode: Int
        get() = memScoped {
            val mode = alloc<IntVar>()
            SDL_GetTextureScaleMode(check(), mode.ptr)
            mode.value
        }
        set(value) {
            SDL_SetTextureScaleMode(check(), value)
        }

    override fun update(rect: SDLRect?, pixels: ByteArray, pitch: Int): Boolean = memScoped {
        if (pixels.isEmpty()) return false
        val rectPtr = rect?.let {
            val r = alloc<SDL_Rect>()
            r.x = it.x
            r.y = it.y
            r.w = it.width
            r.h = it.height
            r.ptr
        }
        // Keep the array pinned for the whole SDL call: a pointer returned
        // by usePinned is invalid once the block returns.
        pixels.usePinned { pinned ->
            SDL_UpdateTexture(check(), rectPtr, pinned.addressOf(0), pitch)
        }
    }

    private var lockPixels: ByteArray? = null
    private var lockPtr: CPointer<ByteVar>? = null
    private var lockPitch: Int = 0
    private var lockRowBytes: Int = 0
    private var lockHeight: Int = 0

    private fun bytesPerPixel(): Int {
        val props = SDL_GetTextureProperties(check())
        if (props == 0u) return 1
        val format = SDL_GetNumberProperty(props, SDL_PROP_TEXTURE_FORMAT_NUMBER, 0).toInt()
        val details = SDL_GetPixelFormatDetails(format.toUInt()) ?: return 1
        return details.pointed.bytes_per_pixel.toInt().coerceAtLeast(1)
    }

    override fun lock(rect: SDLRect?): SDLTextureLock? = memScoped {
        val texture = check()
        val rectPtr = rect?.let {
            val r = alloc<SDL_Rect>()
            r.x = it.x
            r.y = it.y
            r.w = it.width
            r.h = it.height
            r.ptr
        }
        val pixelPtr = alloc<COpaquePointerVar>()
        val pitch = alloc<IntVar>()
        val ok = SDL_LockTexture(texture, rectPtr, pixelPtr.ptr, pitch.ptr)
        if (!ok) return@memScoped null
        val source = pixelPtr.value?.reinterpret<ByteVar>() ?: return@memScoped null
        val width = rect?.width ?: size.x.toInt()
        val height = rect?.height ?: size.y.toInt()
        val rowBytes = width * bytesPerPixel()
        val fullPitch = pitch.value
        if (width <= 0 || height <= 0 || rowBytes <= 0 || fullPitch < rowBytes) {
            SDL_UnlockTexture(texture)
            return@memScoped null
        }
        // SDL's pixel pointer is already offset to the locked rect, and its
        // pitch is the full texture row stride; pack rows for the Kotlin array.
        val data = ByteArray(rowBytes * height)
        for (y in 0 until height) {
            copyBytes(data, y * rowBytes, source + y * fullPitch, rowBytes)
        }
        lockPixels = data
        lockPtr = source
        lockPitch = fullPitch
        lockRowBytes = rowBytes
        lockHeight = height
        SDLTextureLock(data, rowBytes)
    }

    override fun unlock() {
        val tex = check()
        val data = lockPixels
        val target = lockPtr
        val fullPitch = lockPitch
        val rowBytes = lockRowBytes
        val height = lockHeight
        lockPixels = null
        lockPtr = null
        lockPitch = 0
        lockRowBytes = 0
        lockHeight = 0
        if (data != null && target != null && rowBytes > 0 && height > 0) {
            data.usePinned { pinned ->
                val src = pinned.addressOf(0)
                for (y in 0 until height) {
                    memcpy(target + y * fullPitch, src + y * rowBytes, rowBytes.convert())
                }
            }
        }
        SDL_UnlockTexture(tex)
    }

    override fun close() {
        val texture = raw ?: return
        raw = null
        if (owned) SDL_DestroyTexture(texture)
    }
}

// =========================================================================
// Native (cinterop) surface
// =========================================================================

internal class NativeSDLSurface internal constructor(
    raw: CPointer<SDL_Surface>?,
    internal val owned: Boolean,
    private val onRelease: (() -> Unit)? = null,
) : SDLSurface {

    internal var raw: CPointer<SDL_Surface>? = raw

    override val ptr: Long
        get() = raw?.rawValue?.toLong() ?: 0L

    internal fun check(): CPointer<SDL_Surface> =
        raw ?: throw IllegalStateException("SDL surface is closed")

    override val width: Int
        get() = check().pointed.w

    override val height: Int
        get() = check().pointed.h

    override val format: Int
        get() = check().pointed.format.toInt()

    override val colorspace: Int
        get() = SDL_GetSurfaceColorspace(check()).toInt()

    override val pitch: Int
        get() = check().pointed.pitch

    private var lockedPixels: ByteArray? = null

    override val pixels: ByteArray
        get() = lockedPixels ?: ByteArray(pitch * height).also { out ->
            copyBytes(out, 0, check().pointed.pixels, out.size)
            lockedPixels = out
        }

    override fun lock(): Boolean {
        val ok = SDL_LockSurface(check())
        if (ok) lockedPixels = null
        return ok
    }

    override fun unlock() {
        val surface = check()
        val data = lockedPixels
        lockedPixels = null
        if (data != null && surface.pointed.pixels != null) {
            val count = minOf(data.size, pitch * height)
            if (count > 0) {
                data.usePinned { pinned -> memcpy(surface.pointed.pixels, pinned.addressOf(0), count.convert()) }
            }
        }
        SDL_UnlockSurface(surface)
    }

    override fun fillRect(rect: SDLRect?, color: SDLColor): Boolean = memScoped {
        val surface = check()
        val pixel = SDL_MapSurfaceRGBA(
            surface,
            color.r.toUByte(),
            color.g.toUByte(),
            color.b.toUByte(),
            color.a.toUByte(),
        )
        val rectPtr = rect?.let {
            val r = alloc<SDL_Rect>()
            r.x = it.x
            r.y = it.y
            r.w = it.width
            r.h = it.height
            r.ptr
        }
        SDL_FillSurfaceRect(surface, rectPtr, pixel)
    }

    override fun fillRects(rects: List<SDLRect>, color: SDLColor): Boolean = memScoped {
        if (rects.isEmpty()) return true
        val surface = check()
        val pixel = SDL_MapSurfaceRGBA(
            surface,
            color.r.toUByte(),
            color.g.toUByte(),
            color.b.toUByte(),
            color.a.toUByte(),
        )
        val arr = allocArray<SDL_Rect>(rects.size)
        for (i in rects.indices) {
            arr[i].x = rects[i].x
            arr[i].y = rects[i].y
            arr[i].w = rects[i].width
            arr[i].h = rects[i].height
        }
        SDL_FillSurfaceRects(surface, arr, rects.size, pixel)
    }

    override fun blit(src: SDLRect?, dst: SDLSurface, dstRect: SDLRect?): Boolean = memScoped {
        val srcPtr = src?.let {
            val r = alloc<SDL_Rect>()
            r.x = it.x
            r.y = it.y
            r.w = it.width
            r.h = it.height
            r.ptr
        }
        val dstPtr = dstRect?.let {
            val r = alloc<SDL_Rect>()
            r.x = it.x
            r.y = it.y
            r.w = it.width
            r.h = it.height
            r.ptr
        }
        SDL_BlitSurface(check(), srcPtr, (dst as? NativeSDLSurface)?.check(), dstPtr)
    }

    override fun blitScaled(src: SDLRect?, dst: SDLSurface, dstRect: SDLRect?, scaleMode: Int): Boolean = memScoped {
        val srcPtr = src?.let {
            val r = alloc<SDL_Rect>()
            r.x = it.x
            r.y = it.y
            r.w = it.width
            r.h = it.height
            r.ptr
        }
        val dstPtr = dstRect?.let {
            val r = alloc<SDL_Rect>()
            r.x = it.x
            r.y = it.y
            r.w = it.width
            r.h = it.height
            r.ptr
        }
        val mode = if (scaleMode == SDLScaleMode.LINEAR) {
            SDL_SCALEMODE_LINEAR
        } else {
            SDL_SCALEMODE_NEAREST
        }
        SDL_BlitSurfaceScaled(check(), srcPtr, (dst as? NativeSDLSurface)?.check(), dstPtr, mode)
    }

    override fun saveBMP(path: String): Boolean = SDL_SaveBMP(check(), path)

    override fun convert(format: Int): SDLSurface {
        val ptr = SDL_ConvertSurface(check(), format.toUInt())
            ?: throw IllegalStateException("SDL_ConvertSurface failed: ${SDL.error()}")
        return NativeSDLSurface(ptr, owned = true)
    }

    override fun close() {
        val surface = raw ?: return
        raw = null
        if (owned) {
            SDL_DestroySurface(surface)
        }
        onRelease?.invoke()
    }
}

private fun copyBytes(dst: ByteArray, dstOffset: Int, src: CPointer<out CPointed>?, length: Int) {
    if (src == null) return
    val bytes = src.reinterpret<ByteVar>()
    for (i in 0 until length) {
        dst[dstOffset + i] = bytes[i]
    }
}

private fun SDLColor.toUInt(): UInt =
    (r.toUInt() shl 24) or (g.toUInt() shl 16) or (b.toUInt() shl 8) or a.toUInt()

// =========================================================================
// Native (cinterop) audio
// =========================================================================

internal class NativeSDLAudioDevice internal constructor(
    internal val deviceId: Int,
    internal val spec: SDLAudioSpec,
    internal val recording: Boolean,
) : SDLAudioDevice {

    override val id: Int get() = deviceId

    override val format: SDLAudioSpec
        get() = memScoped {
            val specPtr = alloc<SDL_AudioSpec>()
            val frames = alloc<IntVar>()
            SDL_GetAudioDeviceFormat(deviceId.toUInt(), specPtr.ptr, frames.ptr)
            SDLAudioSpec(
                format = specPtr.format.toInt(),
                channels = specPtr.channels,
                freq = specPtr.freq,
            )
        }

    override val isRecording: Boolean get() = !SDL_IsAudioDevicePlayback(deviceId.toUInt())

    override fun bindStream(stream: SDLAudioStream): Boolean {
        val native = stream as? NativeSDLAudioStream
            ?: throw IllegalArgumentException("stream is not a native SDL audio stream")
        return SDL_BindAudioStream(deviceId.toUInt(), native.raw)
    }

    override fun unbindStream(stream: SDLAudioStream) {
        val native = stream as? NativeSDLAudioStream
            ?: throw IllegalArgumentException("stream is not a native SDL audio stream")
        SDL_UnbindAudioStream(native.raw)
    }

    override fun pause() {
        if (!SDL_AudioDevicePaused(deviceId.toUInt())) {
            SDL_PauseAudioDevice(deviceId.toUInt())
        }
    }

    override fun resume() {
        if (SDL_AudioDevicePaused(deviceId.toUInt())) {
            SDL_ResumeAudioDevice(deviceId.toUInt())
        }
    }

    override fun close() {
        SDL_CloseAudioDevice(deviceId.toUInt())
    }
}

internal class NativeSDLAudioStream internal constructor(
    raw: CPointer<cnames.structs.SDL_AudioStream>?,
) : SDLAudioStream {

    internal var raw: CPointer<cnames.structs.SDL_AudioStream>? = raw

    override val ptr: Long
        get() = raw?.rawValue?.toLong() ?: 0L

    private fun check(): CPointer<cnames.structs.SDL_AudioStream> =
        raw ?: throw IllegalStateException("SDL audio stream is closed")

    override fun putData(data: ByteArray): Boolean {
        val stream = check()
        if (data.isEmpty()) return true
        return data.usePinned { pinned ->
            SDL_PutAudioStreamData(stream, pinned.addressOf(0), data.size)
        }
    }

    override fun getData(maxLen: Int): ByteArray {
        if (maxLen <= 0) return ByteArray(0)
        val stream = check()
        val out = ByteArray(maxLen)
        val read = out.usePinned { pinned ->
            SDL_GetAudioStreamData(stream, pinned.addressOf(0), maxLen)
        }
        return when {
            read <= 0 -> ByteArray(0)
            read < maxLen -> out.copyOf(read)
            else -> out
        }
    }

    override val available: Int
        get() = SDL_GetAudioStreamAvailable(check())

    override val queued: Int
        get() = SDL_GetAudioStreamQueued(check())

    override val inputSpec: SDLAudioSpec?
        get() = memScoped {
            val src = alloc<SDL_AudioSpec>()
            val dst = alloc<SDL_AudioSpec>()
            if (SDL_GetAudioStreamFormat(check(), src.ptr, dst.ptr)) {
                SDLAudioSpec(format = src.format.toInt(), channels = src.channels, freq = src.freq)
            } else {
                null
            }
        }

    override val outputSpec: SDLAudioSpec?
        get() = memScoped {
            val src = alloc<SDL_AudioSpec>()
            val dst = alloc<SDL_AudioSpec>()
            if (SDL_GetAudioStreamFormat(check(), src.ptr, dst.ptr)) {
                SDLAudioSpec(format = dst.format.toInt(), channels = dst.channels, freq = dst.freq)
            } else {
                null
            }
        }

    override fun setFormat(src: SDLAudioSpec, dst: SDLAudioSpec): Boolean = memScoped {
        val srcSpec = alloc<SDL_AudioSpec>()
        srcSpec.format = src.format.toUInt()
        srcSpec.channels = src.channels
        srcSpec.freq = src.freq
        val dstSpec = alloc<SDL_AudioSpec>()
        dstSpec.format = dst.format.toUInt()
        dstSpec.channels = dst.channels
        dstSpec.freq = dst.freq
        SDL_SetAudioStreamFormat(check(), srcSpec.ptr, dstSpec.ptr)
    }

    override var gain: Float
        get() = SDL_GetAudioStreamGain(check())
        set(value) {
            SDL_SetAudioStreamGain(check(), value)
        }

    override var frequencyRatio: Float
        get() = SDL_GetAudioStreamFrequencyRatio(check())
        set(value) {
            SDL_SetAudioStreamFrequencyRatio(check(), value)
        }

    override var devicePaused: Boolean
        get() = SDL_AudioStreamDevicePaused(check())
        set(value) {
            if (value) {
                SDL_PauseAudioStreamDevice(check())
            } else {
                SDL_ResumeAudioStreamDevice(check())
            }
        }

    override fun resume() {
        devicePaused = false
    }

    override fun pause() {
        devicePaused = true
    }

    override fun flush(): Boolean = SDL_FlushAudioStream(check())

    override fun clear(): Boolean = SDL_ClearAudioStream(check())

    override fun close() {
        val stream = raw ?: return
        raw = null
        SDL_DestroyAudioStream(stream)
    }
}

// =========================================================================
// Native (cinterop) joystick / gamepad
// =========================================================================

internal class NativeSDLJoystick internal constructor(
    raw: CPointer<cnames.structs.SDL_Joystick>?,
) : SDLJoystick {

    internal var raw: CPointer<cnames.structs.SDL_Joystick>? = raw

    override val ptr: Long
        get() = raw?.rawValue?.toLong() ?: 0L

    private fun check(): CPointer<cnames.structs.SDL_Joystick> =
        raw ?: throw IllegalStateException("SDL joystick is closed")

    override val id: Int
        get() = SDL_GetJoystickID(check()).toInt()

    override val name: String?
        get() = SDL_GetJoystickName(check())?.toKString()

    override val type: Int
        get() = SDL_GetJoystickType(check()).value.toInt()

    override val numAxes: Int get() = SDL_GetNumJoystickAxes(check())
    override val numBalls: Int get() = SDL_GetNumJoystickBalls(check())
    override val numHats: Int get() = SDL_GetNumJoystickHats(check())
    override val numButtons: Int get() = SDL_GetNumJoystickButtons(check())
    override val playerIndex: Int get() = SDL_GetJoystickPlayerIndex(check())
    override val firmwareVersion: Int get() = SDL_GetJoystickFirmwareVersion(check()).toInt()

    override fun axis(axis: Int): Short = SDL_GetJoystickAxis(check(), axis)

    override fun button(button: Int): Boolean = SDL_GetJoystickButton(check(), button)

    override fun hat(hat: Int): UByte = SDL_GetJoystickHat(check(), hat)

    override fun ball(ball: Int): SDLPoint? = memScoped {
        val dx = alloc<IntVar>()
        val dy = alloc<IntVar>()
        if (SDL_GetJoystickBall(check(), ball, dx.ptr, dy.ptr)) {
            SDLPoint(dx.value, dy.value)
        } else {
            null
        }
    }

    override fun rumble(lowFrequency: Int, highFrequency: Int, durationMs: Int): Boolean =
        SDL_RumbleJoystick(check(), lowFrequency.toUShort(), highFrequency.toUShort(), durationMs.toUInt())

    override fun close() {
        val joystick = raw ?: return
        raw = null
        SDL_CloseJoystick(joystick)
    }
}

internal class NativeSDLGamepad internal constructor(
    raw: CPointer<cnames.structs.SDL_Gamepad>?,
) : SDLGamepad {

    internal var raw: CPointer<cnames.structs.SDL_Gamepad>? = raw

    override val ptr: Long
        get() = raw?.rawValue?.toLong() ?: 0L

    private fun check(): CPointer<cnames.structs.SDL_Gamepad> =
        raw ?: throw IllegalStateException("SDL gamepad is closed")

    override val id: Int
        get() = SDL_GetGamepadID(check()).toInt()

    override val name: String?
        get() = SDL_GetGamepadName(check())?.toKString()

    override val vendor: Int
        get() = SDL_GetGamepadVendor(check()).toInt()

    override val product: Int
        get() = SDL_GetGamepadProduct(check()).toInt()

    override val serial: String?
        get() = SDL_GetGamepadSerial(check())?.toKString()

    override val connected: Boolean
        get() = SDL_GamepadConnected(check())

    override val playerIndex: Int
        get() = SDL_GetGamepadPlayerIndex(check())

    override val firmwareVersion: Int
        get() = SDL_GetGamepadFirmwareVersion(check()).toInt()

    override val touchpadCount: Int
        get() = SDL_GetNumGamepadTouchpads(check())

    override fun touchpadFinger(touchpad: Int, finger: Int): SDLTouchpadFinger? = memScoped {
        val down = alloc<BooleanVar>()
        val x = alloc<FloatVar>()
        val y = alloc<FloatVar>()
        val pressure = alloc<FloatVar>()
        if (SDL_GetGamepadTouchpadFinger(check(), touchpad, finger, down.ptr, x.ptr, y.ptr, pressure.ptr)) {
            SDLTouchpadFinger(touchpad, finger, down.value, x.value, y.value, pressure.value)
        } else {
            null
        }
    }

    override fun hasSensor(type: Int): Boolean =
        SDL_GamepadHasSensor(check(), sensorTypeOf(type))

    override fun sensorData(type: Int): FloatArray? {
        val values = when (type) {
            SDLSensorType.GYRO, SDLSensorType.GYRO_L, SDLSensorType.GYRO_R -> 3
            else -> 3
        }
        return memScoped {
            val data = allocArray<FloatVar>(values)
            if (SDL_GetGamepadSensorData(check(), sensorTypeOf(type), data, values)) {
                (0 until values).map { data[it] }.toFloatArray()
            } else {
                null
            }
        }
    }

    override fun getSensorDataRate(type: Int): Float =
        SDL_GetGamepadSensorDataRate(check(), sensorTypeOf(type))

    override fun button(button: Int): Boolean =
        SDL_GetGamepadButton(check(), button)

    override fun axis(axis: Int): Short =
        SDL_GetGamepadAxis(check(), axis)

    override fun rumble(lowFrequency: Int, highFrequency: Int, durationMs: Int): Boolean =
        SDL_RumbleGamepad(check(), lowFrequency.toUShort(), highFrequency.toUShort(), durationMs.toUInt())

    override fun close() {
        val gamepad = raw ?: return
        raw = null
        SDL_CloseGamepad(gamepad)
    }
}

// =========================================================================
// Event watch / dialog callbacks
// =========================================================================

// SDL invokes these callbacks from its own threads while the main thread
// mutates the registries, so each registry is an immutable snapshot updated
// with an atomic compare-and-set loop.
private class EventWatchRegistry(
    val callbacks: Map<Long, (SDLEventRaw) -> Boolean> = emptyMap(),
    val holders: Map<Long, CPointer<LongVar>> = emptyMap(),
)

private val eventWatchRegistry = kotlin.concurrent.AtomicReference(EventWatchRegistry())

private fun updateEventWatchRegistry(transform: (EventWatchRegistry) -> EventWatchRegistry) {
    while (true) {
        val current = eventWatchRegistry.value
        val next = transform(current)
        if (eventWatchRegistry.compareAndSet(current, next)) return
    }
}

private val eventWatchNextId = kotlin.concurrent.AtomicLong(0)

private class NativeBorrowedEventRaw internal constructor(raw: CPointer<SDL_Event>) : SDLEventRaw {

    private val raw: CPointer<SDL_Event> = raw

    override val ptr: Long
        get() = raw.rawValue.toLong()

    override fun close() {
        // The event is owned by SDL's event queue; nothing to free.
    }
}

private fun nativeEventWatch(userdata: COpaquePointer?, event: CPointer<SDL_Event>?): Boolean {
    val id = userdata?.reinterpret<LongVar>()?.pointed?.value ?: return true
    val filter = eventWatchRegistry.value.callbacks[id] ?: return true
    val rawEvent = event ?: return true
    return try {
        filter(NativeBorrowedEventRaw(rawEvent))
    } catch (t: Throwable) {
        true
    }
}

private class DialogRegistry(
    val callbacks: Map<Long, (List<String>) -> Unit> = emptyMap(),
    val holders: Map<Long, CPointer<LongVar>> = emptyMap(),
    val filters: Map<Long, CPointer<SDL_DialogFileFilter>> = emptyMap(),
    val filterStrings: Map<Long, List<CPointer<ByteVar>>> = emptyMap(),
)

private val dialogRegistry = kotlin.concurrent.AtomicReference(DialogRegistry())

private fun updateDialogRegistry(transform: (DialogRegistry) -> DialogRegistry) {
    while (true) {
        val current = dialogRegistry.value
        val next = transform(current)
        if (dialogRegistry.compareAndSet(current, next)) return
    }
}

private val dialogNextId = kotlin.concurrent.AtomicLong(0)

private fun String.toNativeHeapString(): CPointer<ByteVar> {
    val bytes = encodeToByteArray()
    val ptr = nativeHeap.allocArray<ByteVar>(bytes.size + 1)
    for (i in bytes.indices) ptr[i] = bytes[i]
    ptr[bytes.size] = 0
    return ptr
}

private fun nativeDialogCallback(userdata: COpaquePointer?, filelist: CPointer<CPointerVar<ByteVar>>?, filter: Int) {
    val id = userdata?.reinterpret<LongVar>()?.pointed?.value ?: return
    var callback: ((List<String>) -> Unit)? = null
    var holder: CPointer<LongVar>? = null
    var filters: CPointer<SDL_DialogFileFilter>? = null
    var strings: List<CPointer<ByteVar>>? = null
    updateDialogRegistry { state ->
        callback = state.callbacks[id]
        holder = state.holders[id]
        filters = state.filters[id]
        strings = state.filterStrings[id]
        DialogRegistry(
            callbacks = state.callbacks - id,
            holders = state.holders - id,
            filters = state.filters - id,
            filterStrings = state.filterStrings - id,
        )
    }
    val h = holder
    if (h != null) nativeHeap.free(h)
    val f = filters
    if (f != null) nativeHeap.free(f)
    strings?.forEach { nativeHeap.free(it) }
    val cb = callback ?: return
    val files = if (filelist == null) {
        emptyList()
    } else {
        val result = mutableListOf<String>()
        var i = 0
        while (true) {
            val p = filelist[i] ?: break
            result.add(p.toKString())
            i++
        }
        result
    }
    try {
        cb(files)
    } catch (t: Throwable) {
        // Never let an exception escape into SDL's C frame.
    }
}

// =========================================================================
// actual implementations
// =========================================================================

actual object SDL {

    actual fun setMainReady() {
        SDL_SetMainReady()
    }

    actual fun init(flags: Int): Boolean = SDL_Init(flags.toUInt())

    actual fun initSubSystem(flags: Int): Boolean = SDL_InitSubSystem(flags.toUInt())

    actual fun quitSubSystem(flags: Int) {
        SDL_QuitSubSystem(flags.toUInt())
    }

    actual fun wasInit(flags: Int): Int = SDL_WasInit(flags.toUInt()).toInt()

    actual fun quit() {
        SDL_Quit()
    }

    actual fun error(): String? = SDL_GetError()?.toKString()?.takeIf { it.isNotEmpty() }

    actual fun clearError() {
        SDL_ClearError()
    }

    actual fun setError(message: String): Boolean = SDL_kmp_SetError(message)

    actual fun version(): SDLVersion {
        val num = SDL_GetVersion()
        return SDLVersion(
            major = num / 1000000,
            minor = (num / 1000) % 1000,
            micro = num % 1000,
        )
    }

    actual fun revision(): String? = SDL_GetRevision()?.toKString()

    actual fun getTicks(): ULong = SDL_GetTicks()

    actual fun performanceCounter(): ULong = SDL_GetPerformanceCounter()

    actual fun performanceFrequency(): ULong = SDL_GetPerformanceFrequency()

    actual fun delay(ms: Int) {
        SDL_Delay(ms.toUInt())
    }

    actual fun pollEvent(): SDLEvent? {
        val event = nativeHeap.alloc<SDL_Event>()
        try {
            return if (SDL_PollEvent(event.ptr)) {
                event.toSDLEvent()
            } else {
                null
            }
        } finally {
            nativeHeap.free(event)
        }
    }

    actual fun waitEvent(): SDLEvent? {
        val event = nativeHeap.alloc<SDL_Event>()
        try {
            return if (SDL_WaitEvent(event.ptr)) {
                event.toSDLEvent()
            } else {
                null
            }
        } finally {
            nativeHeap.free(event)
        }
    }

    actual fun pollEventRaw(): SDLEventRaw? {
        val event = nativeHeap.alloc<SDL_Event>()
        return if (SDL_PollEvent(event.ptr)) {
            NativeSDLEventRaw(event.ptr)
        } else {
            nativeHeap.free(event)
            null
        }
    }

    actual fun waitEventRaw(): SDLEventRaw? {
        val event = nativeHeap.alloc<SDL_Event>()
        return if (SDL_WaitEvent(event.ptr)) {
            NativeSDLEventRaw(event.ptr)
        } else {
            nativeHeap.free(event)
            null
        }
    }

    actual fun pumpEvents() {
        SDL_PumpEvents()
    }

    actual fun createWindow(title: String, width: Int, height: Int, flags: ULong): SDLWindow {
        val ptr = SDL_CreateWindow(title, width, height, flags)
            ?: throw IllegalStateException("SDL_CreateWindow failed: ${SDL.error()}")
        return NativeSDLWindow(ptr)
    }

    actual fun createRenderer(window: SDLWindow, name: String?, flags: Int): SDLRenderer {
        val windowPtr = (window as? NativeSDLWindow)?.check()
            ?: throw IllegalArgumentException("window is not a native SDL window")
        // SDL3 dropped the renderer flags parameter; use SDL_CreateRendererWithProperties
        // if flags are needed.
        val ptr = SDL_CreateRenderer(windowPtr, name)
            ?: throw IllegalStateException("SDL_CreateRenderer failed: ${SDL.error()}")
        if (flags and SDLRendererFlags.PRESENTVSYNC != 0) {
            SDL_SetRenderVSync(ptr, 1)
        }
        return NativeSDLRenderer(ptr)
    }

    actual fun setHint(name: String, value: String): Boolean = SDL_SetHint(name, value)

    actual fun getHint(name: String): String? = SDL_GetHint(name)?.toKString()

    actual fun getClipboardText(): String? {
        val ptr = SDL_GetClipboardText() ?: return null
        val text = ptr.toKString()
        SDL_free(ptr)
        return text
    }

    actual fun setClipboardText(text: String): Boolean = SDL_SetClipboardText(text)

    actual fun getNumVideoDrivers(): Int = SDL_GetNumVideoDrivers()

    actual fun getVideoDriver(index: Int): String? = SDL_GetVideoDriver(index)?.toKString()

    actual fun getCurrentVideoDriver(): String? = SDL_GetCurrentVideoDriver()?.toKString()

    actual fun getNumAudioDrivers(): Int = SDL_GetNumAudioDrivers()

    actual fun getAudioDriver(index: Int): String? = SDL_GetAudioDriver(index)?.toKString()

    actual fun getCurrentAudioDriver(): String? = SDL_GetCurrentAudioDriver()?.toKString()

    actual fun textInputActive(windowId: Int): Boolean {
        val window = SDL_GetWindowFromID(windowId.toUInt()) ?: return false
        return SDL_TextInputActive(window)
    }

    actual fun startTextInput(windowId: Int): Boolean {
        val window = SDL_GetWindowFromID(windowId.toUInt()) ?: return false
        return SDL_StartTextInput(window)
    }

    actual fun stopTextInput(windowId: Int): Boolean {
        val window = SDL_GetWindowFromID(windowId.toUInt()) ?: return false
        return SDL_StopTextInput(window)
    }

    actual fun showSimpleMessageBox(title: String, message: String): Boolean =
        SDL_ShowSimpleMessageBox(0u, title, message, null)

    // ==================== displays ====================

    actual val numDisplays: Int
        get() = memScoped {
            val count = alloc<IntVar>()
            val displays = SDL_GetDisplays(count.ptr)
            if (displays != null) {
                // SDL owns this allocation and frees it with SDL_free; on
                // Windows SDL uses a different heap than nativeHeap.free, so
                // mixing them corrupts the heap.
                SDL_free(displays)
            }
            count.value
        }

    actual fun getDisplay(index: Int): SDLDisplay {
        val count = nativeHeap.alloc<IntVar>()
        try {
            val displays = SDL_GetDisplays(count.ptr)
                ?: throw IllegalStateException("SDL_GetDisplays failed: ${SDL.error()}")
            try {
                require(index in 0 until count.value) { "display index out of range: $index" }
                return NativeSDLDisplay(displays[index].toInt())
            } finally {
                SDL_free(displays)
            }
        } finally {
            nativeHeap.free(count)
        }
    }

    actual fun getPrimaryDisplay(): SDLDisplay =
        NativeSDLDisplay(SDL_GetPrimaryDisplay().toInt())

    // ==================== renderer drivers ====================

    actual val numRenderDrivers: Int
        get() = SDL_GetNumRenderDrivers()

    actual fun getRenderDriver(index: Int): String? =
        SDL_GetRenderDriver(index)?.toKString()

    actual fun createWindowAndRenderer(
        title: String,
        width: Int,
        height: Int,
        flags: ULong,
    ): Pair<SDLWindow, SDLRenderer> {
        val window = nativeHeap.alloc<CPointerVar<SDL_Window>>()
        val renderer = nativeHeap.alloc<CPointerVar<SDL_Renderer>>()
        try {
            val ok = SDL_CreateWindowAndRenderer(title, width, height, flags, window.ptr, renderer.ptr)
            check(ok) { "SDL_CreateWindowAndRenderer failed: ${SDL.error()}" }
            return Pair(NativeSDLWindow(window.value), NativeSDLRenderer(renderer.value))
        } finally {
            nativeHeap.free(window)
            nativeHeap.free(renderer)
        }
    }

    // ==================== pixels ====================

    actual fun getPixelFormatName(format: Int): String? =
        SDL_GetPixelFormatName(format.toUInt())?.toKString()

    actual fun mapRGB(format: Int, r: Int, g: Int, b: Int): Int {
        val details = SDL_GetPixelFormatDetails(format.toUInt())
            ?: throw IllegalStateException("SDL_GetPixelFormatDetails failed")
        return SDL_MapRGB(details, null, r.toUByte(), g.toUByte(), b.toUByte()).toInt()
    }

    actual fun mapRGBA(format: Int, r: Int, g: Int, b: Int, a: Int): Int {
        val details = SDL_GetPixelFormatDetails(format.toUInt())
            ?: throw IllegalStateException("SDL_GetPixelFormatDetails failed")
        return SDL_MapRGBA(details, null, r.toUByte(), g.toUByte(), b.toUByte(), a.toUByte()).toInt()
    }

    actual fun getRGBA(format: Int, pixel: Int): SDLColor = memScoped {
        val details = SDL_GetPixelFormatDetails(format.toUInt())
            ?: throw IllegalStateException("SDL_GetPixelFormatDetails failed")
        val r = alloc<UByteVar>()
        val g = alloc<UByteVar>()
        val b = alloc<UByteVar>()
        val a = alloc<UByteVar>()
        SDL_GetRGBA(pixel.toUInt(), details, null, r.ptr, g.ptr, b.ptr, a.ptr)
        SDLColor(r.value.toInt(), g.value.toInt(), b.value.toInt(), a.value.toInt())
    }

    // ==================== surfaces ====================

    actual fun createSurface(width: Int, height: Int, format: Int): SDLSurface {
        val ptr = SDL_CreateSurface(width, height, format.toUInt())
            ?: throw IllegalStateException("SDL_CreateSurface failed: ${SDL.error()}")
        return NativeSDLSurface(ptr, owned = true)
    }

    actual fun loadBMP(path: String): SDLSurface {
        val ptr = SDL_LoadBMP(path)
            ?: throw IllegalStateException("SDL_LoadBMP failed: ${SDL.error()}")
        return NativeSDLSurface(ptr, owned = true)
    }

    // ==================== audio ====================

    actual val audioPlaybackDevices: List<Int>
        get() = memScoped {
            val count = alloc<IntVar>()
            val devices = SDL_GetAudioPlaybackDevices(count.ptr)
            if (devices == null) {
                emptyList()
            } else {
                try {
                    val list = ArrayList<Int>(count.value)
                    for (i in 0 until count.value) {
                        list.add(devices[i].toInt())
                    }
                    list
                } finally {
                    SDL_free(devices)
                }
            }
        }

    actual val audioRecordingDevices: List<Int>
        get() = memScoped {
            val count = alloc<IntVar>()
            val devices = SDL_GetAudioRecordingDevices(count.ptr)
            if (devices == null) {
                emptyList()
            } else {
                try {
                    val list = ArrayList<Int>(count.value)
                    for (i in 0 until count.value) {
                        list.add(devices[i].toInt())
                    }
                    list
                } finally {
                    SDL_free(devices)
                }
            }
        }

    actual fun getAudioDeviceName(deviceId: Int): String? =
        SDL_GetAudioDeviceName(deviceId.toUInt())?.toKString()

    actual fun openAudioDevice(deviceId: Int, spec: SDLAudioSpec): SDLAudioDevice {
        val specPtr = nativeHeap.alloc<SDL_AudioSpec>()
        try {
            specPtr.format = spec.format.toUInt()
            specPtr.channels = spec.channels
            specPtr.freq = spec.freq
            val id = SDL_OpenAudioDevice(deviceId.toUInt(), specPtr.ptr)
            check(id != 0u) { "SDL_OpenAudioDevice failed: ${SDL.error()}" }
            return NativeSDLAudioDevice(id.toInt(), spec, recording = false)
        } finally {
            nativeHeap.free(specPtr)
        }
    }

    actual fun openAudioDeviceStream(deviceId: Int, spec: SDLAudioSpec): SDLAudioStream {
        val specPtr = nativeHeap.alloc<SDL_AudioSpec>()
        try {
            specPtr.format = spec.format.toUInt()
            specPtr.channels = spec.channels
            specPtr.freq = spec.freq
            val ptr = SDL_OpenAudioDeviceStream(deviceId.toUInt(), specPtr.ptr, null, null)
                ?: throw IllegalStateException("SDL_OpenAudioDeviceStream failed: ${SDL.error()}")
            return NativeSDLAudioStream(ptr)
        } finally {
            nativeHeap.free(specPtr)
        }
    }

    actual fun createAudioStream(srcSpec: SDLAudioSpec, dstSpec: SDLAudioSpec): SDLAudioStream {
        val srcPtr = nativeHeap.alloc<SDL_AudioSpec>()
        val dstPtr = nativeHeap.alloc<SDL_AudioSpec>()
        try {
            srcPtr.format = srcSpec.format.toUInt()
            srcPtr.channels = srcSpec.channels
            srcPtr.freq = srcSpec.freq
            dstPtr.format = dstSpec.format.toUInt()
            dstPtr.channels = dstSpec.channels
            dstPtr.freq = dstSpec.freq
            val ptr = SDL_CreateAudioStream(srcPtr.ptr, dstPtr.ptr)
                ?: throw IllegalStateException("SDL_CreateAudioStream failed: ${SDL.error()}")
            return NativeSDLAudioStream(ptr)
        } finally {
            nativeHeap.free(srcPtr)
            nativeHeap.free(dstPtr)
        }
    }

    actual fun pauseAudioDevice(deviceId: Int) {
        if (!SDL_AudioDevicePaused(deviceId.toUInt())) {
            SDL_PauseAudioDevice(deviceId.toUInt())
        }
    }

    actual fun resumeAudioDevice(deviceId: Int) {
        if (SDL_AudioDevicePaused(deviceId.toUInt())) {
            SDL_ResumeAudioDevice(deviceId.toUInt())
        }
    }

    actual fun isAudioDevicePaused(deviceId: Int): Boolean =
        SDL_AudioDevicePaused(deviceId.toUInt())

    actual fun loadWAV(path: String): SDLAudioData? = memScoped {
        val spec = alloc<SDL_AudioSpec>()
        val buffer = alloc<CPointerVar<UByteVar>>()
        val length = alloc<UIntVar>()
        val ok = SDL_LoadWAV(path, spec.ptr, buffer.ptr, length.ptr)
        val buf = buffer.value
        if (!ok || buf == null) {
            null
        } else {
            try {
                SDLAudioData(
                    spec = SDLAudioSpec(format = spec.format.toInt(), channels = spec.channels, freq = spec.freq),
                    data = buf.readBytes(length.value.toInt()),
                )
            } finally {
                SDL_free(buf)
            }
        }
    }

    // ==================== input focus ====================

    actual val keyboardFocusWindowId: Int?
        get() = SDL_GetKeyboardFocus()?.let { SDL_GetWindowID(it).toInt() }

    actual val mouseFocusWindowId: Int?
        get() = SDL_GetMouseFocus()?.let { SDL_GetWindowID(it).toInt() }

    // ==================== touch ====================

    actual val touchDevices: List<Int>
        get() = memScoped {
            val count = alloc<IntVar>()
            val ids = SDL_GetTouchDevices(count.ptr) ?: return emptyList()
            try {
                (0 until count.value).map { ids[it].toLong().toInt() }
            } finally {
                SDL_free(ids)
            }
        }

    actual fun getTouchDeviceName(touchId: Int): String? =
        SDL_GetTouchDeviceName(touchId.toLong().toULong())?.toKString()

    actual fun getTouchDeviceType(touchId: Int): Int =
        SDL_GetTouchDeviceType(touchId.toLong().toULong()).toInt()

    actual fun getTouchFingers(touchId: Int): List<SDLTouchFinger> = memScoped {
        val count = alloc<IntVar>()
        val fingers = SDL_GetTouchFingers(touchId.toLong().toULong(), count.ptr) ?: return emptyList()
        try {
            (0 until count.value).mapNotNull { i ->
                val f = fingers[i] ?: return@mapNotNull null
                SDLTouchFinger(
                    id = f.pointed.id.toULong(),
                    x = f.pointed.x,
                    y = f.pointed.y,
                    pressure = f.pointed.pressure,
                    down = true,
                )
            }
        } finally {
            SDL_free(fingers)
        }
    }

    // ==================== event watch / filter ====================

    actual fun addEventWatch(filter: (SDLEventRaw) -> Boolean): Boolean {
        val id = eventWatchNextId.getAndIncrement()
        val holder = nativeHeap.alloc<LongVar>().also { it.value = id }
        updateEventWatchRegistry { state ->
            EventWatchRegistry(state.callbacks + (id to filter), state.holders + (id to holder.ptr))
        }
        val ok = SDL_AddEventWatch(staticCFunction(::nativeEventWatch), holder.ptr)
        if (!ok) {
            updateEventWatchRegistry { state ->
                EventWatchRegistry(state.callbacks - id, state.holders - id)
            }
            nativeHeap.free(holder)
            return false
        }
        return true
    }

    actual fun removeEventWatch(filter: (SDLEventRaw) -> Boolean) {
        var holder: CPointer<LongVar>? = null
        updateEventWatchRegistry { state ->
            val id = state.callbacks.entries.firstOrNull { it.value === filter }?.key
            if (id == null) {
                holder = null
                state
            } else {
                holder = state.holders[id]
                EventWatchRegistry(state.callbacks - id, state.holders - id)
            }
        }
        val h = holder ?: return
        SDL_RemoveEventWatch(staticCFunction(::nativeEventWatch), h)
        nativeHeap.free(h)
    }

    actual fun setEventEnabled(type: Int, enabled: Boolean) {
        SDL_SetEventEnabled(type.toUInt(), enabled)
    }

    actual fun eventEnabled(type: Int): Boolean = SDL_EventEnabled(type.toUInt())

    actual fun flushEvents(minType: Int, maxType: Int) {
        SDL_FlushEvents(minType.toUInt(), maxType.toUInt())
    }

    actual fun pushEvent(event: SDLEventRaw): Boolean {
        val raw = event as? NativeSDLEventRaw
            ?: throw IllegalArgumentException("event is not a native SDL event")
        return SDL_PushEvent(raw.nativePtr ?: return false)
    }

    // ==================== file dialogs ====================

    actual fun showOpenFileDialog(
        windowId: Int?,
        filters: List<SDLDialogFileFilter>,
        defaultLocation: String?,
        allowMultiple: Boolean,
        callback: (List<String>) -> Unit,
    ) = showFileDialog(0, windowId, filters, defaultLocation, allowMultiple, callback)

    actual fun showSaveFileDialog(
        windowId: Int?,
        filters: List<SDLDialogFileFilter>,
        defaultLocation: String?,
        callback: (List<String>) -> Unit,
    ) = showFileDialog(1, windowId, filters, defaultLocation, false, callback)

    actual fun showFolderDialog(
        windowId: Int?,
        defaultLocation: String?,
        allowMultiple: Boolean,
        callback: (List<String>) -> Unit,
    ) = showFileDialog(2, windowId, emptyList(), defaultLocation, allowMultiple, callback)

    private fun showFileDialog(
        type: Int,
        windowId: Int?,
        filters: List<SDLDialogFileFilter>,
        defaultLocation: String?,
        allowMultiple: Boolean,
        callback: (List<String>) -> Unit,
    ) {
        val id = dialogNextId.getAndIncrement()
        val holder = nativeHeap.alloc<LongVar>().also { it.value = id }
        var filterArr: CPointer<SDL_DialogFileFilter>? = null
        var filterStrings: List<CPointer<ByteVar>>? = null
        if (filters.isNotEmpty()) {
            val arr = nativeHeap.allocArray<SDL_DialogFileFilter>(filters.size)
            val strings = mutableListOf<CPointer<ByteVar>>()
            for (i in filters.indices) {
                val name = filters[i].name.toNativeHeapString()
                val pattern = filters[i].pattern.toNativeHeapString()
                strings.add(name)
                strings.add(pattern)
                arr[i].name = name
                arr[i].pattern = pattern
            }
            filterArr = arr
            filterStrings = strings
        }
        updateDialogRegistry { state ->
            DialogRegistry(
                callbacks = state.callbacks + (id to callback),
                holders = state.holders + (id to holder.ptr),
                filters = if (filterArr != null) state.filters + (id to filterArr!!) else state.filters,
                filterStrings = if (filterStrings != null) state.filterStrings + (id to filterStrings!!) else state.filterStrings,
            )
        }
        val window = windowId?.let { SDL_GetWindowFromID(it.toUInt()) }
        // SDL requires the filters to stay valid until the callback runs, so
        // they live on the native heap and are freed there.
        when (type) {
            0 ->
                SDL_ShowOpenFileDialog(staticCFunction(::nativeDialogCallback), holder.ptr, window, filterArr, filters.size, defaultLocation, allowMultiple)
            1 ->
                SDL_ShowSaveFileDialog(staticCFunction(::nativeDialogCallback), holder.ptr, window, filterArr, filters.size, defaultLocation)
            else ->
                SDL_ShowOpenFolderDialog(staticCFunction(::nativeDialogCallback), holder.ptr, window, defaultLocation, allowMultiple)
        }
    }

    // ==================== keyboard ====================

    actual val keyboardState: ByteArray
        get() = memScoped {
            val numKeys = alloc<IntVar>()
            val state = SDL_GetKeyboardState(numKeys.ptr)
            val n = numKeys.value
            val out = ByteArray(n)
            if (state != null) {
                for (i in 0 until n) {
                    out[i] = if (state[i].value) 1 else 0
                }
            }
            out
        }

    actual val modState: Int
        get() = SDL_GetModState().toInt()

    actual fun setModState(modState: Int) {
        SDL_SetModState(modState.toUShort())
    }

    actual fun getKeyFromScancode(scancode: Int): Int =
        SDL_GetKeyFromScancode(scancode.toUInt(), 0.toUShort(), false).toInt()

    actual fun getScancodeFromKey(keycode: Int): Int =
        SDL_GetScancodeFromKey(keycode.toUInt(), null).toInt()

    actual fun getKeyName(keycode: Int): String? =
        SDL_GetKeyName(keycode.toUInt())?.toKString()

    actual fun getScancodeName(scancode: Int): String? =
        SDL_GetScancodeName(scancode.toUInt())?.toKString()

    // ==================== mouse ====================

    actual val mouseState: SDLMouseState
        get() = memScoped {
            val x = alloc<FloatVar>()
            val y = alloc<FloatVar>()
            val buttons = SDL_GetMouseState(x.ptr, y.ptr)
            SDLMouseState(x.value, y.value, buttons.toInt())
        }

    actual val globalMouseState: SDLMouseState
        get() = memScoped {
            val x = alloc<FloatVar>()
            val y = alloc<FloatVar>()
            val buttons = SDL_GetGlobalMouseState(x.ptr, y.ptr)
            SDLMouseState(x.value, y.value, buttons.toInt())
        }

    actual fun warpMouseInWindow(windowId: Int, x: Float, y: Float) {
        val window = SDL_GetWindowFromID(windowId.toUInt()) ?: return
        SDL_WarpMouseInWindow(window, x, y)
    }

    actual fun captureMouse(enabled: Boolean): Boolean =
        SDL_CaptureMouse(enabled)

    actual fun showCursor(): Boolean = SDL_ShowCursor()

    actual fun hideCursor(): Boolean = SDL_HideCursor()

    // ==================== joystick / gamepad ====================

    actual val joysticks: List<Int>
        get() = memScoped {
            val count = alloc<IntVar>()
            val ids = SDL_GetJoysticks(count.ptr)
            if (ids == null) {
                emptyList()
            } else {
                try {
                    val list = ArrayList<Int>(count.value)
                    for (i in 0 until count.value) {
                        list.add(ids[i].toInt())
                    }
                    list
                } finally {
                    SDL_free(ids)
                }
            }
        }

    actual fun openJoystick(id: Int): SDLJoystick {
        val ptr = SDL_OpenJoystick(id.toUInt())
            ?: throw IllegalStateException("SDL_OpenJoystick failed: ${SDL.error()}")
        return NativeSDLJoystick(ptr)
    }

    actual val gamepads: List<Int>
        get() = memScoped {
            val count = alloc<IntVar>()
            val ids = SDL_GetGamepads(count.ptr)
            if (ids == null) {
                emptyList()
            } else {
                try {
                    val list = ArrayList<Int>(count.value)
                    for (i in 0 until count.value) {
                        list.add(ids[i].toInt())
                    }
                    list
                } finally {
                    SDL_free(ids)
                }
            }
        }

    actual fun openGamepad(id: Int): SDLGamepad {
        val ptr = SDL_OpenGamepad(id.toUInt())
            ?: throw IllegalStateException("SDL_OpenGamepad failed: ${SDL.error()}")
        return NativeSDLGamepad(ptr)
    }

    // ==================== filesystem / misc ====================

    actual val basePath: String?
        get() {
            // SDL caches this string and frees it in SDL_Quit; it is not caller-owned.
            val ptr = SDL_GetBasePath() ?: return null
            return ptr.toKString()
        }

    actual fun getPrefPath(orgName: String, appName: String): String? {
        val ptr = SDL_GetPrefPath(orgName, appName) ?: return null
        val s = ptr.toKString()
        SDL_free(ptr)
        return s
    }

    actual fun getUserFolder(folder: Int): String? {
        // SDL caches this string and frees it in SDL_Quit; it is not caller-owned.
        val ptr = SDL_GetUserFolder(folderOf(folder)) ?: return null
        return ptr.toKString()
    }

    actual fun createDirectory(path: String): Boolean = SDL_CreateDirectory(path)

    actual fun removePath(path: String): Boolean = SDL_RemovePath(path)

    actual fun renamePath(oldPath: String, newPath: String): Boolean =
        SDL_RenamePath(oldPath, newPath)

    actual val powerInfo: SDLPowerInfo
        get() = memScoped {
            val seconds = alloc<IntVar>()
            val percent = alloc<IntVar>()
            val state = SDL_GetPowerInfo(seconds.ptr, percent.ptr)
            SDLPowerInfo(state, percent.value, seconds.value)
        }

    actual fun openURL(url: String): Boolean = SDL_OpenURL(url)

    actual val hasClipboardText: Boolean
        get() = SDL_HasClipboardText()

    actual fun getHintBoolean(name: String, defaultValue: Boolean): Boolean =
        SDL_GetHintBoolean(name, defaultValue)

    actual fun showMessageBox(
        flags: Int,
        title: String,
        message: String,
        buttons: List<SDLMessageBoxButton>,
    ): Int {
        val data = nativeHeap.alloc<SDL_MessageBoxData>()
        val buttonData = nativeHeap.allocArray<SDL_MessageBoxButtonData>(buttons.size)
        val buttonTexts = ArrayList<CPointer<ByteVar>>(buttons.size)
        val titlePtr = title.toNativeHeapString()
        val messagePtr = message.toNativeHeapString()
        val buttonId = nativeHeap.alloc<IntVar>()
        try {
            for (i in buttons.indices) {
                val button = buttons[i]
                val textPtr = button.text.toNativeHeapString()
                buttonTexts.add(textPtr)
                buttonData[i].flags = button.flags.toUInt()
                buttonData[i].buttonID = button.id
                buttonData[i].text = textPtr
            }

            data.flags = flags.toUInt()
            data.window = null
            data.title = titlePtr
            data.message = messagePtr
            data.numbuttons = buttons.size
            data.buttons = buttonData
            data.colorScheme = null

            val ok = SDL_ShowMessageBox(data.ptr, buttonId.ptr)
            check(ok) { "SDL_ShowMessageBox failed: ${SDL.error()}" }
            return buttonId.value
        } finally {
            buttonTexts.forEach { nativeHeap.free(it) }
            nativeHeap.free(titlePtr)
            nativeHeap.free(messagePtr)
            nativeHeap.free(buttonData)
            nativeHeap.free(data)
            nativeHeap.free(buttonId)
        }
    }

    // ==================== OpenGL ====================

    actual fun glLoadLibrary(path: String?): Boolean = SDL_GL_LoadLibrary(path)

    actual fun glUnloadLibrary() {
        SDL_GL_UnloadLibrary()
    }

    actual fun glGetProcAddress(proc: String): ULong {
        val fn = SDL_GL_GetProcAddress(proc) ?: return 0uL
        return fn.rawValue.toLong().toULong()
    }

    actual fun glExtensionSupported(extension: String): Boolean =
        SDL_GL_ExtensionSupported(extension)

    actual fun glResetAttributes() {
        SDL_GL_ResetAttributes()
    }

    actual fun glSetAttribute(attr: Int, value: Int): Boolean =
        SDL_GL_SetAttribute(glAttrOf(attr), value)

    actual fun glGetAttribute(attr: Int): Int? = memScoped {
        val value = alloc<IntVar>()
        if (SDL_GL_GetAttribute(glAttrOf(attr), value.ptr)) {
            value.value
        } else {
            null
        }
    }

    actual fun glCreateContext(windowId: Int): ULong {
        val window = SDL_GetWindowFromID(windowId.toUInt()) ?: return 0uL
        val ctx = SDL_GL_CreateContext(window) ?: return 0uL
        return ctx.rawValue.toLong().toULong()
    }

    actual fun glMakeCurrent(windowId: Int, context: ULong): Boolean {
        val window = SDL_GetWindowFromID(windowId.toUInt()) ?: return false
        val ctx = if (context == 0uL) null else context.toLong().toCPointer<SDL_GLContextState>()
        return SDL_GL_MakeCurrent(window, ctx)
    }

    actual val glCurrentWindow: Int?
        get() = SDL_GL_GetCurrentWindow()?.let { SDL_GetWindowID(it).toInt() }

    actual val glCurrentContext: ULong
        get() {
            val ctx = SDL_GL_GetCurrentContext() ?: return 0uL
            return ctx.rawValue.toLong().toULong()
        }

    actual fun glSetSwapInterval(interval: Int): Boolean =
        SDL_GL_SetSwapInterval(interval)

    actual val glSwapInterval: Int?
        get() = memScoped {
            val interval = alloc<IntVar>()
            if (SDL_GL_GetSwapInterval(interval.ptr)) {
                interval.value
            } else {
                null
            }
        }

    actual fun glSwapWindow(windowId: Int): Boolean {
        val window = SDL_GetWindowFromID(windowId.toUInt()) ?: return false
        return SDL_GL_SwapWindow(window)
    }

    actual fun glDestroyContext(context: ULong) {
        if (context != 0uL) {
            SDL_GL_DestroyContext(context.toLong().toCPointer<SDL_GLContextState>())
        }
    }

    // ==================== Vulkan ====================

    actual fun vulkanLoadLibrary(path: String?): Boolean = SDL_Vulkan_LoadLibrary(path)

    actual fun vulkanUnloadLibrary() {
        SDL_Vulkan_UnloadLibrary()
    }

    actual val vulkanGetVkGetInstanceProcAddr: ULong
        get() {
            val fn = SDL_Vulkan_GetVkGetInstanceProcAddr() ?: return 0uL
            return fn.rawValue.toLong().toULong()
        }

    actual val vulkanInstanceExtensions: List<String>
        get() = memScoped {
            val count = alloc<UIntVar>()
            val names = SDL_Vulkan_GetInstanceExtensions(count.ptr)
            if (names == null) {
                emptyList()
            } else {
                val list = ArrayList<String>(count.value.toInt())
                for (i in 0 until count.value.toInt()) {
                    names[i]?.toKString()?.let { list.add(it) }
                }
                list
            }
        }

    actual fun vulkanCreateSurface(windowId: Int, instance: ULong): ULong {
        val window = SDL_GetWindowFromID(windowId.toUInt()) ?: return 0uL
        val surface = nativeHeap.alloc<ULongVar>()
        try {
            val instancePtr = if (instance == 0uL) null else instance.toLong().toCPointer<COpaque>()
            return if (SDL_kmp_VulkanCreateSurface(window, instancePtr, surface.ptr)) {
                surface.value
            } else {
                0uL
            }
        } finally {
            nativeHeap.free(surface)
        }
    }

    actual fun vulkanDestroySurface(instance: ULong, surface: ULong) {
        if (surface != 0uL) {
            val instancePtr = if (instance == 0uL) null else instance.toLong().toCPointer<COpaque>()
            SDL_kmp_VulkanDestroySurface(instancePtr, surface)
        }
    }

    actual fun vulkanGetPresentationSupport(instance: ULong, physicalDevice: ULong, queueFamilyIndex: Int): Boolean {
        val instancePtr = if (instance == 0uL) null else instance.toLong().toCPointer<COpaque>()
        val devicePtr = if (physicalDevice == 0uL) null else physicalDevice.toLong().toCPointer<COpaque>()
        return SDL_kmp_VulkanGetPresentationSupport(instancePtr, devicePtr, queueFamilyIndex.toUInt())
    }
}
