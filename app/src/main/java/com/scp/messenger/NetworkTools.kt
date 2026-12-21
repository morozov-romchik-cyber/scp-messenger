package com.scp.messenger

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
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

@Composable internal fun ChannelBrowser(uid:String,staff:Boolean,linkedAddress:String?=null,exit:()->Unit){
    val linkedId=linkedAddress?.substringBefore('?')
    var invitation by remember(linkedAddress){mutableStateOf(linkedAddress?.substringAfter("?invite=","").orEmpty())}
    var needsInvite by remember(linkedAddress){mutableStateOf(false)}
    var feed by remember{mutableStateOf<JSONObject?>(linkedId?.let{JSONObject().put("id",it).put("title","Канал")})}
    var buttons by remember(feed){mutableStateOf(emptyList<PostButton>())}
    var editButtons by remember(feed){mutableStateOf(false)}
    val openAddress=OpenAddress.current
    var entries by remember(feed){mutableStateOf(emptyList<JSONObject>())}
    var field by remember{mutableStateOf("")}
    var profile by remember(feed){mutableStateOf<JSONObject?>(null)}
    var show by remember(feed){mutableStateOf(false)}
    var canCreate by remember{mutableStateOf<Boolean?>(null)}
    var clearance by remember{mutableIntStateOf(0)}
    var title by remember{mutableStateOf("")}
    var deadline by remember(feed){mutableLongStateOf(0L)}
    var problem by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var reading by remember{mutableStateOf(false)}
    var generation by remember{mutableIntStateOf(0)}
    var refresh by remember{mutableIntStateOf(0)}
    val scope=rememberCoroutineScope()
    val context=LocalContext.current
    var handle by remember(feed){mutableStateOf("")}
    var nickname by remember(feed){mutableStateOf("")}
    var agent by remember(feed){mutableStateOf("")}
    val id=feed?.optString("id")
    fun request(action:String){
        if(busy)return
        val submitted=field
        val readOnly=action=="feeds" || action.startsWith("read:")
        val ticket=++generation
        reading=readOnly
        busy=!readOnly
        problem=""
        scope.launch {
            try {
                val result=withContext(Dispatchers.IO){personnel(uid,null,action)}
                if(ticket!=generation)return@launch
                if(action.startsWith("create:") && result.optString("id").isNotBlank()){
                    feed=JSONObject().put("id",result.optString("id")).put("title",title.trim()).put("mine",1)
                    title="";field=""
                }else if(action.startsWith("avatar:")){refresh++}
                else if(action.startsWith("editor:")){handle="";nickname="";refresh++}
                else if(result.optBoolean("offered")){agent="";problem=if(result.optBoolean("existing"))"Приглашение уже ожидает ответа в SCP-Helper" else "Приглашение отправлено в SCP-Helper"}
                else if(result.has("items")){
                    if(action=="feeds"){
                        clearance=result.optInt("clearance")
                        if(result.has("canCreate"))canCreate=result.optBoolean("canCreate")
                        if(result.optBoolean("listUnavailable"))problem="Список каналов временно недоступен. Повторите загрузку."
                    }
                    needsInvite=false
                    profile=result.optJSONObject("profile")
                    profile?.let{deadline=android.os.SystemClock.elapsedRealtime()+(it.optLong("expires")-it.optLong("serverTime")).coerceAtLeast(0)}
                    if(!result.optBoolean("listUnavailable")){
                        val list=result.getJSONArray("items")
                        entries=List(list.length()){list.getJSONObject(it)}
                    }
                }
                else {if(action.startsWith("post:"))buttons=emptyList();if(field==submitted)field="";title="";refresh++}
            } catch(e:CancellationException){throw e}
            catch(e:Exception){
                if(ticket==generation){
                    val detail=e.message ?: "Нет ответа от сервера"
                    if(e is ChannelAccessRequired && linkedId!=null){needsInvite=true;problem=""}
                    else problem=if(readOnly)"Не удалось обновить данные. $detail" else detail
                }
            } finally {
                if(ticket==generation){busy=false;reading=false}
            }
        }
    }
    fun encoded(value:String=field)=Base64.getUrlEncoder().withoutPadding().encodeToString(value.trim().toByteArray())
    fun back(){
        generation++
        busy=false
        reading=false
        if(feed==null || linkedId!=null)exit() else {feed=null;field="";problem=""}
    }
    LaunchedEffect(id,refresh){request(if(id==null)"feeds" else "read:"+id)}
    val route by DirectoryRoute.changes.collectAsState()
    val initialRoute=remember{route}
    LaunchedEffect(route){
        if(route!=initialRoute){
            delay(850)
            snapshotFlow{busy}.first{!it}
            if(!DirectoryRoute.offline)refresh++
        }
    }
    // DNS resolution may outlive a socket timeout. Discard late reads.
    LaunchedEffect(generation){
        if(reading || busy){
            delay(if(reading)9000L else 18000L)
            if(reading || busy){
                generation++
                reading=false
                problem=if(busy)"Сервер не подтвердил действие. Обновите данные перед повторной отправкой." else "Сервер не ответил. Проверьте сеть и нажмите «Обновить»."
                busy=false
            }
        }
    }
    LaunchedEffect(id,deadline){
        if(id!=null && deadline>0){
            delay((deadline-android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0))
            profile=null
            snapshotFlow{busy}.first{!it}
            if(id==feed?.optString("id"))refresh++
        }
    }
    LaunchedEffect(id){
        if(id!=null)while(isActive){
            delay(45000)
            if(MessageAlerts.resumed && !busy && !reading && !show && problem.isEmpty())refresh++
        }
    }
    ChatWindow({back()}){
        Surface(Modifier.fillMaxSize()){
            val visibleRows=entries
            if(id!=null){
                val owner=profile?.optInt("mine")==1
                val alias=profile?.optString("editor").orEmpty()
                val panel=Color(0xFF141414)
                Column(Modifier.fillMaxSize().background(panel)){
                    Row(Modifier.fillMaxWidth().padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
                        IconButton(onClick={back()}){Icon(Icons.Default.ArrowBack,"Назад",tint=Color.White)}
                        CommunityAvatar(profile?.optString("avatar").orEmpty())
                        Column(Modifier.weight(1f).clickable{show=true}.padding(6.dp)){
                            Text(profile?.optString("title") ?: feed?.optString("title").orEmpty(),color=Color.White,style=MaterialTheme.typography.titleMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
                            Text(profile?.let{"Подписчики · "+it.optInt("members")+"  ›"}?:"Профиль канала  ›",color=Color.LightGray,style=MaterialTheme.typography.bodySmall)
                        }
                        IconButton(enabled=!busy && !reading,onClick={refresh++}){Icon(Icons.Default.Refresh,"Обновить",tint=Color.White)}
                    }
                    if(busy || reading)LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(problem.isNotEmpty())Text(problem,Modifier.padding(10.dp),color=Color.White)
                    if(needsInvite && id!=null)Column(Modifier.padding(12.dp)){
                        Text("Вступить в канал по приглашению?",color=Color.White)
                        OutlinedTextField(invitation,{invitation=it.trim()},singleLine=true,label={Text("Код канала")})
                        Button(enabled=!busy && !reading && invitation.lowercase().matches(Regex("[a-f0-9-]{36}")),
                            onClick={request("join:"+invitation.lowercase()+":"+id)}){Text("Вступить")}
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black)){
                        Icon(
                            painterResource(R.drawable.scp_logo), contentDescription=null,
                            tint=Color.White.copy(alpha=0.20f),
                            modifier=Modifier.align(Alignment.Center).sizeIn(maxWidth=300.dp,maxHeight=300.dp).fillMaxWidth(0.78f).aspectRatio(1f)
                        )
                        if(visibleRows.isEmpty() && profile!=null && !busy)
                            Text("Публикаций пока нет",Modifier.align(Alignment.BottomCenter).padding(bottom=18.dp).background(panel,RoundedCornerShape(18.dp)).padding(12.dp),color=Color.White)
                        val date=remember{java.text.SimpleDateFormat("dd MMM yyyy",java.util.Locale.getDefault())}
                        val time=remember{java.text.SimpleDateFormat("HH:mm",java.util.Locale.getDefault())}
                        LazyColumn(Modifier.fillMaxSize(),reverseLayout=true,contentPadding=PaddingValues(12.dp)){
                            items(visibleRows.size){i->
                                val row=visibleRows[i]
                                val stamp=java.util.Date(row.optLong("stamp"))
                                val day=date.format(stamp)
                                val name=if(row.isNull("byline"))"Создатель" else row.optString("byline")
                                val post=remember(row){ChannelPost.read(row.optString("body"))}
                                val body=post.text
                                val mine=owner && name=="Создатель"
                                val shape=RoundedCornerShape(16.dp,16.dp,if(mine)3.dp else 16.dp,if(mine)16.dp else 3.dp)
                                Column(Modifier.fillMaxWidth().padding(vertical=4.dp)){
                                    if(i==visibleRows.lastIndex || date.format(java.util.Date(visibleRows[i+1].optLong("stamp")))!=day)
                                        Text(day,Modifier.align(Alignment.CenterHorizontally).padding(vertical=8.dp).background(panel,RoundedCornerShape(14.dp)).padding(horizontal=12.dp,vertical=5.dp),color=Color.White,style=MaterialTheme.typography.labelSmall)
                                    Column(Modifier.align(if(mine)Alignment.End else Alignment.Start).widthIn(max=290.dp)
                                        .pointerInput(body){detectTapGestures(onLongPress={copyMessage(context,body)})}
                                        .background(if(mine)Color.White else panel,shape).border(1.dp,if(mine)Color.White else Color.DarkGray,shape).padding(11.dp)){
                                        val ink=if(mine)Color.Black else Color.White
                                        Text(name,color=ink,style=MaterialTheme.typography.labelLarge)
                                        MessageText(body,Modifier.padding(vertical=4.dp),color=ink)
                                        post.buttons.forEach { button->
                                            OutlinedButton(onClick={openAddress(button.url)},colors=ButtonDefaults.outlinedButtonColors(contentColor=ink)){
                                                Text(button.label+"  ↗")
                                            }
                                        }
                                        Text(time.format(stamp),Modifier.align(Alignment.End),color=ink.copy(alpha=0.68f),style=MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                    if(owner || alias.isNotBlank()){
                        val payload=ChannelPost(field,buttons).wire()
                        val ready=!busy && field.isNotBlank() && payload.length<=400
                        if(editButtons)PostEditor(buttons,field,{editButtons=false}){buttons=it;editButtons=false}
                        if(buttons.isNotEmpty() || payload.length>=350)
                            Text("Кнопки · "+buttons.size+"     "+payload.length+" / 400",Modifier.padding(horizontal=12.dp),color=Color.LightGray,style=MaterialTheme.typography.labelSmall)
                        Row(Modifier.fillMaxWidth().padding(8.dp),verticalAlignment=Alignment.CenterVertically){
                            IconButton(enabled=!busy,onClick={editButtons=true}){Icon(Icons.Default.Link,"Кнопки под постом",tint=Color.White)}
                            OutlinedTextField(field,{if(it.length<=400)field=it},modifier=Modifier.weight(1f),maxLines=4,
                                shape=RoundedCornerShape(25.dp),placeholder={Text("Публикация…")})
                            IconButton(enabled=ready,onClick={request("post:"+id+":"+encoded(payload))}){
                                Icon(Icons.Default.Send,"Опубликовать",tint=if(!ready)Color.Gray else Color.White)
                            }
                        }
                    }else Text(if(profile!=null)"Только чтение" else if(busy || reading)"Загрузка…" else "Обновите канал",
                        Modifier.align(Alignment.CenterHorizontally).padding(16.dp),color=Color.LightGray)
                }
                if(show)AlertDialog(onDismissRequest={show=false},title={Text(profile?.optString("title") ?: feed?.optString("title").orEmpty())},text={
                    Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        TerminalCode("SCP FOUNDATION  //  CHANNEL")
                        val p=profile
                        if(p==null)Text(if(busy || reading)"Загрузка…" else "Обновите канал и сервер")
                        else{
                            if(owner)CommunityEditor(p.optString("avatar"),null,!busy){_,image->
                                request("avatar:$id:"+image.ifEmpty{"-"})
                            } else CommunityAvatar(p.optString("avatar"),84)
                            val fmt=java.text.DateFormat.getDateTimeInstance()
                            Text("Создатель · @"+p.optString("username"))
                            Text("Создан · "+if(p.isNull("created"))"дата неизвестна" else fmt.format(java.util.Date(p.optLong("created"))))
                            Text("Подписчики · "+p.optInt("members")+"    Публикации · "+p.optInt("posts"))
                            HorizontalDivider()
                            OutlinedButton(onClick={copyMessage(context,"scp://channel/"+id)}){Text("Скопировать ссылку для подписчиков")}
                            Text("Код канала • меняется каждые 12 часов")
                            androidx.compose.foundation.text.selection.SelectionContainer{Text(p.optString("code"),fontFamily=androidx.compose.ui.text.font.FontFamily.Monospace)}
                            Text("Следующая смена · "+fmt.format(java.util.Date(p.optLong("expires"))))
                            Text("Любой, кто получит приглашение, сможет вступить до смены кода.")
                            OutlinedButton(onClick={if(android.os.SystemClock.elapsedRealtime()<deadline)copyMessage(context,"scp://channel/"+id+"?invite="+p.optString("code")) else refresh++}){Text("Скопировать приглашение")}
                            OutlinedButton(onClick={if(android.os.SystemClock.elapsedRealtime()<deadline)copyMessage(context,p.optString("code")) else refresh++}){Text("Скопировать код")}
                            if(!owner && alias.isNotBlank())Text("Ваша подпись · Помощник · "+alias)
                            if(owner){
                                HorizontalDivider()
                                Text("Пригласить в канал «"+feed?.optString("title")+"»")
                                Text("Введите код SCP- из профиля получателя. В SCP-Helper он сможет принять или отклонить приглашение в течение 24 часов.")
                                OutlinedTextField(agent,{agent=it.trim().uppercase().take(20)},enabled=!busy,singleLine=true,label={Text("Личный код получателя")})
                                OutlinedButton(enabled=!busy && agent.matches(Regex("SCP-[A-F0-9]{16}")),onClick={request("offer:$id:$agent")}){Text("Пригласить через SCP-Helper")}
                                HorizontalDivider(Modifier.padding(vertical=10.dp))
                                Text("Помощники канала",style=MaterialTheme.typography.titleMedium)
                                Text("Помощник может публиковать записи. Укажите ник подписчика и подпись для его новых публикаций.")
                                OutlinedTextField(handle,{handle=it.trim().removePrefix("@").lowercase().take(32)},label={Text("@ник подписчика")},singleLine=true)
                                OutlinedTextField(nickname,{nickname=it.take(32)},label={Text("Прозвище")},singleLine=true)
                                val valid=handle.matches(Regex("[a-z0-9_]{3,32}"))
                                Button(enabled=!busy && valid && nickname.isNotBlank(),onClick={request("editor:$id:$handle:"+encoded(nickname))}){Text("Назначить или переименовать")}
                                profile?.optJSONArray("editors")?.let{arr->
                                    for(i in 0 until arr.length()){
                                        val person=arr.optJSONObject(i)?:continue
                                        val name=person.optString("username")
                                        Row{
                                            TextButton(enabled=!busy,onClick={handle=name;nickname=person.optString("nickname")},modifier=Modifier.weight(1f)){Text("@"+name+" · "+person.optString("nickname"))}
                                            TextButton(enabled=!busy,onClick={request("editor:$id:$name:-")}){Text("Снять")}
                                        }
                                    }
                                }
                            }
                        }
                    }
                },confirmButton={Column{
                    if(problem.isNotEmpty())Text(problem)
                    TextButton(onClick={show=false}){Text("Закрыть")}
                }})
            }else{
                Column(Modifier.fillMaxSize().padding(12.dp)){
                    Row {
                        TextButton(onClick={back()}){Text("Назад")}
                        TextButton(enabled=!busy && !reading,onClick={refresh++}){Text("Обновить")}
                    }
                    Text("Каналы",style=MaterialTheme.typography.titleLarge)
                    if(busy || reading)LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(problem.isNotEmpty())Text(problem)
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        item {Text("Публикации хранятся на сервере. Доступ по приглашению. Отображаются последние 30 записей.")}
                        item {
                            Column {
                                OutlinedTextField(field,{if(it.length<=48)field=it},enabled=!busy,label={Text("Код канала")})
                                Button(enabled=!busy && field.trim().length==36,onClick={request("join:"+field.trim().lowercase())}){Text("Вступить по коду")}
                                if(canCreate!=false){
                                    if(canCreate==null && !busy && !reading)Text("Допуск проверит сервер при создании канала.")
                                    if(canCreate==true && clearance>0)Text("Серверный допуск L$clearance")
                                    HorizontalDivider(Modifier.padding(vertical=10.dp))
                                    OutlinedTextField(title,{title=it.take(48)},singleLine=true,enabled=!busy,label={Text("Название нового канала")})
                                    OutlinedButton(enabled=!busy && title.isNotBlank(),onClick={request("create:"+encoded(title))}){Text("Создать канал")}
                                }else if(!busy)Text("Для создания нужен серверный допуск L4."+if(clearance>0)" Ваш допуск L$clearance." else "")
                            }
                        }
                        items(visibleRows.size){ i->
                            val row=visibleRows[i]
                            OutlinedButton(enabled=!busy,modifier=Modifier.fillMaxWidth(),onClick={generation++;reading=false;field="";feed=row}){Text(row.optString("title"))}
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
