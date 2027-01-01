package com.scp.messenger

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import org.webrtc.*
import java.util.UUID
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentLinkedQueue

internal data class CallPacket(val peer:String,val payload:JSONObject)
internal object LiveCall {
    private val main=Handler(Looper.getMainLooper())
    private val queue=ConcurrentLinkedQueue<CallPacket>()
    private var factory:PeerConnectionFactory?=null
    private var egl:EglBase?=null
    fun recordEgl()=requireNotNull(egl).eglBaseContext
    fun recordContext()=appContext
    private var capture:CameraVideoCapturer?=null
    private var textures:SurfaceTextureHelper?=null
    private var cameraSource:VideoSource?=null
    private var cameraTrack:VideoTrack?=null
    var receivedSize998 by mutableStateOf("")
        private set
    private var audioFocus998:android.media.AudioFocusRequest?=null
    var room999 by mutableStateOf<Room999?>(null)
        private set
    var withCamera999 by mutableStateOf(true)
    var soundCap999 by mutableStateOf(false)
    @Volatile private var sound999:SoundLink999?=null
    private var playback999:Playback999?=null
    private var remoteVoice999:AudioTrack?=null
    var sco117=false
    var routed999=false
    var volume999 by mutableFloatStateOf(1f)
    var talking999 by mutableStateOf(false)
    var network999 by mutableStateOf("")
    private var previousBytes999=0L
    var codec993 by mutableStateOf("Auto")
    private var sentBytes993=0L
    fun draw993(v:Long){if(fastPeer)videoPipe?.screen(v)}
    private var previousTime999=0L
    val contact115 get()=peer
    var voice115 by mutableStateOf(false)
    var remoteCamera115 by mutableStateOf(true)
    var remoteMuted115 by mutableStateOf(false)
    var deaf115 by mutableStateOf(false)
    var reaction115 by mutableStateOf("")
    val reactions115=listOf("👍","❤️","😂","👏","🔥","🎉")
    private var reactionSeq=0
    fun react115(name:String,emoji:String,local:Boolean=false){
        if(emoji !in reactions115)return
        if(local)room999?.reaction115(emoji)?:signal("react115",emoji)
        reaction115=name.take(32)+"   "+emoji
        val seq=++reactionSeq
        main.postDelayed({if(seq==reactionSeq)reaction115=""},2600)
    }
    fun state115()=(if(cameraOn)"1" else "0")+(if(muted)"1" else "0")
    private fun notify115(){
        if(room999!=null)room999?.state115() else if(localSent)signal("av115",state115())
    }
    fun silence115(on:Boolean){
        deaf115=on
        if(on && !muted)mute()
        level999(volume999)
        room999?.let{room->room.windows().filter{it%2==0}.forEach{n->room.at(n)?.let{it.level(it.volume)}}}
    }
    fun level999(value:Float){
        volume999=value
        remoteVoice999?.setVolume(if(deaf115)0.0 else value.toDouble())
        sound999?.volume=if(deaf115)0f else value
    }
    fun checkRoom999(uid:String,storage:LocalStore,trust:TrustedPeers){
        val r=room999?:return
        if(r.uid!=uid)return
        val current=storage.rooms().firstOrNull{it.id==r.room.id}
        val known=trust.list().map{it.id}.toSet()
        if(current==null || current.members!=r.room.members || current.rules.muted!=r.room.rules.muted ||
            current.members.any{it!=r.me && (it !in known || trust.isBlocked(it))})
            main.post{if(room999===r)end()}
    }
    fun roomDial999(r:Room999){
        if(stage.isNotEmpty())return
        dial(r.room.id,r.room.display,true)
        room999=r;withCamera999=false;capable=true
    }
    fun detach999(track:VideoTrack){
        sinks.filterValues{it.first===track}.keys.toList().forEach{release(it)}
    }
    fun enqueue999(p:CallPacket){queue.add(p);RelaySession.current()?.wake?.trySend(Unit)}
    fun queued999()=queue.isNotEmpty()
    val media998 get()=(connection!=null || room999!=null && track!=null) && !direct
    private var incomingVideo by mutableStateOf<VideoTrack?>(null)
    @Volatile var pipe:DirectPipe?=null
        private set
    private var videoPipe:DirectPipe?=null
    private var fastPeer=false
    private var cameraSender997:RtpSender?=null
    private var adaptive997:Stream997?=null
    private fun screenState997(v:Long){
        if(video && capable && kotlin.math.abs(v)>receivedSeq){
            receivedSeq=kotlin.math.abs(v)
            watching=v>0
            if(!watching){SaveScreen.stop();receivedSize998="";Ink993.reset(0)}
            if(watching || focus==2)choose(if(watching)2 else 0)
        }
    }
    var direct by mutableStateOf(false)
    var video by mutableStateOf(false)
    var cameraOn by mutableStateOf(false)
    var logRevision by mutableIntStateOf(0)
    private var incoming=false
    private var started=0L
    private var appContext:Context?=null
    private var ring:android.media.Ringtone?=null
    private var tone:android.media.ToneGenerator?=null
    private val writer=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private fun silence() {
        appContext?.getSystemService(android.app.NotificationManager::class.java)?.cancel(peer,253)
        runCatching { ring?.stop() };ring=null
        runCatching { tone?.stopTone();tone?.release() };tone=null
    }
    private fun sound(context:Context,uid:String) {
        if(direct)return
        val prefs=MessageAlerts.prefs(context,uid)
        if(!prefs.getBoolean("enabled",true) || prefs.getBoolean(peer,false))return
        runCatching {
            if(context.getSystemService(android.media.AudioManager::class.java)?.ringerMode!=android.media.AudioManager.RINGER_MODE_NORMAL)return
            val uri=android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE)
            ring=android.media.RingtoneManager.getRingtone(context,uri)
            if(android.os.Build.VERSION.SDK_INT>=28) ring?.isLooping=true
            ring?.play()
        }
    }
    private fun history(context:Context,contact:String,token:String,received:Boolean,withVideo:Boolean,seconds:Long?,time:Long) {
        val session=RelaySession.current() ?: return
        val medium=if(withVideo)"Видеозвонок" else "Голосовой звонок"
        val direction=if(received)"Входящий" else "Исходящий"
        val result=if(seconds==null) (if(received)"Пропущенный" else "Без ответа")
            else direction+" • "+(seconds/60)+" мин "+(seconds%60)+" с"
        val key=UUID.nameUUIDFromBytes(("call/"+contact+"/"+token).toByteArray()).toString()
        writer.launch {
            runCatching {
                LocalStore(context,session.dbKey).use { db ->
                    db.insert(LocalMessage(key,contact,medium+" • "+result,!received,time,"saved","call"))
                }
            }.onSuccess { main.post { logRevision++ } }
        }
    }
    private var preview:SurfaceViewRenderer?=null
    var minimized by mutableStateOf(false)
    var pip by mutableStateOf(false)
    var focus by mutableIntStateOf(1)
    var front by mutableStateOf(true)
    var requesting by mutableStateOf(false)
    var capable by mutableStateOf(false)
    var sharing by mutableStateOf(false)
    var watching by mutableStateOf(false)
    val running995 get()=media998 && video
    val token995 get()=id
    private var display:ScreenCapturerAndroid?=null
    private var helper995:SurfaceTextureHelper?=null
    private var screenSource:VideoSource?=null
    private var screenSender996:RtpSender?=null
    var quality996 by mutableStateOf(Quality996())
    var sent996 by mutableStateOf("")
        private set
    private var screenTrack by mutableStateOf<VideoTrack?>(null)
    private var remoteScreen by mutableStateOf<VideoTrack?>(null)
    private var seq=0L
    private var receivedSeq=0L
    fun stream(n:Int)=when(n){
        0->if(remoteCamera115)incomingVideo else null
        1->if(cameraOn)cameraTrack else null
        2->if(watching)remoteScreen else null
        3->if(sharing)screenTrack else null
        else->room999?.at(n)?.let{if(n%2==0)it.camera.takeIf{_->it.hasCamera115} else it.display}
    }
    private val sinks=mutableMapOf<SurfaceViewRenderer,Pair<VideoTrack,VideoSink>>()
    var zoom by mutableFloatStateOf(1f)
    @Volatile private var factor=1f
    fun resize(value:Float){zoom=value.coerceIn(1f,3f);factor=zoom}
    fun choose(n:Int){resize(1f);focus=n}
    fun render(context:Context,track:VideoTrack,big:Boolean):SurfaceViewRenderer{
        val view=SurfaceViewRenderer(context)
        view.init(requireNotNull(egl).eglBaseContext,null)
        view.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
        val remoteDisplay=track===remoteScreen || room999?.windows()?.any{it%2==1 && stream(it)===track}==true
        var lastWidth=0
        var lastHeight=0
        val sink=VideoSink{frame->
            if((remoteDisplay || track===screenTrack) && (lastWidth!=frame.rotatedWidth || lastHeight!=frame.rotatedHeight)){
                lastWidth=frame.rotatedWidth
                lastHeight=frame.rotatedHeight
                val ratio=lastWidth.toFloat()/lastHeight.coerceAtLeast(1)
                main.post{
                    if(remoteScreen===track && watching)Ink993.ratios[0]=ratio
                    if(screenTrack===track && sharing)Ink993.ratios[1]=ratio
                }
                val size="↓ $lastWidth×$lastHeight"
                main.post{if(watching && remoteScreen===track || room999!=null && stream(focus)===track)receivedSize998=size}
            }
            val scale=if(big)factor else 1f
            if(scale<=1f)view.onFrame(frame) else {
                val b=frame.buffer
                val w=((b.width/scale).toInt()/2*2).coerceAtLeast(2)
                val h=((b.height/scale).toInt()/2*2).coerceAtLeast(2)
                val crop=b.cropAndScale((b.width-w)/2,(b.height-h)/2,w,h,w,h)
                val next=VideoFrame(crop,frame.rotation,frame.timestampNs)
                try{view.onFrame(next)}finally{next.release()}
            }
        }
        sinks[view]=track to sink
        track.addSink(sink)
        return view
    }
    fun release(view:SurfaceViewRenderer){
        val (track,sink)=sinks.remove(view)?:return
        track.removeSink(sink)
        view.release()
    }
    private fun playback(cap:ScreenCapturerAndroid){
        if(android.os.Build.VERSION.SDK_INT<29 || !soundCap999 || !quality996.sound)return
        runCatching{
            val link=requireNotNull(sound999)
            val audio=Playback999(requireNotNull(cap.mediaProjection)){link.send(it)}
            audio.start()
            playback999=audio
        }.onFailure{
            quality996=quality996.copy(sound=false)
            appContext?.let{android.widget.Toast.makeText(it,"Звук устройства недоступен",android.widget.Toast.LENGTH_SHORT).show()}
        }
    }
    fun change999(q:Quality996){
        val cap=display?:return
        val m=appContext?.resources?.displayMetrics?:return
        val (w,h)=q.size(m.widthPixels,m.heightPixels)
        runCatching{
            cap.changeCaptureFormat(w,h,q.captureFps)
            adaptive997?.stop()
            adaptive997=Stream997(w,h,q.captureFps,requireNotNull(screenSource),screenSender996,cameraSender997,q.fast)
            adaptive997?.start()
            quality996=q
            sent996=""
        }.onFailure{stopShare()}
    }
    fun share(token:String,data:android.content.Intent?){
        if(token!=id)return
        requesting=false
        if(data==null || !running995 || !capable || sharing || stage!="Соединено")return
        val app=appContext?:return
        runCatching {
            requireNotNull(CallService995.active).show(true)
            val h=checkNotNull(SurfaceTextureHelper.create("SCP-Display",requireNotNull(egl).eglBaseContext))
            helper995=h
            val cap=ScreenCapturerAndroid(data,object:android.media.projection.MediaProjection.Callback(){
                override fun onStop(){main.post{if(token==id && helper995===h)stopShare()}}
            })
            display=cap
            cap.initialize(h,app,requireNotNull(screenSource).capturerObserver)
            val m=app.resources.displayMetrics
            val quality=quality996
            val (w,height)=quality.size(m.widthPixels,m.heightPixels)
            adaptive997=Stream997(w,height,quality.captureFps,requireNotNull(screenSource),screenSender996,cameraSender997,quality.fast)
            adaptive997?.start()
            connection?.setBitrate(null,if(quality.captureFps>=120)3500000 else null,32000000)
            cap.startCapture(w,height,quality.captureFps)
            screenTrack?.setEnabled(true)
            sharing=true
            playback(cap)
            signal("screen995",(++seq).toString())
            if(focus==3)choose(room999?.windows()?.firstOrNull()?:if(room999!=null)1 else 0)
        }.onFailure{
            stopShare()
            android.widget.Toast.makeText(app,tr("Показ недоступен"),android.widget.Toast.LENGTH_LONG).show()
        }
    }
    fun stopShare(){
        if(sharing)SaveScreen.stop()
        Ink993.reset(1)
        if(display==null && helper995==null && !sharing){
            runCatching{CallService995.active?.show(false)}
            return
        }
        playback999?.stop();playback999=null
        quality996=quality996.copy(sound=false)
        adaptive997?.stop()
        adaptive997=null
        screenTrack?.setEnabled(false)
        if(sharing)signal("screen995",(-(++seq)).toString())
        sharing=false
        sent996=""
        if(focus==3)choose(room999?.windows()?.firstOrNull()?:if(room999!=null)1 else 0)
        val cap=display
        display=null
        runCatching{cap?.stopCapture()}
        runCatching{cap?.dispose()}
        helper995?.dispose()
        helper995=null
        runCatching{CallService995.active?.show(false)}
    }
    fun flip() {
        val token=id
        capture?.switchCamera(object:CameraVideoCapturer.CameraSwitchHandler{
            override fun onCameraSwitchDone(isFrontCamera:Boolean){main.post{
                if(id==token){front=isFrontCamera}
            }}
            override fun onCameraSwitchError(errorDescription:String){}
        })
    }
    private fun startCamera115(app:Context,src:VideoSource){
        val cameras:CameraEnumerator=if(Camera2Enumerator.isSupported(app)) Camera2Enumerator(app) else Camera1Enumerator(true)
        val chosen=cameras.deviceNames.firstOrNull{cameras.isFrontFacing(it)}?:cameras.deviceNames.first()
        val cap=checkNotNull(cameras.createCapturer(chosen,null))
        front=cameras.isFrontFacing(chosen)
        capture=cap
        val helper=checkNotNull(SurfaceTextureHelper.create("SCP-Camera",requireNotNull(egl).eglBaseContext))
        textures=helper
        cap.initialize(helper,app,src.capturerObserver)
        if(room999==null)cap.startCapture(1280,720,24) else cap.startCapture(480,360,15)
        cameraOn=true
    }
    fun toggleCamera():Boolean {
        val app=appContext?:return false
        val src=cameraSource?:return false
        return runCatching{
            if(cameraOn){
                cameraOn=false
                cameraTrack?.setEnabled(false)
                capture?.stopCapture()
            }else{
                withCamera999=true
                CallService995.active?.show(sharing)
                if(capture==null)startCamera115(app,src)
                else{
                    if(room999==null)capture?.startCapture(1280,720,24) else capture?.startCapture(480,360,15)
                    cameraOn=true
                }
                cameraTrack?.setEnabled(true)
            }
            notify115()
            true
        }.getOrElse{
            cameraOn=false
            cameraTrack?.setEnabled(false)
            runCatching{capture?.stopCapture()}
            runCatching{capture?.dispose()};capture=null
            runCatching{textures?.dispose()};textures=null
            notify115()
            false
        }
    }
    private var connection:PeerConnection?=null
    var reception by mutableStateOf("")
        private set
    private fun monitor(token:String){
        if(token!=id || direct || started==0L)return
        val controller=adaptive997
        connection?.getStats { report->
            val packets=report.statsMap.values.filter{it.type=="inbound-rtp"}
            fun received(kind:String)=packets.filter{it.members["kind"]==kind || it.members["mediaType"]==kind}
                .sumOf{(it.members["bytesReceived"] as? Number)?.toLong()?:0L}
            val audio=received("audio")
            val frames=received("video")
            val lost=packets.sumOf{(it.members["packetsLost"] as? Number)?.toLong()?:0L}
            val speaking=packets.any{((it.members["audioLevel"] as? Number)?.toDouble()?:0.0)>0.025}
            val screen=report.statsMap.values.firstOrNull { stat->
                stat.type=="outbound-rtp" && (stat.members["mediaSourceId"] as? String)?.let { key->
                    report.statsMap[key]?.members?.get("trackIdentifier")=="scp-screen"
                }==true
            }?.members
            val outgoingVideo=report.statsMap.values.filter{it.type=="outbound-rtp" && it.members["kind"]=="video"}
            val sentBytes=outgoingVideo.sumOf{(it.members["bytesSent"] as? Number)?.toLong()?:0L}
            val codecs=outgoingVideo.mapNotNull{report.statsMap[it.members["codecId"] as? String ?: ""]?.members?.get("mimeType") as? String}.distinct().joinToString(" ")
            val width=screen?.get("frameWidth") as? Number
            val height=screen?.get("frameHeight") as? Number
            val fps=screen?.get("framesPerSecond") as? Number
            val transport=report.statsMap.values.firstOrNull{it.type=="transport" && it.members["selectedCandidatePairId"]!=null}
            val pair=(transport?.members?.get("selectedCandidatePairId") as? String)?.let{report.statsMap[it]?.members}
            val rtt=(pair?.get("currentRoundTripTime") as? Number)?.toDouble()
            val outgoing=(pair?.get("availableOutgoingBitrate") as? Number)?.toDouble()
            val sent=if(width!=null && height!=null && fps!=null)
                "↑ ${width.toInt()}×${height.toInt()} · ${fps.toInt()} FPS" else ""
            main.post{
                if(id==token){
                    val now=android.os.SystemClock.elapsedRealtime()
                    val rate=if(previousTime999>0 && now>previousTime999)((audio+frames-previousBytes999)*8/(now-previousTime999)).coerceAtLeast(0) else 0L
                    network999="RTT "+(rtt?.let{(it*1000).toInt().toString()}?:"—")+" ms  ·  ↓ $rate kbit/s  ·  "+tr("Потери")+" $lost"
                    if(video){
                        packets.filter{it.members["kind"]=="video"}.forEach{stream->
                            val m=stream.members
                            val w=(m["frameWidth"] as? Number)?.toInt()?:0
                            val h=(m["frameHeight"] as? Number)?.toInt()?:0
                            val fps=(m["framesPerSecond"] as? Number)?.toInt()
                            if(w>0 && h>0)network999+="\n↓ ${w}×${h} · "+(fps?.toString()?:"—")+" FPS"
                        }
                    }
                    if(video && previousTime999>0 && now>previousTime999){
                        val upload=((sentBytes-sentBytes993)*8/(now-previousTime999)).coerceAtLeast(0)
                        network999+="\n↑ $upload kbit/s  $codecs  $sent"
                    }
                    sentBytes993=sentBytes
                    previousBytes999=audio+frames;previousTime999=now
                    talking999=speaking
                    if(controller!=null && controller===adaptive997 && sharing)controller.sample(screen,rtt,outgoing)
                    sent996=if(sharing && controller===adaptive997)sent else ""
                    reception=((android.os.SystemClock.elapsedRealtime()-started)/1000).toString()+" с • Получено • звук "+audio/1024+" КБ"+(if(video)" • видео "+frames/1024+" КБ" else "")
                    main.postDelayed({monitor(token)},if(sharing)1000L else 2000L)
                }
            }
        }
    }
    private var source:AudioSource?=null
    private var track:AudioTrack?=null
    private var loss251=0
    private var localSent=false
    private var remote:String?=null
    private var id=""
    private var ready=false
    private val pendingIce=mutableListOf<IceCandidate>()
    private fun remoteReady(){
        ready=true
        if(!direct){
            // Read the transceivers once per connection. Re-querying disposes the old wrappers.
            val screenMids=mutableSetOf<String>()
            val videoMids=mutableListOf<String>()
            remote.orEmpty().split(Regex("(?m)^m=")).filter{it.startsWith("video ")}.forEach{section->
                val mid=section.lineSequence().firstOrNull{it.startsWith("a=mid:")}?.substringAfter("a=mid:")?.trim()
                if(mid!=null){
                    videoMids+=mid
                    if(section.lineSequence().any{it.contains("msid:scp-screen") || it.trim().endsWith(" scp-screen")})screenMids+=mid
                }
            }
            if(screenMids.isEmpty())videoMids.getOrNull(1)?.let{screenMids+=it}
            val receivers=connection?.transceivers.orEmpty()
            for(t in receivers){
                when(val media=t.receiver.track()){
                    is AudioTrack->{remoteVoice999=media;media.setEnabled(true);media.setVolume(if(deaf115)0.0 else volume999.toDouble())}
                    is VideoTrack->if(video){
                        media.setEnabled(true)
                        val mid=t.mid
                        if(media.id()=="scp-screen" || (mid!=null && mid in screenMids))remoteScreen=media
                        else if(incomingVideo==null || media.id()=="scp-camera")incomingVideo=media
                        else if(remoteScreen==null)remoteScreen=media
                    }
                }
            }
        }
        pendingIce.forEach{connection?.addIceCandidate(it)}
        pendingIce.clear()
    }
    private fun isRelay(value:String)=value.split(' ', '\t').filter{it.isNotBlank()}.zipWithNext().any{(k,v)->k=="typ" && v=="relay"}
    private var peer=""
    var label by mutableStateOf("")
    var stage by mutableStateOf("")
    var muted by mutableStateOf(false)
    private var manager:android.media.AudioManager?=null
    private var oldMode=0
    private var oldSpeaker=false
    var loud by mutableStateOf(false)
    fun next():CallPacket? {
        while(true) {
            val p=queue.poll() ?: return null
            if (System.currentTimeMillis()-p.payload.optLong("time") < 45000L) return p
        }
    }
    fun retry(p:CallPacket) { queue.add(p) }
    private fun signal(event:String,sdp:String="") {
        room999?.let{if(event=="screen995")it.share(sharing);return}
        if(event=="screen995" && fastPeer)runCatching{videoPipe?.screen(sdp.toLong())}
        queue.add(CallPacket(peer,JSONObject().put("kind","rtc").put("event",event)
            .put("voice115",voice115).put("av115",state115()).put("sound999",sound999!=null).put("pipe997",video && videoPipe!=null).put("share995",video).put("direct",direct).put("video",video).put("call",id).put("time",System.currentTimeMillis()).put("sdp",sdp)))
        RelaySession.current()?.wake?.trySend(Unit)
    }
    fun receive(context:Context,uid:String,sender:String,body:JSONObject) {
        if(body.optString("event")=="room999"){
            main.post{room999?.takeIf{it.uid==uid}?.receive(sender,body)}
            return
        }
        if(body.optString("event")=="sync258"){Sync258.receive(uid,sender,body);return}
        if(body.optString("event")=="radio257"){Radio257.receive(uid,sender,body);return}
        val token=UUID.fromString(body.getString("call")).toString()
        val event=body.getString("event")
        var sdp=body.optString("sdp")
        val stamp=body.getLong("time")
        if(sdp.length>50000 || stamp>System.currentTimeMillis()+60000L)return
        if(System.currentTimeMillis()-stamp>60000L){
            if(event=="offer" && !body.optBoolean("direct") && RelaySession.current()?.uid==uid)
                history(context.applicationContext,sender,token,true,body.optBoolean("video") && !body.optBoolean("voice115"),null,stamp)
            return
        }
        if(event=="offer" || event=="answer"){
            sdp=sdp.lines().filterNot{it.startsWith("a=candidate:") && isRelay(it)}.joinToString("\r\n")
        }
        main.post {
            if(RelaySession.current()?.uid!=uid)return@post
            if(event=="offer" && stage=="Соединено" && peer==sender && direct && !body.optBoolean("direct") && sdp.startsWith("v=0"))end(false)
            if(event=="offer" && stage.isEmpty() && sdp.startsWith("v=0")) {
                val name=TrustedPeers(context,uid).list().find{it.id==sender}?.username ?: return@post
                direct=body.optBoolean("direct")
                if(direct && (body.optBoolean("video") || !sdp.contains("m=application"))) { direct=false;return@post }
                peer=sender;label=name;id=token;remote=sdp;video=body.optBoolean("video");stage="Входящий звонок"
                voice115=!video || body.optBoolean("voice115")
                withCamera999=video && !voice115
                remoteCamera115=video && body.optString("av115","10").startsWith("1")
                remoteMuted115=body.optString("av115").endsWith("1")
                capable=video && body.optBoolean("share995")
                fastPeer=capable && body.optBoolean("pipe997");soundCap999=fastPeer && body.optBoolean("sound999")
                incoming=true;appContext=context.applicationContext
                sound(context,uid)
                if (!MessageAlerts.resumed) MessageAlerts.post(context,uid,sender,call=true)
                timeout(token)
            } else if (token==id && peer==sender) {
                if(event=="react115")react115("@"+label,sdp)
                if(event=="av115" || event=="answer"){
                    val av=if(event=="answer")body.optString("av115","10") else sdp
                    if(av in listOf("00","01","10","11")){
                        remoteCamera115=video && av[0]=='1'
                        remoteMuted115=av[1]=='1'
                    }
                }
                if(event=="screen995" && video && capable){
                    val v=sdp.toLongOrNull()?:return@post
                    screenState997(v)
                }
                if(event=="end") end(false)
                if(event=="ice" && sdp.length<3000)runCatching {
                    val obj=JSONObject(sdp)
                    val value=obj.getString("value")
                    if(!isRelay(value) && value.startsWith("candidate:") && !value.contains("\n") && !value.contains("\r")){
                        val c=IceCandidate(obj.getString("mid"),obj.getInt("index"),value)
                        if(ready)connection?.addIceCandidate(c) else if(pendingIce.size<48)pendingIce.add(c)
                    }
                }
                if(event=="answer" && remote==null && connection!=null && sdp.startsWith("v=0")) {
                    silence()
                    capable=video && body.optBoolean("share995")
                    fastPeer=capable && body.optBoolean("pipe997");soundCap999=fastPeer && body.optBoolean("sound999")
                    remote=sdp
                    connection?.setRemoteDescription(observer(token){remoteReady()},SessionDescription(SessionDescription.Type.ANSWER,sdp))
                }
            }
        }
    }
    private fun timeout(token:String) {
        main.postDelayed({ if(id==token && started==0L){
            appContext?.let{android.widget.Toast.makeText(it,if(remote==null)"Нет ответа. Собеседник должен принять запрос." else "Истекло время установки соединения",android.widget.Toast.LENGTH_LONG).show()}
            end()
        } },75000L)
    }
    fun dial(contact:String,name:String,withVideo:Boolean=false,dataOnly:Boolean=false) {
        if(stage=="Соединено" && direct && !dataOnly)end()
        if(stage.isNotEmpty())return
        incoming=false;direct=dataOnly;peer=contact;label=name;video=!dataOnly;voice115=!withVideo && !dataOnly;withCamera999=withVideo;remoteCamera115=withVideo;remote=null;id=UUID.randomUUID().toString()
        stage="Начать звонок?"
    }
    private fun observer(token:String,after:()->Unit={}):SdpObserver=object:SdpObserver {
        override fun onCreateSuccess(s:SessionDescription) { main.post {
            if(id==token) connection?.setLocalDescription(observer(token),s)
        } }
        override fun onSetSuccess() { main.post { if(id==token) after() } }
        override fun onCreateFailure(reason:String) { main.post { if(id==token) end() } }
        override fun onSetFailure(reason:String) { main.post { if(id==token) end() } }
    }
    fun connect(context:Context) {
        if(stage !in setOf("Входящий звонок","Начать звонок?") || !MessageAlerts.resumed)return
        val token=id
        silence()
        appContext=context.applicationContext
        stage="Соединяем • прямой маршрут"
        if(room999==null)timeout(token)
        runCatching {
            val app=context.applicationContext
            val engine=factory ?: run {
                PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(app).createInitializationOptions())
                val root=EglBase.create()
                egl=root
                PeerConnectionFactory.builder()
                    .setVideoEncoderFactory(DefaultVideoEncoderFactory(root.eglBaseContext,true,true))
                    .setVideoDecoderFactory(DefaultVideoDecoderFactory(root.eglBaseContext))
                    .createPeerConnectionFactory().also { factory=it }
            }
            val servers=listOf("stun:stun.cloudflare.com:3478","stun:stun.l.google.com:19302").map{PeerConnection.IceServer.builder(it).createIceServer()}
            val config=PeerConnection.RTCConfiguration(servers)
            config.audioJitterBufferFastAccelerate=true
            config.audioJitterBufferMaxPackets=80
            config.sdpSemantics=PeerConnection.SdpSemantics.UNIFIED_PLAN
            config.continualGatheringPolicy=PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            val listener=object:PeerConnection.Observer {
                override fun onSignalingChange(state:PeerConnection.SignalingState) {}
                override fun onIceConnectionChange(state:PeerConnection.IceConnectionState) {}
                override fun onIceConnectionReceivingChange(value:Boolean) {}
                override fun onIceCandidate(candidate:IceCandidate) {
                    main.post{
                        if(token==id && localSent)signal("ice",JSONObject().put("mid",candidate.sdpMid?:"0").put("index",candidate.sdpMLineIndex).put("value",candidate.sdp).toString())
                    }
                }
                override fun onIceCandidatesRemoved(candidates:Array<out IceCandidate>) {}
                override fun onAddStream(stream:MediaStream) {}
                override fun onRemoveStream(stream:MediaStream) {}
                override fun onRenegotiationNeeded() {}
                // Bind receiver tracks in remoteReady after setRemoteDescription succeeds.
                override fun onAddTrack(receiver:RtpReceiver,streams:Array<out MediaStream>){}
                override fun onDataChannel(channel:DataChannel) {}
                override fun onIceGatheringChange(state:PeerConnection.IceGatheringState) {
                    if(state==PeerConnection.IceGatheringState.COMPLETE) main.post { publish(token) }
                }
                override fun onConnectionChange(state:PeerConnection.PeerConnectionState) { main.post {
                    if(id==token) when(state) {
                        PeerConnection.PeerConnectionState.CONNECTED -> {
                            silence()
                            if(video && fastPeer)pipe=videoPipe
                            if(started==0L){
                                started=android.os.SystemClock.elapsedRealtime()
                                if(!direct){
                                    connection?.setAudioPlayout(true)
                                    connection?.setAudioRecording(true)
                                    track?.setEnabled(!muted)
                                    cameraTrack?.setEnabled(cameraOn)
                                    monitor(token)
                                }
                            }
                            if(!direct){
                                connection?.setAudioPlayout(true)
                                connection?.setAudioRecording(true)
                                track?.setEnabled(!muted)
                                manager?.let{ if(!routed999 && !sco117 && !it.isBluetoothScoOn && !it.isWiredHeadsetOn)it.isSpeakerphoneOn=loud }
                            }
                            if(video && started>0L && focus==1 && stage!="Восстанавливаем связь…")choose(0)
                            stage="Соединено"
                        }
                        PeerConnection.PeerConnectionState.DISCONNECTED -> if(started>0L){
                            stage="Восстанавливаем связь…"
                            val attempt=++loss251
                            main.postDelayed({if(id==token && loss251==attempt && stage=="Восстанавливаем связь…")end()},18000L)
                        }
                        PeerConnection.PeerConnectionState.FAILED -> {
                            android.widget.Toast.makeText(app,"Прямое соединение недоступно. Попробуйте другую сеть или общий Wi-Fi.",android.widget.Toast.LENGTH_LONG).show()
                            end()
                        }
                        else -> Unit
                    }
                } }
            }
            val pc=if(room999==null)checkNotNull(engine.createPeerConnection(config,listener)) else null
            connection=pc
            if(direct) {
                val options=DataChannel.Init().apply { negotiated=true;this.id=0;ordered=true }
                pipe=DirectPipe(peer,checkNotNull(pc?.createDataChannel("scp-v1",options)))
            } else {
            manager=app.getSystemService(android.media.AudioManager::class.java)
            audioFocus998=android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .build()
            audioFocus998?.let{manager?.requestAudioFocus(it)}
            manager?.let { oldMode=it.mode;oldSpeaker=it.isSpeakerphoneOn;it.mode=android.media.AudioManager.MODE_IN_COMMUNICATION }
            if(!routed999 && !sco117 && video && !voice115 && manager?.isBluetoothScoOn!=true && manager?.isWiredHeadsetOn!=true){
                manager?.isSpeakerphoneOn=true;loud=true
            }
            val constraints=MediaConstraints().apply{
                for(option in listOf("googEchoCancellation","googNoiseSuppression","googAutoGainControl"))
                    optional.add(MediaConstraints.KeyValuePair(option,if(option=="googNoiseSuppression")
                        (RelaySession.current()?.let{MessageAlerts.prefs(app,it.uid).getBoolean("noise106",true)}?:true).toString() else "true"))
            }
            val audio=engine.createAudioSource(constraints)
            source=audio
            val mic=engine.createAudioTrack("scp-mic",audio)
            track=mic
            pc?.addTrack(mic,listOf("scp"))
            if(video) {
                choose(1)
                val src=engine.createVideoSource(false)
                cameraSource=src
                val vt=engine.createVideoTrack("scp-camera",src)
                cameraTrack=vt
                cameraSender997=pc?.addTrack(vt,listOf("scp"))
                vt.setEnabled(withCamera999)
                if(withCamera999){
                    startCamera115(app,src)
                }
                if(!incoming || capable){
                    val screen=engine.createVideoSource(true)
                    screenSource=screen
                    val extra=engine.createVideoTrack("scp-screen",screen)
                    screenTrack=extra
                    extra.setEnabled(false)
                    screenSender996=pc?.addTrack(extra,listOf("scp-screen"))
                }
                if(pc!=null && (!incoming || soundCap999)){
                    sound999=runCatching{SoundLink999(pc){watching && soundCap999}}.getOrNull()
                }
                if(pc!=null && (!incoming || fastPeer)){
                    val opt=DataChannel.Init().apply{negotiated=true;this.id=2;ordered=true}
                    videoPipe=pc.createDataChannel("scp-call-997",opt)?.let{ dc->
                        DirectPipe(peer,dc){n->main.post{if(token==id && fastPeer){
                            if(n>=SaveScreen.BASE)SaveScreen.accept(n-SaveScreen.BASE) else if(n>=WatchTogether.BASE)WatchTogether.receive?.invoke(n-WatchTogether.BASE) else if(n<Ink993.BASE)screenState997(n)
                            else {
                                val raw=n-Ink993.BASE
                                val i=1-(raw/10000000000000001L).toInt()
                                if(if(i==0)watching else sharing)Ink993.accept(i,raw%10000000000000001L)
                            }
                        }}}
                    }
                }
            }
            app.startForegroundService(android.content.Intent(app,CallService995::class.java).putExtra("token",token))
            }
            if(pc==null){
                stage="Соединено";started=android.os.SystemClock.elapsedRealtime()
                requireNotNull(room999).start(engine,listOfNotNull(track,cameraTrack,screenTrack))
                return
            }
            if(video && codec993!="Auto")runCatching{
                val kind=MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO
                val codecs=engine.getRtpSenderCapabilities(kind).codecs
                if(codecs.any{it.name.equals(codec993,true)}){
                    val sorted=codecs.sortedBy{if(it.name.equals(codec993,true))0 else 1}
                    pc.transceivers.filter{it.mediaType==kind}.forEach{it.setCodecPreferences(sorted)}
                }
            }
            val offer=remote
            if(offer==null) pc.createOffer(observer(token),MediaConstraints())
            else pc.setRemoteDescription(observer(token) { remoteReady();pc.createAnswer(observer(token),MediaConstraints()) },
                SessionDescription(SessionDescription.Type.OFFER,offer))
            main.postDelayed({ publish(token) },2200L)
        }.onFailure {
            android.widget.Toast.makeText(context,"Не удалось начать звонок",android.widget.Toast.LENGTH_LONG).show()
            end()
        }
    }
    private fun publish(token:String) {
        if(token!=id || localSent)return
        val sdp=connection?.localDescription ?: return
        localSent=true
        if(!direct && sdp.type==SessionDescription.Type.OFFER)runCatching {
            tone=android.media.ToneGenerator(android.media.AudioManager.STREAM_VOICE_CALL,45)
            tone?.startTone(android.media.ToneGenerator.TONE_SUP_RINGTONE,55000)
        }
        signal(if(sdp.type==SessionDescription.Type.OFFER)"offer" else "answer",sdp.description)
        if(stage!="Соединено" && sdp.type==SessionDescription.Type.OFFER)stage="Вызов…"
    }
    fun mute() { if(deaf115 && muted)silence115(false);muted=!muted;track?.setEnabled(!muted);notify115() }
    fun speaker() {
        val audio=manager?:return
        if(routed999 && android.os.Build.VERSION.SDK_INT>=31){audio.clearCommunicationDevice();routed999=false}
        runCatching{audio.isSpeakerphoneOn=!loud;loud=audio.isSpeakerphoneOn}
    }
    fun end(notify:Boolean=true) {
        SaveScreen.stop()
        silence()
        if(room999==null && !direct && id.isNotEmpty() && (incoming || localSent)) {
            val duration=if(started==0L)null else (android.os.SystemClock.elapsedRealtime()-started)/1000
            appContext?.let { history(it,peer,id,incoming,video && !voice115,duration,System.currentTimeMillis()) }
        }
        if(media998){
            if(video)stopShare()
            appContext?.let{it.stopService(android.content.Intent(it,CallService995::class.java))}
        }
        reception="";started=0L;incoming=false;appContext=null
        if(notify && id.isNotEmpty() && (remote!=null || localSent))signal("end")
        room999?.close();room999=null
        sound999?.close();sound999=null;soundCap999=false
        quality996=quality996.copy(sound=false)
        Ink993.reset(0);Ink993.reset(1);sentBytes993=0;previousTime999=0;previousBytes999=0;network999="";talking999=false
        remoteVoice999=null;volume999=1f;withCamera999=true;deaf115=false;remoteMuted115=false;remoteCamera115=true;voice115=false;reaction115=""
        pendingIce.clear();ready=false
        id="";stage="";localSent=false;remote=null;muted=false;loud=false
        sinks.keys.toList().forEach{release(it)}
        capable=false;watching=false;remoteScreen=null;requesting=false;seq=0;receivedSeq=0
        minimized=false;choose(1)
        incomingVideo=null;receivedSize998=""
        runCatching { capture?.stopCapture() }
        capture?.dispose();capture=null
        cameraOn=false;video=false
        val currentPipe=pipe
        pipe=null
        if(currentPipe!==videoPipe)currentPipe?.dispose()
        videoPipe?.dispose();videoPipe=null;fastPeer=false;direct=false
        cameraSender997=null
        connection?.dispose();connection=null
        screenSender996=null
        screenTrack?.dispose();screenTrack=null
        screenSource?.dispose();screenSource=null
        cameraTrack?.dispose();cameraTrack=null
        cameraSource?.dispose();cameraSource=null
        textures?.dispose();textures=null
        track?.dispose();track=null
        source?.dispose();source=null
        if(sco117)runCatching{manager?.stopBluetoothSco();manager?.isBluetoothScoOn=false}
        sco117=false
        if(routed999 && android.os.Build.VERSION.SDK_INT>=31)runCatching{manager?.clearCommunicationDevice()}
        routed999=false
        audioFocus998?.let{manager?.abandonAudioFocusRequest(it)}
        audioFocus998=null
        manager?.let { it.isSpeakerphoneOn=oldSpeaker;it.mode=oldMode };manager=null
    }
    fun stopMedia() { if(connection!=null && direct) end() }
    fun logout() { end(false);queue.clear() }
}

@Composable
internal fun CallWindow(context:Context,store:LocalStore,session:RelaySession,profiles:Map<String,PublicProfile>) {
    var requested by remember { mutableStateOf("") }
    var approved by remember { mutableStateOf("") }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if(requested.isNotEmpty() && requested==LiveCall.token995){
            if(grants[android.Manifest.permission.RECORD_AUDIO]==true && (!LiveCall.video || !LiveCall.withCamera999 || grants[android.Manifest.permission.CAMERA]==true))approved=requested else LiveCall.end()
        }
        requested=""
    }
    LaunchedEffect(approved){
        if(approved.isNotEmpty()){
            // Android can deliver the permission result before ON_RESUME.
            while(approved==LiveCall.token995 && !MessageAlerts.resumed)delay(50)
            if(approved==LiveCall.token995)LiveCall.connect(context)
            approved=""
        }
    }
    if(LiveCall.stage.isEmpty() || LiveCall.minimized)return
    if(LiveCall.direct && LiveCall.stage=="Соединено")return
    val asking=LiveCall.stage=="Входящий звонок" || LiveCall.stage=="Начать звонок?"
    if(!LiveCall.direct && !asking){Panel995(context,store,session,profiles);return}
    AlertDialog(onDismissRequest={if(!asking && !LiveCall.direct)LiveCall.minimized=true},title={Text((if(LiveCall.direct)"P2P • @" else "@")+LiveCall.label)},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text(tr(if(LiveCall.direct)"Без камеры и микрофона" else if(LiveCall.video && !LiveCall.voice115) "Видеозвонок" else "Голосовой звонок")+" • "+tr(LiveCall.stage))
            if(LiveCall.reception.isNotEmpty())Text(LiveCall.reception)
            if(!asking && !LiveCall.direct)AudioPanel999()
            if(asking && LiveCall.video && !LiveCall.voice115 && LiveCall.room999==null){
                Text(tr("Предпочтительный кодек"))
                Row(Modifier.horizontalScroll(rememberScrollState())){
                    listOf("Auto","H264","VP9","AV1").forEach{v->
                        FilterChip(selected=LiveCall.codec993==v,onClick={LiveCall.codec993=v},label={Text(if(v=="Auto")tr("Авто") else v)})
                    }
                }
            }
            if(asking && LiveCall.video){
                Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                    Checkbox(LiveCall.withCamera999,{LiveCall.withCamera999=it})
                    Text(tr("Камера"))
                }
                if(LiveCall.room999!=null)Text(tr("В комнату могут входить доверенные участники группы. Они услышат вас и увидят включённые камеру и демонстрацию."))
            }
            if(!asking && !LiveCall.direct)TextButton(onClick={LiveCall.minimized=true}){Text(tr("Свернуть в меню"))}
            if(asking) Text(tr("Собеседник, Google и Cloudflare могут видеть ваш IP при прямом соединении WebRTC.")+" "+tr(if(LiveCall.video)"При сворачивании камера и микрофон могут оставаться включёнными." else if(LiveCall.direct)"Соединение завершится при выходе из приложения." else "При сворачивании микрофон может оставаться включённым."))
            else if(!LiveCall.direct) Row {
                TextButton(onClick={LiveCall.mute()}) { Text(if(LiveCall.muted)"Вкл. микр." else "Выкл. микр.") }
                TextButton(onClick={LiveCall.speaker()}) { Text(if(LiveCall.loud)"Телефон" else "Динамик") }
            }
        }
    },confirmButton={if(asking) Button(onClick={if(LiveCall.direct) LiveCall.connect(context) else {requested=LiveCall.token995;permission.launch(if(LiveCall.video && LiveCall.withCamera999) arrayOf(android.Manifest.permission.RECORD_AUDIO,android.Manifest.permission.CAMERA) else arrayOf(android.Manifest.permission.RECORD_AUDIO))}}){Text(tr(if(LiveCall.direct || LiveCall.room999!=null)"Подключиться" else if(LiveCall.stage=="Входящий звонок")"Ответить" else "Позвонить"))}},
    dismissButton={TextButton(onClick={LiveCall.end()}) {Text(tr(if(asking)"Отмена" else "Завершить"))}})
}
