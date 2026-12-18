package com.scp.messenger

import android.media.MediaDataSource
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import android.graphics.SurfaceTexture
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

@Composable
internal fun RoundPlayback(bytes: ByteArray, onClose: () -> Unit) {
    val player = remember(bytes) { MediaPlayer() }
    var ready by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    DisposableEffect(player) { onDispose { player.release(); bytes.fill(0) } }
    AlertDialog(onDismissRequest = onClose, title = { Text("Видеосообщение") }, text = {
        Column {
            AndroidView(modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(CircleShape), factory = { context ->
                TextureView(context).apply {
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                            runCatching {
                                Surface(texture).let { surface -> try { player.setSurface(surface) } finally { surface.release() } }
                                player.setDataSource(object : MediaDataSource() {
                                    override fun getSize() = bytes.size.toLong()
                                    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
                                        if (position >= bytes.size) return -1
                                        val n = minOf(size, bytes.size - position.toInt())
                                        bytes.copyInto(buffer, offset, position.toInt(), position.toInt() + n)
                                        return n
                                    }
                                    override fun close() {}
                                })
                                player.setOnPreparedListener { ready = true; it.start(); playing = true }
                                player.setOnCompletionListener { playing = false }
                                player.setOnErrorListener { _, _, _ -> error = true; ready = false; true }
                                player.prepareAsync()
                            }.onFailure { error = true }
                        }
                        override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {}
                        override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {}
                        override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean = true
                    }
                }
            })
            if (error) Text("Не удалось воспроизвести видео")
        }
    }, confirmButton = { TextButton(enabled = ready, onClick = {
        if (playing) player.pause() else player.start()
        playing = !playing
    }) { Text(if (playing) "Пауза" else "Воспроизвести") } }, dismissButton = { TextButton(onClick = onClose) { Text("Закрыть") } })
}
