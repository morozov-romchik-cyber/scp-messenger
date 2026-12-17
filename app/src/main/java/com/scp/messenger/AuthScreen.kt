package com.scp.messenger

import android.provider.Settings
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
    val server = "https://scp-messenger.online"
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var invite by remember { mutableStateOf("") }
    var register by remember { mutableStateOf(false) }
    var accepted by remember { mutableStateOf(false) }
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
    Box(Modifier.fillMaxSize().background(Color(0xFF10131B)).safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(18.dp), contentAlignment = Alignment.Center) {
    Column(Modifier.fillMaxWidth().background(Color(0xFF171B23), RoundedCornerShape(10.dp)).border(1.dp, Color(0xFF30363D), RoundedCornerShape(10.dp)).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("SCP FOUNDATION", color = Color.White, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineSmall)
        Text("// SECURE COMM CHANNEL", color = Color(0xFF8B949E), fontFamily = FontFamily.Monospace)
        Row(Modifier.fillMaxWidth().background(Color(0xFF10131B), RoundedCornerShape(6.dp))) {
            TextButton(onClick = { register = false; error = ""; password = "" }, modifier = Modifier.weight(1f), enabled = !busy) { Text("ВХОД", color = if (!register) Color.White else Color.Gray) }
            TextButton(onClick = { register = true; error = ""; password = "" }, modifier = Modifier.weight(1f), enabled = !busy) { Text("РЕГИСТРАЦИЯ", color = if (register) Color.White else Color.Gray) }
        }
        OutlinedTextField(username, { username = it }, modifier = Modifier.fillMaxWidth(), label = { Text("username") }, singleLine = true, enabled = !busy)
        OutlinedTextField(password, { password = it }, modifier = Modifier.fillMaxWidth(), label = { Text("пароль (мин. 10 символов)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, enabled = !busy)
        if (register) {
            OutlinedTextField(invite, { invite = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Код приглашения (если есть)") }, enabled = !busy)
            Text("Ознакомьтесь с политикой конфиденциальности на сайте.", color = Color(0xFFB8C0CC))
            Row { Checkbox(accepted, { accepted = it }, enabled = !busy); Text("Принимаю политику конфиденциальности", color = Color.White) }
        }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        Button(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp), colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black), enabled = !busy && server.startsWith("https://") && username.isNotBlank() && password.isNotBlank() && (!register || accepted), onClick = {
            val origin = server.trim().trimEnd('/')
            val name = username.trim().removePrefix("@")
            val secret = password
            val code = invite
            val creating = register
            val consent = accepted
            busy = true
            error = ""
            scope.launch {
                try {
                    val auth = withContext(Dispatchers.IO) {
                        val device = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: error("Нет идентификатора устройства")
                        val client = AuthClient(origin)
                        if (creating) client.register(name, secret, code, consent, device) else client.login(name, secret, device)
                    }
                    password = ""
                    if (auth.recoveryCodes.isNotEmpty() || !auth.warning.isNullOrBlank()) completed = origin to auth
                    else onAuthenticated(origin, auth)
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) { error = e.message ?: "Ошибка подключения" }
                finally { busy = false }
            }
        }) { Text(if (busy) "Подключение..." else if (register) "РЕГИСТРАЦИЯ" else "ВОЙТИ") }
    }
    }
}
