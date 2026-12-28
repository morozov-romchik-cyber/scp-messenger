package com.scp.messenger
import androidx.compose.runtime.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.*

internal fun Account103.label()="@"+name+if(slot=="owner")" · "+tr("Ключ владельца @admin") else ""

@Composable internal fun Accounts103(uid:String,recording:Boolean,switch:(Account103)->Unit){
    val ctx=LocalContext.current
    val auth=remember(uid){LocalAuth(ctx.applicationContext)}
    val scope=rememberCoroutineScope()
    var authorized by remember{mutableStateOf(false)}
    var saved by remember{mutableStateOf(auth.accounts())}
    var allowed by remember{mutableStateOf(runCatching{auth.unlocked(uid)}.getOrDefault(emptyList()))}
    var form by remember{mutableStateOf(false)}
    var target by remember{mutableStateOf<Account103?>(null)}
    var busy by remember{mutableStateOf(false)}
    var codes by remember{mutableStateOf(emptyList<String>())}
    LaunchedEffect(uid){
        authorized=withContext(Dispatchers.IO){runCatching{auth.privileged(uid)}.getOrDefault(false)}
    }
    val blocked=recording || LiveCall.stage.isNotEmpty()
    if(allowed.size>1 || authorized){
        Text(tr("Аккаунты"),Modifier.padding(horizontal=18.dp,vertical=6.dp))
        if(blocked)Text(tr("Сначала завершите звонок или запись"),Modifier.padding(horizontal=18.dp))
        allowed.filter{it.uid!=uid}.forEach{item->key(item.uid){
            val count by produceState(0,item.uid){
                while(isActive){
                    value=withContext(Dispatchers.IO){runCatching{
                        LocalStore(ctx,accountDb105(item.uid)).use{it.unread600().values.sum()}
                    }.getOrDefault(0)}
                    delay(8000)
                }
            }
            val avatar by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null,item.uid){
                value=withContext(Dispatchers.IO){runCatching{ProfileAppearance(ctx,item.uid).loadAvatar()?.asImageBitmap()}.getOrNull()}
            }
            OutlinedButton(modifier=Modifier.padding(horizontal=12.dp).fillMaxWidth(),
                enabled=!busy && !blocked,onClick={switch(item)}){
                avatar?.let{androidx.compose.foundation.Image(it,null,Modifier.size(34.dp).clip(androidx.compose.foundation.shape.CircleShape))}
                    ?:Text(item.name.take(2).uppercase(),fontWeight=androidx.compose.ui.text.font.FontWeight.Bold)
                Spacer(Modifier.width(10.dp))
                Text(item.label(),Modifier.weight(1f))
                if(count>0)Badge{Text(count.toString())}
            }
        }}
        if(authorized){
            TextButton(enabled=!busy && !blocked,modifier=Modifier.fillMaxWidth(),onClick={target=null;form=true}){
                Text("＋ "+tr("Добавить аккаунт"))
            }
        }
        HorizontalDivider()
    }
    val secure=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn)
    if(codes.isNotEmpty()){
        LaunchedEffect(codes){delay(30000);codes=emptyList()}
        AlertDialog(properties=secure,onDismissRequest={codes=emptyList()},title={Text(tr("⚠ СОХРАНИТЕ КОДЫ"))},
            text={Column(Modifier.verticalScroll(rememberScrollState())){
                Text(tr("Коды исчезнут через 30 секунд"))
                SelectionContainer{Text(codes.joinToString("\n"))}
            }},confirmButton={TextButton(onClick={codes=emptyList()}){Text(tr("Закрыть"))}})
    }
    if(!form)return
    val other=target
    var name by remember{mutableStateOf("")}
    var password by remember(other){mutableStateOf("")}
    var consent by remember{mutableStateOf(false)}
    var error by remember(other){mutableStateOf("")}
    val valid=other!=null || (consent && name.matches(Regex("[a-zA-Z0-9_]{3,32}")) &&
        name.lowercase() !in setOf("admin","sysadmin","helper","moderator") && saved.none{it.name.equals(name,true)})
    AlertDialog(properties=secure,onDismissRequest={if(!busy)form=false},
        title={Text(tr("Добавить аккаунт"))},
        text={Column(Modifier.verticalScroll(rememberScrollState())){
            saved.filter{it !in allowed}.forEach{item->
                FilterChip(selected=item==other,enabled=!busy,onClick={target=if(item==other)null else item},label={Text(item.label())})
            }
            if(other==null){
                Text(tr("Новый аккаунт получит обычные права"))
                OutlinedTextField(name,{name=it.trim().removePrefix("@").take(32)},singleLine=true,enabled=!busy,
                    label={Text(tr("Имя пользователя"))},supportingText={Text("3–32 · A–Z a–z 0–9 _")})
                if(name.isNotEmpty() && (saved.any{it.name.equals(name,true)} || name.lowercase() in setOf("admin","sysadmin","helper","moderator")))
                    Text(tr("Имя недоступно"))
            }
            OutlinedTextField(password,{password=it},enabled=!busy,singleLine=true,
                label={Text(tr("пароль (мин. 10 символов)"))},visualTransformation=PasswordVisualTransformation(),
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
            if(other==null)Row{
                Checkbox(consent,{consent=it},enabled=!busy)
                Text(tr("Принимаю политику конфиденциальности"))
            }
            if(error.isNotBlank())Text(error)
            if(busy)LinearProgressIndicator()
        }},
        confirmButton={TextButton(enabled=valid && password.length>=10 && password.isNotBlank() && !blocked && !busy,onClick={
            busy=true;error=""
            val secret=password
            scope.launch{
                try{
                    val created=withContext(Dispatchers.IO){
                        if(other==null)auth.addAccount(uid,name,secret,consent)
                        else {auth.connectSaved(uid,other,secret);null}
                    }
                    saved=auth.accounts()
                    allowed=auth.unlocked(uid)
                    password="";form=false;codes=created?.recoveryCodes.orEmpty()
                }catch(e:CancellationException){throw e}
                catch(e:Exception){error=tr("Проверьте имя, пароль, права и подключение")}
                finally{busy=false}
            }
        }){Text(tr(if(other==null)"СОЗДАТЬ АККАУНТ" else "ВОЙТИ"))}},
        dismissButton={TextButton(enabled=!busy,onClick={form=false}){Text(tr("Отмена"))}})
}

internal fun accountDb105(uid:String)=java.security.MessageDigest.getInstance("SHA-256")
    .digest(("local\n"+uid).toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it.toInt() and 255)}

internal suspend fun monitor105(app:android.content.Context,active:String){
    val auth=LocalAuth(app)
    val job=currentCoroutineContext()[Job]!!
    while(job.isActive){
        delay(if(MessageAlerts.resumed)15000L else 45000L)
        if(LiveCall.stage.isNotEmpty() || DirectoryRoute.offline)continue
        val linked=runCatching{if(auth.accounts().size<2)emptyList() else auth.unlocked(active)}.getOrNull()?:continue
        for(item in linked){
            if(item.uid==active)continue
            val p=MessageAlerts.prefs(app,item.uid)
            fun allowed()=job.isActive && RelaySession.current()?.uid==active &&
                p.getBoolean("linked105",true) && (MessageAlerts.resumed || p.getBoolean("background",true)) &&
                auth.unlocked(active).any{it.uid==item.uid}
            try{
                if(!allowed())continue
                LocalStore(app,accountDb105(item.uid)).use{db->
                    db.alertAccount=item.uid
                    InternetTransport(item.uid,item.name,DirectoryClient(),TrustedPeers(app,item.uid),db).drain105(::allowed)
                }
            }catch(e:CancellationException){throw e}catch(_:Exception){ /* retry on next cycle */ }
            delay(1000)
        }
    }
}

@Composable internal fun ProfileTools111(uid:String){
    val ctx=LocalContext.current
    val p=remember(uid){MessageAlerts.prefs(ctx,uid)}
    var show by remember(uid){mutableStateOf(false)}
    OutlinedButton(onClick={show=true},modifier=Modifier.fillMaxWidth()){Text(tr("Связь и диагностика"))}
    if(!show)return
    @Composable fun flag(key:String,label:String,default:Boolean){
        var on by remember(uid,key){mutableStateOf(p.getBoolean(key,default))}
        Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
            Text(tr(label),Modifier.weight(1f))
            Switch(on,{on=it;p.edit().putBoolean(key,it).apply()})
        }
    }
    AlertDialog(onDismissRequest={show=false},title={Text(tr("Связь и диагностика"))},text={
        Column(Modifier.verticalScroll(rememberScrollState())){
            flag("linked105","Принимать сообщения в другом профиле",true)
            flag("ownSound108","Отдельный звук через настройки Android",false)
            flag("noise106","Шумоподавление со следующего звонка",true)
            flag("save111","Без автозагрузки в платных сетях",true)
            flag("fast111","Автозагрузка до 12 МиБ в безлимитных сетях",false)
            flag("manual111","Всегда скачивать вручную",false)
            HorizontalDivider()
            val session=RelaySession.current()?.takeIf{it.uid==uid}
            if(session!=null){
                val view by session.view.collectAsState()
                Text(tr(view.status).replace("Ваш адрес:",tr("Ваш адрес")+" ·").replace("Интернет-канал подключён",tr("Интернет-канал подключён")))
                Text(tr("В сети")+" · "+view.online.size)
                if(LiveCall.network999.isNotBlank())Text(LiveCall.network999)
                TextButton(onClick={session.wake.trySend(Unit)}){Text(tr("Обновить"))}
            }
        }
    },confirmButton={TextButton(onClick={show=false}){Text(tr("Закрыть"))}})
}
