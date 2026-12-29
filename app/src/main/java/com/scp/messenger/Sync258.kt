package com.scp.messenger

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import org.json.JSONObject
import org.json.JSONArray
import java.util.UUID

internal object Sync258{
    @Volatile var route=""
    val incoming=java.util.concurrent.ArrayBlockingQueue<JSONObject>(4)
    val outgoing=java.util.concurrent.ArrayBlockingQueue<CallPacket>(4)
    fun close(){route="";incoming.clear();outgoing.clear()}
    fun receive(uid:String,sender:String,b:JSONObject){
        if(route==uid+"/"+sender && b.optLong("time") in (System.currentTimeMillis()-90000)..(System.currentTimeMillis()+15000))
            incoming.offer(b)
    }
    fun next(uid:String):CallPacket?{
        val p=outgoing.poll()?:return null
        return p.takeIf{route==uid+"/"+it.peer && System.currentTimeMillis()-it.payload.optLong("time")<60000}
    }
    fun packet(peer:String,type:String,nonce:String,items:JSONArray=JSONArray()){
        outgoing.offer(CallPacket(peer,JSONObject().put("kind","rtc").put("event","sync258").put("type",type)
            .put("nonce",nonce).put("items",items).put("time",System.currentTimeMillis())))
        RelaySession.current()?.wake?.trySend(Unit)
    }
}
@Composable internal fun SyncPanel258(uid:String,store:LocalStore){
    DesktopPanel112(uid)
    val ctx=LocalContext.current
    if(pinSet(ctx,uid,"d-local-favorites")){
        Text(tr("Избранное защищено PIN. Синхронизация отключена."))
        return
    }
    var show by remember(uid){mutableStateOf(false)}
    TextButton(onClick={show=!show}){Text(tr("Синхронизация устройств"))}
    if(!show)return
    val contacts=remember(uid){TrustedPeers(ctx,uid).list()}
    var selected by remember{mutableStateOf<TrustedPeer?>(null)}
    val device=selected
    if(device==null){
        Text(tr("На каждом телефоне выберите контакт второго телефона. Используйте только свои аккаунты."))
        contacts.forEach{p->TextButton(onClick={selected=p}){Text("@"+p.username+"  ·  "+p.id.take(12))}}
        return
    }
    val peer=device.id
    var connected by remember{mutableStateOf("")}
    var sent by remember{mutableStateOf(false)}
    var received by remember{mutableIntStateOf(-1)}
    var confirm by remember{mutableStateOf(false)}
    var status by remember{mutableStateOf("Ожидание второго телефона…")}
    val nonce=remember{UUID.randomUUID().toString()}
    DisposableEffect(uid,peer){
        Sync258.route=uid+"/"+peer
        onDispose{Sync258.close()}
    }
    LaunchedEffect(peer){
        var next=0L
        while(isActive){
            val now=System.currentTimeMillis()
            if(now>=next && received<0){Sync258.packet(peer,"hello",nonce);next=now+12000}
            val p=Sync258.incoming.poll()
            if(p!=null)when(p.optString("type")){
                "hello"->{
                    val remote=p.optString("nonce")
                    if(remote.length==36 && remote!=connected){
                        connected=remote
                        sent=false
                        Sync258.packet(peer,"hello",nonce)
                    }
                }
                "notes"->if(p.optString("nonce")==nonce){
                    val list=p.optJSONArray("items")?:JSONArray()
                    runCatching{withContext(Dispatchers.IO){
                        require(list.length()<=50)
                        val db=store.writableDatabase
                        db.beginTransaction()
                        try{
                            var n=0
                            for(i in 0 until list.length()){
                                val entry=list.getJSONObject(i)
                                val id=UUID.fromString(entry.getString("id")).toString()
                                val text=entry.getString("text")
                                require(text.isNotBlank())
                                if(store.insert(LocalMessage(id,"local-favorites",text,true,entry.getLong("time"),"saved")))n++
                            }
                            db.setTransactionSuccessful()
                            n
                        }finally{db.endTransaction()}
                    }}.onSuccess{received=it;Sync258.packet(peer,"ok",nonce)}.onFailure{status="Ошибка импорта"}
                }
                "ok"->if(p.optString("nonce")==connected)status="Второй телефон подтвердил получение"
            }
            delay(300)
        }
    }
    Text("Приём из @"+device.username+" включён, пока раздел открыт. Новые записи добавляются в Избранное. Удаления и изменения не переносятся.")
    if(received>=0)Text("Получено новых записей · $received")
    if(connected.isEmpty() || sent)Text(status)
    Button(enabled=connected.isNotEmpty(),onClick={confirm=true}){Text(tr("Передать Избранное"))}
    TextButton(onClick={selected=null}){Text(tr("Отключить"))}
    val scope=rememberCoroutineScope()
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text("Передать @"+device.username+"?")},
        text={Text(tr("На этот аккаунт отправятся последние 50 текстовых записей Избранного в пределах 64 КиБ. Убедитесь, что это ваш второй телефон."))},
        dismissButton={TextButton(onClick={confirm=false}){Text(tr("Отмена"))}},
        confirmButton={TextButton(onClick={
            confirm=false
            val remote=connected
            scope.launch{
                runCatching{withContext(Dispatchers.IO){
                    val list=JSONArray()
                    var size=0
                    for(m in store.history("local-favorites").asReversed().filter{it.kind=="text"}.take(50)){
                        val item=JSONObject().put("id",m.id).put("time",m.createdAt).put("text",m.body)
                        size+=item.toString().toByteArray().size
                        if(size>65536)break
                        list.put(item)
                    }
                    list
                }}.onSuccess{
                    if(remote==connected && Sync258.route==uid+"/"+peer){
                        Sync258.packet(peer,"notes",remote,it)
                        sent=true;status="Отправлено в очередь · "+it.length()
                    }
                }.onFailure{sent=true;status="Ошибка чтения"}
            }
        }){Text(tr("Передать"))}})
}

internal const val continuous114=253402214400000L
private fun queue114(p:android.content.SharedPreferences,peer:String,packet:JSONObject){
    p.edit().putString("send114"+packet.getString("event")+peer,packet.toString()).apply()
    RelaySession.current()?.wake?.trySend(Unit)
}
@Composable private fun DesktopPanel112(uid:String){
    val ctx=LocalContext.current
    val prefs=access(ctx,uid)
    val scope=rememberCoroutineScope()
    var open by remember(uid){mutableStateOf(false)}
    var bound by remember(uid){mutableStateOf(prefs.getString("desktop112","").orEmpty())}
    var name by remember(uid){mutableStateOf("")}
    var code by remember(uid){mutableStateOf("")}
    var busy by remember(uid){mutableStateOf(false)}
    var error by remember(uid){mutableStateOf(false)}
    TextButton(onClick={open=!open}){Text("SCP Desktop")}
    if(!open)return
    val contacts=TrustedPeers(ctx,uid).list()
    var rev by remember{mutableStateOf(0)}
    key(rev){
        contacts.forEach{friend->
            val other=prefs.getString("pending113"+friend.id,"").orEmpty()
            val until=prefs.getLong("expires113"+friend.id,0L)
            if(other.isNotEmpty() && until>System.currentTimeMillis() && !pinSet(ctx,uid,"d-"+friend.id)){
                val accepted=prefs.getString("allow113"+friend.id,"")==other
                Text("@"+friend.username+" · PC "+other.take(16))
                if(until==continuous114)Text(tr("До отзыва доступа"))
                TextButton(onClick={
                    prefs.edit().putString("allow113"+friend.id,if(accepted)"" else other).apply()
                    queue114(prefs,friend.id,JSONObject().put("kind","rtc").put("event","approved113").put("pc",other).put("until",until).put("grant",prefs.getLong("version113"+friend.id,0L)).put("stop",accepted).put("time",System.currentTimeMillis()))
                    rev++
                }){Text(tr(if(accepted)"Отключить копирование" else if(until==continuous114)"Разрешить копирование новых сообщений на ПК друга до отзыва" else "Разрешить копирование новых сообщений на ПК друга до конца сеанса"))}
            }
        }
    }
    Text(tr("Только свой ПК! Он получит историю без PIN и сможет писать и звонить от вашего имени. Отключение не стирает копию на ПК."))
    if(bound.isNotEmpty()){
        Text("@"+prefs.getString("desktopName112","")+" · "+bound.take(16))
        var list by remember{mutableStateOf(false)}
        var admin by remember(bound){mutableStateOf(prefs.getLong("deskAdmin114",0L)>System.currentTimeMillis())}
        LaunchedEffect(admin,bound){
            if(admin){
                delay((prefs.getLong("deskAdmin114",0L)-System.currentTimeMillis()).coerceAtLeast(0L))
                admin=false
            }
        }
        TextButton(onClick={
            admin=!admin
            prefs.edit().putLong("deskAdmin114",if(admin)System.currentTimeMillis()+600000L else 0L).apply()
        }){Text(tr(if(admin)"Закрыть управление с ПК" else "Разрешить управление пользователями с ПК на 10 минут"))}
        TextButton(onClick={list=!list}){Text(tr("Автономный доступ до отзыва"))}
        if(list)contacts.filter{it.id!=bound && !pinSet(ctx,uid,"d-"+it.id)}.forEach{friend->
            val active=prefs.getLong("invite113"+friend.id,0L)>System.currentTimeMillis()
            TextButton(onClick={
                val stamp=System.currentTimeMillis()
                prefs.edit().putLong("invite113"+friend.id,if(active)0L else continuous114).putLong("stamp114"+friend.id,stamp).remove("ok114"+friend.id).apply()
                queue114(prefs,friend.id,JSONObject().put("kind","rtc").put("event","device113").put("pc",if(active)"" else bound).put("continuous",true).put("time",stamp))
                list=false
            }){Text((if(active)tr("Отозвать") else "→")+" @"+friend.username)}
        }
        TextButton(onClick={
            contacts.filter{prefs.getLong("invite113"+it.id,0L)>System.currentTimeMillis()}.forEach{
                queue114(prefs,it.id,JSONObject().put("kind","rtc").put("event","device113").put("pc","").put("time",System.currentTimeMillis()))
                prefs.edit().remove("invite113"+it.id).remove("ok114"+it.id).apply()
            }
            prefs.edit().remove("deskAdmin114").remove("desktop112").remove("desktopName112").apply();bound="";code=""}){Text(tr("Отключить ПК"))}
    }else{
        OutlinedTextField(name,{name=it.trim()},enabled=!busy,label={Text("@ Desktop")},singleLine=true)
        OutlinedTextField(code,{code=it.trim().lowercase()},enabled=!busy,label={Text(tr("Отпечаток ПК (16 знаков)"))},singleLine=true)
        if(error)Text(tr("Проверьте имя и отпечаток ПК"))
        Button(enabled=!busy && name.isNotEmpty() && code.matches(Regex("[a-f0-9]{16}")),onClick={
            busy=true
            val n=name.removePrefix("@")
            val c=code
            scope.launch{
                val e=withContext(Dispatchers.IO){runCatching{DirectoryClient().lookup(n)}.getOrNull()}
                error=runCatching{
                    val entry=requireNotNull(e)
                    require(entry.fingerprint.take(16)==c && entry.fingerprint!=PeerIdentity(uid).fingerprint)
                    TrustedPeers(ctx,uid).approveIdentity(TrustedPeer(entry.fingerprint,entry.username))
                    prefs.edit().putString("desktop112",entry.fingerprint).putString("desktopName112",entry.username).apply()
                    bound=entry.fingerprint
                }.isFailure
                busy=false
            }
        }){Text(tr("Разрешить доступ ПК"))}
    }
}
