package com.scp.messenger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Verified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONObject

@Composable internal fun AgentCode(uid:String){
    var open by remember(uid){mutableStateOf(false)}
    var confirm by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var code by remember(uid){mutableStateOf("")}
    var unlimited by remember(uid){mutableStateOf(false)}
    var next by remember(uid){mutableLongStateOf(0L)}
    var error by remember{mutableStateOf("")}
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    fun load(op:String){
        busy=true;error=""
        scope.launch{
            runCatching{withContext(Dispatchers.IO){personnel(uid,null,op)}}.onSuccess{
                code=it.optString("code");next=it.optLong("next");unlimited=it.optBoolean("unlimited")
            }.onFailure{error=it.message.orEmpty()}
            busy=false
        }
    }
    OutlinedButton(onClick={open=!open;if(open && !busy)load("mycode")},modifier=Modifier.fillMaxWidth()){Text("Мой инвайт-код  "+if(open)"▲" else "▼")}
    if(open){
        Text("Передайте код владельцу канала. Приглашение появится в SCP-Helper.")
        if(code!="")Text(if(unlimited)"По вашей должности код можно менять без ограничений." else "Смена кода доступна раз в 24 часа.")
        if(busy)LinearProgressIndicator()
        if(error!="")Text(error)
        if(code!="" && !busy && error==""){
            TerminalCode(code)
            TextButton(onClick={ctx.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("SCP",code))}){Text("Скопировать код")}
            if(next>System.currentTimeMillis())Text("Следующая смена · "+java.text.DateFormat.getDateTimeInstance().format(java.util.Date(next)))
            else OutlinedButton(onClick={confirm=true}){Text("Пересоздать код")}
        }
    }
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text("Заменить код?")},text={Text("Старый код перестанет принимать новые приглашения. Уже отправленные сохранятся.")},
        confirmButton={Button(onClick={confirm=false;load("rotate")}){Text("Заменить")}},dismissButton={TextButton(onClick={confirm=false}){Text("Отмена")}})
}

@Composable internal fun HelperChat(uid:String,user:JSONObject,xp:Long,level:Int,externalClose:(()->Unit)?=null){
    var open by remember(uid){mutableStateOf(false)}
    val invitations=RelaySession.current()?.invites?.collectAsState()?.value ?: (0 to "")
    if(externalClose==null)Surface(onClick={open=true},modifier=Modifier.fillMaxWidth().padding(bottom=8.dp),
        shape=androidx.compose.foundation.shape.RoundedCornerShape(10.dp),color=Color(0xff151515),
        border=BorderStroke(1.dp,Color(0xff484848))){
        Row(Modifier.padding(start=10.dp,end=4.dp,top=6.dp,bottom=6.dp),verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){
                TerminalCode("03  //  FOUNDATION")
                Text("SCP-Helper",color=Color.White,fontWeight=androidx.compose.ui.text.font.FontWeight.Bold)
                if(invitations.first>0)Text("Приглашения в каналы · "+invitations.first,color=Color.White)
            }
            HelperBadge()
        }
    }
    if(!open && externalClose==null)return
    val name=user.optString("username")
    val commands=listOf("/start","/help","/profile","/clearance","/info","/clear")
    val rank=rankTitles[level-1]
    fun answer(cmd:String)=when(cmd.substringBefore(" ").lowercase()){
        "/start"->"Добро пожаловать в Фонд, @$name. Я SCP-Helper, служебный бот. Здесь появляются приглашения и ответы по обращениям. Введите /help или выберите команду."
        "/help"->"/start — приветствие\n/help — команды\n/profile — профиль и опыт\n/clearance — уровень и звание\n/info — справка терминала\n/clear — очистить чат бота\n\nЧтобы получить приглашение, откройте «Профиль → Мой инвайт-код» и передайте код владельцу канала."
        "/profile"->"@$name\n"+user.optString("role","user").uppercase()+" · L$level · $xp XP\n$rank"
        "/clearance"->"L$level · $rank\nОпыт · $xp XP\nДопуск профиля · L"+user.optInt("clearance_level",1)+(milestones.getOrNull(level)?.let{"\nДо порога L"+(level+1)+" по опыту · "+(it-xp)+" XP"}?:"\nМаксимальный уровень")
        "/info"->"SCP FOUNDATION  //  ANDROID\nL$level · $rank · $xp XP\n\nЗа доставку сообщения или файла +5 XP. Первая доставка дня даёт ещё 10 XP. Групповая отправка считается один раз. До 300 XP за день по UTC.\n\n"+milestones.mapIndexed{i,n->"L"+(i+1)+" · "+rankTitles[i]+" · $n XP\n"+rewards(i+1).replace("каналов¹","каналов (серверный L4)")}.joinToString("\n")+"\n\nПрава персонала выдаются отдельно. Никому не передавайте пароль или коды восстановления."
        else->"Команда не найдена. Нажмите /help."
    }
    val lines=remember(uid){mutableStateListOf("" to answer("/start"))}
    var draft by remember{mutableStateOf("")}
    var mail by remember{mutableStateOf(listOf<JSONObject>())}
    var status by remember{mutableStateOf("")}
    var alert by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val scroll=rememberLazyListState()
    var confirmClear by remember{mutableStateOf(false)}
    var typing by remember{mutableStateOf<Job?>(null)}
    fun send(cmd:String){
        if(cmd.equals("/clear",true)){confirmClear=true;draft="";return}
        lines.add(cmd to answer(cmd));draft=""
        if(lines.size>50)lines.removeAt(0)
        scope.launch{scroll.scrollToItem(0)}
    }
    val followChannel=OpenAddress.current
    fun sync(op:String){
        if(busy)return
        busy=true;status=""
        scope.launch{
            runCatching{withContext(Dispatchers.IO){
                if(op=="clearbot"){personnel(uid,null,op);return@withContext JSONObject()}
                if(op.startsWith("take:"))return@withContext personnel(uid,null,op)
                if(op!="inbox")personnel(uid,null,op)
                personnel(uid,null,"inbox")
            }}.onSuccess{
                if(op=="clearbot"){lines.clear();draft="";status="Чат очищен"}
                if(op.startsWith("take:")){
                    mail=mail.filterNot{m->m.optString("id")==op.substringAfter(":")}
                    val joined=it.optString("feed")
                    status=if(joined.isBlank())"Вы вступили в канал. Откройте «Каналы»." else "Вы вступили в канал"
                    if(joined.isNotBlank())followChannel("scp://channel/"+joined)
                }else{
                val a=it.optJSONArray("items")
                mail=List(a?.length()?:0){i->a!!.getJSONObject(i)}
                alert=it.optString("alert")
                }
                if(op!="inbox")RelaySession.current()?.wake?.trySend(Unit)
                
            }.onFailure{status=it.message.orEmpty()}
            busy=false
        }
    }
    LaunchedEffect(uid,invitations){
        snapshotFlow{busy}.first{!it}
        sync("inbox")
    }
    ChatWindow({open=false;externalClose?.invoke()}){
        if(confirmClear)AlertDialog(onDismissRequest={confirmClear=false},title={Text("Очистить SCP-Helper?")},text={Text("История команд, ответы и ожидающие приглашения будут удалены. Текущее объявление скроется для вас. Подписки сохранятся.")},
            confirmButton={Button(enabled=!busy,onClick={confirmClear=false;sync("clearbot")}){Text("Очистить")}},
            dismissButton={TextButton(onClick={confirmClear=false}){Text("Отмена")}})
        Surface(Modifier.fillMaxSize()){
            Column(Modifier.fillMaxSize().padding(12.dp)){
                Row{TextButton(onClick={open=false;externalClose?.invoke()}){Text("Назад")};TextButton(enabled=!busy,onClick={sync("inbox")}){Text("Обновить")}}
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text("SCP-Helper",style=MaterialTheme.typography.titleLarge)
                    HelperBadge()
                }
                TerminalCode("СЛУЖЕБНЫЙ ЧАТ  //  ВХОДЯЩИЕ ЗА 24 Ч")
                if(busy)LinearProgressIndicator()
                if(status!="")Text(status)
                LazyColumn(Modifier.weight(1f),state=scroll,verticalArrangement=Arrangement.spacedBy(8.dp)){
                    if(lines.isNotEmpty())item{MessageText(lines.last().second,Modifier.padding(vertical=10.dp))}
                    if(alert!="")item{MessageText("Оповещение Фонда\n"+alert)}
                    items(mail.size){i->
                        val m=mail[i]
                        OutlinedCard(Modifier.fillMaxWidth()){
                            Column(Modifier.padding(12.dp)){
                                if(m.optString("note").isEmpty()){
                                    Text("Канал «"+m.optString("title")+"» приглашает вас вступить",style=MaterialTheme.typography.titleMedium)
                                    Text("Владелец · @"+m.optString("username"))
                                    Button(enabled=!busy,onClick={sync("take:"+m.getString("id"))}){Text("Вступить")}
                                }else MessageText(m.optString("note"))
                                TextButton(enabled=!busy,onClick={sync("skip:"+m.getString("id"))}){Text(if(m.optString("note").isEmpty())"Отклонить" else "Прочитано")}
                            }
                        }
                    }
                    items((lines.size-1).coerceAtLeast(0)){i->val entry=lines[lines.lastIndex-i-1];MessageText(entry.first+"\n"+entry.second)}
                }
                Row(Modifier.horizontalScroll(rememberScrollState())){commands.forEach{cmd->TextButton(onClick={
                    typing?.cancel()
                    typing=scope.launch{
                        draft=""
                        for(letter in cmd){draft+=letter;delay(55)}
                        delay(100)
                        send(cmd)
                        typing=null
                    }
                }){Text(cmd)}}}
                Row(verticalAlignment=Alignment.CenterVertically){OutlinedTextField(draft,{typing?.cancel();typing=null;draft=it.take(80)},Modifier.weight(1f),singleLine=true,placeholder={Text("/help")});TextButton(enabled=typing==null && draft.isNotBlank(),onClick={send(draft.trim())}){Text("Отправить")}}
            }
        }
    }
}

@Composable private fun HelperBadge(){
    var show by remember{mutableStateOf(false)}
    IconButton(onClick={show=true},modifier=Modifier.size(48.dp)){
        Icon(Icons.Filled.Verified,"Подтверждённый аккаунт SCP-Helper. Подробнее",tint=Color.White,modifier=Modifier.size(24.dp))
    }
    if(show)AlertDialog(onDismissRequest={show=false},containerColor=Color(0xff151515),
        icon={Icon(Icons.Filled.Verified,null,tint=Color.White,modifier=Modifier.size(36.dp))},
        title={Text("SCP-Helper",color=Color.White)},
        text={Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
            TerminalCode("SCP FOUNDATION  //  VERIFIED")
            Text("Официальный сотрудник Фонда SCP • служебный бот",color=Color.White)
            Text("Этот аккаунт встроен в SCP Messenger. Он передаёт приглашения в каналы, объявления Фонда и уведомления об обращениях.",color=Color.LightGray)
            HorizontalDivider(color=Color.DarkGray)
            Text("SCP-Helper никогда не запрашивает пароль или коды восстановления.",color=Color.White)
        }},
        confirmButton={TextButton(onClick={show=false}){Text("Понятно",color=Color.White)}})
}

@Composable internal fun ChatWindow(close:()->Unit,content:@Composable ()->Unit){
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)){
        val view=androidx.compose.ui.platform.LocalView.current
        var overlap by remember(view){mutableIntStateOf(0)}
        DisposableEffect(view){
            val win=(view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            win?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            win?.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT,android.view.ViewGroup.LayoutParams.MATCH_PARENT)
            val bounds=android.graphics.Rect()
            val pos=IntArray(2)
            val watcher=android.view.ViewTreeObserver.OnGlobalLayoutListener {
                view.getWindowVisibleDisplayFrame(bounds)
                view.getLocationOnScreen(pos)
                if(bounds.height()>0)overlap=(pos[1]+view.height-bounds.bottom).coerceIn(0,view.height)
            }
            view.viewTreeObserver.addOnGlobalLayoutListener(watcher)
            onDispose{if(view.viewTreeObserver.isAlive)view.viewTreeObserver.removeOnGlobalLayoutListener(watcher)}
        }
        val safe=WindowInsets.safeDrawing.union(WindowInsets.ime).union(WindowInsets(bottom=overlap))
        Box(Modifier.fillMaxSize().background(Color.Black).windowInsetsPadding(safe).padding(bottom=12.dp)){
            content()
        }
    }
}
