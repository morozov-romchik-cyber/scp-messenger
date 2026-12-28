package com.scp.messenger
import androidx.compose.ui.graphics.asImageBitmap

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
    if(limit == -2L){
        var failed by remember{mutableStateOf(false)}
        Column(Modifier.fillMaxSize().background(Color(0xFF090A0C)).systemBarsPadding()
            .verticalScroll(rememberScrollState()).padding(22.dp),verticalArrangement=Arrangement.Center){
            TerminalCode("SCP FOUNDATION  //  ACCESS")
            Text(tr("Сетевой аккаунт удалён"),color=Color.White,style=MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(12.dp))
            Text(tr("Войдите в другой аккаунт или зарегистрируйтесь. Данные других профилей сохранятся."),color=Color.LightGray)
            Spacer(Modifier.height(20.dp))
            Button(onClick={failed=runCatching{unlock()}.isFailure},modifier=Modifier.fillMaxWidth(),
                colors=ButtonDefaults.buttonColors(containerColor=Color.White,contentColor=Color.Black)){
                Text(tr("Вернуться ко входу"))
            }
            if(failed)Text(tr("Не удалось переключить аккаунт. Повторите попытку."),color=Color.White)
        }
        return
    }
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
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(22.dp),verticalArrangement=Arrangement.Center){
        TerminalCode("SCP FOUNDATION  //  ACCESS")
        Text(banLabel(limit),style=MaterialTheme.typography.titleLarge)
        Text(status)
        if(limit != -2L)Button(onClick={retry++}){Text(tr("Проверить доступ"))}
        if(limit != -2L)AppealDesk(uid)
    }
}

@Composable internal fun ChannelButton(uid:String,modifier:Modifier,staff:Boolean){
    var opened by remember {mutableStateOf(false)}
    TerminalKey("02  //  FEEDS",tr("Каналы"),modifier){opened=true}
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
    var preview by remember(id){mutableStateOf<JSONObject?>(null)}
    var totals by remember(id){mutableStateOf<JSONObject?>(null)}
    var raffle by remember(id){mutableStateOf(false)}
    var prizes by remember(id){mutableIntStateOf(1)}
    var price by remember(id){mutableIntStateOf(0)}
    var partner by remember(id){mutableStateOf("")}
    var tool by remember(id){mutableIntStateOf(-1)}
    var delayMinutes by remember(id){mutableStateOf("")}
    var variants by remember(id){mutableStateOf("")}
    var query by remember(id){mutableStateOf("")}
    var searching by remember(id){mutableStateOf(false)}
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
                if(result.optBoolean("pending")){
                    form="";field="";problem="Заявка отправлена. После одобрения откройте список каналов."
                }else if(result.has("preview"))preview=result.getJSONObject("preview")
                else if(result.has("totals"))totals=result.getJSONObject("totals")
                else if(action.startsWith("resolve:") || action.startsWith("follow:")){
                    feed=JSONObject().put("id",result.getString("feed")).put("title","Канал")
                }else if(action.startsWith("join:")){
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
                else {if(action.startsWith("post:") || action.startsWith("publish243:")){buttons=emptyList();photo=""
                    problem=if((delayMinutes.toIntOrNull()?:0)>0)"Пост запланирован через $delayMinutes мин." else ""
                    if(problem.isNotEmpty())android.widget.Toast.makeText(context,problem,android.widget.Toast.LENGTH_LONG).show()
                    variants="";delayMinutes="";tool=-1;raffle=false;prizes=1;price=0;partner="";if(field==submitted)field=""};title="";refresh++}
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
    LaunchedEffect(id,refresh){request(if(id==null)"feeds" else if(id.startsWith("@"))"resolve:"+id.drop(1) else "read:"+id)}
    val route by DirectoryRoute.changes.collectAsState()
    val initialRoute=remember{route}
    LaunchedEffect(route){
        if(route!=initialRoute){
            delay(1200)
            snapshotFlow{busy}.first{!it}
            if(!DirectoryRoute.offline)refresh++
        }
    }
    // DNS resolution may outlive a socket timeout. Discard late reads.
    LaunchedEffect(generation){
        if(reading || busy){
            delay(if(reading)6500L else 18000L)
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
            val visibleRows=if(id==null || query.isBlank())entries else entries.filter{ChannelPost.read(it.optString("body")).text.contains(query,true)}
            if(id!=null){
                var discussion by remember(id){mutableStateOf<Pair<Long,String>?>(null)}
                discussion?.let{target->
                    ChannelDiscussion(uid,id,profile?.optString("title")?:feed?.optString("title").orEmpty(),profile?.optInt("members")?:0,target.first,target.second){discussion=null;refresh++}
                }
                val owner=profile?.optInt("mine")==1
                val alias=profile?.optString("editor").orEmpty()
                val rights=profile?.optInt("rights",if(owner || alias.isNotBlank())3 else 0)?:0
                val verified=profile?.optJSONObject("policy")?.optInt("verified")==1
                val panel=Color(0xFF141414)
                Column(Modifier.fillMaxSize().background(panel)){
                    Row(Modifier.fillMaxWidth().padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
                        IconButton(onClick={back()}){Icon(Icons.Default.ArrowBack,"Назад",tint=Color.White)}
                        CommunityAvatar(profile?.optString("avatar").orEmpty())
                        Column(Modifier.weight(1f).clickable{show=true}.padding(6.dp)){
                            Text((profile?.optString("title") ?: preview?.optString("title") ?: feed?.optString("title").orEmpty())+if(verified)"  ✪" else "",color=Color.White,style=MaterialTheme.typography.titleMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
                            Text(profile?.let{"Подписчики · "+it.optInt("members")+"  ›"}?:"Профиль канала  ›",color=Color.LightGray,style=MaterialTheme.typography.bodySmall)
                        }
                        if(profile!=null)IconButton(onClick={discussion=0L to ""}){Icon(Icons.Default.Forum,"Чат канала",tint=Color.White)}
                        IconButton(onClick={searching=!searching;query=""}){Icon(Icons.Default.Search,"Поиск постов")}
                        IconButton(enabled=!busy && !reading,onClick={refresh++}){Icon(Icons.Default.Refresh,"Обновить",tint=Color.White)}
                    }
                    if(busy || reading)LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(problem.isNotEmpty())Text(problem,Modifier.padding(10.dp),color=Color.White)
                    preview?.let{card->
                        Button(enabled=!busy,onClick={request("follow:"+id.drop(1))},modifier=Modifier.fillMaxWidth().padding(12.dp)){
                            Text(if(card.optString("mode")=="request")"Подать заявку" else "Подписаться")
                        }
                    }
                    if(searching)OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),singleLine=true,placeholder={Text(tr("Поиск по последним 30 постам"))})
                    val pinned=visibleRows.firstOrNull{it.optInt("pinned")==1}
                    val timeline=androidx.compose.foundation.lazy.rememberLazyListState()
                    LaunchedEffect(linkedAddress,entries){
                        val destination=linkedAddress?.substringAfter("?post=","")?.toLongOrNull()
                        if(destination!=null && entries.isNotEmpty() && profile!=null){
                            val pos=entries.indexOfFirst{it.optLong("pid")==destination}
                            if(pos>=0)timeline.scrollToItem(pos) else problem="Пост не найден среди последних публикаций"
                        }
                    }
                    if(pinned!=null)Text("📌 "+ChannelPost.read(pinned.optString("body")).text,Modifier.fillMaxWidth().clickable{scope.launch{timeline.animateScrollToItem(0)}}.padding(9.dp),maxLines=1,overflow=TextOverflow.Ellipsis)
                    if(needsInvite)Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        Text(tr("Приглашение в канал"),fontSize=21.sp,fontWeight=FontWeight.Bold,color=Color.White)
                        OutlinedTextField(invitation,{invitation=it.trim()},singleLine=true,label={Text(tr("Код канала"))})
                        Button(enabled=!busy && !reading && invitation.lowercase().matches(Regex("[a-f0-9-]{36}")),
                            onClick={request("join:"+invitation.lowercase()+":"+id)}){Text(tr("Вступить"))}
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black)){
                        Icon(
                            painterResource(R.drawable.scp_logo), contentDescription=null,
                            tint=Color.White.copy(alpha=0.20f),
                            modifier=Modifier.align(Alignment.Center).sizeIn(maxWidth=300.dp,maxHeight=300.dp).fillMaxWidth(0.78f).aspectRatio(1f)
                        )
                        if(visibleRows.isEmpty() && profile!=null && !busy)
                            Text(tr("Публикаций пока нет"),Modifier.align(Alignment.BottomCenter).padding(bottom=18.dp).background(panel,RoundedCornerShape(18.dp)).padding(12.dp),color=Color.White)
                        val date=remember{java.text.SimpleDateFormat("dd MMM yyyy",java.util.Locale.getDefault())}
                        val time=remember{java.text.SimpleDateFormat("HH:mm",java.util.Locale.getDefault())}
                        LazyColumn(Modifier.fillMaxSize(),state=timeline,reverseLayout=true,contentPadding=PaddingValues(12.dp)){
                            items(visibleRows.size){i->
                                val row=visibleRows[i]
                                val stamp=java.util.Date(row.optLong("stamp"))
                                val day=date.format(stamp)
                                val name=if(row.isNull("byline"))"Создатель" else row.optString("byline")
                                val post=remember(row){ChannelPost.read(row.optString("body"))}
                                val body=post.text
                                var menuOpen by remember(id,row.optLong("pid")){mutableStateOf(false)}
                                val shape=RoundedCornerShape(14.dp,14.dp,if(post.buttons.isEmpty())14.dp else 4.dp,4.dp)
                                Column(Modifier.fillMaxWidth().padding(vertical=4.dp)){
                                    if(i==visibleRows.lastIndex || date.format(java.util.Date(visibleRows[i+1].optLong("stamp")))!=day)
                                        Text(day,Modifier.align(Alignment.CenterHorizontally).padding(vertical=8.dp).background(panel,RoundedCornerShape(14.dp)).padding(horizontal=12.dp,vertical=5.dp),color=Color.White,style=MaterialTheme.typography.labelSmall)
                                    Row(Modifier.widthIn(max=460.dp).fillMaxWidth(.96f),verticalAlignment=Alignment.Bottom){
                                        Column(Modifier.weight(1f)){
                                            Column(Modifier.fillMaxWidth().clip(shape).background(Color(0xff101114))
                                                .pointerInput(body,row.optLong("pid")){detectTapGestures(onTap={menuOpen=true},onLongPress={menuOpen=true})}){
                                                if(!row.isNull("cover"))PostCover(uid,row.getString("cover"))
                                                Column(Modifier.fillMaxWidth().padding(start=11.dp,end=11.dp,top=8.dp)){
                                                    Text(profile?.optString("title")?:feed?.optString("title").orEmpty(),fontSize=14.sp,color=Color(0xffa5cfff),fontWeight=FontWeight.Bold)
                                                    MessageText(body,Modifier.padding(top=4.dp,bottom=2.dp),color=Color.White,fontSize=15.sp)
                                                    
                                                }
                                                if(row.optInt("locked")>0){
                                                    val cost=row.optInt("locked")
                                                    var confirm by remember(row.optString("token")){mutableStateOf(false)}
                                                    Button(enabled=!busy,onClick={confirm=true}){Text("Открыть за $cost SC")}
                                                    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text(tr("Открыть публикацию?"))},text={Text("$cost SCP Credits будут переведены владельцу канала. Для чтения нужна действующая подписка.")},
                                                        confirmButton={TextButton(enabled=!busy,onClick={confirm=false;request("unlock243:"+id+":"+row.getString("token")+":"+cost)}){Text("Купить за $cost SC")}},
                                                        dismissButton={TextButton(onClick={confirm=false}){Text(tr("Отмена"))}})
                                                }else if(row.has("pid"))key(id,row.optLong("pid")){
                                                    InteractionBar(uid,id,row,owner || (rights and 2)!=0,owner,{if(!busy)refresh++},menuOpen,{menuOpen=it},time.format(stamp),name,{discussion=row.getLong("pid") to body})
                                                }
                                            }
                                            PostKeyboard(post.buttons,openAddress)
                                        }
                                        var forwardPost by remember(id,row.optLong("pid")){mutableStateOf(false)}
                                        IconButton(enabled=row.optInt("locked")==0,onClick={forwardPost=true},modifier=Modifier.size(40.dp)){
                                            Icon(Icons.Default.Forward,"Переслать",Modifier.size(16.dp),tint=Color(0xffc3cbd5))
                                        }
                                        if(forwardPost)PostActions220(uid,id,row,{forwardPost=false},{},forwardNow=true)
                                    }
                                }
                            }
                        }
                    }
                    if((rights and 1)!=0){
                        val payload=ChannelPost(field,buttons).wire()
                        val choices=variants.lines().map{it.trim()}.filter{it.isNotEmpty()}
                        val mins=if(delayMinutes.isEmpty())0 else delayMinutes.toIntOrNull()?:-1
                        val validOptions=(partner.isEmpty() || partner.matches(Regex("[a-z][a-z0-9_-]{2,31}"))) && mins in 0..43200 && (choices.isEmpty() || choices.size in 2..6 && choices.distinct().size==choices.size && choices.all{it.length<=40})
                        val advanced=price>0 || (raffle && prizes>1)
                        val incompatible=price>0 && (!owner || photo.isNotBlank() || choices.isNotEmpty() || raffle || partner.isNotEmpty())
                        val unsupported=advanced && profile?.optBoolean("channels243")!=true
                        if(incompatible)Text(tr("Платный пост доступен владельцу без фото, опроса, розыгрыша и второго канала."),color=Color.White)
                        if(unsupported)Text(tr("Нужно обновить сервер каналов до 0.2.4.3"),color=Color.White)
                        val extra=if(price==0 && mins==0 && choices.isEmpty() && !raffle && partner.isEmpty())"" else "opts"+encoded(JSONObject().put("price",price).put("prizes",if(raffle)prizes else 1).put("raffle",raffle).put("partner",partner).put("delay",mins).put("choices",org.json.JSONArray(choices)).toString())+":"
                        val activeTools=buildMap<Int,String>{
                            if(choices.isNotEmpty())put(2,"Опрос · "+choices.size)
                            if(raffle)put(3,"Призовых мест · $prizes")
                            if(price>0)put(6,"$price SC")
                            if(mins>0)put(4,"Через $mins мин")
                            if(partner.isNotEmpty())put(5,"@$partner")
                        }
                        if(tool in 2..6)ConfigurePost(tool,when(tool){2->variants;3->if(raffle)prizes.toString() else "";6->if(price>0)price.toString() else "";4->delayMinutes;else->partner},{tool=-1}){value->
                            when(tool){
                                2->variants=value
                                3->{raffle=value.isNotEmpty();prizes=value.toIntOrNull()?:1}
                                6->price=value.toIntOrNull()?:0
                                4->delayMinutes=value
                                5->partner=value
                            }
                            tool=-1
                        }
                        if(activeTools.isNotEmpty())ActiveTools(activeTools){if(!busy)tool=it}
                        val ready=!unsupported && !incompatible && validOptions && !busy && !processing && field.isNotBlank() && payload.length<=400
                        if(processing)LinearProgressIndicator(Modifier.fillMaxWidth())
                        if(photo.isNotEmpty())Row(Modifier.padding(6.dp),verticalAlignment=Alignment.CenterVertically){
                            PostCover(uid,"",photo,Modifier.width(90.dp).heightIn(max=96.dp))
                            TextButton(enabled=!busy,onClick={photo=""}){Text(tr("Убрать фото"))}
                        }
                        if(editButtons)PostEditor(buttons,field,{editButtons=false}){buttons=it;editButtons=false}
                        if(buttons.isNotEmpty() || payload.length>=350)
                            Text("Кнопки · "+buttons.size+"     "+payload.length+" / 400",Modifier.padding(horizontal=12.dp),color=Color.LightGray,style=MaterialTheme.typography.labelSmall)
                        Row(Modifier.fillMaxWidth().padding(8.dp),verticalAlignment=Alignment.CenterVertically){
                            var attach by remember{mutableStateOf(false)}
                            Box{
                                IconButton(enabled=!busy,onClick={attach=true}){Icon(Icons.Default.AttachFile,"Вложения и параметры поста",tint=Color.White)}
                                if(attach)PostTools(activeTools.keys + (if(photo.isNotEmpty())setOf(0)else emptySet()) + (if(buttons.isNotEmpty())setOf(1)else emptySet()),{attach=false}){n->
                                    attach=false
                                    when(n){
                                        0->if(!processing)pickPhoto.launch("image/*")
                                        1->editButtons=true
                                        else->tool=n
                                    }
                                }
                            }
                            OutlinedTextField(field,{if(it.length<=400)field=it},modifier=Modifier.weight(1f),maxLines=4,
                                shape=RoundedCornerShape(25.dp),placeholder={Text(tr("Публикация…"))})
                            IconButton(enabled=ready,onClick={request((if(advanced)"publish243:" else "post:")+id+":"+extra+(if(photo.isEmpty())"" else photo+":")+encoded(payload))}){
                                Icon(Icons.Default.Send,"Опубликовать",tint=if(!ready)Color.Gray else Color.White)
                            }
                        }
                    }else if(!needsInvite && preview==null)Text(if(profile!=null)"Только чтение" else if(busy || reading)"Загрузка…" else "Обновите канал",
                        Modifier.align(Alignment.CenterHorizontally).padding(16.dp),color=Color.LightGray)
                }
                if(membersOpen)ChannelMembers(uid,id,owner,{who,label->membersOpen=false;request("editor:$id:$who:"+encoded(label))}){membersOpen=false}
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
                            ChannelSettings218(id,p,owner,busy,totals,::request)
                            if(owner)Dashboard243(id,p,entries,totals,busy,::request)
                            if(owner)BotBinding(uid,id)
                            HorizontalDivider()
                            Button(modifier=Modifier.fillMaxWidth(),onClick={
                                if(android.os.SystemClock.elapsedRealtime()<deadline)copyMessage(context,"scp://channel/"+id+"?invite="+p.optString("code")) else refresh++
                            }){Text(tr("Скопировать приглашение"))}
                            Text("Действует до "+fmt.format(java.util.Date(p.optLong("expires"))),style=MaterialTheme.typography.bodySmall)
                            TextButton(onClick={if(android.os.SystemClock.elapsedRealtime()<deadline)copyMessage(context,p.optString("code")) else refresh++}){Text(tr("Скопировать код канала"))}
                            androidx.compose.foundation.text.selection.SelectionContainer{Text(p.optString("code"),fontFamily=androidx.compose.ui.text.font.FontFamily.Monospace)}
                            TextButton(onClick={copyMessage(context,"scp://channel/"+id)}){Text(tr("Ссылка для подписчиков"))}
                            if(!owner && alias.isNotBlank())Text("Ваша подпись · Помощник · "+alias)
                            if(owner){
                                HorizontalDivider()
                                Text("Пригласить в канал «"+feed?.optString("title")+"»")
                                Text(tr("Введите код SCP- из профиля получателя. В SCP-Helper он сможет принять или отклонить приглашение в течение 24 часов."))
                                OutlinedTextField(agent,{agent=it.trim().uppercase().take(20)},enabled=!busy,singleLine=true,label={Text(tr("Личный код получателя"))})
                                OutlinedButton(enabled=!busy && agent.matches(Regex("SCP-[A-F0-9]{16}")),onClick={request("offer:$id:$agent")}){Text(tr("Пригласить через SCP-Helper"))}
                                HorizontalDivider(Modifier.padding(vertical=10.dp))
                                Text(tr("Помощники канала"),style=MaterialTheme.typography.titleMedium)
                                Text(tr("Помощник может публиковать записи. Укажите ник подписчика и подпись для его новых публикаций."))
                                OutlinedTextField(handle,{handle=it.trim().removePrefix("@").lowercase().take(32)},label={Text(tr("@ник подписчика"))},singleLine=true)
                                OutlinedTextField(nickname,{nickname=it.take(32)},label={Text(tr("Прозвище"))},singleLine=true)
                                val valid=handle.matches(Regex("[a-z0-9_]{3,32}"))
                                Button(enabled=!busy && valid && nickname.isNotBlank(),onClick={request("editor:$id:$handle:"+encoded(nickname))}){Text(tr("Назначить или переименовать"))}
                                profile?.optJSONArray("editors")?.let{arr->
                                    for(i in 0 until arr.length()){
                                        val person=arr.optJSONObject(i)?:continue
                                        val name=person.optString("username")
                                        Row{
                                            TextButton(enabled=!busy,onClick={handle=name;nickname=person.optString("nickname")},modifier=Modifier.weight(1f)){Text("@"+name+" · "+person.optString("nickname"))}
                                            TextButton(enabled=!busy,onClick={request("editor:$id:$name:-")}){Text(tr("Снять"))}
                                        }
                                        val bits=person.optInt("rights",3)
                                        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                                            for(bit in listOf(1,2))FilterChip(selected=(bits and bit)!=0,enabled=!busy&&!reading,onClick={request("rights:$id:$name:"+(bits xor bit))},label={Text(if(bit==1)"Посты" else "Закрепление")})
                                        }
                                    }
                                }
                            }
                        }
                    }
                },confirmButton={Column{
                    if(problem.isNotEmpty())Text(problem)
                    TextButton(onClick={show=false}){Text(tr("Закрыть"))}
                }})
            }else{
                Column(Modifier.fillMaxSize().background(Color.Black)){
                    Row(Modifier.fillMaxWidth().background(Color(0xff121212)).padding(vertical=9.dp,horizontal=4.dp),verticalAlignment=Alignment.CenterVertically){
                        IconButton(onClick={back()}){Icon(Icons.Default.ArrowBack,"Назад",tint=Color.White)}
                        Text(tr("Каналы"),Modifier.weight(1f),fontSize=24.sp,fontWeight=FontWeight.Bold,color=Color.White)
                        Box{
                            IconButton(onClick={menu=true},enabled=!busy){Icon(Icons.Default.MoreVert,"Действия с каналами",tint=Color.White)}
                            DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
                                DropdownMenuItem(text={Text(tr("Вступить по ссылке или коду"))},onClick={menu=false;field="";form="join";problem=""})
                                DropdownMenuItem(text={Text(tr("Создать канал"))},onClick={menu=false;form="create";problem=""})
                                DropdownMenuItem(text={Text(tr("Обновить"))},enabled=!reading,onClick={menu=false;refresh++})
                            }
                        }
                    }
                    if(busy || reading)LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(problem.isNotEmpty() && form.isEmpty())Text(problem,Modifier.padding(16.dp),color=Color.LightGray)
                    if(visibleRows.isEmpty() && !reading && problem.isEmpty())
                        Text(tr("Пока нет каналов. Нажмите ⋮, чтобы вступить или создать канал."),Modifier.padding(22.dp),color=Color.LightGray)
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(),contentPadding=PaddingValues(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        items(visibleRows.size){ i->
                            val row=visibleRows[i]
                            val shape=RoundedCornerShape(18.dp)
                            Row(Modifier.fillMaxWidth().background(Color(0xff141414),shape).border(1.dp,Color(0xff414141),shape)
                                .clickable(enabled=!busy){generation++;reading=false;field="";feed=row}
                                .padding(horizontal=15.dp,vertical=18.dp),verticalAlignment=Alignment.CenterVertically){
                                CommunityAvatar(pictures[row.optString("id")]?:row.optString("avatar"),56)
                                Column(Modifier.weight(1f).padding(horizontal=14.dp)){
                                    Text(row.optString("title")+(if(row.optInt("verified")==1)"  ✪" else ""),fontWeight=FontWeight.Bold,fontSize=21.sp,lineHeight=26.sp,color=Color.White,maxLines=2,overflow=TextOverflow.Ellipsis)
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
                            if(joining)OutlinedTextField(field,{field=it.take(160)},label={Text(tr("Ссылка или код канала"))},enabled=!busy,maxLines=4)
                            else if(canCreate==false)Text("Для создания нужен допуск L4. Ваш допуск L$clearance.")
                            else OutlinedTextField(title,{title=it.take(48)},label={Text(tr("Название"))},singleLine=true,enabled=!busy)
                            if(problem.isNotEmpty())Text(problem,Modifier.padding(top=8.dp))
                        }
                    },confirmButton={
                        TextButton(enabled=allowed && !busy,onClick={
                            if(joining && link){form="";field="";openAddress(input)}
                            else request(if(joining)"join:"+input else "create:"+encoded(title))
                        }){Text(if(!joining)"Создать" else if(link)"Открыть" else "Вступить")}
                    },dismissButton={TextButton(enabled=!busy,onClick={form="";problem=""}){Text(tr("Отмена"))}})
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
    Text(tr("Локальная корзина • 24 часа"))
    Text(tr("После включения удалённые тексты с этого устройства доступны здесь. Без передачи на сервер. Видны последние 100 записей."))
    Switch(trash,{trash=it;prefs.edit().putBoolean("trash",it).apply()})
    fun load(clear:Boolean){
        val session=RelaySession.current()?.takeIf {it.uid==uid} ?: return
        scope.launch{
            runCatching{withContext(Dispatchers.IO){LocalStore(context,session.dbKey).use {it.trash(clear)}}}.onSuccess{
                rows=it;result="Записей — "+it.size
            }.onFailure{result="Ошибка чтения"}
        }
    }
    TextButton(onClick={load(false)}){Text(tr("Посмотреть удалённые сообщения"))}
    Text(result)
    if(owner)OutlinedButton(onClick={phrase="";confirmation=true}){Text(tr("Глобальная очистка переписки"))}
    if(confirmation)AlertDialog(onDismissRequest={confirmation=false},title={Text(tr("Очистить переписку у всех?"))},text={
        Column {
            Text(tr("Удалятся очереди сервера, публикации и история чатов на обновлённых устройствах после подключения. Избранное, внешние оригиналы и копии останутся. Действие необратимо. Введите УДАЛИТЬ ВСЁ."))
            OutlinedTextField(phrase,{phrase=it})
        }
    },confirmButton={TextButton(enabled=phrase=="УДАЛИТЬ ВСЁ",onClick={
        confirmation=false
        scope.launch {
            result=runCatching {withContext(Dispatchers.IO){personnel(uid,null,"wipe")};"Очистка запущена"}.getOrElse{it.message.orEmpty()}
        }
    }){Text(tr("Удалить"))}},dismissButton={TextButton(onClick={confirmation=false}){Text(tr("Отмена"))}})
    rows.forEach{Text(it);HorizontalDivider()}
}

@Composable private fun ChannelMembers(uid:String,feedId:String,owner:Boolean,appoint:(String,String)->Unit,close:()->Unit){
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
    var filter by remember{mutableStateOf("")}
    var chosen by remember{mutableStateOf("")}
    var label by remember{mutableStateOf("")}
    val matches=rows.filter{it.optString("username").contains(filter.removePrefix("@"),true)}
    if(chosen.isNotBlank())AlertDialog(onDismissRequest={chosen=""},title={Text("Помощник @$chosen")},text={OutlinedTextField(label,{label=it.take(32)},label={Text(tr("Прозвище"))},singleLine=true)},confirmButton={TextButton(enabled=label.isNotBlank(),onClick={appoint(chosen,label)}){Text(tr("Назначить"))}},dismissButton={TextButton(onClick={chosen=""}){Text(tr("Отмена"))}})
    AlertDialog(onDismissRequest=close,title={Text(tr("Подписчики"))},text={
        LazyColumn(Modifier.fillMaxWidth().heightIn(max=460.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            item{OutlinedTextField(filter,{filter=it},singleLine=true,label={Text(tr("Поиск по загруженным"))})}
            items(matches.size){i->
                val user=matches[i]
                val name=user.getString("username")
                Row(Modifier.fillMaxWidth().clickable(enabled=owner && user.optInt("creator")!=1){chosen=name;label=if(user.isNull("nickname"))name else user.optString("nickname")},verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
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
                    problem.isNotEmpty()->Column{Text(problem);TextButton(onClick={attempt++}){Text(tr("Повторить"))}}
                    next>0L->OutlinedButton(modifier=Modifier.fillMaxWidth(),onClick={cursor=next}){Text(tr("Показать ещё"))}
                    rows.isEmpty()->Text(tr("Подписчиков нет"))
                    else->Text("Всего · "+rows.size,style=MaterialTheme.typography.bodySmall)
                }
            }
        }
    },confirmButton={TextButton(onClick=close){Text(tr("Назад"))}})
}

@Composable private fun InteractionBar(uid:String,feed:String,row:JSONObject,manage:Boolean,creator:Boolean,refresh:()->Unit,menuOpen:Boolean,toggle:(Boolean)->Unit,clock:String,byline:String,discuss:()->Unit){
    val scope=rememberCoroutineScope()
    val ctx=LocalContext.current
    val prefix="social:$feed:"+row.getLong("pid")+":"
    var viewing by remember{mutableStateOf(false)}
    var pending by remember{mutableStateOf(false)}
    LaunchedEffect(prefix){
        if(row.optInt("seen")==0){
            delay(650)
            viewing=runCatching{withContext(Dispatchers.IO){personnel(uid,null,prefix+"view")};true}.getOrDefault(false)
        }
    }
    fun submit(cmd:String){
        if(pending)return
        pending=true
        scope.launch{
            try{
                withContext(Dispatchers.IO){personnel(uid,null,prefix+cmd)}
                refresh()
            }catch(e:CancellationException){throw e}
            catch(e:Exception){android.widget.Toast.makeText(ctx,e.message?:"Ошибка сети",android.widget.Toast.LENGTH_SHORT).show()}
            finally{pending=false}
        }
    }
    if(menuOpen)PostActions220(uid,feed,row,{toggle(false)},{cmd->if(cmd=="thread")discuss() else submit(cmd)},manage)
    if(row.optInt("raffle")==1){
        var confirm by remember{mutableStateOf(false)}
        Row(Modifier.fillMaxWidth().padding(horizontal=10.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
            Icon(Icons.Default.CardGiftcard,null,Modifier.size(17.dp),tint=Color(0xffffc778))
            Text(tr("  Розыгрыш"),Modifier.weight(1f),fontWeight=FontWeight.SemiBold,color=Color(0xffffc778),fontSize=14.sp)
            Text("Участников · "+row.optInt("participants"),fontSize=12.sp,color=Color.LightGray)
        }
        if(!row.isNull("winner"))Text("Победители · @"+row.optString("winner"),color=Color.White)
        else{
            val entered=row.optInt("entered")==1
            Button(enabled=!pending&&!entered,onClick={submit("enter")},modifier=Modifier.fillMaxWidth().padding(horizontal=9.dp),colors=ButtonDefaults.buttonColors(containerColor=Color(0xffffcf85),contentColor=Color.Black),contentPadding=PaddingValues(6.dp)){Text(if(entered)"Вы участвуете" else "Участвовать",fontSize=14.sp)}
            val places=row.optInt("prizes",1)
            Text("Призовых мест · $places",color=Color.LightGray,fontSize=12.sp)
            if(creator)TextButton(enabled=!pending && row.optInt("participants")>=places,onClick={confirm=true}){Text(tr("Выбрать победителя"))}
            if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text(tr("Завершить розыгрыш?"))},text={Text("Сервер случайно распределит призовые места ($places). Переиграть нельзя.")},confirmButton={TextButton(onClick={confirm=false;submit("draw")}){Text(tr("Завершить"))}},dismissButton={TextButton(onClick={confirm=false}){Text(tr("Отмена"))}})
        }
    }
    val poll=remember(row){if(row.isNull("choices"))null else org.json.JSONArray(row.getString("choices"))}
    if(poll!=null){
        val total=(1..poll.length()).sumOf{n->row.optInt("v$n")}
        Column(Modifier.fillMaxWidth().padding(horizontal=10.dp,vertical=4.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
            Text("ОПРОС   /   Голосов · $total",color=Color(0xffc9b9ff),fontSize=11.sp)
            for(i in 1..poll.length()){
                val chosen=row.optInt("mineVote")==i
                val fraction=row.optInt("v$i").toFloat()/total.coerceAtLeast(1)
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(Color(0xff21232e)).clickable(enabled=!pending){submit("vote$i")}){
                    Box(Modifier.matchParentSize()){Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f,1f)).background(if(chosen)Color(0xff55468c)else Color(0xff34394e)))}
                    Row(Modifier.fillMaxWidth().padding(horizontal=10.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically){
                        Text((if(chosen)"✓  " else "")+poll.getString(i-1),Modifier.weight(1f),fontSize=14.sp,color=Color.White)
                        Text("  "+kotlin.math.round(fraction*100).toInt()+"%",fontSize=12.sp,color=Color.LightGray)
                    }
                }
            }
        }
    }
    val used=(1..3).filter{row.optInt("r$it")>0}
    Row(Modifier.fillMaxWidth().padding(horizontal=10.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp)){
            if(used.isEmpty())Text(byline,color=Color(0xff939eaf),fontSize=11.sp,maxLines=1)
            used.forEach{n->
                val active=row.optInt("mineReaction")==n
                val icon=listOf("❤️","🔥","👍")[n-1]
                Text(icon+" "+row.optInt("r$n"),Modifier.clip(RoundedCornerShape(18.dp)).background(if(active)Color(0xff455f79) else Color(0xff25272b)).clickable(enabled=!pending){submit("react"+if(active)0 else n)}.padding(horizontal=10.dp,vertical=6.dp),color=Color.White,fontSize=14.sp)
            }
        }
        Icon(Icons.Default.Visibility,"Просмотры",Modifier.size(16.dp),tint=Color.Gray)
        Text(" "+(row.optInt("views")+if(viewing && row.optInt("seen")==0)1 else 0)+"  "+clock,color=Color.LightGray,fontSize=12.sp)
    }
    HorizontalDivider(color=Color(0xff33363b))
    Row(Modifier.fillMaxWidth().clickable{discuss()}.padding(horizontal=10.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
        val names=row.optString("commenters").takeUnless{it=="null"}.orEmpty().split(",").filter{it.isNotBlank()}.take(3)
        if(names.isEmpty())Icon(Icons.Default.ChatBubbleOutline,null,Modifier.size(20.dp),tint=Color(0xffabc8e4))
        else Row(horizontalArrangement=Arrangement.spacedBy((-5).dp)){
            names.forEachIndexed{i,n->Box(Modifier.size(22.dp).background(listOf(Color(0xff406589),Color(0xff655892),Color(0xff467c72))[i],RoundedCornerShape(50)).border(1.dp,Color.Black,RoundedCornerShape(50)),contentAlignment=Alignment.Center){Text(n.take(1).uppercase(),color=Color.White,fontSize=12.sp)}}
        }
        val count=row.optInt("replies")
        val label=when{
            count==0->"Комментировать"
            count%100 in 11..14->"$count комментариев"
            count%10==1->"$count комментарий"
            count%10 in 2..4->"$count комментария"
            else->"$count комментариев"
        }
        Text(label,Modifier.weight(1f).padding(start=10.dp),color=Color(0xffabc8e4),fontSize=13.sp)
        Icon(Icons.Default.ChevronRight,null,tint=Color(0xffabc8e4))
    }
}

@Composable private fun ChannelDiscussion(uid:String,feed:String,title:String,count:Int,initial:Long,source:String,close:()->Unit){
    var pid by remember{mutableLongStateOf(initial)}
    var quote by remember{mutableStateOf(source)}
    val ctx243=LocalContext.current
    var searching by remember(pid){mutableStateOf(false)}
    var phrase by remember(pid){mutableStateOf("")}
    var comments by remember(pid){mutableStateOf(emptyList<JSONObject>())}
    var moderation by remember(feed){mutableStateOf(JSONObject())}
    val strikes=moderation.optInt("strikes")
    val threshold=moderation.optInt("limit",3).coerceIn(1,10)
    val modNote=moderation.optString("notice")
    val restriction=moderation.optString("kind","")
    val drafts=remember{mutableStateMapOf<Long,String>()}
    val draft=drafts[pid].orEmpty()
    val scope=rememberCoroutineScope()
    val scroll=androidx.compose.foundation.lazy.rememberLazyListState()
    var pending by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    var loaded by remember(pid){mutableStateOf(false)}
    fun load(post:Boolean=false){
        if(pending)return
        val target=pid
        val text=drafts[target].orEmpty().trim()
        if(post && text.isBlank())return
        val command=if(post)(if(target==0L)"say" else "comment")+staffText(text) else if(target==0L)"room" else "thread"
        pending=true
        scope.launch{
            try{
                val response=withContext(Dispatchers.IO){personnel(uid,null,"social:$feed:$target:$command")}
                val arr=response.getJSONArray("comments")
                moderation=response.optJSONObject("moderation")?:JSONObject()
                if(target==pid){
                    comments=List(arr.length()){arr.getJSONObject(it)}
                    loaded=true
                    error=""
                    if(post){if(drafts[target]?.trim()==text)drafts.remove(target);if(comments.isNotEmpty())scroll.scrollToItem(0)}
                }
            }catch(e:CancellationException){throw e}
            catch(e:Exception){error=e.message?:"Не удалось открыть обсуждение";comments=emptyList();loaded=false}
            finally{pending=false}
        }
    }
    LaunchedEffect(pid){
        scroll.scrollToItem(0)
        load()
        while(isActive){delay(20000);if(error.isEmpty())load()}
    }
    ChatWindow(close){
        Column(Modifier.fillMaxSize().background(Color(0xff0b0d10))){
            Row(Modifier.fillMaxWidth().background(Color.Black),verticalAlignment=Alignment.CenterVertically){
                IconButton(onClick=close){Icon(Icons.Default.ArrowBack,"Назад")}
                Column(Modifier.weight(1f)){
                    Text("$title · чат",color=Color.White,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
                    Text("Участников · $count",fontSize=12.sp,color=Color.LightGray)
                }
                IconButton(onClick={searching=!searching;phrase=""}){Icon(Icons.Default.Search,"Поиск в обсуждении")}
                IconButton(onClick={load()},enabled=!pending){Icon(Icons.Default.Refresh,"Обновить")}
            }
            val filtered=remember(comments,phrase){comments.filter{row->
                phrase.isBlank() || row.optString("body").contains(phrase.trim(),true) ||
                    row.optString("username").contains(phrase.trim().removePrefix("@"),true)
            }}
            if(searching)OutlinedTextField(phrase,{phrase=it.take(100)},Modifier.fillMaxWidth().padding(8.dp),singleLine=true,
                label={Text("По тексту или @нику · "+filtered.size+" из "+comments.size)})
            if(pid!=0L){
                Row(Modifier.fillMaxWidth().background(Color(0xff18222d)).padding(start=12.dp),verticalAlignment=Alignment.CenterVertically){
                    Text(quote.ifBlank{"Публикация"},Modifier.weight(1f),maxLines=2,overflow=TextOverflow.Ellipsis,color=Color(0xffb7d8f9),fontSize=14.sp)
                    TextButton(enabled=!pending,onClick={pid=0L}){Text(tr("Весь чат"))}
                }
            }else if(initial!=0L)TextButton(enabled=!pending,onClick={pid=initial;quote=source}){Text(tr("К исходной публикации"))}
            if(pending)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(error.isNotEmpty())Text(error,Modifier.padding(12.dp),color=Color(0xffffa5a5))
            if(modNote.isNotBlank())Text(modNote,Modifier.fillMaxWidth().background(Color(0xff17293b)).padding(12.dp),color=Color(0xffb7d8f9))
            androidx.compose.animation.AnimatedVisibility(visible=strikes>0){
                val accent=if(strikes<threshold)Color(0xffffc675) else Color(0xffff9292)
                Column(Modifier.fillMaxWidth().padding(10.dp).background(Color(0xff211e22),RoundedCornerShape(16.dp)).padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                    Text("Бот-модератор  ·  Предупреждения $strikes/$threshold",color=accent,fontWeight=FontWeight.Bold)
                    Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){
                        repeat(threshold){Box(Modifier.weight(1f).height(4.dp).background(if(it<strikes)accent else Color.DarkGray,RoundedCornerShape(3.dp)))}
                    }
                    val until=moderation.optLong("until_ms")
                    val expiry=if(until>0)"до "+java.text.SimpleDateFormat("dd.MM.yyyy HH:mm",java.util.Locale.getDefault()).format(java.util.Date(until)) else "бессрочно"
                    Text(when(restriction){
                        "mute"->"Мут $expiry · доступно только чтение"
                        "ban"->"Бан в обсуждении $expiry"
                        else->moderation.optString("reason","Предупреждение")+" · до ограничения осталось ${(threshold-strikes).coerceAtLeast(1)}"
                    },fontSize=13.sp,color=Color.White)
                    if(modNote.isBlank()&&moderation.optBoolean("rejected"))Text(tr("Сообщение удалено до публикации"),color=accent,fontSize=12.sp)
                }
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xff111923),Color(0xff090b10)))),state=scroll,reverseLayout=true,contentPadding=PaddingValues(10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                if(loaded && restriction!="ban" && comments.isEmpty())item{
                    Column(Modifier.fillMaxWidth().padding(vertical=36.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)){
                        Icon(Icons.Default.Forum,null,Modifier.size(42.dp).background(Color(0xff233344),RoundedCornerShape(16.dp)).padding(10.dp),tint=Color(0xffacd1fa))
                        Text(if(pid==0L)"Чат канала" else "Пока нет комментариев",fontWeight=FontWeight.SemiBold,fontSize=16.sp)
                        Text(if(pid==0L)"Начните разговор с подписчиками" else "Ваш ответ появится и в чате канала",fontSize=13.sp,color=Color.LightGray)
                    }
                }
                items(filtered.size){i->
                    val r=filtered[i]
                    val mine=r.optInt("mine")==1
                    val user=if(r.isNull("username"))"Участник" else "@"+r.getString("username")
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=if(mine)Arrangement.End else Arrangement.Start){
                        Column(Modifier.widthIn(max=280.dp).background(if(mine)Color(0xff354c64)else Color(0xff1a1d22),RoundedCornerShape(14.dp)).padding(11.dp)){
                            Text(user,color=Color(0xffabd6ff),fontWeight=FontWeight.SemiBold,fontSize=14.sp)
                            Row{
                                TextButton(enabled=!pending && restriction.isEmpty(),onClick={
                                    val prefix="↪ "+user+" «"+r.optString("body").replace("\n"," ").take(45)+"»\n"
                                    if((prefix+draft).length<=200)drafts[pid]=prefix+draft
                                    else android.widget.Toast.makeText(ctx243,"Сократите черновик для цитаты",0).show()
                                }){Text(tr("Ответить"))}
                                TextButton(onClick={copyMessage(ctx243,r.optString("body"))}){Text(tr("Копировать"))}
                            }
                            if(r.optLong("pid")>0){
                                val preview=ChannelPost.read(r.optString("quote")).text.ifBlank{"Публикация"}
                                Text(preview,Modifier.fillMaxWidth().background(Color(0x33000000)).clickable(enabled=!pending){quote=preview;pid=r.getLong("pid")}.padding(8.dp),maxLines=2,overflow=TextOverflow.Ellipsis,color=Color(0xffabc8e4),fontSize=13.sp)
                            }
                            MessageText(r.optString("body"),color=Color.White,fontSize=15.sp)
                            Text(java.text.SimpleDateFormat("dd.MM  HH:mm",java.util.Locale.getDefault()).format(java.util.Date(r.optLong("stamp"))),Modifier.align(Alignment.End),fontSize=11.sp,color=Color.LightGray)
                        }
                    }
                }
                if(comments.size>=(if(pid==0L)35 else 50))item{Text("Последние сообщения · "+comments.size,color=Color.Gray)}
            }
            Row(Modifier.fillMaxWidth().background(Color.Black).padding(8.dp),verticalAlignment=Alignment.CenterVertically){
                OutlinedTextField(draft,{drafts[pid]=it.take(200)},Modifier.weight(1f),enabled=loaded && restriction.isEmpty(),maxLines=4,shape=RoundedCornerShape(24.dp),placeholder={Text(if(pid==0L)"Сообщение…" else "Комментарий…")})
                IconButton(enabled=!pending && loaded && restriction.isEmpty() && draft.isNotBlank(),onClick={load(true)}){Icon(Icons.Default.Send,"Отправить")}
            }
        }
    }
}

@Composable internal fun ConversationTools(uid:String,peer:String,rows:List<LocalMessage>,group:Boolean,deck:ChatDeck,jump:(Int)->Unit):androidx.compose.ui.graphics.ImageBitmap? {
    val context=LocalContext.current
    val prefs=remember(uid){context.getSharedPreferences("appearance-$uid",0)}
    val k=(if(group)"g-" else "d-")+peer
    var image by remember(k){mutableStateOf(prefs.getString(k,null))}
    val scope=rememberCoroutineScope()
    val picker=androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()){uri->
        if(uri!=null)scope.launch{
            val data=withContext(Dispatchers.IO){runCatching{postImage(context,uri)}.getOrNull()}
            if(data!=null){prefs.edit().putString(k,data).apply();image=data}
            else android.widget.Toast.makeText(context,"Не удалось открыть фон",android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    DeckPages(deck,rows,group,{picker.launch("image/*")},if(image==null)null else { { image=null;prefs.edit().remove(k).apply() } },jump)
    return remember(image){image?.let{data->runCatching{
        val bytes=Base64.getUrlDecoder().decode(data)
        android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size).asImageBitmap()
    }.getOrNull()}}
}

@Composable private fun ChannelSettings218(id:String,p:JSONObject,owner:Boolean,busy:Boolean,totals:JSONObject?,request:(String)->Unit){
    val policy=p.optJSONObject("policy")?:return
    val context=LocalContext.current
    val verified=policy.optInt("verified")==1
    if(verified)Text(tr("✪  Официальный канал Фонда"),fontWeight=FontWeight.Bold)
    if(p.optBoolean("canVerify"))TextButton(enabled=!busy,onClick={request("verify:$id:"+if(verified)"0" else "1")}){
        Text(if(verified)"Снять подтверждение" else "Подтвердить канал")
    }
    val address=if(policy.isNull("slug"))"" else policy.optString("slug")
    if(address.isNotEmpty())OutlinedButton(onClick={copyMessage(context,"scp://channel/@"+address)}){Text("Скопировать ссылку · @$address")}
    if(!owner)return
    var open by remember(id){mutableStateOf(false)}
    OutlinedButton(onClick={open=!open},modifier=Modifier.fillMaxWidth()){Text(if(open)"Свернуть настройки" else "Доступ и комментарии")}
    if(open)key(id,policy.toString()){
        var mode by remember{mutableStateOf(policy.optString("mode"))}
        var slug by remember{mutableStateOf(address)}
        var slow by remember{mutableIntStateOf(policy.optInt("slow"))}
        var filter by remember{mutableStateOf(policy.optInt("filtering")==1)}
        listOf("private" to "По приглашению","public" to "Публичный","request" to "По заявке").forEach{(key,label)->
            Row(Modifier.fillMaxWidth().clickable{mode=key},verticalAlignment=Alignment.CenterVertically){
                RadioButton(mode==key,{mode=key});Text(label)
            }
        }
        if(mode!="private"){
            OutlinedTextField(slug,{slug=it.trim().removePrefix("@").lowercase().take(32)},label={Text(tr("Адрес · scp-news"))},singleLine=true)
            Text(tr("3–32 символа. Начните с латинской буквы. Можно использовать цифры, дефис и подчёркивание."),fontSize=12.sp)
        }
        Text(tr("Пауза между комментариями"))
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp)){
            for(n in listOf(0,10,30,60,300))FilterChip(slow==n,{slow=n},{Text(if(n==0)"Нет" else "$n с")})
        }
        Row(verticalAlignment=Alignment.CenterVertically){Checkbox(filter,{filter=it});Text(tr("Фильтр мата"))}
        Button(enabled=!busy && (mode=="private" || slug.matches(Regex("[a-z][a-z0-9_-]{2,31}"))),onClick={
            request("rules:$id:$mode:"+(if(mode=="private")"-" else slug)+":$slow:"+if(filter)"1" else "0")
        }){Text(tr("Сохранить настройки"))}
    }
    val queue=p.optJSONArray("applications")
    if(queue!=null && queue.length()>0){
        Text(tr("Заявки · до 30 за раз"))
        for(i in 0 until queue.length()){
            val handle=queue.getJSONObject(i).getString("username")
            Text("@$handle")
            Row{
                TextButton(enabled=!busy,onClick={request("approve:$id:$handle")}){Text(tr("Принять"))}
                TextButton(enabled=!busy,onClick={request("reject:$id:$handle")}){Text(tr("Отклонить"))}
            }
        }
    }
    OutlinedButton(enabled=!busy,onClick={request("insights:$id")},modifier=Modifier.fillMaxWidth()){Text(if(totals==null)"Статистика канала" else "Обновить статистику")}
    totals?.let{stats->
        listOf("week" to "Вступили за 7 дней","views" to "Просмотры","reactions" to "Реакции","replies" to "Комментарии","votes" to "Голоса").forEach{(k,label)->
            Row(Modifier.fillMaxWidth()){Text(label,Modifier.weight(1f));Text(stats.optInt(k).toString(),fontWeight=FontWeight.Bold)}
        }
    }
}
