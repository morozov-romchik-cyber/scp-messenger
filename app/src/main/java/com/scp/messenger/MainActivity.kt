package com.scp.messenger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Bg = Color(0xFF0D1117)
private val Panel = Color(0xFF161B22)
private val Card = Color(0xFF1C2128)
private val Line = Color(0xFF30363D)
private val Muted = Color(0xFF8B949E)
private val White = Color(0xFFE6EDF3)
private val Green = Color(0xFF00FF9D)
private val Cyan = Color(0xFF00CCFF)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ScpTheme {
                val auth = remember { LocalAuth(applicationContext) }
                var account by remember { mutableStateOf<Pair<String, AuthResult>?>(auth.restoreLogin()?.let { "local" to it }) }
                val current = account
                if (current == null) {
                    AuthScreen { origin, result ->
                        account = origin to result.copy(recoveryCodes = emptyList())
                        runCatching { auth.rememberLogin(result) }.onFailure {
                            android.widget.Toast.makeText(applicationContext, "Не удалось сохранить вход. Аккаунт сохранён.", android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                } else {
                    val user = current.second.user
                    val accountKey = java.security.MessageDigest.getInstance("SHA-256")
                        .digest((current.first + "\n" + user.getString("id")).toByteArray(Charsets.UTF_8))
                        .joinToString("") { "%02x".format(it.toInt() and 255) }
                    val store = remember(accountKey) { LocalStore(applicationContext, accountKey) }
                    DisposableEffect(store) { onDispose { store.close() } }
                    ScpApp(store, user) {
                        runCatching { auth.logout() }.onSuccess { account = null }.onFailure {
                            android.widget.Toast.makeText(applicationContext, "Не удалось завершить сеанс", android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScpTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(
        background = Bg, surface = Panel, surfaceVariant = Card,
        primary = White, secondary = Green, onBackground = White,
        onSurface = White, onSurfaceVariant = Muted
    ), content = content)
}

private data class Chat(val name: String, val id: String = "", val message: String, val time: String, val online: Boolean, val unread: Int, val symbol: String)

@Composable
private fun ScpApp(store: LocalStore, user: org.json.JSONObject, onLogout: () -> Unit) {
    var selected by remember { mutableStateOf(0) }
    var selectedChat by remember { mutableStateOf<Chat?>(null) }
    var query by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var sent by remember { mutableStateOf(listOf<LocalMessage>()) }
    // Legacy locally typed contacts are unverified. Keep their history on disk but do not expose them as real accounts.
    val chats = emptyList<Chat>()
    val scope = rememberCoroutineScope()
    var transport by remember { mutableStateOf<LanTransport?>(null) }
    var historyRevision by remember { mutableStateOf(0) }
    var sending by remember { mutableStateOf(false) }
    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    val context = LocalContext.current
    val trust = remember(user.getString("id")) { TrustedPeers(context, user.getString("id")) }
    var trusted by remember(trust) { mutableStateOf(trust.list()) }
    var approving by remember { mutableStateOf<NearbyPeer?>(null) }
    var removing by remember { mutableStateOf<TrustedPeer?>(null) }
    var trustError by remember { mutableStateOf("") }
    var nearby by remember { mutableStateOf(emptyList<NearbyPeer>()) }
    var networkStatus by remember { mutableStateOf("Локальная сеть не подключена") }
    DisposableEffect(user.optString("id"), context) {
        val owner = context as? androidx.lifecycle.LifecycleOwner
        var discovery: NearbyDiscovery? = null
        fun start() {
            if (transport == null) transport = LanTransport(user.getString("id"), trust, store) { mainHandler.post { historyRevision++ } }.also { it.start() }
            if (discovery == null) discovery = NearbyDiscovery(context, user.getString("id"), user.getString("username"),
                { nearby = it }, { networkStatus = it }).also { it.start() }
        }
        fun stop() {
            transport?.close()
            transport = null
            discovery?.close()
            discovery = null
            nearby = emptyList()
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> start()
                Lifecycle.Event.ON_STOP -> stop()
                else -> Unit
            }
        }
        if (owner != null) {
            owner.lifecycle.addObserver(observer)
            if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) start()
        } else start()
        onDispose { owner?.lifecycle?.removeObserver(observer); stop() }
    }
    val search = query.trim().removePrefix("@")
    val matches = nearby.filter { search.isNotBlank() && it.username.contains(search, ignoreCase = true) }
    val shownTrusted = trusted.filter { search.isBlank() || it.username.contains(search, ignoreCase = true) }
    val trustedIds = trusted.map { it.id }.toSet()
    val activeChatId = selectedChat?.id
    LaunchedEffect(activeChatId, historyRevision) {
        if (activeChatId != null) sent = withContext(Dispatchers.IO) { runCatching { store.history(activeChatId) }.getOrDefault(emptyList()) }
    }
    LaunchedEffect(transport) {
        val channel = transport ?: return@LaunchedEffect
        while (true) {
            val available = nearby.filter { it.id in trusted.map { p -> p.id }.toSet() }
            for (peer in available) {
                val updated = withContext(Dispatchers.IO) {
                    runCatching { store.pending(peer.id).take(5).count { channel.send(peer, it) } }.getOrDefault(0)
                }
                if (updated > 0) historyRevision++
            }
            delay(3000)
        }
    }
    BackHandler(selectedChat != null) { selectedChat = null; message = "" }

    Surface(Modifier.fillMaxSize(), color = Bg) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
            if (selectedChat == null) Row(Modifier.fillMaxWidth().background(Panel).padding(horizontal = 18.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).background(Bg, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.scp_logo), contentDescription = "SCP Foundation", tint = White, modifier = Modifier.size(32.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("SCP FOUNDATION", fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, fontFamily = FontFamily.Monospace)
                    Text("SECURE • CONTAIN • PROTECT", fontSize = 9.sp, color = Muted, letterSpacing = 1.sp)
                    Text("TERMINAL // " + BuildConfig.VERSION_NAME, fontSize = 8.sp, color = Muted, fontFamily = FontFamily.Monospace)
                }
            }
            if (selectedChat == null) {
                Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                    Spacer(Modifier.height(22.dp))
                    Text(when(selected) { 1 -> "КОНТАКТЫ"; 2 -> "ФАЙЛЫ"; 3 -> "ЛИЧНОЕ ДЕЛО"; else -> "СООБЩЕНИЯ" }, color = White, fontSize = 23.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    Text("ЛОКАЛЬНЫЙ ДОПУСК  •  L" + user.optInt("clearance_level", 1), color = Muted, fontSize = 10.sp, letterSpacing = 1.3.sp)
                    Spacer(Modifier.height(18.dp))
                    if (selected in 0..1) {
                        OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Поиск по @username", color = Muted) }, leadingIcon = { Icon(Icons.Default.Search, null, tint = Muted) }, singleLine = true, shape = RoundedCornerShape(12.dp), colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Line, focusedBorderColor = Cyan, unfocusedContainerColor = Panel, focusedContainerColor = Panel))
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).background(Muted, CircleShape))
                            Spacer(Modifier.width(8.dp))
                            Text(networkStatus.uppercase(), color = Muted, fontSize = 9.sp, letterSpacing = .7.sp)
                        }
                        Text("КОНТАКТЫ: " + trusted.size + "  /  РЯДОМ: " + nearby.size, color = Muted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                        HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Line)
                        if (search.isNotBlank() && matches.isEmpty() && shownTrusted.isEmpty()) Text("В локальной сети пользователи не найдены", color = Muted, fontSize = 12.sp)
                        else if (search.isBlank() && shownTrusted.isEmpty()) Text("Введите никнейм для поиска в общей Wi-Fi сети", color = Muted, fontSize = 12.sp)
                        if (trustError.isNotBlank()) Text(trustError, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(shownTrusted, key = { "trusted-" + it.id }) { peer ->
                                val online = nearby.any { it.id == peer.id }
                                Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(14.dp)) {
                                    Text("@" + peer.username, color = White, fontWeight = FontWeight.SemiBold)
                                    Text(if (online) "Сохранённый контакт • обнаружен рядом" else "Сохранённый контакт • не обнаружен", color = if (online) Green else Muted, fontSize = 11.sp)
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        TextButton(onClick = { message = ""; selectedChat = Chat(name = peer.username, id = peer.id, message = "", time = "", online = online, unread = 0, symbol = peer.username.take(2).uppercase()); sent = emptyList() }) { Text("Открыть канал", color = Green) }
                                        TextButton(onClick = { removing = peer }) { Text("Удалить доверие", color = Muted) }
                                    }
                                }
                            }
                            items(matches.filter { it.id !in trustedIds }, key = { "found-" + it.id }) { peer ->
                                Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(14.dp)) {
                                    Text("@" + peer.username, color = White, fontWeight = FontWeight.SemiBold)
                                    Text("Подпись устройства проверена", color = Green, fontSize = 11.sp)
                                    Text("Отпечаток ключа: " + peer.id.chunked(4).joinToString(" "), color = Muted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                    Text("Никнейм не подтверждает личность. Сравните ключи перед подключением.", color = Muted, fontSize = 11.sp)
                                    TextButton(onClick = { approving = peer }) { Text("Проверить и добавить") }
                                }
                            }
                        }
                    } else {
                        when(selected) {
                            1 -> LazyColumn { items(chats) { chat -> ChatRow(chat) { selectedChat = chat; sent = store.history(chat.name) } } }
                            2 -> EmptyPanel(Icons.Default.Folder, "Локальные файлы", "Здесь будут храниться фотографии и документы на устройстве.")
                            else -> SettingsPanel(user, onLogout)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().background(Panel).padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    NavItem(Icons.Default.ChatBubble, "Чаты", selected == 0) { selected = 0 }
                    NavItem(Icons.Default.People, "Контакты", selected == 1) { selected = 1 }
                    NavItem(Icons.Default.Folder, "Файлы", selected == 2) { selected = 2 }
                    NavItem(Icons.Default.Settings, "Профиль", selected == 3) { selected = 3 }
                }
            } else {
                val chat = selectedChat!!
                Row(Modifier.fillMaxWidth().background(Panel).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { selectedChat = null; message = "" }) { Icon(Icons.Default.ArrowBack, null, tint = White) }
                    Column(Modifier.weight(1f)) {
                        Text("@" + chat.name, fontWeight = FontWeight.SemiBold)
                        val online = nearby.any { it.id == chat.id }
                        Text(if (online) "Обнаружен рядом • проверка TLS при отправке" else "Не в сети • очередь сообщений", color = if (online) Green else Muted, fontSize = 11.sp)
                    }
                }
                val listState = rememberLazyListState()
                LaunchedEffect(sent.size) { if (sent.isNotEmpty()) listState.scrollToItem(sent.size) }
                LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), state = listState, verticalArrangement = Arrangement.Bottom, contentPadding = PaddingValues(vertical = 12.dp)) {
                    item {
                    Box(Modifier.fillMaxWidth().padding(bottom = 14.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Default.Lock, null, tint = Muted, modifier = Modifier.size(16.dp))
                            Text("ЛОКАЛЬНЫЙ АРХИВ // НАЧАЛО", color = Muted, fontSize = 9.sp, letterSpacing = 1.sp)
                            Text("Передача только после взаимной проверки ключей", color = Muted, fontSize = 10.sp)
                        }
                    }
                    }
                    items(sent, key = { it.id }) { MessageBubble(it) }
                }
                Row(Modifier.fillMaxWidth().background(Panel).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {}, enabled = false) { Icon(Icons.Default.AttachFile, "Прикрепить файл", tint = Muted) }
                    OutlinedTextField(value = message, onValueChange = { if (it.toByteArray(Charsets.UTF_8).size <= LanTransport.MAX_BYTES) message = it }, modifier = Modifier.weight(1f), placeholder = { Text("Сообщение…") }, singleLine = true, shape = RoundedCornerShape(24.dp), colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Line, focusedBorderColor = Cyan, unfocusedContainerColor = Bg, focusedContainerColor = Bg))
                    IconButton(enabled = !sending && message.isNotBlank(), onClick = {
                        val body = message
                        sending = true
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { runCatching { store.enqueue(chat.id, body) }.isSuccess }
                            if (ok) { if (message == body) message = ""; historyRevision++ }
                            else android.widget.Toast.makeText(context, "Не удалось сохранить сообщение", android.widget.Toast.LENGTH_SHORT).show()
                            sending = false
                        }
                    }) { Icon(Icons.Default.Send, "Отправить", tint = Green) }
                }
            }
        }
    }
    approving?.let { peer ->
        AlertDialog(onDismissRequest = { approving = null }, title = { Text("Проверка @" + peer.username) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Сравните весь отпечаток с отпечатком в профиле собеседника лично или по уже доверенному каналу. Совпадения ника недостаточно.")
                SelectionContainer { Text(peer.id.chunked(4).joinToString(" "), fontFamily = FontFamily.Monospace, fontSize = 13.sp) }
                if (trusted.any { it.username.equals(peer.username, true) && it.id != peer.id }) Text("Внимание: уже есть контакт с таким ником и другим ключом.", color = MaterialTheme.colorScheme.error)
            }
        }, confirmButton = {
            TextButton(onClick = {
                runCatching { trust.approve(peer) }.onSuccess { trusted = trust.list(); trustError = "" }.onFailure { trustError = "Не удалось сохранить контакт" }
                approving = null
            }) { Text("Отпечаток совпадает") }
        }, dismissButton = { TextButton(onClick = { approving = null }) { Text("Отмена") } })
    }
    removing?.let { peer ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text("Удалить доверие?") },
            text = { Text("Контакт @" + peer.username + " больше не будет считаться проверенным.") },
            confirmButton = { TextButton(onClick = {
                runCatching { trust.remove(peer.id) }.onSuccess { trusted = trust.list(); trustError = "" }.onFailure { trustError = "Не удалось удалить контакт" }
                removing = null
            }) { Text("Удалить") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Отмена") } })
    }
}

@Composable
private fun ChatRow(chat: Chat, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).background(Card, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) { Text(chat.symbol, color = Cyan, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(chat.name, color = White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(3.dp))
            Text(chat.message, color = Muted, fontSize = 11.sp, maxLines = 1)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(chat.time, color = Muted, fontSize = 9.sp)
            Spacer(Modifier.height(7.dp))
            if(chat.unread > 0) Box(Modifier.size(19.dp).background(Green, CircleShape), contentAlignment = Alignment.Center) { Text(chat.unread.toString(), color = Bg, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
            else Box(Modifier.size(7.dp).background(if(chat.online) Green else Line, CircleShape))
        }
    }
}

@Composable
private fun MessageBubble(message: LocalMessage) {
    val mine = message.outgoing
    val shape = if (mine) RoundedCornerShape(12.dp, 12.dp, 3.dp, 12.dp) else RoundedCornerShape(12.dp, 12.dp, 12.dp, 3.dp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Column(Modifier.padding(vertical = 4.dp).widthIn(max = 300.dp).background(if (mine) Color(0xFF20332E) else Panel, shape).border(1.dp, if (mine) Color(0xFF344C43) else Line, shape).padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(message.body, color = White, fontSize = 14.sp)
            Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(message.createdAt)), color = Muted, fontSize = 10.sp)
                if (mine) {
                    Icon(if (message.state == "delivered") Icons.Default.DoneAll else Icons.Default.Schedule, contentDescription = if (message.state == "delivered") "Доставлено" else "В очереди", tint = if (message.state == "delivered") Green else Muted, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

@Composable
private fun EmptyPanel(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(top = 70.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = Muted, modifier = Modifier.size(42.dp))
        Spacer(Modifier.height(12.dp))
        Text(title, color = White, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(subtitle, color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun SettingsPanel(user: org.json.JSONObject, onLogout: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("scp_appearance", android.content.Context.MODE_PRIVATE) }
    var weather by remember { mutableStateOf(prefs.getString("weather", "snow") ?: "snow") }
    var showKey by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }
    var fingerprint by remember(user.optString("id")) { mutableStateOf("Загрузка…") }
    LaunchedEffect(showKey) {
        if (showKey) fingerprint = withContext(Dispatchers.IO) {
            runCatching { PeerIdentity(user.getString("id")).fingerprint.chunked(4).joinToString(" ") }.getOrElse { "Ключ недоступен" }
        }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(8.dp)).border(1.dp, Line, RoundedCornerShape(8.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("FOUNDATION // PERSONNEL FILE", color = Muted, fontFamily = FontFamily.Monospace, fontSize = 10.sp, letterSpacing = 1.sp)
            HorizontalDivider(color = Line)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(64.dp).background(Bg, CircleShape).border(1.dp, Line, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.scp_logo), "SCP", tint = White, modifier = Modifier.size(44.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("@" + user.optString("username"), color = White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(user.optString("role").uppercase(), color = Green, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    Text("ЛОКАЛЬНЫЙ ДОПУСК L" + user.optInt("clearance_level", 1), color = Muted, fontSize = 10.sp)
                }
            }
            Text("SECURE • CONTAIN • PROTECT", color = Muted, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
        }
        Text("01 // БЕЗОПАСНОСТЬ", color = Muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(8.dp)).border(1.dp, Line, RoundedCornerShape(8.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Lock, null, tint = Green)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("Локальное хранилище", color = White, fontWeight = FontWeight.SemiBold)
                    Text("Текст сообщений • AES-256-GCM", color = Muted, fontSize = 11.sp)
                }
            }
            HorizontalDivider(color = Line)
            TextButton(onClick = { showKey = !showKey }, contentPadding = PaddingValues(0.dp)) {
                Text(if (showKey) "Скрыть отпечаток ключа" else "Проверка личности / отпечаток ключа", color = White)
            }
            if (showKey) {
                Text("Это публичный отпечаток, не пароль. Сравнивайте его с собеседником по доверенному каналу.", color = Muted, fontSize = 11.sp)
                SelectionContainer { Text(fingerprint, color = White, fontFamily = FontFamily.Monospace, fontSize = 12.sp) }
            }
        }
        Text("02 // ОФОРМЛЕНИЕ", color = Muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(8.dp)).border(1.dp, Line, RoundedCornerShape(8.dp)).padding(14.dp)) {
            Text("Погодные эффекты на входе", color = White, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf("snow" to "Снег", "rain" to "Дождь", "off" to "Выкл.").forEach { (mode, label) ->
                    TextButton(onClick = { weather = mode; prefs.edit().putString("weather", mode).apply() }) {
                        Text(label, color = if (weather == mode) Green else Muted)
                    }
                }
            }
        }
        Text("03 // СИСТЕМА", color = Muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(8.dp)).border(1.dp, Line, RoundedCornerShape(8.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Версия " + BuildConfig.VERSION_NAME, fontFamily = FontFamily.Monospace, color = White)
            Text("Локальная сеть • экспериментальный TLS-канал", color = Muted, fontSize = 12.sp)
        }
        OutlinedButton(onClick = { confirmLogout = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp)) {
            Icon(Icons.Default.ExitToApp, null)
            Spacer(Modifier.width(8.dp))
            Text("ЗАВЕРШИТЬ СЕАНС")
        }
    }
    if (confirmLogout) AlertDialog(onDismissRequest = { confirmLogout = false }, title = { Text("Завершить сеанс?") },
        text = { Text("Аккаунт и локальная история останутся на телефоне. Для повторного входа потребуется пароль.") },
        confirmButton = { TextButton(onClick = { confirmLogout = false; onLogout() }) { Text("Выйти") } },
        dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("Отмена") } })
}

@Composable
private fun NavItem(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.width(48.dp).height(32.dp).background(if (active) Color(0xFF263B34) else Color.Transparent, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = if(active) Green else Muted)
        }
        Text(label, color = if(active) Green else Muted, fontSize = 10.sp)
    }
}
