package com.scp.messenger

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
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
    private var capture:CameraVideoCapturer?=null
    private var textures:SurfaceTextureHelper?=null
    private var cameraSource:VideoSource?=null
    private var cameraTrack:VideoTrack?=null
    private var renderer:SurfaceViewRenderer?=null
    private var incomingVideo:VideoTrack?=null
    @Volatile var pipe:DirectPipe?=null
        private set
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
    fun local(context:Context):SurfaceViewRenderer {
        val view=SurfaceViewRenderer(context)
        view.init(requireNotNull(egl).eglBaseContext,null)
        view.setMirror(true)
        view.setZOrderMediaOverlay(true)
        cameraTrack?.addSink(view)
        preview=view
        return view
    }
    fun render(context:Context):SurfaceViewRenderer {
        val surface=SurfaceViewRenderer(context)
        surface.init(requireNotNull(egl).eglBaseContext,null)
        surface.setEnableHardwareScaler(true)
        renderer=surface
        incomingVideo?.addSink(surface)
        return surface
    }
    fun detachVideo() {
        preview?.let { cameraTrack?.removeSink(it);it.release() }
        preview=null
        renderer?.let { surface ->
            incomingVideo?.removeSink(surface)
            surface.release()
        }
        renderer=null
    }
    fun flip() { capture?.switchCamera(null) }
    fun toggleCamera() {
        cameraOn=!cameraOn
        cameraTrack?.setEnabled(cameraOn)
        if(cameraOn) capture?.startCapture(640,480,24) else capture?.stopCapture()
    }
    private var connection:PeerConnection?=null
    private var source:AudioSource?=null
    private var track:AudioTrack?=null
    private var localSent=false
    private var remote:String?=null
    private var id=""
    private var ready=false
    private var relayAvailable=false
    private val pendingIce=mutableListOf<IceCandidate>()
    private fun remoteReady(){
        ready=true
        pendingIce.forEach{connection?.addIceCandidate(it)}
        pendingIce.clear()
    }
    private fun iceServers(uid:String,target:String):List<PeerConnection.IceServer>{
        val servers=mutableListOf<PeerConnection.IceServer>()
        for(url in listOf("stun:stun.cloudflare.com:3478","stun:stun.l.google.com:19302"))
            servers.add(PeerConnection.IceServer.builder(url).createIceServer())
        runCatching{
            val list=personnel(uid,target,"rtcconfig").getJSONArray("iceServers")
            for(i in 0 until list.length()){
                val row=list.getJSONObject(i)
                val urls=row.optJSONArray("urls") ?: org.json.JSONArray().put(row.optString("urls"))
                for(j in 0 until urls.length()){
                    val url=urls.getString(j)
                    if((url.startsWith("turn:turn.cloudflare.com:")||url.startsWith("turns:turn.cloudflare.com:")) && !url.contains(":53?"))
                        servers.add(PeerConnection.IceServer.builder(url).setUsername(row.getString("username")).setPassword(row.getString("credential")).createIceServer())
                }
            }
        }
        return servers
    }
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
        queue.add(CallPacket(peer,JSONObject().put("kind","rtc").put("event",event)
            .put("direct",direct).put("video",video).put("call",id).put("time",System.currentTimeMillis()).put("sdp",sdp)))
        RelaySession.current()?.wake?.trySend(Unit)
    }
    fun receive(context:Context,uid:String,sender:String,body:JSONObject) {
        val token=UUID.fromString(body.getString("call")).toString()
        val event=body.getString("event")
        val sdp=body.optString("sdp")
        val stamp=body.getLong("time")
        if(sdp.length>50000 || stamp>System.currentTimeMillis()+60000L)return
        if(System.currentTimeMillis()-stamp>60000L){
            if(event=="offer" && !body.optBoolean("direct") && RelaySession.current()?.uid==uid)
                history(context.applicationContext,sender,token,true,body.optBoolean("video"),null,stamp)
            return
        }
        main.post {
            if(RelaySession.current()?.uid!=uid)return@post
            if(event=="offer" && stage.isEmpty() && sdp.startsWith("v=0")) {
                val name=TrustedPeers(context,uid).list().find{it.id==sender}?.username ?: return@post
                direct=body.optBoolean("direct")
                if(direct && (body.optBoolean("video") || !sdp.contains("m=application"))) { direct=false;return@post }
                peer=sender;label=name;id=token;remote=sdp;video=body.optBoolean("video");stage="Входящий звонок"
                incoming=true;appContext=context.applicationContext
                sound(context,uid)
                if (!MessageAlerts.resumed) MessageAlerts.post(context,uid,sender,call=true)
                timeout(token)
            } else if (token==id && peer==sender) {
                if(event=="end") end(false)
                if(event=="ice" && sdp.length<3000)runCatching {
                    val obj=JSONObject(sdp)
                    val value=obj.getString("value")
                    if(value.startsWith("candidate:") && !value.contains("\n") && !value.contains("\r")){
                        val c=IceCandidate(obj.getString("mid"),obj.getInt("index"),value)
                        if(ready)connection?.addIceCandidate(c) else if(pendingIce.size<48)pendingIce.add(c)
                    }
                }
                if(event=="answer" && remote==null && connection!=null && sdp.startsWith("v=0")) {
                    silence()
                    remote=sdp
                    connection?.setRemoteDescription(observer(token){remoteReady()},SessionDescription(SessionDescription.Type.ANSWER,sdp))
                }
            }
        }
    }
    private fun timeout(token:String) {
        main.postDelayed({ if(id==token && stage!="Соединено"){
            appContext?.let{android.widget.Toast.makeText(it,if(remote==null)"Нет ответа. Собеседник должен принять запрос." else "Истекло время установки соединения",android.widget.Toast.LENGTH_LONG).show()}
            end()
        } },75000L)
    }
    fun dial(contact:String,name:String,withVideo:Boolean=false,dataOnly:Boolean=false) {
        if(stage.isNotEmpty())return
        incoming=false;direct=dataOnly;peer=contact;label=name;video=withVideo;remote=null;id=UUID.randomUUID().toString()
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
        stage="Проверяем маршруты…"
        val target=peer
        val uid=RelaySession.current()?.uid ?: return end()
        val app=context.applicationContext
        var opened=false
        fun begin(servers:List<PeerConnection.IceServer>){
            if(token!=id || opened)return
            opened=true
            if(!MessageAlerts.resumed){end();return}
            relayAvailable=servers.size>2
            startRtc(app,token,servers)
        }
        writer.launch {
            val servers=iceServers(uid,target)
            main.post{begin(servers)}
        }
        main.postDelayed({if(!opened && token==id)begin(listOf("stun:stun.cloudflare.com:3478","stun:stun.l.google.com:19302").map{PeerConnection.IceServer.builder(it).createIceServer()})},5000L)
    }
    private fun startRtc(context:Context,token:String,servers:List<PeerConnection.IceServer>){
        stage=if(relayAvailable)"Соединяем • TURN доступен" else "Соединяем • прямой маршрут"
        timeout(token)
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
            val config=PeerConnection.RTCConfiguration(servers)
            config.sdpSemantics=PeerConnection.SdpSemantics.UNIFIED_PLAN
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
                override fun onTrack(transceiver:RtpTransceiver) {
                    val remoteTrack=transceiver.receiver.track() as? VideoTrack ?: return
                    main.post {
                        if (id==token && video) {
                            renderer?.let { incomingVideo?.removeSink(it) }
                            incomingVideo=remoteTrack
                            renderer?.let { remoteTrack.addSink(it) }
                        }
                    }
                }
                override fun onDataChannel(channel:DataChannel) {}
                override fun onIceGatheringChange(state:PeerConnection.IceGatheringState) {
                    if(state==PeerConnection.IceGatheringState.COMPLETE) main.post { publish(token) }
                }
                override fun onConnectionChange(state:PeerConnection.PeerConnectionState) { main.post {
                    if(id==token) when(state) {
                        PeerConnection.PeerConnectionState.CONNECTED -> {
                            silence()
                            if(started==0L)started=android.os.SystemClock.elapsedRealtime()
                            stage="Соединено"
                        }
                        PeerConnection.PeerConnectionState.FAILED -> {
                            android.widget.Toast.makeText(app,if(relayAvailable)"Недоступны прямой маршрут и TURN" else "Прямой маршрут недоступен. Проверьте TURN на сервере.",android.widget.Toast.LENGTH_LONG).show()
                            end()
                        }
                        else -> Unit
                    }
                } }
            }
            val pc=checkNotNull(engine.createPeerConnection(config,listener))
            connection=pc
            if(direct) {
                val options=DataChannel.Init().apply { negotiated=true;this.id=0;ordered=true }
                pipe=DirectPipe(peer,checkNotNull(pc.createDataChannel("scp-v1",options)))
            } else {
            manager=app.getSystemService(android.media.AudioManager::class.java)
            manager?.let { oldMode=it.mode;oldSpeaker=it.isSpeakerphoneOn;it.mode=android.media.AudioManager.MODE_IN_COMMUNICATION }
            val audio=engine.createAudioSource(MediaConstraints())
            source=audio
            val mic=engine.createAudioTrack("scp-mic",audio)
            track=mic
            pc.addTrack(mic,listOf("scp"))
            if(video) {
                val cameras:CameraEnumerator=if(Camera2Enumerator.isSupported(app)) Camera2Enumerator(app) else Camera1Enumerator(true)
                val chosen=cameras.deviceNames.firstOrNull { cameras.isFrontFacing(it) } ?: cameras.deviceNames.first()
                val cap=checkNotNull(cameras.createCapturer(chosen,null))
                capture=cap
                val helper=checkNotNull(SurfaceTextureHelper.create("SCP-Camera",requireNotNull(egl).eglBaseContext))
                textures=helper
                val src=engine.createVideoSource(false)
                cameraSource=src
                cap.initialize(helper,app,src.capturerObserver)
                val vt=engine.createVideoTrack("scp-camera",src)
                cameraTrack=vt
                pc.addTrack(vt,listOf("scp"))
                cap.startCapture(640,480,24)
                cameraOn=true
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
    fun mute() { muted=!muted;track?.setEnabled(!muted) }
    fun speaker() { loud=!loud;manager?.isSpeakerphoneOn=loud }
    fun end(notify:Boolean=true) {
        silence()
        if(!direct && id.isNotEmpty() && (incoming || localSent)) {
            val duration=if(started==0L)null else (android.os.SystemClock.elapsedRealtime()-started)/1000
            appContext?.let { history(it,peer,id,incoming,video,duration,System.currentTimeMillis()) }
        }
        started=0L;incoming=false;appContext=null
        if(notify && id.isNotEmpty() && (remote!=null || localSent))signal("end")
        pendingIce.clear();ready=false;relayAvailable=false
        id="";stage="";localSent=false;remote=null;muted=false;loud=false
        detachVideo()
        incomingVideo=null
        runCatching { capture?.stopCapture() }
        capture?.dispose();capture=null
        cameraOn=false;video=false
        pipe?.dispose();pipe=null;direct=false
        connection?.dispose();connection=null
        cameraTrack?.dispose();cameraTrack=null
        cameraSource?.dispose();cameraSource=null
        textures?.dispose();textures=null
        track?.dispose();track=null
        source?.dispose();source=null
        manager?.let { it.isSpeakerphoneOn=oldSpeaker;it.mode=oldMode };manager=null
    }
    fun stopMedia() { if(connection!=null) end() }
    fun logout() { end(false);queue.clear() }
}

@Composable
internal fun CallWindow(context:Context) {
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if(grants[android.Manifest.permission.RECORD_AUDIO]==true && (!LiveCall.video || grants[android.Manifest.permission.CAMERA]==true))LiveCall.connect(context) else LiveCall.end()
    }
    if(LiveCall.stage.isEmpty())return
    if(LiveCall.direct && LiveCall.stage=="Соединено")return
    val asking=LiveCall.stage=="Входящий звонок" || LiveCall.stage=="Начать звонок?"
    AlertDialog(onDismissRequest={},title={Text((if(LiveCall.direct)"P2P • @" else "@")+LiveCall.label)},text={
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text((if(LiveCall.direct)"Без камеры и микрофона • " else if(LiveCall.video) "Видеозвонок • " else "Аудиозвонок • ")+LiveCall.stage)
            if (LiveCall.video && !asking && LiveCall.stage!="Проверяем маршруты…") {
                Box(Modifier.fillMaxWidth().height(210.dp)) {
                    androidx.compose.ui.viewinterop.AndroidView(factory={LiveCall.render(it)},modifier=Modifier.fillMaxSize())
                    androidx.compose.ui.viewinterop.AndroidView(factory={LiveCall.local(it)},modifier=Modifier.align(androidx.compose.ui.Alignment.TopEnd).size(if(LiveCall.stage=="Соединено")84.dp else 200.dp))
                }
                DisposableEffect(Unit) { onDispose { LiveCall.detachVideo() } }
                Row {
                    TextButton(onClick={LiveCall.toggleCamera()}) { Text(if(LiveCall.cameraOn)"Выкл. камеру" else "Вкл. камеру") }
                    TextButton(enabled=LiveCall.cameraOn,onClick={LiveCall.flip()}) { Text("Сменить") }
                }
            }
            if(asking) Text("WebRTC • при необходимости через TURN. Собеседник, Google и Cloudflare могут видеть ваш IP. Связь завершится при сворачивании. При сбое сообщения пойдут через сервер.")
            else if(!LiveCall.direct) Row {
                TextButton(onClick={LiveCall.mute()}) { Text(if(LiveCall.muted)"Вкл. микр." else "Выкл. микр.") }
                TextButton(onClick={LiveCall.speaker()}) { Text(if(LiveCall.loud)"Телефон" else "Динамик") }
            }
        }
    },confirmButton={if(asking) Button(onClick={if(LiveCall.direct) LiveCall.connect(context) else permission.launch(if(LiveCall.video) arrayOf(android.Manifest.permission.RECORD_AUDIO,android.Manifest.permission.CAMERA) else arrayOf(android.Manifest.permission.RECORD_AUDIO))}){Text(if(LiveCall.direct)"Подключиться" else if(LiveCall.stage=="Входящий звонок")"Ответить" else "Позвонить")}},
    dismissButton={TextButton(onClick={LiveCall.end()}) {Text(if(asking)"Отмена" else "Завершить")}})
}
