package com.scp.messenger

import android.media.*
import android.media.projection.MediaProjection
import org.webrtc.DataChannel
import org.webrtc.PeerConnection
import java.nio.ByteBuffer
import java.util.concurrent.ArrayBlockingQueue
import kotlin.concurrent.thread

// 20 ms mono PCM over a separate, unordered, non-retransmitted DTLS stream.
// Backpressure discards late sound instead of delaying the conversation.
internal class SoundLink999(pc:PeerConnection,private val allowed:()->Boolean):DataChannel.Observer {
    private val dc=checkNotNull(pc.createDataChannel("scp-media-999",DataChannel.Init().apply{
        negotiated=true;id=6;ordered=false;maxRetransmits=0
    }))
    private val queue=ArrayBlockingQueue<ByteArray>(4)
    @Volatile private var closed=false
    @Volatile var volume=1f
    private var worker:Thread?=null
    private var latest=0L
    init{dc.registerObserver(this)}
    override fun onStateChange(){}
    override fun onBufferedAmountChange(previousAmount:Long){}
    override fun onMessage(buffer:DataChannel.Buffer){
        val src=buffer.data
        if(closed || !buffer.binary || src.remaining()!=648 || !allowed())return
        val stamp=src.long
        if(stamp<=latest)return
        latest=stamp
        val data=ByteArray(640)
        src.get(data)
        if(!queue.offer(data)){queue.poll();queue.offer(data)}
        if(worker==null)worker=thread(isDaemon=true,name="SCP-playback"){
            runCatching{
                val out=AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(16000).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(maxOf(2560,AudioTrack.getMinBufferSize(16000,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT))).build()
                try{
                    out.play()
                    while(!closed){
                        val b=queue.take()
                        if(allowed()){out.setVolume(volume);out.write(b,0,b.size)}
                    }
                }finally{out.release()}
            }
        }
    }
    @Synchronized fun send(data:ByteArray){
        if(!closed && dc.state()==DataChannel.State.OPEN && dc.bufferedAmount()<1920)
            dc.send(DataChannel.Buffer(ByteBuffer.wrap(data),true))
    }
    fun close(){
        synchronized(this){closed=true}
        worker?.interrupt()
        dc.unregisterObserver()
        dc.dispose()
    }
}

internal class Playback999(projection:MediaProjection,private val deliver:(ByteArray)->Unit){
    @Volatile private var closed=false
    private val recorder=AudioRecord.Builder()
        .setAudioPlaybackCaptureConfig(AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_GAME).addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .excludeUid(android.os.Process.myUid()).build())
        .setAudioFormat(AudioFormat.Builder().setSampleRate(16000).setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
        .setBufferSizeInBytes(maxOf(5120,AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT))).build()
    fun start(){
        try{
            recorder.startRecording()
            check(recorder.recordingState==AudioRecord.RECORDSTATE_RECORDING)
        }catch(e:Exception){recorder.release();throw e}
        thread(isDaemon=true,name="SCP-media"){
            try{
                while(!closed){
                    val packet=ByteArray(648)
                    var pos=8
                    while(!closed && pos<packet.size){
                        val n=recorder.read(packet,pos,packet.size-pos)
                        if(n<=0)return@thread
                        pos+=n
                    }
                    ByteBuffer.wrap(packet).putLong(android.os.SystemClock.elapsedRealtimeNanos())
                    if(!closed)deliver(packet)
                }
            }catch(_:IllegalStateException){closed=true}finally{recorder.release()}
        }
    }
    fun stop(){
        closed=true
        runCatching{recorder.stop()}
    }
}
