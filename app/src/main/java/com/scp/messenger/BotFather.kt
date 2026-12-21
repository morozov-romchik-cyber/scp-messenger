package com.scp.messenger

import androidx.compose.foundation.*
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
    OutlinedButton(onClick={if(opened)opened=false else load(null)},enabled=!busy){Text("Бот-модератор")}
    if(opened){
        Text(if(selected.isEmpty())"Бот отключён" else "Подключён @$selected")
        if(list.isEmpty())Text("Создайте бота в SCP-BotFather")
        list.forEach{h->TextButton(enabled=!busy&&h!=selected,onClick={load(h)}){Text("Подключить @$h")}}
        if(selected.isNotEmpty())TextButton(enabled=!busy,onClick={load("")}){Text("Отключить")}
    }
    if(notice.isNotBlank())Text(notice)
}
@Composable internal fun BotFather(uid:String){
    var opened by remember(uid){mutableStateOf(false)}
    TextButton(onClick={opened=true},modifier=Modifier.fillMaxWidth()){
        Icon(Icons.Default.SmartToy,null);Spacer(Modifier.width(10.dp));Text("SCP-BotFather")
        Spacer(Modifier.weight(1f));Text("Мои боты  ›")
    }
    if(opened)ChatWindow({opened=false}){BotDesk(uid){opened=false}}
}
@Composable private fun BotDesk(uid:String,exit:()->Unit){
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
        call("chat",h){handle=h;chat=it;screen="chat";input="";log=emptyList();secret=""}
    }
    fun send(text:String,consent:Boolean=false){
        call("send",handle,JSONObject().put("text",text).put("consent",consent)){
            chat=it;log=(log+listOf(true to text,false to it.getString("answer"))).takeLast(100)
            if(input.trim()==text)input=""
        }
    }
    fun key(issue:Boolean){
        val token=if(issue)"scpb_"+java.util.UUID.randomUUID().toString().replace("-","")+java.util.UUID.randomUUID().toString().replace("-","") else ""
        call("key",handle,JSONObject().put("hash",if(issue)hashBotKey(token) else "")){
            keyed=it.optBoolean("hasKey");secret=token;status=if(issue)"Скопируйте ключ сейчас" else "Ключ отозван"
        }
    }
    LaunchedEffect(uid){home()}
    androidx.activity.compose.BackHandler(screen!="home"){if(!busy)home()}
    Column(Modifier.fillMaxSize().padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            IconButton(enabled=!busy,onClick={if(screen=="home")exit() else home()}){Icon(Icons.Default.ArrowBack,"Назад")}
            Column(Modifier.weight(1f)){
                Text(if(screen=="chat")chat.optString("title") else "SCP-BotFather",fontSize=21.sp,maxLines=1)
                TerminalCode(if(screen=="chat")"ПОЛЬЗОВАТЕЛЬСКИЙ БОТ  •  @$handle" else "FOUNDATION  //  BOT STUDIO")
            }
            IconButton(onClick={help=true}){Icon(Icons.Default.Info,"Инструкция")}
        }
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(status.isNotBlank())Text(status)
        when(screen){
            "home"->Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                Button(enabled=!busy,onClick={
                    handle="";rev=0;screen="edit";status="";keyed=false
                    config=JSONObject("""{"title":"","welcome":"","words":[],"external":false,"fallback":"Выберите команду в меню.","rules":[{"trigger":"/start","answer":"Добро пожаловать!","button":"Начать"}]}""")
                }){Text("+ Создать бота")}
                BotField("@имя бота",query,29){query=it}
                OutlinedButton(enabled=!busy&&query.isNotBlank(),onClick={open(botName(query))}){Text("Открыть бота")}
                TextButton(onClick={help=true}){Text("Как создать и подключить бота")}
                HorizontalDivider()
                Text("Мои боты · "+robots.length())
                for(i in 0 until robots.length()){
                    val entry=robots.getJSONObject(i)
                    val h=entry.getString("handle")
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Column(Modifier.weight(1f).clickable(enabled=!busy){open(h)}.padding(10.dp)){
                            Text(entry.getString("title"));Text("@$h",fontSize=13.sp)
                        }
                        IconButton(enabled=!busy,onClick={copyMessage(ctx,"@$h")}){Icon(Icons.Default.ContentCopy,"Копировать имя")}
                        IconButton(enabled=!busy,onClick={call("get",h){
                            config=it.getJSONObject("config");rev=it.getInt("revision")
                            keyed=it.optBoolean("hasKey");handle=h;screen="edit"
                        }}){Icon(Icons.Default.Settings,"Настроить")}
                    }
                }
                TextButton(enabled=!busy,onClick={home()}){Text("Обновить")}
            }
            "edit"->Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                if(rev==0)BotField("Адрес, например news_bot",handle,28){handle=botName(it)} else Text("@$handle")
                fun change(k:String,v:Any){config=JSONObject(config.toString()).put(k,v)}
                BotField("Название",config.optString("title"),36){change("title",it)}
                Text("Команды и автоответы",style=MaterialTheme.typography.titleMedium)
                val rules=config.getJSONArray("rules")
                for(i in 0 until rules.length()){
                    val rule=rules.getJSONObject(i)
                    fun update(k:String,v:String){
                        val next=JSONArray(rules.toString());next.getJSONObject(i).put(k,v);change("rules",next)
                    }
                    OutlinedCard{
                        Column(Modifier.padding(10.dp)){
                            BotField("Команда или фраза",rule.optString("trigger"),50){update("trigger",it)}
                            BotField("Автоответ",rule.optString("answer"),400){update("answer",it)}
                            BotField("Кнопка · по желанию",rule.optString("button"),32){update("button",it)}
                            TextButton(onClick={val next=JSONArray(rules.toString());next.remove(i);change("rules",next)}){Text("Убрать команду")}
                        }
                    }
                }
                TextButton(enabled=rules.length()<20,onClick={change("rules",JSONArray(rules.toString()).put(JSONObject()))}){Text("+ Добавить команду")}
                BotField("Ответ на другие сообщения",config.optString("fallback"),400){change("fallback",it)}
                HorizontalDivider()
                Text("Модерация канала")
                BotField("Приветствие в SCP-Helper",config.optString("welcome"),200){change("welcome",it)}
                var words by remember{mutableStateOf(config.getJSONArray("words").let{a->List(a.length()){a.getString(it)}.joinToString(", ")})}
                BotField("Стоп-слова через запятую",words,780){words=it;change("words",JSONArray(it.split(',').map{w->w.trim()}.filter{w->w.isNotBlank()}))}
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text("Неизвестные фразы в API",Modifier.weight(1f))
                    Switch(config.optBoolean("external"),{change("external",it)})
                }
                Button(enabled=!busy&&handle.isNotBlank()&&config.optString("title").isNotBlank(),onClick={
                    val clean=JSONObject(config.toString())
                    val a=clean.getJSONArray("rules")
                    for(i in 0 until a.length()){val r=a.getJSONObject(i);r.put("button",r.optString("button"))}
                    call(if(rev==0)"create" else "save",handle,JSONObject().put("config",clean).put("revision",rev)){
                        rev=it.getInt("revision");status="Сохранено · @$handle"
                    }
                }){Text(if(rev==0)"Создать бота" else "Сохранить изменения")}
                if(rev>0){
                    OutlinedButton(enabled=!busy,onClick={open(handle)}){Text("Открыть сохранённую версию")}
                    Text("API разработчика")
                    TextButton(enabled=!busy,onClick={confirm="key"}){Text(if(keyed)"Перевыпустить ключ" else "Получить ключ")}
                    if(keyed)TextButton(enabled=!busy,onClick={confirm="revoke"}){Text("Отозвать ключ")}
                    if(secret.isNotEmpty())Button(onClick={copyMessage(ctx,secret);secret="";status="Ключ скопирован"}){Text("Скопировать ключ один раз")}
                }
            }
            "chat"->{
                val scroll=rememberLazyListState()
                LaunchedEffect(log){if(log.isNotEmpty())scroll.scrollToItem(log.lastIndex)}
                LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=scroll,verticalArrangement=Arrangement.spacedBy(8.dp)){
                    items(log.size){i->
                        val (mine,text)=log[i]
                        Box(Modifier.fillMaxWidth(),contentAlignment=if(mine)Alignment.CenterEnd else Alignment.CenterStart){
                            OutlinedCard(Modifier.fillMaxWidth(.86f)){Text(text,Modifier.padding(12.dp))}
                        }
                    }
                }
                val buttons=chat.getJSONArray("buttons")
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    for(i in 0 until buttons.length()){
                        val b=buttons.getJSONObject(i)
                        OutlinedButton(enabled=!busy,onClick={send(b.getString("trigger"))}){Text(b.getString("button"))}
                    }
                }
                Row(verticalAlignment=Alignment.CenterVertically){
                    OutlinedTextField(input,{input=it.take(400)},enabled=!busy,modifier=Modifier.weight(1f),maxLines=4,placeholder={Text("Сообщение боту")})
                    IconButton(enabled=!busy&&input.isNotBlank(),onClick={
                        if(chat.optBoolean("external"))confirm="send" else send(input.trim())
                    }){Icon(Icons.Default.Send,"Отправить")}
                }
            }
        }
    }
    if(confirm!="")AlertDialog(onDismissRequest={confirm=""},title={Text(if(confirm=="send")"Отправить боту?" else "Изменить ключ API?")},
        text={Text(if(confirm=="send")"Если команда не задана, разработчик получит текст через API. Не отправляйте пароли и коды." else "Старый ключ и очередь необработанных запросов перестанут быть доступны.")},
        confirmButton={TextButton(onClick={val action=confirm;confirm="";if(action=="send")send(input.trim(),true) else key(action=="key")}){Text("Продолжить")}},
        dismissButton={TextButton(onClick={confirm=""}){Text("Отмена")}})
    if(help)AlertDialog(onDismissRequest={help=false},title={Text("Инструкция")},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text("1. Нажмите «Создать бота». Адрес начинается с латинской буквы и заканчивается на bot. Используйте 5–28 букв, цифр или _. Например, news_bot.")
            Text("2. Задайте название и ответ /start. Добавьте фразу «правила», ответ и подпись кнопки «Правила». Совпадение всей фразы без учёта регистра. До 20 команд.")
            Text("3. Сохраните и откройте бота. Поделитесь @именем. Друг вводит его в SCP-BotFather → Открыть бота. История диалога хранится до выхода.")
            Text("4. Для канала задайте приветствие и до 24 стоп-слов через запятую. Сохраните. В профиле своего канала выберите «Бот-модератор» и подключите бота. Он отклоняет комментарии со стоп-словами даже внутри слов. Приветствие приходит новым подписчикам в SCP-Helper.")
            Text("5. API необязателен. В настройках получите ключ. Для ответов из программы включите «Неизвестные фразы в API» и сохраните. Запрашивайте getUpdates, ответьте через reply за 24 часа. Ключ нельзя публиковать.")
            TextButton(onClick={copyMessage(ctx,BuildConfig.DIRECTORY_ORIGIN+"/v1/bot")}){Text("Скопировать адрес API")}
        }
    },confirmButton={TextButton(onClick={help=false}){Text("Закрыть")}})
}
