package com.scp.messenger

import androidx.compose.foundation.layout.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Alignment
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.style.TextOverflow

/** Legacy rooms retain roster-based identity. New rooms bind the owner and seed. */
internal data class Room(val title:String,val seed:String,val members:List<String>,val created:Long=0,val firstSeen:Long=0,
    val display:String=title,val avatar:String="",val stamp:Long=0,val editor:String="",val owner:String="",val rules:Rules242=Rules242(),val topic:String=general242) {
    init {
        require(owner.isEmpty() || owner in members)
        require(topic.length in 1..32 && rules.topics.size in 1..16 && general242 in rules.topics)
        require(rules.topics.all{it.length in 1..32} && rules.log.size<=30 && rules.waiting.size<=32)
        require(display.isNotBlank() && display.length<=48 && display.none{it.isISOControl()})
        require(avatar.length<=8000 && avatar.matches(Regex("[a-zA-Z0-9_-]*")))
        require(title.length in 1..48 && title.none { it.isISOControl() })
        require(UUID.fromString(seed).toString()==seed)
        require(members.size in 3..16 && members==members.distinct().sorted())
        require(members.all { it.matches(Regex("[a-f0-9]{64}")) })
    }
    val id="room-"+MessageDigest.getInstance("SHA-256").digest(
        (if(owner.isBlank())"room-v1\n"+seed+"\n"+title+"\n"+members.joinToString(",") else "room-v2\n"+owner+"\n"+seed+"\n"+title).toByteArray()
    ).joinToString("") { "%02x".format(it.toInt() and 255) }
    fun details()=encode().put("rules242",rules.json()).put("display",display).put("avatar",avatar).put("stamp",stamp).put("editor",editor)
    fun encode()=JSONObject().put("title",title).put("created",created).put("seed",seed).put("members",members.joinToString(",")).put("owner242",owner).put("topic242",topic).put("policyVersion",rules.version)
    companion object {
        fun parse(json:JSONObject)=Room(json.getString("title"),json.getString("seed"),json.getString("members").split(","),json.optLong("created"),
            display=json.optString("display",json.getString("title")),avatar=json.optString("avatar"),stamp=json.optLong("stamp"),editor=json.optString("editor"),owner=json.optString("owner242"),rules=Rules242.parse(json.optJSONObject("rules242")),topic=json.optString("topic242",general242))
    }
}

@Composable
internal fun GroupChats(store:LocalStore,session:RelaySession,contacts:List<TrustedPeer>,revision:Int,wallpaper:ImageBitmap?,weather:String,openFile:(LocalMessage)->Unit,level:Int,profiles:Map<String,PublicProfile>) {
    var open by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    var room by remember { mutableStateOf<Room?>(null) }
    var draft by remember { mutableStateOf("") }
    var rooms by remember { mutableStateOf(emptyList<Room>()) }
    var allRows by remember { mutableStateOf(emptyList<LocalMessage>()) }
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
        data.onSuccess { rooms=it.first;allRows=it.second;room=rooms.find{g->g.id==room?.id} ?: room }.onFailure { failure="Не удалось прочитать группы" }
    }
    val fromNotification=MessageAlerts.groupTap.value
    LaunchedEffect(fromNotification,rooms) {
        rooms.firstOrNull { it.id==fromNotification }?.let {
            MessageAlerts.groupTap.value=null;room=it;creating=false;open=true
        }
    }
    var channels116 by remember{mutableStateOf(false)}
    Rail116(Icons.Default.Campaign,tr("Каналы")){channels116=true}
    if(channels116)ChannelBrowser(session.uid,false){channels116=false}
    Rail116(Icons.Default.Groups,tr("Группы")+" · "+rooms.size,open){open=true}
    if(!open)return
    var topic by remember(room?.id){mutableStateOf(general242)}
    val current=room?.copy(topic=topic)
    val topicDrafts=remember(current?.id){mutableStateMapOf<String,String>()}
    val byTopic=remember(allRows){allRows.groupBy{JSONObject(it.body).optString("topic242",general242)}}
    val rows=byTopic[topic].orEmpty()
    fun back() {
        if(current!=null) { room=null;refresh++;draft="";allRows=emptyList() }
        else if(creating) creating=false else open=false
        failure=""
    }
    if(current==null) {
        val peers=contacts.filter { it.id!=me }.distinctBy { it.id }
        val selected=chosen.intersect(peers.map { it.id }.toSet())
        if(!creating) {
            AlertDialog(onDismissRequest={back()},title={Text(tr("Группы"))},text={
                LazyColumn(Modifier.width(280.dp).heightIn(max=260.dp)) {
                    item{
                        var code by remember{mutableStateOf("")}
                        OutlinedTextField(code,{code=it.trim().take(160)},singleLine=true,label={Text(tr("Код группы"))})
                        TextButton(enabled=!busy && me.isNotBlank() && code.isNotBlank(),onClick={
                            val parts=code.split(":")
                            if(parts.size!=3 || parts.first()!="SCP2" || peers.none{it.id==parts[1]})failure="Проверьте код и добавьте владельца в контакты"
                            else{
                                busy=true
                                scope.launch{
                                    runCatching{withContext(Dispatchers.IO){store.request242(parts[1],parts[2],me)}}
                                        .onSuccess{failure="Заявка в очереди на отправку";code="";session.wake.trySend(Unit)}
                                        .onFailure{failure="Проверьте код или список своих групп"}
                                    busy=false
                                }
                            }
                        }){Text(tr("Подать заявку"))}
                        if(failure.isNotBlank())Text(failure)
                    }
                    if(rooms.isEmpty())item {Text(tr("Групп пока нет"))}
                    items(rooms,key={it.id}) { g ->
                        Row(verticalAlignment=Alignment.CenterVertically){
                            CommunityAvatar(g.avatar)
                            TerminalKey(if(me==g.owner && g.rules.waiting.isNotEmpty())"ЗАЯВКИ / "+g.rules.waiting.size else "СОСТАВ / "+g.members.size,g.display,Modifier.weight(1f)){allRows=emptyList();room=g}
                        }
                    }
                }
            },confirmButton={Button(enabled=level>=4,onClick={chosen=emptySet();title="";creating=true}){Text(if(level>=4)tr("Создать группу") else tr("Создание с L4"))}},
            dismissButton={TextButton(onClick={back()}){Text(tr("Закрыть"))}})
        } else {
            Dialog(onDismissRequest={back()}) {
                Surface(Modifier.fillMaxWidth().heightIn(max=440.dp),shape=RoundedCornerShape(16.dp),color=Color(0xff141414),contentColor=Color.White) {
                    Column(Modifier.padding(14.dp)) {
                        LazyColumn(Modifier.weight(1f,false).fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                            item { TerminalCode("SCP   //   НОВАЯ ГРУППА") }
                            item { OutlinedTextField(title,{title=it.filterNot { c->c.isISOControl() }.take(48)},singleLine=true,label={Text(tr("Название группы"))}) }
                            item { Text(tr("Выберите 2–15 контактов. Позже можно принять заявки."),fontSize=13.sp) }
                            items(peers) { p ->
                                val active=p.id in selected
                                Row(Modifier.fillMaxWidth().clickable { chosen=if(active)selected-p.id else if(selected.size<15)selected+p.id else selected },verticalAlignment=Alignment.CenterVertically) {
                                    Checkbox(active,null,Modifier.padding(10.dp))
                                    Text("@"+p.username)
                                }
                            }
                            if(failure.isNotEmpty())item { Text(failure) }
                        }
                        Text(if(peers.size<2)"Добавьте ещё контактов — "+(2-peers.size) else "Выбрано — "+selected.size,fontSize=12.sp)
                        Row {
                            TextButton(onClick={back()}){Text(tr("Назад"))}
                            Button(enabled=level>=4 && me.isNotBlank() && title.isNotBlank() && selected.size in 2..15,onClick={
                                if(!busy) {
                                    val participants=(selected+me).sorted()
                                    val name=title.trim()
                                    busy=true
                                    scope.launch {
                                        runCatching { withContext(Dispatchers.IO){
                                            val group=Room(name,UUID.randomUUID().toString(),participants,System.currentTimeMillis(),owner=me)
                                            store.publish242(group,me,"Группа создана")
                                            group
                                        }}.onSuccess {room=it;creating=false;allRows=emptyList();session.wake.trySend(Unit);failure="";refresh++}
                                            .onFailure {failure="Не удалось создать группу"}
                                        busy=false
                                    }
                                }
                            }){Text(tr("Создать"))}
                        }
                    }
                }
            }
        }
        return
    }
    if(LockedChat(session.uid,"g-"+current.id){back()})return
    var attach by remember{mutableStateOf(false)}
    val picker=androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()){ uri->
        if(uri!=null && !busy){
            busy=true
            scope.launch {
                runCatching{withContext(Dispatchers.IO){store.groupFile(current,me,uri)}}
                    .onSuccess{failure="";refresh++;session.wake.trySend(Unit)}
                    .onFailure{failure=(it as? RankLimit)?.message ?: "Не удалось прикрепить файл"}
                busy=false
            }
        }
    }
    if(attach)AlertDialog(onDismissRequest={attach=false},title={Text(tr("Прикрепить к группе"))},text={
        Column{
            listOf("Фото и видео" to arrayOf("image/*","video/*"),"Аудио" to arrayOf("audio/*"),"Любой файл" to arrayOf("*/*")).forEach{(title,types)->
                TextButton(onClick={attach=false;runCatching{picker.launch(types)}.onFailure{failure="Не удалось открыть выбор файлов"}}){Text(title)}
            }
        }
    },confirmButton={TextButton(onClick={attach=false}){Text(tr("Отмена"))}})
    val bans by session.bans.collectAsState()
    var profile by remember(current.id){ mutableStateOf(false) }
    val peers=contacts.associateBy{it.id}
    val labels=mutableMapOf<String,String>()
    val authors=remember(rows){rows.mapNotNull{runCatching{JSONObject(it.body).getString("sender")}.getOrNull()}.toSet()}
    for(id in current.members){
        val peer=peers[id]?:continue
        if(id!=me && (id in authors || profile))key(id){
            val info=rememberMemberCard(session.uid,peer.username,id)
            if(info!=null)labels[id]=info.badge.ifBlank{badgeRights(info.role)}
        }
    }
    val names=contacts.associate { it.id to it.username }
    fun member(id:String)=if(id==me)"Вы" else names[id]?.let { "@"+it } ?: "ID "+id.take(10)
    val missing=current.members.any { it!=me && it !in names }
    val prefs=remember { MessageAlerts.prefs(context,session.uid) }
    val deck=remember(current.id,session.uid){ChatDeck(context,session.uid,current.id,true)}
    if(deck.page=="pinlock")PinForm(session.uid,deck.key,true,{deck.page=""},{deck.page=""})
    var held by remember(current.id){mutableStateOf<LocalMessage?>(null)}
    var silent by remember(current.id) { mutableStateOf(prefs.getBoolean(current.id,false)) }
    var quote by remember(current.id,topic){mutableStateOf("")}
    val panel=Color(0xff111111)
    val muted=Color(0xffbbbbbb)
    val time=remember { java.text.SimpleDateFormat("HH:mm",java.util.Locale.getDefault()) }
    DisposableEffect(current.id) {
        MessageAlerts.openGroup=current.id
        context.getSystemService(android.app.NotificationManager::class.java)?.cancel(current.id,1)
        onDispose { MessageAlerts.openGroup=null }
    }
    ChatWindow({back()}) {
        Column(Modifier.fillMaxSize().background(Color.Black)) {
            Row(Modifier.fillMaxWidth().background(panel).padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically) {
                IconButton(onClick={back()}) {Icon(Icons.Default.ArrowBack,"Назад",tint=Color.White)}
                Row(Modifier.weight(1f).clickable {profile=true},verticalAlignment=Alignment.CenterVertically) {
                    CommunityAvatar(current.avatar)
                    Column(Modifier.weight(1f).padding(horizontal=10.dp)) {
                        Text(current.display,color=Color.White,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
                        Text("Участники · "+current.members.size,color=muted,fontSize=12.sp)
                    }
                }
                DeckMenu(deck,silent,{silent=!silent;prefs.edit().putBoolean(current.id,silent).apply()})
            }
            if(current.owner.isNotEmpty())Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=10.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                current.rules.topics.forEach{t->FilterChip(topic==t,{topicDrafts[topic]=draft;topic=t;draft=topicDrafts[t].orEmpty()},{Text(t+" · "+byTopic[t].orEmpty().size+if(t!=topic && !topicDrafts[t].isNullOrBlank())" ✎" else "")})}
                TextButton(onClick={profile=true}){Text(if(me==current.owner)"Управление" else "Досье")}
            }
            Row(Modifier.horizontalScroll(rememberScrollState())){
                if(me in current.members && LiveCall.stage.isEmpty() && Radio257.active==null){
                    TextButton(onClick={
                        when{
                            current.members.size>10->failure="Комната доступна для групп до 10 человек"
                            me in current.rules.muted->failure="Вам ограничена голосовая связь"
                            missing->failure="Сначала добавьте участников в доверенные контакты"
                            else->{LiveCall.roomDial999(Room999(session.uid,current,me,names));back();open=false}
                        }
                    }){Text("◉ "+tr("Голосовая комната"))}
                }
                key(current.id){RadioRoom257(session.uid,current,me,peers)}
            }
            held?.let{m->
                AlertDialog(onDismissRequest={held=null},title={Text(tr("Сообщение"))},text={Column{
                    TextButton(onClick={deck.toggle(m.id);held=null}){Text(if(m.id in deck.pins)"Открепить" else "Закрепить")}
                    if(!isArt(JSONObject(m.body).optString("text")))TextButton(onClick={copyMessage(context,JSONObject(m.body).optString("text"));held=null}){Text(tr("Копировать"))}
                }},confirmButton={TextButton(onClick={held=null}){Text(tr("Закрыть"))}})
            }
            val scroll=rememberLazyListState()
            val chatScope=rememberCoroutineScope()
            val personal=ConversationTools(session.uid,current.id,rows,true,deck){n->chatScope.launch{scroll.scrollToItem(n)}} ?: wallpaper
            LaunchedEffect(current.id,topic,rows.size){if(rows.isNotEmpty())scroll.scrollToItem(rows.size)}
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if(personal!=null)Image(personal,null,Modifier.matchParentSize(),contentScale=ContentScale.Crop)
                else Image(painterResource(R.drawable.scp_chat_background),null,Modifier.matchParentSize(),contentScale=ContentScale.Crop)
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha=0.32f)))
                SignalWall(Modifier.matchParentSize())
                if(!LocalLite500.current)WeatherLayer(Modifier.matchParentSize(),weather)
                LazyColumn(Modifier.fillMaxSize(),state=scroll,contentPadding=PaddingValues(12.dp),verticalArrangement=Arrangement.spacedBy(7.dp,Alignment.Bottom)) {
                    item {Text("SCP   //   ГРУППА  •  "+current.members.size,Modifier.fillMaxWidth().padding(10.dp),color=Color.White,textAlign=androidx.compose.ui.text.style.TextAlign.Center,fontSize=11.sp)}
                    items(rows,key={it.id}) { row ->
                        val line=remember(row.body){JSONObject(row.body)}
                        val art=isArt(line.optString("text"))
                        QuickReply(row.id,!busy,{quote=if(art)"Стикер" else line.optString("text").take(140)}){
                        val mine=row.outgoing
                        val shape=RoundedCornerShape(15.dp,15.dp,if(mine)2.dp else 15.dp,if(mine)15.dp else 2.dp)
                        Box(Modifier.fillMaxWidth().clickable{held=row},contentAlignment=if(mine)Alignment.CenterEnd else Alignment.CenterStart) {
                            if(art)Column(Modifier.pointerInput(row.id){detectTapGestures(onTap={held=row},onLongPress={held=row})}){
                                if(!mine)Text(member(line.optString("sender")),color=Color.White)
                                StickerArt(line.optString("text"),156)
                                Text(time.format(java.util.Date(row.createdAt)),color=Color.White,fontSize=11.sp)
                            }else Column(Modifier.widthIn(max=280.dp).pointerInput(row.body){detectTapGestures(onTap={held=row},onLongPress={held=row})}.background(if(mine)inkChoices[LocalChatLook.current.bubble] else panel,shape).border(1.dp,if(mine)Color.White else Color.DarkGray,shape).padding(11.dp)) {
                                if(!mine){
                                    val author=line.optString("sender")
                                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                        peers[author]?.let{ChatAvatar(store,session,it,profiles[author],34)}
                                        Column{
                                            Text(member(author)+current.job242(author).let{if(it.isEmpty())"" else " · "+it}+(bans[author]?.let{" • "+banLabel(it)}?:""),fontWeight=FontWeight.Bold,color=Color.White,fontSize=13.sp)
                                            labels[author]?.let{Text(it,color=muted,fontSize=11.sp)}
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                }
                                if(line.optString("quote").isNotBlank())Text("↩ "+line.optString("quote"),color=if(mine)Color.DarkGray else muted,maxLines=2,fontSize=12.sp)
                                val fileId=line.optString("attachment")
                                if(fileId.isBlank())MessageText(line.optString("text"),color=if(mine)Color.Black else Color.White)
                                if(fileId.isNotBlank()){
                                    val sender=if(mine)line.optString("destination") else line.optString("sender")
                                    var file by remember(row.id){mutableStateOf<LocalMessage?>(null)}
                                    LaunchedEffect(row.id,revision,refresh){
                                        file=withContext(Dispatchers.IO){store.message(sender,fileId)?.takeIf {it.kind=="file" && it.outgoing==mine}}
                                    }
                                    val f=file
                                    if(f!=null && f.visual())ChatMedia(store,f){openFile(f)}
                                    else {
                                    MessageText(line.optString("text"),color=if(mine)Color.Black else Color.White)
                                    TextButton(enabled=f!=null && f.state!="download_requested",onClick={if(f!=null)openFile(f)}){
                                        Text(when(f?.state){null->"Ожидание файла";"download_requested"->"Загрузка…";"offered","download_unavailable"->"Скачать";else->if(mine)"Открыть" else "Сохранить"},color=if(mine)Color.Black else Color.White)
                                    }
                                }
                                }
                                Text(time.format(java.util.Date(row.createdAt)),Modifier.align(Alignment.End),fontSize=11.sp,color=if(mine)Color.DarkGray else muted)
                            }
                            }
                        }
                    }
                }
            }
            if(quote.isNotBlank())Row(verticalAlignment=Alignment.CenterVertically){
                Text("↩ "+quote,Modifier.weight(1f).padding(10.dp),maxLines=2,color=Color.White)
                TextButton(onClick={quote=""}){Text(tr("Отмена"))}
            }
            if(me in current.rules.muted)Text(tr("Владелец отключил текст и стикеры"),Modifier.padding(8.dp),color=muted,fontSize=12.sp)
            if(missing || failure.isNotEmpty())Text(if(missing)"Добавьте всех участников в контакты" else failure,color=Color.White)
            Row(Modifier.fillMaxWidth().background(panel).padding(horizontal=6.dp).padding(top=6.dp,bottom=14.dp),verticalAlignment=Alignment.CenterVertically) {
                var maker by remember(current.id){mutableStateOf(false)}
                IconButton(enabled=!busy && !missing && me !in current.rules.muted,onClick={maker=true}){Icon(Icons.Default.Face,"Стикеры и текст")}
                if(maker)AlertDialog(onDismissRequest={maker=false},title={Text(tr("Сообщение"))},text={
                    Column(Modifier.verticalScroll(rememberScrollState())){

                        StickerMaker(session.uid){raw->
                            val quoted=quote
                            busy=true;maker=false
                            scope.launch{
                                runCatching{withContext(Dispatchers.IO){store.sendGroup(current,me,raw,quoted)}}
                                    .onSuccess{quote="";failure="";refresh++;session.wake.trySend(Unit)}
                                    .onFailure{failure="Не удалось отправить стикер"}
                                busy=false
                            }
                        }
                    }
                },confirmButton={TextButton(onClick={maker=false}){Text(tr("Закрыть"))}})
                IconButton(enabled=!busy && !missing && me !in current.rules.noFiles,onClick={attach=true}){Icon(Icons.Default.AttachFile,"Прикрепить файл",tint=Color.White)}
                OutlinedTextField(draft,{if(it.toByteArray().size<=8192)draft=it},placeholder={Text(tr("Сообщение…"))},modifier=Modifier.weight(1f),maxLines=3,shape=RoundedCornerShape(24.dp))
                IconButton(enabled=!busy && !missing && me !in current.rules.muted && draft.isNotBlank(),onClick={
                    val text=draft;val quoted=quote
                    busy=true
                    scope.launch {
                        runCatching {withContext(Dispatchers.IO){store.sendGroup(current,me,text,quoted)}}
                            .onSuccess {if(quote==quoted)quote="";if(topic==current.topic && draft==text)draft="" else if(topicDrafts[current.topic]==text)topicDrafts.remove(current.topic);failure="";refresh++;session.wake.trySend(Unit)}
                            .onFailure {failure=(it as? RankLimit)?.message ?: "Не удалось сохранить сообщение"}
                        busy=false
                    }
                }){Icon(Icons.Default.Send,"Отправить",tint=if(draft.isBlank())Color.Gray else Color.White)}
            }
        }
    }
    if(profile)AlertDialog(onDismissRequest={profile=false},containerColor=panel,title={Text(current.display,color=Color.White)},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            TerminalCode("SCP   //   ДОСЬЕ ГРУППЫ")
            GroupPanel242(current,me,busy,::member){next,label->
                busy=true
                scope.launch{
                    runCatching{withContext(Dispatchers.IO){store.publish242(next,me,label,(current.rules.waiting-next.rules.waiting.toSet()).singleOrNull())}}
                        .onSuccess{failure="";refresh++;session.wake.trySend(Unit)}
                        .onFailure{failure="Настройки изменились. Откройте досье повторно.";refresh++}
                    busy=false
                }
            }
            if(current.owner.isEmpty() || current.owner==me)CommunityEditor(current.avatar,current.display,!busy && !missing){name,avatar->
                busy=true
                scope.launch{
                    runCatching{withContext(Dispatchers.IO){store.updateRoom(current,me,name,avatar)}}
                        .onSuccess{failure="";refresh++;session.wake.trySend(Unit);profile=false}
                        .onFailure{failure="Не удалось обновить группу"}
                    busy=false
                }
            }
            if(missing)Text(tr("Добавьте всех участников в контакты для изменения группы"))
            if(failure.isNotEmpty())Text(failure)
            val date=current.created.takeIf { it>0 } ?: current.firstSeen
            if(date>0)Text((if(current.created>0)"Создана " else "Первая запись ")+java.text.SimpleDateFormat("dd.MM.yyyy HH:mm",java.util.Locale.getDefault()).format(java.util.Date(date)),color=Color.White)
            Text("Сообщений на устройстве · "+allRows.size,color=Color.White)
            HorizontalDivider()
            TerminalCode("УЧАСТНИКИ   //   "+current.members.size)
            current.members.forEach { id->
                key(id){Row(Modifier.padding(vertical=5.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    peers[id]?.let{ChatAvatar(store,session,it,profiles[id],38)}
                    Column{
                        Text(member(id)+(bans[id]?.let{t->" • "+banLabel(t)} ?: ""),color=Color.White)
                        current.job242(id).takeIf{it.isNotBlank()}?.let{Text("Группа · "+it,color=Color.White,fontSize=12.sp)}
                        labels[id]?.let{Text(it,color=Color.LightGray,fontSize=12.sp)}
                    }
                }}
            }
        }
    },confirmButton={TextButton(onClick={profile=false}){Text(tr("Закрыть"),color=Color.White)}})
}

@Composable internal fun TerminalCode(value:String) {
    Text(value,color=Color(0xffbbbbbb),fontFamily=FontFamily.Monospace,fontSize=10.sp,letterSpacing=0.7.sp)
}

@Composable internal fun TerminalKey(code:String,label:String,modifier:Modifier,click:()->Unit) {
    Surface(onClick=click,modifier=modifier,shape=RoundedCornerShape(10.dp),color=Color(0xff151515),
        border=BorderStroke(1.dp,Color(0xff484848))) {
        Column(Modifier.padding(horizontal=10.dp,vertical=9.dp)) {
            TerminalCode(code)
            Text(label,color=Color.White,fontWeight=FontWeight.Bold,fontSize=14.sp)
        }
    }
}

@Composable internal fun Rail116(icon:androidx.compose.ui.graphics.vector.ImageVector,title:String,selected:Boolean=false,click:()->Unit){
    FilledIconButton(onClick=click,modifier=Modifier.size(44.dp),shape=RoundedCornerShape(13.dp),
        colors=IconButtonDefaults.filledIconButtonColors(containerColor=if(selected)Color(0xffecf3f1) else Color(0xff101113),contentColor=if(selected)Color.Black else Color.White)){
        Icon(icon,title,Modifier.size(23.dp))
    }
}
