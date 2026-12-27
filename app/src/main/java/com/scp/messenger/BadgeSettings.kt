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

@Composable internal fun BadgeVisibility(uid:String,changed:(JSONObject)->Unit){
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
    Text(tr("Должность и допуск видны всем. Статус SYSADMIN скрыт. Администраторы видят последнее подключение и IP остальных пользователей до 30 дней."),style=MaterialTheme.typography.bodySmall,color=Color.LightGray)
    if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
    if(error.isNotBlank()){
        Text(error,color=Color.White)
        TextButton(onClick={scope.launch{sync("mybadge")}}){Text(tr("Обновить"))}
    }
}

internal var badgeRefresh by mutableIntStateOf(0)

@Composable internal fun BadgeManager(uid:String,actor:String,badges:List<JSONObject>,busy:Boolean,request:(String)->Unit){
    var title by remember{mutableStateOf("")}
    var base by remember{mutableStateOf("user")}
    var removing by remember{mutableStateOf<JSONObject?>(null)}
    val choices=listOf("user","helper","moderator")+if(actor=="sysadmin")listOf("admin") else emptyList()
    var username by remember{mutableStateOf("")}
    var assigning by remember{mutableStateOf(false)}
    var outcome by remember{mutableStateOf("")}
    var extra by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val name=username.trim().removePrefix("@").lowercase()
    val valid=name.matches(Regex("[a-z0-9_]{3,32}")) &&
        title.trim().matches(Regex("""[\p{L}\p{N}][\p{L}\p{N} ._-]{0,23}"""))
    val enabled=!busy && !assigning
    Text(tr("Назначить должность"),style=MaterialTheme.typography.titleLarge)
    OutlinedTextField(username,{username=it.take(33);outcome=""},enabled=enabled,singleLine=true,
        modifier=Modifier.fillMaxWidth(),label={Text(tr("@имя пользователя"))})
    OutlinedTextField(title,{title=it.take(24);outcome=""},enabled=enabled,singleLine=true,
        modifier=Modifier.fillMaxWidth(),label={Text(tr("Название должности"))},placeholder={Text(tr("Лучший друг"))})
    if(title.isNotBlank())RolePlate(base,title.trim())
    Text(tr("Права пользователя"))
    choices.chunked(2).forEach{pair->
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
            pair.forEach{item->
                FilterChip(selected=base==item,onClick={base=item;outcome=""},label={Text(badgeRights(item))},enabled=enabled,modifier=Modifier.weight(1f))
            }
        }
    }
    var term by remember{mutableStateOf("")}
    var mask by remember(base){mutableIntStateOf(if(base=="moderator")35 else 63)}
    OutlinedTextField(term,{term=it.filter(Char::isDigit).take(6)},enabled=enabled,singleLine=true,
        label={Text(tr("Срок в минутах · пусто — бессрочно"))},modifier=Modifier.fillMaxWidth())
    if(base in listOf("admin","moderator")){
        Text(tr("Разрешения должности"))
        staffOptions.forEachIndexed{i,label->
            if(base=="admin"||i in listOf(0,1,5)){
                val bit=1 shl i
                Row(verticalAlignment=Alignment.CenterVertically){
                    Checkbox(checked=(mask and bit)!=0,enabled=enabled,onCheckedChange={mask=mask xor bit})
                    Text(label)
                }
            }
        }
    }
    Text(tr("Имя и уровень допуска сохранятся. Права изменятся только у выбранного пользователя."),style=MaterialTheme.typography.bodySmall)
    Button(enabled=enabled && valid && (term.isBlank()||(term.toIntOrNull()?:0) in 1..525600),modifier=Modifier.fillMaxWidth(),onClick={
        assigning=true
        outcome=""
        val recipient=name
        val permission=base
        val settings=":"+(term.toIntOrNull()?:0)+":"+mask
        val encoded=java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(title.trim().toByteArray())
        scope.launch{
            runCatching{withContext(Dispatchers.IO){
                val target=DirectoryClient().lookup(recipient)?.fingerprint ?: error("Пользователь не найден")
                val result=personnel(uid,target,"appoint:$permission:$encoded$settings")
                check(result.optString("role")==permission && result.optString("badge").isNotBlank()){"Сервер не подтвердил назначение"}
                result
            }}.onSuccess{
                outcome="@"+it.getString("username")+"  ·  "+it.getString("badge")+"  ·  "+badgeRights(it.getString("role"))+"  ·  L"+it.getInt("clearance")
                badgeRefresh++
                request("badges")
            }.onFailure{outcome=it.message?:"Назначение не подтверждено"}
            assigning=false
        }
    }){Text(if(assigning)"Назначение…" else "Назначить пользователя")}
    if(outcome.isNotBlank())Text(outcome)
    HorizontalDivider()
    TextButton(onClick={extra=!extra},enabled=enabled){Text(if(extra)"Скрыть настройки плашки" else "Изменить только плашку ›")}
    if(extra)BadgeRecipient(uid,badges)
    HorizontalDivider()
    Text("Доступные должности · "+badges.size,style=MaterialTheme.typography.titleMedium)
    badges.forEach{item->
        Row(verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){
                RolePlate(item.getString("base"),item.getString("title"))
                Text(badgeRights(item.getString("base")),style=MaterialTheme.typography.bodySmall)
            }
            TextButton(enabled=enabled,onClick={title=item.getString("title");base=item.getString("base");outcome=""}){Text(tr("Выбрать"))}
            TextButton(enabled=enabled,onClick={removing=item}){Text(tr("Удалить"))}
        }
    }
    removing?.let{item->
        AlertDialog(onDismissRequest={removing=null},title={Text("Удалить «"+item.getString("title")+"»?")},
            text={Text(tr("Удалить можно только свободную должность."))},
            confirmButton={TextButton(onClick={request("dropbadge:"+item.getString("id"));removing=null}){Text(tr("Удалить"))}},
            dismissButton={TextButton(onClick={removing=null}){Text(tr("Отмена"))}})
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
    Text(tr("Плашка без смены прав"),style=MaterialTheme.typography.titleLarge)
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        FilterChip(selected=!mine,onClick={mine=false;status=""},enabled=!busy,label={Text(tr("Пользователю"))})
        FilterChip(selected=mine,onClick={mine=true;status=""},enabled=!busy,label={Text(tr("Себе"))})
    }
    if(!mine)OutlinedTextField(username,{username=it.take(33);status=""},modifier=Modifier.fillMaxWidth(),
        singleLine=true,enabled=!busy,label={Text(tr("@ник получателя"))})
    if(badges.isEmpty())Text(tr("Создайте должность ниже или обновите список."))
    badges.forEach{item->
        FilterChip(selected=selected==item,onClick={selected=item;status=""},enabled=!busy,
            label={Text(item.getString("title"))})
    }
    val valid=mine || name.matches(Regex("[a-z0-9_]{3,32}"))
    if(selected!=null)RolePlate("user",selected!!.getString("title"))
    Text(tr("Имя, права и допуск останутся прежними."),style=MaterialTheme.typography.bodySmall)
    Row{
        Button(enabled=valid && selected!=null && !busy,onClick={confirm=true}){Text(tr("Выдать"))}
        TextButton(enabled=valid && !busy,onClick={selected=null;confirm=true}){Text(tr("Снять плашку"))}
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
            }){Text(tr("Подтвердить"))}},dismissButton={TextButton(onClick={confirm=false}){Text(tr("Отмена"))}})
    }
}
