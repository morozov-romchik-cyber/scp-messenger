package com.scp.messenger

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import kotlin.random.Random

@Composable
fun WinterBackground(modifier: Modifier = Modifier, weather: String = "snow", landscape: Boolean = true) {
    val flakes = remember { List(70) { Random(it + 71).let { r -> FloatArray(4) { r.nextFloat() } } } }
    var seconds by remember { mutableStateOf(0f) }
    LaunchedEffect(weather) {
        if (weather == "off" || landscape) return@LaunchedEffect
        var start = 0L
        while (true) withFrameNanos { now ->
            if (start == 0L) start = now
            seconds = (now - start) / 1_000_000_000f
        }
    }
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (landscape) {
        drawRect(Color(0xFF10131B))
        for (i in 0..10) {
            val x = w * i / 10f
            val top = h * (0.79f + (i % 3) * 0.035f)
            val mountain = Path().apply {
                moveTo(x - w * .17f, h)
                lineTo(x, top)
                lineTo(x + w * .17f, h)
                close()
            }
            drawPath(mountain, Color(0xFF242D39))
        }
        for (i in 0..14) {
            val x = w * (i + .4f) / 15f
            val base = h * (.97f + (i % 3) * .008f)
            val height = h * (.045f + (i % 4) * .018f)
            val tree = Path().apply {
                moveTo(x - w * .022f, base)
                lineTo(x, base - height)
                lineTo(x + w * .022f, base)
                close()
            }
            drawPath(tree, Color(0xFF3B4654))
        }
        val snow = Path().apply {
            moveTo(0f, h * .967f)
            quadraticBezierTo(w * .25f, h * .94f, w * .5f, h * .976f)
            quadraticBezierTo(w * .75f, h * 1.002f, w, h * .957f)
            lineTo(w, h); lineTo(0f, h); close()
        }
        drawPath(snow, Color(0xFFAAB3BF))
        }
        if (!landscape && weather != "off") flakes.forEach { f ->
            val y = ((f[1] + seconds * (.025f + f[2] * .045f)) % 1f) * h
            val x = ((f[0] + seconds * .004f) % 1f) * w
            if (weather == "rain") {
                val ry = ((f[1] + seconds * (.45f + f[2] * .4f)) % 1f) * h
                drawLine(Color(0xFF9BB5CE).copy(alpha = .25f + f[3] * .45f), Offset(x, ry), Offset(x - 5f * density, ry + (10f + f[2] * 14f) * density), strokeWidth = density)
            } else drawCircle(Color.White.copy(alpha = .3f + f[3] * .5f), radius = (1f + f[2] * 2f) * density, center = Offset(x, y))
        }
    }
}
