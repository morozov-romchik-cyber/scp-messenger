package com.scp.messenger

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.json.JSONObject
import java.util.UUID

private fun personnel(id:String,target:String?,action:String):JSONObject {
    val identity=PeerIdentity(id)
    val peer=target ?: identity.fingerprint
    val nonce=UUID.randomUUID().toString()
    val time=System.currentTimeMillis()
    val bytes=listOf("scp-relay-v1","staff",identity.fingerprint,peer,"",action,nonce,time.toString())
        .joinToString("\n").toByteArray(Charsets.UTF_8)
    val request=JSONObject().put("action","staff").put("sender",identity.fingerprint)
        .put("recipient",peer).put("id","").put("data",action).put("nonce",nonce)
        .put("issuedAt",time).put("signature",identity.signRelay(bytes))
    val (status,result)=DirectoryClient().request("/v1/relay",request,16384)
    check(status==200) { when(status) {
        403 -> "Недостаточно прав для этого действия"
        404 -> "Пользователь не найден"
        else -> "Реестр недоступен или требует обновления ($status)"
    } }
    return result
}

@Composable
internal fun PersonnelPanel(id:String,modifier:Modifier=Modifier.fillMaxWidth()) {
    val scope=rememberCoroutineScope()
    var self by remember(id) { mutableStateOf<JSONObject?>(null) }
    var opened by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<DirectoryEntry?>(null) }
    var card by remember { mutableStateOf<JSONObject?>(null) }
    var role by remember { mutableStateOf("user") }
    var level by remember { mutableStateOf(1) }
    var error by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var retry by remember(id){mutableStateOf(0)}
    var reason by remember(id){mutableStateOf("")}
    TerminalKey("02  //  STAFF","Админпанель",modifier){opened=true}
    if(!opened)return
    LaunchedEffect(id,retry) {
        reason=""
        val result=withContext(Dispatchers.IO) { runCatching { personnel(id,null,"inspect") } }
        self=result.getOrNull()
        reason=result.exceptionOrNull()?.message.orEmpty()
    }
    fun closePanel(){opened=false;self=null;reason="";card=null;target=null;search="";error=""}
    val actor=self?.optString("actor").orEmpty()
    if(actor !in setOf("sysadmin","admin","moderator")) {
        AlertDialog(onDismissRequest={closePanel()},containerColor=androidx.compose.ui.graphics.Color(0xff111111),
            title={Column{TerminalCode("SCP FOUNDATION   //   STAFF");Text("Админпанель")}},
            text={Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
                if(reason.isEmpty()){Text("Проверяем доступ…");LinearProgressIndicator(Modifier.fillMaxWidth())}
                else {Text(reason);Text("Нужны права модератора, администратора или владельца в реестре сервера. Локальный допуск L5 не открывает панель.") }
            }},confirmButton={if(reason.isNotEmpty())TextButton(onClick={retry++}){Text("Повторить")}},
            dismissButton={TextButton(onClick={closePanel()}){Text("Закрыть")}})
        return
    }
    fun runAction(action:String) {
        if(busy) return
        val selected=target
        val query=search.trim().removePrefix("@")
        busy=true
        error=""
        scope.launch {
            val result=withContext(Dispatchers.IO) { runCatching {
                val entry=if(action=="inspect") DirectoryClient().lookup(query) ?: kotlin.error("Пользователь не найден") else requireNotNull(selected)
                entry to personnel(id,entry.fingerprint,action)
            } }
            result.onSuccess { (entry,row) ->
                target=entry
                card=row
                role=row.optString("role","user")
                level=row.optInt("clearance",1)
            }.onFailure { error=it.message ?: "Не удалось обновить данные" }
            busy=false
        }
    }
    AlertDialog(onDismissRequest={ if(!busy) closePanel() },containerColor=androidx.compose.ui.graphics.Color(0xff111111),
        title={Column{TerminalCode("SCP FOUNDATION   //   STAFF");Text("Персонал")}},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            RolePlate(actor)
            OutlinedTextField(value=search,onValueChange={search=it;card=null;target=null},enabled=!busy,
                singleLine=true,label={Text("@никнейм")})
            Button(onClick={runAction("inspect")},enabled=!busy && search.isNotBlank()){Text("Найти")}
            if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error)
            card?.let { row ->
                val blocked=row.optInt("blocked")==1
                Text("@"+row.getString("username")+"  •  L"+row.getInt("clearance"))
                RolePlate(row.getString("role"))
                Text(if(blocked) "Доступ заблокирован" else "Доступ открыт")
                val ranks=listOf("user","helper","moderator","admin","sysadmin")
                if(ranks.indexOf(actor)>ranks.indexOf(row.getString("role"))) {
                    if(actor!="moderator") {
                        Text("Должность")
                        ranks.take(ranks.indexOf(actor)).forEach { option ->
                            FilterChip(selected=role==option,onClick={role=option},label={Text(option.uppercase())})
                        }
                        Text("Уровень допуска L"+level)
                        Row {
                            TextButton(onClick={level--},enabled=level>1){Text("−")}
                            TextButton(onClick={level++},enabled=level<(self?.optInt("clearance") ?: 1)){Text("+")}
                        }
                        Button(enabled=!busy,onClick={confirm=role+":"+level}) {Text("Сохранить права")}
                    }
                    OutlinedButton(enabled=!busy,onClick={confirm=if(blocked)"unblock" else "block"}) {
                        Text(if(blocked)"Разблокировать" else "Заблокировать")
                    }
                }
                val logs=row.optJSONArray("log")
                if(logs!=null && logs.length()>0) {
                    Text("Последние действия")
                    for(i in 0 until logs.length()) {
                        val log=logs.getJSONObject(i)
                        Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(log.getLong("stamp")))+" • @"+log.getString("actor")+" • "+log.getString("change"))
                    }
                }
            }
        }
    },confirmButton={TextButton(enabled=!busy,onClick={closePanel()}){Text("Закрыть")}})
    if(confirm.isNotBlank()) AlertDialog(onDismissRequest={confirm=""},title={Text("Подтверждение")},
        text={Text("@"+target?.username+" • "+when(confirm) {
            "block" -> "Заблокировать доступ к интернет-каналу?"
            "unblock" -> "Восстановить доступ к интернет-каналу?"
            else -> role.uppercase()+" • L"+level
        })},confirmButton={Button(onClick={val action=confirm;confirm="";runAction(action)}){Text("Применить")}},
        dismissButton={TextButton(onClick={confirm=""}){Text("Отмена")}})
}
