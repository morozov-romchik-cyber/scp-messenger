package com.scp.messenger

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.json.JSONObject

internal fun staffText(value:String)=java.util.Base64.getUrlEncoder().withoutPadding()
    .encodeToString(value.trim().toByteArray())
private fun timeLabel(ms:Long)=java.text.DateFormat.getDateTimeInstance().format(java.util.Date(ms))
internal val staffOptions=listOf("Предупреждения","Блокировки и апелляции","Рассылки","Жалобы, досье и обращения","Управление персоналом","Аудит и история имён")

@Composable internal fun AppealDesk(uid:String){
    val scope=rememberCoroutineScope()
    var message by remember(uid){mutableStateOf("")}
    var state by remember(uid){mutableStateOf("")}
    var error by remember(uid){mutableStateOf("")}
    var busy by remember(uid){mutableStateOf(false)}
    fun request(action:String){
        if(busy)return
        busy=true
        error=""
        scope.launch{
            runCatching{withContext(Dispatchers.IO){personnel(uid,null,action)}}.onSuccess{
                state=it.optString("decision")
            }.onFailure{error=it.message?:"Ошибка связи"}
            busy=false
        }
    }
    LaunchedEffect(uid){request("appealstatus")}
    HorizontalDivider()
    Text(tr("SCP-Helper · Обжалование"),style=MaterialTheme.typography.titleMedium)
    if(state.isBlank()){
        OutlinedTextField(message,{message=it.replace('\n',' ').take(200)},label={Text(tr("Причина обжалования"))},maxLines=4)
        Button(enabled=!busy&&message.isNotBlank(),onClick={request("appeal:"+staffText(message))}){Text(tr("Отправить апелляцию"))}
    }else Text(state)
    if(error.isNotEmpty())Text(error)
    TextButton(enabled=!busy,onClick={request("appealstatus")}){Text(tr("Проверить решение"))}
}

@Composable internal fun Discipline(row:JSONObject,busy:Boolean,send:(String)->Unit){
    val expires=row.optLong("expires")
    if(expires>0)Text("Должность до "+timeLabel(expires))
    if(row.optString("role") in listOf("admin","moderator")){
        val mask=row.optInt("mask",63)
        val rights=staffOptions.filterIndexed{i,_->(row.optString("role")=="admin"||i in listOf(0,1,5)) && (mask and (1 shl i))!=0}
        Text("Разрешения • "+rights.joinToString().ifBlank{"только просмотр"})
    }
    for(key in listOf("history","warnings")){
        val rows=row.optJSONArray(key)?:continue
        if(rows.length()==0)continue
        Text(if(key=="history")"История имён" else "Предупреждения за 7 дней",style=MaterialTheme.typography.titleMedium)
        for(i in 0 until rows.length()){
            val item=rows.getJSONObject(i)
            Text(timeLabel(item.optLong("stamp"))+" · "+item.optString("note"))
        }
    }
    if(row.optInt("blocked")==0){
        var reason by remember(row){mutableStateOf("")}
        var confirm by remember(row){mutableStateOf(false)}
        OutlinedTextField(reason,{reason=it.take(200)},singleLine=true,label={Text(tr("Причина предупреждения"))})
        OutlinedButton(enabled=!busy&&reason.isNotBlank(),onClick={confirm=true}){Text(tr("Предупредить"))}
        if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text("Предупредить @"+row.optString("username")+"?")},
            text={Text(tr("При достижении порога сервер автоматически заблокирует пользователя."))},
            confirmButton={TextButton(onClick={confirm=false;send("warn:"+staffText(reason))}){Text(tr("Подтвердить"))}},
            dismissButton={TextButton(onClick={confirm=false}){Text(tr("Отмена"))}})
    }
}

@Composable internal fun Operations(uid:String,root:Boolean){
    val scope=rememberCoroutineScope()
    var data by remember{mutableStateOf<JSONObject?>(null)}
    var error by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var threshold by remember{mutableStateOf("")}
    var minutes by remember{mutableStateOf("")}
    var pending by remember{mutableStateOf<Triple<String,String,String?>?>(null)}
    fun load(op:String="console",peer:String?=null){
        if(busy)return
        busy=true
        error=""
        scope.launch{
            runCatching{withContext(Dispatchers.IO){
                val result=personnel(uid,peer,op)
                if(peer==null)result else personnel(uid,null,"console")
            }}.onSuccess{
                data=it; threshold=it.optString("threshold");minutes=it.optString("minutes")
            }.onFailure{error=it.message?:"Ошибка связи"}
            busy=false
        }
    }
    LaunchedEffect(uid){load()}
    TextButton(enabled=!busy,onClick={load()}){Text(tr("Обновить"))}
    if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
    if(error.isNotEmpty())Text(error)
    val current=data?:return
    Text(tr("Cloudflare · реестр за сутки UTC"),style=MaterialTheme.typography.titleLarge)
    current.optJSONObject("usage")?.let{u->
        listOf(Triple("Чтение строк","reads",5000000L),Triple("Запись строк","writes",100000L),Triple("Запросы","requests",100000L)).forEach{(name,key,limit)->
            val n=u.optLong(key)
            Text("$name · $n / $limit")
            LinearProgressIndicator(progress=(n.toFloat()/limit).coerceIn(0f,1f),modifier=Modifier.fillMaxWidth())
        }
        Text("База • "+u.optLong("size")/1024+" КБ")
    }
    Text(tr("Оценка с момента обновления Worker. Лимиты Free общие для аккаунта. Другие сервисы и часть операций здесь не учитываются."),style=MaterialTheme.typography.bodySmall)
    HorizontalDivider()
    val end=current.optLong("paused")
    Text(if(end>System.currentTimeMillis())"Обслуживание до "+timeLabel(end) else "Сервер работает")
    if(root){
        Row{
            listOf(15,60,180,0).forEach{t->
                TextButton(enabled=!busy,onClick={pending=Triple(if(t==0)"Возобновить работу?" else "Остановить обмен сообщениями и регистрацию на $t мин?","pause:$t",null)}){Text(if(t==0)"Снять" else "$t мин")}
            }
        }
    }
    Text("Автоблокировка за "+current.optInt("threshold")+" предупрежд. за 7 дней на "+current.optInt("minutes")+" мин.")
    if(root){
        OutlinedTextField(threshold,{threshold=it.filter(Char::isDigit).take(1)},label={Text(tr("Порог от 1 до 9"))})
        OutlinedTextField(minutes,{minutes=it.filter(Char::isDigit).take(4)},label={Text(tr("Минуты от 1 до 9999"))})
        Button(enabled=!busy&&threshold.matches(Regex("[1-9]"))&&minutes.matches(Regex("[1-9][0-9]{0,3}")),onClick={pending=Triple("Изменить правило для всех?","penalty:$threshold:$minutes",null)}){Text(tr("Сохранить правило"))}
    }
    HorizontalDivider()
    Text(tr("Апелляции SCP-Helper"),style=MaterialTheme.typography.titleLarge)
    val appeals=current.optJSONArray("appeals")?:return
    if(appeals.length()==0)Text(tr("Нет доступных заявок"))
    for(i in 0 until appeals.length()){
        val a=appeals.getJSONObject(i)
        val name="@"+a.getString("username")
        val stamp=a.getLong("stamp")
        Text(name+" · "+timeLabel(stamp))
        Text(a.getString("detail"))
        Row{
            for((label,cmd) in listOf("Разблокировать" to "pardon","Отклонить" to "rejectban")){
                TextButton(enabled=!busy,onClick={pending=Triple("$label · $name?","$cmd:$stamp",a.getString("owner"))}){Text(label)}
            }
        }
    }
    pending?.let{p->
        AlertDialog(onDismissRequest={pending=null},title={Text(p.first)},
            confirmButton={TextButton(onClick={pending=null;load(p.second,p.third)}){Text(tr("Подтвердить"))}},
            dismissButton={TextButton(onClick={pending=null}){Text(tr("Отмена"))}})
    }
}
