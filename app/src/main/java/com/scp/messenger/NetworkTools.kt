package com.scp.messenger

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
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
    var membersOpen by remember(feed){mutableStateOf(false)}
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
    var menu by remember{mutableStateOf(false)}
    var form by remember{mutableStateOf("")}
    val pictures=remember{mutableStateMapOf<String,String>()}
    val id=feed?.optString("id")
    var photo by remember(id){mutableStateOf("")}
    var processing by remember(id){mutableStateOf(false)}
    val pickPhoto=androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()){uri->
        if(uri!=null){
            processing=true
            val selected=id
            scope.launch{
                val result=runCatching{withContext(Dispatchers.IO){postImage(context,uri)}}
                if(feed?.optString("id")==selected){
                    result.onSuccess{photo=it;problem=""}.onFailure{problem="Не удалось подготовить фото"}
                    processing=false
                }
            }
        }
    }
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
                if(action.startsWith("join:")){
                    form="";field="";needsInvite=false
                    val joined=result.optString("feed").ifBlank{linkedId.orEmpty()}
                    if(joined.isNotBlank() && id==null)feed=JSONObject().put("id",joined).put("title","Канал")
                    else refresh++
                }else if(action.startsWith("create:") && result.optString("id").isNotBlank()){
                    feed=JSONObject().put("id",result.optString("id")).put("title",title.trim()).put("mine",1)
                    form="";title="";field=""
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
                    profile?.let{if(id!=null)pictures[id]=it.optString("avatar");deadline=android.os.SystemClock.elapsedRealtime()+(it.optLong("expires")-it.optLong("serverTime")).coerceAtLeast(0)}
                    if(!result.optBoolean("listUnavailable")){
                        val list=result.getJSONArray("items")
                        entries=List(list.length()){list.getJSONObject(it)}
                    }
                }
                else {if(action.startsWith("post:")){buttons=emptyList();photo=""};if(field==submitted)field="";title="";refresh++}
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
                    if(needsInvite)Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        Text("Приглашение в канал",fontSize=21.sp,fontWeight=FontWeight.Bold,color=Color.White)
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
                                val shape=RoundedCornerShape(14.dp,14.dp,if(post.buttons.isEmpty())14.dp else 4.dp,if(post.buttons.isEmpty())14.dp else 4.dp)
                                Column(Modifier.fillMaxWidth().padding(vertical=4.dp)){
                                    if(i==visibleRows.lastIndex || date.format(java.util.Date(visibleRows[i+1].optLong("stamp")))!=day)
                                        Text(day,Modifier.align(Alignment.CenterHorizontally).padding(vertical=8.dp).background(panel,RoundedCornerShape(14.dp)).padding(horizontal=12.dp,vertical=5.dp),color=Color.White,style=MaterialTheme.typography.labelSmall)
                                    Column(Modifier.fillMaxWidth().clip(shape).background(Color(0xff171719))
                                        .pointerInput(body){detectTapGestures(onLongPress={copyMessage(context,body)})}){
                                        if(!row.isNull("cover"))PostCover(uid,row.getString("cover"))
                                        Column(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=10.dp)){
                                            Text(profile?.optString("title")?:feed?.optString("title").orEmpty(),fontSize=15.sp,color=Color.White,fontWeight=FontWeight.Bold)
                                            MessageText(body,Modifier.padding(vertical=6.dp),color=Color.White,fontSize=17.sp)
                                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                                Text(name,Modifier.weight(1f),color=Color.LightGray,fontSize=12.sp)
                                                Text(time.format(stamp),color=Color.LightGray,fontSize=12.sp)
                                            }
                                        }
                                    }
                                    PostKeyboard(post.buttons,openAddress)
                                }
                            }
                        }
                    }
                    if(owner || alias.isNotBlank()){
                        val payload=ChannelPost(field,buttons).wire()
                        val ready=!busy && !processing && field.isNotBlank() && payload.length<=400
                        if(processing)LinearProgressIndicator(Modifier.fillMaxWidth())
                        if(photo.isNotEmpty())Row(Modifier.padding(6.dp),verticalAlignment=Alignment.CenterVertically){
                            PostCover(uid,"",photo,Modifier.width(90.dp).heightIn(max=96.dp))
                            TextButton(enabled=!busy,onClick={photo=""}){Text("Убрать фото")}
                        }
                        if(editButtons)PostEditor(buttons,field,{editButtons=false}){buttons=it;editButtons=false}
                        if(buttons.isNotEmpty() || payload.length>=350)
                            Text("Кнопки · "+buttons.size+"     "+payload.length+" / 400",Modifier.padding(horizontal=12.dp),color=Color.LightGray,style=MaterialTheme.typography.labelSmall)
                        Row(Modifier.fillMaxWidth().padding(8.dp),verticalAlignment=Alignment.CenterVertically){
                            IconButton(enabled=!busy && !processing,onClick={pickPhoto.launch("image/*")}){Icon(Icons.Default.AttachFile,"Фото к посту",tint=Color.White)}
                            IconButton(enabled=!busy,onClick={editButtons=true}){Icon(Icons.Default.Link,"Кнопки под постом",tint=Color.White)}
                            OutlinedTextField(field,{if(it.length<=400)field=it},modifier=Modifier.weight(1f),maxLines=4,
                                shape=RoundedCornerShape(25.dp),placeholder={Text("Публикация…")})
                            IconButton(enabled=ready,onClick={request("post:"+id+":"+(if(photo.isEmpty())"" else photo+":")+encoded(payload))}){
                                Icon(Icons.Default.Send,"Опубликовать",tint=if(!ready)Color.Gray else Color.White)
                            }
                        }
                    }else if(!needsInvite)Text(if(profile!=null)"Только чтение" else if(busy || reading)"Загрузка…" else "Обновите канал",
                        Modifier.align(Alignment.CenterHorizontally).padding(16.dp),color=Color.LightGray)
                }
                if(membersOpen)ChannelMembers(uid,id){membersOpen=false}
                if(show && !membersOpen)AlertDialog(onDismissRequest={show=false},title={Text(profile?.optString("title") ?: feed?.optString("title").orEmpty())},text={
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
                            OutlinedButton(modifier=Modifier.fillMaxWidth(),onClick={membersOpen=true}){
                                Text("Подписчики · "+p.optInt("members"),Modifier.weight(1f))
                                Text("›",fontSize=22.sp)
                            }
                            Text("Публикации · "+p.optInt("posts"))
                            HorizontalDivider()
                            Button(modifier=Modifier.fillMaxWidth(),onClick={
                                if(android.os.SystemClock.elapsedRealtime()<deadline)copyMessage(context,"scp://channel/"+id+"?invite="+p.optString("code")) else refresh++
                            }){Text("Скопировать приглашение")}
                            Text("Действует до "+fmt.format(java.util.Date(p.optLong("expires"))),style=MaterialTheme.typography.bodySmall)
                            TextButton(onClick={if(android.os.SystemClock.elapsedRealtime()<deadline)copyMessage(context,p.optString("code")) else refresh++}){Text("Скопировать код канала")}
                            androidx.compose.foundation.text.selection.SelectionContainer{Text(p.optString("code"),fontFamily=androidx.compose.ui.text.font.FontFamily.Monospace)}
                            TextButton(onClick={copyMessage(context,"scp://channel/"+id)}){Text("Ссылка для подписчиков")}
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
                Column(Modifier.fillMaxSize().background(Color.Black)){
                    Row(Modifier.fillMaxWidth().background(Color(0xff121212)).padding(vertical=9.dp,horizontal=4.dp),verticalAlignment=Alignment.CenterVertically){
                        IconButton(onClick={back()}){Icon(Icons.Default.ArrowBack,"Назад",tint=Color.White)}
                        Text("Каналы",Modifier.weight(1f),fontSize=24.sp,fontWeight=FontWeight.Bold,color=Color.White)
                        Box{
                            IconButton(onClick={menu=true},enabled=!busy){Icon(Icons.Default.MoreVert,"Действия с каналами",tint=Color.White)}
                            DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
                                DropdownMenuItem(text={Text("Вступить по ссылке или коду")},onClick={menu=false;field="";form="join";problem=""})
                                DropdownMenuItem(text={Text("Создать канал")},onClick={menu=false;form="create";problem=""})
                                DropdownMenuItem(text={Text("Обновить")},enabled=!reading,onClick={menu=false;refresh++})
                            }
                        }
                    }
                    if(busy || reading)LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(problem.isNotEmpty() && form.isEmpty())Text(problem,Modifier.padding(16.dp),color=Color.LightGray)
                    if(visibleRows.isEmpty() && !reading && problem.isEmpty())
                        Text("Пока нет каналов. Нажмите ⋮, чтобы вступить или создать канал.",Modifier.padding(22.dp),color=Color.LightGray)
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(),contentPadding=PaddingValues(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        items(visibleRows.size){ i->
                            val row=visibleRows[i]
                            val shape=RoundedCornerShape(18.dp)
                            Row(Modifier.fillMaxWidth().background(Color(0xff141414),shape).border(1.dp,Color(0xff414141),shape)
                                .clickable(enabled=!busy){generation++;reading=false;field="";feed=row}
                                .padding(horizontal=15.dp,vertical=18.dp),verticalAlignment=Alignment.CenterVertically){
                                CommunityAvatar(pictures[row.optString("id")]?:row.optString("avatar"),56)
                                Column(Modifier.weight(1f).padding(horizontal=14.dp)){
                                    Text(row.optString("title"),fontWeight=FontWeight.Bold,fontSize=21.sp,lineHeight=26.sp,color=Color.White,maxLines=2,overflow=TextOverflow.Ellipsis)
                                    Spacer(Modifier.height(4.dp))
                                    Text(if(row.optInt("mine")==1)"Ваш канал" else "Подписка",fontSize=13.sp,color=Color.LightGray)
                                }
                                Text("›",fontSize=30.sp,color=Color.LightGray)
                            }
                        }
                    }
                }
                if(form.isNotEmpty()){
                    val joining=form=="join"
                    val input=field.trim().lowercase()
                    val link=channelUri.matches(input)
                    val allowed=if(joining)link || input.matches(Regex("[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}")) else title.isNotBlank() && canCreate!=false
                    AlertDialog(onDismissRequest={if(!busy)form=""},title={Text(if(joining)"Вступить в канал" else "Создать канал")},text={
                        Column{
                            if(joining)OutlinedTextField(field,{field=it.take(160)},label={Text("Ссылка или код канала")},enabled=!busy,maxLines=4)
                            else if(canCreate==false)Text("Для создания нужен допуск L4. Ваш допуск L$clearance.")
                            else OutlinedTextField(title,{title=it.take(48)},label={Text("Название")},singleLine=true,enabled=!busy)
                            if(problem.isNotEmpty())Text(problem,Modifier.padding(top=8.dp))
                        }
                    },confirmButton={
                        TextButton(enabled=allowed && !busy,onClick={
                            if(joining && link){form="";field="";openAddress(input)}
                            else request(if(joining)"join:"+input else "create:"+encoded(title))
                        }){Text(if(!joining)"Создать" else if(link)"Открыть" else "Вступить")}
                    },dismissButton={TextButton(enabled=!busy,onClick={form="";problem=""}){Text("Отмена")}})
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

@Composable private fun ChannelMembers(uid:String,feedId:String,close:()->Unit){
    var rows by remember(feedId){mutableStateOf(emptyList<JSONObject>())}
    var cursor by remember(feedId){mutableLongStateOf(0L)}
    var next by remember(feedId){mutableLongStateOf(0L)}
    var attempt by remember{mutableIntStateOf(0)}
    var loading by remember{mutableStateOf(true)}
    var problem by remember{mutableStateOf("")}
    LaunchedEffect(feedId,cursor,attempt){
        loading=true
        problem=""
        try{
            val page=withContext(Dispatchers.IO){personnel(uid,null,"members:$feedId:$cursor")}
            val items=page.getJSONArray("items")
            rows=(rows+List(items.length()){items.getJSONObject(it)}).distinctBy{it.optString("username")}
            next=page.optLong("next")
        }catch(e:CancellationException){throw e}
        catch(e:Exception){problem=e.message?:"Не удалось загрузить список"}
        finally{loading=false}
    }
    AlertDialog(onDismissRequest=close,title={Text("Подписчики")},text={
        LazyColumn(Modifier.fillMaxWidth().heightIn(max=460.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            items(rows.size){i->
                val user=rows[i]
                val name=user.getString("username")
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    Box(Modifier.size(40.dp).background(Color(0xff383838),androidx.compose.foundation.shape.CircleShape),contentAlignment=Alignment.Center){
                        Text(name.take(2).uppercase(),fontWeight=FontWeight.Bold,color=Color.White)
                    }
                    Column{
                        Text("@"+name,fontWeight=FontWeight.Bold)
                        Text(when{
                            user.optInt("creator")==1->"Создатель"
                            !user.isNull("nickname")->"Помощник · "+user.getString("nickname")
                            else->"Подписчик"
                        },style=MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item{
                when{
                    loading->LinearProgressIndicator(Modifier.fillMaxWidth())
                    problem.isNotEmpty()->Column{Text(problem);TextButton(onClick={attempt++}){Text("Повторить")}}
                    next>0L->OutlinedButton(modifier=Modifier.fillMaxWidth(),onClick={cursor=next}){Text("Показать ещё")}
                    rows.isEmpty()->Text("Подписчиков нет")
                    else->Text("Всего · "+rows.size,style=MaterialTheme.typography.bodySmall)
                }
            }
        }
    },confirmButton={TextButton(onClick=close){Text("Назад")}})
}
