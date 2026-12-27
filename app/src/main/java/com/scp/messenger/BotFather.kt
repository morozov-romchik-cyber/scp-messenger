package com.scp.messenger

import androidx.compose.foundation.*
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

private fun requestBot(uid:String,op:String,name:String="",args:JSONObject=JSONObject()):JSONObject{
    val raw=args.put("op",op).put("handle",name).toString()
    require(raw.toByteArray().size<=11900){"Сократите ответы бота"}
    return personnel(uid,null,"bot:"+staffText(raw))
}
private fun hashBotKey(token:String)=java.security.MessageDigest.getInstance("SHA-256").digest(token.toByteArray()).joinToString(""){"%02x".format(it)}
private fun botName(s:String)=s.trim().removePrefix("@").lowercase().take(28)

@Composable private fun BotField(label:String,value:String,max:Int,change:(String)->Unit){
    OutlinedTextField(value,{change(it.take(max))},label={Text(label)},modifier=Modifier.fillMaxWidth(),singleLine=max<100,maxLines=if(max<100)1 else 5)
}

@Composable internal fun BotBinding(uid:String,feed:String){
    var opened by remember(feed){mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var notice by remember(feed){mutableStateOf("")}
    var selected by remember(feed){mutableStateOf("")}
    var list by remember(feed){mutableStateOf(listOf<String>())}
    val scope=rememberCoroutineScope()
    fun load(handle:String?){
        busy=true;notice=""
        scope.launch{
            runCatching{withContext(Dispatchers.IO){
                val r=requestBot(uid,if(handle==null)"binding" else "bind",handle.orEmpty(),JSONObject().put("feed",feed))
                val a=requestBot(uid,"mine").getJSONArray("items")
                r.getString("handle") to List(a.length()){a.getJSONObject(it).getString("handle")}
            }}.onSuccess{selected=it.first;list=it.second;opened=true}.onFailure{notice=it.message.orEmpty()}
            busy=false
        }
    }
    OutlinedButton(onClick={if(opened)opened=false else load(null)},enabled=!busy){Text(tr("Бот-модератор"))}
    if(opened){
        Text(if(selected.isEmpty())"Бот отключён" else "Подключён @$selected")
        var journal by remember(feed){mutableStateOf<JSONArray?>(null)}
        OutlinedButton(enabled=!busy,onClick={
            busy=true
            scope.launch{
                try{journal=withContext(Dispatchers.IO){requestBot(uid,"history","",JSONObject().put("feed",feed)).getJSONArray("items")}}
                catch(e:Exception){notice=e.message.orEmpty()}
                finally{busy=false}
            }
        }){Icon(Icons.Default.History,null);Text(tr(" Журнал наказаний"))}
        journal?.let{events->ModJournal(events){journal=null}}
        Text(tr("Команды владельца в чате канала"),style=MaterialTheme.typography.titleSmall)
        Text("/warn @имя  ·  /unban @имя\n/mute @имя 60  ·  /ban @имя 1440\nСрок в минутах. Без срока мут длится час, бан действует до снятия. /unban также сбрасывает предупреждения.",fontSize=13.sp)
        var pardon by remember(feed){mutableStateOf("")}
        BotField("@имя участника",pardon,33){pardon=it}
        TextButton(enabled=!busy&&pardon.trim().removePrefix("@").matches(Regex("[a-zA-Z0-9_]{3,32}")),onClick={
            val name=pardon.trim().removePrefix("@")
            busy=true
            scope.launch{
                notice=try{
                    val r=withContext(Dispatchers.IO){requestBot(uid,"forgive",name,JSONObject().put("feed",feed))}
                    if(r.optBoolean("cleared"))"@$name · предупреждения и ограничения сняты" else "Нет ограничений для @$name"
                }catch(e:Exception){e.message.orEmpty()}
                busy=false
            }
        }){Text(tr("Снять ограничения и сбросить предупреждения"))}
        if(list.isEmpty())Text(tr("Создайте бота в SCP-BotFather"))
        list.forEach{h->TextButton(enabled=!busy&&h!=selected,onClick={load(h)}){Text("Подключить @$h")}}
        if(selected.isNotEmpty())TextButton(enabled=!busy,onClick={load("")}){Text(tr("Отключить"))}
    }
    if(notice.isNotBlank())Text(notice)
}
@Composable internal fun BotFather(uid:String,xp:Long?,level:Int){
    var opened by remember(uid){mutableStateOf(false)}
    TextButton(onClick={opened=true},modifier=Modifier.fillMaxWidth()){
        Icon(Icons.Default.SmartToy,null);Spacer(Modifier.width(10.dp));Text("SCP-BotFather")
        Spacer(Modifier.weight(1f));Text(tr("Мои боты  ›"))
    }
    if(opened)ChatWindow({opened=false}){BotDesk(uid,xp,level){opened=false}}
}
@Composable private fun BotDesk(uid:String,xp:Long?,level:Int,initial:String="",exit:()->Unit){
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var screen by remember{mutableStateOf("home")}
    var help by remember{mutableStateOf(false)}
    var handle by remember{mutableStateOf("")}
    var query by remember{mutableStateOf("")}
    var robots by remember{mutableStateOf(JSONArray())}
    var config by remember{mutableStateOf(JSONObject())}
    var rev by remember{mutableIntStateOf(0)}
    var busy by remember{mutableStateOf(false)}
    var status by remember{mutableStateOf("")}
    var secret by remember{mutableStateOf("")}
    var keyed by remember{mutableStateOf(false)}
    var confirm by remember{mutableStateOf("")}
    var input by remember{mutableStateOf("")}
    var chat by remember{mutableStateOf(JSONObject())}
    var log by remember{mutableStateOf(listOf<Pair<Boolean,String>>())}
    var details by remember{mutableStateOf(JSONObject())}
    var rootButtons by remember{mutableStateOf(JSONArray())}
    var bulletin by remember(handle){mutableStateOf("")}
    fun personal(text:String)=text.replace("{xp}",xp?.toString()?:"—").replace("{level}","L$level")
    fun call(op:String,h:String="",args:JSONObject=JSONObject(),done:(JSONObject)->Unit){
        if(busy)return
        busy=true;status=""
        scope.launch{
            runCatching{withContext(Dispatchers.IO){requestBot(uid,op,h,args)}}
                .onSuccess{done(it)}.onFailure{status=it.message?:"Сбой связи"}
            busy=false
        }
    }
    fun home(){
        screen="home";secret="";log=emptyList();input=""
        call("mine"){robots=it.getJSONArray("items")}
    }
    fun open(h:String){
        call("chat",h){handle=h;chat=it;rootButtons=it.getJSONArray("buttons");screen="chat";input="";log=emptyList();secret=""}
    }
    fun send(text:String,consent:Boolean=false){
        call("send",handle,JSONObject().put("text",text).put("consent",consent)){
            chat=JSONObject(chat.toString()).put("buttons",it.getJSONArray("buttons")).put("nested",it.optBoolean("nested"));log=(log+listOf(true to text,false to personal(it.getString("answer")))).takeLast(100)
            if(input.trim()==text)input=""
        }
    }
    fun key(issue:Boolean){
        val token=if(issue)"scpb_"+java.util.UUID.randomUUID().toString().replace("-","")+java.util.UUID.randomUUID().toString().replace("-","") else ""
        call("key",handle,JSONObject().put("hash",if(issue)hashBotKey(token) else "")){
            keyed=it.optBoolean("hasKey");secret=token;status=if(issue)"Скопируйте ключ сейчас" else "Ключ отозван"
        }
    }
    var deleting by remember{mutableStateOf(false)}
    LaunchedEffect(uid){if(initial.isEmpty())home() else open(initial)}
    fun edit(h:String){
        call("get",h){
            details=it;config=it.getJSONObject("config");rev=it.getInt("revision")
            keyed=it.optBoolean("hasKey");handle=h;screen="edit";secret=""
        }
    }
    if(deleting)AlertDialog(onDismissRequest={deleting=false},title={Text("Удалить @$handle?")},
        text={Text(tr("Бот исчезнет из поиска. Команды, ключ API, очередь запросов и привязки к каналам будут удалены без восстановления. Адрес освободится."))},
        confirmButton={TextButton(onClick={
            deleting=false
            call("delete",handle,JSONObject().put("revision",rev)){
                robots=JSONArray(List(robots.length()){robots.getJSONObject(it)}.filter{it.optString("handle")!=handle})
                config=JSONObject();secret="";log=emptyList();input=""
                if(initial.isNotEmpty())exit() else {screen="home";status="Бот удалён"}
            }
        }){Text(tr("Удалить"),color=Color(0xffff7575))}},dismissButton={TextButton(onClick={deleting=false}){Text(tr("Отмена"))}})

    androidx.activity.compose.BackHandler(screen!="home"){if(!busy){if(initial.isNotEmpty())exit() else home()}}
    Column(Modifier.fillMaxSize().padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            IconButton(enabled=!busy,onClick={if(screen=="home" || initial.isNotEmpty())exit() else home()}){Icon(Icons.Default.ArrowBack,"Назад")}
            if(screen=="chat"){
                if(chat.optString("avatar").isEmpty())BotIcon(handle) else {CommunityAvatar(chat.optString("avatar"),40);Spacer(Modifier.width(8.dp))}
            }
            Column(Modifier.weight(1f)){
                Text(if(screen=="chat")chat.optString("title") else "SCP-BotFather",fontSize=21.sp,maxLines=1)
                TerminalCode(if(screen=="chat")"ПОЛЬЗОВАТЕЛЬСКИЙ БОТ  •  @$handle" else "FOUNDATION  //  BOT STUDIO")
            }
            if(screen=="chat"&&chat.optBoolean("mine"))IconButton(enabled=!busy,onClick={edit(handle)}){Icon(Icons.Default.Edit,"Редактировать бота")}
            if(screen=="edit"&&rev>0)IconButton(enabled=!busy,onClick={deleting=true}){Icon(Icons.Default.Delete,"Удалить бота",tint=Color(0xffff8585))}
            IconButton(onClick={help=true}){Icon(Icons.Default.Info,"Инструкция")}
        }
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        androidx.compose.animation.AnimatedVisibility(visible=status.isNotBlank()){Text(status,Modifier.padding(6.dp))}
        when(screen){
            "home"->Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                Button(enabled=!busy,onClick={
                    details=JSONObject();handle="";rev=0;screen="edit";status="";keyed=false
                    config=JSONObject("""{"title":"","welcome":"","words":[],"external":false,"fallback":"Выберите команду в меню.","rules":[{"trigger":"/start","answer":"Добро пожаловать!","button":"Начать"}]}""")
                }){Text(tr("+ Создать бота"))}
                BotField("@имя бота",query,29){query=it}
                OutlinedButton(enabled=!busy&&query.isNotBlank(),onClick={open(botName(query))}){Text(tr("Открыть бота"))}
                TextButton(onClick={help=true}){Text(tr("Как создать и подключить бота"))}
                HorizontalDivider()
                Text("Мои боты · "+robots.length())
                for(i in 0 until robots.length()){
                    val entry=robots.getJSONObject(i)
                    val h=entry.getString("handle")
                    Row(Modifier.fillMaxWidth().background(Color(0xff151c26),RoundedCornerShape(16.dp)).padding(6.dp),verticalAlignment=Alignment.CenterVertically){
                        BotIcon(h)
                        Column(Modifier.weight(1f).clickable(enabled=!busy){open(h)}.padding(10.dp)){
                            Text(entry.getString("title"));Text("@$h",fontSize=13.sp)
                        }
                        IconButton(enabled=!busy,onClick={copyMessage(ctx,"@$h");status="Адрес скопирован"}){Icon(Icons.Default.ContentCopy,"Копировать имя")}
                        IconButton(enabled=!busy,onClick={call("get",h){
                            details=it;config=it.getJSONObject("config");rev=it.getInt("revision")
                            keyed=it.optBoolean("hasKey");handle=h;screen="edit"
                        }}){Icon(Icons.Default.Settings,"Настроить")}
                    }
                }
                TextButton(enabled=!busy,onClick={home()}){Text(tr("Обновить"))}
            }
            "edit"->Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                if(rev==0)BotField("Адрес, например news_bot",handle,28){handle=botName(it)} else Text("@$handle")
                fun change(k:String,v:Any){config=JSONObject(config.toString()).put(k,v)}
                BotField("Название",config.optString("title"),36){change("title",it)}
                BotField("Описание профиля",config.optString("description"),240){change("description",it)}
                BotField("Приветствие при открытии",config.optString("intro"),400){change("intro",it)}
                if(rev==0)Text(tr("После создания откройте настройки для загрузки фото и просмотра статистики."),fontSize=13.sp)
                if(rev>0){
                    val stats=details.optJSONObject("stats")
                    OutlinedCard(Modifier.fillMaxWidth()){
                        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                            Text(tr("Аудитория"),style=MaterialTheme.typography.titleMedium)
                            Text("Пользователей · "+(stats?.optInt("users")?:0)+"    Сообщений · "+(stats?.optInt("messages")?:0))
                            Text("Подписчиков · "+(stats?.optInt("subscribers")?:0),color=Color(0xff9acaef))
                            androidx.compose.runtime.key(handle){BotArt(details,busy){field,image->
                                call("art",handle,JSONObject().put("field",field).put("image",image)){
                                    details=JSONObject(details.toString()).put(field,image);status="Изображение сохранено"
                                }
                            }}
                            BotField("Рассылка через SCP-Helper",bulletin,400){bulletin=it}
                            OutlinedButton(enabled=!busy&&bulletin.isNotBlank(),onClick={confirm="broadcast"}){Text(tr("Проверить рассылку"))}
                        }
                    }
                }
                Text(tr("В ответах и приветствии можно использовать {username}, {xp}, {level}, {balance}."),fontSize=13.sp)
                Text("Команды и автоответы · "+config.getJSONArray("rules").length()+"/20",style=MaterialTheme.typography.titleMedium)
                Text(tr("Начните команду с / для меню. Добавьте подпись, чтобы показать кнопку под ответом."),fontSize=13.sp,color=Color(0xff9bbada))
                val rules=config.getJSONArray("rules")
                for(i in 0 until rules.length()){
                    val rule=rules.getJSONObject(i)
                    fun update(k:String,v:String){
                        val next=JSONArray(rules.toString());next.getJSONObject(i).put(k,v);change("rules",next)
                    }
                    OutlinedCard(Modifier.animateContentSize()){
                        Column(Modifier.padding(10.dp)){
                            BotField("Команда или фраза",rule.optString("trigger"),50){update("trigger",it)}
                            BotField("Автоответ",rule.optString("answer"),400){update("answer",it)}
                            BotField("Кнопка · по желанию",rule.optString("button"),32){update("button",it)}
                            BotField("Родительская команда · например /shop",rule.optString("parent"),50){update("parent",it)}
                            TextButton(onClick={val next=JSONArray(rules.toString());next.remove(i);change("rules",next)}){Text(tr("Убрать команду"))}
                        }
                    }
                }
                TextButton(enabled=rules.length()<20,onClick={change("rules",JSONArray(rules.toString()).put(JSONObject()))}){Text(tr("+ Добавить команду"))}
                BotField("Ответ на другие сообщения",config.optString("fallback"),400){change("fallback",it)}
                HorizontalDivider()
                Text(tr("Модерация канала"))
                BotField("Приветствие в SCP-Helper",config.optString("welcome"),200){change("welcome",it)}
                var words by remember{mutableStateOf(config.getJSONArray("words").let{a->List(a.length()){a.getString(it)}.joinToString(", ")})}
                BotField("Стоп-слова через запятую",words,780){words=it;change("words",JSONArray(it.split(',').map{w->w.trim()}.filter{w->w.isNotBlank()}))}
                val ban=config.optString("penalty","mute")=="ban"
                val duration=config.optInt("minutes",60)
                val durationOk=duration in (if(ban)0 else 1)..525600
                OutlinedCard(Modifier.fillMaxWidth().animateContentSize()){
                    Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                        Text(tr("Защита обсуждений"),style=MaterialTheme.typography.titleMedium)
                        for((key,label,hint) in listOf(
                            Triple("spam","Повторы","Третье совпадение за 30 секунд"),
                            Triple("flood","Антифлуд","Больше 5 сообщений за 10 секунд"),
                            Triple("raid","Защита от рейдов","От 5 вступлений за минуту · новички временно только читают"),
                            Triple("links","Ссылки","Веб-адреса и домены"),
                            Triple("ads","Реклама","Типовые рекламные фразы. Другие добавьте в стоп-слова."),
                            Triple("exempt","Исключения","Владелец и помощники с правом управления публикациями")
                        )){
                            Row(verticalAlignment=Alignment.CenterVertically){
                                Column(Modifier.weight(1f).padding(end=8.dp)){
                                    Text(label,style=MaterialTheme.typography.titleSmall)
                                    Text(hint,fontSize=12.sp,lineHeight=16.sp,color=Color(0xff9daec1))
                                }
                                Switch(config.optBoolean(key,key=="exempt"),{change(key,it)})
                            }
                        }
                        HorizontalDivider()
                        val threshold=config.optInt("limit",3)
                        Text("Порог предупреждений · $threshold",style=MaterialTheme.typography.titleMedium)
                        Slider(value=threshold.toFloat(),onValueChange={change("limit",Math.round(it))},valueRange=1f..10f,steps=8)
                        Text(tr("Каждое сообщение со стоп-словом удаляется до публикации. Чат и комментарии одного канала имеют общий счётчик."),fontSize=13.sp)
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            FilterChip(!ban,{change("penalty","mute");if(duration==0)change("minutes",60)},{Text(tr("Мут"))})
                            FilterChip(ban,{change("penalty","ban")},{Text(tr("Бан"))})
                        }
                        Text(if(ban)"Закрыть чтение и отправку в обсуждении" else "Разрешить только чтение обсуждения",fontSize=13.sp)
                        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                            for((n,label) in listOf(15 to "15 мин",60 to "1 ч",1440 to "Сутки",10080 to "Неделя",0 to "Навсегда")){
                                if(n!=0||ban)FilterChip(duration==n,{change("minutes",n)},{Text(label)})
                            }
                        }
                        BotField("Длительность в минутах",if(duration<0)"" else duration.toString(),6){v->
                            if(v.all{it.isDigit()})change("minutes",v.toIntOrNull()?:-1)
                        }
                        Text(if(!durationOk)"Укажите от 1 до 525600 минут" else if(duration==0)"Бессрочно · до снятия владельцем" else "После окончания срока счётчик обнулится.",fontSize=12.sp)
                    }
                }
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text(tr("Неизвестные фразы в API"),Modifier.weight(1f))
                    Switch(config.optBoolean("external"),{change("external",it)})
                }
                Button(enabled=durationOk&&!busy&&handle.isNotBlank()&&config.optString("title").isNotBlank(),onClick={
                    val clean=JSONObject(config.toString())
                    val a=clean.getJSONArray("rules")
                    for(i in 0 until a.length()){val r=a.getJSONObject(i);r.put("button",r.optString("button"))}
                    call(if(rev==0)"create" else "save",handle,JSONObject().put("config",clean).put("revision",rev)){
                        rev=it.getInt("revision");status="Сохранено · @$handle"
                    }
                }){Text(if(rev==0)"Создать бота" else "Сохранить изменения")}
                if(rev>0){
                    OutlinedButton(enabled=!busy,onClick={open(handle)}){Text(tr("Открыть сохранённую версию"))}
                    Text(tr("API разработчика"))
                    TextButton(enabled=!busy,onClick={confirm="key"}){Text(if(keyed)"Перевыпустить ключ" else "Получить ключ")}
                    if(keyed)TextButton(enabled=!busy,onClick={confirm="revoke"}){Text(tr("Отозвать ключ"))}
                    if(secret.isNotEmpty())Button(onClick={copyMessage(ctx,secret);secret="";status="Ключ скопирован"}){Text(tr("Скопировать ключ один раз"))}
                }
            }
            "chat"->{
                val scroll=rememberLazyListState()
                val buttons=chat.getJSONArray("buttons")
                val commands=chat.optJSONArray("commands")?:buttons
                var menu by remember{mutableStateOf(false)}
                val options=List(commands.length()){commands.getJSONObject(it)}
                LaunchedEffect(log){if(log.isNotEmpty())scroll.animateScrollToItem(log.size)}
                LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=scroll,verticalArrangement=Arrangement.spacedBy(8.dp)){
                    item{
                        Column(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Color(0xff172b44),Color(0xff141821))),RoundedCornerShape(18.dp)).padding(16.dp)){
                            if(chat.optString("cover").isNotEmpty())CommunityAvatar(chat.optString("cover"),cover=true)
                            Text(chat.optString("title"),style=MaterialTheme.typography.titleLarge)
                            Text("@$handle  ·  Команд "+commands.length()+"  ·  Кнопок "+buttons.length(),color=Color(0xffa6cbef),fontSize=13.sp)
                            if(chat.optString("description").isNotBlank())Text(chat.optString("description"),Modifier.padding(vertical=6.dp))
                            if(chat.optString("intro").isNotBlank())Text(personal(chat.optString("intro")),color=Color(0xffb9dbfa))
                            TextButton(enabled=!busy,onClick={
                                call("subscribe",handle,JSONObject().put("enabled",!chat.optBoolean("subscribed"))){
                                    chat=JSONObject(chat.toString()).put("subscribed",it.getBoolean("subscribed"))
                                }
                            }){Text(if(chat.optBoolean("subscribed"))"Отписаться от рассылки" else "Подписаться · SCP-Helper")}
                            if(chat.optBoolean("external"))Text(tr("Подключён внешний API"),fontSize=12.sp)
                            if(log.isEmpty()&&options.any{it.optString("trigger")=="/start"})TextButton(enabled=!busy,onClick={send("/start")}){Text(tr("Начать диалог →"))}
                        }
                    }
                    items(log.size){i->
                        val (mine,text)=log[i]
                        Column(Modifier.fillMaxWidth(),horizontalAlignment=if(mine)Alignment.End else Alignment.Start){
                            Surface(shape=RoundedCornerShape(16.dp,16.dp,if(mine)3.dp else 16.dp,if(mine)16.dp else 3.dp),
                                color=if(mine)Color(0xff385776) else Color(0xff181e26),contentColor=Color.White){
                                Text(text,Modifier.widthIn(max=290.dp).padding(12.dp))
                            }
                            if(!mine&&i==log.lastIndex)for(pair in (0 until buttons.length()).chunked(2)){
                                Row(Modifier.fillMaxWidth(.91f).padding(top=4.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                                    for(n in pair){
                                        val button=buttons.getJSONObject(n)
                                        FilledTonalButton(modifier=Modifier.weight(1f),enabled=!busy,shape=RoundedCornerShape(9.dp),contentPadding=PaddingValues(6.dp),
                                            onClick={menu=false;send(button.getString("trigger"))}){Text(button.getString("button"),fontSize=14.sp)}
                                    }
                                }
                            }
                        }
                    }
                }
                if(chat.optBoolean("nested"))TextButton(onClick={chat=JSONObject(chat.toString()).put("nested",false).put("buttons",rootButtons)}){Text(tr("← Главное меню"))}
                androidx.compose.animation.AnimatedVisibility(visible=menu||input.startsWith("/")){
                    Column(Modifier.fillMaxWidth().heightIn(max=210.dp).background(Color(0xff151c26),RoundedCornerShape(16.dp)).verticalScroll(rememberScrollState())){
                        val shown=options.filter{menu||it.optString("trigger").startsWith(input,true)}
                        if(shown.isEmpty())Text(tr("Нет доступных команд"),Modifier.padding(12.dp))
                        shown.forEach{r->
                            val cmd=r.getString("trigger")
                            Row(Modifier.fillMaxWidth().clickable(enabled=!busy){menu=false;input="";send(cmd)}.padding(13.dp)){
                                Text(cmd,Modifier.weight(1f),color=Color(0xff93caff))
                                Text(r.optString("button"),Modifier.weight(1f))
                            }
                        }
                    }
                }
                Row(verticalAlignment=Alignment.CenterVertically){
                    FilledTonalButton(onClick={menu=!menu},contentPadding=PaddingValues(10.dp)){
                        Icon(if(menu)Icons.Default.Close else Icons.Default.Menu,"Команды",Modifier.size(18.dp))
                        Text(tr(" Меню"))
                    }
                    Spacer(Modifier.width(6.dp))
                    OutlinedTextField(input,{menu=false;input=it.take(400)},enabled=!busy,modifier=Modifier.weight(1f),shape=RoundedCornerShape(24.dp),maxLines=4,placeholder={Text(tr("Сообщение"))})
                    IconButton(enabled=!busy&&input.isNotBlank(),onClick={
                        if(chat.optBoolean("external"))confirm="send" else send(input.trim())
                    }){Icon(Icons.Default.Send,"Отправить")}
                }
            }
        }
    }
    if(confirm=="broadcast")AlertDialog(onDismissRequest={confirm=""},title={Text(tr("Отправить подписчикам?"))},
        text={Column(Modifier.verticalScroll(rememberScrollState())){Text(bulletin);Text(tr("Через SCP-Helper · одна рассылка в час"),color=Color(0xff9acaef))}},
        confirmButton={TextButton(enabled=!busy,onClick={
            confirm=""
            call("broadcast",handle,JSONObject().put("text",bulletin)){
                status="В очереди SCP-Helper · "+it.optInt("sent")
                if(it.optInt("sent")>0)bulletin=""
            }
        }){Text(tr("Отправить"))}},dismissButton={TextButton(onClick={confirm=""}){Text(tr("Отмена"))}})
    else if(confirm!="")AlertDialog(onDismissRequest={confirm=""},title={Text(if(confirm=="send")"Отправить боту?" else "Изменить ключ API?")},
        text={Text(if(confirm=="send")"Если команда не задана, разработчик получит текст через API. Не отправляйте пароли и коды." else "Старый ключ и очередь необработанных запросов перестанут быть доступны.")},
        confirmButton={TextButton(onClick={val action=confirm;confirm="";if(action=="send")send(input.trim(),true) else key(action=="key")}){Text(tr("Продолжить"))}},
        dismissButton={TextButton(onClick={confirm=""}){Text(tr("Отмена"))}})
    if(help)AlertDialog(onDismissRequest={help=false},title={Text(tr("Инструкция"))},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text(tr("1. Нажмите «Создать бота». Адрес начинается с латинской буквы и заканчивается на bot. Используйте 5–28 букв, цифр или _. Например, news_bot."))
            Text(tr("2. Задайте название и ответ /start. Добавьте фразу «правила», ответ и подпись кнопки «Правила». Совпадение всей фразы без учёта регистра. До 20 команд."))
            Text(tr("3. Сохраните и откройте бота. Поделитесь @именем. Друг найдёт бота через Контакты по названию или @адресу. Меню рядом с вводом показывает команды. Карандаш открывает редактор владельца, корзина удаляет бота. История диалога хранится до выхода."))
            Text("4. Для канала задайте приветствие и до 24 стоп-слов через запятую. Сохраните. В профиле своего канала выберите «Бот-модератор» и подключите бота. Он отклоняет комментарии со стоп-словами даже внутри слов. Приветствие приходит новым подписчикам в SCP-Helper.")
            Text(tr("5. API необязателен. В настройках получите ключ. Для ответов из программы включите «Неизвестные фразы в API» и сохраните. Запрашивайте getUpdates, ответьте через reply за 24 часа. Ключ нельзя публиковать."))
            Text(tr("6. В редакторе добавьте описание и приветствие. Пример — Привет, @{username}! У тебя {xp} XP, уровень {level}, баланс {balance} SC. После создания нажмите «Аватар» или «Обложка». Выбранное фото сохраняется сразу."))
            Text(tr("7. Сделайте /shop с кнопкой «Магазин» и ответом «Выбери раздел». Добавьте /items с кнопкой «Товары», ответом и родителем /shop. Сохраните. Кнопка «Товары» появится после /shop. У верхнего уровня родитель пустой. Циклы запрещены."))
            Text(tr("8. Подписка включается в карточке бота. В редакторе введите текст, нажмите «Проверить рассылку» и подтвердите. Не чаще раза в час. Выпуск доступен в SCP-Helper до 24 часов. Отписка там же, где подписка."))
            Text(tr("9. Статистика обновляется при открытии редактора. Считаются уникальные собеседники и подписчики, принятые сообщения и активные подписки. Рассылки не подставляют переменные."))
            Text(tr("10. Для модерации задайте порог, фильтры и срок. В чате владелец может отправить /warn @имя, /mute @имя 60, /ban @имя или /unban @имя. Журнал находится в профиле канала → Бот-модератор."))
            TextButton(onClick={copyMessage(ctx,BuildConfig.DIRECTORY_ORIGIN+"/v1/bot")}){Text(tr("Скопировать адрес API"))}
        }
    },confirmButton={TextButton(onClick={help=false}){Text(tr("Закрыть"))}})
}

@Composable private fun BotIcon(h:String){
    Box(Modifier.padding(end=8.dp).size(38.dp).background(Brush.linearGradient(listOf(
        Color.hsv((h.hashCode() and 0xffff)%360f,.6f,.82f),Color(0xff233047))),RoundedCornerShape(19.dp)),
        contentAlignment=Alignment.Center){Icon(Icons.Default.SmartToy,null,tint=Color.White)}
}

@Composable internal fun BotResults(uid:String,q:String,xp:Long?,level:Int){
    if(q.length !in 2..36)return
    var items by remember(uid,q){mutableStateOf(JSONArray())}
    var active by remember{mutableStateOf("")}
    var error by remember(q){mutableStateOf(false)}
    var refresh by remember{mutableIntStateOf(0)}
    LaunchedEffect(uid,q,refresh){
        delay(450)
        try{items=withContext(Dispatchers.IO){requestBot(uid,"search",q).getJSONArray("items")};error=false}
        catch(e:CancellationException){throw e}
        catch(e:Exception){error=true}
    }
    if(error)TextButton(onClick={refresh++}){Text(tr("Поиск ботов недоступен · Повторить"))}
    if(active!=""){
        fun close(){active="";items=JSONArray();refresh++}
        ChatWindow({close()}){BotDesk(uid,xp,level,active){close()}}
    }
    Column(Modifier.fillMaxWidth().animateContentSize().heightIn(max=185.dp).verticalScroll(rememberScrollState())){
        for(i in 0 until items.length()){
            val entry=items.getJSONObject(i)
            val h=entry.getString("handle")
            Row(Modifier.fillMaxWidth().clickable{active=h}.padding(8.dp),verticalAlignment=Alignment.CenterVertically){
                BotIcon(h)
                Column(Modifier.weight(1f)){
                    Text(entry.getString("title"),maxLines=1)
                    Text("@$h · "+if(entry.optBoolean("mine"))"Ваш бот" else "Бот",fontSize=13.sp,color=Color(0xff94bbe0))
                }
                Icon(Icons.Default.ChevronRight,"Открыть бота")
            }
        }
    }
}

@Composable private fun ModJournal(events:JSONArray,close:()->Unit){
    val format=remember{java.text.SimpleDateFormat("dd.MM.yyyy HH:mm",java.util.Locale.getDefault())}
    ChatWindow(close){
        Column(Modifier.fillMaxSize().padding(horizontal=14.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                IconButton(onClick=close){Icon(Icons.Default.ArrowBack,"Назад")}
                Text(tr("Журнал наказаний"),style=MaterialTheme.typography.titleLarge)
            }
            Text(tr("Последние 100 действий · без текста сообщений"),fontSize=13.sp,color=Color(0xff9daec1))
            if(events.length()==0)Text(tr("Нарушений пока нет"),Modifier.padding(18.dp))
            LazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(vertical=12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                items(events.length()){i->
                    val item=events.getJSONObject(i)
                    val kind=item.optString("kind")
                    val count=item.optInt("strikes")
                    val until=item.optLong("until_ms")
                    val title=when(kind){"mute"->"Мут";"ban"->"Бан";else->if(count>0)"Предупреждение №$count" else "Снятие ограничений"}
                    val actor=if(item.isNull("actor"))"Бот" else "@"+item.optString("actor")
                    val name=if(item.isNull("username"))"Участник" else "@"+item.optString("username")
                    Column(Modifier.fillMaxWidth().background(Color(0xff151d26),RoundedCornerShape(16.dp)).padding(14.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                        Text("$name · $title",color=if(kind.isNotEmpty())Color(0xffffa19a) else Color(0xffacd3fc))
                        Text(item.optString("reason"),color=Color.White)
                        if(kind.isNotEmpty())Text(if(until==0L)"Бессрочно" else "До "+format.format(java.util.Date(until)),fontSize=13.sp,color=Color.LightGray)
                        Text(actor+" · "+format.format(java.util.Date(item.optLong("stamp"))),fontSize=12.sp,color=Color(0xff9daec1))
                    }
                }
            }
        }
    }
}

@Composable private fun BotArt(details:JSONObject,busy:Boolean,save:(String,String)->Unit){
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var field by remember{mutableStateOf("avatar")}
    var processing by remember{mutableStateOf(false)}
    var failed by remember{mutableStateOf(false)}
    val picker=androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()){uri->
        if(uri!=null)scope.launch{
            processing=true;failed=false
            try{save(field,withContext(Dispatchers.IO){thumbnail(ctx,uri,field=="cover")})}
            catch(e:Exception){failed=true}
            finally{processing=false}
        }
    }
    if(details.optString("cover").isNotBlank())CommunityAvatar(details.optString("cover"),cover=true)
    if(details.optString("avatar").isNotBlank())CommunityAvatar(details.optString("avatar"),56)
    Row(Modifier.horizontalScroll(rememberScrollState())){
        for((id,label) in listOf("avatar" to "Аватар","cover" to "Обложка")){
            OutlinedButton(enabled=!busy&&!processing,onClick={field=id;picker.launch("image/*")}){Text(label)}
            if(details.optString(id).isNotEmpty())IconButton(enabled=!busy&&!processing,onClick={save(id,"")}){Icon(Icons.Default.Close,"Убрать · $label")}
        }
    }
    Text(tr("Фото сохраняется сразу. Обложка обрезается по центру в формате 3:1."),fontSize=12.sp)
    if(processing)LinearProgressIndicator(Modifier.fillMaxWidth())
    if(failed)Text(tr("Не удалось подготовить фото"))
}
