package com.scp.messenger

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import java.util.Calendar

@Composable internal fun PlanSheet(store:LocalStore,peer:String,text:String,revision:Int,close:()->Unit,done:()->Unit){
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var due by remember{mutableLongStateOf(System.currentTimeMillis()+3600000L)}
    var tick by remember{mutableIntStateOf(0)}
    var busy by remember{mutableStateOf(false)}
    var issue by remember{mutableStateOf("")}
    val rows by produceState(emptyList<Triple<String,Long,String>>(),peer,tick,revision){
        try{value=withContext(Dispatchers.IO){store.planned(peer)}}catch(e:Exception){issue="Не удалось загрузить очередь"}
    }
    fun format(stamp:Long)=java.text.SimpleDateFormat("dd.MM.yyyy • HH:mm",java.util.Locale.getDefault()).format(java.util.Date(stamp))
    AlertDialog(onDismissRequest={if(!busy)close()},title={Text(tr("Отложенные сообщения"))},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(tr("Отправка по времени устройства. Если приложение и служба закрыты, отправим после запуска. Без сети сообщение дождётся подключения."),fontSize=13.sp)
            if(text.isNotBlank()){
                Text(text,maxLines=3)
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    listOf(5 to "5 мин",60 to "1 час",1440 to "24 ч").forEach{(n,name)->
                        OutlinedButton(onClick={due=System.currentTimeMillis()+n*60000L}){Text(name)}
                    }
                }
                TextButton(onClick={
                    val c=Calendar.getInstance().apply{timeInMillis=due}
                    android.app.DatePickerDialog(ctx,{_,y,m,d->
                        android.app.TimePickerDialog(ctx,{_,h,min->
                            c.set(y,m,d,h,min,0);c.set(Calendar.MILLISECOND,0);due=c.timeInMillis
                        },c.get(Calendar.HOUR_OF_DAY),c.get(Calendar.MINUTE),true).show()
                    },c.get(Calendar.YEAR),c.get(Calendar.MONTH),c.get(Calendar.DAY_OF_MONTH)).show()
                }){Text("Изменить · "+format(due))}
            }else Text(tr("Для планирования наберите обычный текст без ответа, спойлера и таймера."),fontSize=13.sp)
            HorizontalDivider()
            Text("В очереди · "+rows.size)
            rows.forEach{(id,at,body)->
                Column(Modifier.fillMaxWidth().background(Color(0xff192433),RoundedCornerShape(14.dp)).padding(10.dp)){
                    Text(format(at),color=Color(0xffa5d5ff),fontSize=12.sp)
                    Text(body,color=Color.White)
                    TextButton(enabled=!busy,onClick={
                        busy=true
                        scope.launch{
                            issue=try{if(withContext(Dispatchers.IO){store.postpone(peer,id,at)})"" else "Очередь уже изменилась"}
                            catch(e:Exception){"Не удалось перенести сообщение"}
                            tick++;busy=false
                        }
                    }){Text(tr("Перенести на час позже"))}
                    TextButton(enabled=!busy,onClick={
                        busy=true
                        scope.launch{
                            issue=try{if(withContext(Dispatchers.IO){store.cancelPlan(peer,id)}==0)"Уже передано на отправку" else ""}
                            catch(e:Exception){"Не удалось отменить"}
                            tick++;busy=false
                        }
                    }){Text(tr("Отменить отправку"))}
                }
            }
            if(issue.isNotBlank())Text(issue,color=MaterialTheme.colorScheme.error)
        }
    },confirmButton={
        if(text.isNotBlank())TextButton(enabled=!busy,onClick={
            busy=true
            scope.launch{
                try{withContext(Dispatchers.IO){store.plan(peer,text,due)};done()}
                catch(e:Exception){issue="Выберите будущее время и проверьте длину текста"}
                finally{busy=false}
            }
        }){Text(tr("Запланировать"))}
    },dismissButton={TextButton(enabled=!busy,onClick=close){Text(tr("Закрыть"))}})
}

@Composable internal fun EditLog(store:LocalStore,item:LocalMessage,close:()->Unit){
    val versions by produceState<List<Pair<Long,NoteStyle>>?>(null,item){
        value=withContext(Dispatchers.IO){runCatching{store.revisions(item)}.getOrDefault(emptyList())}
    }
    AlertDialog(onDismissRequest=close,title={Text(tr("История изменений"))},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text(tr("Версии, сохранённые на этом устройстве"),fontSize=12.sp)
            if(versions==null)LinearProgressIndicator()
            if(versions?.isEmpty()==true)Text(tr("Ранние версии недоступны"))
            for((rev,note) in listOf(item.revision to item.style6())+versions.orEmpty()){
                var visible by remember(rev){mutableStateOf(!note.hidden)}
                Text(if(rev==item.revision)"Сейчас" else if(rev==0L)"Оригинал" else "Правка №$rev",color=MaterialTheme.colorScheme.primary)
                if(visible)Text(note.text.ifEmpty{"Без подписи"}) else TextButton(onClick={visible=true}){Text(tr("Показать спойлер"))}
                HorizontalDivider()
            }
        }
    },confirmButton={TextButton(onClick=close){Text(tr("Готово"))}})
}

@Composable internal fun Modifier.reaction240(value:String):Modifier{
    if(!LocalEffects.current)return this
    val bounce=remember{Animatable(1f)}
    LaunchedEffect(value){bounce.snapTo(.72f);bounce.animateTo(1f,spring(dampingRatio=.42f,stiffness=450f))}
    return this.graphicsLayer{scaleX=bounce.value;scaleY=bounce.value;rotationZ=(bounce.value-1f)*22f}
}
