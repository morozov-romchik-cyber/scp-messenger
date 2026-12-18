package com.scp.messenger

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.*
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

/** Membership is immutable. A different roster is a different conversation. */
internal data class Room(val title:String,val seed:String,val members:List<String>) {
    init {
        require(title.length in 1..48 && title.none { it.isISOControl() })
        require(UUID.fromString(seed).toString()==seed)
        require(members.size in 3..16 && members==members.distinct().sorted())
        require(members.all { it.matches(Regex("[a-f0-9]{64}")) })
    }
    val id="room-"+MessageDigest.getInstance("SHA-256").digest(
        ("room-v1\n"+seed+"\n"+title+"\n"+members.joinToString(",")).toByteArray()
    ).joinToString("") { "%02x".format(it.toInt() and 255) }
    fun encode()=JSONObject().put("title",title).put("seed",seed).put("members",members.joinToString(","))
    companion object {
        fun parse(json:JSONObject)=Room(json.getString("title"),json.getString("seed"),json.getString("members").split(","))
    }
}

@Composable
internal fun GroupChats(store:LocalStore,session:RelaySession,contacts:List<TrustedPeer>,revision:Int) {
    var open by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    var room by remember { mutableStateOf<Room?>(null) }
    var draft by remember { mutableStateOf("") }
    var rooms by remember { mutableStateOf(emptyList<Room>()) }
    var rows by remember { mutableStateOf(emptyList<LocalMessage>()) }
    var me by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf("") }
    var refresh by remember { mutableStateOf(0) }
    val scope=rememberCoroutineScope()
    val context=LocalContext.current
    LaunchedEffect(session) { me=withContext(Dispatchers.IO){PeerIdentity(session.uid).fingerprint} }
    LaunchedEffect(revision,room,refresh,open) {
        val current=room
        val data=withContext(Dispatchers.IO) { runCatching { store.rooms() to (current?.let { store.history(it.id) } ?: emptyList()) } }
        data.onSuccess { rooms=it.first;rows=it.second }.onFailure { failure="Не удалось прочитать группы" }
    }
    val fromNotification=MessageAlerts.groupTap.value
    LaunchedEffect(fromNotification,rooms) {
        rooms.firstOrNull { it.id==fromNotification }?.let {
            MessageAlerts.groupTap.value=null;room=it;creating=false;open=true
        }
    }
    OutlinedButton(onClick={open=true},modifier=Modifier.fillMaxWidth()) { Text("Группы  •  "+rooms.size) }
    if(!open)return
    val current=room
    fun back() {
        if(current!=null) { room=null;draft="";rows=emptyList() }
        else if(creating) creating=false else open=false
        failure=""
    }
    Dialog(onDismissRequest={back()},properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(modifier=Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    TextButton(onClick={back()}) { Text("Назад") }
                    Text(current?.title ?: if(creating)"Новая группа" else "Группы",Modifier.weight(1f).padding(10.dp),fontWeight=FontWeight.Bold)
                }
                if(failure.isNotEmpty()) Text(failure,color=MaterialTheme.colorScheme.error)
                if(current==null && !creating) {
                    Button(onClick={chosen=emptySet();title="";creating=true}) { Text("Создать группу") }
                    LazyColumn { items(rooms,key={it.id}) { g ->
                        OutlinedButton(onClick={rows=emptyList();room=g},modifier=Modifier.fillMaxWidth()) { Text(g.title+" • "+g.members.size) }
                    } }
                } else if(current==null) {
                    OutlinedTextField(title,{title=it.take(48)},label={Text("Название")},singleLine=true)
                    Text("Выбери от 2 до 15 контактов. Участники должны добавить друг друга. Состав фиксированный.")
                    LazyColumn(Modifier.weight(1f)) { items(contacts.filter {it.id!=me},key={it.id}) { p ->
                        FilterChip(selected=p.id in chosen,onClick={ chosen=if(p.id in chosen) chosen-p.id else if(chosen.size<15) chosen+p.id else chosen },label={Text("@"+p.username)})
                    } }
                    Button(enabled=me.isNotEmpty() && title.isNotBlank() && chosen.size>=2,onClick={
                        room=Room(title.trim(),UUID.randomUUID().toString(),(chosen+me).sorted())
                        creating=false
                    }) { Text("Перейти к первому сообщению") }
                } else {
                    val names=contacts.associate { it.id to it.username }
                    val missing=current.members.any { it!=me && it !in names }
                    Text(current.members.joinToString(" • ") { if(it==me) "Вы" else names[it]?.let { n->"@"+n } ?: "Нет контакта" })
                    val prefs=remember { MessageAlerts.prefs(context,session.uid) }
                    var silent by remember(current.id) { mutableStateOf(prefs.getBoolean(current.id,false)) }
                    DisposableEffect(current.id) {
                        MessageAlerts.openGroup=current.id
                        context.getSystemService(android.app.NotificationManager::class.java)?.cancel(current.id,1)
                        onDispose { MessageAlerts.openGroup=null }
                    }
                    TextButton(onClick={silent=!silent;prefs.edit().putBoolean(current.id,silent).apply()}) { Text(if(silent)"Включить уведомления" else "Отключить уведомления") }
                    val scroll=rememberLazyListState()
                    LaunchedEffect(rows.size) { if(rows.isNotEmpty()) scroll.scrollToItem(rows.lastIndex) }
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=scroll,verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        items(rows,key={it.id}) { row ->
                            val line=JSONObject(row.body)
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp)) {
                                    Text(if(row.outgoing)"Вы" else "@"+(names[line.optString("sender")] ?: "Контакт"),fontWeight=FontWeight.Bold)
                                    Text(line.getString("text"))
                                }
                            }
                        }
                    }
                    if(missing) Text("Для отправки нужны все участники в контактах.")
                    OutlinedTextField(draft,{if(it.toByteArray().size<=8192)draft=it},label={Text("Сообщение группе")},modifier=Modifier.fillMaxWidth(),maxLines=4)
                    Button(enabled=!busy && !missing && draft.isNotBlank(),onClick={
                        val text=draft
                        busy=true
                        scope.launch {
                            val result=withContext(Dispatchers.IO) { runCatching { store.sendGroup(current,me,text) } }
                            result.onSuccess { if(draft==text) draft="";refresh++;session.wake.trySend(Unit) }
                                .onFailure { failure="Не удалось сохранить сообщение" }
                            busy=false
                        }
                    }) { Text("Отправить") }
                }
            }
        }
    }
}
