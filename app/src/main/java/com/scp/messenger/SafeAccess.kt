package com.scp.messenger

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.*
import kotlinx.coroutines.*
import java.util.UUID

internal const val ENDED_LOGIN=-300L
internal fun access(c:Context,uid:String)=c.getSharedPreferences("scp_presence_"+uid,0)
@Synchronized internal fun loginId(c:Context,uid:String):String{
    val p=access(c,uid)
    return p.getString("login-device",null)?:UUID.randomUUID().toString().replace("-","").also{p.edit().putString("login-device",it).commit()}
}
internal fun forgetLogin(c:Context,uid:String){
    val p=access(c,uid)
    val sid=p.getString("login-device",null)?:return
    p.edit().remove("login-device").apply()
    kotlin.concurrent.thread{runCatching{personnel(uid,null,"terminate:"+sid)}}
}
@Composable private fun OnBackground(onStop:()->Unit){
    val owner=LocalContext.current as? LifecycleOwner
    val callback by rememberUpdatedState(onStop)
    DisposableEffect(owner){
        val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_STOP)callback()}
        owner?.lifecycle?.addObserver(observer)
        onDispose{owner?.lifecycle?.removeObserver(observer)}
    }
}
@Composable private fun Scanner(ok:()->Unit,cancel:()->Unit){
    val context=LocalContext.current
    val success by rememberUpdatedState(ok)
    val back by rememberUpdatedState(cancel)
    DisposableEffect(Unit){
        var live=true
        val signal=android.os.CancellationSignal()
        fun fail(){if(live){live=false;back()}}
        fun done(){if(live){live=false;success()}}
        runCatching{
            if(Build.VERSION.SDK_INT>=28){
                val prompt=android.hardware.biometrics.BiometricPrompt.Builder(context)
                    .setTitle("SCP Messenger").setSubtitle("Подтвердите вход")
                    .setNegativeButton("Отмена",context.mainExecutor){_,_->fail()}.build()
                prompt.authenticate(signal,context.mainExecutor,object:android.hardware.biometrics.BiometricPrompt.AuthenticationCallback(){
                    override fun onAuthenticationSucceeded(result:android.hardware.biometrics.BiometricPrompt.AuthenticationResult){done()}
                    override fun onAuthenticationError(code:Int,msg:CharSequence){fail()}
                })
            }else{
                val sensor=requireNotNull(context.getSystemService(android.hardware.fingerprint.FingerprintManager::class.java))
                check(sensor.hasEnrolledFingerprints())
                sensor.authenticate(null,signal,0,object:android.hardware.fingerprint.FingerprintManager.AuthenticationCallback(){
                    override fun onAuthenticationSucceeded(result:android.hardware.fingerprint.FingerprintManager.AuthenticationResult){done()}
                    override fun onAuthenticationError(code:Int,msg:CharSequence){fail()}
                },null)
            }
        }.onFailure{fail()}
        onDispose{live=false;signal.cancel()}
    }
}
@Composable internal fun SessionGate(uid:String,logout:()->Unit,body:@Composable ()->Unit){
    val c=LocalContext.current
    val p=access(c,uid)
    var locked by remember(uid){mutableStateOf(p.getBoolean("bio-login",false))}
    var scan by remember(uid){mutableStateOf(locked)}
    OnBackground{if(p.getBoolean("bio-login",false)){locked=true;scan=false}}
    if(!locked)body() else {
        Column(Modifier.fillMaxSize().background(Color.Black).padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
            Text(tr("SCP  //  Вход"),fontSize=22.sp,color=Color.White)
            Text(tr("Приложите палец к сканеру"),color=Color.LightGray)
            Button(onClick={scan=true},enabled=!scan){Text(tr("Разблокировать"))}
            TextButton(onClick={logout()}){Text(tr("Выйти и войти по паролю"))}
        }
        if(scan)Scanner({locked=false;scan=false},{scan=false})
    }
}

@Composable internal fun DeviceSettings(uid:String,p:SharedPreferences,edit:(SharedPreferences.Editor)->Unit){
    val c=LocalContext.current
    var scan by remember{mutableStateOf(false)}
    val enabled=p.getBoolean("bio-login",false)
    var opened by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Text(tr("Вход по отпечатку или биометрии"),Modifier.weight(1f))
        Switch(enabled,{scan=true})
    }
    if(scan){
        if(Build.VERSION.SDK_INT<28)Text(tr("Приложите палец к сканеру"))
        Scanner({edit(p.edit().putBoolean("bio-login",!enabled));scan=false;error=""},{scan=false;error="Биометрия недоступна или проверка отменена"})
    }
    if(error.isNotBlank())Text(error,color=Color.LightGray)
    TextButton(onClick={opened=true}){Text(tr("Активные сеансы →"))}
    if(opened)DeviceList(uid){opened=false}
}

@Composable private fun DeviceList(uid:String,close:()->Unit){
    val ctx=LocalContext.current
    val current=remember(uid){loginId(ctx,uid)}
    val scope=rememberCoroutineScope()
    var devices by remember{mutableStateOf(emptyList<org.json.JSONObject>())}
    var confirm by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var info by remember{mutableStateOf("")}
    fun refresh(action:String){
        busy=true
        scope.launch{
            val answer=withContext(Dispatchers.IO){runCatching{personnel(uid,null,action).getJSONArray("devices")}}
            answer.onSuccess{a->devices=List(a.length()){a.getJSONObject(it)};info=if(action=="devices")"" else "Сеанс завершится при следующей синхронизации"}
                .onFailure{info=it.message?:"Обновите сервер"}
            busy=false
        }
    }
    LaunchedEffect(uid){refresh("devices")}
    ChatWindow(close){
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            TextButton(onClick=close){Text(tr("← Конфиденциальность"))}
            Text(tr("Активные сеансы"),fontSize=22.sp)
            Text(Build.MODEL+" · Это устройство")
            Text(tr("Устройства этой учётной записи, подключавшиеся за последние 30 дней. Нужны обновлённые клиенты и сервер."),fontSize=13.sp)
            TextButton(enabled=!busy,onClick={refresh("devices")}){Text(tr("Обновить"))}
            if(busy)LinearProgressIndicator()
            if(info.isNotBlank())Text(info)
            devices.filter{it.optString("sid")!=current}.forEach{row->
                HorizontalDivider()
                Text(row.optString("model"))
                Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(row.optLong("seen"))))
                TextButton(enabled=!busy,onClick={confirm=row.getString("sid")}){Text(tr("Завершить сеанс"))}
            }
        }
        if(confirm.isNotBlank())AlertDialog(onDismissRequest={confirm=""},title={Text(tr("Выйти на другом устройстве?"))},text={Text(tr("Локальная история останется на устройстве."))},confirmButton={TextButton(onClick={refresh("terminate:"+confirm);confirm=""}){Text(tr("Завершить"))}},dismissButton={TextButton(onClick={confirm=""}){Text(tr("Отмена"))}})
    }
}

internal fun pinSet(c:Context,uid:String,key:String)=access(c,uid).contains("lock-"+key)
@Composable internal fun LockedChat(uid:String,key:String,back:()->Unit):Boolean{
    val c=LocalContext.current
    var open by remember(uid,key){mutableStateOf(!pinSet(c,uid,key))}
    OnBackground{open=!pinSet(c,uid,key)}
    if(!open)PinForm(uid,key,false,{open=true},back)
    return !open
}
@Composable internal fun PinForm(uid:String,key:String,setup:Boolean,done:()->Unit,back:()->Unit){
    val p=access(LocalContext.current,uid)
    val id="lock-"+key
    val existing=p.getString(id,null)
    var first by remember{mutableStateOf("")}
    var code by remember{mutableStateOf("")}
    var error by remember{mutableStateOf("")}
    val label=when{!setup->"Введите PIN чата";existing!=null->"Введите PIN для снятия защиты";first.isEmpty()->"Новый PIN · 4–8 цифр";else->"Повторите PIN"}
    OnBackground{code="";first="";error=""}
    AlertDialog(properties=androidx.compose.ui.window.DialogProperties(securePolicy=androidx.compose.ui.window.SecureFlagPolicy.SecureOn),onDismissRequest=back,title={Text(label)},text={Column{
        OutlinedTextField(code,{code=it.filter{ch->ch in '0'..'9'}.take(8)},singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword))
        if(error.isNotEmpty())Text(error,color=Color(0xffff9898))
        if(setup && existing==null)Text(tr("Запомните PIN. Для снятия защиты понадобится этот код."),fontSize=13.sp)
    }},confirmButton={TextButton(enabled=code.length>=4,onClick={
        val now=System.currentTimeMillis()
        val delay=p.getLong("wait-"+key,0)-now
        val cipher=HistoryCipher(uid)
        if(delay>0)error="Повторите через "+(delay/1000+1)+" с"
        else if(existing!=null){
            val valid=runCatching{cipher.decrypt("chat-pin",key,existing)==code}.getOrDefault(false)
            if(valid){
                val edit=p.edit().remove("tries-"+key).remove("wait-"+key)
                if(setup)edit.remove(id)
                edit.apply();done()
            }else{
                val count=p.getInt("tries-"+key,0)+1
                val edit=p.edit().putInt("tries-"+key,count)
                if(count>=5)edit.putLong("wait-"+key,now+30000L)
                edit.apply();error="Неверный PIN";code=""
            }
        }else if(!setup)back()
        else if(first.isEmpty()){first=code;code="";error=""}
        else if(code!=first){error="Коды не совпадают";first="";code=""}
        else runCatching{p.edit().putString(id,cipher.encrypt("chat-pin",key,code)).commit()}.onSuccess{if(it)done() else error="Не удалось сохранить PIN"}.onFailure{error="Хранилище ключей недоступно"}
    }){Text(tr("Продолжить"))}},dismissButton={TextButton(onClick=back){Text(tr("Отмена"))}})
}
