package com.scp.messenger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import java.util.Base64

internal fun banLabel(until:Long)=when(until){
    -2L->"Сетевой аккаунт удалён"
    -1L->"🚫 Заблокирован навсегда"
    else->"🚫 Заблокирован до "+java.text.SimpleDateFormat("dd.MM.yyyy HH:mm:ss",java.util.Locale.getDefault()).format(java.util.Date(until))
}

@Composable internal fun LockNotice(limit:Long,uid:String,unlock:()->Unit){
    var retry by remember{mutableIntStateOf(0)}
    var status by remember{mutableStateOf("")}
    LaunchedEffect(retry){
        if(limit != -2L) {
            while(isActive){
                val ok=withContext(Dispatchers.IO){runCatching {personnel(uid,null,"status")}.isSuccess}
                if(ok){unlock();break}
                status="Для проверки снятия блокировки требуется связь с сервером."
                delay(30000)
            }
        }
    }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(22.dp),verticalArrangement=Arrangement.Center){
        TerminalCode("SCP FOUNDATION  //  ACCESS")
        Text(banLabel(limit),style=MaterialTheme.typography.titleLarge)
        Text(status)
        if(limit != -2L)Button(onClick={retry++}){Text("Проверить доступ")}
    }
}

@Composable internal fun ChannelButton(uid:String,modifier:Modifier,staff:Boolean){
    var opened by remember {mutableStateOf(false)}
    TerminalKey("02  //  FEEDS","Каналы",modifier){opened=true}
    if(opened)ChannelBrowser(uid,staff){opened=false}
}

@Composable private fun ChannelBrowser(uid:String,staff:Boolean,exit:()->Unit){
    var feed by remember{mutableStateOf<JSONObject?>(null)}
    var entries by remember{mutableStateOf(emptyList<JSONObject>())}
    var field by remember{mutableStateOf("")}
    var profile by remember(feed){mutableStateOf<JSONObject?>(null)}
    var show by remember(feed){mutableStateOf(false)}
    var canCreate by remember{mutableStateOf(false)}
    var title by remember{mutableStateOf("")}
    var deadline by remember(feed){mutableLongStateOf(0L)}
    var problem by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var refresh by remember{mutableIntStateOf(0)}
    val scope=rememberCoroutineScope()
    val context=LocalContext.current
    var agent by remember(feed){mutableStateOf("")}
    val id=feed?.optString("id")
    fun request(action:String){
        if(busy)return
        busy=true;problem=""
        scope.launch {
            runCatching {withContext(Dispatchers.IO){personnel(uid,null,action)}}.onSuccess { result->
                if(result.optBoolean("offered")){agent="";problem=if(result.optBoolean("existing"))"Приглашение уже ожидает ответа в SCP-Helper" else "Приглашение отправлено в SCP-Helper"}
                else if(result.has("items")){
                    if(result.has("canCreate"))canCreate=result.optBoolean("canCreate")
                    profile=result.optJSONObject("profile")
                    profile?.let{deadline=android.os.SystemClock.elapsedRealtime()+(it.optLong("expires")-it.optLong("serverTime")).coerceAtLeast(0)}
                    val list=result.getJSONArray("items")
                    entries=List(list.length()){list.getJSONObject(it)}
                }
                else {field="";title="";refresh++}
            }.onFailure {problem=it.message.orEmpty()}
            busy=false
        }
    }
    fun encoded(value:String=field)=Base64.getUrlEncoder().withoutPadding().encodeToString(value.trim().toByteArray())
    fun back(){if(feed==null)exit() else if(!busy){feed=null;field=""}}
    LaunchedEffect(id,refresh){entries=emptyList();request(if(id==null)"feeds" else "read:"+id)}
    LaunchedEffect(id,deadline){
        if(id!=null && deadline>0){
            delay((deadline-android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0))
            profile=null
            snapshotFlow{busy}.first{!it}
            if(id==feed?.optString("id"))refresh++
        }
    }
    ChatWindow({back()}){
        Surface(Modifier.fillMaxSize()){
            Column(Modifier.fillMaxSize().padding(12.dp)){
                Row {
                    TextButton(onClick={back()}){Text("Назад")}
                    TextButton(enabled=!busy,onClick={refresh++}){Text("Обновить")}
                }
                Text(feed?.optString("title") ?: "Каналы",modifier=Modifier.clickable(enabled=id!=null){show=true},style=MaterialTheme.typography.titleLarge)
                if(id!=null)TextButton(onClick={show=true}){Text("Профиль канала  ›")}
                if(show && id!=null)AlertDialog(onDismissRequest={show=false},title={Text(feed?.optString("title").orEmpty())},text={
                    Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        TerminalCode("SCP FOUNDATION  //  CHANNEL")
                        val p=profile
                        if(p==null)Text(if(busy)"Загрузка…" else "Обновите канал и сервер")
                        else{
                            val fmt=java.text.DateFormat.getDateTimeInstance()
                            Text("Создатель · @"+p.optString("username"))
                            Text("Создан · "+if(p.isNull("created"))"дата неизвестна" else fmt.format(java.util.Date(p.optLong("created"))))
                            Text("Подписчики · "+p.optInt("members")+"    Публикации · "+p.optInt("posts"))
                            HorizontalDivider()
                            Text("Код канала • меняется каждые 12 часов")
                            androidx.compose.foundation.text.selection.SelectionContainer{Text(p.optString("code"),fontFamily=androidx.compose.ui.text.font.FontFamily.Monospace)}
                            Text("Следующая смена · "+fmt.format(java.util.Date(p.optLong("expires"))))
                            Text("По этому коду можно вступить без подтверждения.")
                            OutlinedButton(onClick={if(android.os.SystemClock.elapsedRealtime()<deadline)copyMessage(context,p.optString("code")) else refresh++}){Text("Скопировать код")}
                        }
                    }
                },confirmButton={TextButton(onClick={show=false}){Text("Закрыть")}})
                if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                if(problem.isNotEmpty())Text(problem)
                LazyColumn(Modifier.weight(1f).fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(10.dp)){
                    item {Text("Публикации хранятся на сервере. Доступ по приглашению. Отображаются последние 30 записей.")}
                    if(id==null || feed?.optInt("mine")==1)item {
                        Column {
                            OutlinedTextField(field,{if(it.length<=(if(id==null)48 else 400))field=it},enabled=!busy,
                                label={Text(if(id!=null)"Публикация" else "Код канала")})
                            if(id==null){
                                Button(enabled=!busy && field.trim().length==36,onClick={request("join:"+field.trim().lowercase())}){Text("Вступить по коду")}
                                if(canCreate){
                                    HorizontalDivider(Modifier.padding(vertical=10.dp))
                                    OutlinedTextField(title,{title=it.take(48)},singleLine=true,enabled=!busy,label={Text("Название нового канала")})
                                    OutlinedButton(enabled=!busy && title.isNotBlank(),onClick={request("create:"+encoded(title))}){Text("Создать канал")}
                                }else if(!busy)Text("Создание каналов доступно с серверным допуском L3.")
                            }else{
                                Button(enabled=!busy && field.isNotBlank(),onClick={request("post:"+id+":"+encoded())}){Text("Опубликовать")}
                                HorizontalDivider(Modifier.padding(vertical=10.dp))
                                Text("Пригласить в канал «"+feed?.optString("title")+"»")
                                Text("Введите код SCP- из профиля получателя. В SCP-Helper он сможет принять или отклонить приглашение в течение 24 часов.")
                                OutlinedTextField(agent,{agent=it.trim().uppercase().take(20)},enabled=!busy,singleLine=true,label={Text("Личный код получателя")})
                                OutlinedButton(enabled=!busy && agent.matches(Regex("SCP-[A-F0-9]{16}")),onClick={request("offer:$id:$agent")}){Text("Пригласить через SCP-Helper")}

                            }
                        }
                    }
                    items(entries.size){ i->
                        val row=entries[i]
                        if(id==null)OutlinedButton(enabled=!busy,modifier=Modifier.fillMaxWidth(),onClick={field="";feed=row}){Text(row.optString("title"))}
                        else OutlinedCard(Modifier.fillMaxWidth()){
                            Column(Modifier.padding(12.dp)){
                                TerminalCode(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(row.getLong("stamp"))))
                                Text(row.optString("body"))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable internal fun ArchiveControls(uid:String,owner:Boolean) {
    val context=LocalContext.current.applicationContext
    val prefs=MessageAlerts.prefs(context,uid)
    var trash by remember{mutableStateOf(prefs.getBoolean("trash",false))}
    var rows by remember{mutableStateOf(emptyList<String>())}
    var confirmation by remember{mutableStateOf(false)}
    var phrase by remember{mutableStateOf("")}
    var result by remember{mutableStateOf("")}
    val scope=rememberCoroutineScope()
    Text("Локальная корзина • 24 часа")
    Text("После включения удалённые тексты с этого устройства доступны здесь. Без передачи на сервер. Видны последние 100 записей.")
    Switch(trash,{trash=it;prefs.edit().putBoolean("trash",it).apply()})
    fun load(clear:Boolean){
        val session=RelaySession.current()?.takeIf {it.uid==uid} ?: return
        scope.launch{
            runCatching{withContext(Dispatchers.IO){LocalStore(context,session.dbKey).use {it.trash(clear)}}}.onSuccess{
                rows=it;result="Записей — "+it.size
            }.onFailure{result="Ошибка чтения"}
        }
    }
    TextButton(onClick={load(false)}){Text("Посмотреть удалённые сообщения")}
    Text(result)
    if(owner)OutlinedButton(onClick={phrase="";confirmation=true}){Text("Глобальная очистка переписки")}
    if(confirmation)AlertDialog(onDismissRequest={confirmation=false},title={Text("Очистить переписку у всех?")},text={
        Column {
            Text("Удалятся очереди сервера, публикации и история чатов на обновлённых устройствах после подключения. Избранное, внешние оригиналы и копии останутся. Действие необратимо. Введите УДАЛИТЬ ВСЁ.")
            OutlinedTextField(phrase,{phrase=it})
        }
    },confirmButton={TextButton(enabled=phrase=="УДАЛИТЬ ВСЁ",onClick={
        confirmation=false
        scope.launch {
            result=runCatching {withContext(Dispatchers.IO){personnel(uid,null,"wipe")};"Очистка запущена"}.getOrElse{it.message.orEmpty()}
        }
    }){Text("Удалить")}},dismissButton={TextButton(onClick={confirmation=false}){Text("Отмена")}})
    rows.forEach{Text(it);HorizontalDivider()}
}
