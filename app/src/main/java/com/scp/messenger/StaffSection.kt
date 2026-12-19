package com.scp.messenger

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.json.JSONObject
import java.util.Base64

private fun packet(op:String,text:String)=op+":"+Base64.getUrlEncoder().withoutPadding().encodeToString(text.trim().toByteArray())

@Composable internal fun RequestDesk(uid:String){
    var kind by remember{mutableStateOf("")}
    Row {TextButton(onClick={kind="report"}){Text("Жалоба")};TextButton(onClick={kind="o5"}){Text("Запрос O5")}}
    if(kind!="")AlertDialog(onDismissRequest={kind=""},title={Text(if(kind=="report")"Жалоба" else "Запрос Совету O5")},
        text={Column{DispatchForm(uid,kind)}},confirmButton={TextButton(onClick={kind=""}){Text("Закрыть")}})
}

@Composable private fun DispatchForm(uid:String,op:String){
    var body by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    val broadcast=op=="alert"
    Text(if(broadcast)"Все пользователи при подключении за следующие 24 часа увидят последнее объявление." else "Укажите @ник и причину. Администрация увидит ваше имя и текст. Хранение до 30 дней.")
    OutlinedTextField(body,{body=it.take(200).filterNot { c->c.isISOControl() }},enabled=!busy,label={Text("Текст · "+body.length+"/200")})
    Button(enabled=!busy && body.isNotBlank(),onClick={confirm=true}){Text(if(broadcast)"Отправить всем" else "Отправить")}
    Text(status)
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text(if(broadcast)"Опубликовать для всех?" else "Отправить администрации?")},text={Text(body)},confirmButton={
        Button(onClick={
            confirm=false;busy=true
            scope.launch {
                runCatching {withContext(Dispatchers.IO){personnel(uid,null,packet(op,body))}}
                    .onSuccess{body="";status="Отправлено"}.onFailure{status=it.message.orEmpty()}
                busy=false
            }
        }){Text("Подтвердить")}
    },dismissButton={TextButton(onClick={confirm=false}){Text("Отмена")}})
}

@Composable internal fun StaffSection(uid:String,index:Int,actor:String,select:(String)->Unit){
    val context=LocalContext.current.applicationContext
    var data by remember{mutableStateOf<JSONObject?>(null)}
    var error by remember{mutableStateOf("")}
    var revision by remember{mutableIntStateOf(0)}
    var close by remember{mutableStateOf("")}
    val scope=rememberCoroutineScope()
    if(index==9){ DispatchForm(uid,"alert");return }
    if(index==5){
        val prefs=remember(uid){context.getSharedPreferences("scp_presence_"+uid,Context.MODE_PRIVATE)}
        var ghost by remember{mutableStateOf(prefs.getBoolean("ghost",false))}
        Text("Режим «Призрак»")
        Switch(ghost,{ghost=it;prefs.edit().putBoolean("ghost",it).apply();RelaySession.current()?.wake?.trySend(Unit)})
        ArchiveControls(uid,actor=="sysadmin")
        Text("Скрывает присутствие, набор текста и новые отметки прочтения на этом телефоне. Статус сети исчезнет в течение 45 секунд.")
        return
    }
    if(index==6){
        var list by remember{mutableStateOf<List<String>>(emptyList())}
        LaunchedEffect(uid){
            val session=RelaySession.current()?.takeIf {it.uid==uid} ?: return@LaunchedEffect
            list=withContext(Dispatchers.IO){runCatching{LocalStore(context,session.dbKey).use { store ->
                store.rooms().map { it.title+"  •  "+it.members.size+" чел." }
            }}.getOrDefault(emptyList())}
        }
        ChannelButton(uid,Modifier.fillMaxWidth(),true)
        Text("Группы на этом устройстве · "+list.size)
        list.forEach {Text(it);HorizontalDivider()}
        return
    }
    val op=when(index){2->"audit";3->"reports";4->"council";8->"roster";else->"stats"}
    LaunchedEffect(revision){
        error=""
        runCatching {withContext(Dispatchers.IO){personnel(uid,null,op)}}.onSuccess{data=it}.onFailure{error=it.message.orEmpty()}
    }
    if(index==0){
        RolePlate(actor)
        Text("Сетевой реестр • SCP Messenger")
        OutlinedButton(onClick={select("")}){Text("Управление пользователями")}
    }
    TextButton(onClick={revision++}){Text("Обновить")}
    if(error.isNotEmpty())Text(error)
    val response=data ?: return
    if(op=="stats"){
        listOf("users" to "Пользователи","online" to "В сети","blocked" to "Заблокированы","pending" to "Пакеты в очереди","packets" to "Доставлено пакетов за 7 дней").forEach { (k,v)->
            OutlinedCard(Modifier.fillMaxWidth()){ Text(v+"   /   "+response.optInt(k),Modifier.padding(14.dp)) }
        }
        if(index==1){
            Text("Топ отправителей по пакетам")
            response.optJSONArray("top")?.let{ a-> for(i in 0 until a.length()){
                val t=a.getJSONObject(i)
                Text("@"+t.optString("username")+"  •  "+t.optInt("n"))
            }}
        }
        return
    }
    val rows=response.optJSONArray("items") ?: return
    if(rows.length()==0)Text("Записей пока нет")
    for(i in 0 until rows.length()){
        val row=rows.getJSONObject(i)
        val name=row.optString("username")
        OutlinedCard(Modifier.fillMaxWidth()){
            Column(Modifier.padding(12.dp)){
                if(row.has("stamp"))TerminalCode(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(row.getLong("stamp"))))
                if(op=="audit")Text("@"+row.optString("actor")+" → @"+row.optString("target")+" • "+row.optString("change"))
                else {
                    TextButton(onClick={select(name)}){Text("@"+name)}
                    if(op=="roster")Text(row.optString("role").uppercase()+" • L"+row.optInt("level"))
                    else {
                        Text(row.optString("detail"))
                        TextButton(onClick={close=row.getString("id")}){Text("Закрыть обращение")}
                    }
                }
            }
        }
    }
    if(close!="")AlertDialog(onDismissRequest={close=""},title={Text("Закрыть и удалить обращение?")},confirmButton={
        TextButton(onClick={val key=close;close="";scope.launch {
            runCatching{withContext(Dispatchers.IO){personnel(uid,null,"close:"+key)}}
                .onSuccess{revision++}.onFailure{error=it.message.orEmpty()}
        }}){Text("Подтвердить")}
    },dismissButton={TextButton(onClick={close=""}){Text("Отмена")}})
}
