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

package cn.enaium.sdl.benchmark

import cn.enaium.sdl.SDL
import cn.enaium.sdl.SDLColor
import cn.enaium.sdl.SDLEvent
import cn.enaium.sdl.SDLGPU
import cn.enaium.sdl.SDLGPUBuffer
import cn.enaium.sdl.SDLGPUBufferCreateInfo
import cn.enaium.sdl.SDLGPUBufferUsage
import cn.enaium.sdl.SDLGPUColorTargetDescription
import cn.enaium.sdl.SDLGPUColorTargetInfo
import cn.enaium.sdl.SDLGPUGraphicsPipelineCreateInfo
import cn.enaium.sdl.SDLGPUPrimitiveType
import cn.enaium.sdl.SDLGPUShaderFormat
import cn.enaium.sdl.SDLGPUShaderStage
import cn.enaium.sdl.SDLGPUVertexAttribute
import cn.enaium.sdl.SDLGPUVertexBufferDescription
import cn.enaium.sdl.SDLGPUVertexElementFormat
import cn.enaium.sdl.SDLGPUVertexInputRate
import cn.enaium.sdl.SDLGPUVertexInputState
import cn.enaium.sdl.SDLGPUViewport
import cn.enaium.sdl.SDLInitFlags
import cn.enaium.sdl.SDLKeycode
import cn.enaium.sdl.SDLPixelFormat
import cn.enaium.sdl.SDLRect
import cn.enaium.sdl.SDLWindowEventType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.time.TimeSource

/**
 * Renders [count] randomly sized/coloured squares that bounce off the window
 * edges, once through [SDL_Renderer][cn.enaium.sdl.SDLRenderer] and once
 * through the [SDL_GPU][SDLGPU] API, and reports per-frame timings.
 *
 * The scenarios are identical in both variants: the same deterministic
 * simulation and the same window size, so the numbers compare the bindings
 * (and the two SDL rendering backends), not the demo.
 */
fun runBenchmarks(args: Array<String>) {
    var variant = "all"
    var squares = 5000
    var frames = 600
    var warmup = 60
    var width = 1280
    var height = 720
    var verify = false
    var shot: String? = null
    var gpuDriver: String? = null
    var collisions = false
    var batched = false

    var i = 0
    while (i < args.size) {
        when (args[i]) {
            "-variant" -> variant = args[++i]
            "-squares" -> squares = args[++i].toInt()
            "-frames" -> frames = args[++i].toInt()
            "-warmup" -> warmup = args[++i].toInt()
            "-width" -> width = args[++i].toInt()
            "-height" -> height = args[++i].toInt()
            "-verify" -> verify = true
            "-shot" -> shot = args[++i]
            "-gpu-driver" -> gpuDriver = args[++i]
            "-collisions" -> collisions = true
            "-batched" -> batched = true
            else -> error("unknown argument ${args[i]}")
        }
        i++
    }

    SDL.setMainReady()
    check(SDL.init(SDLInitFlags.VIDEO or SDLInitFlags.EVENTS)) {
        "SDL_Init(VIDEO) failed: ${SDL.error()}"
    }
    println(
        "BENCH_ENV sdl=${SDL.version()} video=${SDL.getCurrentVideoDriver()} squares=$squares " +
            "frames=$frames warmup=$warmup window=${width}x$height collisions=$collisions batched=$batched",
    )

    try {
        if (variant == "all" || variant == "renderer") {
            runRendererBenchmark(squares, frames, warmup, width, height, verify, shot, collisions, batched)
        }
        if (variant == "all" || variant == "gpu") {
            runGpuBenchmark(squares, frames, warmup, width, height, verify, gpuDriver, collisions)
        }
    } finally {
        SDL.quit()
    }
}

// =========================================================================
// Simulation
// =========================================================================

/**
 * Bouncing-square simulation stored in flat arrays: no per-square objects, so
 * the benchmark measures the rendering path rather than the collector.
 */
internal class BouncingSquares(
    private val count: Int,
    private val width: Float,
    private val height: Float,
    seed: Int = 0x5EED,
    private val collisions: Boolean = false,
) {
    val x = FloatArray(count)
    val y = FloatArray(count)
    val w = FloatArray(count)
    val h = FloatArray(count)
    val dx = FloatArray(count)
    val dy = FloatArray(count)
    val r = IntArray(count)
    val g = IntArray(count)
    val b = IntArray(count)

    init {
        val rnd = Random(seed)
        for (i in 0 until count) {
            val size = rnd.nextInt(4, 41).toFloat()
            w[i] = size
            h[i] = size
            x[i] = rnd.nextFloat() * (width - size)
            y[i] = rnd.nextFloat() * (height - size)
            val speed = 80f + rnd.nextFloat() * 520f
            val angle = rnd.nextFloat() * 2f * PI.toFloat()
            dx[i] = cos(angle) * speed
            dy[i] = sin(angle) * speed
            r[i] = rnd.nextInt(256)
            g[i] = rnd.nextInt(256)
            b[i] = rnd.nextInt(256)
        }
    }

    private val cellSize = 40f
    private val cols = (width / cellSize).toInt() + 1
    private val rows = (height / cellSize).toInt() + 1
    private val cellHead = IntArray(cols * rows)
    private val next = IntArray(count)

    /** Advances the simulation by [dt] seconds, bouncing off the edges. */
    fun update(dt: Float) {
        val xs = x
        val ys = y
        val ws = w
        val hs = h
        val dxs = dx
        val dys = dy
        val maxX = width
        val maxY = height
        var i = 0
        while (i < count) {
            val wi = ws[i]
            val hi = hs[i]
            var px = xs[i] + dxs[i] * dt
            var py = ys[i] + dys[i] * dt
            if (px < 0f) {
                px = 0f
                dxs[i] = -dxs[i]
            } else if (px + wi > maxX) {
                px = maxX - wi
                dxs[i] = -dxs[i]
            }
            if (py < 0f) {
                py = 0f
                dys[i] = -dys[i]
            } else if (py + hi > maxY) {
                py = maxY - hi
                dys[i] = -dys[i]
            }
            xs[i] = px
            ys[i] = py
            i++
        }
        if (collisions) resolveCollisions()
    }

    /**
     * Uniform-grid square/square collision resolution: each square is linked
     * into every cell it overlaps, then every cell's pairs are separated along
     * the axis of least penetration and their velocities swapped.
     *
     * The body is written with local array reads and explicit loops: this is
     * the hot path of the 10k-square benchmark, and range/`coerceIn` helpers
     * cost more than the arithmetic they wrap on Kotlin/Native.
     */
    private fun resolveCollisions() {
        val xs = x
        val ys = y
        val ws = w
        val hs = h
        val dxs = dx
        val dys = dy
        val heads = cellHead
        val links = next
        val cell = cellSize
        val colsLocal = cols
        val rowsLocal = rows
        val cellCount = colsLocal * rowsLocal
        var i = 0
        while (i < cellCount) {
            heads[i] = -1
            i++
        }
        i = 0
        while (i < count) {
            var cx0 = (xs[i] / cell).toInt()
            if (cx0 < 0) cx0 = 0 else if (cx0 >= colsLocal) cx0 = colsLocal - 1
            var cy0 = (ys[i] / cell).toInt()
            if (cy0 < 0) cy0 = 0 else if (cy0 >= rowsLocal) cy0 = rowsLocal - 1
            var cx1 = ((xs[i] + ws[i]) / cell).toInt()
            if (cx1 < 0) cx1 = 0 else if (cx1 >= colsLocal) cx1 = colsLocal - 1
            var cy1 = ((ys[i] + hs[i]) / cell).toInt()
            if (cy1 < 0) cy1 = 0 else if (cy1 >= rowsLocal) cy1 = rowsLocal - 1
            var cy = cy0
            while (cy <= cy1) {
                val row = cy * colsLocal
                var cx = cx0
                while (cx <= cx1) {
                    val at = row + cx
                    links[i] = heads[at]
                    heads[at] = i
                    cx++
                }
                cy++
            }
            i++
        }
        var at = 0
        while (at < cellCount) {
            var a = heads[at]
            while (a >= 0) {
                var b = links[a]
                while (b >= 0) {
                    val ax = xs[a]
                    val ay = ys[a]
                    val aw = ws[a]
                    val ah = hs[a]
                    val bx = xs[b]
                    val by = ys[b]
                    val bw = ws[b]
                    val bh = hs[b]
                    if (ax + aw > bx && bx + bw > ax && ay + ah > by && by + bh > ay) {
                        val ox = (if (ax + aw < bx + bw) ax + aw else bx + bw) - (if (ax > bx) ax else bx)
                        val oy = (if (ay + ah < by + bh) ay + ah else by + bh) - (if (ay > by) ay else by)
                        if (ox < oy) {
                            val push = ox * 0.5f
                            if (ax < bx) {
                                xs[a] = ax - push
                                xs[b] = bx + push
                            } else {
                                xs[a] = ax + push
                                xs[b] = bx - push
                            }
                            val t = dxs[a]
                            dxs[a] = dxs[b]
                            dxs[b] = t
                        } else {
                            val push = oy * 0.5f
                            if (ay < by) {
                                ys[a] = ay - push
                                ys[b] = by + push
                            } else {
                                ys[a] = ay + push
                                ys[b] = by - push
                            }
                            val t = dys[a]
                            dys[a] = dys[b]
                            dys[b] = t
                        }
                    }
                    b = links[b]
                }
                a = links[a]
            }
            at++
        }
    }
}

// =========================================================================
// Harness
// =========================================================================

private data class FrameStats(
    val variant: String,
    val totalMs: Double,
    val avgFrameMs: Double,
    val fps: Double,
    val simMs: Double,
    val submitMs: Double,
    val waitMs: Double,
    val detail: String = "",
)

private fun report(stats: FrameStats, frames: Int) {
    println(
        "BENCH_RESULT variant=${stats.variant} frames=$frames " +
                "total_ms=${fmt(stats.totalMs)} avg_frame_ms=${fmt(stats.avgFrameMs)} " +
                "fps=${fmt(stats.fps)} " +
                "sim_ms=${fmt(stats.simMs)} submit_ms=${fmt(stats.submitMs)} wait_ms=${fmt(stats.waitMs)}" +
                if (stats.detail.isEmpty()) "" else " " + stats.detail,
    )
}

private fun fmt(v: Double): String {
    val scaled = (v * 1000.0).toLong()
    return "${scaled / 1000}.${(scaled % 1000).toString().padStart(3, '0')}"
}

/** Pumps and discards pending events so the app stays responsive. */
private fun pumpEvents() {
    while (true) {
        val event = SDL.pollEvent() ?: return
        if (event is SDLEvent.Key && event.down && event.keycode == SDLKeycode.ESCAPE) {
            error("cancelled by user")
        }
    }
}

private fun runRendererBenchmark(
    squares: Int,
    frames: Int,
    warmup: Int,
    width: Int,
    height: Int,
    verify: Boolean,
    shot: String?,
    collisions: Boolean,
    batched: Boolean,
) {
    SDL.createWindow("sdl-kmp benchmark: SDL_Renderer", width, height).use { window ->
        SDL.createRenderer(window, null, 0).use { renderer ->
            renderer.vsync = false
            val sim = BouncingSquares(squares, width.toFloat(), height.toFloat(), collisions = collisions)
            val dt = 1f / 60f
            val name = renderer.name ?: "unknown"
            println("BENCH_INFO variant=renderer driver=$name batched=$batched")

            // Batched path: one SDL_RenderGeometryRaw call per frame with six
            // vertices (two triangles) per square. The index buffer never
            // changes, so it is built once.
            val verticesPerQuad = 6
            val indexCount = if (batched) squares * verticesPerQuad else 0
            val xy = if (batched) FloatArray(indexCount * 2) else FloatArray(0)
            val colors = if (batched) FloatArray(indexCount * 4) else FloatArray(0)
            val indices = if (batched) IntArray(squares * 6) else IntArray(0)
            if (batched) {
                for (i in 0 until squares) {
                    val base = i * 4
                    val o = i * 6
                    indices[o] = base
                    indices[o + 1] = base + 1
                    indices[o + 2] = base + 2
                    indices[o + 3] = base
                    indices[o + 4] = base + 2
                    indices[o + 5] = base + 3
                }
            }

            fun fillQuads() {
                var v = 0
                for (i in 0 until squares) {
                    val x0 = sim.x[i]
                    val y0 = sim.y[i]
                    val x1 = x0 + sim.w[i]
                    val y1 = y0 + sim.h[i]
                    val cr = sim.r[i] / 255f
                    val cg = sim.g[i] / 255f
                    val cb = sim.b[i] / 255f
                    // 6 vertices per quad; colors are per-vertex floats.
                    for (k in 0 until 6) {
                        val px: Float
                        val py: Float
                        when (k) {
                            0 -> { px = x0; py = y0 }
                            1 -> { px = x1; py = y0 }
                            2 -> { px = x1; py = y1 }
                            3 -> { px = x0; py = y0 }
                            4 -> { px = x1; py = y1 }
                            else -> { px = x0; py = y1 }
                        }
                        xy[v * 2] = px
                        xy[v * 2 + 1] = py
                        colors[v * 4] = cr
                        colors[v * 4 + 1] = cg
                        colors[v * 4 + 2] = cb
                        colors[v * 4 + 3] = 1f
                        v++
                    }
                }
            }

            fun drawFrame() {
                renderer.setDrawColor(0, 0, 0)
                renderer.clear()
                if (batched) {
                    fillQuads()
                    renderer.renderGeometryRaw(null, xy, colors, FloatArray(0), indices)
                } else {
                    for (i in 0 until squares) {
                        renderer.setDrawColor(sim.r[i], sim.g[i], sim.b[i])
                        renderer.fillRect(sim.x[i].toInt(), sim.y[i].toInt(), sim.w[i].toInt(), sim.h[i].toInt())
                    }
                }
            }

            repeat(warmup) {
                pumpEvents()
                sim.update(dt)
                drawFrame()
                renderer.present()
            }

            var simNs = 0L
            var submitNs = 0L
            var waitNs = 0L
            val start = TimeSource.Monotonic.markNow()
            var last = start.elapsedNow()
            for (f in 0 until frames) {
                pumpEvents()
                sim.update(dt)
                var now = start.elapsedNow()
                simNs += (now - last).inWholeNanoseconds
                last = now

                drawFrame()
                now = start.elapsedNow()
                submitNs += (now - last).inWholeNanoseconds
                last = now

                renderer.present()
                now = start.elapsedNow()
                waitNs += (now - last).inWholeNanoseconds
                last = now
            }
            val totalMs = start.elapsedNow().inWholeNanoseconds / 1e6
            report(
                FrameStats(
                    variant = "renderer",
                    totalMs = totalMs,
                    avgFrameMs = totalMs / frames,
                    fps = if (totalMs > 0.0) frames * 1000.0 / totalMs else 0.0,
                    simMs = simNs / 1e6 / frames,
                    submitMs = submitNs / 1e6 / frames,
                    waitMs = waitNs / 1e6 / frames,
                ),
                frames,
            )

            if (verify) {
                drawFrame()
                val surface = renderer.renderReadPixels(null)
                if (surface == null) {
                    println("BENCH_VERIFY variant=renderer error=${SDL.error()}")
                } else {
                    surface.use {
                        var nonBlack = 0
                        val pitch = it.pitch
                        val pixels = it.pixels
                        var y = 0
                        while (y < it.height) {
                            var i = y * pitch
                            val end = i + it.width * 4
                            while (i < end) {
                                if (pixels[i] != 0.toByte() || pixels[i + 1] != 0.toByte() || pixels[i + 2] != 0.toByte()) nonBlack++
                                i += 4
                            }
                            y++
                        }
                        val saved = if (shot != null) it.saveBMP(shot) else false
                        println("BENCH_VERIFY variant=renderer size=${it.width}x${it.height} non_black=$nonBlack saved=$saved")
                    }
                }
                renderer.present()
            }
        }
    }
}

// =========================================================================
// SDL_GPU
// =========================================================================

private const val VERTEX_STRIDE = 24 // position(3) + color(3) floats

private fun runGpuBenchmark(
    squares: Int,
    frames: Int,
    warmup: Int,
    width: Int,
    height: Int,
    verify: Boolean,
    gpuDriver: String?,
    collisions: Boolean,
) {
    if (gpuDriver != null) {
        SDL.setHint("SDL_GPU_DRIVER", gpuDriver)
        println("BENCH_INFO variant=gpu requested_driver=$gpuDriver")
    }
    // The benchmark ships MSL and SPIR-V shaders only; ask for a device that
    // supports them (Metal on macOS, Vulkan on Windows/Linux/Android) so
    // Windows does not fall into Direct3D 12, which needs DXBC/DXIL.
    val device = SDLGPU.createDevice(
        shaderFormats = SDLGPUShaderFormat.MSL or SDLGPUShaderFormat.SPIRV,
    )
    if (device == null) {
        println("BENCH_SKIP variant=gpu reason=no-gpu-device error=${SDL.error()}")
        return
    }
    device.use {
        SDL.createWindow("sdl-kmp benchmark: SDL_GPU", width, height).use { window ->
            check(device.claimWindow(window)) { "SDL_ClaimWindowForGPUDevice failed: ${SDL.error()}" }
            try {
                val format = device.getWindowFormat(window) ?: error("no swapchain format: ${SDL.error()}")
                println("BENCH_INFO variant=gpu driver=${SDLGPU.drivers} formats=0x${device.shaderFormats.toString(16)}")

                val useMsl = (device.shaderFormats and SDLGPUShaderFormat.MSL) != 0
                val vert = if (useMsl) {
                    device.createShader(VERT_MSL.encodeToByteArray(), SDLGPUShaderFormat.MSL, SDLGPUShaderStage.VERTEX, "vs_main", 0, 0, 0, 0)
                } else {
                    device.createShader(VERT_SPV, SDLGPUShaderFormat.SPIRV, SDLGPUShaderStage.VERTEX, "main", 0, 0, 0, 0)
                }
                val frag = if (useMsl) {
                    device.createShader(FRAG_MSL.encodeToByteArray(), SDLGPUShaderFormat.MSL, SDLGPUShaderStage.FRAGMENT, "fs_main", 0, 0, 0, 0)
                } else {
                    device.createShader(FRAG_SPV, SDLGPUShaderFormat.SPIRV, SDLGPUShaderStage.FRAGMENT, "main", 0, 0, 0, 0)
                }
                check(vert != null && frag != null) { "shader creation failed: ${SDL.error()}" }

                vert.use { v ->
                    frag.use { f ->
                        val pipeline = device.createGraphicsPipeline(
                            SDLGPUGraphicsPipelineCreateInfo(
                                vertexShader = v,
                                fragmentShader = f,
                                vertexInputState = SDLGPUVertexInputState(
                                    vertexBufferDescriptions = listOf(
                                        SDLGPUVertexBufferDescription(
                                            slot = 0,
                                            pitch = VERTEX_STRIDE,
                                            inputRate = SDLGPUVertexInputRate.VERTEX,
                                        ),
                                    ),
                                    vertexAttributes = listOf(
                                        SDLGPUVertexAttribute(location = 0, bufferSlot = 0, format = SDLGPUVertexElementFormat.FLOAT3, offset = 0),
                                        SDLGPUVertexAttribute(location = 1, bufferSlot = 0, format = SDLGPUVertexElementFormat.FLOAT3, offset = 12),
                                    ),
                                ),
                                primitiveType = SDLGPUPrimitiveType.TRIANGLELIST,
                                targetDescriptions = listOf(SDLGPUColorTargetDescription(format = format)),
                            ),
                        )
                        check(pipeline != null) { "pipeline creation failed: ${SDL.error()}" }
                        pipeline.use { p ->
                            runGpuLoop(device, window, p, squares, frames, warmup, width, height, verify, collisions)
                        }
                    }
                }
            } finally {
                device.releaseDrawable(window)
            }
        }
    }
}

private fun runGpuLoop(
    device: cn.enaium.sdl.SDLGPUDevice,
    window: cn.enaium.sdl.SDLWindow,
    pipeline: cn.enaium.sdl.SDLGPUGraphicsPipeline,
    squares: Int,
    frames: Int,
    warmup: Int,
    width: Int,
    height: Int,
    verify: Boolean,
    collisions: Boolean,
) {
    val verticesPerQuad = 6
    val floatsPerVertex = 6 // position(3) + color(3)
    val totalVertices = squares * verticesPerQuad
    val bytes = ByteArray(totalVertices * VERTEX_STRIDE)
    val floats = FloatArray(totalVertices * floatsPerVertex)

    // Rotate a few buffers: SDL_UploadToGPUBuffer without `cycle` must not
    // overwrite a buffer that a previous frame may still be reading.
    val ring = 4
    val buffers = List(ring) {
        val b = device.createBuffer(SDLGPUBufferCreateInfo(SDLGPUBufferUsage.VERTEX, bytes.size))
        check(b != null) { "vertex buffer creation failed: ${SDL.error()}" }
        b
    }
    val sim = BouncingSquares(squares, width.toFloat(), height.toFloat(), collisions = collisions)
    val dt = 1f / 60f

    fun fillVertices() {
        val w = width.toFloat()
        val h = height.toFloat()
        var o = 0
        for (i in 0 until squares) {
            val x0 = sim.x[i] / w * 2f - 1f
            val y0 = sim.y[i] / h * 2f - 1f
            val x1 = (sim.x[i] + sim.w[i]) / w * 2f - 1f
            val y1 = (sim.y[i] + sim.h[i]) / h * 2f - 1f
            val cr = sim.r[i] / 255f
            val cg = sim.g[i] / 255f
            val cb = sim.b[i] / 255f
            o = vertex(floats, o, x0, y0, cr, cg, cb)
            o = vertex(floats, o, x1, y0, cr, cg, cb)
            o = vertex(floats, o, x1, y1, cr, cg, cb)
            o = vertex(floats, o, x0, y0, cr, cg, cb)
            o = vertex(floats, o, x1, y1, cr, cg, cb)
            o = vertex(floats, o, x0, y1, cr, cg, cb)
        }
    }

    var frameIndex = 0

    fun step() {
        sim.update(dt)
        fillVertices()
        floatsToBytes(floats, bytes)
    }

    fun record(): Boolean {
        val cmd = device.beginCommandBuffer() ?: return false
        val buffer = buffers[frameIndex % ring]
        cmd.uploadToBuffer(buffer, bytes)
        val swap = device.acquireSwapchainTexture(cmd, window)
        val target = swap?.texture
        if (target != null) {
            val vw = swap.srcRect.width
            val vh = swap.srcRect.height
            val pass = cmd.beginRenderPass(
                colorTargets = listOf(
                    SDLGPUColorTargetInfo(texture = target, clearColor = SDLColor(0, 0, 0, 255)),
                ),
            )
            if (pass != null) {
                pass.bindGraphicsPipeline(pipeline)
                pass.setViewport(SDLGPUViewport(x = 0f, y = 0f, width = vw.toFloat(), height = vh.toFloat()))
                pass.setScissor(0, 0, vw, vh)
                pass.bindVertexBuffers(buffer to 0)
                pass.drawPrimitives(vertexCount = totalVertices)
                pass.end()
                pass.close()
            }
            cmd.end()
        }
        device.submit(cmd)
        cmd.close()
        return true
    }

    repeat(warmup) {
        pumpEvents()
        step()
        record()
        device.present(window)
    }

    var simNs = 0L
    var beginNs = 0L
    var uploadNs = 0L
    var recordNs = 0L
    var submitNs = 0L
    var acquireNs = 0L
    var presentNs = 0L
    val start = TimeSource.Monotonic.markNow()
    var last = start.elapsedNow()
    for (f in 0 until frames) {
        pumpEvents()
        step()
        var now = start.elapsedNow()
        simNs += (now - last).inWholeNanoseconds
        last = now

        val cmd = device.beginCommandBuffer() ?: break
        now = start.elapsedNow()
        beginNs += (now - last).inWholeNanoseconds
        last = now

        val buffer = buffers[frameIndex % ring]
        cmd.uploadToBuffer(buffer, bytes)
        now = start.elapsedNow()
        uploadNs += (now - last).inWholeNanoseconds
        last = now

        // WaitAndAcquire blocks on the swapchain: it belongs to the wait
        // bucket, not to the binding cost being measured.
        val swap = device.acquireSwapchainTexture(cmd, window)
        now = start.elapsedNow()
        acquireNs += (now - last).inWholeNanoseconds
        last = now

        val target = swap?.texture
        if (target != null) {
            val vw = swap.srcRect.width
            val vh = swap.srcRect.height
            val pass = cmd.beginRenderPass(
                colorTargets = listOf(
                    SDLGPUColorTargetInfo(texture = target, clearColor = SDLColor(0, 0, 0, 255)),
                ),
            )
            if (pass != null) {
                pass.bindGraphicsPipeline(pipeline)
                pass.setViewport(SDLGPUViewport(x = 0f, y = 0f, width = vw.toFloat(), height = vh.toFloat()))
                pass.setScissor(0, 0, vw, vh)
                pass.bindVertexBuffers(buffer to 0)
                pass.drawPrimitives(vertexCount = totalVertices)
                pass.end()
                pass.close()
            }
            cmd.end()
        }
        now = start.elapsedNow()
        recordNs += (now - last).inWholeNanoseconds
        last = now

        device.submit(cmd)
        cmd.close()
        now = start.elapsedNow()
        submitNs += (now - last).inWholeNanoseconds
        last = now

        device.present(window)
        now = start.elapsedNow()
        presentNs += (now - last).inWholeNanoseconds
        last = now

        frameIndex++
    }
    val totalMs = start.elapsedNow().inWholeNanoseconds / 1e6
    val perFrame = { ns: Long -> ns / 1e6 / frames }
    report(
        FrameStats(
            variant = "gpu",
            totalMs = totalMs,
            avgFrameMs = totalMs / frames,
            fps = if (totalMs > 0.0) frames * 1000.0 / totalMs else 0.0,
            simMs = perFrame(simNs),
            submitMs = perFrame(beginNs + uploadNs + recordNs + submitNs),
            waitMs = perFrame(acquireNs + presentNs),
            detail = "begin_ms=${fmt(perFrame(beginNs))} upload_ms=${fmt(perFrame(uploadNs))} " +
                    "record_ms=${fmt(perFrame(recordNs))} cmd_submit_ms=${fmt(perFrame(submitNs))} " +
                    "acquire_ms=${fmt(perFrame(acquireNs))} present_ms=${fmt(perFrame(presentNs))}",
        ),
        frames,
    )

    if (verify) {
        // Render one frame into an offscreen texture and read it back: the
        // window's swapchain cannot be downloaded after present.
        val vw = 320
        val vh = 180
        val offscreen = device.createTexture(
            cn.enaium.sdl.SDLGPUTextureCreateInfo(
                type = cn.enaium.sdl.SDLGPUTextureType.D2D,
                format = cn.enaium.sdl.SDLGPUTextureFormat.R8G8B8A8_UNORM,
                usage = cn.enaium.sdl.SDLGPUTextureUsage.COLOR_TARGET,
                width = vw,
                height = vh,
            ),
        )
        if (offscreen == null) {
            println("BENCH_VERIFY variant=gpu error=${SDL.error()}")
        } else {
            offscreen.use {
                val cmd = device.beginCommandBuffer()
                if (cmd == null) {
                    println("BENCH_VERIFY variant=gpu error=${SDL.error()}")
                } else {
                    val pass = cmd.beginRenderPass(
                        colorTargets = listOf(
                            SDLGPUColorTargetInfo(texture = it, clearColor = SDLColor(0, 0, 0, 255)),
                        ),
                    )
                    if (pass != null) {
                        pass.bindGraphicsPipeline(pipeline)
                        pass.setViewport(SDLGPUViewport(0f, 0f, vw.toFloat(), vh.toFloat()))
                        pass.setScissor(0, 0, vw, vh)
                        pass.bindVertexBuffers(buffers[0] to 0)
                        pass.drawPrimitives(vertexCount = totalVertices)
                        pass.end()
                        pass.close()
                    }
                    cmd.end()
                    device.submit(cmd)
                    cmd.close()
                    device.waitForIdle()
                    val pixels = it.download(vw, vh)
                    if (pixels == null) {
                        println("BENCH_VERIFY variant=gpu error=${SDL.error()}")
                    } else {
                        var nonBlack = 0
                        var i = 0
                        while (i + 3 < pixels.size) {
                            if (pixels[i] != 0.toByte() || pixels[i + 1] != 0.toByte() || pixels[i + 2] != 0.toByte()) nonBlack++
                            i += 4
                        }
                        println("BENCH_VERIFY variant=gpu size=${vw}x$vh non_black=$nonBlack")
                    }
                }
            }
        }
    }

    buffers.forEach { it.close() }
}

private fun vertex(out: FloatArray, offset: Int, x: Float, y: Float, r: Float, g: Float, b: Float): Int {
    out[offset] = x
    out[offset + 1] = y
    out[offset + 2] = 0f
    out[offset + 3] = r
    out[offset + 4] = g
    out[offset + 5] = b
    return offset + 6
}
