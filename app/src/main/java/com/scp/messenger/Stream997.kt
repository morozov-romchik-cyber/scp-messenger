package com.scp.messenger

import org.webrtc.RtpSender
import org.webrtc.VideoSource

/** Called on the main thread. Sample deltas, never compare lifetime totals to a delay threshold. */
internal class Stream997(
    private val width:Int, private val height:Int, private val maxFps:Int,
    private val source:VideoSource, private val screen:RtpSender?, private val camera:RtpSender?,private val fast:Boolean=false
){
    private var tier=0
    private var pressure=0
    private var stable=0
    private var previous:Map<String,*>?=null
    private var baseRtt=Double.POSITIVE_INFINITY
    private var cameraLimits:List<Int?>?=null
    private val ceiling=when(maxOf(width,height)){
        in 0..1280->2400000
        in 1281..1920->4500000
        in 1921..2560->8000000
        else->16000000
    }*(if(maxFps>=120)3 else if(maxFps>=60)2 else 1)

    fun start(){
        runCatching{
            camera?.let{sender->
                val p=sender.parameters
                cameraLimits=p.encodings.map{it.maxBitrateBps}
                p.encodings.forEach{it.maxBitrateBps=minOf(it.maxBitrateBps?:700000,700000)}
                sender.setParameters(p)
            }
        }
        applyTier()
    }
    fun stop(){
        val saved=cameraLimits?:return
        runCatching{
            camera?.let{sender->
                val p=sender.parameters
                p.encodings.zip(saved).forEach{(e,b)->e.maxBitrateBps=b}
                sender.setParameters(p)
            }
        }
    }
    private fun applyTier(){
        val longSide=minOf(if(fast)1920 else 3840,maxOf(width,height),intArrayOf(3840,3840,3840,2560,1920)[tier])
        fun scale(n:Int)=(n*longSide/maxOf(width,height)/2*2).coerceAtLeast(2)
        val fps=minOf(maxFps,if(maxFps>=120)intArrayOf(240,90,60,32,16)[tier] else intArrayOf(240,30,18,12,8)[tier])
        val limit=minOf(ceiling,intArrayOf(32000000,17500000,9500000,5200000,2600000)[tier])
        source.adaptOutputFormat(scale(width),scale(height),fps)
        runCatching{
            screen?.let{sender->
                val p=sender.parameters
                p.degradationPreference=if(fast)org.webrtc.RtpParameters.DegradationPreference.MAINTAIN_FRAMERATE else org.webrtc.RtpParameters.DegradationPreference.MAINTAIN_RESOLUTION
                p.encodings.forEach{it.maxFramerate=fps;it.maxBitrateBps=limit}
                sender.setParameters(p)
            }
        }
    }
    fun sample(stats:Map<String,*>?,rtt:Double?,available:Double?){
        if(rtt!=null && rtt>0)baseRtt=minOf(baseRtt,rtt)
        val old=previous
        previous=stats
        fun delta(key:String):Double{
            val a=(stats?.get(key) as? Number)?.toDouble()?:return 0.0
            val b=(old?.get(key) as? Number)?.toDouble()?:return 0.0
            return (a-b).coerceAtLeast(0.0)
        }
        val packets=delta("packetsSent")
        val frames=delta("framesEncoded")
        val queue=delta("totalPacketSendDelay")/maxOf(1.0,packets)
        val encode=delta("totalEncodeTime")/maxOf(1.0,frames)
        val highRtt=rtt!=null && (rtt>0.45 || rtt>baseRtt+0.15)
        val constrained=(stats?.get("qualityLimitationReason") as? String) in listOf("cpu","bandwidth")
        val budget=available?.takeIf{it>0}?:Double.POSITIVE_INFINITY
        val needed=doubleArrayOf(1700000.0,1050000.0,620000.0,320000.0,0.0)
        val critical=queue>0.30 || (rtt?:0.0)>0.85
        val slow=critical || (maxFps>=120 && frames>5 && encode>1.35/intArrayOf(120,90,60,32,16)[tier]) || queue>0.09 || highRtt || encode>0.055 ||
            budget<needed[tier] || (constrained && packets>10 && queue>0.035)
        val before=tier
        if(slow){
            stable=0
            // Brief RTT spikes must not collapse resolution. Drop frames first.
            pressure+=if(critical)2 else 1
            if(pressure>=2){
                tier=minOf(if(queue>0.09 || encode>0.055 || constrained || critical)4 else maxOf(tier,2),tier+1)
                pressure=0
            }
        }else if(tier>0 && queue<0.045 && encode<(if(maxFps>=120)1.0/intArrayOf(120,90,60,32,16)[tier-1] else 0.045) && budget>needed[tier-1]*1.10){
            pressure=0
            if(++stable>=4){tier--;stable=0}
        }else {stable=0;pressure=0}
        if(before!=tier)applyTier()
    }
}
