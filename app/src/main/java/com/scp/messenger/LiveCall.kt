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
import java.util.concurrent.ConcurrentLinkedQueue

internal data class CallPacket(val peer:String,val payload:JSONObject)
internal object LiveCall {
    private val main=Handler(Looper.getMainLooper())
    private val queue=ConcurrentLinkedQueue<CallPacket>()
    private var factory:PeerConnectionFactory?=null
    private var connection:PeerConnection?=null
    private var source:AudioSource?=null
    private var track:AudioTrack?=null
    private var localSent=false
    private var remote:String?=null
    private var id=""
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
            .put("call",id).put("time",System.currentTimeMillis()).put("sdp",sdp)))
        RelaySession.current()?.wake?.trySend(Unit)
    }
    fun receive(context:Context,uid:String,sender:String,body:JSONObject) {
        val token=UUID.fromString(body.getString("call")).toString()
        val event=body.getString("event")
        val sdp=body.optString("sdp")
        if (sdp.length>50000 || kotlin.math.abs(System.currentTimeMillis()-body.getLong("time"))>60000L) return
        main.post {
            if(RelaySession.current()?.uid!=uid)return@post
            if(event=="offer" && stage.isEmpty() && sdp.startsWith("v=0")) {
                val name=TrustedPeers(context,uid).list().find{it.id==sender}?.username ?: return@post
                peer=sender;label=name;id=token;remote=sdp;stage="Входящий звонок"
                if (!MessageAlerts.resumed) MessageAlerts.post(context,uid,sender,call=true)
                timeout(token)
            } else if (token==id && peer==sender) {
                if(event=="end") end(false)
                if(event=="answer" && remote==null && connection!=null && sdp.startsWith("v=0")) {
                    remote=sdp
                    connection?.setRemoteDescription(observer(token),SessionDescription(SessionDescription.Type.ANSWER,sdp))
                }
            }
        }
    }
    private fun timeout(token:String) {
        main.postDelayed({ if(id==token && stage!="Соединено") end() },55000L)
    }
    fun dial(contact:String,name:String) {
        if(stage.isNotEmpty())return
        peer=contact;label=name;remote=null;id=UUID.randomUUID().toString()
        stage="Начать звонок?"
    }
    private fun observer(token:String,after:()->Unit={})=object:SdpObserver {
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
        stage="Соединяем…"
        timeout(token)
        runCatching {
            val app=context.applicationContext
            val engine=factory ?: run {
                PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(app).createInitializationOptions())
                PeerConnectionFactory.builder().createPeerConnectionFactory().also { factory=it }
            }
            val config=PeerConnection.RTCConfiguration(listOf(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()))
            config.sdpSemantics=PeerConnection.SdpSemantics.UNIFIED_PLAN
            val listener=object:PeerConnection.Observer {
                override fun onSignalingChange(state:PeerConnection.SignalingState) {}
                override fun onIceConnectionChange(state:PeerConnection.IceConnectionState) {}
                override fun onIceConnectionReceivingChange(value:Boolean) {}
                override fun onIceCandidate(candidate:IceCandidate) {}
                override fun onIceCandidatesRemoved(candidates:Array<out IceCandidate>) {}
                override fun onAddStream(stream:MediaStream) {}
                override fun onRemoveStream(stream:MediaStream) {}
                override fun onRenegotiationNeeded() {}
                override fun onDataChannel(channel:DataChannel) {}
                override fun onIceGatheringChange(state:PeerConnection.IceGatheringState) {
                    if(state==PeerConnection.IceGatheringState.COMPLETE) main.post { publish(token) }
                }
                override fun onConnectionChange(state:PeerConnection.PeerConnectionState) { main.post {
                    if(id==token) when(state) {
                        PeerConnection.PeerConnectionState.CONNECTED -> stage="Соединено"
                        PeerConnection.PeerConnectionState.FAILED -> {
                            android.widget.Toast.makeText(app,"Не удалось соединиться напрямую",android.widget.Toast.LENGTH_LONG).show()
                            end()
                        }
                        else -> Unit
                    }
                } }
            }
            val pc=checkNotNull(engine.createPeerConnection(config,listener))
            connection=pc
            manager=app.getSystemService(android.media.AudioManager::class.java)
            manager?.let { oldMode=it.mode;oldSpeaker=it.isSpeakerphoneOn;it.mode=android.media.AudioManager.MODE_IN_COMMUNICATION }
            val audio=engine.createAudioSource(MediaConstraints())
            source=audio
            val mic=engine.createAudioTrack("scp-mic",audio)
            track=mic
            pc.addTrack(mic,listOf("scp"))
            val offer=remote
            if(offer==null) pc.createOffer(observer(token),MediaConstraints())
            else pc.setRemoteDescription(observer(token) { pc.createAnswer(observer(token),MediaConstraints()) },
                SessionDescription(SessionDescription.Type.OFFER,offer))
            main.postDelayed({ publish(token) },6000L)
        }.onFailure {
            android.widget.Toast.makeText(context,"Не удалось начать звонок",android.widget.Toast.LENGTH_LONG).show()
            end()
        }
    }
    private fun publish(token:String) {
        if(token!=id || localSent)return
        val sdp=connection?.localDescription ?: return
        localSent=true
        signal(if(sdp.type==SessionDescription.Type.OFFER)"offer" else "answer",sdp.description)
        if(stage!="Соединено" && sdp.type==SessionDescription.Type.OFFER)stage="Вызов…"
    }
    fun mute() { muted=!muted;track?.setEnabled(!muted) }
    fun speaker() { loud=!loud;manager?.isSpeakerphoneOn=loud }
    fun end(notify:Boolean=true) {
        if(notify && id.isNotEmpty() && (remote!=null || localSent))signal("end")
        id="";stage="";localSent=false;remote=null;muted=false;loud=false
        connection?.dispose();connection=null
        track?.dispose();track=null
        source?.dispose();source=null
        manager?.let { it.isSpeakerphoneOn=oldSpeaker;it.mode=oldMode };manager=null
    }
    fun stopMedia() { if(connection!=null) end() }
    fun logout() { end(false);queue.clear() }
}

@Composable
internal fun CallWindow(context:Context) {
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if(granted)LiveCall.connect(context) else LiveCall.end()
    }
    if(LiveCall.stage.isEmpty())return
    val asking=LiveCall.stage=="Входящий звонок" || LiveCall.stage=="Начать звонок?"
    AlertDialog(onDismissRequest={},title={Text("@"+LiveCall.label)},text={
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(LiveCall.stage)
            if(asking) Text("Прямое соединение через WebRTC. Собеседник и STUN-сервер Google могут видеть ваш IP. Звонок завершится при сворачивании.")
            else Row {
                TextButton(onClick={LiveCall.mute()}) { Text(if(LiveCall.muted)"Вкл. микр." else "Выкл. микр.") }
                TextButton(onClick={LiveCall.speaker()}) { Text(if(LiveCall.loud)"Телефон" else "Динамик") }
            }
        }
    },confirmButton={if(asking) Button(onClick={permission.launch(android.Manifest.permission.RECORD_AUDIO)}){Text(if(LiveCall.stage=="Входящий звонок")"Ответить" else "Позвонить")}},
    dismissButton={TextButton(onClick={LiveCall.end()}) {Text(if(asking)"Отмена" else "Завершить")}})
}
