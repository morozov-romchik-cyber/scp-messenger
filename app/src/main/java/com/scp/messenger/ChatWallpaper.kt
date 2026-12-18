package com.scp.messenger

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.AtomicFile
import java.io.ByteArrayOutputStream
import java.io.File

/** User-selected chat wallpaper. Retains the original image bytes, not a thumbnail. */
internal class ChatWallpaper(private val context: Context) {
    private val file = AtomicFile(File(context.filesDir, "scp_chat_wallpaper.img"))

    private fun decode(bytes: ByteArray): Bitmap {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        require(options.outWidth > 0 && options.outHeight > 0) { "Неподдерживаемое изображение" }
        var sample = 1
        while (maxOf(options.outWidth, options.outHeight) / sample > 2400) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }) ?: error("Изображение недоступно")
    }

    fun load(): Bitmap? = if (file.baseFile.exists()) decode(file.readFully()) else null

    fun save(uri: Uri): Bitmap {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(16384)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                require(output.size() + n <= 16 * 1024 * 1024) { "Изображение больше 16 МБ" }
                output.write(buffer, 0, n)
            }
            output.toByteArray()
        } ?: error("Изображение недоступно")
        val bitmap = decode(bytes)
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
        return bitmap
    }

    fun reset() = file.delete()
}
