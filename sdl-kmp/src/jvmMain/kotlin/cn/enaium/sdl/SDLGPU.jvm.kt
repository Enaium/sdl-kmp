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

// =========================================================================
// JVM (JNI) GPU handles
// =========================================================================

internal class JvmSDLGPUShader internal constructor(ptr: Long, private val device: JvmSDLGPUDevice) : SDLGPUShader {

    private var ptrValue: Long = ptr

    override val ptr: Long
        get() = ptrValue

    override fun close() {
        val shader = ptrValue
        if (shader == 0L) return
        ptrValue = 0L
        Jni.gpuReleaseShader(device.check(), shader)
    }
}

internal class JvmSDLGPUGraphicsPipeline internal constructor(ptr: Long, private val device: JvmSDLGPUDevice) : SDLGPUGraphicsPipeline {

    private var ptrValue: Long = ptr

    override val ptr: Long
        get() = ptrValue

    override fun close() {
        val pipeline = ptrValue
        if (pipeline == 0L) return
        ptrValue = 0L
        Jni.gpuReleaseGraphicsPipeline(device.check(), pipeline)
    }
}

internal class JvmSDLGPUComputePipeline internal constructor(ptr: Long, private val device: JvmSDLGPUDevice) : SDLGPUComputePipeline {

    private var ptrValue: Long = ptr

    override val ptr: Long
        get() = ptrValue

    override fun close() {
        val pipeline = ptrValue
        if (pipeline == 0L) return
        ptrValue = 0L
        Jni.gpuReleaseComputePipeline(device.check(), pipeline)
    }
}

internal class JvmSDLGPUTexture internal constructor(
    ptr: Long,
    private val device: JvmSDLGPUDevice,
    internal val blockSize: Int,
    internal val blockWidth: Int = 1,
    internal val blockHeight: Int = 1,
    private val owned: Boolean = true,
) : SDLGPUTexture {

    private var ptrValue: Long = ptr

    override val ptr: Long
        get() = ptrValue

    override fun upload(data: ByteArray, bytesPerRow: Int, x: Int, y: Int, width: Int, height: Int): Boolean =
        device.uploadToTexture(this, data, bytesPerRow, x, y, width, height)

    override fun download(width: Int, height: Int): ByteArray? =
        device.downloadFromTexture(this, width, height)

    override fun close() {
        val texture = ptrValue
        if (texture == 0L) return
        ptrValue = 0L
        if (owned) Jni.gpuReleaseTexture(device.check(), texture)
    }
}

internal class JvmSDLGPUBuffer internal constructor(
    ptr: Long,
    private val device: JvmSDLGPUDevice,
    private val bufferSize: Int,
) : SDLGPUBuffer {

    private var ptrValue: Long = ptr

    override val ptr: Long
        get() = ptrValue

    override val size: Int
        get() = bufferSize

    override fun setData(data: ByteArray, offset: Int): Boolean =
        device.uploadToBuffer(this, data, offset)

    override fun close() {
        val buffer = ptrValue
        if (buffer == 0L) return
        ptrValue = 0L
        Jni.gpuReleaseBuffer(device.check(), buffer)
    }
}

internal class JvmSDLGPUSampler internal constructor(ptr: Long, private val device: JvmSDLGPUDevice) : SDLGPUSampler {

    private var ptrValue: Long = ptr

    override val ptr: Long
        get() = ptrValue

    override fun close() {
        val sampler = ptrValue
        if (sampler == 0L) return
        ptrValue = 0L
        Jni.gpuReleaseSampler(device.check(), sampler)
    }
}

internal class JvmSDLGPUFence internal constructor(ptr: Long, private val device: JvmSDLGPUDevice) : SDLGPUFence {

    private var ptrValue: Long = ptr

    override val ptr: Long
        get() = ptrValue

    override val signaled: Boolean
        get() = ptrValue.let { it != 0L && Jni.gpuQueryFence(device.check(), it) }

    override fun wait(timeoutMs: Int): Boolean {
        val fence = ptrValue
        if (fence == 0L) return true
        if (timeoutMs <= 0) return Jni.gpuWaitForFences(device.check(), longArrayOf(fence))
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        while (true) {
            if (Jni.gpuQueryFence(device.check(), fence)) return true
            if (System.nanoTime() >= deadline) return false
            Thread.sleep(1)
        }
    }

    override fun close() {
        val fence = ptrValue
        if (fence == 0L) return
        ptrValue = 0L
        Jni.gpuReleaseFence(device.check(), fence)
    }
}

internal class JvmSDLGPURenderPass internal constructor(ptr: Long) : SDLGPURenderPass {

    private var ptrValue: Long = ptr

    override val ptr: Long
        get() = ptrValue

    private fun check(): Long = ptrValue.also {
        if (it == 0L) throw IllegalStateException("SDL GPU render pass is closed")
    }

    // SDL_BindGPUFragmentSamplers always takes combined texture+sampler
    // bindings. Track each slot so separate texture/sampler calls can fill in
    // the missing half instead of passing null pointers backends dereference.
    private val boundTextures = HashMap<Int, Long>()
    private val boundSamplers = HashMap<Int, Long>()

    override fun bindGraphicsPipeline(pipeline: SDLGPUGraphicsPipeline) {
        val p = (pipeline as? JvmSDLGPUGraphicsPipeline)?.ptr
            ?: throw IllegalArgumentException("pipeline is not a JVM SDL GPU pipeline")
        Jni.gpuBindGraphicsPipeline(check(), p)
    }

    override fun setViewport(viewport: SDLGPUViewport) {
        Jni.gpuSetViewport(check(), viewport.x, viewport.y, viewport.width, viewport.height, viewport.minDepth, viewport.maxDepth)
    }

    override fun setScissor(x: Int, y: Int, width: Int, height: Int) {
        Jni.gpuSetScissor(check(), x, y, width, height)
    }

    override fun bindVertexBuffers(vararg buffers: Pair<SDLGPUBuffer, Int>) {
        if (buffers.isEmpty()) return
        val ptrs = LongArray(buffers.size) { i -> buffers[i].first.ptr }
        val offsets = IntArray(buffers.size) { buffers[it].second }
        Jni.gpuBindVertexBuffers(check(), ptrs, offsets)
    }

    override fun bindIndexBuffer(buffer: SDLGPUBuffer, indexSize: Int) {
        Jni.gpuBindIndexBuffer(check(), buffer.ptr, indexSize)
    }

    override fun bindGraphicsSamplers(slot: Int, vararg samplers: SDLGPUSampler) {
        if (samplers.isEmpty()) return
        val textures = LongArray(samplers.size)
        val samplerPtrs = LongArray(samplers.size)
        for (i in samplers.indices) {
            val index = slot + i
            val sampler = samplers[i].ptr
            if (sampler == 0L) throw IllegalArgumentException("sampler is not a JVM SDL GPU sampler")
            val texture = boundTextures[index]
                ?: throw IllegalStateException(
                    "no texture bound at fragment slot $index; use bindGraphicsTextureSamplers or call bindGraphicsTextures first",
                )
            textures[i] = texture
            samplerPtrs[i] = sampler
            boundSamplers[index] = sampler
        }
        Jni.gpuBindFragmentSamplers(check(), slot, textures, samplerPtrs)
    }

    override fun bindGraphicsTextures(slot: Int, vararg textures: SDLGPUTexture) {
        if (textures.isEmpty()) return
        val texturePtrs = LongArray(textures.size)
        val samplers = LongArray(textures.size)
        for (i in textures.indices) {
            val index = slot + i
            val texture = textures[i].ptr
            if (texture == 0L) throw IllegalArgumentException("texture is not a JVM SDL GPU texture")
            val sampler = boundSamplers[index]
                ?: throw IllegalStateException(
                    "no sampler bound at fragment slot $index; use bindGraphicsTextureSamplers or call bindGraphicsSamplers first",
                )
            texturePtrs[i] = texture
            samplers[i] = sampler
            boundTextures[index] = texture
        }
        Jni.gpuBindFragmentSamplers(check(), slot, texturePtrs, samplers)
    }

    override fun bindGraphicsTextureSamplers(slot: Int, vararg bindings: Pair<SDLGPUTexture, SDLGPUSampler>) {
        if (bindings.isEmpty()) return
        val textures = LongArray(bindings.size)
        val samplers = LongArray(bindings.size)
        for (i in bindings.indices) {
            val t = bindings[i].first.ptr
            val sp = bindings[i].second.ptr
            if (t == 0L) throw IllegalArgumentException("texture is not a JVM SDL GPU texture")
            if (sp == 0L) throw IllegalArgumentException("sampler is not a JVM SDL GPU sampler")
            textures[i] = t
            samplers[i] = sp
            boundTextures[slot + i] = t
            boundSamplers[slot + i] = sp
        }
        Jni.gpuBindFragmentSamplers(check(), slot, textures, samplers)
    }

    override fun bindGraphicsStorageTextures(slot: Int, vararg textures: SDLGPUTexture) {
        if (textures.isEmpty()) return
        Jni.gpuBindFragmentStorageTextures(check(), slot, LongArray(textures.size) { i -> textures[i].ptr })
    }

    override fun bindGraphicsStorageBuffers(slot: Int, vararg buffers: SDLGPUBuffer) {
        if (buffers.isEmpty()) return
        Jni.gpuBindFragmentStorageBuffers(check(), slot, LongArray(buffers.size) { i -> buffers[i].ptr })
    }

    override fun pushVertexUniformData(slot: Int, data: ByteArray) {
        if (data.isEmpty()) return
        Jni.gpuPushVertexUniformData(check(), slot, data)
    }

    override fun drawPrimitives(vertexCount: Int, instanceCount: Int, firstVertex: Int, firstInstance: Int) {
        Jni.gpuDrawPrimitives(check(), vertexCount, instanceCount, firstVertex, firstInstance)
    }

    override fun drawIndexedPrimitives(indexCount: Int, instanceCount: Int, firstIndex: Int, vertexOffset: Int, firstInstance: Int) {
        Jni.gpuDrawIndexedPrimitives(check(), indexCount, instanceCount, firstIndex, vertexOffset, firstInstance)
    }

    override fun end() {
        val pass = ptrValue
        if (pass == 0L) return
        ptrValue = 0L
        Jni.gpuEndRenderPass(pass)
    }

    override fun close() = end()
}

internal class JvmSDLGPUComputePass internal constructor(
    ptr: Long,
    private val commandBuffer: JvmSDLGPUCommandBuffer,
) : SDLGPUComputePass {

    private var ptrValue: Long = ptr

    override val ptr: Long
        get() = ptrValue

    private fun check(): Long = ptrValue.also {
        if (it == 0L) throw IllegalStateException("SDL GPU compute pass is closed")
    }

    override fun bindComputePipeline(pipeline: SDLGPUComputePipeline) {
        val p = (pipeline as? JvmSDLGPUComputePipeline)?.ptr
            ?: throw IllegalArgumentException("pipeline is not a JVM SDL GPU compute pipeline")
        Jni.gpuBindComputePipeline(check(), p)
    }

    override fun bindComputeSamplers(slot: Int, vararg bindings: Pair<SDLGPUTexture, SDLGPUSampler>) {
        if (bindings.isEmpty()) return
        val textures = LongArray(bindings.size) { i -> bindings[i].first.ptr }
        val samplers = LongArray(bindings.size) { i -> bindings[i].second.ptr }
        Jni.gpuBindComputeSamplers(check(), slot, textures, samplers)
    }

    override fun bindComputeStorageTextures(slot: Int, vararg textures: SDLGPUTexture) {
        if (textures.isEmpty()) return
        Jni.gpuBindComputeStorageTextures(check(), slot, LongArray(textures.size) { i -> textures[i].ptr })
    }

    override fun bindComputeStorageBuffers(slot: Int, vararg buffers: SDLGPUBuffer) {
        if (buffers.isEmpty()) return
        Jni.gpuBindComputeStorageBuffers(check(), slot, LongArray(buffers.size) { i -> buffers[i].ptr })
    }

    override fun pushUniformData(slot: Int, data: ByteArray) {
        if (data.isEmpty()) return
        Jni.gpuPushComputeUniformData(commandBuffer.check(), slot, data)
    }

    override fun dispatch(groupCountX: Int, groupCountY: Int, groupCountZ: Int) {
        Jni.gpuDispatchCompute(check(), groupCountX, groupCountY, groupCountZ)
    }

    override fun end() {
        val pass = ptrValue
        if (pass == 0L) return
        ptrValue = 0L
        Jni.gpuEndComputePass(pass)
    }

    override fun close() = end()
}

internal class JvmSDLGPUCommandBuffer internal constructor(ptr: Long, private val device: JvmSDLGPUDevice) : SDLGPUCommandBuffer {

    internal var ptrValue: Long = ptr

    override val ptr: Long
        get() = ptrValue
    internal fun check(): Long = ptrValue.also {
        if (it == 0L) throw IllegalStateException("SDL GPU command buffer is closed")
    }

    override fun beginRenderPass(colorTargets: List<SDLGPUColorTargetInfo>): SDLGPURenderPass? {
        if (colorTargets.isEmpty()) return null
        val textures = LongArray(colorTargets.size) { i -> colorTargets[i].texture.ptr }
        val mipLevels = IntArray(colorTargets.size) { colorTargets[it].mipLevel }
        val layers = IntArray(colorTargets.size) { colorTargets[it].layerOrDepthPlane }
        val loadOps = IntArray(colorTargets.size) { colorTargets[it].loadOp }
        val storeOps = IntArray(colorTargets.size) { colorTargets[it].storeOp }
        val clearColors = FloatArray(colorTargets.size * 4)
        val clearEnabled = BooleanArray(colorTargets.size)
        for (i in colorTargets.indices) {
            val clear = colorTargets[i].clearColor
            clearColors[i * 4] = clear.r / 255f
            clearColors[i * 4 + 1] = clear.g / 255f
            clearColors[i * 4 + 2] = clear.b / 255f
            clearColors[i * 4 + 3] = clear.a / 255f
            clearEnabled[i] = true
        }
        val pass = Jni.gpuBeginRenderPass(check(), textures, mipLevels, layers, loadOps, storeOps, clearColors, clearEnabled)
        if (pass == 0L) return null
        return JvmSDLGPURenderPass(pass)
    }

    override fun pushVertexUniformData(slot: Int, data: ByteArray) {
        if (data.isEmpty()) return
        Jni.gpuPushVertexUniformData(check(), slot, data)
    }

    override fun pushFragmentUniformData(slot: Int, data: ByteArray) {
        Jni.gpuPushFragmentUniformData(check(), slot, data)
    }

    override fun uploadToBuffer(buffer: SDLGPUBuffer, data: ByteArray, offset: Int): Boolean {
        val b = buffer.ptr
        if (offset < 0 || offset > buffer.size || data.size > buffer.size - offset) return false
        if (data.isEmpty()) return true
        return Jni.gpuUploadToBufferInCmd(device.check(), check(), b, data, offset)
    }

    override fun beginComputePass(
        storageTextures: List<SDLGPUStorageTextureBinding>,
        storageBuffers: List<SDLGPUStorageBufferBinding>,
    ): SDLGPUComputePass? {
        val tex = LongArray(storageTextures.size) { i -> storageTextures[i].texture.ptr }
        val mips = IntArray(storageTextures.size) { storageTextures[it].mipLevel }
        val layers = IntArray(storageTextures.size) { storageTextures[it].layer }
        val texCycles = BooleanArray(storageTextures.size) { storageTextures[it].cycle }
        val buf = LongArray(storageBuffers.size) { i -> storageBuffers[i].buffer.ptr }
        val bufCycles = BooleanArray(storageBuffers.size) { storageBuffers[it].cycle }
        val pass = Jni.gpuBeginComputePass(
            check(),
            tex.takeIf { it.isNotEmpty() }, mips.takeIf { it.isNotEmpty() }, layers.takeIf { it.isNotEmpty() }, texCycles.takeIf { it.isNotEmpty() },
            buf.takeIf { it.isNotEmpty() }, bufCycles.takeIf { it.isNotEmpty() },
        )
        if (pass == 0L) return null
        return JvmSDLGPUComputePass(pass, this)
    }

    override fun blit(info: SDLGPUBlitInfo): Boolean {
        val src = info.source.texture
        val dst = info.destination.texture
        val c = info.clearColor
        return Jni.gpuBlit(
            check(),
            src.ptr, info.source.mipLevel, info.source.layerOrDepthPlane, info.source.x, info.source.y, info.source.width, info.source.height,
            dst.ptr, info.destination.mipLevel, info.destination.layerOrDepthPlane, info.destination.x, info.destination.y, info.destination.width, info.destination.height,
            info.loadOp, c.r / 255f, c.g / 255f, c.b / 255f, c.a / 255f,
            info.flipMode, info.filter, info.cycle,
        )
    }

    override fun copyTextureToTexture(
        source: SDLGPUTexture,
        destination: SDLGPUTexture,
        width: Int,
        height: Int,
        depth: Int,
        sourceX: Int,
        sourceY: Int,
        sourceZ: Int,
        destinationX: Int,
        destinationY: Int,
        destinationZ: Int,
    ): Boolean {
        val src = source
        val dst = destination
        return Jni.gpuCopyTextureToTexture(
            check(),
            src.ptr, 0, 0, sourceX, sourceY, sourceZ,
            dst.ptr, 0, 0, destinationX, destinationY, destinationZ,
            width, height, depth,
        )
    }

    override fun end() {
        if (ptrValue == 0L) throw IllegalStateException("SDL GPU command buffer is closed")
    }

    override fun close() {
        val cmd = ptrValue
        if (cmd == 0L) return
        ptrValue = 0L
        Jni.gpuCancelCommandBuffer(cmd)
    }
}

internal class JvmSDLGPUDevice internal constructor(ptr: Long) : SDLGPUDevice {

    private var ptrValue: Long = ptr

    override val ptr: Long
        get() = ptrValue

    internal fun check(): Long = ptrValue.also {
        if (it == 0L) throw IllegalStateException("SDL GPU device is closed")
    }

    override val shaderFormats: Int
        get() = Jni.gpuGetShaderFormats(check())

    override fun claimWindow(window: SDLWindow): Boolean {
        val w = (window as? JvmSDLWindow)?.ptr ?: throw IllegalArgumentException("window is not a JVM SDL window")
        return Jni.gpuClaimWindow(check(), w)
    }

    override fun releaseDrawable(window: SDLWindow) {
        val w = (window as? JvmSDLWindow)?.ptr ?: throw IllegalArgumentException("window is not a JVM SDL window")
        Jni.gpuReleaseWindow(check(), w)
    }

    override fun getWindowFormat(window: SDLWindow): Int? {
        val w = (window as? JvmSDLWindow)?.ptr ?: throw IllegalArgumentException("window is not a JVM SDL window")
        val format = Jni.gpuGetSwapchainTextureFormat(check(), w)
        return if (format == 0) null else format
    }

    override fun acquireSwapchainTexture(commandBuffer: SDLGPUCommandBuffer, window: SDLWindow): SDLGPUWindowTexture? {
        val cmd = (commandBuffer as? JvmSDLGPUCommandBuffer)?.ptrValue
            ?: throw IllegalArgumentException("command buffer is not a JVM SDL GPU command buffer")
        val w = (window as? JvmSDLWindow)?.ptr ?: throw IllegalArgumentException("window is not a JVM SDL window")
        val result = Jni.gpuWaitAndAcquireSwapchainTexture(cmd, w) ?: return null
        val format = Jni.gpuGetSwapchainTextureFormat(check(), w)
        return SDLGPUWindowTexture(
            // The swapchain texture is managed by SDL and must not be released
            // by the user, so the wrapper is non-owning.
            texture = result[0].takeIf { it != 0L }?.let {
                JvmSDLGPUTexture(
                    it,
                    this@JvmSDLGPUDevice,
                    blockSize = Jni.gpuTextureFormatTexelBlockSize(format),
                    blockWidth = Jni.gpuTextureFormatBlockWidth(format),
                    blockHeight = Jni.gpuTextureFormatBlockHeight(format),
                    owned = false,
                )
            },
            srcRect = SDLRect(0, 0, result[1].toInt(), result[2].toInt()),
        )
    }

    override fun createTexture(createInfo: SDLGPUTextureCreateInfo): SDLGPUTexture? {
        val texture = Jni.gpuCreateTexture(
            check(),
            createInfo.type,
            createInfo.format,
            createInfo.usage,
            createInfo.width,
            createInfo.height,
            createInfo.layerCountOrDepth,
            createInfo.numLevels,
            createInfo.sampleCount,
        )
        if (texture == 0L) {
            return null
        }
        return JvmSDLGPUTexture(
            texture,
            this@JvmSDLGPUDevice,
            blockSize = Jni.gpuTextureFormatTexelBlockSize(createInfo.format),
            blockWidth = Jni.gpuTextureFormatBlockWidth(createInfo.format),
            blockHeight = Jni.gpuTextureFormatBlockHeight(createInfo.format),
        )
    }

    override fun createBuffer(createInfo: SDLGPUBufferCreateInfo): SDLGPUBuffer? {
        val buffer = Jni.gpuCreateBuffer(check(), createInfo.usage, createInfo.size)
        if (buffer == 0L) {
            return null
        } else {
            return JvmSDLGPUBuffer(buffer, this@JvmSDLGPUDevice, createInfo.size)
        }
    }

    override fun createShader(
        code: ByteArray,
        format: Int,
        stage: Int,
        entryPoint: String,
        numSamplers: Int,
        numStorageTextures: Int,
        numStorageBuffers: Int,
        numUniformBuffers: Int,
    ): SDLGPUShader? {
        val shader = Jni.gpuCreateShader(
            check(),
            code,
            format,
            stage,
            entryPoint,
            numSamplers,
            numStorageTextures,
            numStorageBuffers,
            numUniformBuffers,
        )
        return if (shader == 0L) null else JvmSDLGPUShader(shader, this@JvmSDLGPUDevice)
    }

    override fun createGraphicsPipeline(createInfo: SDLGPUGraphicsPipelineCreateInfo): SDLGPUGraphicsPipeline? {
        val vertex = createInfo.vertexShader as? JvmSDLGPUShader
            ?: throw IllegalArgumentException("vertex shader is not a JVM SDL GPU shader")
        val fragment = createInfo.fragmentShader as? JvmSDLGPUShader
            ?: throw IllegalArgumentException("fragment shader is not a JVM SDL GPU shader")

        val buffers = createInfo.vertexInputState.vertexBufferDescriptions
        val attributes = createInfo.vertexInputState.vertexAttributes
        val vbDesc = IntArray(buffers.size * 4)
        for (i in buffers.indices) {
            vbDesc[i * 4] = buffers[i].slot
            vbDesc[i * 4 + 1] = buffers[i].pitch
            vbDesc[i * 4 + 2] = buffers[i].inputRate
            vbDesc[i * 4 + 3] = buffers[i].instanceStepRate
        }
        val vaDesc = IntArray(attributes.size * 4)
        for (i in attributes.indices) {
            vaDesc[i * 4] = attributes[i].location
            vaDesc[i * 4 + 1] = attributes[i].bufferSlot
            vaDesc[i * 4 + 2] = attributes[i].format
            vaDesc[i * 4 + 3] = attributes[i].offset
        }

        val targets = createInfo.targetDescriptions
        val targetFormats = IntArray(targets.size) { targets[it].format }
        val blendStates = IntArray(targets.size * 7)
        for (i in targets.indices) {
            val blend = targets[i].blendState
            blendStates[i * 7] = blend.srcColorBlendFactor
            blendStates[i * 7 + 1] = blend.dstColorBlendFactor
            blendStates[i * 7 + 2] = blend.colorBlendOp
            blendStates[i * 7 + 3] = blend.srcAlphaBlendFactor
            blendStates[i * 7 + 4] = blend.dstAlphaBlendFactor
            blendStates[i * 7 + 5] = blend.alphaBlendOp
            blendStates[i * 7 + 6] = blend.colorWriteMask
        }

        val rs = createInfo.rasterizerState
        val ds = createInfo.depthStencilState
        val pipeline = Jni.gpuCreateGraphicsPipeline(
            check(),
            vertex.ptr,
            fragment.ptr,
            createInfo.primitiveType,
            vbDesc,
            vaDesc,
            rs.fillMode,
            rs.cullMode,
            rs.frontFace,
            ds.compareOp,
            ds.enableDepthTest,
            ds.enableDepthWrite,
            targetFormats,
            blendStates,
        )
        if (pipeline == 0L) return null
        return JvmSDLGPUGraphicsPipeline(pipeline, this@JvmSDLGPUDevice)
    }

    override fun createSampler(createInfo: SDLGPUSamplerCreateInfo): SDLGPUSampler? {
        val sampler = Jni.gpuCreateSampler(
            check(),
            createInfo.minFilter,
            createInfo.magFilter,
            createInfo.mipmapMode,
            createInfo.addressModeU,
            createInfo.addressModeV,
            createInfo.addressModeW,
            createInfo.maxAnisotropy,
        )
        if (sampler == 0L) return null
        return JvmSDLGPUSampler(sampler, this@JvmSDLGPUDevice)
    }

    override fun createComputePipeline(createInfo: SDLGPUComputePipelineCreateInfo): SDLGPUComputePipeline? {
        val pipeline = Jni.gpuCreateComputePipeline(
            check(),
            createInfo.code,
            createInfo.format,
            createInfo.entryPoint,
            createInfo.numSamplers,
            createInfo.numReadonlyStorageTextures,
            createInfo.numReadonlyStorageBuffers,
            createInfo.numReadwriteStorageTextures,
            createInfo.numReadwriteStorageBuffers,
            createInfo.numUniformBuffers,
            createInfo.threadcountX,
            createInfo.threadcountY,
            createInfo.threadcountZ,
        )
        if (pipeline == 0L) return null
        return JvmSDLGPUComputePipeline(pipeline, this@JvmSDLGPUDevice)
    }

    override fun adoptTexture(rawPtr: Long, bytesPerPixel: Int): SDLGPUTexture {
        if (rawPtr == 0L) throw IllegalArgumentException("cannot adopt a null texture")
        return JvmSDLGPUTexture(
            rawPtr,
            this@JvmSDLGPUDevice,
            blockSize = bytesPerPixel.coerceAtLeast(0),
        )
    }

    override fun beginCommandBuffer(): SDLGPUCommandBuffer? {
        val cmd = Jni.gpuAcquireCommandBuffer(check())
        if (cmd == 0L) return null
        return JvmSDLGPUCommandBuffer(cmd, this)
    }

    override fun submit(commandBuffer: SDLGPUCommandBuffer): Boolean {
        val native = commandBuffer as? JvmSDLGPUCommandBuffer
            ?: throw IllegalArgumentException("command buffer is not a JVM SDL GPU command buffer")
        val cmd = native.check()
        val ok = Jni.gpuSubmitCommandBuffer(cmd)
        if (ok) {
            native.ptrValue = 0L
        }
        return ok
    }

    override fun submitAndAcquireFence(commandBuffer: SDLGPUCommandBuffer): SDLGPUFence? {
        val native = commandBuffer as? JvmSDLGPUCommandBuffer
            ?: throw IllegalArgumentException("command buffer is not a JVM SDL GPU command buffer")
        val cmd = native.check()
        val fence = Jni.gpuSubmitCommandBufferAndAcquireFence(cmd)
        if (fence == 0L) return null
        native.ptrValue = 0L
        return JvmSDLGPUFence(fence, this)
    }

    override fun waitForFences(fences: List<SDLGPUFence>): Boolean {
        if (fences.isEmpty()) return true
        val ptrs = LongArray(fences.size) { i ->
            (fences[i] as? JvmSDLGPUFence)?.ptr
                ?: throw IllegalArgumentException("fence is not a JVM SDL GPU fence")
        }
        return Jni.gpuWaitForFences(check(), ptrs)
    }

    override fun present(window: SDLWindow) {
        val w = (window as? JvmSDLWindow)?.ptr ?: throw IllegalArgumentException("window is not a JVM SDL window")
        // The frame is presented by SDL_SubmitGPUCommandBuffer (the swapchain
        // texture is presented when its command buffer completes); this only
        // synchronizes with the swapchain for the next frame.
        Jni.gpuWaitForGPUSwapchain(check(), w)
    }

    override fun waitForIdle(): Boolean = Jni.gpuWaitForGPUIdle(check())

    internal fun uploadToBuffer(buffer: JvmSDLGPUBuffer, data: ByteArray, offset: Int): Boolean {
        if (offset < 0 || offset > buffer.size || data.size > buffer.size - offset) return false
        if (data.isEmpty()) return true
        return Jni.gpuUploadToBuffer(check(), buffer.ptr, data, offset)
    }

    internal fun uploadToTexture(texture: JvmSDLGPUTexture, data: ByteArray, bytesPerRow: Int, x: Int, y: Int, width: Int, height: Int): Boolean {
        if (data.isEmpty()) return true
        if (width <= 0 || height <= 0 || bytesPerRow <= 0 || x < 0 || y < 0) return false
        val blockSize = texture.blockSize
        if (blockSize <= 0 || bytesPerRow % blockSize != 0) return false
        val rows = (height + texture.blockHeight - 1) / texture.blockHeight
        if (data.size.toLong() < bytesPerRow.toLong() * rows) return false
        // SDL3's pixels_per_row counts pixels (or compressed blocks for
        // block-compressed formats), not bytes.
        val pixelsPerRow = bytesPerRow.toLong() / blockSize * texture.blockWidth
        if (pixelsPerRow <= 0 || pixelsPerRow < width || pixelsPerRow > Int.MAX_VALUE) return false
        return Jni.gpuUploadToTexture(check(), texture.ptr, data, pixelsPerRow.toInt(), x, y, width, height)
    }

    /** Copies the texture's [width]x[height] region back to the CPU (RGBA8), blocking on a fence. */
    internal fun downloadFromTexture(texture: JvmSDLGPUTexture, width: Int, height: Int): ByteArray? =
        Jni.gpuDownloadFromTexture(check(), texture.ptr, width, height)

    override fun close() {
        val device = ptrValue
        if (device == 0L) return
        ptrValue = 0L
        Jni.gpuDestroyDevice(device)
    }
}

actual object SDLGPU {

    actual val isSupported: Boolean
        get() = Jni.gpuIsSupported(
            SDLGPUShaderFormat.SPIRV or SDLGPUShaderFormat.MSL or SDLGPUShaderFormat.DXIL or SDLGPUShaderFormat.DXBC or SDLGPUShaderFormat.METALLIB,
        )

    actual fun createDevice(debugMode: Boolean, shaderFormats: Int): SDLGPUDevice? {
        // format_flags=0 means "any shader format" per the SDL3 docs, but some
        // bundled SDL builds reject it, so callers pass the formats they can
        // supply (defaulting to all supported formats).
        val formats = shaderFormats
        return createGpuDeviceWithVulkanLoaderFallback(
            System.getProperty("os.name").orEmpty().startsWith("Mac"),
        ) {
            val device = Jni.gpuCreateDevice(formats, debugMode)
            if (device == 0L) null else JvmSDLGPUDevice(device)
        }
    }

    actual val drivers: List<String>
        get() = (0 until Jni.gpuGetNumDrivers()).mapNotNull { Jni.gpuGetDriver(it) }
}
