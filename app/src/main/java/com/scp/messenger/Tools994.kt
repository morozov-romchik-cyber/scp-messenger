package com.scp.messenger
import androidx.compose.material.icons.filled.Add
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
    var bytes by remember(item.id){mutableLongStateOf(0L)}
    var speed by remember(item.id){mutableLongStateOf(0L)}
    LaunchedEffect(item.id){
        var last=0L
        while(true){
            val pos=withContext(Dispatchers.IO){store.nextOffset(item)}
            val now=android.os.SystemClock.elapsedRealtime()
            speed=if(last==0L)0L else (pos-bytes).coerceAtLeast(0)*1000/(now-last).coerceAtLeast(1)
            last=now
            bytes=pos
            delay(850)
        }
    }
    val ratio=(bytes.toFloat()/item.size.coerceAtLeast(1)).coerceIn(0f,1f)
    LinearProgressIndicator(progress={ratio},modifier=Modifier.fillMaxWidth())
    Text("${(100*ratio).toInt()}%  ·  ${speed/1024} KiB/s",fontSize=12.sp)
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

@Composable internal fun Story994(store:LocalStore,peers:List<TrustedPeer>,changed:()->Unit){
    var open by remember{mutableStateOf(false)}
    Rail116(androidx.compose.material.icons.Icons.Default.Add,tr("История на 24 часа"),true){open=true}
    if(!open)return
    var body by remember{mutableStateOf("")}
    var selected by remember{mutableStateOf(setOf<String>())}
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    AlertDialog(onDismissRequest={if(!busy)open=false},title={Text(tr("История на 24 часа"))},text={
        Column(Modifier.verticalScroll(rememberScrollState())){
            Text(tr("Отправить исчезающий текст в выбранные личные чаты"))
            OutlinedTextField(body,{if(it.length<=400)body=it},enabled=!busy)
            if(error)Text(tr("Повторить"),color=Color.Red)
            peers.forEach{p->Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                Checkbox(p.id in selected,{selected=if(it)selected+p.id else selected-p.id},enabled=!busy)
                Text("@"+p.username)
            }}
        }
    },confirmButton={TextButton(enabled=!busy && selected.isNotEmpty() && body.isNotBlank(),onClick={
        busy=true
        val ids=selected
        val text=NoteStyle("◉ 24h\n"+body.trim(),until=System.currentTimeMillis()+86400000L).wire()
        scope.launch{
            selected=withContext(Dispatchers.IO){ids.filter{runCatching{store.enqueue(it,text)}.isFailure}.toSet()}
            busy=false;error=selected.isNotEmpty();open=error;changed()
        }
    }){Text(tr("Отправить")+" · "+selected.size)}},dismissButton={TextButton(enabled=!busy,onClick={open=false}){Text(tr("Отмена"))}})
}
