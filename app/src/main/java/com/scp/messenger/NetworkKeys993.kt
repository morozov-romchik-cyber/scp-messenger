package com.scp.messenger

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable internal fun KeyView993(fp:String){
    val ctx=LocalContext.current
    var show by remember(fp){mutableStateOf(false)}
    TextButton(onClick={show=!show}){Text(if(show)"Скрыть ключ" else "Посмотреть сетевой ключ")}
    if(show){
        Text(tr("Публичный отпечаток · SHA-256"),fontSize=12.sp)
        SelectionContainer{Text(fp,fontFamily=FontFamily.Monospace,fontSize=13.sp)}
        OutlinedButton(onClick={copyMessage(ctx,fp)}){Text(tr("Скопировать ключ"))}
    }
}

@Composable internal fun NetworkKeys993(uid:String,self:JSONObject,open:(String)->Unit){
    val ctx=LocalContext.current
    val prefs=remember(uid){access(ctx,uid)}
    val scope=rememberCoroutineScope()
    val mine by produceState("",uid){
        value=withContext(Dispatchers.IO){runCatching{PeerIdentity(uid).fingerprint}.getOrDefault("")}
    }
    var expanded by remember(uid){mutableStateOf(false)}
    var saved by remember(uid){mutableStateOf(prefs.getStringSet("adminKeys993",emptySet()).orEmpty().toSet())}
    var keyText by remember(uid){mutableStateOf("")}
    var busy by remember(uid){mutableStateOf(false)}
    var status by remember(uid){mutableStateOf("")}
    var verified by remember(uid){mutableStateOf("")}
    var previous by remember(uid){mutableStateOf<String?>(null)}
    val key=keyText.trim().lowercase()
    val owner=self.optBoolean("owner") && self.optBoolean("self")
    fun work(task:suspend ()->Unit){
        if(busy)return
        busy=true
        status=""
        scope.launch{
            try{task()}catch(e:CancellationException){throw e}
            catch(e:Exception){status=e.message?:"Проверьте соединение и обновите список"}
            finally{busy=false}
        }
    }
    fun verify(fp:String){
        keyText=fp;verified=""
        work{
            val row=withContext(Dispatchers.IO){personnel(uid,fp,"inspect")}
            val name=row.getString("username")
            check(row.optBoolean("self")==(fp==mine)){"Адрес изменился. Обновите список."}
            val next=saved+fp
            prefs.edit().putStringSet("adminKeys993",next).apply()
            saved=next
            verified=name
            status="Ключ сохранён на устройстве · @$name"+if(fp==mine)" · это вы" else ""
        }
    }
    OutlinedButton(enabled=!busy,onClick={expanded=!expanded}){
        Text(if(expanded)"Закрыть сетевые ключи" else "Добавить сетевой ключ")
    }
    if(!expanded)return
    Text(tr("Введите публичный отпечаток зарегистрированного устройства. Сохранение не даёт прав администратора."),fontSize=13.sp)
    OutlinedTextField(keyText,{keyText=it.trim();status="";verified=""},enabled=!busy,
        modifier=Modifier.fillMaxWidth(),label={Text(tr("Сетевой ключ · 64 символа"))})
    TextButton(enabled=!busy && mine.isNotBlank(),onClick={keyText=mine;verified="";status=""}){Text(tr("Мой ключ"))}
    Button(enabled=!busy && mine.isNotBlank() && key.matches(Regex("[0-9a-f]{64}")),onClick={verify(key)}){
        Text(tr("Проверить и добавить"))
    }
    if(busy)LinearProgressIndicator()
    if(status.isNotBlank())Text(status)
    if(verified.isNotEmpty()){
        TextButton(enabled=!busy,onClick={open(verified)}){Text("Открыть @$verified")}
        if(owner && key==mine && verified=="user_"+mine.take(16)){
            OutlinedButton(enabled=!busy,onClick={work{
                val current=withContext(Dispatchers.IO){DirectoryClient().lookup("admin")}
                previous=current?.fingerprint?:"none"
            }}){Text(tr("Привязать @admin к моему ключу"))}
        }
    }
    if(saved.isNotEmpty())Text(tr("Сохранённые ключи"))
    saved.forEach{fp->
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
            TextButton(enabled=!busy && mine.isNotBlank(),onClick={verify(fp)}){
                Text(fp.take(10)+"…"+fp.takeLast(6)+if(mine==fp)" · вы" else "")
            }
            TextButton(enabled=!busy,onClick={
                saved=saved-fp
                prefs.edit().putStringSet("adminKeys993",saved).apply()
                if(key==fp){verified="";status="Ключ удалён из локального списка"}
            }){Text(tr("Убрать"))}
        }
    }
    previous?.let{old->
        AlertDialog(onDismissRequest={previous=null},title={Text(tr("Сменить сетевой адрес?"))},text={Column{
            Text("@$verified → @admin")
            if(old!="none")Text("Прежний @admin получит адрес @user_"+old.take(16)+".")
            Text(tr("XP, SC, права и переписки останутся у прежних ключей. Сообщите контактам об изменении адреса."))
        }},dismissButton={TextButton(onClick={previous=null}){Text(tr("Отмена"))}},
        confirmButton={TextButton(onClick={
            previous=null
            work{
                val response=withContext(Dispatchers.IO){personnel(uid,null,"bindadmin:"+old)}
                check(response.optBoolean("ok") && response.optString("address")=="admin"){"Сервер не подтвердил привязку"}
                RelaySession.current()?.takeIf{it.uid==uid}?.let{it.rewards260(response);it.wake.trySend(Unit)}
                verified="admin"
                status="Сервер подтвердил @admin. Откройте панель заново, чтобы обновить список."
            }
        }){Text(tr("Подтвердить"))}})
    }
}
