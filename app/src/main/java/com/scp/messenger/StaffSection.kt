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
        People(uid,response.optInt("users"),revision,select)
        listOf("online" to "В сети","blocked" to "Заблокированы","pending" to "Пакеты в очереди","packets" to ("Доставлено пакетов "+period(response.optLong("packetStart")))).forEach { (k,v)->
            OutlinedCard(Modifier.fillMaxWidth()){ Text(v+"   /   "+response.optInt(k),Modifier.padding(14.dp)) }
        }
        if(index==1){
            Text("Топ отправителей "+period(response.optLong("topStart")))
            response.optJSONArray("top")?.let{ a-> for(i in 0 until a.length()){
                val t=a.getJSONObject(i)
                Text("@"+t.optString("username")+"  •  "+t.optInt("n"))
            }}
        }
        if(actor=="sysadmin")ResetStats(uid){revision++}
        return
    }
    if(op=="audit")Text("Последние 40 действий персонала • время устройства")
    val rows=response.optJSONArray("items") ?: return
    if(rows.length()==0)Text("Записей пока нет")
    for(i in 0 until rows.length()){
        val row=rows.getJSONObject(i)
        val name=row.optString("username")
        OutlinedCard(Modifier.fillMaxWidth()){
            Column(Modifier.padding(12.dp)){
                if(row.has("stamp"))TerminalCode(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(row.getLong("stamp"))))
                if(op=="audit"){
                    val byName=row.optString("actor","удалён")
                    val toName=row.optString("target","удалён")
                    Text(auditLabel(row.optString("change")))
                    Text("@"+byName+if(toName==byName)"" else " → @"+toName)
                }
                else {
                    TextButton(onClick={select(name)}){Text("@"+name)}
                    if(op=="roster" && row.optString("badge").isNotBlank())RolePlate(row.optString("role"),row.optString("badge"))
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

private val metricNames=mapOf("packets" to "Доставленные пакеты", "top" to "Рейтинг отправителей", "people" to "Пакеты по пользователям")
internal fun auditLabel(code:String):String {
    val arg=code.substringAfter(":","")
    return when(val op=code.substringBefore(":")){
        "pin"->"Выдана плашка • "+arg
        "unpin"->"Снята плашка"
        "newbadge"->"Создана должность • "+arg
        "dropbadge"->"Удалена должность • "+arg
        "assign"->"Назначена должность • "+arg
        "alert"->"Объявление для всех"
        "admin","moderator","helper","user"->"Назначена роль "+mapOf("admin" to "администратора","moderator" to "модератора","helper" to "помощника","user" to "пользователя")[op]+" · L"+arg
        "reset"->"Сброс статистики · "+(metricNames[arg]?:"все счётчики")
        "ban"->if(arg=="-1")"Бессрочная блокировка" else "Блокировка на $arg мин."
        "block"->if(arg.isEmpty())"Бессрочная блокировка" else "Блокировка на $arg ч."
        "unblock"->"Снятие блокировки"
        "erase"->"Удаление аккаунта"
        "wipe"->"Глобальная очистка переписки"
        "close"->"Закрытие обращения"
        else->code
    }
}
private fun period(stamp:Long)=if(stamp>System.currentTimeMillis()-604800000L)"с "+java.text.DateFormat.getDateTimeInstance().format(java.util.Date(stamp)) else "за 7 дней"

@Composable internal fun People(uid:String,total:Int?,revision:Int,select:(String)->Unit){
    var expanded by remember{mutableStateOf(false)}
    var chosen by remember(revision){mutableStateOf("")}
    var users by remember(revision){mutableStateOf(listOf<JSONObject>())}
    var more by remember(revision){mutableStateOf(true)}
    var page by remember(revision){mutableIntStateOf(0)}
    var error by remember{mutableStateOf("")}
    var info by remember(chosen,revision){mutableStateOf<JSONObject?>(null)}
    OutlinedButton(onClick={expanded=!expanded},modifier=Modifier.fillMaxWidth()){
        Text("Пользователи"+(total?.let{"   /   $it"}?:""),Modifier.weight(1f))
        Text(if(expanded)"▲" else "▼")
    }
    if(!expanded)return
    LaunchedEffect(page,revision){
        error=""
        runCatching{withContext(Dispatchers.IO){personnel(uid,null,"people:$page")}}.onSuccess{
            val a=it.getJSONArray("items")
            users=users.take(page)+List(a.length()){i->a.getJSONObject(i)}
            more=it.optBoolean("more")
        }.onFailure{error=it.message.orEmpty()}
    }
    LaunchedEffect(chosen,revision){
        if(chosen!="") {
            error=""
            runCatching{withContext(Dispatchers.IO){personnel(uid,chosen,"metrics")}}.onSuccess{info=it}.onFailure{error=it.message.orEmpty()}
        }
    }
    if(error!="")Text(error)
    if(users.isEmpty() && error=="")Text(if(more)"Загрузка…" else "Реестр пуст")
    users.forEach {user->
        val fp=user.getString("fingerprint")
        val active=chosen==fp
        OutlinedCard(Modifier.fillMaxWidth()){
            TextButton(onClick={chosen=if(active)"" else fp},modifier=Modifier.fillMaxWidth()){
                Text("@"+user.getString("username"),Modifier.weight(1f));Text(if(active)"−" else "+")
            }
            if(active)Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                val row=info
                if(row==null)Text(if(error=="")"Получение статистики…" else error)
                else {
                    if(row.optString("badge").isNotBlank())RolePlate(row.optString("role"),row.optString("badge"))
                    Text(row.getString("role").uppercase()+"  •  Допуск L"+row.optInt("clearance"))
                    Text(if(row.optInt("blocked")==1)banLabel(row.optLong("until")) else if(row.optInt("online")==1)"В сети" else "Вне сети")
                    Text("Пакеты "+period(row.optLong("since")))
                    Text("Отправлено  /  "+row.optInt("sent")+"   Получено  /  "+row.optInt("received"))
                    Text("В очереди  •  исходящие "+row.optInt("outgoing")+"  /  входящие "+row.optInt("incoming"))
                    Text("Каналы  /  "+row.optInt("channels")+"   Подписки  /  "+row.optInt("subscriptions"))
                    Button(onClick={select(row.getString("username"))}){Text("Меню действий")}
                }
            }
        }
    }
    if(more && users.size>page)TextButton(onClick={page=users.size}){Text("Показать ещё")}
}

@Composable private fun ResetStats(uid:String,done:()->Unit){
    var mode by remember{mutableStateOf("")}
    var choice by remember{mutableStateOf("packets")}
    var busy by remember{mutableStateOf(false)}
    var result by remember{mutableStateOf("")}
    val scope=rememberCoroutineScope()
    OutlinedButton(enabled=!busy,onClick={mode="all"}){Text("Обнулить всю статистику")}
    OutlinedButton(enabled=!busy,onClick={mode="one"}){Text("Обнулить выборочно")}
    if(result!="")Text(result)
    if(mode!="")AlertDialog(onDismissRequest={mode=""},title={Text(if(mode=="all")"Обнулить все счётчики?" else "Выберите счётчик")},text={
        Column {
            if(mode=="one")metricNames.forEach{(k,v)->TextButton(onClick={choice=k}){Text((if(choice==k)"●  " else "○  ")+v)}}
            Text("Отсчёт пакетов начнётся заново. Пользователи, статусы, блокировки, очередь и аудит сохранятся.")
        }
    },confirmButton={Button(onClick={
        val key=if(mode=="all")"all" else choice
        mode="";busy=true;result=""
        scope.launch{
            runCatching{withContext(Dispatchers.IO){personnel(uid,null,"reset:"+key)}}.onSuccess{result="Статистика обнулена";done()}.onFailure{result=it.message.orEmpty()}
            busy=false
        }
    }){Text("Обнулить")}},dismissButton={TextButton(onClick={mode=""}){Text("Отмена")}})
}
