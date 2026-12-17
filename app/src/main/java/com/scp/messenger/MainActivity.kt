package com.scp.messenger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
                var account by remember { mutableStateOf<Pair<String, AuthResult>?>(null) }
                val current = account
                if (current == null) {
                    AuthScreen { origin, result -> account = origin to result }
                } else {
                    val user = current.second.user
                    val accountKey = java.security.MessageDigest.getInstance("SHA-256")
                        .digest((current.first + "\n" + user.getString("id")).toByteArray(Charsets.UTF_8))
                        .joinToString("") { "%02x".format(it.toInt() and 255) }
                    val store = remember(accountKey) { LocalStore(applicationContext, accountKey) }
                    DisposableEffect(store) { onDispose { store.close() } }
                    ScpApp(store, user) { account = null }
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

private data class Chat(val name: String, val message: String, val time: String, val online: Boolean, val unread: Int, val symbol: String)

@Composable
private fun ScpApp(store: LocalStore, user: org.json.JSONObject, onLogout: () -> Unit) {
    var selected by remember { mutableStateOf(0) }
    var selectedChat by remember { mutableStateOf<Chat?>(null) }
    var query by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var sent by remember { mutableStateOf(listOf<LocalMessage>()) }
    var showNewChat by remember { mutableStateOf(false) }
    var peers by remember { mutableStateOf(store.contacts()) }
    var newPeer by remember { mutableStateOf("") }
    val chats = peers.filter { it.contains(query, true) }.map { peer ->
        Chat(peer, store.history(peer).lastOrNull()?.body ?: "Локальный контакт", "", false, 0, peer.take(2).uppercase())
    }

    Surface(Modifier.fillMaxSize(), color = Bg) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
            if (selectedChat == null) Row(Modifier.fillMaxWidth().background(Panel).padding(horizontal = 18.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).background(Bg, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Text("S", color = White, fontSize = 25.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("SCP FOUNDATION", fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, fontFamily = FontFamily.Monospace)
                    Text("SECURE COMM CHANNEL", fontSize = 9.sp, color = Muted, letterSpacing = 1.sp)
                }
                IconButton(onClick = { selected = 3 }) { Icon(Icons.Default.Settings, "Настройки", tint = Muted) }
            }
            if (selectedChat == null) {
                Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                    Spacer(Modifier.height(22.dp))
                    Text(when(selected) { 1 -> "КОНТАКТЫ"; 2 -> "ФАЙЛЫ"; 3 -> "НАСТРОЙКИ"; else -> "СООБЩЕНИЯ" }, color = White, fontSize = 23.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    Text("УРОВЕНЬ ДОСТУПА  •  " + user.optInt("clearance_level", 1), color = Muted, fontSize = 10.sp, letterSpacing = 1.3.sp)
                    Spacer(Modifier.height(18.dp))
                    if (selected == 0) {
                        OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Поиск чатов", color = Muted) }, leadingIcon = { Icon(Icons.Default.Search, null, tint = Muted) }, singleLine = true, shape = RoundedCornerShape(12.dp), colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Line, focusedBorderColor = Cyan, unfocusedContainerColor = Panel, focusedContainerColor = Panel))
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).background(Green, CircleShape))
                            Spacer(Modifier.width(8.dp))
                            Text("ЗАЩИЩЁННЫЙ КАНАЛ НЕ ПОДКЛЮЧЁН", color = Muted, fontSize = 9.sp, letterSpacing = .7.sp)
                        }
                        Spacer(Modifier.height(10.dp))
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(chats) { chat -> ChatRow(chat) { selectedChat = chat; sent = store.history(chat.name) } }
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
                    IconButton(onClick = { selectedChat = null }) { Icon(Icons.Default.ArrowBack, null, tint = White) }
                    Column(Modifier.weight(1f)) {
                        Text(chat.name, fontWeight = FontWeight.SemiBold)
                        Text(if(chat.online) "В сети" else "P2P не подключён", color = if(chat.online) Green else Muted, fontSize = 11.sp)
                    }
                    Icon(Icons.Default.MoreVert, null, tint = Muted)
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.Bottom, contentPadding = PaddingValues(vertical = 12.dp)) {
                    item {
                    Box(Modifier.fillMaxWidth().padding(bottom = 14.dp), contentAlignment = Alignment.Center) {
                        Text("НАЧАЛО ЛОКАЛЬНОЙ ИСТОРИИ", color = Muted, fontSize = 9.sp, letterSpacing = 1.sp)
                    }
                    }
                    items(sent, key = { it.id }) { Bubble(it.body + if (it.state == "pending") "\nВ очереди" else "", it.outgoing) }
                }
                Row(Modifier.fillMaxWidth().background(Panel).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {}, enabled = false) { Icon(Icons.Default.AttachFile, "Прикрепить файл", tint = Muted) }
                    OutlinedTextField(value = message, onValueChange = { message = it }, modifier = Modifier.weight(1f), placeholder = { Text("Сообщение…") }, singleLine = true, shape = RoundedCornerShape(24.dp), colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Line, focusedBorderColor = Cyan, unfocusedContainerColor = Bg, focusedContainerColor = Bg))
                    IconButton(onClick = { if(message.isNotBlank()) { store.enqueue(chat.name, message); sent = store.history(chat.name); message = "" } }) { Icon(Icons.Default.Send, "Отправить", tint = Green) }
                }
            }
        }
    }
    if(showNewChat) AlertDialog(onDismissRequest = { showNewChat = false }, title = { Text("Новый локальный контакт") }, text = {
        OutlinedTextField(newPeer, { newPeer = it }, label = { Text("Никнейм") }, singleLine = true)
    }, confirmButton = {
        val name = newPeer.trim().removePrefix("@")
        TextButton(enabled = name.matches(Regex("[a-zA-Z0-9_]{3,32}")) && !name.equals(user.optString("username"), true), onClick = {
            store.addContact(name)
            peers = store.contacts()
            newPeer = ""
            showNewChat = false
        }) { Text("Добавить") }
    }, dismissButton = { TextButton(onClick = { showNewChat = false }) { Text("Отмена") } }, containerColor = Panel)
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.BottomEnd) {
        if(selectedChat == null && selected in 0..1) FloatingActionButton(onClick = { showNewChat = true }, modifier = Modifier.padding(end = 20.dp, bottom = 78.dp), containerColor = White, contentColor = Bg) { Icon(Icons.Default.Add, "Новый чат") }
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
private fun Bubble(text: String, mine: Boolean = true) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if(mine) Arrangement.End else Arrangement.Start) {
        Text(text, Modifier.padding(vertical = 4.dp).widthIn(max = 300.dp).background(if(mine) Color(0xFF263442) else Panel, RoundedCornerShape(14.dp)).padding(12.dp), color = White, fontSize = 13.sp)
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
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TextButton(onClick = onLogout) { Text("Выйти из аккаунта") }
        listOf("Профиль" to user.optString("username"), "Роль" to user.optString("role"), "Мой ID" to user.optString("id"), "Хранение" to "Локально на телефоне", "Сеть" to "P2P — в разработке", "Версия" to "0.1.0 Preview").forEach { (a,b) ->
            Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(14.dp)) {
                Text(a, color = Muted, fontSize = 10.sp)
                Spacer(Modifier.height(4.dp))
                Text(b, color = White, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun NavItem(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = if(active) White else Muted)
        Text(label, color = if(active) White else Muted, fontSize = 9.sp)
    }
}
