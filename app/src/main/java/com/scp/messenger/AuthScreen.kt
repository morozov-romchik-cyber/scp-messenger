package com.scp.messenger

import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AuthScreen(onAuthenticated: (String, AuthResult) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val localAuth = remember { LocalAuth(context) }
    val origin = "local"
    val weatherPrefs = remember { context.getSharedPreferences("scp_appearance", android.content.Context.MODE_PRIVATE) }
    var weather by remember { mutableStateOf(weatherPrefs.getString("weather", "snow") ?: "snow") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var recoveryCode by remember { mutableStateOf("") }
    var recovering by remember { mutableStateOf(false) }
    var register by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var completed by remember { mutableStateOf<Pair<String, AuthResult>?>(null) }
    val result = completed
    if (result != null) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
            Text("Коды восстановления", style = MaterialTheme.typography.headlineSmall)
            Text("Сохраните их в безопасном месте. Не передавайте другим пользователям.")
            result.second.recoveryCodes.forEach { Text(it) }
            result.second.warning?.let { Text(it) }
            Button(onClick = { onAuthenticated(result.first, result.second) }) { Text("Продолжить") }
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF10131B)), contentAlignment = Alignment.Center) {
    WinterBackground(Modifier.matchParentSize(), weather)
    Box(Modifier.fillMaxWidth().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(18.dp), contentAlignment = Alignment.Center) {
    Column(Modifier.fillMaxWidth().background(Color(0xFF171B23), RoundedCornerShape(10.dp)).border(1.dp, Color(0xFF30363D), RoundedCornerShape(10.dp)).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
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
            TextButton(onClick = { register = false; recovering = false; error = ""; password = "" }, modifier = Modifier.weight(1f), enabled = !busy) { Text("ВХОД", color = if (!register) Color.White else Color.Gray) }
            TextButton(onClick = { register = true; recovering = false; error = ""; password = "" }, modifier = Modifier.weight(1f), enabled = !busy) { Text("РЕГИСТРАЦИЯ", color = if (register) Color.White else Color.Gray) }
        }
        OutlinedTextField(username, { username = it }, modifier = Modifier.fillMaxWidth(), label = { Text("username") }, singleLine = true, enabled = !busy)
        OutlinedTextField(password, { password = it }, modifier = Modifier.fillMaxWidth(), label = { Text("пароль (мин. 10 символов)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, enabled = !busy)
        if (recovering) {
            OutlinedTextField(recoveryCode, { recoveryCode = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Код восстановления") }, singleLine = true, enabled = !busy)
            Text("Введите новый пароль и один неиспользованный код.", color = Color.White)
        } else if (register) {
            Text("Аккаунт создаётся только на этом устройстве. Сервер не требуется.", color = Color(0xFFB8C0CC))
        }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        Button(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp), colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black), enabled = !busy && username.isNotBlank() && password.isNotBlank() && (!recovering || recoveryCode.isNotBlank()), onClick = {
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
        }) { Text(if (busy) "Проверка..." else if (recovering) "ВОССТАНОВИТЬ" else if (register) "РЕГИСТРАЦИЯ" else "ВОЙТИ") }
        if (!register) TextButton(enabled = !busy, onClick = { recovering = !recovering; password = ""; recoveryCode = ""; error = "" }) { Text(if (recovering) "Вернуться ко входу" else "Забыли пароль?", color = Color.White) }
    }
    }
    }
}
