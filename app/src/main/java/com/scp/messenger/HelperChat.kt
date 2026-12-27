package com.scp.messenger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Verified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
    OutlinedButton(onClick={open=!open;if(open && !busy)load("mycode")},modifier=Modifier.fillMaxWidth()){Text(tr("Мой инвайт-код")+"  "+if(open)"▲" else "▼")}
    if(open){
        Text(tr("Передайте код владельцу канала. Приглашение появится в SCP-Helper."))
        if(code!="")Text(if(unlimited)"По вашей должности код можно менять без ограничений." else "Смена кода доступна раз в 24 часа.")
        if(busy)LinearProgressIndicator()
        if(error!="")Text(error)
        if(code!="" && !busy && error==""){
            TerminalCode(code)
            TextButton(onClick={ctx.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("SCP",code))}){Text(tr("Скопировать код"))}
            if(next>System.currentTimeMillis())Text("Следующая смена · "+java.text.DateFormat.getDateTimeInstance().format(java.util.Date(next)))
            else OutlinedButton(onClick={confirm=true}){Text(tr("Пересоздать код"))}
        }
    }
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text(tr("Заменить код?"))},text={Text(tr("Старый код перестанет принимать новые приглашения. Уже отправленные сохранятся."))},
        confirmButton={Button(onClick={confirm=false;load("rotate")}){Text(tr("Заменить"))}},dismissButton={TextButton(onClick={confirm=false}){Text(tr("Отмена"))}})
}

@Composable internal fun HelperChat(uid:String,user:JSONObject,xp:Long,level:Int,externalClose:(()->Unit)?=null){
    var open by remember(uid){mutableStateOf(false)}
    val rewards=RelaySession.current()?.takeIf{it.uid==uid}?.helperRewards?.collectAsState()?.value ?: (0 to "")
    val invitations=RelaySession.current()?.invites?.collectAsState()?.value ?: (0 to "")
    if(externalClose==null)Surface(onClick={open=true},modifier=Modifier.fillMaxWidth().padding(bottom=8.dp),
        shape=androidx.compose.foundation.shape.RoundedCornerShape(10.dp),color=Color(0xff151515),
        border=BorderStroke(1.dp,Color(0xff484848))){
        Row(Modifier.padding(start=10.dp,end=4.dp,top=6.dp,bottom=6.dp),verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){
                TerminalCode("03  //  FOUNDATION")
                Text("SCP-Helper",color=Color.White,fontWeight=androidx.compose.ui.text.font.FontWeight.Bold)
                if(rewards.first>0)Text("Подарки и начисления · "+rewards.first,color=Color(0xffffd477))
                if(invitations.first>0)Text("Приглашения в каналы · "+invitations.first,color=Color.White)
            }
            HelperBadge()
        }
    }
    if(!open && externalClose==null)return
    val name=user.optString("username")
    val commands=listOf("/info","/gift","/help","/profile","/clearance","/start","/clear")
    val rank=rankTitles[level-1]
    fun answer(cmd:String)=when(cmd.substringBefore(" ").lowercase()){
        "/start"->"Добро пожаловать в Фонд, @$name. Я SCP-Helper, служебный бот. Здесь появляются начисления SC, подарки Premium, приглашения и ответы по обращениям. Введите /help или выберите команду."
        "/help"->"/start — приветствие\n/help — команды\n/profile — профиль и опыт\n/clearance — уровень и звание\n/info — опыт, витрина, каналы и чаты\n/gift — как получать и отправлять подарки\n/clear — очистить чат бота\n\nЧтобы получить приглашение, откройте «Профиль → Мой инвайт-код» и передайте код владельцу канала."
        "/profile"->"@$name\n"+user.optString("role","user").uppercase()+" · L$level · $xp XP\n$rank"
        "/clearance"->"L$level · $rank\nОпыт · $xp XP\nДопуск профиля · L"+user.optInt("clearance_level",1)+(milestones.getOrNull(level)?.let{"\nДо порога L"+(level+1)+" по опыту · "+(it-xp)+" XP"}?:"\nМаксимальный уровень")
        "/gift"->"SC зачисляются автоматически. Карточка хранится в SCP-Helper 24 часа, история операций — в кошельке. Чтобы подарить подписку, откройте профиль собеседника → Отправить подарок → Подарить Premium.\n\n"+giftGuide
        "/info"->xpGuide(level,xp)
        else->"Команда не найдена. Нажмите /help."
    }
    val lines=remember(uid){mutableStateListOf("" to answer("/start"))}
    var draft by remember{mutableStateOf("")}
    val local994=access(LocalContext.current,uid)
    var legacy994 by remember(uid){mutableStateOf(emptyList<Parcel991>())}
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
                val inbox=personnel(uid,null,"inbox")
                if(!inbox.optBoolean("rewards994")){
                    runCatching{personnel(uid,null,"ledger:history:0").getJSONArray("items")}.getOrNull()?.let{inbox.put("oldReceipts",it)}
                }
                inbox
            }}.onSuccess{
                if(op=="clearbot"){
                    local994.edit().putLong("clear994",System.currentTimeMillis()).apply()
                    lines.clear();draft="";status="Чат очищен"
                }
                val cutoff=maxOf(System.currentTimeMillis()-86400000L,local994.getLong("clear994",0L))
                val old=it.optJSONArray("oldReceipts")
                legacy994=if(old==null)emptyList() else (0 until old.length()).mapNotNull{index->
                    receipt991(old.getJSONObject(index))?.takeIf{p->p.stamp>cutoff}
                }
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
    LaunchedEffect(uid,invitations,rewards){
        snapshotFlow{busy}.first{!it}
        sync("inbox")
    }
    ChatWindow({open=false;externalClose?.invoke()}){
        if(confirmClear)AlertDialog(onDismissRequest={confirmClear=false},title={Text(tr("Очистить SCP-Helper?"))},text={Text(tr("История команд, ответы и ожидающие приглашения будут удалены. Текущее объявление скроется для вас. Подписки сохранятся."))},
            confirmButton={Button(enabled=!busy,onClick={confirmClear=false;sync("clearbot")}){Text(tr("Очистить"))}},
            dismissButton={TextButton(onClick={confirmClear=false}){Text(tr("Отмена"))}})
        Surface(Modifier.fillMaxSize()){
            Column(Modifier.fillMaxSize().padding(12.dp)){
                Row{TextButton(onClick={open=false;externalClose?.invoke()}){Text(tr("Назад"))};TextButton(enabled=!busy,onClick={sync("inbox")}){Text(tr("Обновить"))}}
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text("SCP-Helper",style=MaterialTheme.typography.titleLarge)
                    HelperBadge()
                }
                TerminalCode("СЛУЖЕБНЫЙ ЧАТ  //  ВХОДЯЩИЕ ЗА 24 Ч")
                if(busy)LinearProgressIndicator()
                if(status!="")Text(status)
                LazyColumn(Modifier.weight(1f),state=scroll,verticalArrangement=Arrangement.spacedBy(8.dp)){
                    if(lines.isNotEmpty())item{
                        if(lines.last().first.substringBefore(" ").equals("/info",true))FoundationGuide(level,xp)
                        else MessageText(lines.last().second,Modifier.padding(vertical=10.dp))
                    }
                    if(alert!="")item{MessageText("Оповещение Фонда\n"+alert)}
                    items(legacy994.size){i->ParcelCard991(legacy994[i])}
                    items(mail.size){i->
                        val m=mail[i]
                        OutlinedCard(Modifier.fillMaxWidth()){
                            Column(Modifier.padding(12.dp)){
                                val days=m.optInt("days")
                                val amount=m.optLong("amount")
                                if(amount>0 || days>0){
                                    val title=if(days>0)"Premium · $days дн." else "+$amount SC"
                                    ParcelCard991(Parcel991(title,if(days>0)"👑" else "",m.optString("giftFrom"),
                                        m.optLong("stamp"),m.getString("id"),amount,premiumUntil=m.optLong("until_ms"),helper=true))
                                }else if(m.optString("note").isEmpty()){
                                    Text("Канал «"+m.optString("title")+"» приглашает вас вступить",style=MaterialTheme.typography.titleMedium)
                                    Text("Владелец · @"+m.optString("username"))
                                    Button(enabled=!busy,onClick={sync("take:"+m.getString("id"))}){Text(tr("Вступить"))}
                                }else MessageText(m.optString("note"))
                                TextButton(enabled=!busy,onClick={sync("skip:"+m.getString("id"))}){Text(if(m.optString("note").isEmpty())"Отклонить" else "Прочитано")}
                            }
                        }
                    }
                    items((lines.size-1).coerceAtLeast(0)){i->val entry=lines[lines.lastIndex-i-1];MessageText(entry.first+"\n"+entry.second)}
                }
                var menuOpen by remember{mutableStateOf(false)}
                androidx.compose.animation.AnimatedVisibility(visible=menuOpen){
                    Column(Modifier.heightIn(max=210.dp).verticalScroll(rememberScrollState())){commands.forEach{cmd->TextButton(onClick={
                    menuOpen=false
                    typing?.cancel()
                    typing=scope.launch{
                        draft=""
                        for(letter in cmd){draft+=letter;delay(55)}
                        delay(100)
                        send(cmd)
                        typing=null
                    }
                }){Text(cmd)}}}}
                Row(verticalAlignment=Alignment.CenterVertically){TextButton(onClick={menuOpen=!menuOpen}){Text(tr("Меню"))};OutlinedTextField(draft,{typing?.cancel();typing=null;draft=it.take(80)},Modifier.weight(1f),singleLine=true,placeholder={Text("/help")});TextButton(enabled=typing==null && draft.isNotBlank(),onClick={send(draft.trim())}){Text(tr("Отправить"))}}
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
            Text(tr("Официальный сотрудник Фонда SCP • служебный бот"),color=Color.White)
            Text(tr("Этот аккаунт встроен в SCP Messenger. Он передаёт приглашения в каналы, объявления Фонда и уведомления об обращениях."),color=Color.LightGray)
            HorizontalDivider(color=Color.DarkGray)
            Text(tr("SCP-Helper никогда не запрашивает пароль или коды восстановления."),color=Color.White)
        }},
        confirmButton={TextButton(onClick={show=false}){Text(tr("Понятно"),color=Color.White)}})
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
        val motion=LocalEffects.current
        val entrance=remember{androidx.compose.animation.core.Animatable(if(motion)0f else 1f)}
        LaunchedEffect(motion){if(motion)entrance.animateTo(1f,androidx.compose.animation.core.tween(185)) else entrance.snapTo(1f)}
        Box(Modifier.fillMaxSize().background(Color.Black).windowInsetsPadding(safe).graphicsLayer{
            alpha=entrance.value;translationY=(1f-entrance.value)*18.dp.toPx()
        }.padding(bottom=12.dp)){
            CompositionLocalProvider(LocalContentColor provides Color.White){content()}
        }
    }
}

private val quickTopics=listOf("Стикеры","Спойлеры","Папки","Закрепить","Черновики","Таймер","Архив","Отправить позже","Правки","Ответ")
private val shortcuts=listOf(
    "В личном чате нажмите «+» → «Стикеры» → «Создать стикер». В группе нажмите на смайлик. Выберите форму и до 6 фотографий, сохраните и нажмите на стикер для отправки.",
    "Текст · нажмите «+» → «Спойлер».\nФото · нажмите скрепку, выберите фото и отметьте «Скрыть вложение под спойлером». Нажмите на спойлер, чтобы открыть его.",
    "Чаты → ⋮ рядом с собеседником → «Папка». Введите название и сохраните. Одно название объединяет несколько диалогов. Очистите название, чтобы убрать чат из папки.",
    "В списке чатов откройте ⋮ → «Закрепить». Повторное нажатие снимает закрепление. Для отдельного сообщения удерживайте сообщение и выберите «Закрепить». Все закрепления доступны через ⋮ → «Закреплённые сообщения». Такое закрепление видно только вам.",
    "Введите текст и выйдите из личного чата или Избранного. Черновик автоматически сохраняется на устройстве в зашифрованном виде. Вернитесь в чат, чтобы продолжить. Чтобы удалить черновик, очистите поле.",
    "В личном чате нажмите «+» и выберите 1 минуту, 1 час или 24 часа. Отсчёт начинается при отправке текста. Таймер не удаляет копии и скриншоты. Для таймера и спойлеров обеим сторонам нужна версия 0.2.1.6 или новее.",
    "В списке личных чатов нажмите ⋮ → В архив → Сохранить. Для возврата откройте Архив, снимите отметку «В архиве» и сохраните. Архив не отключает уведомления.",
    "Наберите обычный текст в личном чате → + → Отложенные сообщения. Выберите интервал или укажите дату и время, нажмите «Запланировать». Там же можно отменить отправку до наступления срока. После полной остановки приложения очередь продолжит работу при запуске. Удаление контакта и очистка чата отменяют очередь.",
    "Нажмите на изменённое сообщение → История изменений. Сохраняются только версии, доступные на устройстве начиная с 0.2.4.0. При удалении сообщения его история удаляется.",
    "Сдвиньте сообщение в любую сторону. Когда круг со стрелкой сменит цвет, отпустите палец и напишите ответ."
)
private const val giftGuide="Подарки Фонда\n\nЧтобы получить подарок, попросите собеседника открыть ваш профиль нажатием на имя в личном чате. Там он может нажать «Отправить подарок», выбрать один из шести подарков и подтвердить отправку. Это бесплатно.\n\nПодарок придёт в чат. Коллекция находится в разделе «Профиль → Подарки». Если удалить сообщение с подарком, он исчезнет из коллекции.\n\nЧтобы подарить что-то другу, откройте его профиль тем же способом. Уровень и XP не требуются."
private val channelsGuide=listOf(
    "Профиль и галочка" to "Нажмите на название канала. SYSADMIN может подтвердить канал или снять отметку ✪. Создатель без этих прав сам галочку не выдаёт.",
    "Статистика" to "Создатель → профиль канала → «Статистика канала». Новые вступления считаются за последние 7 дней. Просмотры, реакции, комментарии и голоса суммируются по опубликованным постам.",
    "Доступ и заявки" to "Создатель → «Доступ и комментарии». Выберите вход по приглашению, публичный доступ или вход по заявке. Сохраните настройки. Входящие заявки можно принять или отклонить в профиле канала.",
    "Короткая ссылка" to "В публичном канале или канале с заявками задайте адрес из 3–32 символов. Начните с латинской буквы. Разрешены цифры, дефис и подчёркивание. Сохраните и нажмите «Скопировать ссылку». Пример — scp://channel/@scp-news",
    "Комментарии" to "В «Доступ и комментарии» можно включить фильтр мата и выбрать паузу между комментариями — 10, 30, 60 или 300 секунд. Нажмите «Сохранить настройки».",
    "Помощники" to "Создатель → профиль канала → «Подписчики» → выберите человека и задайте прозвище. В разделе «Помощники канала» отдельно включайте права на посты и закрепление.",
    "Розыгрыш" to "В поле публикации нажмите ⋮ → «Розыгрыш». Укажите приз и условия в посте. Подписчики нажимают «Участвовать». Создатель нажимает «Выбрать победителя». Сервер выбирает одного участника случайно. Повторный выбор невозможен.",
    "Совместный пост" to "В параметрах публикации ⋮ укажите @адрес второго канала. Вам нужны права публикации в обоих каналах. Опросы и розыгрыши в двух копиях поста идут независимо."
)
private fun xpGuide(level:Int,xp:Long):String=buildString{
    append("L$level · "+rankTitles[level-1]+" · $xp XP\n")
    val next=milestones.firstOrNull{it>xp}
    append(if(next==null)"Все пороги XP достигнуты." else "До порога $next XP осталось ${next-xp} XP.")
    append("\n\nЗа доставку сообщения или файла начисляется 5 XP. Первая доставка дня даёт ещё 10 XP. Групповая отправка считается один раз. Избранное не учитывается. За 3, 10 и 20 доставок за день дополнительно начисляются 10, 20 и 30 XP соответственно. Максимум — 300 XP за сутки UTC. Откройте меню → Фонд SCP для заданий и коллекции. SCP Credits доступны только за покупку.\n\n")
    append(milestones.mapIndexed{i,n->"L${i+1} · ${rankTitles[i]} · $n XP\n"+rewards(i+1).replace("каналов¹","каналов")}.joinToString("\n\n"))
    append("\n\nУровень определяется по опыту или по более высокому допуску. Пауза действует между текстовыми сообщениями. Для создания каналов нужен серверный допуск L4. Звание не выдаёт прав администратора.")
}
private fun showcaseGuide(xp:Long)="Профиль → Оформление и статус → Показывать достижения контактам.\n\nВитрина заполняется автоматически по XP. Откройте профиль собеседника нажатием на имя в чате, чтобы увидеть его открытые достижения.\n\n"+awards.joinToString("\n"){(n,title)->(if(xp>=n)"★ " else "☆ ")+title+" · $n XP"+if(xp<n)" · ещё ${n-xp}" else ""}

@Composable internal fun FoundationGuide(level:Int,xp:Long){
    var page by remember{mutableIntStateOf(0)}
    var topic by remember{mutableIntStateOf(0)}
    val tabs=listOf("Опыт","Витрина","Подарки","Каналы","Чаты")
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)){
        tabs.indices.chunked(3).forEach{row->
            Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                row.forEach{i->FilterChip(page==i,{page=i},{Text(tabs[i],style=MaterialTheme.typography.labelSmall)},modifier=Modifier.weight(1f))}
            }
        }
        when(page){
            0->Text(xpGuide(level,xp))
            1->Text(showcaseGuide(xp))
            2->Text(giftGuide)
            3->{
                var selected by remember{mutableIntStateOf(0)}
                channelsGuide.forEachIndexed{i,entry->
                    OutlinedButton(onClick={selected=i},modifier=Modifier.fillMaxWidth()){Text(entry.first)}
                    if(selected==i)Text(entry.second)
                }
            }
            else->{
                quickTopics.indices.chunked(2).forEach{row->
                    Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){
                        row.forEach{i->FilterChip(topic==i,{topic=i},{Text(quickTopics[i],style=MaterialTheme.typography.labelSmall)},modifier=Modifier.weight(1f))}
                    }
                }
                Text(shortcuts[topic])
            }
        }
    }
}
