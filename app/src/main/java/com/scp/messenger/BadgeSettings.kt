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
    LaunchedEffect(uid){sync("mybadge")}
    Row(verticalAlignment=Alignment.CenterVertically){
        Column(Modifier.weight(1f)){
            Text("Скрыть должность и допуск",color=Color.White)
            Text("Другие пользователи увидят только данные профиля. Права остаются видны в админпанели.",style=MaterialTheme.typography.bodySmall,color=Color.LightGray)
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

@Composable internal fun BadgeManager(actor:String,badges:List<JSONObject>,busy:Boolean,request:(String)->Unit){
    var title by remember{mutableStateOf("")}
    var base by remember{mutableStateOf("moderator")}
    var removing by remember{mutableStateOf<JSONObject?>(null)}
    val choices=listOf("user","helper","moderator")+if(actor=="sysadmin")listOf("admin") else emptyList()
    Text("Новая должность",style=MaterialTheme.typography.titleLarge)
    OutlinedTextField(title,{title=it.take(24)},enabled=!busy,singleLine=true,modifier=Modifier.fillMaxWidth(),label={Text("Название плашки")},placeholder={Text("Друг")})
    val valid=title.trim().matches(Regex("""[\p{L}\p{N}][\p{L}\p{N} ._-]{0,23}"""))
    if(valid)RolePlate(base,title.trim())
    Text("Права должности")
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
    Text("Назначайте должности в разделе «Пользователи». Чтобы снять плашку, выберите стандартную роль и сохраните права.")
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
