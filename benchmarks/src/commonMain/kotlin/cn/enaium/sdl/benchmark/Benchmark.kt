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
            else -> error("unknown argument ${args[i]}")
        }
        i++
    }

    SDL.setMainReady()
    check(SDL.init(SDLInitFlags.VIDEO or SDLInitFlags.EVENTS)) {
        "SDL_Init(VIDEO) failed: ${SDL.error()}"
    }
    println("BENCH_ENV sdl=${SDL.version()} video=${SDL.getCurrentVideoDriver()} squares=$squares frames=$frames warmup=$warmup window=${width}x$height")

    try {
        if (variant == "all" || variant == "renderer") {
            runRendererBenchmark(squares, frames, warmup, width, height, verify, shot)
        }
        if (variant == "all" || variant == "gpu") {
            runGpuBenchmark(squares, frames, warmup, width, height, verify, gpuDriver)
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

    /** Advances the simulation by [dt] seconds, bouncing off the edges. */
    fun update(dt: Float) {
        for (i in 0 until count) {
            val wi = w[i]
            val hi = h[i]
            var px = x[i] + dx[i] * dt
            var py = y[i] + dy[i] * dt
            if (px < 0f) {
                px = 0f
                dx[i] = -dx[i]
            } else if (px + wi > width) {
                px = width - wi
                dx[i] = -dx[i]
            }
            if (py < 0f) {
                py = 0f
                dy[i] = -dy[i]
            } else if (py + hi > height) {
                py = height - hi
                dy[i] = -dy[i]
            }
            x[i] = px
            y[i] = py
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

private fun runRendererBenchmark(squares: Int, frames: Int, warmup: Int, width: Int, height: Int, verify: Boolean, shot: String?) {
    SDL.createWindow("sdl-kmp benchmark: SDL_Renderer", width, height).use { window ->
        SDL.createRenderer(window, null, 0).use { renderer ->
            renderer.vsync = false
            val sim = BouncingSquares(squares, width.toFloat(), height.toFloat())
            val dt = 1f / 60f
            val name = renderer.name ?: "unknown"
            println("BENCH_INFO variant=renderer driver=$name")

            fun drawFrame() {
                renderer.setDrawColor(0, 0, 0)
                renderer.clear()
                for (i in 0 until squares) {
                    renderer.setDrawColor(sim.r[i], sim.g[i], sim.b[i])
                    renderer.fillRect(sim.x[i].toInt(), sim.y[i].toInt(), sim.w[i].toInt(), sim.h[i].toInt())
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

private fun runGpuBenchmark(squares: Int, frames: Int, warmup: Int, width: Int, height: Int, verify: Boolean, gpuDriver: String?) {
    if (gpuDriver != null) {
        SDL.setHint("SDL_GPU_DRIVER", gpuDriver)
        println("BENCH_INFO variant=gpu requested_driver=$gpuDriver")
    }
    val device = SDLGPU.createDevice()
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
                            runGpuLoop(device, window, p, squares, frames, warmup, width, height, verify)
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
    val sim = BouncingSquares(squares, width.toFloat(), height.toFloat())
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
