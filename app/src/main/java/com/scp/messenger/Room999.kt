package com.scp.messenger

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.*
import org.json.JSONObject
import org.webrtc.*
import java.util.UUID

internal class Room999(val uid:String,val room:Room,val me:String,val names:Map<String,String>){
    private val main=Handler(Looper.getMainLooper())
    private val epoch=UUID.randomUUID().toString()
    private val peers=room.members.filter{it!=me && it in names && it !in room.rules.muted}
    private val links=mutableStateMapOf<String,Link>()
    private val sessions=mutableMapOf<String,String>()
    private val retries=mutableMapOf<String,Int>()
    private val retired=mutableSetOf<String>()
    private lateinit var factory:PeerConnectionFactory
    private lateinit var local:List<MediaStreamTrack>
    private var active=false
    val count get()=links.values.count{it.online}+1
    fun windows()=peers.flatMap{p->
        val link=links[p]
        if(link==null || !link.online)emptyList() else if(link.showing)listOf(link.index,link.index+1) else listOf(link.index)
    }
    fun at(index:Int)=peers.getOrNull((index-4)/2)?.let{links[it]}
    fun start(engine:PeerConnectionFactory,tracks:List<MediaStreamTrack>){
        factory=engine;local=tracks;active=true
        peers.forEach{send(it,"hello")}
    }
    private fun send(peer:String,type:String,body:String="",to:String=sessions[peer].orEmpty()){
        if(!active)return
        LiveCall.enqueue999(CallPacket(peer,JSONObject().put("kind","rtc").put("event","room999")
            .put("room",room.id).put("from",epoch).put("to",to).put("type",type)
            .put("sdp",body).put("time",System.currentTimeMillis())))
    }
    fun receive(sender:String,b:JSONObject){
        if(!active || sender !in peers || b.optString("room")!=room.id ||
            b.optLong("time") !in (System.currentTimeMillis()-45000)..(System.currentTimeMillis()+10000))return
        val from=b.optString("from")
        if(from.length!=36 || from in retired)return
        val type=b.optString("type")
        if(type!="hello" && b.optString("to")!=epoch)return
        if(type=="hello" || type=="here"){
            val last=sessions[sender]
            if(last!=from){
                if(last!=null){retired+=last;drop(sender)}
                retries.remove(sender)
                sessions[sender]=from
            }
            if(type=="hello")send(sender,"here")
            if(me<sender && links[sender]==null)open(sender,null)
            else if(me<sender && links[sender]?.online==true && type=="hello"){
                drop(sender)
                open(sender,null)
            }
            return
        }
        if(sessions[sender]!=from)return
        val sdp=b.optString("sdp")
        when(type){
            "leave"->{retired+=from;sessions.remove(sender);drop(sender)}
            "react115"->links[sender]?.takeIf{it.online}?.let{LiveCall.react115(it.name,sdp)}
            "av115"->if(sdp in listOf("00","01","10","11"))links[sender]?.let{it.hasCamera115=sdp[0]=='1';it.muted115=sdp[1]=='1'}
            "screen"->links[sender]?.show(sdp=="1")
            "offer","answer"->{
                if(sdp.length !in 20..50000 || !sdp.startsWith("v=0") || sdp.contains(" typ relay"))return
                if(type=="offer" && me>sender){
                    drop(sender)
                    open(sender,sdp)
                }else if(type=="answer" && me<sender)links[sender]?.answer(sdp)
            }
        }
    }
    private fun open(peer:String,sdp:String?){
        val link=Link(peer,4+2*peers.indexOf(peer))
        links[peer]=link
        runCatching{link.connect(sdp)}.onFailure{drop(peer)}
    }
    private fun retry(peer:String){
        drop(peer)
        val epochThen=sessions[peer]?:return
        val n=retries.getOrDefault(peer,0)
        if(n>=2)return
        retries[peer]=n+1
        main.postDelayed({
            if(active && sessions[peer]==epochThen && links[peer]==null)send(peer,"hello")
        },1500L*(n+1))
    }
    private fun drop(peer:String){
        val l=links.remove(peer)?:return
        if(LiveCall.focus in l.index..l.index+1)LiveCall.choose(1)
        l.close()
    }
    fun state115(){links.values.filter{it.online}.forEach{send(it.peer,"av115",LiveCall.state115())}}
    fun reaction115(emoji:String){links.values.filter{it.online}.forEach{send(it.peer,"react115",emoji)}}
    fun share(on:Boolean){links.values.filter{it.online}.forEach{send(it.peer,"screen",if(on)"1" else "0")}}
    fun close(){
        sessions.keys.toList().forEach{send(it,"leave")}
        active=false
        links.keys.toList().forEach{drop(it)}
    }
    inner class Link(val peer:String,val index:Int){
        val name="@"+names[peer]
        var online by mutableStateOf(false)
        var hasCamera115 by mutableStateOf(true)
        var muted115 by mutableStateOf(false)
        var showing by mutableStateOf(false)
        var camera by mutableStateOf<VideoTrack?>(null)
        var display by mutableStateOf<VideoTrack?>(null)
        var speaking by mutableStateOf(false)
        var volume by mutableFloatStateOf(1f)
        private var voice:AudioTrack?=null
        private var pc:PeerConnection?=null
        private var sent=false
        private var answered=false
        fun level(v:Float){volume=v;voice?.setVolume(if(LiveCall.deaf115)0.0 else v.toDouble())}
        fun show(on:Boolean){
            showing=on
            if(!on && LiveCall.focus==index+1)LiveCall.choose(index)
        }
        private fun valid()=active && links[peer]===this
        private fun later(ms:Long=0,block:()->Unit){
            main.postDelayed({if(valid())runCatching(block).onFailure{drop(peer)}},ms)
        }
        private fun publish(){
            val desc=pc?.localDescription?:return
            if(sent || !desc.description.contains("a=candidate:"))return
            sent=true
            send(peer,if(me<peer)"offer" else "answer",desc.description)
        }
        private fun obs(done:()->Unit={}):SdpObserver=object:SdpObserver{
            override fun onCreateSuccess(desc:SessionDescription){later{pc?.setLocalDescription(obs{later(2500){publish()}},desc)}}
            override fun onSetSuccess(){later{done()}}
            override fun onCreateFailure(error:String){later{drop(peer)}}
            override fun onSetFailure(error:String){later{drop(peer)}}
        }
        private fun bind(){
            val tracks=pc?.transceivers.orEmpty().mapNotNull{it.receiver.track()}
            voice=tracks.filterIsInstance<AudioTrack>().firstOrNull()
            level(volume)
            val videos=tracks.filterIsInstance<VideoTrack>()
            camera=videos.firstOrNull{it.id()=="scp-camera"}?:videos.firstOrNull()
            display=videos.firstOrNull{it!==camera}
        }
        fun answer(sdp:String){
            if(answered || !sent)return
            answered=true
            pc?.setRemoteDescription(obs{bind()},SessionDescription(SessionDescription.Type.ANSWER,sdp))
        }
        private fun levels(){
            pc?.getStats{report->
                val talking=report.statsMap.values.any{it.type=="inbound-rtp" && ((it.members["audioLevel"] as? Number)?.toDouble()?:0.0)>0.025}
                later{speaking=talking;if(online)later(650){levels()}}
            }
        }
        fun connect(offer:String?){
            val cfg=PeerConnection.RTCConfiguration(listOf("stun:stun.cloudflare.com:3478","stun:stun.l.google.com:19302").map{PeerConnection.IceServer.builder(it).createIceServer()})
            cfg.sdpSemantics=PeerConnection.SdpSemantics.UNIFIED_PLAN
            cfg.audioJitterBufferFastAccelerate=true
            val engine=checkNotNull(factory.createPeerConnection(cfg,object:PeerConnection.Observer{
                override fun onSignalingChange(s:PeerConnection.SignalingState){}
                override fun onIceConnectionChange(s:PeerConnection.IceConnectionState){}
                override fun onIceConnectionReceivingChange(x:Boolean){}
                override fun onIceCandidate(c:IceCandidate){if(sent==false)later(2600){publish()}}
                override fun onIceCandidatesRemoved(c:Array<out IceCandidate>){}
                override fun onAddStream(s:MediaStream){}
                override fun onRemoveStream(s:MediaStream){}
                override fun onRenegotiationNeeded(){}
                override fun onDataChannel(c:DataChannel){}
                override fun onIceGatheringChange(s:PeerConnection.IceGatheringState){
                    if(s==PeerConnection.IceGatheringState.COMPLETE)later{publish()}
                }
                override fun onConnectionChange(s:PeerConnection.PeerConnectionState){
                    later{
                        if(s==PeerConnection.PeerConnectionState.CONNECTED && !online){
                            online=true
                            send(peer,"av115",LiveCall.state115())
                            retries.remove(peer)
                            if(LiveCall.focus==1 && count==2)LiveCall.choose(index)
                            if(LiveCall.sharing)send(peer,"screen","1")
                            levels()
                        }
                        if(s==PeerConnection.PeerConnectionState.DISCONNECTED || s==PeerConnection.PeerConnectionState.FAILED){
                            online=false
                            later(7000){if(!online)retry(peer)}
                        }
                    }
                }
            }))
            pc=engine
            local.forEach{track->engine.addTrack(track,listOf(if(track.id()=="scp-screen")"scp-screen" else "scp"))}
            if(offer==null)engine.createOffer(obs(),MediaConstraints())
            else engine.setRemoteDescription(obs{bind();engine.createAnswer(obs(),MediaConstraints())},SessionDescription(SessionDescription.Type.OFFER,offer))
            later(42000){if(!online)retry(peer)}
        }
        fun close(){
            listOfNotNull(camera,display).forEach{LiveCall.detach999(it)}
            pc?.dispose();pc=null
        }
    }
}
