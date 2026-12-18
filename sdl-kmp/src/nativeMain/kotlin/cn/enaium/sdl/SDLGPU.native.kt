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

import cnames.structs.SDL_GPUCommandBuffer
import cnames.structs.SDL_GPUBuffer
import cnames.structs.SDL_GPUComputePass
import cnames.structs.SDL_GPUComputePipeline
import cnames.structs.SDL_GPUDevice
import cnames.structs.SDL_GPUFence
import cnames.structs.SDL_GPUGraphicsPipeline
import cnames.structs.SDL_GPURenderPass
import cnames.structs.SDL_GPUSampler
import cnames.structs.SDL_GPUShader
import cnames.structs.SDL_GPUTexture
import cnames.structs.SDL_GPUTransferBuffer
import cnames.structs.SDL_Window
import kotlinx.cinterop.*
import kotlin.native.OsFamily
import kotlin.native.Platform
import platform.posix.memcpy
import sdl3.*

private fun textureTypeOf(value: Int): SDL_GPUTextureType = when (value) {
    SDLGPUTextureType.D2D_ARRAY -> SDL_GPUTextureType.SDL_GPU_TEXTURETYPE_2D_ARRAY
    SDLGPUTextureType.D3D -> SDL_GPUTextureType.SDL_GPU_TEXTURETYPE_3D
    SDLGPUTextureType.CUBE -> SDL_GPUTextureType.SDL_GPU_TEXTURETYPE_CUBE
    SDLGPUTextureType.CUBE_ARRAY -> SDL_GPUTextureType.SDL_GPU_TEXTURETYPE_CUBE_ARRAY
    else -> SDL_GPUTextureType.SDL_GPU_TEXTURETYPE_2D
}

private fun loadOpOf(value: Int): SDL_GPULoadOp = when (value) {
    SDLGPULoadOp.LOAD -> SDL_GPULoadOp.SDL_GPU_LOADOP_LOAD
    SDLGPULoadOp.DONT_CARE -> SDL_GPULoadOp.SDL_GPU_LOADOP_DONT_CARE
    else -> SDL_GPULoadOp.SDL_GPU_LOADOP_CLEAR
}

private fun storeOpOf(value: Int): SDL_GPUStoreOp = when (value) {
    SDLGPUStoreOp.DONT_CARE -> SDL_GPUStoreOp.SDL_GPU_STOREOP_DONT_CARE
    SDLGPUStoreOp.RESOLVE -> SDL_GPUStoreOp.SDL_GPU_STOREOP_RESOLVE
    SDLGPUStoreOp.RESOLVE_AND_STORE -> SDL_GPUStoreOp.SDL_GPU_STOREOP_RESOLVE_AND_STORE
    else -> SDL_GPUStoreOp.SDL_GPU_STOREOP_STORE
}

private fun vertexInputRateOf(value: Int): SDL_GPUVertexInputRate = when (value) {
    SDLGPUVertexInputRate.INSTANCE -> SDL_GPUVertexInputRate.SDL_GPU_VERTEXINPUTRATE_INSTANCE
    else -> SDL_GPUVertexInputRate.SDL_GPU_VERTEXINPUTRATE_VERTEX
}

private fun compareOpOf(value: Int): SDL_GPUCompareOp = when (value) {
    SDLGPUCompareOp.NEVER -> SDL_GPUCompareOp.SDL_GPU_COMPAREOP_NEVER
    SDLGPUCompareOp.LESS -> SDL_GPUCompareOp.SDL_GPU_COMPAREOP_LESS
    SDLGPUCompareOp.EQUAL -> SDL_GPUCompareOp.SDL_GPU_COMPAREOP_EQUAL
    SDLGPUCompareOp.LESS_EQUAL -> SDL_GPUCompareOp.SDL_GPU_COMPAREOP_LESS_OR_EQUAL
    SDLGPUCompareOp.GREATER -> SDL_GPUCompareOp.SDL_GPU_COMPAREOP_GREATER
    SDLGPUCompareOp.NOT_EQUAL -> SDL_GPUCompareOp.SDL_GPU_COMPAREOP_NOT_EQUAL
    SDLGPUCompareOp.GREATER_EQUAL -> SDL_GPUCompareOp.SDL_GPU_COMPAREOP_GREATER_OR_EQUAL
    SDLGPUCompareOp.ALWAYS -> SDL_GPUCompareOp.SDL_GPU_COMPAREOP_ALWAYS
    else -> SDL_GPUCompareOp.SDL_GPU_COMPAREOP_INVALID
}

private fun blendFactorOf(value: Int): SDL_GPUBlendFactor = when (value) {
    SDLGPUBlendFactor.ONE -> SDL_GPUBlendFactor.SDL_GPU_BLENDFACTOR_ONE
    SDLGPUBlendFactor.SRC_COLOR -> SDL_GPUBlendFactor.SDL_GPU_BLENDFACTOR_SRC_COLOR
    SDLGPUBlendFactor.ONE_MINUS_SRC_COLOR -> SDL_GPUBlendFactor.SDL_GPU_BLENDFACTOR_ONE_MINUS_SRC_COLOR
    SDLGPUBlendFactor.DST_COLOR -> SDL_GPUBlendFactor.SDL_GPU_BLENDFACTOR_DST_COLOR
    SDLGPUBlendFactor.ONE_MINUS_DST_COLOR -> SDL_GPUBlendFactor.SDL_GPU_BLENDFACTOR_ONE_MINUS_DST_COLOR
    SDLGPUBlendFactor.SRC_ALPHA -> SDL_GPUBlendFactor.SDL_GPU_BLENDFACTOR_SRC_ALPHA
    SDLGPUBlendFactor.ONE_MINUS_SRC_ALPHA -> SDL_GPUBlendFactor.SDL_GPU_BLENDFACTOR_ONE_MINUS_SRC_ALPHA
    SDLGPUBlendFactor.DST_ALPHA -> SDL_GPUBlendFactor.SDL_GPU_BLENDFACTOR_DST_ALPHA
    SDLGPUBlendFactor.ONE_MINUS_DST_ALPHA -> SDL_GPUBlendFactor.SDL_GPU_BLENDFACTOR_ONE_MINUS_DST_ALPHA
    SDLGPUBlendFactor.SRC_ALPHA_SATURATE -> SDL_GPUBlendFactor.SDL_GPU_BLENDFACTOR_SRC_ALPHA_SATURATE
    SDLGPUBlendFactor.CONSTANT_COLOR -> SDL_GPUBlendFactor.SDL_GPU_BLENDFACTOR_CONSTANT_COLOR
    SDLGPUBlendFactor.ONE_MINUS_CONSTANT_COLOR -> SDL_GPUBlendFactor.SDL_GPU_BLENDFACTOR_ONE_MINUS_CONSTANT_COLOR
    else -> SDL_GPUBlendFactor.SDL_GPU_BLENDFACTOR_ZERO
}

private fun blendOpOf(value: Int): SDL_GPUBlendOp = when (value) {
    SDLGPUBlendOp.SUBTRACT -> SDL_GPUBlendOp.SDL_GPU_BLENDOP_SUBTRACT
    SDLGPUBlendOp.REVERSE_SUBTRACT -> SDL_GPUBlendOp.SDL_GPU_BLENDOP_REVERSE_SUBTRACT
    SDLGPUBlendOp.MINIMUM -> SDL_GPUBlendOp.SDL_GPU_BLENDOP_MIN
    SDLGPUBlendOp.MAXIMUM -> SDL_GPUBlendOp.SDL_GPU_BLENDOP_MAX
    else -> SDL_GPUBlendOp.SDL_GPU_BLENDOP_ADD
}

private fun filterOf(value: Int): SDL_GPUFilter = when (value) {
    SDLGPUFilter.LINEAR -> SDL_GPUFilter.SDL_GPU_FILTER_LINEAR
    else -> SDL_GPUFilter.SDL_GPU_FILTER_NEAREST
}

private fun mipmapModeOf(value: Int): SDL_GPUSamplerMipmapMode = when (value) {
    SDLGPUSamplerMipmapMode.LINEAR -> SDL_GPUSamplerMipmapMode.SDL_GPU_SAMPLERMIPMAPMODE_LINEAR
    else -> SDL_GPUSamplerMipmapMode.SDL_GPU_SAMPLERMIPMAPMODE_NEAREST
}

private fun addressModeOf(value: Int): SDL_GPUSamplerAddressMode = when (value) {
    SDLGPUSamplerAddressMode.REPEAT -> SDL_GPUSamplerAddressMode.SDL_GPU_SAMPLERADDRESSMODE_REPEAT
    SDLGPUSamplerAddressMode.MIRRORED_REPEAT -> SDL_GPUSamplerAddressMode.SDL_GPU_SAMPLERADDRESSMODE_MIRRORED_REPEAT
    else -> SDL_GPUSamplerAddressMode.SDL_GPU_SAMPLERADDRESSMODE_CLAMP_TO_EDGE
}

private fun shaderStageOf(value: Int): SDL_GPUShaderStage = when (value) {
    SDLGPUShaderStage.FRAGMENT -> SDL_GPUShaderStage.SDL_GPU_SHADERSTAGE_FRAGMENT
    else -> SDL_GPUShaderStage.SDL_GPU_SHADERSTAGE_VERTEX
}

// =========================================================================
// Native GPU handles
// =========================================================================

internal class NativeSDLGPUShader internal constructor(raw: CPointer<SDL_GPUShader>?, private val device: NativeSDLGPUDevice) : SDLGPUShader {

    internal var raw: CPointer<SDL_GPUShader>? = raw

    override val ptr: Long
        get() = raw?.rawValue?.toLong() ?: 0L

    override fun close() {
        val shader = raw ?: return
        raw = null
        SDL_ReleaseGPUShader(device.check(), shader)
    }
}

internal class NativeSDLGPUGraphicsPipeline internal constructor(raw: CPointer<SDL_GPUGraphicsPipeline>?, private val device: NativeSDLGPUDevice) : SDLGPUGraphicsPipeline {

    internal var raw: CPointer<SDL_GPUGraphicsPipeline>? = raw

    override val ptr: Long
        get() = raw?.rawValue?.toLong() ?: 0L

    override fun close() {
        val pipeline = raw ?: return
        raw = null
        SDL_ReleaseGPUGraphicsPipeline(device.check(), pipeline)
    }
}

internal class NativeSDLGPUComputePipeline internal constructor(raw: CPointer<SDL_GPUComputePipeline>?, private val device: NativeSDLGPUDevice) : SDLGPUComputePipeline {

    internal var raw: CPointer<SDL_GPUComputePipeline>? = raw

    override val ptr: Long
        get() = raw?.rawValue?.toLong() ?: 0L

    override fun close() {
        val pipeline = raw ?: return
        raw = null
        SDL_ReleaseGPUComputePipeline(device.check(), pipeline)
    }
}

internal class NativeSDLGPUTexture internal constructor(
    raw: CPointer<SDL_GPUTexture>?,
    private val device: NativeSDLGPUDevice,
    internal val blockSize: Int,
    internal val blockWidth: Int = 1,
    internal val blockHeight: Int = 1,
    private val owned: Boolean = true,
) : SDLGPUTexture {

    internal var raw: CPointer<SDL_GPUTexture>? = raw

    override val ptr: Long
        get() = raw?.rawValue?.toLong() ?: 0L

    override fun upload(data: ByteArray, bytesPerRow: Int, x: Int, y: Int, width: Int, height: Int): Boolean {
        val texture = checkTexture() ?: return false
        return device.uploadToTexture(this, data, bytesPerRow, x, y, width, height)
    }

    override fun download(width: Int, height: Int): ByteArray? {
        val tex = checkTexture() ?: return null
        return device.downloadFromTexture(this, width, height)
    }

    private fun checkTexture(): CPointer<SDL_GPUTexture>? = raw

    override fun close() {
        val texture = raw ?: return
        raw = null
        if (owned) SDL_ReleaseGPUTexture(device.check(), texture)
    }
}

internal class NativeSDLGPUBuffer internal constructor(
    raw: CPointer<SDL_GPUBuffer>?,
    private val device: NativeSDLGPUDevice,
    private val bufferSize: Int,
) : SDLGPUBuffer {

    internal var raw: CPointer<SDL_GPUBuffer>? = raw

    override val ptr: Long
        get() = raw?.rawValue?.toLong() ?: 0L

    override val size: Int
        get() = bufferSize

    override fun setData(data: ByteArray, offset: Int): Boolean {
        val buffer = raw ?: return false
        if (offset + data.size > bufferSize) return false
        return device.uploadToBuffer(this, data, offset)
    }

    override fun close() {
        val buffer = raw ?: return
        raw = null
        SDL_ReleaseGPUBuffer(device.check(), buffer)
    }
}

internal class NativeSDLGPUSampler internal constructor(raw: CPointer<SDL_GPUSampler>?, private val device: NativeSDLGPUDevice) : SDLGPUSampler {

    internal var raw: CPointer<SDL_GPUSampler>? = raw

    override val ptr: Long
        get() = raw?.rawValue?.toLong() ?: 0L

    override fun close() {
        val sampler = raw ?: return
        raw = null
        SDL_ReleaseGPUSampler(device.check(), sampler)
    }
}

internal class NativeSDLGPUFence internal constructor(raw: CPointer<SDL_GPUFence>?, private val device: NativeSDLGPUDevice) : SDLGPUFence {

    internal var raw: CPointer<SDL_GPUFence>? = raw

    override val ptr: Long
        get() = raw?.rawValue?.toLong() ?: 0L

    override val signaled: Boolean
        get() = raw?.let { SDL_QueryGPUFence(device.check(), it) } ?: false

    override fun wait(timeoutMs: Int): Boolean {
        val fence = raw ?: return true
        if (timeoutMs <= 0) return device.waitForFences(listOf(this))
        val start = SDL_GetTicksNS()
        val limit = start + timeoutMs.toULong() * 1_000_000uL
        while (true) {
            if (SDL_QueryGPUFence(device.check(), fence)) return true
            if (SDL_GetTicksNS() >= limit) return false
            SDL_Delay(1u)
        }
    }

    override fun close() {
        val fence = raw ?: return
        raw = null
        SDL_ReleaseGPUFence(device.check(), fence)
    }
}

internal class NativeSDLGPURenderPass internal constructor(
    raw: CPointer<SDL_GPURenderPass>?,
    private val device: NativeSDLGPUDevice,
    private val commandBuffer: CPointer<SDL_GPUCommandBuffer>?,
) : SDLGPURenderPass {

    internal var raw: CPointer<SDL_GPURenderPass>? = raw

    // SDL_BindGPUFragmentSamplers always takes combined texture+sampler
    // bindings. Track each slot so the separate bindGraphicsTextures /
    // bindGraphicsSamplers calls can fill in the missing half from previous
    // bindings instead of passing null pointers that backends dereference.
    private val boundTextures = HashMap<Int, CPointer<SDL_GPUTexture>>()
    private val boundSamplers = HashMap<Int, CPointer<SDL_GPUSampler>>()

    override val ptr: Long
        get() = raw?.rawValue?.toLong() ?: 0L

    private fun check(): CPointer<SDL_GPURenderPass> =
        raw ?: throw IllegalStateException("SDL GPU render pass is closed")

    override fun bindGraphicsPipeline(pipeline: SDLGPUGraphicsPipeline) {
        val p = (pipeline as? NativeSDLGPUGraphicsPipeline)?.raw
            ?: throw IllegalArgumentException("pipeline is not a native SDL GPU pipeline")
        SDL_BindGPUGraphicsPipeline(check(), p)
    }

    override fun setViewport(viewport: SDLGPUViewport) {
        memScoped {
            val v = alloc<SDL_GPUViewport>()
            v.x = viewport.x
            v.y = viewport.y
            v.w = viewport.width
            v.h = viewport.height
            v.min_depth = viewport.minDepth
            v.max_depth = viewport.maxDepth
            SDL_SetGPUViewport(check(), v.ptr)
        }
    }

    override fun setScissor(x: Int, y: Int, width: Int, height: Int) {
        memScoped {
            val r = alloc<SDL_Rect>()
            r.x = x
            r.y = y
            r.w = width
            r.h = height
            SDL_SetGPUScissor(check(), r.ptr)
        }
    }

    override fun bindVertexBuffers(vararg buffers: Pair<SDLGPUBuffer, Int>) = memScoped {
        if (buffers.isEmpty()) return
        val bindings = allocArray<SDL_GPUBufferBinding>(buffers.size)
        for (i in buffers.indices) {
            val (buffer, offset) = buffers[i]
            bindings[i].buffer = buffer.nativePtr
                ?: throw IllegalArgumentException("buffer is not a native SDL GPU buffer")
            bindings[i].offset = offset.toUInt()
        }
        SDL_BindGPUVertexBuffers(check(), 0u, bindings, buffers.size.toUInt())
    }

    override fun bindIndexBuffer(buffer: SDLGPUBuffer, indexSize: Int) {
        val b = buffer.nativePtr
            ?: throw IllegalArgumentException("buffer is not a native SDL GPU buffer")
        memScoped {
            val binding = alloc<SDL_GPUBufferBinding>()
            binding.buffer = b
            binding.offset = 0u
            val indexSizeEnum = if (indexSize == SDLGPUIndexElementSize.UINT32) {
                SDL_GPUIndexElementSize.SDL_GPU_INDEXELEMENTSIZE_32BIT
            } else {
                SDL_GPUIndexElementSize.SDL_GPU_INDEXELEMENTSIZE_16BIT
            }
            SDL_BindGPUIndexBuffer(check(), binding.ptr, indexSizeEnum)
        }
    }

    override fun bindGraphicsSamplers(slot: Int, vararg samplers: SDLGPUSampler) = memScoped {
        if (samplers.isEmpty()) return
        val arr = allocArray<SDL_GPUTextureSamplerBinding>(samplers.size)
        for (i in samplers.indices) {
            val index = slot + i
            val sampler = samplers[i].nativePtr
                ?: throw IllegalArgumentException("sampler is not a native SDL GPU sampler")
            val texture = boundTextures[index]
                ?: throw IllegalStateException(
                    "no texture bound at fragment slot $index; use bindGraphicsTextureSamplers or call bindGraphicsTextures first",
                )
            arr[i].texture = texture
            arr[i].sampler = sampler
            boundSamplers[index] = sampler
        }
        SDL_BindGPUFragmentSamplers(check(), slot.toUInt(), arr, samplers.size.toUInt())
    }

    override fun bindGraphicsTextures(slot: Int, vararg textures: SDLGPUTexture) = memScoped {
        if (textures.isEmpty()) return
        val arr = allocArray<SDL_GPUTextureSamplerBinding>(textures.size)
        for (i in textures.indices) {
            val index = slot + i
            val texture = textures[i].nativePtr
                ?: throw IllegalArgumentException("texture is not a native SDL GPU texture")
            val sampler = boundSamplers[index]
                ?: throw IllegalStateException(
                    "no sampler bound at fragment slot $index; use bindGraphicsTextureSamplers or call bindGraphicsSamplers first",
                )
            arr[i].texture = texture
            arr[i].sampler = sampler
            boundTextures[index] = texture
        }
        SDL_BindGPUFragmentSamplers(check(), slot.toUInt(), arr, textures.size.toUInt())
    }

    override fun bindGraphicsTextureSamplers(slot: Int, vararg bindings: Pair<SDLGPUTexture, SDLGPUSampler>) = memScoped {
        if (bindings.isEmpty()) return
        val arr = allocArray<SDL_GPUTextureSamplerBinding>(bindings.size)
        for (i in bindings.indices) {
            val (texture, sampler) = bindings[i]
            val t = texture.nativePtr
                ?: throw IllegalArgumentException("texture is not a native SDL GPU texture")
            val sp = sampler.nativePtr
                ?: throw IllegalArgumentException("sampler is not a native SDL GPU sampler")
            arr[i].texture = t
            arr[i].sampler = sp
            boundTextures[slot + i] = t
            boundSamplers[slot + i] = sp
        }
        SDL_BindGPUFragmentSamplers(check(), slot.toUInt(), arr, bindings.size.toUInt())
    }

    override fun bindGraphicsStorageTextures(slot: Int, vararg textures: SDLGPUTexture) = memScoped {
        if (textures.isEmpty()) return
        val arr = allocArray<CPointerVar<SDL_GPUTexture>>(textures.size)
        for (i in textures.indices) {
            arr[i] = textures[i].nativePtr
                ?: throw IllegalArgumentException("texture is not a native SDL GPU texture")
        }
        SDL_BindGPUFragmentStorageTextures(check(), slot.toUInt(), arr, textures.size.toUInt())
    }

    override fun bindGraphicsStorageBuffers(slot: Int, vararg buffers: SDLGPUBuffer) = memScoped {
        if (buffers.isEmpty()) return
        val arr = allocArray<CPointerVar<SDL_GPUBuffer>>(buffers.size)
        for (i in buffers.indices) {
            arr[i] = buffers[i].nativePtr
                ?: throw IllegalArgumentException("buffer is not a native SDL GPU buffer")
        }
        SDL_BindGPUFragmentStorageBuffers(check(), slot.toUInt(), arr, buffers.size.toUInt())
    }

    override fun pushVertexUniformData(slot: Int, data: ByteArray) {
        val cmd = commandBuffer ?: throw IllegalStateException("no command buffer for render pass")
        if (data.isEmpty()) return
        data.usePinned { pinned ->
            SDL_PushGPUVertexUniformData(cmd, slot.toUInt(), pinned.addressOf(0), data.size.toUInt())
        }
    }

    override fun drawPrimitives(vertexCount: Int, instanceCount: Int, firstVertex: Int, firstInstance: Int) {
        SDL_DrawGPUPrimitives(check(), vertexCount.toUInt(), instanceCount.toUInt(), firstVertex.toUInt(), firstInstance.toUInt())
    }

    override fun drawIndexedPrimitives(indexCount: Int, instanceCount: Int, firstIndex: Int, vertexOffset: Int, firstInstance: Int) {
        SDL_DrawGPUIndexedPrimitives(check(), indexCount.toUInt(), instanceCount.toUInt(), firstIndex.toUInt(), vertexOffset.toInt(), firstInstance.toUInt())
    }

    override fun end() {
        val pass = raw ?: return
        raw = null
        SDL_EndGPURenderPass(pass)
    }

    override fun close() = end()
}

internal class NativeSDLGPUComputePass internal constructor(
    raw: CPointer<SDL_GPUComputePass>?,
    private val device: NativeSDLGPUDevice,
    private val commandBuffer: CPointer<SDL_GPUCommandBuffer>?,
) : SDLGPUComputePass {

    internal var raw: CPointer<SDL_GPUComputePass>? = raw

    override val ptr: Long
        get() = raw?.rawValue?.toLong() ?: 0L

    private fun check(): CPointer<SDL_GPUComputePass> =
        raw ?: throw IllegalStateException("SDL GPU compute pass is closed")

    override fun bindComputePipeline(pipeline: SDLGPUComputePipeline) {
        val p = (pipeline as? NativeSDLGPUComputePipeline)?.raw
            ?: throw IllegalArgumentException("pipeline is not a native SDL GPU compute pipeline")
        SDL_BindGPUComputePipeline(check(), p)
    }

    override fun bindComputeSamplers(slot: Int, vararg bindings: Pair<SDLGPUTexture, SDLGPUSampler>) = memScoped {
        if (bindings.isEmpty()) return
        val arr = allocArray<SDL_GPUTextureSamplerBinding>(bindings.size)
        for (i in bindings.indices) {
            val (texture, sampler) = bindings[i]
            arr[i].texture = texture.nativePtr
                ?: throw IllegalArgumentException("texture is not a native SDL GPU texture")
            arr[i].sampler = sampler.nativePtr
                ?: throw IllegalArgumentException("sampler is not a native SDL GPU sampler")
        }
        SDL_BindGPUComputeSamplers(check(), slot.toUInt(), arr, bindings.size.toUInt())
    }

    override fun bindComputeStorageTextures(slot: Int, vararg textures: SDLGPUTexture) = memScoped {
        if (textures.isEmpty()) return
        val arr = allocArray<CPointerVar<SDL_GPUTexture>>(textures.size)
        for (i in textures.indices) {
            arr[i] = textures[i].nativePtr
                ?: throw IllegalArgumentException("texture is not a native SDL GPU texture")
        }
        SDL_BindGPUComputeStorageTextures(check(), slot.toUInt(), arr, textures.size.toUInt())
    }

    override fun bindComputeStorageBuffers(slot: Int, vararg buffers: SDLGPUBuffer) = memScoped {
        if (buffers.isEmpty()) return
        val arr = allocArray<CPointerVar<SDL_GPUBuffer>>(buffers.size)
        for (i in buffers.indices) {
            arr[i] = buffers[i].nativePtr
                ?: throw IllegalArgumentException("buffer is not a native SDL GPU buffer")
        }
        SDL_BindGPUComputeStorageBuffers(check(), slot.toUInt(), arr, buffers.size.toUInt())
    }

    override fun pushUniformData(slot: Int, data: ByteArray) {
        val cmd = commandBuffer ?: throw IllegalStateException("no command buffer for compute pass")
        if (data.isEmpty()) return
        data.usePinned { pinned ->
            SDL_PushGPUComputeUniformData(cmd, slot.toUInt(), pinned.addressOf(0), data.size.toUInt())
        }
    }

    override fun dispatch(groupCountX: Int, groupCountY: Int, groupCountZ: Int) {
        SDL_DispatchGPUCompute(check(), groupCountX.toUInt(), groupCountY.toUInt(), groupCountZ.toUInt())
    }

    override fun end() {
        val pass = raw ?: return
        raw = null
        SDL_EndGPUComputePass(pass)
    }

    override fun close() = end()
}

internal class NativeSDLGPUCommandBuffer internal constructor(
    raw: CPointer<SDL_GPUCommandBuffer>?,
    private val device: NativeSDLGPUDevice,
) : SDLGPUCommandBuffer {

    internal var raw: CPointer<SDL_GPUCommandBuffer>? = raw

    override val ptr: Long
        get() = raw?.rawValue?.toLong() ?: 0L

    private fun check(): CPointer<SDL_GPUCommandBuffer> =
        raw ?: throw IllegalStateException("SDL GPU command buffer is closed")

    override fun beginRenderPass(colorTargets: List<SDLGPUColorTargetInfo>): SDLGPURenderPass? = memScoped {
        if (colorTargets.isEmpty()) return null
        val targets = allocArray<SDL_GPUColorTargetInfo>(colorTargets.size)
        for (i in colorTargets.indices) {
            val t = colorTargets[i]
            targets[i].texture = t.texture.nativePtr
                ?: throw IllegalArgumentException("color target texture is not a native SDL GPU texture")
            targets[i].mip_level = t.mipLevel.toUInt()
            targets[i].layer_or_depth_plane = t.layerOrDepthPlane.toUInt()
            targets[i].clear_color.r = t.clearColor.r / 255f
            targets[i].clear_color.g = t.clearColor.g / 255f
            targets[i].clear_color.b = t.clearColor.b / 255f
            targets[i].clear_color.a = t.clearColor.a / 255f
            targets[i].load_op = loadOpOf(t.loadOp)
            targets[i].store_op = storeOpOf(t.storeOp)
        }
        val pass = SDL_BeginGPURenderPass(check(), targets, colorTargets.size.toUInt(), null)
        pass?.let { NativeSDLGPURenderPass(it, device, raw) }
    }

    override fun pushVertexUniformData(slot: Int, data: ByteArray) {
        if (data.isEmpty()) return
        data.usePinned { pinned ->
            SDL_PushGPUVertexUniformData(check(), slot.toUInt(), pinned.addressOf(0), data.size.toUInt())
        }
    }

    override fun pushFragmentUniformData(slot: Int, data: ByteArray) {
        if (data.isEmpty()) return
        data.usePinned { pinned ->
            SDL_PushGPUFragmentUniformData(check(), slot.toUInt(), pinned.addressOf(0), data.size.toUInt())
        }
    }

    override fun uploadToBuffer(buffer: SDLGPUBuffer, data: ByteArray, offset: Int): Boolean = memScoped {
        val native = buffer.nativePtr
            ?: throw IllegalArgumentException("buffer is not a native SDL GPU buffer")
        if (data.isEmpty()) return true
        if (offset + data.size > buffer.size) return false
        val dev = device.raw ?: return false
        val transfer = alloc<SDL_GPUTransferBufferCreateInfo>()
        transfer.usage = SDL_GPUTransferBufferUsage.SDL_GPU_TRANSFERBUFFERUSAGE_UPLOAD
        // SDL_CreateGPUTransferBuffer rejects sizes below 4 bytes.
        transfer.size = maxOf(data.size, 4).toUInt()
        val tbuffer = SDL_CreateGPUTransferBuffer(dev, transfer.ptr) ?: return false
        try {
            val mapped = SDL_MapGPUTransferBuffer(dev, tbuffer, false) ?: return false
            // memcpy, not a byte-by-byte Kotlin loop: this uploads the whole
            // vertex/index payload of a frame, and the loop was the single
            // largest cost of the GPU backend on native.
            data.usePinned { pinned -> memcpy(mapped, pinned.addressOf(0), data.size.convert()) }
            SDL_UnmapGPUTransferBuffer(dev, tbuffer)

            val pass = SDL_BeginGPUCopyPass(check()) ?: return false
            val src = alloc<SDL_GPUTransferBufferLocation>()
            src.transfer_buffer = tbuffer
            src.offset = 0u
            val region = alloc<SDL_GPUBufferRegion>()
            region.buffer = native
            region.offset = offset.toUInt()
            region.size = data.size.toUInt()
            SDL_UploadToGPUBuffer(pass, src.ptr, region.ptr, false)
            SDL_EndGPUCopyPass(pass)
            true
        } finally {
            SDL_ReleaseGPUTransferBuffer(dev, tbuffer)
        }
    }

    override fun end() {
        // The command buffer is submitted through SDLGPUDevice.submit; mark
        // it as no longer usable here so accidental double use fails fast.
        if (raw == null) throw IllegalStateException("SDL GPU command buffer is closed")
    }

    override fun beginComputePass(
        storageTextures: List<SDLGPUStorageTextureBinding>,
        storageBuffers: List<SDLGPUStorageBufferBinding>,
    ): SDLGPUComputePass? = memScoped {
        val texBindings = allocArray<SDL_GPUStorageTextureReadWriteBinding>(storageTextures.size)
        for (i in storageTextures.indices) {
            val t = storageTextures[i]
            texBindings[i].texture = t.texture.nativePtr
                ?: throw IllegalArgumentException("storage texture is not a native SDL GPU texture")
            texBindings[i].mip_level = t.mipLevel.toUInt()
            texBindings[i].layer = t.layer.toUInt()
            texBindings[i].cycle = t.cycle
        }
        val bufBindings = allocArray<SDL_GPUStorageBufferReadWriteBinding>(storageBuffers.size)
        for (i in storageBuffers.indices) {
            val b = storageBuffers[i]
            bufBindings[i].buffer = b.buffer.nativePtr
                ?: throw IllegalArgumentException("storage buffer is not a native SDL GPU buffer")
            bufBindings[i].cycle = b.cycle
        }
        val pass = SDL_BeginGPUComputePass(
            check(),
            texBindings, storageTextures.size.toUInt(),
            bufBindings, storageBuffers.size.toUInt(),
        ) ?: return null
        NativeSDLGPUComputePass(pass, device, raw)
    }

    override fun blit(info: SDLGPUBlitInfo): Boolean = memScoped {
        val blit = alloc<SDL_GPUBlitInfo>()
        val src = info.source
        blit.source.texture = src.texture.nativePtr
            ?: throw IllegalArgumentException("blit source is not a native SDL GPU texture")
        blit.source.mip_level = src.mipLevel.toUInt()
        blit.source.layer_or_depth_plane = src.layerOrDepthPlane.toUInt()
        blit.source.x = src.x.toUInt()
        blit.source.y = src.y.toUInt()
        blit.source.w = src.width.toUInt()
        blit.source.h = src.height.toUInt()
        val dst = info.destination
        blit.destination.texture = dst.texture.nativePtr
            ?: throw IllegalArgumentException("blit destination is not a native SDL GPU texture")
        blit.destination.mip_level = dst.mipLevel.toUInt()
        blit.destination.layer_or_depth_plane = dst.layerOrDepthPlane.toUInt()
        blit.destination.x = dst.x.toUInt()
        blit.destination.y = dst.y.toUInt()
        blit.destination.w = dst.width.toUInt()
        blit.destination.h = dst.height.toUInt()
        blit.load_op = loadOpOf(info.loadOp)
        blit.clear_color.r = info.clearColor.r / 255f
        blit.clear_color.g = info.clearColor.g / 255f
        blit.clear_color.b = info.clearColor.b / 255f
        blit.clear_color.a = info.clearColor.a / 255f
        // SDL_FLIP_* values (0..3) match SDLFlipMode exactly; the cinterop
// binding exposes the field as a plain integer.
        blit.flip_mode = info.flipMode.toUInt()
        blit.filter = filterOf(info.filter)
        blit.cycle = info.cycle
        SDL_BlitGPUTexture(check(), blit.ptr)
        true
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
    ): Boolean = memScoped {
        val src = source.nativePtr
            ?: throw IllegalArgumentException("copy source is not a native SDL GPU texture")
        val dst = destination.nativePtr
            ?: throw IllegalArgumentException("copy destination is not a native SDL GPU texture")
        val srcLoc = alloc<SDL_GPUTextureLocation>()
        srcLoc.texture = src
        srcLoc.mip_level = 0u
        srcLoc.layer = 0u
        srcLoc.x = sourceX.toUInt()
        srcLoc.y = sourceY.toUInt()
        srcLoc.z = sourceZ.toUInt()
        val dstLoc = alloc<SDL_GPUTextureLocation>()
        dstLoc.texture = dst
        dstLoc.mip_level = 0u
        dstLoc.layer = 0u
        dstLoc.x = destinationX.toUInt()
        dstLoc.y = destinationY.toUInt()
        dstLoc.z = destinationZ.toUInt()
        val pass = SDL_BeginGPUCopyPass(check()) ?: return false
        SDL_CopyGPUTextureToTexture(pass, srcLoc.ptr, dstLoc.ptr, width.toUInt(), height.toUInt(), depth.toUInt(), false)
        SDL_EndGPUCopyPass(pass)
        true
    }

    override fun close() {
        // Without submit the buffer must be cancelled to avoid a leak.
        val cmd = raw ?: return
        raw = null
        SDL_CancelGPUCommandBuffer(cmd)
    }
}

internal class NativeSDLGPUDevice internal constructor(raw: CPointer<SDL_GPUDevice>?) : SDLGPUDevice {

    internal var raw: CPointer<SDL_GPUDevice>? = raw

    override val ptr: Long
        get() = raw?.rawValue?.toLong() ?: 0L

    internal fun check(): CPointer<SDL_GPUDevice> =
        raw ?: throw IllegalStateException("SDL GPU device is closed")

    override val shaderFormats: Int
        get() = SDL_GetGPUShaderFormats(check()).toInt()

    override fun claimWindow(window: SDLWindow): Boolean {
        val native = (window as? NativeSDLWindow)?.check()
            ?: throw IllegalArgumentException("window is not a native SDL window")
        return SDL_ClaimWindowForGPUDevice(check(), native)
    }

    override fun releaseDrawable(window: SDLWindow) {
        val native = (window as? NativeSDLWindow)?.check()
            ?: throw IllegalArgumentException("window is not a native SDL window")
        SDL_ReleaseWindowFromGPUDevice(check(), native)
    }

    override fun getWindowFormat(window: SDLWindow): Int? {
        val native = (window as? NativeSDLWindow)?.check()
            ?: throw IllegalArgumentException("window is not a native SDL window")
        val format = SDL_GetGPUSwapchainTextureFormat(check(), native)
        return if (format.value == 0u) null else format.value.toInt()
    }

    override fun acquireSwapchainTexture(commandBuffer: SDLGPUCommandBuffer, window: SDLWindow): SDLGPUWindowTexture? = memScoped {
        val native = (window as? NativeSDLWindow)?.check()
            ?: throw IllegalArgumentException("window is not a native SDL window")
        val cmd = (commandBuffer as? NativeSDLGPUCommandBuffer)?.raw
            ?: throw IllegalArgumentException("command buffer is not a native SDL GPU command buffer")
        val texture = alloc<CPointerVar<SDL_GPUTexture>>()
        val width = alloc<UIntVar>()
        val height = alloc<UIntVar>()
        if (!SDL_WaitAndAcquireGPUSwapchainTexture(cmd, native, texture.ptr, width.ptr, height.ptr)) {
            return null
        }
        val tex = texture.value
        val format = SDL_GetGPUSwapchainTextureFormat(check(), native)
        SDLGPUWindowTexture(
            // The swapchain texture is owned by SDL's implementation and must
            // not be released by SDL_ReleaseGPUTexture.
            texture = tex?.let {
                NativeSDLGPUTexture(
                    it,
                    this@NativeSDLGPUDevice,
                    SDL_GPUTextureFormatTexelBlockSize(format).toInt(),
                    gpuTextureBlockDim(format, true),
                    gpuTextureBlockDim(format, false),
                    owned = false,
                )
            },
            srcRect = SDLRect(0, 0, width.value.toInt(), height.value.toInt()),
        )
    }

    override fun createTexture(createInfo: SDLGPUTextureCreateInfo): SDLGPUTexture? = memScoped {
        val info = alloc<SDL_GPUTextureCreateInfo>()
        info.type = textureTypeOf(createInfo.type)
        val gpuFormat = gpuTextureFormatOf(createInfo.format)
        info.format = gpuFormat
        info.usage = createInfo.usage.toUInt()
        info.width = createInfo.width.toUInt()
        info.height = createInfo.height.toUInt()
        info.layer_count_or_depth = createInfo.layerCountOrDepth.toUInt()
        info.num_levels = createInfo.numLevels.toUInt()
        info.sample_count = gpuSampleCountOf(createInfo.sampleCount)
        val texture = SDL_CreateGPUTexture(check(), info.ptr) ?: return null
        NativeSDLGPUTexture(
            texture,
            this@NativeSDLGPUDevice,
            SDL_GPUTextureFormatTexelBlockSize(gpuFormat).toInt(),
            gpuTextureBlockDim(gpuFormat, true),
            gpuTextureBlockDim(gpuFormat, false),
        )
    }

    override fun createBuffer(createInfo: SDLGPUBufferCreateInfo): SDLGPUBuffer? = memScoped {
        val info = alloc<SDL_GPUBufferCreateInfo>()
        info.usage = createInfo.usage.toUInt()
        info.size = createInfo.size.toUInt()
        val buffer = SDL_CreateGPUBuffer(check(), info.ptr) ?: return null
        NativeSDLGPUBuffer(buffer, this@NativeSDLGPUDevice, createInfo.size)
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
    ): SDLGPUShader? = memScoped {
        // The code buffer must stay alive while SDL_CreateGPUShader reads it,
        // so allocate it in this scope (which outlives the call).
        val arr = allocArray<UByteVar>(code.size)
        for (i in code.indices) arr[i] = code[i].toUByte()
        val shader = SDL_kmp_CreateGPUShader(
            check(),
            arr,
            code.size,
            entryPoint,
            format.toUInt(),
            shaderStageOf(stage).value.toUInt(),
            numSamplers.toUInt(),
            numStorageTextures.toUInt(),
            numStorageBuffers.toUInt(),
            numUniformBuffers.toUInt(),
        ) ?: return null
        NativeSDLGPUShader(shader, this@NativeSDLGPUDevice)
    }

    override fun createGraphicsPipeline(createInfo: SDLGPUGraphicsPipelineCreateInfo): SDLGPUGraphicsPipeline? = memScoped {
        val info = alloc<SDL_GPUGraphicsPipelineCreateInfo>()
        info.vertex_shader = (createInfo.vertexShader as? NativeSDLGPUShader)?.raw
            ?: throw IllegalArgumentException("vertex shader is not a native SDL GPU shader")
        info.fragment_shader = (createInfo.fragmentShader as? NativeSDLGPUShader)?.raw
        info.primitive_type = when (createInfo.primitiveType) {
            SDLGPUPrimitiveType.TRIANGLESTRIP -> SDL_GPUPrimitiveType.SDL_GPU_PRIMITIVETYPE_TRIANGLESTRIP
            SDLGPUPrimitiveType.LINELIST -> SDL_GPUPrimitiveType.SDL_GPU_PRIMITIVETYPE_LINELIST
            SDLGPUPrimitiveType.LINESTRIP -> SDL_GPUPrimitiveType.SDL_GPU_PRIMITIVETYPE_LINESTRIP
            SDLGPUPrimitiveType.POINTLIST -> SDL_GPUPrimitiveType.SDL_GPU_PRIMITIVETYPE_POINTLIST
            else -> SDL_GPUPrimitiveType.SDL_GPU_PRIMITIVETYPE_TRIANGLELIST
        }

        // vertex input state
        val buffers = allocArray<SDL_GPUVertexBufferDescription>(createInfo.vertexInputState.vertexBufferDescriptions.size)
        for (i in createInfo.vertexInputState.vertexBufferDescriptions.indices) {
            val b = createInfo.vertexInputState.vertexBufferDescriptions[i]
            buffers[i].slot = b.slot.toUInt()
            buffers[i].pitch = b.pitch.toUInt()
            buffers[i].input_rate = vertexInputRateOf(b.inputRate)
            buffers[i].instance_step_rate = b.instanceStepRate.toUInt()
        }
        val attributes = allocArray<SDL_GPUVertexAttribute>(createInfo.vertexInputState.vertexAttributes.size)
        for (i in createInfo.vertexInputState.vertexAttributes.indices) {
            val a = createInfo.vertexInputState.vertexAttributes[i]
            attributes[i].location = a.location.toUInt()
            attributes[i].buffer_slot = a.bufferSlot.toUInt()
            attributes[i].format = gpuVertexElementFormatOf(a.format)
            attributes[i].offset = a.offset.toUInt()
        }
        info.vertex_input_state.vertex_buffer_descriptions = buffers
        info.vertex_input_state.num_vertex_buffers = createInfo.vertexInputState.vertexBufferDescriptions.size.toUInt()
        info.vertex_input_state.vertex_attributes = attributes
        info.vertex_input_state.num_vertex_attributes = createInfo.vertexInputState.vertexAttributes.size.toUInt()

        // rasterizer state
        info.rasterizer_state.fill_mode = if (createInfo.rasterizerState.fillMode == SDLGPUFillMode.LINE) {
            SDL_GPUFillMode.SDL_GPU_FILLMODE_LINE
        } else {
            SDL_GPUFillMode.SDL_GPU_FILLMODE_FILL
        }
        info.rasterizer_state.cull_mode = when (createInfo.rasterizerState.cullMode) {
            SDLGPUCullMode.FRONT -> SDL_GPUCullMode.SDL_GPU_CULLMODE_FRONT
            SDLGPUCullMode.BACK -> SDL_GPUCullMode.SDL_GPU_CULLMODE_BACK
            else -> SDL_GPUCullMode.SDL_GPU_CULLMODE_NONE
        }
        info.rasterizer_state.front_face = if (createInfo.rasterizerState.frontFace == SDLGPUFrontFace.CLOCKWISE) {
            SDL_GPUFrontFace.SDL_GPU_FRONTFACE_CLOCKWISE
        } else {
            SDL_GPUFrontFace.SDL_GPU_FRONTFACE_COUNTER_CLOCKWISE
        }

        // depth stencil state
        info.depth_stencil_state.compare_op = compareOpOf(createInfo.depthStencilState.compareOp)
        info.depth_stencil_state.enable_depth_test = createInfo.depthStencilState.enableDepthTest
        info.depth_stencil_state.enable_depth_write = createInfo.depthStencilState.enableDepthWrite

        // color targets
        val targets = allocArray<SDL_GPUColorTargetDescription>(createInfo.targetDescriptions.size)
        for (i in createInfo.targetDescriptions.indices) {
            val t = createInfo.targetDescriptions[i]
            val blend = t.blendState
            targets[i].format = gpuTextureFormatOf(t.format)
            targets[i].blend_state.src_color_blendfactor = blendFactorOf(blend.srcColorBlendFactor)
            targets[i].blend_state.dst_color_blendfactor = blendFactorOf(blend.dstColorBlendFactor)
            targets[i].blend_state.color_blend_op = blendOpOf(blend.colorBlendOp)
            targets[i].blend_state.src_alpha_blendfactor = blendFactorOf(blend.srcAlphaBlendFactor)
            targets[i].blend_state.dst_alpha_blendfactor = blendFactorOf(blend.dstAlphaBlendFactor)
            targets[i].blend_state.alpha_blend_op = blendOpOf(blend.alphaBlendOp)
            targets[i].blend_state.color_write_mask = blend.colorWriteMask.toUByte()
            targets[i].blend_state.enable_blend = true
            targets[i].blend_state.enable_color_write_mask = true
        }
        info.target_info.color_target_descriptions = targets
        info.target_info.num_color_targets = createInfo.targetDescriptions.size.toUInt()

        val pipeline = SDL_CreateGPUGraphicsPipeline(check(), info.ptr) ?: return null
        NativeSDLGPUGraphicsPipeline(pipeline, this@NativeSDLGPUDevice)
    }

    override fun createSampler(createInfo: SDLGPUSamplerCreateInfo): SDLGPUSampler? = memScoped {
        val info = alloc<SDL_GPUSamplerCreateInfo>()
        info.min_filter = filterOf(createInfo.minFilter)
        info.mag_filter = filterOf(createInfo.magFilter)
        info.mipmap_mode = mipmapModeOf(createInfo.mipmapMode)
        info.address_mode_u = addressModeOf(createInfo.addressModeU)
        info.address_mode_v = addressModeOf(createInfo.addressModeV)
        info.address_mode_w = addressModeOf(createInfo.addressModeW)
        info.min_lod = 0f
        info.max_lod = 1000f
        val enableAnisotropy = createInfo.maxAnisotropy > 1f
        info.enable_anisotropy = enableAnisotropy
        info.max_anisotropy = if (enableAnisotropy) createInfo.maxAnisotropy.coerceIn(1f, 16f) else 1f
        val sampler = SDL_CreateGPUSampler(check(), info.ptr) ?: return null
        NativeSDLGPUSampler(sampler, this@NativeSDLGPUDevice)
    }

    override fun createComputePipeline(createInfo: SDLGPUComputePipelineCreateInfo): SDLGPUComputePipeline? = memScoped {
        val info = alloc<SDL_GPUComputePipelineCreateInfo>()
        val arr = allocArray<UByteVar>(createInfo.code.size)
        for (i in createInfo.code.indices) arr[i] = createInfo.code[i].toUByte()
        val entry = createInfo.entryPoint.cstr.ptr
        info.code_size = createInfo.code.size.convert()
        info.code = arr.reinterpret()
        info.entrypoint = entry
        info.format = createInfo.format.toUInt()
        info.num_samplers = createInfo.numSamplers.toUInt()
        info.num_readonly_storage_textures = createInfo.numReadonlyStorageTextures.toUInt()
        info.num_readonly_storage_buffers = createInfo.numReadonlyStorageBuffers.toUInt()
        info.num_readwrite_storage_textures = createInfo.numReadwriteStorageTextures.toUInt()
        info.num_readwrite_storage_buffers = createInfo.numReadwriteStorageBuffers.toUInt()
        info.num_uniform_buffers = createInfo.numUniformBuffers.toUInt()
        info.threadcount_x = createInfo.threadcountX.toUInt()
        info.threadcount_y = createInfo.threadcountY.toUInt()
        info.threadcount_z = createInfo.threadcountZ.toUInt()
        val pipeline = SDL_CreateGPUComputePipeline(check(), info.ptr) ?: return null
        NativeSDLGPUComputePipeline(pipeline, this@NativeSDLGPUDevice)
    }

    override fun adoptTexture(rawPtr: Long, bytesPerPixel: Int): SDLGPUTexture {
        if (rawPtr == 0L) throw IllegalArgumentException("cannot adopt a null texture")
        return NativeSDLGPUTexture(rawPtr.toCPointer<SDL_GPUTexture>(), this@NativeSDLGPUDevice, bytesPerPixel)
    }

    override fun beginCommandBuffer(): SDLGPUCommandBuffer? {
        val cmd = SDL_AcquireGPUCommandBuffer(check()) ?: return null
        return NativeSDLGPUCommandBuffer(cmd, this)
    }

    override fun submit(commandBuffer: SDLGPUCommandBuffer): Boolean {
        val native = commandBuffer as? NativeSDLGPUCommandBuffer
            ?: throw IllegalArgumentException("command buffer is not a native SDL GPU command buffer")
        val cmd = native.raw ?: throw IllegalStateException("SDL GPU command buffer is closed")
        native.raw = null
        return SDL_SubmitGPUCommandBuffer(cmd)
    }

    override fun submitAndAcquireFence(commandBuffer: SDLGPUCommandBuffer): SDLGPUFence? {
        val native = commandBuffer as? NativeSDLGPUCommandBuffer
            ?: throw IllegalArgumentException("command buffer is not a native SDL GPU command buffer")
        val cmd = native.raw ?: throw IllegalStateException("SDL GPU command buffer is closed")
        native.raw = null
        val fence = SDL_SubmitGPUCommandBufferAndAcquireFence(cmd) ?: return null
        return NativeSDLGPUFence(fence, this)
    }

    override fun waitForFences(fences: List<SDLGPUFence>): Boolean = memScoped {
        if (fences.isEmpty()) return true
        val arr = allocArray<CPointerVar<SDL_GPUFence>>(fences.size)
        for (i in fences.indices) {
            arr[i] = (fences[i] as? NativeSDLGPUFence)?.raw
                ?: throw IllegalArgumentException("fence is not a native SDL GPU fence")
        }
        SDL_WaitForGPUFences(check(), true, arr, fences.size.toUInt())
    }

    override fun present(window: SDLWindow) {
        val native = (window as? NativeSDLWindow)?.check()
            ?: throw IllegalArgumentException("window is not a native SDL window")
        SDL_WaitForGPUSwapchain(check(), native)
    }

    override fun waitForIdle(): Boolean = SDL_WaitForGPUIdle(check())

    internal fun uploadToBuffer(buffer: NativeSDLGPUBuffer, data: ByteArray, offset: Int): Boolean = memScoped {
        val b = buffer.raw ?: return false
        if (data.isEmpty()) return true
        val transfer = alloc<SDL_GPUTransferBufferCreateInfo>()
        transfer.usage = SDL_GPUTransferBufferUsage.SDL_GPU_TRANSFERBUFFERUSAGE_UPLOAD
        transfer.size = maxOf(data.size, 4).toUInt()
        val tbuffer = SDL_CreateGPUTransferBuffer(check(), transfer.ptr) ?: return false
        try {
            val mapped = SDL_MapGPUTransferBuffer(check(), tbuffer, false) ?: return false
            data.usePinned { pinned -> memcpy(mapped, pinned.addressOf(0), data.size.convert()) }
            SDL_UnmapGPUTransferBuffer(check(), tbuffer)

            val cmd = SDL_AcquireGPUCommandBuffer(check()) ?: return false
            val pass = SDL_BeginGPUCopyPass(cmd)
            if (pass == null) {
                SDL_CancelGPUCommandBuffer(cmd)
                return false
            }
            val src = alloc<SDL_GPUTransferBufferLocation>()
            src.transfer_buffer = tbuffer
            src.offset = 0u
            val region = alloc<SDL_GPUBufferRegion>()
            region.buffer = b
            region.offset = offset.toUInt()
            region.size = data.size.toUInt()
            SDL_UploadToGPUBuffer(pass, src.ptr, region.ptr, false)
            SDL_EndGPUCopyPass(pass)
            SDL_SubmitGPUCommandBuffer(cmd)
        } finally {
            SDL_ReleaseGPUTransferBuffer(check(), tbuffer)
        }
    }

    internal fun uploadToTexture(texture: NativeSDLGPUTexture, data: ByteArray, bytesPerRow: Int, x: Int, y: Int, width: Int, height: Int): Boolean {
        val tex = texture.raw ?: return false
        if (data.isEmpty()) return true
        if (width <= 0 || height <= 0 || bytesPerRow <= 0 || x < 0 || y < 0) return false
        val blockSize = texture.blockSize
        if (blockSize <= 0 || bytesPerRow % blockSize != 0) return false
        val rows = (height + texture.blockHeight - 1) / texture.blockHeight
        if (data.size.toLong() < bytesPerRow.toLong() * rows) return false
        // SDL3's pixels_per_row is in pixels (or compressed blocks for
        // block-compressed formats), not bytes.
        val pixelsPerRow = bytesPerRow.toLong() / blockSize * texture.blockWidth
        if (pixelsPerRow <= 0 || pixelsPerRow < width || pixelsPerRow > Int.MAX_VALUE) return false
        return memScoped {
        val transfer = alloc<SDL_GPUTransferBufferCreateInfo>()
        transfer.usage = SDL_GPUTransferBufferUsage.SDL_GPU_TRANSFERBUFFERUSAGE_UPLOAD
        transfer.size = maxOf(data.size, 4).toUInt()
        val buffer = SDL_CreateGPUTransferBuffer(check(), transfer.ptr) ?: return false
        try {
            val mapped = SDL_MapGPUTransferBuffer(check(), buffer, false) ?: return false
            data.usePinned { pinned -> memcpy(mapped, pinned.addressOf(0), data.size.convert()) }
            SDL_UnmapGPUTransferBuffer(check(), buffer)

            val cmd = SDL_AcquireGPUCommandBuffer(check()) ?: return false
            val pass = SDL_BeginGPUCopyPass(cmd)
            if (pass == null) {
                SDL_CancelGPUCommandBuffer(cmd)
                return false
            }
            val src = alloc<SDL_GPUTextureTransferInfo>()
            src.transfer_buffer = buffer
            src.offset = 0u
            src.pixels_per_row = pixelsPerRow.toUInt()
            val region = alloc<SDL_GPUTextureRegion>()
            region.texture = tex
            region.mip_level = 0u
            region.layer = 0u
            region.x = x.toUInt()
            region.y = y.toUInt()
            region.z = 0u
            region.w = width.toUInt()
            region.h = height.toUInt()
            region.d = 1u
            SDL_UploadToGPUTexture(pass, src.ptr, region.ptr, false)
            SDL_EndGPUCopyPass(pass)
            SDL_SubmitGPUCommandBuffer(cmd)
        } finally {
            SDL_ReleaseGPUTransferBuffer(check(), buffer)
        }
        }
    }

    /** Copies the texture's [width]x[height] region back to the CPU (RGBA8), blocking on a fence. */
    internal fun downloadFromTexture(texture: NativeSDLGPUTexture, width: Int, height: Int): ByteArray? {
        val tex = texture.raw ?: return null
        if (width <= 0 || height <= 0) return ByteArray(0)
        val size = width * height * 4
        val result = ByteArray(size)
        return memScoped {
            val transfer = alloc<SDL_GPUTransferBufferCreateInfo>()
            transfer.usage = SDL_GPUTransferBufferUsage.SDL_GPU_TRANSFERBUFFERUSAGE_DOWNLOAD
            transfer.size = size.toUInt()
            val buffer = SDL_CreateGPUTransferBuffer(check(), transfer.ptr) ?: return null
            try {
                val cmd = SDL_AcquireGPUCommandBuffer(check()) ?: return null
                val pass = SDL_BeginGPUCopyPass(cmd)
                if (pass == null) {
                    SDL_CancelGPUCommandBuffer(cmd)
                    return null
                }
                val dst = alloc<SDL_GPUTextureTransferInfo>()
                dst.transfer_buffer = buffer
                dst.offset = 0u
                dst.pixels_per_row = width.toUInt()
                val region = alloc<SDL_GPUTextureRegion>()
                region.texture = tex
                region.mip_level = 0u
                region.layer = 0u
                region.x = 0u
                region.y = 0u
                region.z = 0u
                region.w = width.toUInt()
                region.h = height.toUInt()
                region.d = 1u
                SDL_DownloadFromGPUTexture(pass, region.ptr, dst.ptr)
                SDL_EndGPUCopyPass(pass)
                val fence = SDL_SubmitGPUCommandBufferAndAcquireFence(cmd)
                if (fence == null) {
                    return null
                }
                try {
                    val fences = allocArray<CPointerVarOf<CPointer<SDL_GPUFence>>>(1)
                    fences[0] = fence
                    SDL_WaitForGPUFences(check(), true, fences, 1u)
                    val mapped = SDL_MapGPUTransferBuffer(check(), buffer, false) ?: return null
                    if (size > 0) {
                        result.usePinned { pinned -> memcpy(pinned.addressOf(0), mapped, size.convert()) }
                    }
                    SDL_UnmapGPUTransferBuffer(check(), buffer)
                } finally {
                    SDL_ReleaseGPUFence(check(), fence)
                }
                result
            } finally {
                SDL_ReleaseGPUTransferBuffer(check(), buffer)
            }
        }
    }

    override fun close() {
        val device = raw ?: return
        raw = null
        SDL_DestroyGPUDevice(device)
    }
}

private fun gpuTextureFormatOf(value: Int): SDL_GPUTextureFormat =
    SDL_GPUTextureFormat.entries.firstOrNull { it.value.toInt() == value } ?: SDL_GPUTextureFormat.SDL_GPU_TEXTUREFORMAT_R8G8B8A8_UNORM

// SDL exposes the texel block byte size but not the block dimensions; derive
// them from SDL_CalculateGPUTextureFormatSize using each axis independently.
private fun gpuTextureBlockDim(format: SDL_GPUTextureFormat, width: Boolean): Int {
    if (SDL_GPUTextureFormatTexelBlockSize(format).toInt() <= 0) return 1
    var previous = 0u
    for (n in 1u..16u) {
        val size = if (width) {
            SDL_CalculateGPUTextureFormatSize(format, n, 1u, 1u)
        } else {
            SDL_CalculateGPUTextureFormatSize(format, 1u, n, 1u)
        }
        if (n > 1u && size > previous) return (n - 1u).toInt()
        previous = size
    }
    return 16
}

private fun gpuSampleCountOf(value: Int): SDL_GPUSampleCount = when (value) {
    2 -> SDL_GPUSampleCount.SDL_GPU_SAMPLECOUNT_2
    4 -> SDL_GPUSampleCount.SDL_GPU_SAMPLECOUNT_4
    8 -> SDL_GPUSampleCount.SDL_GPU_SAMPLECOUNT_8
    else -> SDL_GPUSampleCount.SDL_GPU_SAMPLECOUNT_1
}

private fun gpuVertexElementFormatOf(value: Int): SDL_GPUVertexElementFormat =
    SDL_GPUVertexElementFormat.entries.firstOrNull { it.value.toInt() == value } ?: SDL_GPUVertexElementFormat.SDL_GPU_VERTEXELEMENTFORMAT_FLOAT

actual object SDLGPU {

    actual val isSupported: Boolean
        get() = SDL_GPUSupportsShaderFormats(
            SDLGPUShaderFormat.SPIRV.toUInt() or SDLGPUShaderFormat.MSL.toUInt() or
                SDLGPUShaderFormat.DXIL.toUInt() or SDLGPUShaderFormat.DXBC.toUInt() or
                SDLGPUShaderFormat.METALLIB.toUInt(),
            null,
        )

    actual fun createDevice(debugMode: Boolean, shaderFormats: Int): SDLGPUDevice? {
        // format_flags=0 means "any shader format" per the SDL3 docs, but
        // SDL_GPU_FillProperties only sets the shader properties for formats
        // present in the mask; with 0 no backend's PrepareDriver accepts the
        // device, so pass the formats the app can supply explicitly.
        val formats = shaderFormats.toUInt()
        return createGpuDeviceWithVulkanLoaderFallback(Platform.osFamily == OsFamily.MACOSX) {
            SDL_CreateGPUDevice(formats, debugMode, null as String?)?.let { NativeSDLGPUDevice(it) }
        }
    }

    actual val drivers: List<String>
        get() = (0 until SDL_GetNumGPUDrivers()).mapNotNull { SDL_GetGPUDriver(it)?.toKString() }
}
