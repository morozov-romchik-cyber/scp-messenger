package com.scp.messenger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.asImageBitmap

internal class ChatDeck(ctx:android.content.Context,uid:String,peer:String,group:Boolean=false){
    val prefs=ctx.getSharedPreferences("appearance-$uid",0)
    val key=(if(group)"g-" else "d-")+peer
    var page by mutableStateOf("")
    var translation=""
    var pins by mutableStateOf(prefs.getString("pins-$key",prefs.getString("pin-$key","")).orEmpty().split(',').filter{it.isNotEmpty()})
    fun toggle(id:String){
        pins=if(id in pins)pins-id else listOf(id)+pins
        prefs.edit().remove("pin-$key").putString("pins-$key",pins.joinToString(",")).apply()
    }
}

@Composable internal fun MoreActions(content:@Composable (()->Unit)->Unit){
    var open by remember{mutableStateOf(false)}
    Box{
        IconButton(onClick={open=true}){Icon(Icons.Default.MoreVert,"Действия",tint=Color.White)}
        DropdownMenu(expanded=open,onDismissRequest={open=false},modifier=Modifier.widthIn(max=310.dp).background(Color(0xff101010))){
            content{open=false}
        }
    }
}
@Composable internal fun Choice(icon:ImageVector,title:String,action:()->Unit){
    DropdownMenuItem(text={Text(title,color=Color.White,fontSize=15.sp)},leadingIcon={Icon(icon,null,tint=Color.LightGray)},onClick=action)
}
@Composable internal fun DeckMenu(deck:ChatDeck,muted:Boolean?,toggle:()->Unit,video:(()->Unit)?=null,personal:Boolean=false){
    MoreActions{close->
        fun show(name:String){close();deck.page=name}
        if(muted!=null)Choice(if(muted)Icons.Default.VolumeOff else Icons.Default.VolumeUp,if(muted)"Включить уведомления" else "Отключить уведомления"){close();toggle()}
        Choice(Icons.Default.Lock,"PIN-код чата"){show("pinlock")}
        if(video!=null)Choice(Icons.Default.Videocam,"Видеозвонок"){close();video()}
        Choice(Icons.Default.Search,"Поиск"){show("Поиск")}
        Choice(Icons.Default.PushPin,"Закреплённые сообщения"){show("Закреплённые")}
        Choice(Icons.Default.Wallpaper,"Изменить обои"){show("Обои")}
        if(personal)Choice(Icons.Default.CleaningServices,"Очистить историю"){show("Очистить историю")}
        Choice(Icons.Default.KeyboardArrowUp,"К первому сообщению"){show("first")}
        Choice(Icons.Default.DateRange,"Перейти к дате"){show("date")}
        if(personal){
            Choice(Icons.Default.Mic,"Смена голоса"){show("Голос при прослушивании")}
            if(muted!=null)Choice(Icons.Default.Wifi,"Соединение и P2P"){show("network")}
            Choice(Icons.Default.Translate,"Перевести сообщение"){show("Перевести сообщение")}
            Choice(Icons.Default.Language,"Перевод перед отправкой"){show("Перевод черновика")}
            if(muted!=null)Choice(Icons.Default.DeleteOutline,"Удалить чат"){show("Удалить чат")}
        }
    }
}
@Composable internal fun DeckPages(deck:ChatDeck,rows:List<LocalMessage>,group:Boolean,pick:()->Unit,reset:(()->Unit)?,jump:(Int)->Unit){
    val ctx=LocalContext.current
    val page=deck.page
    fun close(){deck.page=""}
    fun body(m:LocalMessage)=if(group)org.json.JSONObject(m.body).optString("text").let{if(isArt(it))"Стикер" else it.ifBlank{"Вложение"}} else m.summary6()
    val pinned=remember(rows,deck.pins){val map=rows.indices.associateBy{rows[it].id};deck.pins.mapNotNull{map[it]}}
    fun go(i:Int){close();if(i>=0)jump(i+1) else android.widget.Toast.makeText(ctx,"Сообщений нет",0).show()}
    var current by remember(pinned){mutableIntStateOf(0)}
    val accent=Color(0xffa9c2dd)
    if(page=="Закреплённые")ChatWindow({close()}){
        var confirm by remember{mutableStateOf(false)}
        val ordered=pinned.sorted()
        val count=ordered.size
        val label=when{
            count%100 in 11..14->"закреплённых сообщений"
            count%10==1->"закреплённое сообщение"
            count%10 in 2..4->"закреплённых сообщения"
            else->"закреплённых сообщений"
        }
        Column(Modifier.fillMaxSize()){
            Row(verticalAlignment=Alignment.CenterVertically){
                IconButton(onClick={close()}){Icon(Icons.Default.ArrowBack,"Назад")}
                Text("$count $label",fontSize=18.sp)
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth().background(Color(0xff0c1014)),reverseLayout=true,contentPadding=PaddingValues(10.dp)){
                items(count){i->
                    val j=count-1-i
                    val n=ordered[j]
                    val m=rows[n]
                    val date=java.text.SimpleDateFormat("d MMMM yyyy",java.util.Locale.getDefault())
                    val day=date.format(java.util.Date(m.createdAt))
                    Column(Modifier.fillMaxWidth().padding(vertical=5.dp)){
                        if(j==0||day!=date.format(java.util.Date(rows[ordered[j-1]].createdAt)))Text(day,Modifier.align(Alignment.CenterHorizontally).padding(8.dp),fontSize=12.sp)
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            IconButton(onClick={go(n)}){Icon(Icons.Default.ArrowForward,"В чат")}
                            Column(Modifier.weight(1f).background(if(m.outgoing)Color(0xff445569) else Color(0xff1d252e),androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).clickable{go(n)}.padding(12.dp)){
                                if(m.kind=="file")Icon(Icons.Default.InsertDriveFile,null)
                                Text(body(m),color=Color.White)
                                Text(java.text.SimpleDateFormat("HH:mm",java.util.Locale.getDefault()).format(java.util.Date(m.createdAt)),Modifier.align(Alignment.End),fontSize=11.sp,color=Color.LightGray)
                            }
                            IconButton(onClick={deck.toggle(m.id)}){Icon(Icons.Default.Close,"Открепить")}
                        }
                    }
                }
            }
            TextButton(enabled=count>0,modifier=Modifier.fillMaxWidth(),onClick={confirm=true}){Text(tr("ОТКРЕПИТЬ ВСЕ СООБЩЕНИЯ"),color=accent)}
        }
        if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text(tr("Снять все закрепления?"))},text={Text(tr("Сообщения останутся в переписке."))},
            confirmButton={TextButton(onClick={
                deck.pins=emptyList();deck.prefs.edit().remove("pin-"+deck.key).remove("pins-"+deck.key).apply();close()
            }){Text(tr("Открепить все"))}},dismissButton={TextButton(onClick={confirm=false}){Text(tr("Отмена"))}})
    }
    pinned.getOrNull(current)?.let{n->
        Row(Modifier.fillMaxWidth().background(Color(0xff171717)).padding(start=14.dp),verticalAlignment=Alignment.CenterVertically){
            Box(Modifier.width(3.dp).height(36.dp).background(accent))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).clickable{go(n);current=(current+1)%pinned.size}){
                Text("Закреплённое сообщение · "+(current+1)+"/"+pinned.size,fontSize=13.sp,color=accent)
                Text(body(rows[n]),maxLines=1,overflow=TextOverflow.Ellipsis,color=Color.White)
            }
            IconButton(onClick={deck.page="Закреплённые"}){Icon(Icons.Default.PushPin,"Все закреплённые",tint=accent)}
            IconButton(onClick={deck.toggle(rows[n].id)}){Icon(Icons.Default.Close,"Открепить")}
        }
    }
    if(page.startsWith("go:"))LaunchedEffect(page){go(rows.indexOfFirst{it.id==page.removePrefix("go:")})}
    if(page=="first")LaunchedEffect(deck){go(if(rows.isEmpty())-1 else 0)}
    if(page=="date")DisposableEffect(deck){
        val cal=java.util.Calendar.getInstance()
        val dialog=android.app.DatePickerDialog(ctx,{_,y,m,d->
            cal.clear();cal.set(y,m,d)
            val start=cal.timeInMillis
            cal.add(java.util.Calendar.DATE,1)
            go(rows.indexOfFirst{it.createdAt in start until cal.timeInMillis})
        },cal.get(1),cal.get(2),cal.get(5))
        dialog.setOnDismissListener{close()};dialog.show()
        onDispose{dialog.dismiss()}
    }
    if(page in listOf("Обои","Поиск","Голос при прослушивании","Перевести сообщение")){
        var q by remember(page){mutableStateOf("")}
        AlertDialog(onDismissRequest={close()},title={Text(page)},text={Column{
            when(page){
                "Обои"->{
                    TextButton(onClick={close();pick()}){Text(tr("Выбрать изображение"))}
                    if(reset!=null)TextButton(onClick={reset();close()}){Text(tr("Вернуть стандартный фон"))}
                }
                "Голос при прослушивании"->listOf("Обычный" to 1f,"Низкий" to .75f,"Высокий" to 1.4f).forEach{(label,pitch)->
                    TextButton(onClick={deck.prefs.edit().putFloat("pitch-"+deck.key,pitch).apply();close()}){Text(label)}
                }
                else->{
                    OutlinedTextField(q,{q=it},label={Text(tr("Найти"))},singleLine=true)
                    val hits=rows.indices.reversed().filter{body(rows[it]).contains(q,true)}
                    if(hits.isEmpty())Text(tr("Нет сообщений"))
                    LazyColumn(Modifier.heightIn(max=380.dp)){items(hits.size){i->
                        val n=hits[i]
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Text(body(rows[n]),Modifier.weight(1f).clickable{
                                if(page=="Перевести сообщение"){
                                    deck.page="Перевод";deck.translation=body(rows[n])
                                }else go(n)
                            }.padding(vertical=12.dp),maxLines=3,overflow=TextOverflow.Ellipsis)

                        }
                        HorizontalDivider()
                    }}
                }
            }
        }},confirmButton={TextButton(onClick={close()}){Text(tr("Закрыть"))}})
    }
}

@Composable internal fun TranslateDraft(deck:ChatDeck,draft:String,apply:(String)->Unit){
    val outgoing=deck.page=="Перевод черновика"
    var source by remember{mutableStateOf(if(outgoing)draft else deck.translation)}
    var error by remember{mutableStateOf("")}
    val launcher=androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()){result->
        val translated=result.data?.getCharSequenceExtra(android.content.Intent.EXTRA_PROCESS_TEXT)?.toString()
        if(!translated.isNullOrBlank())source=translated
    }
    AlertDialog(onDismissRequest={deck.page=""},title={Text(deck.page)},text={Column{
        OutlinedTextField(source,{source=it},maxLines=5)
        Text(tr("Выберите переводчик и язык в нём. Выделенный текст будет передан приложению. Если результат не вернулся, вставьте его вручную."),fontSize=13.sp)
        TextButton(enabled=source.isNotBlank(),onClick={
            val intent=android.content.Intent(android.content.Intent.ACTION_PROCESS_TEXT).setType("text/plain")
                .putExtra(android.content.Intent.EXTRA_PROCESS_TEXT,source).putExtra(android.content.Intent.EXTRA_PROCESS_TEXT_READONLY,false)
            runCatching{launcher.launch(android.content.Intent.createChooser(intent,"Выберите переводчик"))}.onFailure{error="Нет приложения для перевода"}
        }){Text(tr("Выбрать переводчик"))}
        Text(error)
    }},confirmButton={if(outgoing)TextButton(enabled=source.toByteArray().size<=LanTransport.MAX_BYTES,onClick={apply(source);deck.page=""}){Text(tr("В черновик"))}},
        dismissButton={TextButton(onClick={deck.page=""}){Text(tr("Закрыть"))}})
}

@Composable internal fun PeerPage(store:LocalStore,id:String,name:String,display:String,history:List<LocalMessage>,
    alerts:android.content.SharedPreferences,shelves:android.content.SharedPreferences,close:()->Unit,remove:()->Unit,
    timer:()->Unit,jump:(String)->Unit,portrait:@Composable ()->Unit,status:@Composable ()->Unit,
    gift:@Composable (()->Unit)->Unit,info:@Composable ()->Unit){
    val ctx=LocalContext.current
    var alias by remember(id){mutableStateOf(shelves.getString("alias-$id",null))}
    var muted by remember(id){mutableStateOf(alerts.getBoolean(id,false))}
    var page by remember{mutableStateOf("")}
    var tab by remember{mutableIntStateOf(0)}
    val accent=Color(0xffa9c2dd)
    val tabs=listOf("Подарки","Медиа","Файлы","Ссылки","Голосовые")
    val entries=remember(history,tab,id){history.asReversed().filter{m->
        m.peer==id && !m.style6().hidden && when(tab){
            0->giftNumber(m.body)!=null
            1->m.visual()||m.isRoundClip()
            2->m.kind=="file"&&!m.visual()&&!m.isRoundClip()&&!m.body.startsWith("voice-")
            3->m.summary6().contains("://")
            else->m.kind=="file"&&m.body.startsWith("voice-")
        }
    }}
    Column(Modifier.fillMaxSize().background(Color.Black)){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            IconButton(onClick=close){Icon(Icons.Default.ArrowBack,"Назад")}
            Spacer(Modifier.weight(1f))
            IconButton(onClick={close();LiveCall.dial(id,name,true)}){Icon(Icons.Default.Videocam,"Видеозвонок")}
            IconButton(onClick={close();LiveCall.dial(id,name,false)}){Icon(Icons.Default.Call,"Позвонить")}
            MoreActions{dismiss->
                Choice(Icons.Default.Timer,"Автоудаление"){dismiss();timer()}
                Choice(Icons.Default.Share,"Поделиться контактом"){
                    dismiss()
                    val intent=android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT,"SCP Messenger · @$name")
                    ctx.startActivity(android.content.Intent.createChooser(intent,"Поделиться контактом"))
                }
                Choice(Icons.Default.Edit,"Изменить контакт"){dismiss();page="alias"}
                Choice(Icons.Default.Block,"Заблокировать и удалить контакт"){dismiss();remove()}
                Choice(Icons.Default.CardGiftcard,"Отправить подарок"){dismiss();page="gift"}
                if(android.os.Build.VERSION.SDK_INT>=26)Choice(Icons.Default.AddToHomeScreen,"Создать ярлык"){
                    dismiss()
                    val ok=runCatching{
                        val intent=android.content.Intent(ctx,MainActivity::class.java).setAction(android.content.Intent.ACTION_VIEW).putExtra("peer",id)
                        val shortcut=android.content.pm.ShortcutInfo.Builder(ctx,"chat-$id").setShortLabel(alias?:display).setIntent(intent).build()
                        ctx.getSystemService(android.content.pm.ShortcutManager::class.java)?.requestPinShortcut(shortcut,null)==true
                    }.getOrDefault(false)
                    if(!ok)android.widget.Toast.makeText(ctx,"Ярлыки недоступны",0).show()
                }
            }
        }
        LazyColumn(Modifier.fillMaxWidth(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
            item{
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
                    portrait()
                    Column(Modifier.weight(1f)){
                        Text(alias?:display,fontSize=23.sp,color=Color.White)
                        status()
                    }
                    FilledIconButton(onClick=close,modifier=Modifier.size(54.dp)){Icon(Icons.Default.ChatBubbleOutline,"Написать")}
                }
            }
            item{
                Text(tr("Информация"),color=accent)
                Column(Modifier.fillMaxWidth().clickable{copyMessage(ctx,"@$name")}.padding(vertical=12.dp)){
                    Text("@$name",fontSize=18.sp);Text(tr("Имя пользователя"),color=Color.Gray,fontSize=13.sp)
                }
                Column(Modifier.fillMaxWidth().clickable{copyMessage(ctx,id)}){
                    Text(id,maxLines=1,overflow=TextOverflow.Ellipsis);Text(tr("Идентификатор контакта"),color=Color.Gray,fontSize=13.sp)
                }
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text(tr("Уведомления"),Modifier.weight(1f))
                    Switch(checked=!muted,onCheckedChange={muted=!it;alerts.edit().putBoolean(id,muted).apply()})
                }
            }
            item{Column(verticalArrangement=Arrangement.spacedBy(8.dp)){info()}}
            item{
                Row(Modifier.horizontalScroll(rememberScrollState())){
                    tabs.forEachIndexed{i,t->Column(Modifier.clickable{tab=i}){
                        Text(t,Modifier.padding(12.dp),color=if(tab==i)accent else Color.Gray)
                        if(tab==i)Box(Modifier.width(72.dp).height(3.dp).background(accent))
                    }}
                }
                HorizontalDivider()
                if(entries.isEmpty())Text(tr("В этом чате пока пусто"),Modifier.padding(vertical=20.dp),color=Color.Gray)
            }
            items(entries.size){i->
                val m=entries[i]
                Column(Modifier.fillMaxWidth().background(Color(0xff161616),androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).clickable{jump(m.id)}.padding(14.dp)){
                    if(tab==1 && m.state !in setOf("offered","download_unavailable","download_requested")){
                        key(m.id){
                            val thumb by produceState<android.graphics.Bitmap?>(null,m.id){
                                value=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){
                                    runCatching{preview(ctx,store,m,360,m.body.substringAfterLast('.').lowercase() in setOf("mp4","webm","mkv","mov","3gp","m4v"))}.getOrNull()
                                }
                            }
                            thumb?.let{Image(it.asImageBitmap(),"Медиа",Modifier.fillMaxWidth().heightIn(max=200.dp))}
                        }
                    }
                    Text(if(tab==0)gifts[giftNumber(m.body)!!] else m.summary6(),fontSize=if(tab==0)22.sp else 16.sp,maxLines=3,overflow=TextOverflow.Ellipsis)
                    Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(m.createdAt)),color=Color.Gray,fontSize=12.sp)
                }
            }
        }
    }
    if(page=="alias"){
        var value by remember{mutableStateOf(alias.orEmpty())}
        AlertDialog(onDismissRequest={page=""},title={Text(tr("Имя на этом устройстве"))},text={OutlinedTextField(value,{value=it.take(40)},singleLine=true,placeholder={Text(display)})},
            confirmButton={TextButton(onClick={alias=value.trim().takeIf{it.isNotEmpty()};shelves.edit().putString("alias-$id",alias).apply();page=""}){Text(tr("Сохранить"))}})
    }
    if(page=="gift")gift{page=""}
}
