package com.scp.messenger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*

private fun category(m:LocalMessage)=when{
    m.body.startsWith("voice-")||m.body.endsWith(".m4a")->2
    m.isRoundClip()||m.body.substringAfterLast('.').lowercase() in listOf("mp4","mov","webm","mkv","3gp","m4v")->1
    m.visual()->0
    else->3
}
@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun Archive(store:LocalStore,files:List<LocalMessage>,open:(LocalMessage)->Unit,who:(String)->String,refresh:()->Unit){
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    val labels=listOf("Фото","Видео и кружки","Аудио","Документы и другое").map(::tr)
    val colors=listOf(Color(0xff38cdb9),Color(0xff579bf8),Color(0xffefb93f),Color(0xff54bc59))
    var selected by remember(files){mutableStateOf(setOf<String>())}
    var pending by remember{mutableStateOf(listOf<LocalMessage>())}
    var busy by remember{mutableStateOf(false)}
    var report by remember(UiLanguage.current){mutableStateOf("")}
    val sizes by produceState<Map<String,Pair<String,Long>>>(emptyMap(),files){
        value=withContext(Dispatchers.IO){store.cacheSizes(files)}
    }
    val sums=remember(files,sizes){
        val unique=files.distinctBy{sizes[it.id]?.first?:it.id}
        labels.indices.map{i->unique.filter{category(it)==i}.sumOf{sizes[it.id]?.second?:0L}}
    }
    val total=sums.sum()
    val language=UiLanguage.current
    val units=remember(ctx,language){
        ctx.createConfigurationContext(android.content.res.Configuration(ctx.resources.configuration).apply{
            setLocale(java.util.Locale.forLanguageTag(language))
        })
    }
    fun fmt(n:Long)=android.text.format.Formatter.formatShortFileSize(units,n)
    fun select(m:LocalMessage){selected=if(m.id in selected)selected-m.id else selected+m.id}
    Column(Modifier.fillMaxSize()){
        Row(verticalAlignment=Alignment.CenterVertically){
            Text(if(selected.isEmpty())tr("Вложения")+" · "+files.size else tr("Выбрано")+" · "+selected.size,Modifier.weight(1f))
            if(selected.isNotEmpty())IconButton(onClick={selected=emptySet()}){Icon(Icons.Default.Close,tr("Снять выбор"))}
            TextButton(enabled=!busy&&files.isNotEmpty(),onClick={pending=files.filter{selected.isEmpty()||it.id in selected}}){
                Text(if(selected.isEmpty())tr("Удалить всё") else tr("Удалить"),color=Color(0xffff7979))
            }
        }
        if(report.isNotBlank())Text(report)
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(Modifier.weight(1f)){
            item{
                Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally){
                    Box(Modifier.padding(22.dp).size(125.dp),contentAlignment=Alignment.Center){
                        Canvas(Modifier.fillMaxSize()){
                            val ring=Stroke(22.dp.toPx())
                            drawCircle(Color.DarkGray,style=ring)
                            var start=-90f
                            if(total>0)sums.forEachIndexed{i,n->
                                val arc=n.toFloat()/total*360f
                                if(arc>0)drawArc(colors[i],start,(arc-1).coerceAtLeast(0.1f),false,style=ring)
                                start+=arc
                            }
                        }
                        Text(fmt(total),fontSize=16.sp)
                    }
                    Text(tr("Память вложений"),fontSize=19.sp)
                    Text(tr("Только локальные копии"),color=Color.Gray,fontSize=12.sp)
                }
                labels.forEachIndexed{i,label->
                    val batch=files.filter{category(it)==i}
                    if(batch.isNotEmpty()){
                        val all=batch.all{it.id in selected}
                        Row(Modifier.fillMaxWidth().clickable{val ids=batch.map{it.id}.toSet();selected=if(all)selected-ids else selected+ids}.padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically){
                            Box(Modifier.size(23.dp).background(colors[i],CircleShape)){if(all)Icon(Icons.Default.Check,null)}
                            Text("  "+label+" · "+batch.size,Modifier.weight(1f))
                            Text(fmt(sums[i]),color=Color.LightGray)
                        }
                    }
                }
                HorizontalDivider()
                if(files.isEmpty())Text(tr("Нет вложений"),Modifier.padding(16.dp))
            }
            items(files,key={it.id}){m->
                Row(Modifier.fillMaxWidth().combinedClickable(enabled=!busy,onClick={if(selected.isNotEmpty())select(m) else open(m)},onLongClick={select(m)}).padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
                    IconButton(onClick={select(m)}){
                        Icon(if(m.id in selected)Icons.Default.CheckCircle else Icons.Default.InsertDriveFile,tr("Выбрать"),tint=colors[category(m)])
                    }
                    Column(Modifier.weight(1f)){
                        Text(m.body,maxLines=1,overflow=TextOverflow.Ellipsis)
                        Text(who(m.peer)+" · "+attachmentAction(m),fontSize=12.sp,color=Color.LightGray)
                    }
                    IconButton(enabled=!busy,onClick={pending=listOf(m)}){Icon(Icons.Default.DeleteOutline,tr("Удалить"))}
                }
            }
        }
    }
    if(pending.isNotEmpty())AlertDialog(onDismissRequest={pending=emptyList()},title={Text(tr("Удалить вложения")+" · "+pending.size+"?")},
        text={Text(tr("Копии исчезнут из приложения на этом устройстве. Восстановление не гарантировано. Оригиналы и файлы, сохранённые в галерею, останутся."))},
        confirmButton={TextButton(onClick={
            val batch=pending;pending=emptyList();busy=true
            scope.launch{
                val failed=withContext(Dispatchers.IO){batch.count{runCatching{store.deleteAttachment(it)}.isFailure}}
                report=if(failed==0)tr("Удалено")+" · "+batch.size else tr("Не удалось удалить")+" · "+failed
                selected=emptySet();busy=false;refresh()
            }
        }){Text(tr("Удалить"))}},dismissButton={TextButton(onClick={pending=emptyList()}){Text(tr("Отмена"))}})
}
