package com.scp.messenger

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import kotlin.random.Random

/** Non-interactive overlay. Changing the mode restarts the animation immediately. */
@Composable
fun WeatherLayer(modifier: Modifier = Modifier, weather: String) {
    if (weather == "off") return
    val particles = remember { List(100) { Random(it + 71).let { r -> FloatArray(4) { r.nextFloat() } } } }
    var seconds by remember(weather) { mutableStateOf(0f) }
    LaunchedEffect(weather) {
        var start = 0L
        while (true) withFrameNanos { now ->
            if (start == 0L) start = now
            seconds = (now - start) / 1_000_000_000f
        }
    }
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        particles.forEach { f ->
            val x = ((f[0] + seconds * .012f) % 1f) * w
            if (weather == "rain") {
                val y = ((f[1] + seconds * (.6f + f[2] * .7f)) % 1f) * h
                drawLine(Color.White.copy(alpha = .35f + f[3] * .45f), Offset(x, y), Offset(x - 5f * density, y + (10f + f[2] * 16f) * density), strokeWidth = 1.2f * density)
            } else {
                val y = ((f[1] + seconds * (.065f + f[2] * .08f)) % 1f) * h
                drawCircle(Color.White.copy(alpha = .45f + f[3] * .5f), radius = (1.2f + f[2] * 2.4f) * density, center = Offset(x, y))
            }
        }
    }
}
