package com.scp.messenger

import org.webrtc.DataChannel
import java.nio.ByteBuffer
import java.util.concurrent.ArrayBlockingQueue

/** Ordered DTLS stream bound to the peer of the authenticated SDP exchange. */
internal class DirectPipe(val peer:String,private val channel:DataChannel):DataChannel.Observer {
    val inbox=ArrayBlockingQueue<ByteArray>(32)
    private var frame:ByteBuffer?=null
    private var closed=false
    init { channel.registerObserver(this) }
    override fun onBufferedAmountChange(previousAmount:Long) {}
    override fun onStateChange() { RelaySession.current()?.wake?.trySend(Unit) }
    override fun onMessage(buffer:DataChannel.Buffer) {
        val src=buffer.data
        if(!buffer.binary || src.remaining() !in 9..16392)return
        val length=src.int
        val offset=src.int
        if(length !in 1..196608)return
        if(offset==0)frame=ByteBuffer.allocate(length)
        val target=frame ?: return
        if(target.capacity()!=length || target.position()!=offset || src.remaining()>target.remaining()) {
            frame=null
            return
        }
        target.put(src)
        if(!target.hasRemaining()) {
            frame=null
            if(inbox.offer(target.array())) RelaySession.current()?.wake?.trySend(Unit)
        }
    }
    @Synchronized fun send(bytes:ByteArray):Boolean {
        if(closed || bytes.size !in 1..196608 || channel.state()!=DataChannel.State.OPEN || channel.bufferedAmount()>524288L)return false
        var position=0
        while(position<bytes.size) {
            val size=minOf(16384,bytes.size-position)
            val data=ByteBuffer.allocate(size+8)
            data.putInt(bytes.size).putInt(position).put(bytes,position,size)
            data.flip()
            if(!channel.send(DataChannel.Buffer(data,true)))return false
            position+=size
        }
        return true
    }
    @Synchronized fun dispose() {
        closed=true
        channel.unregisterObserver()
        channel.dispose()
        inbox.clear()
    }
}
