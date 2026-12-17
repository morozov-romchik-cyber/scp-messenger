package com.scp.messenger

import android.provider.Settings
import androidx.compose.foundation.layout.*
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
    var server by remember { mutableStateOf("") }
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
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("SCP FOUNDATION", style = MaterialTheme.typography.headlineMedium)
        Text(if (register) "Регистрация" else "Авторизация")
        OutlinedTextField(server, { server = it }, label = { Text("HTTPS адрес сервера") }, singleLine = true, enabled = !busy)
        OutlinedTextField(username, { username = it }, label = { Text("Никнейм") }, singleLine = true, enabled = !busy)
        OutlinedTextField(password, { password = it }, label = { Text("Пароль") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, enabled = !busy)
        if (register) {
            OutlinedTextField(invite, { invite = it }, label = { Text("Инвайт-код (если есть)") }, enabled = !busy)
            Text("Ознакомьтесь с политикой конфиденциальности на сайте вашего сервера.")
            Row { Checkbox(accepted, { accepted = it }, enabled = !busy); Text("Принимаю политику конфиденциальности") }
        }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        Button(enabled = !busy && server.startsWith("https://") && username.isNotBlank() && password.isNotBlank() && (!register || accepted), onClick = {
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
        }) { Text(if (busy) "Подключение..." else if (register) "Создать аккаунт" else "Войти") }
        TextButton(enabled = !busy, onClick = { register = !register; error = ""; password = "" }) { Text(if (register) "Уже есть аккаунт" else "Зарегистрироваться") }
    }
}
