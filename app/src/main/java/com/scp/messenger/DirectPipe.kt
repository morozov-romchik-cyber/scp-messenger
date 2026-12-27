package com.scp.messenger

import org.webrtc.DataChannel
import java.nio.ByteBuffer
import java.util.concurrent.ArrayBlockingQueue

/** Ordered DTLS stream bound to the peer of the authenticated SDP exchange. */
internal class DirectPipe(val peer:String,private val channel:DataChannel,private val onScreen:((Long)->Unit)?=null):DataChannel.Observer {
    val inbox=ArrayBlockingQueue<ByteArray>(32)
    private var frame:ByteBuffer?=null
    private var closed=false
    init { channel.registerObserver(this) }
    override fun onBufferedAmountChange(previousAmount:Long) {}
    override fun onStateChange() { RelaySession.current()?.wake?.trySend(Unit) }
    override fun onMessage(buffer:DataChannel.Buffer) {
        val src=buffer.data
        // An eight-byte control frame cannot overlap a framed encrypted message.
        if(onScreen!=null && buffer.binary && src.remaining()==8){
            val n=src.long
            if(n in SaveScreen.BASE until SaveScreen.BASE+5*SaveScreen.STEP || n in WatchTogether.BASE until WatchTogether.BASE+5*WatchTogether.STEP || (n in -1000000L..1000000L && n!=0L) || n in Ink993.BASE..Ink993.BASE+20000000000000001L)onScreen(n)
            return
        }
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
    @Synchronized fun screen(n:Long){
        if(!closed && onScreen!=null && channel.state()==DataChannel.State.OPEN){
            val data=ByteBuffer.allocate(8)
            data.putLong(n)
            data.flip()
            channel.send(DataChannel.Buffer(data,true))
        }
    }
    @Synchronized fun send(bytes:ByteArray):Boolean {
        if(closed || bytes.size !in 1..196608 || channel.state()!=DataChannel.State.OPEN || channel.bufferedAmount()>524288L)return false
        if(onScreen!=null && bytes.size+channel.bufferedAmount()>24576L)return false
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
