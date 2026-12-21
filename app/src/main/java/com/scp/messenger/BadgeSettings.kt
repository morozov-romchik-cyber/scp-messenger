package com.scp.messenger

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.json.JSONObject

internal fun badgeRights(role:String)=when(role){
    "admin"->"Администратор"
    "moderator"->"Модератор"
    "helper"->"Помощник"
    "sysadmin"->"Системный администратор"
    else->"Пользователь"
}

@Composable internal fun BadgePrivacy(uid:String,record:JSONObject?,changed:(JSONObject)->Unit){
    var busy by remember(uid){mutableStateOf(false)}
    var error by remember(uid){mutableStateOf("")}
    val scope=rememberCoroutineScope()
    suspend fun sync(op:String){
        busy=true
        error=""
        runCatching{withContext(Dispatchers.IO){personnel(uid,null,op)}}
            .onSuccess{changed(it)}.onFailure{error=it.message?:"Ошибка соединения"}
        busy=false
    }
    LaunchedEffect(uid,badgeRefresh){sync("mybadge")}
    Row(verticalAlignment=Alignment.CenterVertically){
        Column(Modifier.weight(1f)){
            Text("Скрыть должность и допуск",color=Color.White)
            Text("Плашка и допуск скроются и в вашем профиле. Права сохранятся.",style=MaterialTheme.typography.bodySmall,color=Color.LightGray)
        }
        Switch(checked=record?.optBoolean("hidden")==true,enabled=record!=null && !busy,onCheckedChange={hide->
            scope.launch{sync(if(hide)"hidebadge:1" else "hidebadge:0")}
        })
    }
    if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
    if(error.isNotBlank()){
        Text(error,color=Color.White)
        TextButton(onClick={scope.launch{sync("mybadge")}}){Text("Обновить")}
    }
}

internal var badgeRefresh by mutableIntStateOf(0)

@Composable internal fun BadgeManager(uid:String,actor:String,badges:List<JSONObject>,busy:Boolean,request:(String)->Unit){
    var title by remember{mutableStateOf("")}
    var base by remember{mutableStateOf("moderator")}
    var removing by remember{mutableStateOf<JSONObject?>(null)}
    val choices=listOf("user","helper","moderator")+if(actor=="sysadmin")listOf("admin") else emptyList()
    BadgeRecipient(uid,badges)
    HorizontalDivider()
    Text("Новая должность",style=MaterialTheme.typography.titleLarge)
    OutlinedTextField(title,{title=it.take(24)},enabled=!busy,singleLine=true,modifier=Modifier.fillMaxWidth(),label={Text("Название плашки")},placeholder={Text("Друг")})
    val valid=title.trim().matches(Regex("""[\p{L}\p{N}][\p{L}\p{N} ._-]{0,23}"""))
    if(valid)RolePlate(base,title.trim())
    Text("Права при назначении должности")
    choices.chunked(2).forEach{pair->
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
            pair.forEach{item->
                FilterChip(selected=base==item,onClick={base=item},label={Text(badgeRights(item))},enabled=!busy,modifier=Modifier.weight(1f))
            }
        }
    }
    Button(enabled=!busy && valid,onClick={
        val encoded=java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(title.trim().toByteArray())
        request("newbadge:$base:$encoded")
    }){Text("Создать должность")}
    Text("Для смены прав и допуска откройте «Пользователи». Отдельная выдача плашки меняет только подпись.")
    HorizontalDivider()
    Text("Доступные должности · "+badges.size,style=MaterialTheme.typography.titleMedium)
    badges.forEach{item->
        Row(verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){
                RolePlate(item.getString("base"),item.getString("title"))
                Text(badgeRights(item.getString("base")),style=MaterialTheme.typography.bodySmall)
            }
            TextButton(enabled=!busy,onClick={removing=item}){Text("Удалить")}
        }
    }
    removing?.let{item->
        AlertDialog(onDismissRequest={removing=null},title={Text("Удалить «"+item.getString("title")+"»?")},
            text={Text("Удалить можно только свободную должность.")},
            confirmButton={TextButton(onClick={request("dropbadge:"+item.getString("id"));removing=null}){Text("Удалить")}},
            dismissButton={TextButton(onClick={removing=null}){Text("Отмена")}})
    }
}

@Composable private fun BadgeRecipient(uid:String,badges:List<JSONObject>){
    var mine by remember{mutableStateOf(false)}
    var username by remember{mutableStateOf("")}
    var status by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var selected by remember(badges){mutableStateOf<JSONObject?>(null)}
    var confirm by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val name=username.trim().removePrefix("@").lowercase()
    val who=if(mine)"себе" else "@"+name
    Text("Выдать плашку",style=MaterialTheme.typography.titleLarge)
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        FilterChip(selected=!mine,onClick={mine=false;status=""},enabled=!busy,label={Text("Пользователю")})
        FilterChip(selected=mine,onClick={mine=true;status=""},enabled=!busy,label={Text("Себе")})
    }
    if(!mine)OutlinedTextField(username,{username=it.take(33);status=""},modifier=Modifier.fillMaxWidth(),
        singleLine=true,enabled=!busy,label={Text("@ник получателя")})
    if(badges.isEmpty())Text("Создайте должность ниже или обновите список.")
    badges.forEach{item->
        FilterChip(selected=selected==item,onClick={selected=item;status=""},enabled=!busy,
            label={Text(item.getString("title"))})
    }
    val valid=mine || name.matches(Regex("[a-z0-9_]{3,32}"))
    if(selected!=null)RolePlate("user",selected!!.getString("title"))
    Text("Имя, права и допуск останутся прежними.",style=MaterialTheme.typography.bodySmall)
    Row{
        Button(enabled=valid && selected!=null && !busy,onClick={confirm=true}){Text("Выдать")}
        TextButton(enabled=valid && !busy,onClick={selected=null;confirm=true}){Text("Снять плашку")}
    }
    if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
    if(status.isNotBlank())Text(status)
    if(confirm){
        val item=selected
        val action=if(item==null)"Снять плашку" else "Выдать «"+item.getString("title")+"»"
        AlertDialog(onDismissRequest={confirm=false},title={Text(action+"?")},
            text={Text("Получатель • "+if(mine)"мой профиль" else who)},
            confirmButton={Button(onClick={
                confirm=false
                busy=true
                status=""
                scope.launch{
                    runCatching{withContext(Dispatchers.IO){
                        val target=if(mine)null else DirectoryClient().lookup(name)?.fingerprint ?: error("Пользователь не найден")
                        personnel(uid,target,"pin:"+(item?.getString("id")?:"-"))
                    }}.onSuccess{
                        status="@"+it.getString("username")+" • "+if(item==null)"Стандартная плашка восстановлена" else "Плашка выдана"
                        badgeRefresh++
                    }.onFailure{status=it.message?:"Не удалось изменить плашку"}
                    busy=false
                }
            }){Text("Подтвердить")}},dismissButton={TextButton(onClick={confirm=false}){Text("Отмена")}})
    }
}
