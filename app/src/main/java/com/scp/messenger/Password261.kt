package com.scp.messenger

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.*

@Composable internal fun Password261(uid:String){
    val ctx=LocalContext.current
    val auth=remember(uid){LocalAuth(ctx.applicationContext)}
    val scope=rememberCoroutineScope()
    var open by remember(uid){mutableStateOf(false)}
    var saved by remember(uid){mutableStateOf(false)}
    var busy by remember(uid){mutableStateOf(false)}
    var error by remember(uid){mutableStateOf("")}
    OutlinedButton(enabled=!busy,onClick={open=true;saved=false;error=""},modifier=Modifier.fillMaxWidth()){
        Text(tr("Изменить пароль"))
    }
    if(saved)Text(tr("Пароль изменён. При следующем входе используйте новый пароль."))
    if(!open)return
    var old by remember{mutableStateOf("")}
    var next by remember{mutableStateOf("")}
    fun close(){old="";next="";open=false}
    DisposableEffect(ctx){
        val owner=ctx as? LifecycleOwner
        val observer=LifecycleEventObserver{_,event->
            if(event==Lifecycle.Event.ON_STOP){old="";next="";if(!busy)open=false}
        }
        owner?.lifecycle?.addObserver(observer)
        onDispose{owner?.lifecycle?.removeObserver(observer)}
    }
    val options=KeyboardOptions(keyboardType=KeyboardType.Password,autoCorrectEnabled=false)
    AlertDialog(
        properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn),
        onDismissRequest={if(!busy)close()},
        title={Text(tr("Пароль аккаунта"))},
        text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                OutlinedTextField(old,{old=it;error=""},Modifier.fillMaxWidth(),enabled=!busy,
                    label={Text(tr("Старый пароль"))},singleLine=true,visualTransformation=PasswordVisualTransformation(),
                    keyboardOptions=options.copy(imeAction=ImeAction.Next))
                OutlinedTextField(next,{next=it;error=""},Modifier.fillMaxWidth(),enabled=!busy,
                    label={Text(tr("Новый пароль"))},singleLine=true,visualTransformation=PasswordVisualTransformation(),
                    keyboardOptions=options.copy(imeAction=ImeAction.Done))
                Text(tr("Минимум 10 символов. Пароль SCP Vault останется прежним."))
                if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
                if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        dismissButton={TextButton(enabled=!busy,onClick={close()}){Text(tr("Отмена"))}},
        confirmButton={
            val focus=LocalFocusManager.current
            Button(enabled=!busy && old.isNotEmpty() && next.isNotEmpty(),onClick={
                focus.clearFocus()
                val previous=old
                val replacement=next
                busy=true
                scope.launch{
                    try{
                        withContext(Dispatchers.IO){auth.changePassword(uid,previous,replacement)}
                        saved=true
                        close()
                    }catch(e:CancellationException){throw e}
                    catch(e:Exception){
                        val msg=e.message.orEmpty()
                        error=when{
                            msg.startsWith("Неверные учётные данные")->msg.replace("Неверные учётные данные","Неверный старый пароль")
                            msg.startsWith("Повторите через") || msg.startsWith("Новый пароль")->msg
                            else->"Не удалось сохранить пароль. Попробуйте ещё раз."
                        }
                        if(!msg.startsWith("Новый пароль"))old=""
                    }finally{busy=false}
                }
            }){Text(tr("Изменить пароль"))}
        })
}
