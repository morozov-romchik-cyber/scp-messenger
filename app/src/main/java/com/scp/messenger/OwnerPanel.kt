package com.scp.messenger
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.window.*
import kotlinx.coroutines.*

@Composable internal fun OwnerPanel(auth:LocalAuth?=null,done:(AuthResult)->Unit={}){
    val ctx=LocalContext.current
    var open by remember{mutableStateOf(false)}
    OutlinedButton(onClick={open=true},modifier=Modifier.fillMaxWidth()){Text(tr("Ключ владельца @admin"))}
    if(!open)return
    val scope=rememberCoroutineScope()
    var make by remember{mutableStateOf(auth==null)}
    var file by remember{mutableStateOf<Uri?>(null)}
    var phrase by remember{mutableStateOf("")}
    var password by remember{mutableStateOf("")}
    var accepted by remember{mutableStateOf(false)}
    var status by remember{mutableStateOf("")}
    var fp by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    fun work(task:suspend ()->Unit){
        if(busy)return
        busy=true;status=""
        scope.launch{
            try{task()}catch(e:CancellationException){throw e}
            catch(e:Exception){status=tr("Проверьте файл, пароль, подключение и ADMIN_FINGERPRINT.")}
            finally{busy=false}
        }
    }
    val create=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){uri->
        if(uri!=null)work{
            fp=withContext(Dispatchers.IO){OwnerKit.save(ctx,uri,phrase)}
            phrase="";password=""
        }
    }
    val pick=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){file=it}
    AlertDialog(properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn),
        onDismissRequest={if(!busy)open=false},title={Text(tr("Ключ владельца @admin"))},text={
        Column(Modifier.verticalScroll(rememberScrollState())){
            if(fp.isNotEmpty()){
                Text(tr("Файл проверен. Сохраните его отдельно от пароля. Укажите этот отпечаток в ADMIN_FINGERPRINT на сервере."))
                SelectionContainer{Text(fp)}
            }else{
                if(auth!=null)TextButton(enabled=!busy,onClick={
                    make=!make;status="";file=null;password="";phrase="";accepted=false
                }){Text(tr(if(make)"Восстановить из файла" else "Создать новый ключ"))}
                if(make){
                    Text(tr("Создайте файл только один раз. Он содержит новый ключ. Он не копирует старый ключ или чаты."))
                }else{
                    Text(tr("Восстановите @admin из сохранённого файла. Только владелец, подтверждённый сервером, может перенести адрес."))
                    OutlinedButton(enabled=!busy,onClick={pick.launch(arrayOf("*/*"))}){Text(tr(if(file==null)"Выбрать файл" else "Файл выбран"))}
                }
                OutlinedTextField(phrase,{phrase=it.take(256)},singleLine=true,enabled=!busy,
                    label={Text(tr("Пароль файла (от 16 символов)"))},visualTransformation=PasswordVisualTransformation())
                OutlinedTextField(password,{password=it.take(256)},singleLine=true,enabled=!busy,
                    label={Text(tr(if(make)"Повторите пароль файла" else "Новый пароль входа (от 10 символов)"))},visualTransformation=PasswordVisualTransformation())
                if(!make){
                    TextButton(enabled=!busy && file!=null && phrase.length>=16,onClick={work{
                        val key=withContext(Dispatchers.IO){OwnerKit.fingerprint(ctx,requireNotNull(file),phrase)}
                        status="ADMIN_FINGERPRINT = "+key
                    }}){Text(tr("Проверить файл"))}
                    Text(tr("При смене ключа прежний аккаунт потеряет адрес @admin. История и баланс не переносятся."))
                    Row{
                        Checkbox(accepted,{accepted=it},enabled=!busy)
                        Text(tr("Принимаю политику конфиденциальности и подтверждаю привязку @admin."))
                    }
                }
                if(status.isNotEmpty())SelectionContainer{Text(status)}
                if(busy)LinearProgressIndicator()
            }
        }
    },confirmButton={
        if(fp.isEmpty())TextButton(enabled=!busy && phrase.length>=16 &&
            (if(make)password==phrase else accepted && password.length>=10 && file!=null),onClick={
            if(make)create.launch("SCP-owner-"+System.currentTimeMillis()+".scpkey")
            else work{
                val result=withContext(Dispatchers.IO){requireNotNull(auth).restoreOwner(ctx,requireNotNull(file),phrase,password)}
                open=false;done(result)
            }
        }){Text(tr(if(make)"Создать новый ключ" else "Восстановить из файла"))}
    },dismissButton={TextButton(enabled=!busy,onClick={open=false}){Text(tr("Закрыть"))}})
}
