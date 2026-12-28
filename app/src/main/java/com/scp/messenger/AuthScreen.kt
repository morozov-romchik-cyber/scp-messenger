package com.scp.messenger

import androidx.compose.foundation.layout.*
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AuthScreen(weather: String, onWeather: (String) -> Unit, onAuthenticated: (String, AuthResult) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val localAuth = remember { LocalAuth(context) }
    val origin = "local"
    var username by remember { mutableStateOf(localAuth.registeredUsername().orEmpty()) }
    var password by remember { mutableStateOf("") }
    var recoveryCode by remember { mutableStateOf("") }
    var recovering by remember { mutableStateOf(false) }
    var register by remember { mutableStateOf(localAuth.registeredUsername() == null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var completed by remember { mutableStateOf<Pair<String, AuthResult>?>(null) }
    var onboarding by remember { mutableStateOf<Pair<String, AuthResult>?>(null) }
    var showPrivacy by remember { mutableStateOf(false) }
    var privacyAccepted by remember { mutableStateOf(false) }
    val result = completed
    DisposableEffect(context) {
        val window = (context as? android.app.Activity)?.window
        val secure = android.view.WindowManager.LayoutParams.FLAG_SECURE
        val alreadySecure = ((window?.attributes?.flags ?: 0) and secure) != 0
        window?.addFlags(secure)
        onDispose { if (!alreadySecure) window?.clearFlags(secure) }
    }
    var remaining by remember(result) { mutableStateOf(30) }
    fun finishRegistration() {
        val registration = completed ?: return
        completed = null
        onboarding = registration.first to registration.second.copy(recoveryCodes = emptyList())
    }
    LaunchedEffect(result) {
        if (result != null) {
            val deadline = android.os.SystemClock.elapsedRealtime() + 30000L
            while (true) {
                val left = deadline - android.os.SystemClock.elapsedRealtime()
                if (left <= 0) { finishRegistration(); break }
                remaining = ((left + 999) / 1000).toInt()
                delay(minOf(left, 200L))
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF000000)), contentAlignment = Alignment.Center) {

    Box(Modifier.fillMaxWidth().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(18.dp), contentAlignment = Alignment.Center) {
    Column(Modifier.fillMaxWidth().background(Color(0xFF13171C), RoundedCornerShape(22.dp)).border(1.dp, Color(0xFF30363D), RoundedCornerShape(22.dp)).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(painterResource(R.drawable.scp_logo), "SCP Foundation", tint = Color.White, modifier = Modifier.size(56.dp))
        Text("SCP FOUNDATION", color = Color.White, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineSmall)
        Text("MESSENGER   /   "+BuildConfig.VERSION_NAME, color = Color(0xFF8B949E), fontFamily = FontFamily.Monospace)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf("snow" to tr("Снег"), "rain" to tr("Дождь"), "off" to tr("Выкл.")).forEach { (mode, title) ->
                FilterChip(selected = weather == mode, onClick = { onWeather(mode) }, label = { Text(title) })
            }
        }
        Row(Modifier.fillMaxWidth().background(Color(0xFF000000), RoundedCornerShape(6.dp))) {
            TextButton(onClick = { register = false; recovering = false; error = ""; password = "" }, modifier = Modifier.weight(1f).background(if (!register) Color(0xFF333333) else Color.Transparent, RoundedCornerShape(6.dp)), enabled = !busy && result == null) { Text(tr("ВХОД"), color = if (!register) Color.White else Color.Gray) }
            TextButton(onClick = { register = true; recovering = false; error = ""; password = ""; privacyAccepted = false }, modifier = Modifier.weight(1f).background(if (register) Color(0xFF333333) else Color.Transparent, RoundedCornerShape(6.dp)), enabled = !busy && result == null) { Text(tr("РЕГИСТРАЦИЯ"), color = if (register) Color.White else Color.Gray) }
        }
        if(result==null && onboarding==null && !busy){
            val profiles=localAuth.accounts()
            if(profiles.size>1 || localAuth.hasOwner()){
                var listOpen by remember{mutableStateOf(false)}
                TextButton(onClick={listOpen=true}){Text(tr("Другой аккаунт"))}
                if(listOpen)AlertDialog(onDismissRequest={listOpen=false},title={Text(tr("Аккаунты"))},text={
                    Column(Modifier.verticalScroll(rememberScrollState())){
                        fun choose(slot:String){
                            localAuth.selectSignedOut(slot)
                            username=localAuth.registeredUsername().orEmpty()
                            register=username.isBlank()
                            password="";recoveryCode="";error="";recovering=false;privacyAccepted=false;listOpen=false
                        }
                        profiles.forEach{item->
                            TextButton(onClick={choose(item.slot)}){Text(item.label())}
                        }
                        if(profiles.none{it.slot=="primary"})TextButton(onClick={choose("primary")}){Text(tr("РЕГИСТРАЦИЯ"))}
                    }
                },confirmButton={TextButton(onClick={listOpen=false}){Text(tr("Закрыть"))}})
            }
            if(!localAuth.hasOwner()){
                OwnerPanel(localAuth){auth->
                    password="";recoveryCode="";error=""
                    completed=origin to auth
                }
            }
        }
        OutlinedTextField(username, { username = it }, modifier = Modifier.fillMaxWidth(), label = { Text(tr("Имя пользователя")) }, singleLine = true, enabled = !busy && result == null)
        OutlinedTextField(password, { password = it }, modifier = Modifier.fillMaxWidth(), label = { Text(tr("пароль (мин. 10 символов)")) }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false), singleLine = true, enabled = !busy && result == null)
        if (result != null) {
            Text(tr("⚠ СОХРАНИТЕ КОДЫ"), color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth())
            Text("До скрытия: $remaining сек.", color = Color(0xFFFFFFFF), modifier = Modifier.fillMaxWidth())
            LinearProgressIndicator(progress = { remaining / 30f }, modifier = Modifier.fillMaxWidth(), color = Color(0xFFFFFFFF))
            Column(Modifier.fillMaxWidth().height(170.dp).background(Color(0xFF000000), RoundedCornerShape(6.dp)).border(1.dp, Color(0xFF8B949E), RoundedCornerShape(6.dp)).verticalScroll(rememberScrollState()).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(9.dp)) {
                result.second.recoveryCodes.forEach { code -> Text(code, color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 12.sp, textAlign = TextAlign.Center) }
            }
            Text(tr("Прокрутите список, чтобы увидеть все 12 кодов."), color = Color(0xFFB8C0CC), fontSize = 11.sp)
            Button(onClick = { finishRegistration() }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp), colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)) { Text(tr("Я СОХРАНИЛ КОДЫ")) }
        } else if (recovering) {
            OutlinedTextField(recoveryCode, { recoveryCode = it.trim() }, visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password,autoCorrectEnabled=false), modifier = Modifier.fillMaxWidth(), label = { Text(tr("Код восстановления")) }, singleLine = true, enabled = !busy && result == null)
            Text(tr("Введите новый пароль и один неиспользованный код. Восстановление входа работает на исходном телефоне с сохранёнными данными приложения. После входа можно открыть копию переписки."), color = Color.White)
        } else if (register) {
            Text(if (DirectoryClient().configured) "Для глобального поиска никнейм и публичный ключ регистрируются в общем реестре. Пароль и коды восстановления не отправляются в реестр. Для обычной регистрации нужен интернет. Локальный @admin подтверждается отдельно." else "Аккаунт создаётся только на этом устройстве. Глобальная уникальность никнейма пока не проверяется.", color = Color(0xFFB8C0CC))
            OutlinedButton(onClick = { showPrivacy = true }, modifier = Modifier.fillMaxWidth(), enabled = !busy) {
                Text(tr("Политика конфиденциальности"), color = Color.White)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = privacyAccepted, onCheckedChange = { accepted ->
                    if (accepted) showPrivacy = true else privacyAccepted = false
                }, enabled = !busy)
                Text(tr("Я ознакомился с политикой конфиденциальности и принимаю её"), color = Color.White, fontSize = 12.sp)
            }
        }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        if (result == null) Button(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp), colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black), enabled = !busy && onboarding == null && username.isNotBlank() && password.isNotBlank() && (!recovering || recoveryCode.isNotBlank()) && (!register || recovering || privacyAccepted), onClick = {
            focus.clearFocus()
            keyboard?.hide()
            val name = username.trim().removePrefix("@")
            val secret = password
            val code = recoveryCode
            val creating = register
            val resetting = recovering
            val acceptedVersion = if (privacyAccepted) PRIVACY_POLICY_VERSION else 0
            busy = true
            error = ""
            scope.launch {
                try {
                    val auth = withContext(Dispatchers.IO) {
                        when {
                            resetting -> localAuth.recover(name, code, secret)
                            creating -> localAuth.register(name, secret, acceptedVersion).also { ProfileAppearance(context,it.user.getString("id")).registered(System.currentTimeMillis()) }
                            else -> localAuth.login(name, secret)
                        }
                    }
                    password = ""
                    recoveryCode = ""
                    if(resetting)access(context,auth.user.getString("id")).edit().putBoolean("recovered259",true).apply()
                    if (auth.recoveryCodes.isNotEmpty() || !auth.warning.isNullOrBlank()) completed = origin to auth
                    else onAuthenticated(origin, auth)
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) { error = e.message ?: "Ошибка локальной авторизации" }
                finally { busy = false }
            }
        }) { Text(if (busy) tr("Проверка...") else if (recovering) tr("ВОССТАНОВИТЬ") else if (register) tr("СОЗДАТЬ АККАУНТ") else tr("ВОЙТИ")) }
        if (result == null) OutlinedButton(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp), enabled = !busy, onClick = { recovering = !recovering; register = false; password = ""; recoveryCode = ""; error = "" }) { Text(if (recovering) tr("ВЕРНУТЬСЯ КО ВХОДУ") else tr("ВОССТАНОВИТЬ ПО КОДУ"), color = Color.White) }
    }
    }
    WeatherLayer(Modifier.matchParentSize(), weather)
    }
    if (showPrivacy) {
        AlertDialog(
            onDismissRequest = { showPrivacy = false },
            title = { Text(tr("Политика конфиденциальности")) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(tr("SCP Messenger · редакция 1"), fontWeight = FontWeight.Bold)
                    Text(tr("1. Локальный аккаунт"), fontWeight = FontWeight.Bold)
                    Text(tr("Проверочные данные пароля и хеши кодов восстановления сохраняются на устройстве. Пароль и сами коды не передаются в глобальный реестр. Вход и восстановление работают с сохранённым локальным аккаунтом; перенос на другой телефон пока не поддерживается."))
                    Text(tr("2. Глобальный никнейм"), fontWeight = FontWeight.Bold)
                    Text("Для поиска по @username реестр Cloudflare получает никнейм, публичный ключ, его отпечаток и подпись. Любой пользователь, знающий точный никнейм, может запросить публичный ключ. Для интернет-связи необходимо подтвердить глобальный никнейм в профиле. Локальный @admin требует разрешения владельца реестра.")
                    Text(tr("3. Сообщения и контакты"), fontWeight = FontWeight.Bold)
                    Text("Текст интернет-сообщений передаётся через HTTPS в зашифрованных конвертах. Ретранслятор хранит конверты до получения или не более 7 суток, а также технические данные маршрутизации, публичные ключи, запросы на общение и временный статус активности. Прочтение может передаваться собеседнику. Подтверждайте отпечаток ключа перед общением. Это экспериментальная система, не прошедшая независимый аудит.")
                    Text(tr("4. Файлы и разрешения"), fontWeight = FontWeight.Bold)
                    Text("Локальная история и сохранённые вложения защищаются шифрованием; выбранные оригиналы файлов могут оставаться в исходном месте. Камера и микрофон используются для записи по вашему действию. Передача вложений пока доступна в локальной сети. Имя профиля, аватар и описание могут передаваться доверенным контактам.")
                    Text(tr("5. Сторонняя инфраструктура и удаление"), fontWeight = FontWeight.Bold)
                    Text("Cloudflare обрабатывает сетевые запросы; технические метаданные, включая IP-адрес, могут обрабатываться его инфраструктурой. Очистка данных приложения или удаление приложения может уничтожить локальную историю, ключи и доступ к аккаунту, но не удаляет автоматически запись глобального никнейма. Не передавайте пароль и коды другим лицам.")
                    Text(tr("Перед использованием ознакомьтесь с условиями. Если не согласны, не создавайте аккаунт."))
                }
            },
            confirmButton = { TextButton(onClick = { privacyAccepted = true; showPrivacy = false }) { Text(tr("Принимаю")) } },
            dismissButton = { TextButton(onClick = { showPrivacy = false }) { Text(tr("Закрыть")) } }
        )
    }
    onboarding?.let { registration ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text(tr("Подтвердите глобальный никнейм")) },
            text = {
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(tr("После входа в SCP Messenger выполните следующие действия, чтобы другие пользователи могли найти вас через интернет:"))
                    Text(tr("1. Откройте профиль SCP Messenger."))
                    Text(tr("2. Найдите раздел «Глобальный никнейм»."))
                    Text(tr("3. Нажмите «Зарезервировать никнейм» и подтвердите действие."))
                    Text("4. Убедитесь, что появилась надпись «Глобальный никнейм подтверждён: @" + registration.second.user.getString("username") + "».")
                    Text(tr("Если никнейм уже подтверждён, повторно резервировать его не нужно."), fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onboarding = null
                    onAuthenticated(registration.first, registration.second)
                }) { Text(tr("Понятно, войти")) }
            }
        )
    }
}

