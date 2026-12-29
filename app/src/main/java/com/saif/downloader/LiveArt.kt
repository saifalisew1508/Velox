package com.saif.downloader

import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import kotlin.math.*


// Coordinates are normalized to the canvas. Keep the middle clear for shortcuts.
internal fun DrawScope.liveArt(name: String, t: Float) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return
    val night = name in nightArt
    val base = when (name) {
        "White Ribbons" -> listOf(Color(0xff8db8e0), Color(0xffcce6fa), Color(0xff92bee3))
        "Pearl Tiles" -> listOf(Color(0xffdbeff8), Color(0xffc6dce8), Color(0xffafcfde))
        "Aurora Waves" -> listOf(Color(0xff100d31), Color(0xff201944), Color(0xff090e25))
        "Neon Panels" -> listOf(Color(0xff130f24), Color(0xff0b1122), Color(0xff070d20))
        else -> if (night) listOf(Color(0xff060f1c), Color(0xff0d2038), Color(0xff040c18))
            else listOf(Color(0xffe0f0fa), Color(0xffcfe5f3), Color(0xffbad9ec))
    }
    drawRect(Brush.linearGradient(base, Offset.Zero, Offset(w, h)))
    when (name) {
        "Circuit Lines", "Scientific Network" -> circuitry(t, name == "Scientific Network")
        "Pearl Tiles", "Digital Tiles", "Neon Panels" -> tiles(t, name)
        "Blue Satin" -> satin(t)
        else -> filaments(t, name)
    }
}

private fun DrawScope.circuitry(t: Float, network: Boolean) {
    val u = size.minDimension
    val ink = Color(0xff285780)
    val stroke = Stroke(u * .002f)
    repeat(2) { side ->
        rotate(180f * side) {
            val phase = t + side * 2.4f
            val anchor = Offset(u * (.08f + .022f * sin(phase)), u * .13f)
            if (network) {
                var last = anchor
                var previous = anchor
                for (i in 1..23) {
                    val node = Offset(u * (.03f * i + .086f * sin(i * 2.2f + phase)),
                        u * (.08f + .021f * i + .115f * cos(i * 1.7f + phase)))
                    drawLine(ink, last, node, u * .0016f, alpha = .34f)
                    drawLine(ink, previous, node, u * .0012f, alpha = .22f)
                    drawCircle(ink, u * (.0036f + .002f * (i % 3)), node, alpha = .54f)
                    previous = last
                    last = node
                }
            } else {
                rotate(45f, anchor) {
                    repeat(9) { i ->
                        val x = anchor.x + (i - 4) * .080f * u
                        val y = anchor.y + u * (.055f * sin(i + phase) - .07f * (i % 3))
                        val corner = Offset(x - .12f * u, y - .095f * u)
                        drawRoundRect(ink, corner, Size(u * .30f, u * .19f), CornerRadius(.04f * u),
                            alpha = .22f + .06f * (i % 3), style = stroke)
                        val pulse = Offset(x + .10f * u * sin(phase + i), corner.y)
                        drawCircle(ink, .007f * u, pulse, alpha = .6f)
                        drawCircle(ink, .014f * u, pulse, alpha = .22f, style = stroke)
                    }
                }
            }
        }
    }
}

private fun DrawScope.tiles(t: Float, name: String) {
    val u = size.minDimension
    val pearl = name == "Pearl Tiles"
    val neon = name == "Neon Panels"
    repeat(2) { side ->
        rotate(180f * side) {
            for (i in 0..10) {
                val phase = t + i * 1.37f + side
                val d = u * (.115f + (i % 4) * .035f)
                val x = if (neon) size.width * (i / 10f) else u * (.028f + .087f * (i % 3))
                val y = if (neon) size.height * (.08f + .13f * i / 10f) else size.height * (.06f + .074f * i)
                val point = Offset(x + u * .025f * cos(phase), y + u * .036f * sin(phase))
                val start = point - Offset(d / 2, d / 2)
                val accent = when {
                    pearl -> Color.White
                    (i + side) % 3 == 0 -> Color(0xffff397c)
                    neon -> Color(0xff369fff)
                    else -> Color(0xff12b4e5)
                }
                val shape = CornerRadius(d * .14f)
                rotate(if (pearl || neon) 0f else 45f, point) {
                    val fill = Brush.linearGradient(listOf(accent, if (pearl) Color(0xfff1faff)
                        else Color(0xff132249)), start, start + Offset(d, d * .36f))
                    drawRoundRect(fill, start, Size(d, d), shape,
                        alpha = if (neon) .84f else .42f + .18f * sin(phase))
                    drawRoundRect(accent, start, Size(d, d), shape, alpha = .51f, style = Stroke(u * .0017f))
                }
            }
        }
    }
}

private fun DrawScope.filaments(t: Float, name: String) {
    val w = size.width
    val h = size.height
    val u = size.minDimension
    val ribbons = name == "White Ribbons"
    val ink = when (name) {
        "White Ribbons" -> Color.White
        "Light Vector Waves" -> Color(0xff326b98)
        else -> Color(0xff91bcff)
    }
    val path = Path()
    val lines = if (ribbons) 12 else 36
    for (i in 0 until lines) {
        val f = i.toFloat() / (lines - 1)
        val phase = t + f * 1.6f
        path.reset()
        path.moveTo(-w * .06f, h * (.64f + .23f * f + .04f * sin(t)))
        path.cubicTo(w * .28f, h * (.11f + .40f * f + .10f * cos(phase)),
            w * .68f, h * (.94f - .44f * f + .09f * sin(phase)),
            w * 1.06f, h * (.10f + .25f * f + .06f * cos(t)))
        val color = if (name == "Aurora Waves") lerp(Color(0xff4bbcff), Color(0xffff51b6), f) else ink
        drawPath(path, color, alpha = .28f + .29f * f,
            style = Stroke(u * if (ribbons) .0038f else .0016f))
    }
}

private fun DrawScope.satin(t: Float) {
    val w = size.width
    val h = size.height
    for (i in 0..2) {
        val y = h * (.36f + .33f * i + .045f * sin(t + i))
        val rise = h * (.39f + .09f * cos(t + i))
        val band = Path().apply {
            moveTo(0f, y)
            cubicTo(.44f * w, y + .02f * h, .78f * w, y - rise * .5f, w, y - rise)
            relativeLineTo(0f, .20f * h)
            cubicTo(.72f * w, y - rise * .24f, .36f * w, y + .24f * h, 0f, y + .18f * h)
            close()
        }
        drawPath(band, Brush.linearGradient(listOf(Color(0xff121e3b), Color(0xff294a82), Color(0xff13264b)),
            Offset(0f, y), Offset(w, y - rise)))
        drawPath(band, Color(0xff87bdff), alpha = .48f, style = Stroke(size.minDimension * .0015f))
    }
}
