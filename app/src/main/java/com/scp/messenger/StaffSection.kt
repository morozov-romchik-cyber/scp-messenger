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
    Row {TextButton(onClick={kind="report"}){Text(tr("Жалоба"))};TextButton(onClick={kind="o5"}){Text(tr("Запрос O5"))}}
    if(kind!="")AlertDialog(onDismissRequest={kind=""},title={Text(if(kind=="report")"Жалоба" else tr("Запрос Совету O5"))},
        text={Column{DispatchForm(uid,kind)}},confirmButton={TextButton(onClick={kind=""}){Text(tr("Закрыть"))}})
}

@Composable internal fun DispatchForm(uid:String,op:String,target:String?=null,initial:String="",quote:String=""){
    var body by remember { mutableStateOf(initial) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    val broadcast=op=="alert"
    Text(if(target!=null)tr("Укажите причину. Администрация увидит ваше имя и текст жалобы. Хранение до 30 дней.") else if(broadcast)tr("Все пользователи при подключении за следующие 24 часа увидят последнее объявление.") else tr("Укажите @ник и причину. Администрация увидит ваше имя и текст. Хранение до 30 дней."))
    if(op=="report" && quote.isNotBlank()){
        val excerpt=" «"+quote.filterNot{it.isISOControl()}.take(96)+"»"
        TextButton(enabled=!busy && body.length+excerpt.length<=200 && !body.contains(excerpt),
            onClick={body+=excerpt}){Text(tr("Добавить цитату сообщения"))}
    }
    OutlinedTextField(body,{body=it.take(200).filterNot { c->c.isISOControl() }},enabled=!busy,label={Text(tr("Текст")+" · "+body.length+"/200")})
    Button(enabled=!busy && body.isNotBlank(),onClick={confirm=true}){Text(if(broadcast)tr("Отправить всем") else tr("Отправить"))}
    Text(status)
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text(if(broadcast)tr("Опубликовать для всех?") else tr("Отправить администрации?"))},text={Text(body)},confirmButton={
        Button(onClick={
            confirm=false;busy=true
            scope.launch {
                runCatching {withContext(Dispatchers.IO){personnel(uid,target,packet(op,body))}}
                    .onSuccess{body="";status=tr("Отправлено")}.onFailure{status=it.message.orEmpty()}
                busy=false
            }
        }){Text(tr("Подтвердить"))}
    },dismissButton={TextButton(onClick={confirm=false}){Text(tr("Отмена"))}})
}

@Composable internal fun StaffSection(uid:String,index:Int,actor:String,select:(String)->Unit){
    val context=LocalContext.current.applicationContext
    var data by remember{mutableStateOf<JSONObject?>(null)}
    var error by remember{mutableStateOf("")}
    var revision by remember{mutableIntStateOf(0)}
    var close by remember{mutableStateOf("")}
    val scope=rememberCoroutineScope()
    if(index==2){Log247(uid);return}
    if(index==12 && actor=="sysadmin"){Control247(uid,false);return}
    if(index==9){ DispatchForm(uid,"alert");return }
    if(index==5){
        ArchiveControls(uid,actor=="sysadmin")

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
        Text(tr("Сетевой реестр • SCP Messenger"))
        OutlinedButton(onClick={select("")}){Text(tr("Управление пользователями"))}
    }
    TextButton(onClick={revision++}){Text(tr("Обновить"))}
    if(error.isNotEmpty())Text(error)
    val response=data ?: return
    if(op=="stats"){
        People(uid,response.optInt("users"),revision,select)
        listOf("online" to "В сети","blocked" to "Заблокированы","pending" to "Пакеты в очереди","packets" to ("Доставлено пакетов "+period(response.optLong("packetStart")))).forEach { (k,v)->
            OutlinedCard(Modifier.fillMaxWidth()){ Text(v+"   /   "+response.optInt(k),Modifier.padding(14.dp)) }
        }
        if(index==1){
            Control247(uid,true,revision)
            Text("Топ отправителей "+period(response.optLong("topStart")))
            response.optJSONArray("top")?.let{ a-> for(i in 0 until a.length()){
                val t=a.getJSONObject(i)
                Text("@"+t.optString("username")+"  •  "+t.optInt("n"))
            }}
        }
        if(actor=="sysadmin")ResetStats(uid){revision++}
        return
    }
    if(op=="audit")Text(tr("Последние 40 действий персонала • время устройства"))
    val rows=response.optJSONArray("items") ?: return
    if(rows.length()==0)Text(tr("Записей пока нет"))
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
                        if(!row.isNull("subject"))Text("На @"+row.getString("subject"))
                        Text(row.optString("detail"))
                        TextButton(onClick={close=row.getString("id")}){Text(tr("Закрыть обращение"))}
                    }
                }
            }
        }
    }
    if(close!="")AlertDialog(onDismissRequest={close=""},title={Text(tr("Закрыть и удалить обращение?"))},confirmButton={
        TextButton(onClick={val key=close;close="";scope.launch {
            runCatching{withContext(Dispatchers.IO){personnel(uid,null,"close:"+key)}}
                .onSuccess{revision++}.onFailure{error=it.message.orEmpty()}
        }}){Text(tr("Подтвердить"))}
    },dismissButton={TextButton(onClick={close=""}){Text(tr("Отмена"))}})
}

private val metricNames=mapOf("packets" to "Доставленные пакеты", "top" to "Рейтинг отправителей", "people" to "Пакеты по пользователям")
internal fun auditLabel(code:String):String {
    val arg=code.substringAfter(":","")
    return when(val op=code.substringBefore(":")){
        "setting"->setting247(arg)
        "warn"->"Предупреждение №"+arg
        "address"->"Сетевой адрес изменён на @$arg"
        "grantxp"->"Выдано $arg XP"
        "reward"->"Массовая награда · $arg SC"
        "premium"->"Premium · $arg дн."
        "promo"->"Создан промокод · $arg SC"
        "pardon"->"Апелляция принята"
        "rejectban"->"Апелляция отклонена"
        "credit"->"Выдано "+arg.substringAfter(":")+" SC · @"+arg.substringBefore(":")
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
    var detailsError by remember(chosen,revision){mutableStateOf("")}
    val myKey by produceState("",uid){value=withContext(Dispatchers.IO){runCatching{PeerIdentity(uid).fingerprint}.getOrDefault("")}}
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
            val selectedKey=chosen
            detailsError=""
            val answer=withContext(Dispatchers.IO){runCatching{personnel(uid,selectedKey,"metrics")}}
            answer.onSuccess{info=it}.onFailure{
                detailsError=if(selectedKey==myKey)"Статистика владельца недоступна на этой версии сервера." else it.message.orEmpty()
            }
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
                if(fp==myKey)Text(tr("Ваш сетевой аккаунт"))
                KeyView993(fp)
                Button(onClick={select(user.getString("username"))}){Text(tr("Меню действий"))}
                if(row==null)Text(if(detailsError=="")"Получение статистики…" else detailsError)
                else {
                    if(row.optString("badge").isNotBlank())RolePlate(row.optString("role"),row.optString("badge"))
                    Text(row.getString("role").uppercase()+"  •  Допуск L"+row.optInt("clearance"))
                    Text(if(row.optInt("blocked")==1)banLabel(row.optLong("until")) else if(row.optInt("online")==1)"В сети" else "Вне сети")
                    Text("Пакеты "+period(row.optLong("since")))
                    Text("Отправлено  /  "+row.optInt("sent")+"   Получено  /  "+row.optInt("received"))
                    Text("В очереди  •  исходящие "+row.optInt("outgoing")+"  /  входящие "+row.optInt("incoming"))
                    Text("Каналы  /  "+row.optInt("channels")+"   Подписки  /  "+row.optInt("subscriptions"))

                }
            }
        }
    }
    if(more && users.size>page)TextButton(onClick={page=users.size}){Text(tr("Показать ещё"))}
}

@Composable private fun ResetStats(uid:String,done:()->Unit){
    var mode by remember{mutableStateOf("")}
    var choice by remember{mutableStateOf("packets")}
    var busy by remember{mutableStateOf(false)}
    var result by remember{mutableStateOf("")}
    val scope=rememberCoroutineScope()
    OutlinedButton(enabled=!busy,onClick={mode="all"}){Text(tr("Обнулить всю статистику"))}
    OutlinedButton(enabled=!busy,onClick={mode="one"}){Text(tr("Обнулить выборочно"))}
    if(result!="")Text(result)
    if(mode!="")AlertDialog(onDismissRequest={mode=""},title={Text(if(mode=="all")"Обнулить все счётчики?" else "Выберите счётчик")},text={
        Column {
            if(mode=="one")metricNames.forEach{(k,v)->TextButton(onClick={choice=k}){Text((if(choice==k)"●  " else "○  ")+v)}}
            Text(tr("Отсчёт пакетов начнётся заново. Пользователи, статусы, блокировки, очередь и аудит сохранятся."))
        }
    },confirmButton={Button(onClick={
        val key=if(mode=="all")"all" else choice
        mode="";busy=true;result=""
        scope.launch{
            runCatching{withContext(Dispatchers.IO){personnel(uid,null,"reset:"+key)}}.onSuccess{result="Статистика обнулена";done()}.onFailure{result=it.message.orEmpty()}
            busy=false
        }
    }){Text(tr("Обнулить"))}},dismissButton={TextButton(onClick={mode=""}){Text(tr("Отмена"))}})
}

@Composable internal fun ProfileReport(uid:String,peer:String,name:String){
    var show by remember(peer){mutableStateOf(false)}
    TextButton(onClick={show=true}){Text(tr("Пожаловаться"))}
    if(show)AlertDialog(onDismissRequest={show=false},title={Text("Жалоба на @$name")},
        text={Column{DispatchForm(uid,"report",peer)}},
        confirmButton={TextButton(onClick={show=false}){Text(tr("Закрыть"))}})
}

@Composable internal fun ProfileReview(uid:String,peer:String){
    var cursor by remember(uid,peer){mutableLongStateOf(0L)}
    var page by remember(uid,peer){mutableStateOf<JSONObject?>(null)}
    var expanded by remember(uid,peer){mutableStateOf(false)}
    var attempt by remember(uid,peer){mutableIntStateOf(0)}
    var failed by remember(uid,peer){mutableStateOf(false)}
    LaunchedEffect(uid,peer,expanded,cursor,attempt){
        page=null
        failed=false
        if(expanded){
            try{
                page=withContext(Dispatchers.IO){personnel(uid,peer,"dossier:$cursor")}
            }catch(e:CancellationException){throw e}
            catch(e:Exception){failed=true}
        }
    }
    TextButton(onClick={page=null;expanded=!expanded;cursor=0L}){
        Text(if(expanded)"Скрыть служебные данные" else "Подключение и жалобы")
    }
    if(!expanded)return
    if(failed){
        Text(tr("Данные недоступны. Проверьте права и подключение."))
        TextButton(onClick={attempt++}){Text(tr("Повторить"))}
        return
    }
    val data=page
    if(data==null){LinearProgressIndicator(Modifier.fillMaxWidth());return}
    val fmt=remember{java.text.DateFormat.getDateTimeInstance()}
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text(tr("Последний раз в сети"),style=MaterialTheme.typography.labelMedium)
        Text(if(data.has("lastSeen"))fmt.format(java.util.Date(data.getLong("lastSeen"))) else "Нет данных")
        Text("IP  ·  "+if(data.isNull("ip"))"Нет данных" else data.getString("ip"))
        HorizontalDivider()
        Text(tr("Жалобы за 30 дней"),style=MaterialTheme.typography.titleMedium)
        val rows=data.getJSONArray("items")
        if(rows.length()==0)Text(tr("Жалоб нет"))
        for(i in 0 until rows.length()){
            val item=rows.getJSONObject(i)
            OutlinedCard(Modifier.fillMaxWidth()){
                Column(Modifier.padding(10.dp)){
                    Text("@"+item.optString("username","—")+"  ·  "+if(item.optInt("closed")==1)"Закрыта" else "Открыта")
                    Text(fmt.format(java.util.Date(item.getLong("stamp"))),style=MaterialTheme.typography.bodySmall)
                    Text(item.optString("detail"))
                }
            }
        }
        val next=data.optLong("next")
        if(next>0)TextButton(onClick={page=null;cursor=next}){Text(tr("Следующие жалобы"))}
        if(cursor!=0L)TextButton(onClick={page=null;cursor=0L}){Text(tr("К последним жалобам"))}
    }
}
