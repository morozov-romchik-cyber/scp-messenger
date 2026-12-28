package com.scp.messenger

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Canvas
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.json.JSONObject
import java.util.UUID
import androidx.compose.foundation.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

internal fun personnel(id:String,target:String?,action:String):JSONObject {
    return try { staffRequest(id,target,action) } catch(e:IllegalStateException){
        if(e.cause !is java.io.InterruptedIOException || action !in setOf("inspect","mybadge","badges"))throw e
        staffRequest(id,target,action)
    }
}
internal class ChannelAccessRequired:IllegalStateException("Для вступления нужен действующий код канала.")
private fun staffRequest(id:String,target:String?,action:String):JSONObject {
    val identity=PeerIdentity(id)
    val peer=target ?: identity.fingerprint
    val nonce=UUID.randomUUID().toString()
    val time=System.currentTimeMillis()
    val bytes=listOf("scp-relay-v1","staff",identity.fingerprint,peer,"",action,nonce,time.toString())
        .joinToString("\n").toByteArray(Charsets.UTF_8)
    val request=JSONObject().put("action","staff").put("sender",identity.fingerprint)
        .put("recipient",peer).put("id","").put("data",action).put("nonce",nonce)
        .put("issuedAt",time).put("signature",identity.signRelay(bytes))
    val (status,result)=DirectoryClient().request("/v1/relay",request,if(action.startsWith("read:"))262144 else 65536)
    if(status==403 && action.startsWith("read:") && result.optString("error")=="forbidden")throw ChannelAccessRequired()
    if(status!=200)when(result.optString("error")){
        "binding_changed"->error("Адрес изменился. Обновите список и проверьте оба ключа.")
        "alias_taken"->error("Резервный адрес занят. Привязка не изменена.")
        "missing_staff"->throw CreditRejected245("Пользователь не найден")
        "used_receipt"->error("Эта оплата уже зачислена")
        "sc_invalid"->throw CreditRejected245("Проверьте сумму, получателя или номер кода.")
        "sc_used"->throw CreditRejected245("Код недействителен или уже использован.")
        "sc_conflict"->throw CreditRejected245("Номер операции уже использован.")
        "sc_closed"->throw CreditRejected245("Функция отключена или изменилась цена. Обновите Фонд.")
        "no_credits"->throw CreditRejected245("Недостаточно SCP Credits")
        "brief"->error("Введите до 200 символов одной строкой")
        "bot_filter"->error("Бот-модератор отклонил комментарий из-за стоп-слова.")
        "bot_name"->error("Выберите адрес вроде news_bot. Служебные имена зарезервированы.")
        "bot_invalid"->error("Проверьте название, родительские кнопки, уникальность команд, ответы и длину стоп-слов (до 32 символов).")
        "bot_missing"->error("Бот недоступен. Проверьте @имя.")
        "bot_limit"->error("Достигнут лимит ботов, запросов или рассылок (одна в час).")
        "bot_consent"->error("Настройки бота изменились. Откройте его заново.")
        "bot_changed"->error("Бот изменён на другом устройстве. Откройте настройки заново.")
        "bot_taken"->error("Адрес бота уже занят.")
        "maintenance"->error("Техническое обслуживание. Повторите позже.")
        "already"->error("Апелляция уже отправлена. Проверьте решение.")
        "permission"->error("Это разрешение отключено для вашей должности.")
        "partner"->error("Проверьте адрес второго канала и права на публикацию")
        "language"->error("Комментарий содержит запрещённые слова")
        "slow"->error("В канале действует пауза между комментариями")
        "taken"->error("Адрес уже занят")
        "missing_channel"->error("Ссылка больше не действует")
        "closed"->error("Розыгрыш завершён. Обновите канал.")
        "empty_draw"->error("Участников пока нет")
    }
    check(status==200) { when(status) {
        403 -> if(action.startsWith("appoint:"))"Назначение запрещено. Проверьте права и иерархию должностей." else when(result.optString("error")) {
            "clearance" -> "Для создания нужен допуск L4. Сервер подтвердил L"+result.optInt("clearance")
            "unregistered_key" -> "Ключ устройства пока не зарегистрирован. Проверьте интернет-канал."
            "blocked" -> "Сервер заблокировал этот аккаунт."
            "owner_unconfigured" -> "На сервере не задан корректный ADMIN_FINGERPRINT."
            else -> "Сервер не подтвердил права этого ключа."
        }
        400 -> if(result.optString("error")=="badge_name")"Выберите другое название должности" else "Обновите Worker android-directory для этой функции"
        409 -> if(result.optString("error")=="badge_used")"Сначала снимите должность у всех пользователей" else if(result.optString("error")=="badge_limit")"Название занято или достигнут лимит в 50 должностей" else if(result.optString("error")=="feed_limit")"Достигнут лимит в 30 каналов" else "Пользователь уже в канале"
        429 -> if(action=="rotate")"Код можно менять раз в 24 часа" else "Достигнут лимит запросов или открытых обращений"
        404 -> if(action.substringBefore(":") in listOf("join","offer","take","skip"))"Код недействителен или истёк" else "Пользователь не найден"
        else -> "Реестр недоступен или требует обновления ($status)"
    } }
    return result
}

@Composable
internal fun PersonnelPanel(id:String,localStaff:Boolean=false) {
    val owner=androidx.compose.ui.platform.LocalContext.current as? androidx.lifecycle.LifecycleOwner
    var visible by remember(id,owner){mutableStateOf(owner==null)}
    var self by remember(id){mutableStateOf<JSONObject?>(null)}
    var reason by remember(id){mutableStateOf("Проверяем права…")}
    var opened by remember(id){mutableStateOf(false)}
    DisposableEffect(owner,id) {
        val observer=androidx.lifecycle.LifecycleEventObserver { _,event ->
            when(event) {
                androidx.lifecycle.Lifecycle.Event.ON_START -> visible=true
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> { visible=false;opened=false;self=null }
                else -> Unit
            }
        }
        owner?.lifecycle?.addObserver(observer)
        onDispose {owner?.lifecycle?.removeObserver(observer)}
    }
    if(!visible)return
    var retry by remember(id){mutableIntStateOf(0)}
    LaunchedEffect(id,opened,retry) {
        while(isActive) {
            val result=withContext(Dispatchers.IO){runCatching { personnel(id,null,"inspect") }}
            val record=result.getOrNull()
            reason=result.exceptionOrNull()?.message ?: "Сервер не подтвердил должность"
            if(record?.optBoolean("self")==true)RelaySession.current()?.takeIf{it.uid==id}?.rewards260(record)
            self=record?.takeIf {
                it.optString("actor") in setOf("sysadmin","admin","moderator") &&
                    it.optString("actor")==it.optString("role") && it.optInt("blocked",1)==0
            }
            if(self==null && !localStaff)opened=false
            delay(30000L)
        }
    }
    val verified=self
    if(verified==null && !localStaff)return
    IconButton(onClick={reason="Проверяем права…";opened=true},
        modifier=Modifier.size(48.dp).semantics { contentDescription="Админпанель" }) {
        Canvas(Modifier.size(28.dp)) {
            val u=size.minDimension/28f
            val gold=androidx.compose.ui.graphics.Color.White
            val crown=androidx.compose.ui.graphics.Path().apply {
                moveTo(3*u,8*u)
                lineTo(9*u,13*u)
                lineTo(14*u,5*u)
                lineTo(19*u,13*u)
                lineTo(25*u,8*u)
                lineTo(22*u,20*u)
                lineTo(6*u,20*u)
                close()
            }
            drawPath(crown,gold)
            drawLine(gold,androidx.compose.ui.geometry.Offset(7*u,23*u),androidx.compose.ui.geometry.Offset(21*u,23*u),2*u,androidx.compose.ui.graphics.StrokeCap.Round)
            for(x in listOf(3,14,25))drawCircle(gold,1.6f*u,androidx.compose.ui.geometry.Offset(x*u,(if(x==14)4 else 7)*u))
        }
    }
    if(opened && verified==null) {
        val context=androidx.compose.ui.platform.LocalContext.current
        var fingerprint by remember(id){mutableStateOf("")}
        LaunchedEffect(id){ fingerprint=withContext(Dispatchers.IO){runCatching{PeerIdentity(id).fingerprint}.getOrDefault("")} }
        AlertDialog(onDismissRequest={opened=false},title={Text(tr("Админпанель"))},text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text(reason)
                if(reason.contains("ADMIN_FINGERPRINT") || reason.contains("не подтвердил права")){
                Text(tr("Для владельца сервера"))
                Text(tr("В Cloudflare Workers откройте scp-messenger-directory → Settings → Variables and Secrets. Сверьте ADMIN_FINGERPRINT с публичным отпечатком устройства владельца. Сохраните изменения и повторите проверку."))
                if(fingerprint.isNotEmpty()) {
                    Text(fingerprint,fontFamily=androidx.compose.ui.text.font.FontFamily.Monospace)
                    TextButton(onClick={
                        context.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("ADMIN_FINGERPRINT",fingerprint))
                        android.widget.Toast.makeText(context,"Отпечаток скопирован",android.widget.Toast.LENGTH_SHORT).show()
                    }){Text(tr("Скопировать отпечаток"))}
                }
                }
            }
        },confirmButton={TextButton(onClick={opened=false}){Text(tr("Закрыть"))}},
        dismissButton={TextButton(onClick={retry++;reason="Проверяем права…"}){Text(tr("Повторить"))}})
    }
    if(opened && verified!=null)key(id,verified.getString("actor")) {
        StaffDialog(id,verified){opened=false}
    }
}

@Composable
private fun StaffDialog(id:String,self:JSONObject,closePanel:()->Unit) {
    val actor=self.getString("actor")
    val scope=rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<DirectoryEntry?>(null) }
    var card by remember { mutableStateOf<JSONObject?>(null) }
    var role by remember { mutableStateOf("user") }
    var level by remember { mutableStateOf(1) }
    var error by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var badges by remember{mutableStateOf(emptyList<JSONObject>())}
    var badgeId by remember{mutableStateOf("")}
    var badgeBusy by remember{mutableStateOf(false)}
    var badgeStatus by remember{mutableStateOf("")}
    fun loadBadges(op:String){
        if(badgeBusy)return
        badgeBusy=true
        badgeStatus=""
        scope.launch{
            runCatching{withContext(Dispatchers.IO){
                val items=personnel(id,null,op).getJSONArray("items")
                List(items.length()){items.getJSONObject(it)}
            }}.onSuccess{
                badges=it
                badgeStatus=when(op.substringBefore(":")){
                    "newbadge"->"Должность создана"
                    "dropbadge"->"Должность удалена"
                    else->""
                }
            }.onFailure{badgeStatus=it.message.orEmpty()}
            badgeBusy=false
        }
    }
    LaunchedEffect(id,actor){if(actor!="moderator")loadBadges("badges")}
    fun runAction(action:String) {
        if(busy) return
        val selected=target
        val query=search.trim().removePrefix("@")
        busy=true
        error=""
        scope.launch {
            val result=withContext(Dispatchers.IO) { runCatching {
                val resolved=if(action=="inspect" && query.startsWith("SCP-",true)){
                    val number=query.drop(4)
                    require(number.matches(Regex("[0-9]{1,15}"))){"Формат номера SCP-000001"}
                    personnel(id,null,"ledger:lookup:"+number).getString("username")
                }else query
                val entry=if(action=="myRewards")DirectoryEntry(self.getString("username"),PeerIdentity(id).fingerprint)
                    else if(action=="inspect") DirectoryClient().lookup(resolved) ?: kotlin.error("Пользователь не найден") else requireNotNull(selected)
                if(action=="myRewards"){
                    val me=personnel(id,null,"inspect")
                    check(me.optBoolean("self")){"Сервер не подтвердил ваш аккаунт"}
                    entry.copy(username=me.getString("username")) to me
                }else if(action.startsWith("beta500:")){
                    personnel(id,entry.fingerprint,action)
                    entry to personnel(id,entry.fingerprint,"inspect")
                }else entry to personnel(id,entry.fingerprint,action)
            } }
            result.onSuccess { (entry,row) ->
                if(action=="erase"){target=null;card=null;search="";error="Сетевой аккаунт удалён";return@onSuccess}
                if(row.optBoolean("self"))RelaySession.current()?.takeIf{it.uid==id}?.rewards260(row)
                if(action=="myRewards")search=row.getString("username")
                if(action.startsWith("grantxp:")){
                    error=if(row.has("granted") && row.optString("username")==entry.username)
                        "@"+entry.username+" · всего выдано "+row.getLong("granted")+" XP"
                    else "Сервер не вернул итог XP. Проверьте карточку перед повтором."
                }
                target=entry
                card=row
                badgeId=row.optString("badgeId")
                role=row.optString("role","user")
                level=row.optInt("clearance",1)
            }.onFailure { error=it.message ?: "Не удалось обновить данные" }
            busy=false
        }
    }
    val sections=listOf("Сервер","Статистика","Аудит","Жалобы","Совет O5","Модерация","Группы","Пользователи","Персонал","Оповещения","Должности","Управление")+if(actor=="sysadmin")listOf("Награды и магазин")else emptyList()
    var section by remember {mutableIntStateOf(0)}
    Dialog(onDismissRequest={if(!busy)closePanel()},properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)){
        MaterialTheme(colorScheme=darkColorScheme(primary=Color.White,onPrimary=Color.Black,secondary=Color.White,
            secondaryContainer=Color.White,onSecondaryContainer=Color.Black,surface=Color.Black,onSurface=Color.White,
            surfaceVariant=Color.DarkGray,onSurfaceVariant=Color.LightGray,error=Color.White,outline=Color.Gray)) {
        Surface(Modifier.fillMaxSize(),color=Color.Black,contentColor=Color.White){
        Column(Modifier.systemBarsPadding().imePadding()){
            Row(Modifier.fillMaxWidth().padding(14.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                Column(Modifier.weight(1f)){TerminalCode("SCP FOUNDATION   //   CONTROL");Text(tr("Админпанель"),fontWeight=FontWeight.Bold,fontSize=21.sp)}
                TextButton(enabled=!busy,onClick=closePanel){Text(tr("Закрыть"))}
            }
            Row(Modifier.fillMaxWidth().background(Color(0xff151515)).horizontalScroll(rememberScrollState())){
                sections.forEachIndexed { i,name ->
                    if(actor!="moderator" || i !in listOf(3,4,9,10,11)) {
                        val selected=i==section
                        Text(name,Modifier.background(if(selected)Color.White else Color.Transparent)
                            .clickable(enabled=!busy){section=i}.padding(horizontal=15.dp,vertical=14.dp),
                            color=if(selected)Color.Black else Color.LightGray,fontWeight=FontWeight.Bold)
                    }
                }
            }
            key(section) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                TerminalCode("0"+section+"   //   "+sections[section].uppercase()+"   •   "+actor.uppercase())
                HorizontalDivider(color=Color.DarkGray)
                if(actor=="sysadmin" && section in listOf(0,7)){
                    NetworkKeys993(id,self){search=it;card=null;target=null;section=7;runAction("inspect")}
                }
                if(actor=="sysadmin" && section in listOf(0,7,12)){
                    Text("Ваш сетевой аккаунт · @"+self.getString("username"))
                    OutlinedButton(enabled=!busy,onClick={
                        target=null;card=null;section=7;runAction("myRewards")
                    }){Text(tr("Начислить себе XP или SC"))}
                }
                if(section==11) Operations(id,actor=="sysadmin") else if(section==10){
                    if(badgeStatus.isNotBlank())Text(badgeStatus)
                    if(badgeBusy)LinearProgressIndicator(Modifier.fillMaxWidth())
                    TextButton(enabled=!badgeBusy,onClick={loadBadges("badges")}){Text(tr("Обновить"))}
                    BadgeManager(id,actor,badges,badgeBusy,::loadBadges)
                }else if(section!=7) StaffSection(id,section,actor){search=it;target=null;card=null;section=7;if(it.isNotBlank())runAction("inspect")}
                else {
            if(!busy && card==null)People(id,null,0){search=it;target=null;runAction("inspect")}
            OutlinedTextField(value=search,onValueChange={search=it;card=null;target=null},enabled=!busy,
                singleLine=true,label={Text(tr("@никнейм или SCP-000001"))})
            Button(onClick={runAction("inspect")},enabled=!busy && search.isNotBlank()){Text(tr("Найти"))}
            if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error)
            card?.let { row ->
                val blocked=row.optInt("blocked")==1
                Text((if(row.optBoolean("self"))"Ваш аккаунт · @" else "Другой аккаунт · @")+row.getString("username")+"  •  L"+row.getInt("clearance"))
                target?.let{KeyView993(it.fingerprint)}
                if(!row.optBoolean("self") && actor=="sysadmin")Text("Выдача поступит этому пользователю. Ваш адрес — @"+self.getString("username"),color=Color(0xffffc680))
                RolePlate(row.getString("role"),row.optString("badge"))
                Text("Права • "+badgeRights(row.getString("role")))
                Text(if(blocked) banLabel(row.optLong("until",-1L)) else "Доступ открыт")
                var showLog by remember(row){mutableStateOf(false)}
                OutlinedButton(onClick={showLog=!showLog}){Text(if(showLog)"Скрыть историю" else "История наказаний")}
                if(showLog)Log247(id,row.getString("username"))
                if(actor=="sysadmin"){
                    if(row.optBoolean("canDelegate")){
                        val tester=row.optBoolean("beta500")
                        OutlinedButton(enabled=!busy && !blocked,onClick={confirm=if(tester)"beta500:0" else "beta500:1"}){
                            Text(if(tester)"Закрыть доступ к старой бете 0.5" else "Открыть доступ к старой бете 0.5")
                        }
                        val revoke=row.optString("role")=="sysadmin"
                        OutlinedButton(enabled=!busy && (revoke || !blocked),onClick={confirm=if(revoke)"sysadmin:0" else "sysadmin:1"}){
                            Text(if(revoke)"Снять права SYSADMIN" else "Назначить SYSADMIN")
                        }
                    }
                    Grant246(id,row.getString("username"))
                    key(target?.fingerprint){
                        var balance by remember(row){mutableStateOf(if(row.has("recipientCredits"))row.optLong("recipientCredits") else null)}
                        Text("Баланс получателя · "+(balance?.toString()?:"—")+" SC")
                        CreditGrant(id,row.getString("username"),expectedPeer=target?.fingerprint){receipt->
                            if(receipt.has("recipientCredits"))balance=receipt.getLong("recipientCredits")
                        }
                    }
                    var grantRef by remember(row){mutableStateOf(ref245())}
                    var xp by remember(row){mutableStateOf("")}
                    Text("Выдано вручную · "+(if(row.has("granted"))row.optLong("granted").toString() else "—")+" XP")
                    OutlinedTextField(xp,{xp=it.filter{c->c in '0'..'9'}.take(6);grantRef=ref245()},enabled=!busy,label={Text(tr("Начислить от 1 до 100 000 XP"))},singleLine=true)
                    Button(enabled=!busy&&(xp.toIntOrNull()?:0) in 1..100000,onClick={confirm="grantxp:"+xp.toInt()+":"+grantRef}){Text(tr("Выдать опыт"))}
                }
                val ranks=listOf("user","helper","moderator","admin","sysadmin")
                if(ranks.indexOf(actor)>ranks.indexOf(row.getString("role"))) {
                    Discipline(row,busy,::runAction)
                    if(actor!="moderator") {
                        Text(tr("Должность"))
                        ranks.take(ranks.indexOf(actor)).forEach { option ->
                            FilterChip(selected=badgeId.isEmpty() && role==option,onClick={role=option;badgeId=""},label={Text(option.uppercase())})
                        }
                        if(badges.isNotEmpty())Text(tr("Свои должности"))
                        badges.forEach{item->
                            val base=item.getString("base")
                            FilterChip(selected=badgeId==item.getString("id"),onClick={badgeId=item.getString("id");role=base},
                                label={Text(item.getString("title")+" • "+badgeRights(base))})
                        }
                        Text("Уровень допуска L"+level)
                        Row {
                            TextButton(onClick={level--},enabled=level>1){Text("−")}
                            TextButton(onClick={level++},enabled=level<(self.optInt("clearance",1))){Text("+")}
                        }
                        Button(enabled=!busy,onClick={confirm=if(badgeId.isEmpty())role+":"+level else "assign:$badgeId:$level"}) {Text(tr("Сохранить права"))}
                    }
                    var minutes by remember(target){mutableStateOf("")}
                    OutlinedTextField(minutes,{minutes=it.take(8)},label={Text(tr("Минуты или −1 навсегда"))},singleLine=true)
                    val duration=minutes.trim().replace('−','-').toIntOrNull() ?: 0
                    Button(enabled=!busy && (duration == -1 || duration>0),onClick={confirm="ban:"+duration}){Text(tr("Заблокировать на указанный срок"))}
                    if(self.optBoolean("owner"))OutlinedButton(enabled=!busy,onClick={confirm="erase"}){Text(tr("Удалить сетевой аккаунт"))}
                    if(!blocked) {
                        Text(tr("Временная блокировка"))
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            listOf(1,24,72,168).forEach { h -> TextButton(enabled=!busy,onClick={confirm="block:"+h}){Text("$h ч")} }
                        }
                    }
                    OutlinedButton(enabled=!busy,onClick={confirm=if(blocked)"unblock" else "block"}) {
                        Text(if(blocked)"Разблокировать" else "Заблокировать")
                    }
                }
                val logs=row.optJSONArray("log")
                if(logs!=null && logs.length()>0) {
                    Text("Последние действия с @"+row.getString("username"))
                    for(i in 0 until logs.length()) {
                        val log=logs.getJSONObject(i)
                        Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(log.getLong("stamp")))+" • от @"+log.getString("actor")+" → @"+row.getString("username")+" • "+auditLabel(log.getString("change")))
                    }
                }
            }
                }
            }
            }
        }
        }
        }
    }
    var typedName105 by remember(confirm,target){mutableStateOf("")}
    if(confirm.isNotBlank()) AlertDialog(onDismissRequest={confirm=""},title={Text(tr("Подтверждение"))},
        text={Column{Text("@"+target?.username+" • "+when(confirm) {
            "beta500:1" -> "Открыть доступ к закрытой бете 0.5 для @"+card?.optString("username")+"?"
            "beta500:0" -> "Закрыть доступ к закрытой бете 0.5 для @"+card?.optString("username")+"?"
            "sysadmin:1" -> "Назначить @"+card?.optString("username")+" сисадмином L5? Будут доступны управление персоналом, наградами и магазином. Назначать других сисадминов может только владелец."
            "sysadmin:0" -> "Снять права SYSADMIN с @"+card?.optString("username")+" и вернуть роль USER L1?"
            "erase" -> tr("Удалить сетевую запись, каналы и очередь? Ключ будет закрыт для новой регистрации. Локальные данные на телефоне останутся.")
            "ban:-1" -> "Заблокировать навсегда?"
            "block" -> "Заблокировать доступ к интернет-каналу?"
            "unblock" -> "Восстановить доступ к интернет-каналу?"
            else -> if(confirm.startsWith("grantxp:"))"Начислить "+confirm.split(":")[1]+" XP для @"+card?.optString("username")+"?" else if(confirm.startsWith("ban:")) "Блокировка на "+confirm.substringAfter(":")+" мин" else if(confirm.startsWith("block:")) "Блокировка на "+confirm.substringAfter(":")+" ч" else (badges.find{it.optString("id")==badgeId}?.optString("title")?.plus(" • ") ?: "")+role.uppercase()+" • L"+level
        })
        if(confirm=="erase")OutlinedTextField(typedName105,{typedName105=it},singleLine=true,label={Text(tr("Введите имя без @ для удаления"))})
        }},confirmButton={Button(enabled=confirm!="erase" || (typedName105.isNotEmpty() && typedName105==target?.username),onClick={val action=confirm;confirm="";runAction(action)}){Text(tr("Применить"))}},
        dismissButton={TextButton(onClick={confirm=""}){Text(tr("Отмена"))}})
}
