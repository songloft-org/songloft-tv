package com.songloft.tv.data.model

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 服务端预生成的音频频谱数据（SPC1 格式，小端）：
 *   "SPC1" | sampleRate u16 | frameMs u16 | bands u16 | frameCount u32 | frames...
 * 每帧 bands 字节，每字节为该频段能量 0-255。客户端按播放进度取帧回放。
 *
 * 解码严格校验长度与 magic，坏数据直接判失败，不让坏文件拖垮播放页。
 */
class SpectrumData private constructor(
    val frameMs: Int,
    val bands: Int,
    private val frames: ByteArray
) {
    val frameCount: Int get() = frames.size / bands

    /** 按播放进度（毫秒）取该帧的频段能量；越界返回 null。 */
    fun frameAt(positionMs: Long): ByteArray? {
        if (frameMs <= 0 || frameCount == 0) return null
        val idx = (positionMs / frameMs).toInt()
        if (idx < 0 || idx >= frameCount) return null
        val out = ByteArray(bands)
        System.arraycopy(frames, idx * bands, out, 0, bands)
        return out
    }

    /** 帧间线性插值，避免 25fps 硬跳阶；越界钳制到首尾帧。 */
    fun bandsAt(positionMs: Long): ByteArray? {
        if (frameMs <= 0 || frameCount == 0) return null
        val raw = positionMs.toDouble() / frameMs
        var idx = kotlin.math.floor(raw).toInt()
        if (idx < 0) idx = 0
        if (idx >= frameCount) {
            return frames.copyOfRange((frameCount - 1) * bands, frameCount * bands)
        }
        val frac = raw - idx
        val out = ByteArray(bands)
        if (frac <= 0.0 || idx >= frameCount - 1) {
            System.arraycopy(frames, idx * bands, out, 0, bands)
            return out
        }
        val next = (idx + 1) * bands
        for (b in 0 until bands) {
            val cur = frames[idx * bands + b].toInt() and 0xFF
            val nxt = frames[next + b].toInt() and 0xFF
            out[b] = (cur + (nxt - cur) * frac).toInt().coerceIn(0, 255).toByte()
        }
        return out
    }

    companion object {
        private const val HEADER_SIZE = 14
        private const val MAGIC = "SPC1"

        /** 从 SPC1 二进制解析；格式非法或数据被截断返回 null。 */
        fun decode(buf: ByteArray): SpectrumData? {
            if (buf.size < HEADER_SIZE) return null
            val bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
            val magic = ByteArray(4)
            bb.get(magic)
            if (String(magic, Charsets.US_ASCII) != MAGIC) return null
            bb.position(4)
            val frameMs = bb.short.toInt() and 0xFFFF
            val bands = bb.short.toInt() and 0xFFFF
            bb.position(10)
            val count = bb.int
            if (frameMs <= 0 || bands <= 0 || bands > 256 || count < 0) return null
            // count(u32) 可达 21 亿，乘 bands 用 Int 会溢出成负数，
            // 让长度校验失效并在 ByteArray(负数) 崩溃。用 Long 计算。
            val need = HEADER_SIZE.toLong() + count.toLong() * bands
            if (need > buf.size.toLong()) return null
            val frames = ByteArray(count * bands)
            System.arraycopy(buf, HEADER_SIZE, frames, 0, frames.size)
            return SpectrumData(frameMs, bands, frames)
        }
    }
}
