package com.songloft.tv.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.songloft.tv.data.model.SpectrumData
import kotlin.math.max

/**
 * 音频频谱可视化：按播放进度读取服务端预生成的频谱帧，画成一排柱状条。
 * 与 Flutter/Lynx 端共用同一份 SPC1 数据，各端效果一致。
 *
 * palette: 0=黑白，1=彩色（按频段从暖色到冷色渐变）。
 */
@Composable
fun SpectrumVisualizer(
    spectrum: SpectrumData?,
    positionMs: Long,
    palette: Int,
    modifier: Modifier = Modifier,
    barColor: Color = Color.White
) {
    val frame = remember(spectrum, positionMs) { spectrum?.bandsAt(positionMs) }
    Canvas(modifier = modifier) {
        if (frame == null || frame.isEmpty()) return@Canvas
        val n = frame.size
        val w = size.width
        val gap = 2f
        val barW = max(1f, (w - gap * (n - 1)) / n)
        val h = size.height
        for (i in 0 until n) {
            val energy = frame[i].toInt() and 0xFF
            val ratio = energy / 255f
            val barH = max(2f, ratio * h)
            val x = i * (barW + gap)
            val y = h - barH
            val color = if (palette == 0) {
                barColor.copy(alpha = 0.35f + 0.65f * ratio)
            } else {
                Color.hsv((200f - 200f * (i.toFloat() / n)), 0.75f, max(0.35f, ratio))
            }
            drawLine(
                color = color,
                start = Offset(x + barW / 2, h),
                end = Offset(x + barW / 2, y),
                strokeWidth = barW
            )
        }
    }
}
