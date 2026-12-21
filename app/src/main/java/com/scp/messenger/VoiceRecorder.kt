package com.scp.messenger

import android.content.Context
import android.media.MediaRecorder
import android.media.MediaPlayer
import android.media.MediaDataSource
import java.io.File

internal class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    fun start(preferred:Int=-1) {
        cancel()
        val target = File.createTempFile("voice-", ".m4a", context.cacheDir)
        val r = MediaRecorder()
        file = target
        recorder = r
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(22050)
            r.setAudioEncodingBitRate(32000)
            r.setOutputFile(target.absolutePath)
            r.prepare()
            if(preferred>=0 && android.os.Build.VERSION.SDK_INT>=28){
                val manager=context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
                manager.getDevices(android.media.AudioManager.GET_DEVICES_INPUTS).find{it.id==preferred}?.let{r.setPreferredDevice(it)}
            }
            r.start()
        } catch(e: Exception) { cancel(); throw e }
    }
    fun amplitude(): Int = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
    fun finish(): File {
        val r = recorder ?: error("No recording")
        val target = file ?: error("No file")
        recorder = null
        file = null
        try { r.stop(); return target } catch(e: Exception) { target.delete(); throw e } finally { r.release() }
    }
    fun cancel() {
        recorder?.let { runCatching { it.stop() }; it.release() }
        recorder = null
        file?.delete()
        file = null
    }
}
internal class VoicePlayer {
    private var player: MediaPlayer? = null
    fun route(device:android.media.AudioDeviceInfo?){runCatching{player?.setPreferredDevice(device)}}
    fun togglePause(): Boolean {
        val p = player ?: return false
        return if (p.isPlaying) { p.pause(); true } else { p.start(); false }
    }
    fun duration(): Int = runCatching { player?.duration ?: 0 }.getOrDefault(0)
    fun position(): Int = runCatching { player?.currentPosition ?: 0 }.getOrDefault(0)
    fun seek(ms: Int) { runCatching { player?.seekTo(ms.coerceIn(0, duration())) } }
    fun stop() { player?.release(); player = null }
    fun play(bytes: ByteArray, pitch:Float=1f, done: () -> Unit) {
        stop()
        val p = MediaPlayer()
        player = p
        try {
            p.setDataSource(object : MediaDataSource() {
                override fun getSize() = bytes.size.toLong()
                override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
                    if (position >= bytes.size) return -1
                    val n = minOf(size, bytes.size - position.toInt())
                    bytes.copyInto(buffer, offset, position.toInt(), position.toInt() + n)
                    return n
                }
                override fun close() { bytes.fill(0) }
            })
            p.setOnCompletionListener { stop(); done() }
            p.setOnErrorListener { _, _, _ -> stop(); done(); true }
            p.prepare()
            if(pitch!=1f)runCatching{p.playbackParams=p.playbackParams.setPitch(pitch)}
            p.start()
        } catch(e: Exception) { stop(); throw e }
    }
}

