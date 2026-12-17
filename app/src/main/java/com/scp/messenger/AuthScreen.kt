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
fun AuthScreen(onAuthenticated: (String, AuthResult) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val localAuth = remember { LocalAuth(context) }
    val origin = "local"
    val weatherPrefs = remember { context.getSharedPreferences("scp_appearance", android.content.Context.MODE_PRIVATE) }
    var weather by remember { mutableStateOf(weatherPrefs.getString("weather", "snow") ?: "snow") }
    var username by remember { mutableStateOf(localAuth.registeredUsername().orEmpty()) }
    var password by remember { mutableStateOf("") }
    var recoveryCode by remember { mutableStateOf("") }
    var recovering by remember { mutableStateOf(false) }
    var register by remember { mutableStateOf(localAuth.registeredUsername() == null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var completed by remember { mutableStateOf<Pair<String, AuthResult>?>(null) }
    val result = completed
    DisposableEffect(result != null) {
        val window = (context as? android.app.Activity)?.window
        val secure = android.view.WindowManager.LayoutParams.FLAG_SECURE
        val alreadySecure = window?.attributes?.flags?.and(secure) != 0
        if (result != null) window?.addFlags(secure)
        onDispose { if (result != null && !alreadySecure) window?.clearFlags(secure) }
    }
    var remaining by remember(result) { mutableStateOf(30) }
    fun finishRegistration() {
        val registration = completed ?: return
        completed = null
        onAuthenticated(registration.first, registration.second.copy(recoveryCodes = emptyList()))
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
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF10131B)), contentAlignment = Alignment.Center) {
    WinterBackground(Modifier.matchParentSize(), weather, landscape = true)
    Box(Modifier.fillMaxWidth().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(18.dp), contentAlignment = Alignment.Center) {
    Column(Modifier.fillMaxWidth().background(Color(0xFF171B23), RoundedCornerShape(10.dp)).border(1.dp, Color(0xFF30363D), RoundedCornerShape(10.dp)).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(painterResource(R.drawable.scp_logo), "SCP Foundation", tint = Color.White, modifier = Modifier.size(56.dp))
        Text("SCP FOUNDATION", color = Color.White, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineSmall)
        Text("// SECURE COMM CHANNEL", color = Color(0xFF8B949E), fontFamily = FontFamily.Monospace)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf("snow" to "Снег", "rain" to "Дождь", "off" to "Выкл.").forEach { (mode, title) ->
                TextButton(onClick = { weather = mode; weatherPrefs.edit().putString("weather", mode).apply() }, contentPadding = PaddingValues(4.dp)) {
                    Text(title, color = if (weather == mode) Color.White else Color.Gray)
                }
            }
        }
        Row(Modifier.fillMaxWidth().background(Color(0xFF10131B), RoundedCornerShape(6.dp))) {
            TextButton(onClick = { register = false; recovering = false; error = ""; password = "" }, modifier = Modifier.weight(1f).background(if (!register) Color(0xFF282E39) else Color.Transparent, RoundedCornerShape(6.dp)), enabled = !busy && result == null) { Text("ВХОД", color = if (!register) Color.White else Color.Gray) }
            TextButton(onClick = { register = true; recovering = false; error = ""; password = "" }, modifier = Modifier.weight(1f).background(if (register) Color(0xFF282E39) else Color.Transparent, RoundedCornerShape(6.dp)), enabled = !busy && result == null) { Text("РЕГИСТРАЦИЯ", color = if (register) Color.White else Color.Gray) }
        }
        OutlinedTextField(username, { username = it }, modifier = Modifier.fillMaxWidth(), label = { Text("username") }, singleLine = true, enabled = !busy && result == null)
        OutlinedTextField(password, { password = it }, modifier = Modifier.fillMaxWidth(), label = { Text("пароль (мин. 10 символов)") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false), singleLine = true, enabled = !busy && result == null)
        if (result != null) {
            Text("⚠ СОХРАНИТЕ КОДЫ", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth())
            Text("До скрытия: $remaining сек.", color = Color(0xFF00FF9D), modifier = Modifier.fillMaxWidth())
            LinearProgressIndicator(progress = { remaining / 30f }, modifier = Modifier.fillMaxWidth(), color = Color(0xFF00FF9D))
            Column(Modifier.fillMaxWidth().height(170.dp).background(Color(0xFF10131B), RoundedCornerShape(6.dp)).border(1.dp, Color(0xFF8B949E), RoundedCornerShape(6.dp)).verticalScroll(rememberScrollState()).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(9.dp)) {
                result.second.recoveryCodes.forEach { code -> Text(code, color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 12.sp, textAlign = TextAlign.Center) }
            }
            Text("Прокрутите список, чтобы увидеть все 12 кодов.", color = Color(0xFFB8C0CC), fontSize = 11.sp)
            Button(onClick = { finishRegistration() }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp), colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)) { Text("Я СОХРАНИЛ КОДЫ") }
        } else if (recovering) {
            OutlinedTextField(recoveryCode, { recoveryCode = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Код восстановления") }, singleLine = true, enabled = !busy && result == null)
            Text("Введите новый пароль и один неиспользованный код.", color = Color.White)
        } else if (register) {
            Text("Аккаунт создаётся только на этом устройстве. Сервер не требуется.", color = Color(0xFFB8C0CC))
        }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        if (result == null) Button(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp), colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black), enabled = !busy && username.isNotBlank() && password.isNotBlank() && (!recovering || recoveryCode.isNotBlank()), onClick = {
            focus.clearFocus()
            keyboard?.hide()
            val name = username.trim().removePrefix("@")
            val secret = password
            val code = recoveryCode
            val creating = register
            val resetting = recovering
            busy = true
            error = ""
            scope.launch {
                try {
                    val auth = withContext(Dispatchers.IO) {
                        when {
                            resetting -> localAuth.recover(name, code, secret)
                            creating -> localAuth.register(name, secret)
                            else -> localAuth.login(name, secret)
                        }
                    }
                    password = ""
                    recoveryCode = ""
                    if (auth.recoveryCodes.isNotEmpty() || !auth.warning.isNullOrBlank()) completed = origin to auth
                    else onAuthenticated(origin, auth)
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) { error = e.message ?: "Ошибка локальной авторизации" }
                finally { busy = false }
            }
        }) { Text(if (busy) "Проверка..." else if (recovering) "ВОССТАНОВИТЬ" else if (register) "СОЗДАТЬ АККАУНТ" else "ВОЙТИ") }
        if (result == null) OutlinedButton(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp), enabled = !busy, onClick = { recovering = !recovering; register = false; password = ""; recoveryCode = ""; error = "" }) { Text(if (recovering) "ВЕРНУТЬСЯ КО ВХОДУ" else "ВОССТАНОВИТЬ ПО КОДУ", color = Color.White) }
    }
    }
    WinterBackground(Modifier.matchParentSize(), weather, landscape = false)
    }
}
