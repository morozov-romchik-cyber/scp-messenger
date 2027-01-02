package com.scp.messenger
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import com.google.mlkit.nl.translate.*

@Composable internal fun Translate994(body:String,close:()->Unit){
    val target=UiLanguage.current
    val fallback=if(target=="en")"ru" else "en"
    var source by remember(body){mutableStateOf(when{
        body.any{it in '一'..'龥'}->"zh"
        body.any{it in 'А'..'я'}->"ru"
        else->"en"
    }.takeIf{it!=target}?:fallback)}
    var to by remember(target){mutableStateOf(target)}
    var result by remember(source,to){mutableStateOf("")}
    var running by remember{mutableStateOf(false)}
    val client=remember(source,to){if(source==to)null else Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(to).build())}
    DisposableEffect(client){onDispose{client?.close()}}
    AlertDialog(onDismissRequest=close,title={Text(tr("Перевести"))},text={
        Column(Modifier.verticalScroll(rememberScrollState())){
            for(i in 0..1){
                Text(tr(if(i==0)"Исходный язык" else "Язык перевода"))
                Row(Modifier.horizontalScroll(rememberScrollState())){
                    UiLanguage.choices.keys.forEach{code->
                        FilterChip(enabled=!running,selected=(if(i==0)source else to)==code,
                            onClick={if(i==0)source=code else to=code},label={Text(code.uppercase())})
                    }
                }
            }
            Text(tr("При первом переводе загрузятся языковые пакеты."),fontSize=12.sp)
            if(running)LinearProgressIndicator()
            if(result.isNotEmpty())SelectionContainer{Text(result)}
        }
    },confirmButton={TextButton(enabled=client!=null && !running,onClick={
        running=true
        result=""
        client?.downloadModelIfNeeded()?.onSuccessTask{client.translate(body)}?.addOnCompleteListener{
            result=if(it.isSuccessful)it.result else tr("Повторить перевод")
            running=false
        }
    }){Text(tr("Перевести"))}},dismissButton={TextButton(onClick=close){Text(tr("Закрыть"))}})
}

@Composable internal fun Download994(store:LocalStore,item:LocalMessage){
    var stalled121 by remember(item.id){mutableStateOf(false)}
    var bytes by remember(item.id){mutableLongStateOf(0L)}
    var speed by remember(item.id){mutableLongStateOf(0L)}
    LaunchedEffect(item.id){
        var last=0L
        var changedAt=android.os.SystemClock.elapsedRealtime()
        while(true){
            val pos=withContext(Dispatchers.IO){store.lanProgress122(item)?:store.nextOffset(item)}
            val now=android.os.SystemClock.elapsedRealtime()
            if(pos!=bytes)changedAt=now
            stalled121=now-changedAt>5000L
            speed=if(last==0L)0L else (pos-bytes).coerceAtLeast(0)*1000/(now-last).coerceAtLeast(1)
            last=now
            bytes=pos
            delay(850)
        }
    }
    val ratio=(bytes.toFloat()/item.size.coerceAtLeast(1)).coerceIn(0f,1f)
    LinearProgressIndicator(progress={ratio},modifier=Modifier.fillMaxWidth())
    Text("${(100*ratio).toInt()}%  ·  ${speed122(speed)}",fontSize=12.sp)
    if(stalled121)RetryRange121(item.peer,item.id)
}

@Composable internal fun Burst994(emoji:String,close:()->Unit){
    val t=remember{androidx.compose.animation.core.Animatable(0f)}
    LaunchedEffect(emoji){t.animateTo(1f,androidx.compose.animation.core.tween(1150));close()}
    BoxWithConstraints(Modifier.fillMaxSize()){
        repeat(15){i->
            val phase=(t.value*1.35f-i%4*0.1f).coerceIn(0f,1f)
            Text(emoji,Modifier.offset(x=(maxWidth-54.dp)*((i*37%100)/100f),y=maxHeight*(1f-phase)-55.dp),
                fontSize=(24+i%4*6).sp,color=Color.White.copy(alpha=1f-phase))
        }
    }
}

@Composable private fun Story994(store:LocalStore,peers:List<TrustedPeer>,changed:()->Unit,close:()->Unit){
    val ctx=LocalContext.current
    var media by remember{mutableStateOf<android.net.Uri?>(null)}
    val pick=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){if(it!=null)media=it}
    var body by remember{mutableStateOf("")}
    var selected by remember{mutableStateOf(peers.map{it.id}.toSet())}
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    AlertDialog(onDismissRequest={if(!busy)close()},title={Text(tr("История на 24 часа"))},text={
        Column(Modifier.verticalScroll(rememberScrollState())){
            Text(tr("Все контакты увидят историю в ленте на 24 часа. В чатах она не появится."))
            TextButton(enabled=!busy,onClick={if(media!=null)media=null else pick.launch(arrayOf("image/*","video/*"))}){
                Text(tr(if(media==null)"Добавить фото или видео" else "Убрать вложение"))
            }
            OutlinedTextField(body,{if(it.length<=400)body=it},enabled=!busy)
            if(error)Text(tr("Повторить"),color=Color.Red)
        }
    },confirmButton={TextButton(enabled=!busy && selected.isNotEmpty() && (body.isNotBlank() || media!=null),onClick={
        busy=true
        val ids=selected
        val text=NoteStyle("◉ 24h\n"+body.trim(),until=System.currentTimeMillis()+86400000L).wire()
        scope.launch{
            val uri=media
            selected=withContext(Dispatchers.IO){
                if(uri==null)runCatching{store.sendStory119(ids,text);emptySet<String>()}.getOrDefault(ids)
                else ids.filter{peer->runCatching{
                    val mime=ctx.contentResolver.getType(uri)?:error("MIME")
                    val ext=android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?:error("MIME")
                    require(ext in listOf("jpg","jpeg","png","webp","bmp","heif","heic","gif","avif","mp4","webm","mkv","mov","3gp","m4v"))
                    store.saveAttachment(peer,"story-"+System.currentTimeMillis()+"."+ext,uri,text,offline=true)
                }.isFailure}.toSet()
            }
            busy=false;error=selected.isNotEmpty();changed();if(!error)close()
        }
    }){Text(tr("Опубликовать")+" · "+selected.size)}},dismissButton={TextButton(enabled=!busy,onClick={close()}){Text(tr("Отмена"))}})
}

@Composable internal fun Stories119(store:LocalStore,session:RelaySession,peers:List<TrustedPeer>,profiles:Map<String,PublicProfile>,revision:Int,changed:()->Unit,chat:(TrustedPeer)->Unit){
    val ctx=LocalContext.current
    var create by remember{mutableStateOf(false)}
    var show by remember{mutableStateOf<String?>(null)}
    var rows by remember(store){mutableStateOf(emptyList<LocalMessage>())}
    val seen=remember(session.uid){ctx.getSharedPreferences("story119_"+session.uid,0)}
    var mark by remember{mutableIntStateOf(0)}
    val own by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null,session.uid){
        value=withContext(Dispatchers.IO){runCatching{ProfileAppearance(ctx,session.uid).loadAvatar()?.asImageBitmap()}.getOrNull()}
    }
    LaunchedEffect(store,revision,peers.map{it.id}){
        while(isActive){
            val allow=peers.filterNot{pinSet(ctx,session.uid,"d-"+it.id)}.map{it.id}.toSet()
            rows=withContext(Dispatchers.IO){runCatching{store.stories119(System.currentTimeMillis()).filter{it.outgoing || it.peer in allow}}.getOrDefault(emptyList())}
            delay(15000)
        }
    }
    val adult=LocalChatLook.current.adult
    val groups=remember(rows,adult,peers){rows.filter{(adult || !it.markedAdult()) && peers.any{p->p.id==it.peer}}.groupBy{if(it.outgoing)"" else it.peer}.mapValues{(_,v)->v.distinctBy{it.style6().until to it.style6().text}}}
    val authors=listOf("")+peers.filter{it.id in groups}.sortedByDescending{groups[it.id]?.lastOrNull()?.createdAt?:0L}.map{it.id}
    val list=authors.flatMap{groups[it].orEmpty()}
    var compact by remember{mutableStateOf(false)}
    if(compact)Row(Modifier.fillMaxWidth().clickable{compact=false}.padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
        Row(horizontalArrangement=Arrangement.spacedBy((-8).dp)){
            for(p in peers.filter{it.id in groups}.take(3))Box(Modifier.border(2.dp,Color(0xff65dfbd),CircleShape).padding(2.dp)){
                ChatAvatar(store,session,p,profiles[p.id],31,fetch=false)
            }
        }
        Text("  "+tr("Истории")+" · "+list.size+"  ⌄",color=Color.White)
    }else Row(Modifier.fillMaxWidth().padding(top=9.dp),verticalAlignment=Alignment.CenterVertically){
    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())){
        for(id in authors.take(maxOf(9,groups.size+1)))key(id){
            val p=peers.find{it.id==id}
            val stories=groups[id].orEmpty()
            val fresh=remember(stories,mark){stories.firstOrNull{it.createdAt>seen.getLong(id,0L)}}
            Column(Modifier.width(74.dp).clickable{
                if(stories.isNotEmpty())show=(fresh?:stories.first()).id
                else if(p!=null)chat(p) else create=true
            },horizontalAlignment=Alignment.CenterHorizontally){
                Box(Modifier.size(62.dp),contentAlignment=Alignment.Center){
                    Canvas(Modifier.size(58.dp)){
                        if(stories.isNotEmpty()){
                            val arc=360f/stories.size
                            stories.forEachIndexed{i,m->
                                val paint=if(m.createdAt>seen.getLong(id,0L))androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xff75f16a),Color(0xff47dff5))) else androidx.compose.ui.graphics.SolidColor(Color.Gray)
                                drawArc(paint,-90f+i*arc,if(stories.size==1)360f else arc-minOf(5f,arc/4),false,style=androidx.compose.ui.graphics.drawscope.Stroke(2.5.dp.toPx()))
                            }
                        }
                    }
                    if(p==null)ProfileAvatar(own,Modifier.size(49.dp)) else ChatAvatar(store,session,p,profiles[id],48,fetch=false)
                    if(p==null)Box(Modifier.align(Alignment.BottomEnd).size(26.dp).clip(CircleShape).background(Color.White).clickable{create=true},contentAlignment=Alignment.Center){
                        Icon(androidx.compose.material.icons.Icons.Default.Add,tr("История на 24 часа"),tint=Color.Black)
                    }
                }
                Text(p?.username?:tr("Моя история"),fontSize=11.sp,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,color=Color.White)
            }
        }
    }
    IconButton(onClick={compact=true},modifier=Modifier.size(32.dp)){
        Icon(androidx.compose.material.icons.Icons.Default.KeyboardArrowUp,tr("Свернуть"),tint=Color.LightGray)
    }
    }
    if(create)Story994(store,peers,changed){create=false}
    val index=list.indexOfFirst{it.id==show}
    if(index>=0){
        val item=list[index]
        val author=if(item.outgoing)"" else item.peer
        fun move(n:Int){show=list.getOrNull(index+n)?.id}
        key(item.id){
            LaunchedEffect(item.id,item.state){
                if(item.state=="offered" && !item.outgoing){
                    withContext(Dispatchers.IO){runCatching{store.requestDownload(item)}}
                    changed()
                }
            }
            val ready=item.state !in setOf("offered","download_requested","download_unavailable")
            val video=item.kind=="file" && item.body.substringAfterLast('.').lowercase() in setOf("mp4","webm","mkv","mov","3gp","m4v")
            val caption=item.style6().text.substringAfter('\n')
            val progress=remember{androidx.compose.animation.core.Animatable(0f)}
            var loaded by remember{mutableStateOf(item.kind=="text")}
            LaunchedEffect(ready,loaded){
                if(ready && (loaded || video)){
                    seen.edit().putLong(author,maxOf(item.createdAt,seen.getLong(author,0L))).apply()
                    mark++
                    if(!video){progress.animateTo(1f,androidx.compose.animation.core.tween(7000,easing=androidx.compose.animation.core.LinearEasing));move(1)}
                }
            }
            LaunchedEffect(item.id){delay((item.style6().until-System.currentTimeMillis()).coerceAtLeast(0L));show=null}
            ChatWindow({show=null}){
                Column(Modifier.fillMaxSize().background(Color.Black).padding(12.dp)){
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(3.dp)){
                        for(m in groups[author].orEmpty())LinearProgressIndicator(progress={when{m.id==item.id->progress.value;m.createdAt<item.createdAt->1f;else->0f}},modifier=Modifier.weight(1f),color=Color.White)
                    }
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text(if(item.outgoing)tr("Моя история") else "@"+peers.firstOrNull{it.id==author}?.username,Modifier.weight(1f),color=Color.White)
                        TextButton(onClick={show=null}){Text(tr("Закрыть"))}
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xff113430),Color(0xff10111a)))),contentAlignment=Alignment.Center){
                        when{
                            !ready->Column{
                                ChatMedia(store,item){if(item.state!="download_requested")runCatching{store.requestDownload(item);changed()}}
                                if(item.state=="download_requested")Download994(store,item)
                            }
                            video->Movie(store,item,Modifier){move(1)}
                            item.kind=="file"->{
                                var failed by remember{mutableStateOf(false)}
                                val photo by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null,item.id){
                                    value=withContext(Dispatchers.IO){runCatching{preview(ctx,store,item,1600,false)?.asImageBitmap()}.getOrNull()}
                                    loaded=value!=null;failed=value==null
                                }
                                if(failed)Text(tr("Не удалось открыть фото"),color=Color.White) else photo?.let{Image(it,null,Modifier.fillMaxSize())}?:CircularProgressIndicator()
                            }
                            else->Text(caption,Modifier.verticalScroll(rememberScrollState()).padding(25.dp),color=Color.White,fontSize=23.sp,lineHeight=30.sp)
                        }
                        if(ready)Row(Modifier.fillMaxWidth().fillMaxHeight(.76f)){
                            Box(Modifier.weight(1f).fillMaxHeight().clickable{move(-1)})
                            Spacer(Modifier.weight(2f))
                            Box(Modifier.weight(1f).fillMaxHeight().clickable{move(1)})
                        }
                    }
                    if(item.kind=="file" && caption.isNotBlank())Text(caption,Modifier.heightIn(max=110.dp).verticalScroll(rememberScrollState()).padding(10.dp),color=Color.White)
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                        TextButton(onClick={move(-1)}){Text("‹  "+tr("Назад"))}
                        TextButton(onClick={move(1)}){Text(tr("Далее")+"  ›")}
                    }
                }
            }
        }
    }
}
