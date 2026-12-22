package com.scp.messenger

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.util.Base64
import java.util.UUID

internal object Radio257{
    @Volatile var active:String?=null
    private val queue=java.util.concurrent.ArrayBlockingQueue<CallPacket>(48)
    val inbox=java.util.concurrent.ArrayBlockingQueue<Pair<String,JSONObject>>(24)
    fun close(){active=null;queue.clear();inbox.clear()}
    fun receive(uid:String,sender:String,b:JSONObject){
        if(active!=uid+"/"+b.optString("room"))return
        if(b.optLong("time") !in (System.currentTimeMillis()-25000)..(System.currentTimeMillis()+10000))return
        if(b.optString("audio").length<=48000)inbox.offer(sender to b)
    }
    fun next(uid:String):CallPacket?{
        while(true){
            val p=queue.poll()?:return null
            if(active==uid+"/"+p.payload.optString("room") && System.currentTimeMillis()-p.payload.optLong("time")<18000)return p
        }
    }
    fun send(uid:String,room:String,targets:Collection<String>,type:String,audio:String=""){
        if(active!=uid+"/"+room)return
        val b=JSONObject().put("kind","rtc").put("event","radio257").put("room",room)
            .put("time",System.currentTimeMillis()).put("seq",UUID.randomUUID().toString()).put("type",type).put("audio",audio)
        targets.forEach{queue.offer(CallPacket(it,b))}
        RelaySession.current()?.wake?.trySend(Unit)
    }
}

@Composable internal fun RadioRoom257(uid:String,g:Room,me:String,peers:Map<String,TrustedPeer>){
    val ctx=LocalContext.current
    var joined by remember(uid,g.id){mutableStateOf(false)}
    if(me !in g.members || LiveCall.stage.isNotEmpty()){LaunchedEffect(Unit){joined=false};return}
    if(!joined){
        TextButton(onClick={joined=true}){Text("◉  SCP Radio · войти в эфир")}
        return
    }
    val rec=remember{VoiceRecorder(ctx)}
    val player=remember{VoicePlayer()}
    var recording by remember{mutableStateOf(false)}
    var remaining by remember{mutableIntStateOf(5)}
    var info by remember{mutableStateOf("Ожидание участников")}
    val live=remember{mutableStateMapOf<String,Long>()}
    val members=g.members.filter{it!=me && it in peers}
    val owner=ctx as? LifecycleOwner
    DisposableEffect(uid,g.id){
        Radio257.active=uid+"/"+g.id
        val obs=LifecycleEventObserver{_,e->if(e==Lifecycle.Event.ON_STOP){joined=false;rec.cancel();player.stop();Radio257.close()}}
        owner?.lifecycle?.addObserver(obs)
        onDispose{owner?.lifecycle?.removeObserver(obs);rec.cancel();player.stop();Radio257.close()}
    }
    val allowed=g.denied242(me,"",true)==null && me !in g.rules.muted
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){ok->
        info=if(ok)"Микрофон доступен. Нажмите «Говорить»." else "Микрофон отключён"
    }
    fun finish(){
        if(!recording)return
        recording=false
        runCatching{
            val file=rec.finish()
            val audio=try{require(file.length() in 1L..36000L);Base64.getEncoder().encodeToString(file.readBytes())}finally{file.delete()}
            val sendTo=live.keys.filter{it in members}
            require(allowed && sendTo.isNotEmpty())
            Radio257.send(uid,g.id,sendTo,"talk",audio)
        }.onSuccess{info="Передача в очереди"}.onFailure{info="Не удалось передать запись"}
    }
    LaunchedEffect(recording,allowed){
        if(recording){
            if(!allowed){rec.cancel();recording=false;return@LaunchedEffect}
            for(i in 5 downTo 1){remaining=i;delay(1000)}
            finish()
        }
    }
    LaunchedEffect(g,members){
        var next=0L
        val clips=ArrayDeque<Pair<String,ByteArray>>()
        var playing=false
        val seen=linkedSetOf<String>()
        player.stop()
        while(isActive){
            val now=System.currentTimeMillis()
            if(now>=next){
                Radio257.send(uid,g.id,members,"here")
                next=now+18000
            }
            live.keys.toList().filter{it !in members || now-(live[it]?:0L)>42000}.forEach{live.remove(it)}
            val packet=Radio257.inbox.poll()
            if(packet!=null){
                val (sender,b)=packet
                if(sender in members && seen.add(b.optString("seq"))){
                    if(seen.size>100)seen.remove(seen.first())
                    val fresh=sender !in live
                    live[sender]=now
                    if(fresh && b.optString("type")=="here")Radio257.send(uid,g.id,listOf(sender),"ack")
                    if(b.optString("type")=="talk" && sender !in g.rules.muted && g.denied242(sender,"",true)==null && clips.size<6){
                        runCatching{clips.addLast(sender to Base64.getDecoder().decode(b.getString("audio")))}
                    }
                }
            }
            if(!playing && !recording && clips.isNotEmpty()){
                val (sender,data)=clips.removeFirst()
                playing=true
                info="В эфире @"+peers[sender]?.username
                runCatching{player.play(data){playing=false;info="Приём"}}.onFailure{playing=false}
            }
            delay(180)
        }
    }
    Column{
        Text("SCP RADIO  /  "+(live.size+1)+"  ·  "+info)
        Text(live.keys.joinToString(" "){ "@"+peers[it]?.username }.ifBlank{"Нужны контакты в этой же комнате"})
        Row{
            Button(enabled=allowed && (recording || live.isNotEmpty()),onClick={
                if(recording)finish()
                else if(ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
                    permission.launch(android.Manifest.permission.RECORD_AUDIO)
                else runCatching{rec.start();recording=true}.onFailure{info="Микрофон занят"}
            }){Text(if(recording)"Передать · $remaining" else "Говорить · 5 с")}
            TextButton(onClick={joined=false}){Text("Выйти")}
        }
    }
}
