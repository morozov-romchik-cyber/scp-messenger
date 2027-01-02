package com.scp.messenger

import androidx.compose.ui.input.pointer.pointerInput

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.border
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.provider.OpenableColumns
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Bg = Color(0xff080a0d)
private val Panel = Color(0xFF13171C)
private val Card = Color(0xFF1F252E)
private val Line = Color(0xFF313843)
private val Muted = Color(0xFFB3BBC5)
private val White = Color.White
private val Green = Color.White
private val Cyan = Color.White

class MainActivity : ComponentActivity() {
    private var consentToken:String?=null
    private val shareResult=registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()){ result->
        val token=consentToken
        consentToken=null
        if(token!=null)LiveCall.share(token,if(result.resultCode==RESULT_OK)result.data else null)
    }
    fun ask995(){
        if(consentToken!=null || LiveCall.requesting)return
        consentToken=LiveCall.token995
        LiveCall.requesting=true
        runCatching {
            shareResult.launch(requireNotNull(getSystemService(android.media.projection.MediaProjectionManager::class.java)).createScreenCaptureIntent())
        }.onFailure { consentToken=null;LiveCall.requesting=false }
    }
    override fun onUserLeaveHint(){
        super.onUserLeaveHint()
        if(LiveCall.video && LiveCall.stage=="Соединено" && !LiveCall.requesting &&
            !isInPictureInPictureMode && packageManager.hasSystemFeature("android.software.picture_in_picture")){
            runCatching {
                LiveCall.pip=true
                if(!enterPictureInPictureMode(android.app.PictureInPictureParams.Builder()
                    .setAspectRatio(android.util.Rational(4,3)).build())) LiveCall.pip=false
            }.onFailure { LiveCall.pip=false }
        }
    }
    override fun onPictureInPictureModeChanged(active:Boolean,config:android.content.res.Configuration){
        super.onPictureInPictureModeChanged(active,config)
        LiveCall.pip=active
        if(!active)LiveCall.minimized=false
    }
    override fun onDestroy(){
        if(isFinishing && LiveCall.media998)LiveCall.end()
        super.onDestroy()
    }
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        ShareText.read(intent)
        MessageAlerts.tapped.value = intent.getStringExtra("peer")
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        if (savedInstanceState == null) MessageAlerts.tapped.value = intent.getStringExtra("peer")
        super.onCreate(savedInstanceState)
        if(savedInstanceState==null)ShareText.read(intent)
        enableEdgeToEdge(statusBarStyle=androidx.activity.SystemBarStyle.dark(android.graphics.Color.BLACK))
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        UiLanguage.load(applicationContext)
        WeatherSettings.load(applicationContext)
        setContent {
            ScpTheme {
                LaunchedEffect(LiveCall.pip,LiveCall.video){
                    if(LiveCall.pip && !LiveCall.video) moveTaskToBack(true)
                }
                val appearance = remember { applicationContext.getSharedPreferences("scp_appearance", android.content.Context.MODE_PRIVATE) }
                var weather by remember { mutableStateOf(appearance.getString("weather", "snow") ?: "snow") }
                val changeWeather: (String) -> Unit = { mode ->
                    if (mode in listOf("snow", "rain", "off")) { weather = mode; appearance.edit().putString("weather", mode).apply() }
                }
                val auth = remember { LocalAuth(applicationContext) }
                val locks=remember {applicationContext.getSharedPreferences("network_lock",android.content.Context.MODE_PRIVATE)}
                var limit by remember {mutableStateOf(locks.getLong("until",0L))}
                var account by remember { mutableStateOf<Pair<String, AuthResult>?>(null) }
                var loading111 by remember { mutableStateOf(limit==0L) }
                if(loading111){
                    LaunchedEffect(auth){
                        val restored=withContext(Dispatchers.IO){auth.restoreLogin()}
                        limit=locks.getLong("until",0L)
                        if(limit==0L)account=restored?.let{"local" to it}
                        loading111=false
                    }
                    Box(Modifier.fillMaxSize().background(Color.Black),contentAlignment=Alignment.Center){
                        CircularProgressIndicator(color=Color.White)
                    }
                    return@ScpTheme
                }
                val current = account
                if (current == null) {
                    if(limit!=0L)LockNotice(limit,locks.getString("uid","").orEmpty()){
                        if(limit==-2L)auth.leaveRemoved(locks.getString("uid","").orEmpty())
                        locks.edit().clear().apply();limit=0L
                    } else AuthScreen(weather = weather, onWeather = changeWeather) { origin, result ->
                        access(applicationContext,result.user.getString("id")).edit().remove("bio-login").apply()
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
                    androidx.compose.runtime.key(accountKey){
                    val store = remember(accountKey) { LocalStore(applicationContext, accountKey).apply { alertAccount = user.getString("id") } }
                    DisposableEffect(store) { onDispose { store.close() } }
                    val session = remember(accountKey) { RelaySession.connect(applicationContext,user.getString("id"),user.getString("username"),accountKey) }
                    val kicked by session.expelled.collectAsState()
                    LaunchedEffect(kicked){
                        if(kicked!=0L){
                            limit=if(kicked==ENDED_LOGIN)0L else kicked
                            runCatching {auth.logout()}
                            ShareText.publish(applicationContext,emptyList());ShareText.incoming=null
                            LiveCall.logout()
                            MessageAlerts.stop(applicationContext)
                            getSystemService(android.app.NotificationManager::class.java)?.cancelAll()
                            RelaySession.clear()
                            account=null
                        }
                    }
                    val logoutNow:()->Unit={
                        runCatching { auth.logout() }.onSuccess {
                            forgetLogin(applicationContext,session.uid)
                            store.alertAccount = null
                            ShareText.publish(applicationContext,emptyList());ShareText.incoming=null
                            LiveCall.logout()
                            RelaySession.clear()
                            MessageAlerts.stop(applicationContext)
                            getSystemService(android.app.NotificationManager::class.java)?.cancelAll()
                            account = null }.onFailure {
                            android.widget.Toast.makeText(applicationContext, "Не удалось завершить сеанс", android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                    val switchProfile:(Account103)->Unit={target->
                        if(account===current && session.expelled.value==0L && LiveCall.stage.isEmpty()){
                            runCatching{auth.switchTo(session.uid,target)}.onSuccess{next->
                                store.alertAccount=null
                                ShareText.publish(applicationContext,emptyList());ShareText.incoming=null
                                LiveCall.logout()
                                RelaySession.clear()
                                MessageAlerts.stop(applicationContext)
                                getSystemService(android.app.NotificationManager::class.java)?.cancelAll()
                                account="local" to next
                            }.onFailure{
                                android.widget.Toast.makeText(applicationContext,tr("Не удалось сменить аккаунт"),android.widget.Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                    if(kicked==0L)SessionGate(session.uid,logoutNow){
                        Design239(session.uid){LinkHost(session.uid,user,store){ScpApp(store,session,user,weather,changeWeather,logoutNow,switchProfile)}}
                    }
                    Unit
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
        primary = White, onPrimary = Bg, secondary = White, onSecondary = Bg, onBackground = White,
        onSurface = White, onSurfaceVariant = Muted
    ), typography = scpTypography(), content = content)
}

internal const val FAVORITES_ID = "local-favorites"

private data class Chat(val name: String, val id: String = "", val message: String, val time: String, val online: Boolean, val unread: Int, val symbol: String)

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun ScpApp(store: LocalStore, session: RelaySession, user: org.json.JSONObject, weather: String, onWeather: (String) -> Unit, onLogout: () -> Unit, switchProfile:(Account103)->Unit) {
    val lite500=LocalLite500.current
    var selected by remember { mutableStateOf(0) }
    var selectedChat by remember { mutableStateOf<Chat?>(null) }
    var query by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    val inbox991=remember(session.uid){Inbox991()}
    var sent by remember { mutableStateOf(listOf<LocalMessage>()) }
    var burst994 by remember{mutableStateOf("")}
    var actionItem by remember { mutableStateOf<LocalMessage?>(null) }
    var editingItem by remember { mutableStateOf<LocalMessage?>(null) }
    var savedDraft by remember { mutableStateOf("") }
    var profileTarget by remember { mutableStateOf<Chat?>(null) }
    var publicProfiles by remember { mutableStateOf<Map<String, PublicProfile>>(emptyMap()) }
    var pendingAttachment by remember { mutableStateOf<android.net.Uri?>(null) }
    var pendingAttachmentPeer by remember { mutableStateOf<String?>(null) }
    var attachmentCaption by remember { mutableStateOf("") }
    var pendingAttachmentName by remember { mutableStateOf("") }
    var selectionIds by remember { mutableStateOf(emptySet<String>()) }
    var replyItem by remember { mutableStateOf<LocalMessage?>(null) }
    var forwardItems by remember { mutableStateOf(emptyList<LocalMessage>()) }
    var deleteItems by remember { mutableStateOf(emptyList<LocalMessage>()) }
    var deleteEveryone by remember { mutableStateOf(false) }
    var actionBusy by remember { mutableStateOf(false) }
    if(LiveCall.pip){
        Video995(if(LiveCall.focus==3)0 else LiveCall.focus,Modifier.fillMaxSize())
        return
    }
    val composerFocus = remember { FocusRequester() }
    // Legacy locally typed contacts are unverified. Keep their history on disk but do not expose them as real accounts.
    val chats = emptyList<Chat>()
    val favorite = Chat(name = tr("Избранное"), id = FAVORITES_ID, message = tr("Личный архив"), time = "", online = false, unread = 0, symbol = "★")
    val scope = rememberCoroutineScope()
    var transport by remember { mutableStateOf<LanTransport?>(null) }
    val wakeRelay = session.wake
    val wakeLan122=remember(store){kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)}
    var onRelay by remember(store) { mutableStateOf(emptySet<String>()) }
    var points by remember(session.uid){ mutableStateOf<Long?>(null) }
    val ownBadge=remember(session.uid){mutableStateOf<org.json.JSONObject?>(null)}
    val badgeVisible=ownBadge.value!=null
    val earnedLevel=profileLevel(points?:0L,user)
    SideEffect {store.activeRank=earnedLevel}
    var historyRevision by remember { mutableStateOf(0) }
    val grants by session.xp260.collectAsState()
    val balance992 by session.credits260.collectAsState()
    val address992 by session.address992.collectAsState()
    var profileError992 by remember(session.uid){mutableStateOf("")}
    LaunchedEffect(session.uid,selected){
        if(selected==3){
            profileError992=""
            val reply=withContext(Dispatchers.IO){runCatching{personnel(session.uid,null,"foundation")}}
            reply.onSuccess{session.rewards260(it)}.onFailure{profileError992="Не удалось обновить баланс. Показаны последние данные."}
        }
    }
    LaunchedEffect(store,historyRevision,grants) {
        runCatching { withContext(Dispatchers.IO){store.experience()} }.onSuccess { points=it }
    }
    var sending by remember { mutableStateOf(false) }
    var storageError by remember { mutableStateOf("") }
    var localFiles by remember { mutableStateOf(emptyList<LocalMessage>()) }
    var filesError by remember { mutableStateOf("") }
    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    val context = LocalContext.current
    CallWindow(context,store,session,publicProfiles)
    val recoveryPrefs=remember(session.uid){access(context,session.uid)}
    var recovered259 by remember(session.uid){mutableStateOf(recoveryPrefs.getBoolean("recovered259",false))}
    if(recovered259)AlertDialog(onDismissRequest={},title={Text(tr("Доступ восстановлен"))},text={
        Column(Modifier.verticalScroll(rememberScrollState())){
            Text(tr("Локальная история сохранена. Если записей не хватает, выберите зашифрованную копию."))
            BackupPanel(session.uid,true)
        }
    },confirmButton={TextButton(onClick={
        recoveryPrefs.edit().remove("recovered259").apply()
        recovered259=false
    }){Text(tr("К чатам"))}})
    val announcement by session.announcement.collectAsState()
    if(announcement.isNotBlank())AlertDialog(onDismissRequest={session.announcement.value=""},title={ComplexAlert()},text={MessageText(announcement)},confirmButton={TextButton(onClick={session.announcement.value=""}){Text(tr("Принято"))}})
    val alerts = remember(store) { MessageAlerts.prefs(context,user.getString("id")) }
    val askAlerts = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (!allowed) android.widget.Toast.makeText(context,"Разрешить уведомления можно в настройках Android",android.widget.Toast.LENGTH_LONG).show()
    }
    LaunchedEffect(store) {
        if (android.os.Build.VERSION.SDK_INT >= 33 && !alerts.getBoolean("asked",false)) {
            alerts.edit().putBoolean("asked",true).apply()
            askAlerts.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    var resumed600 by remember{mutableStateOf(MessageAlerts.resumed)}
    var unread600 by remember(session.uid){mutableStateOf(emptyMap<String,Int>())}
    LaunchedEffect(historyRevision,selectedChat?.id,resumed600){
        if(resumed600 && selectedChat==null)withContext(Dispatchers.IO){runCatching{store.unread600()}}.onSuccess{unread600=it}
    }
    var arming119 by remember{mutableStateOf(false)}
    var recordMode by remember { mutableStateOf(1) }
    var videoPeer by remember { mutableStateOf<String?>(null) }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants.values.all { it }) videoPeer = selectedChat?.id
        else storageError = "Разрешите доступ к камере и микрофону"
    }
    fun beginVideo() {
        val permissions = arrayOf(android.Manifest.permission.CAMERA, android.Manifest.permission.RECORD_AUDIO)
        if (permissions.all { androidx.core.content.ContextCompat.checkSelfPermission(context, it) == android.content.pm.PackageManager.PERMISSION_GRANTED }) videoPeer = selectedChat?.id
        else cameraPermission.launch(permissions)
    }
    videoPeer?.let { peer ->
        RoundCameraDialog(onCancel = { videoPeer = null }, onVideo = { file ->
            videoPeer = null
            sending = true
            scope.launch {
                val result = withContext(Dispatchers.IO) { try { runCatching { store.saveVoice(peer, file, true) } } finally { file.delete() } }
                sending = false
                result.onSuccess { wakeRelay.trySend(Unit); historyRevision++ }.onFailure { storageError = "Не удалось сохранить видеосообщение" }
            }
        })
    }
    val voice = remember { VoiceRecorder(context.applicationContext) }
    var raised by remember{mutableStateOf(false)}
    var voicePeer by remember { mutableStateOf<String?>(null) }
    var voiceSeconds by remember { mutableStateOf(0) }
    var liveWave by remember { mutableStateOf(List(32) { 0f }) }
    LaunchedEffect(voicePeer) {
        liveWave = List(32) { 0f }
        while (voicePeer != null) {
            delay(100)
            liveWave = liveWave.drop(1) + (voice.amplitude() / 32767f).coerceIn(0f, 1f)
        }
    }
    var playingVoice by remember { mutableStateOf<String?>(null) }
    val player = remember { VoicePlayer() }
    var voicePaused by remember { mutableStateOf(false) }
    var voicePosition by remember { mutableStateOf(0) }
    var voiceDuration by remember { mutableStateOf(0) }
    val knownDurations = remember { mutableStateMapOf<String, Int>() }
    LaunchedEffect(playingVoice) {
        voicePosition = 0
        voiceDuration = player.duration()
        val id = playingVoice
        if (id != null) {
            knownDurations[id] = voiceDuration
            while (playingVoice == id) {
                voicePosition = player.position()
                delay(100)
            }
        }
    }
    DisposableEffect(voice, player) { onDispose { voice.cancel(); player.stop() } }
    fun beginVoice() {
        raised=false
        val peer = selectedChat?.id ?: return
        runCatching { voice.start(context.getSharedPreferences("scp_presence_"+session.uid,0).getInt("mic",-1)) }.onSuccess { voicePeer = peer; voiceSeconds = 0 }.onFailure { storageError = "Не удалось начать запись" }
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) beginVoice() else storageError = "Разрешите доступ к микрофону"
    }
    fun finishVoice() {
        val peer = voicePeer ?: return
        voicePeer = null
        raised=false
        val file = runCatching { voice.finish() }.getOrElse { storageError = "Запись слишком короткая"; return }
        sending = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { try { runCatching { store.saveVoice(peer, file) } } finally { file.delete() } }
            sending = false
            result.onSuccess { wakeRelay.trySend(Unit); historyRevision++ }.onFailure { storageError = "Не удалось сохранить голосовое сообщение" }
        }
    }
    LaunchedEffect(voicePeer) {
        while (voicePeer != null) {
            delay(1000)
            voiceSeconds++
            if (voiceSeconds >= 300){if(raised){voice.cancel();voicePeer=null;raised=false}else finishVoice()}
        }
    }
    LaunchedEffect(selectedChat?.id) {
        if (voicePeer != null && voicePeer != selectedChat?.id) { voice.cancel(); voicePeer = null }
        player.stop(); playingVoice = null
    }
    LaunchedEffect(store){
        val date=user.optLong("createdAt")
        if(date in 1000000000000L..System.currentTimeMillis())ProfileAppearance(context,session.uid).registered(date)
    }
    val wallpaper = remember { ChatWallpaper(context.applicationContext) }
    var customWallpaper by remember { mutableStateOf<ImageBitmap?>(null) }
    var wallpaperError by remember { mutableStateOf("") }
    var wallpaperBusy by remember { mutableStateOf(false) }
    LaunchedEffect(wallpaper) {
        customWallpaper = withContext(Dispatchers.IO) { runCatching { wallpaper.load()?.asImageBitmap() }.getOrNull() }
    }
    val wallpaperPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !wallpaperBusy) {
            wallpaperBusy = true
            scope.launch {
                val result = withContext(Dispatchers.IO) { runCatching { wallpaper.save(uri).asImageBitmap() } }
                result.onSuccess { customWallpaper = it; wallpaperError = "" }.onFailure { wallpaperError = "Не удалось загрузить фон" }
                wallpaperBusy = false
            }
        }
    }
    var attachTarget by remember { mutableStateOf<String?>(null) }
    var exportTarget by remember { mutableStateOf<LocalMessage?>(null) }

    val attachmentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val peer = attachTarget
        attachTarget = null
        if(uri != null && peer != null && selectedChat?.id == peer) {
            pendingAttachment = uri
            pendingAttachmentPeer = peer
            attachmentCaption = message
            pendingAttachmentName = runCatching {
                context.contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { if(it.moveToFirst()) it.getString(0) else null }
            }.getOrNull() ?: "attachment"
        }
    }
    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val item = exportTarget
        exportTarget = null
        if (uri != null && item != null) scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching {
                context.contentResolver.openOutputStream(uri, "wt")?.use { store.writeAttachment(item, it) } ?: error("Файл недоступен")
            } }
            result.onSuccess { android.widget.Toast.makeText(context, "Файл сохранён", android.widget.Toast.LENGTH_SHORT).show() }.onFailure { storageError = "Не удалось экспортировать файл" }
        }
    }
    var roundSource by remember { mutableStateOf<android.media.MediaDataSource?>(null) }
    var roundItem by remember { mutableStateOf<LocalMessage?>(null) }
    var roundAnchor by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var roundScroll by remember { mutableStateOf<androidx.compose.foundation.lazy.LazyListState?>(null) }
    LaunchedEffect(videoPeer){if(videoPeer!=null){roundSource=null;roundItem=null;roundAnchor=null}}
    fun openOrExport(item: LocalMessage) {
        if (item.state in setOf("offered","download_unavailable")) {
            scope.launch {
                val result = withContext(Dispatchers.IO) { runCatching { store.requestDownload(item) } }
                result.onSuccess { wakeLan122.trySend(Unit); wakeRelay.trySend(Unit); historyRevision++ }.onFailure { storageError = "Не удалось запросить файл" }
            }
            return
        }
        if (item.state == "download_requested") return
        if (item.body.matches(Regex("round-[0-9]+[.]mp4")) && !item.linked) {
            scope.launch {
                val result = withContext(Dispatchers.IO) { runCatching {
                    store.roundSource118(item)
                } }
                result.onSuccess { player.stop(); playingVoice = null; roundAnchor=null;roundItem=item;roundSource = it }.onFailure { storageError = "Видео недоступно" }
            }
            return
        }
        if (item.body.matches(Regex("voice-[0-9]+[.]m4a")) && !item.linked) {
            if (playingVoice == item.id) { voicePaused = player.togglePause(); return }
            scope.launch {
                val result = withContext(Dispatchers.IO) { runCatching {
                    require(item.size in 1..8_000_000L)
                    val output = java.io.ByteArrayOutputStream()
                    store.writeAttachment(item, output)
                    output.toByteArray()
                } }
                result.onSuccess { bytes ->
                    runCatching { player.play(bytes,context.getSharedPreferences("appearance-"+session.uid,0).getFloat("pitch-d-"+item.peer,1f)) { playingVoice = null } }.onSuccess { voicePaused = false; playingVoice = item.id }.onFailure { storageError = "Не удалось воспроизвести запись" }
                }.onFailure { storageError = "Запись недоступна" }
            }
            return
        }
        if (!item.linked) {
            exportTarget = item
            exportPicker.launch(item.body)
            return
        }
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { store.originalUri(item) } }
            result.onSuccess { uri ->
                runCatching {
                    val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, context.contentResolver.getType(uri) ?: "application/octet-stream")
                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(intent)
                }.onFailure { android.widget.Toast.makeText(context, "Нет приложения для открытия файла", android.widget.Toast.LENGTH_LONG).show() }
            }.onFailure {
                android.widget.Toast.makeText(context, "Оригинал файла недоступен или изменён", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }
    val trust = remember(user.getString("id")) { TrustedPeers(context, user.getString("id")) }
    var trusted by remember(trust) { mutableStateOf(trust.list()) }
    var removing by remember { mutableStateOf<TrustedPeer?>(null) }
    var trustError by remember { mutableStateOf("") }
    var nearby by remember { mutableStateOf(emptyList<NearbyPeer>()) }
    var networkStatus by remember { mutableStateOf("Локальная сеть не подключена") }
    val bans by session.bans.collectAsState()
    var globalOnline by remember { mutableStateOf(emptySet<String>()) }
    var globalRequests by remember { mutableStateOf(emptyList<DirectoryEntry>()) }
    var globalTransportStatus by remember { mutableStateOf("") }
    var globalPeerStatuses by remember { mutableStateOf(emptyMap<String,String>()) }
    val presencePrefs = remember(context, user.optString("id")) { context.getSharedPreferences("scp_presence_" + user.optString("id"), android.content.Context.MODE_PRIVATE) }
    LaunchedEffect(presencePrefs){presencePrefs.edit().remove("visible").apply()}
    DisposableEffect(user.optString("id"), context) {
        val owner = context as? androidx.lifecycle.LifecycleOwner
        var discovery: NearbyDiscovery? = null
        fun start() {
            MessageAlerts.visible = true
            session.hold(true,true)
            MessageAlerts.start(context,user.getString("id"))
            trusted = trust.list()
            historyRevision++
            if (transport == null) transport = LanTransport(user.getString("id"), trust, store, { store.myProfile(user.getString("username")) }) { mainHandler.post { historyRevision++ } }.also { it.start() }
            if (discovery == null) discovery = NearbyDiscovery(context, user.getString("id"), user.getString("username"),
                { nearby = it }, { networkStatus = it }, { true }).also { it.start() }
        }
        fun stop() {
            MessageAlerts.visible = false
            LiveCall.stopMedia()
            session.hold(true,false)
            transport?.close()
            transport = null
            discovery?.close()
            discovery = null
            nearby = emptyList()
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {MessageAlerts.resumed=true;resumed600=true}
                Lifecycle.Event.ON_PAUSE -> {MessageAlerts.resumed=false;resumed600=false}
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
    val tapped = MessageAlerts.tapped.value
    LaunchedEffect(tapped,store) {
        if (tapped != null) {
            MessageAlerts.tapped.value = null
            if(tapped==LiveCall.contact115 && LiveCall.minimized && selectedChat?.id!=tapped){
                editingItem=null;replyItem=null;actionItem=null;selectionIds=emptySet();profileTarget=null
            }
            if(tapped.startsWith("room-")) {
                selectedChat=null
                selected=0
                MessageAlerts.groupTap.value=tapped
            }
            val peer = trust.list().find { it.id == tapped }
            if (peer != null && selectedChat?.id != peer.id) {
                sent = emptyList()
                message = ""
                selectedChat = Chat(peer.username,peer.id,"","",false,0,peer.username.take(2).uppercase())
            }
        }
    }
    val chatsScroll = rememberLazyListState()
    val contactsScroll = rememberLazyListState()

    val globalDirectory = remember { DirectoryClient() }
    var globalResult by remember { mutableStateOf<DirectoryEntry?>(null) }
    var globalStatus by remember { mutableStateOf("") }
    val search = if (selected == 1) query.trim().removePrefix("@") else ""
    LaunchedEffect(search, selected) { globalResult = null; globalStatus = "" }
    val matches = remember(nearby, search) { nearby.filter { search.isNotBlank() && it.username.contains(search, ignoreCase = true) } }
    val shownTrusted = remember(trusted, search) { trusted.filter { search.isBlank() || it.username.contains(search, ignoreCase = true) } }
    val trustedIds = trusted.map { it.id }.toSet()
    LaunchedEffect(selected, historyRevision) {
        if (selected == 2) {
            val result = withContext(Dispatchers.IO) { runCatching { store.files() } }
            result.onSuccess { localFiles = it; filesError = "" }.onFailure { filesError = "Не удалось открыть список файлов" }
        }
    }
    val activeChatId = selectedChat?.id
    val deck=remember(session.uid,activeChatId){ChatDeck(context,session.uid,activeChatId.orEmpty())}
    val hiddenChats=remember(session.uid){mutableStateMapOf<String,Boolean>()}
    LaunchedEffect(trusted,historyRevision,activeChatId){
        for(peer in trusted){
            val k="removed-"+peer.id
            if(deck.prefs.getBoolean(k,false)){
                val empty=withContext(Dispatchers.IO){!store.hasHistory700(peer.id)}
                if(!empty||activeChatId==peer.id)deck.prefs.edit().remove(k).apply()
                hiddenChats[peer.id]=empty && activeChatId!=peer.id
            }
        }
    }
    val shelves=remember(session.uid){context.getSharedPreferences("folders-"+session.uid,0)}
    var archived by remember(session.uid){mutableStateOf(false)}
    var planning by remember(activeChatId){mutableStateOf(false)}
    var previous by remember(activeChatId){mutableStateOf<LocalMessage?>(null)}
    val savedDrafts by produceState(emptySet<String>(),store,activeChatId){
        value=withContext(Dispatchers.IO){runCatching{store.draftIds()}.getOrDefault(emptySet())}
    }
    var folder by remember(session.uid){mutableStateOf("")}
    var layoutRevision by remember{mutableIntStateOf(0)}
    var organizing by remember{mutableStateOf("")}
    var stickerPanel by remember(activeChatId){mutableStateOf(false)}
    var tools by remember(activeChatId){mutableStateOf(false)}
    var mask by remember(activeChatId){mutableStateOf(false)}
    var sticker by remember(activeChatId){mutableStateOf(false)}
    var lifetime by remember(activeChatId){mutableLongStateOf(0L)}
    var photoMask by remember(pendingAttachment){mutableStateOf(false)}
    val drafts=remember(store){mutableStateMapOf<String,String>()}
    val writes=remember(store){kotlinx.coroutines.channels.Channel<Pair<String,String>>(kotlinx.coroutines.channels.Channel.UNLIMITED)}
    LaunchedEffect(store){
        for((peer,text) in writes){
            if(drafts[peer]!=text)continue
            delay(110L)
            if(drafts[peer]!=text)continue
            val saved=withContext(Dispatchers.IO){runCatching{store.saveDraft(peer,text)}}
            if(saved.isFailure)storageError="Черновик не сохранён"
        }
    }
    fun draft(peer:String,text:String){
        if(selectedChat?.id==peer)shelves.edit().putBoolean("hide-$peer",text.isNotEmpty() && mask).putBoolean("sticker-$peer",text.isNotEmpty() && sticker).putLong("ttl-$peer",if(text.isEmpty())0L else lifetime).apply()
        drafts[peer]=text
        writes.trySend(peer to text)
    }
    LaunchedEffect(activeChatId){
        val peer=activeChatId?:return@LaunchedEffect
        mask=shelves.getBoolean("hide-$peer",false)
        sticker=shelves.getBoolean("sticker-$peer",false)
        lifetime=shelves.getLong("ttl-$peer",0L)
        val restored=drafts[peer]?:withContext(Dispatchers.IO){runCatching{store.draft(peer)}.getOrDefault("")}
        if(selectedChat?.id==peer && editingItem==null && message.isEmpty()){
            message=drafts[peer]?:restored
            if(message.isEmpty()){mask=false;sticker=false;lifetime=0L}
        }
    }
    LaunchedEffect(store){
        while(true){
            if(withContext(Dispatchers.IO){runCatching{store.expireNotes()}.getOrDefault(false)})historyRevision++
            delay(1000L)
        }
    }
    if(organizing.isNotEmpty()){
        val peer=organizing
        var name by remember(peer){mutableStateOf(shelves.getString("folder-$peer","").orEmpty())}
        var archive by remember(peer){mutableStateOf(shelves.getBoolean("archive-$peer",false))}
        var pinned by remember(peer){mutableStateOf(shelves.getBoolean("pin-$peer",false))}
        AlertDialog(onDismissRequest={organizing=""},title={Text(tr("Организация чата"))},text={Column{
            FilterChip(archive,{archive=!archive},{Text(if(archive)"В архиве" else "В архив")})
            FilterChip(pinned,{pinned=!pinned},{Text(if(pinned)"Закреплено" else "Закрепить")})
            OutlinedTextField(name,{name=it.take(24)},singleLine=true,label={Text(tr("Папка"))})
            val existing=trusted.mapNotNull{shelves.getString("folder-"+it.id,null)}.filter{it.isNotBlank()}.distinct()
            if(existing.isNotEmpty())androidx.compose.foundation.lazy.LazyRow(horizontalArrangement=Arrangement.spacedBy(5.dp)){
                items(existing){f->FilterChip(name==f,{name=if(name==f)"" else f},{Text(f)})}
            }
            Text(tr("Одинаковые названия объединяют чаты. Очистите поле, чтобы убрать чат из папки."),fontSize=12.sp)
        }},confirmButton={TextButton(onClick={
            shelves.edit().putBoolean("archive-$peer",archive).putBoolean("pin-$peer",pinned).putString("folder-$peer",name.trim()).apply()
            layoutRevision++;folder="";organizing=""
        }){Text(tr("Сохранить"))}},dismissButton={TextButton(onClick={organizing=""}){Text(tr("Отмена"))}})
    }
    LaunchedEffect(activeChatId) {
        if (activeChatId != null && activeChatId != FAVORITES_ID) session.profile(activeChatId)
    }
    LaunchedEffect(activeChatId) { selectionIds = emptySet(); replyItem = null; actionItem = null; editingItem = null; pendingAttachment = null; pendingAttachmentPeer = null }
    LaunchedEffect(replyItem?.id, editingItem?.id) { if(replyItem != null || editingItem != null) composerFocus.requestFocus() }
    fun cancelEditing() { editingItem = null; message = savedDraft; savedDraft = "" }
    var profilePollAt = remember { mutableMapOf<String,Long>() }
    val selectedItems = sent.filter { it.id in selectionIds }
    fun toggleSelection(item: LocalMessage) { selectionIds = if (item.id in selectionIds) selectionIds - item.id else selectionIds + item.id }
    fun runMessageAction(work: () -> Unit) {
        if (actionBusy) return
        actionBusy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { work() } }
            historyRevision++
            actionBusy = false
            result.onSuccess { wakeRelay.trySend(Unit); selectionIds = emptySet(); actionItem = null; forwardItems = emptyList(); deleteItems = emptyList() }
                .onFailure { android.widget.Toast.makeText(context, it.message?.take(160) ?: "Не удалось выполнить действие", android.widget.Toast.LENGTH_LONG).show() }
        }
    }
    LaunchedEffect(transport) {
        val channel = transport ?: return@LaunchedEffect
        while (true) {
            val known700=trusted.map{it.id}.toSet()
            val available = nearby.filter { it.id in known700 }
            for (peer in available) {
                val updated = withContext(Dispatchers.IO) {
                    runCatching { store.pending(peer.id).filterNot{it.isStory124()}.take(5).count { channel.send(peer, it) } + store.downloads(peer.id).take(1).count { channel.download(peer,it) } }.getOrDefault(0)
                }
                if (updated > 0) historyRevision++
                val now=android.os.SystemClock.elapsedRealtime()
                if(now-(profilePollAt[peer.id] ?: -30000L)>=15000L) {
                    profilePollAt[peer.id]=now
                    val profile=withContext(Dispatchers.IO){channel.fetchProfile(peer)}
                    if(profile!=null && trusted.any{it.id==peer.id}) publicProfiles=publicProfiles+(peer.id to profile)
                }
            }
            kotlinx.coroutines.withTimeoutOrNull(3000L){wakeLan122.receive()}
        }
    }
    var typingDeadlines by remember(session) { mutableStateOf(emptyMap<String,Long>()) }
    var typingPeers by remember(session) { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(typingDeadlines) {
        while (true) {
            val now = android.os.SystemClock.elapsedRealtime()
            val pending = typingDeadlines.filterValues { it > now }
            typingPeers = pending.keys.toSet()
            val next = pending.values.minOrNull() ?: break
            delay((next - now).coerceAtLeast(1L))
        }
    }
    LaunchedEffect(session) {
        var seen = -1L
        session.view.collect { state ->
            onRelay = state.accepted
            globalOnline = state.online
            globalRequests = state.requests
            globalPeerStatuses = state.statuses
            globalTransportStatus = state.status
            typingDeadlines = state.typing
            if (state.profiles.isNotEmpty()) publicProfiles = publicProfiles + state.profiles
            if (seen != state.revision) {
                seen = state.revision
                trusted = trust.list()
                historyRevision++
            }
        }
    }
    // Both discovery paths validate public keys before presenting a result.
    fun startConversation(peer: TrustedPeer) {
        if (trusted.any { it.id != peer.id && it.username.equals(peer.username, true) }) {
            trustError = "У сохранённого контакта другой ключ. Свяжитесь с другом и уточните, менял ли он устройство."
            return
        }
        runCatching { trust.approveIdentity(peer) }.onSuccess {
            trusted = trust.list()
            trustError = ""
            message = ""
            sent = emptyList()
            selectedChat = Chat(name = peer.username, id = peer.id, message = "", time = "",
                online = peer.id in globalOnline || nearby.any { it.id == peer.id },
                unread = 0, symbol = peer.username.take(2).uppercase())
        }.onFailure { trustError = "Не удалось открыть чат" }
    }
    BackHandler(selectedChat != null) { if(editingItem != null) cancelEditing() else if(selectionIds.isNotEmpty()) selectionIds = emptySet() else { selectedChat = null; message = ""; replyItem = null } }

    if(activeChatId!=null && LockedChat(session.uid,deck.key){
        selectedChat=null;profileTarget=null;actionItem=null;message="";selectionIds=emptySet();replyItem=null;editingItem=null
    })return
    LaunchedEffect(activeChatId, historyRevision,LiveCall.logRevision) {
        if (activeChatId != null) {
            val result = withContext(Dispatchers.IO) { runCatching { store.history(activeChatId) } }
            result.onSuccess { sent = it; selectionIds = selectionIds.intersect(it.map { m -> m.id }.toSet()); storageError = "" }.onFailure { storageError = "Не удалось открыть историю (" + it.javaClass.simpleName + ")" }
        }
    }
    DisposableEffect(selectedChat?.id) {
        MessageAlerts.openPeer = selectedChat?.id
        selectedChat?.let { context.getSystemService(android.app.NotificationManager::class.java)?.cancel(it.id,1) }
        onDispose { MessageAlerts.openPeer = null }
    }
    if(activeChatId!=null && deck.page=="pinlock")PinForm(session.uid,deck.key,true,{deck.page="";historyRevision++},{deck.page=""})
    var options by remember{mutableIntStateOf(0)}
    var revisionLook by remember{mutableIntStateOf(0)}
    val sharing=remember(revisionLook){presencePrefs.getBoolean("share",false)}
    LaunchedEffect(activeChatId,trusted,sharing){
        val ids=presencePrefs.getString("recentShare","").orEmpty().split(",")
        val recent=(listOfNotNull(activeChatId)+ids).distinct().mapNotNull{id->trusted.find{it.id==id}}.take(4)
        val packed=recent.joinToString(","){it.id}
        if(packed!=ids.joinToString(","))presencePrefs.edit().putString("recentShare",packed).apply()
        withContext(Dispatchers.IO){ShareText.publish(context,if(sharing)recent.map{it.id to it.username}else emptyList())}
    }
    ShareText.incoming?.let{(shortcut,shared)->
        val contacts=trusted.filter{shortcut.isEmpty() || it.id==shortcut}
        val fits=shared.toByteArray().size<=LanTransport.MAX_BYTES
        AlertDialog(onDismissRequest={ShareText.incoming=null},title={Text(tr("Поделиться текстом"))},text={
            Column(Modifier.verticalScroll(rememberScrollState())){
                Text(shared.take(500)+(if(shared.length>500)"…" else ""))
                if(!fits)Text(tr("Слишком длинное сообщение"))
                if(contacts.isEmpty())Text(tr("Нет доступных контактов"))
                contacts.forEach{recipient->
                    TextButton(enabled=fits && !sending,onClick={
                        ShareText.incoming=null
                        scope.launch{
                            val result=withContext(Dispatchers.IO){runCatching{store.enqueue(recipient.id,shared)}}
                            result.onSuccess{wakeRelay.trySend(Unit);historyRevision++;MessageAlerts.tapped.value=recipient.id}
                                .onFailure{android.widget.Toast.makeText(context,"Не удалось отправить",0).show()}
                        }
                    }){Text("Отправить @"+recipient.username)}
                }
            }
        },confirmButton={TextButton(onClick={ShareText.incoming=null}){Text(tr("Отмена"))}})
    }
    val look=lookupLook(revisionLook,presencePrefs)
    if(options==6)FoundationHub(session.uid,user.optString("username"),store,presencePrefs,historyRevision,{revisionLook++},{options=0})
    if(options==4 || options==5)ChatOptions(session.uid,revisionLook,options,presencePrefs,look,{it.apply();revisionLook++;if(options==4)wakeRelay.trySend(Unit)},{wallpaperPicker.launch(arrayOf("image/*"))},{options=0})
    val focus=((voicePeer!=null || videoPeer!=null) && presencePrefs.getBoolean("recordFocus",true)) ||
        ((playingVoice!=null && !voicePaused || roundSource!=null) && presencePrefs.getBoolean("playFocus",false))
    DisposableEffect(focus){
        val audio=context.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
        val listener=android.media.AudioManager.OnAudioFocusChangeListener{}
        if(focus)audio.requestAudioFocus(listener,3,2)
        onDispose{if(focus)audio.abandonAudioFocus(listener)}
    }
    if(activeChatId!=null && LiveCall.stage.isEmpty()){
        androidx.compose.runtime.key(activeChatId,revisionLook){
            EarControl(player,presencePrefs.getBoolean("ear",false),presencePrefs.getBoolean("speak",false),playingVoice,{
                if(voicePeer==null && videoPeer==null && playingVoice==null && editingItem==null && message.isBlank() && !sending && !tools && profileTarget==null){
                    beginVoice();raised=voicePeer!=null
                }
            },{
                if(raised){voice.cancel();voicePeer=null;raised=false}
            })
        }
    }
    var swipeDelete by remember{mutableStateOf("")}
    LaunchedEffect(activeChatId,swipeDelete){
        if(swipeDelete.isNotEmpty() && swipeDelete==activeChatId){deck.page="Удалить чат";swipeDelete=""}
    }
    val drawer=rememberDrawerState(DrawerValue.Closed)
    BackHandler(drawer.isOpen){scope.launch{drawer.close()}}
    CompositionLocalProvider(LocalChatLook provides look){
    ModalNavigationDrawer(drawerState=drawer,gesturesEnabled=drawer.isOpen,drawerContent={
        ModalDrawerSheet(modifier=Modifier.width(300.dp).verticalScroll(rememberScrollState()),drawerContainerColor=MaterialTheme.colorScheme.background,drawerContentColor=White){
            if(drawer.isOpen || drawer.targetValue==DrawerValue.Open){
                val appearance=remember(session.uid){ProfileAppearance(context,session.uid)}
                val photo by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null,session.uid){
                    value=withContext(Dispatchers.IO){runCatching{appearance.loadAvatar()?.asImageBitmap()}.getOrNull()}
                }
                val accent=MaterialTheme.colorScheme.primary
                val profile by produceState(Showcase(),session.uid){
                    value=withContext(Dispatchers.Default){Showcase.parse(appearance.extras())}
                }
                Column(Modifier.fillMaxWidth().background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(MaterialTheme.colorScheme.surface,Color.Black))).padding(20.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Portrait(photo,profile,68)
                        Spacer(Modifier.weight(1f))
                        Text("L$earnedLevel",Modifier.background(accent,RoundedCornerShape(10.dp)).padding(horizontal=12.dp,vertical=6.dp),color=Color.Black,fontWeight=FontWeight.Bold)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(appearance.name(user.optString("username"))+" "+profile.emoji,fontSize=20.sp,maxLines=2)
                    Text("@"+user.optString("username"),color=accent,fontSize=14.sp)
                    Spacer(Modifier.height(10.dp))
                    Text((points?:0L).toString()+" XP   /   SCP FOUNDATION",color=Muted,fontSize=11.sp,letterSpacing=1.sp)
                }
                Accounts103(session.uid,voicePeer!=null || videoPeer!=null,switchProfile)
                listOf(Triple(3,"Мой профиль",Icons.Default.Person),Triple(0,"Чаты",Icons.Default.ChatBubble),
                    Triple(1,"Контакты",Icons.Default.People),Triple(2,"Данные и память",Icons.Default.Folder),Triple(6,"Фонд SCP",Icons.Default.Star),Triple(5,"Настройки чатов",Icons.Default.Settings),Triple(4,"Конфиденциальность",Icons.Default.Lock)).forEach{(n,label,icon)->
                    if(n==6)HorizontalDivider(Modifier.padding(horizontal=18.dp,vertical=10.dp),color=Line)
                    NavigationDrawerItem(modifier=Modifier.padding(horizontal=10.dp,vertical=2.dp).press239(),shape=RoundedCornerShape(16.dp),label={Text(tr(label))},selected=selected==n,icon={Icon(icon,null,tint=if(selected==n)accent else Muted)},onClick={
                        if(n>=4)options=n else selected=n;query="";scope.launch{drawer.close()}
                    })
                }
            }
        }
    }){
    Surface(Modifier.fillMaxSize(), color = Bg) {
        Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = selectedChat,
            contentKey = { it?.id },
            modifier = Modifier.fillMaxSize().clipToBounds(),
            transitionSpec = {
                val direction = if (targetState != null) 1 else -1
                (slideInHorizontally(tween(if(look.motion && !lite500)255 else 0)) { it * direction / 2 } + androidx.compose.animation.fadeIn(tween(if(look.motion && !lite500)195 else 0))) togetherWith
                    (slideOutHorizontally(tween(if(look.motion && !lite500)230 else 0)) { -it * direction / 3 } + androidx.compose.animation.fadeOut(tween(if(look.motion && !lite500)165 else 0)))
            },
            label = "chat-screen-slide"
        ) { screenChat ->
        Column(Modifier.fillMaxSize().background(Bg).windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)).imePadding()) {
            if(LiveCall.minimized && !LiveCall.video)Row{
                TextButton(onClick={LiveCall.minimized=false}){Text("↗ Звонок · @"+LiveCall.label)}
                TextButton(onClick={LiveCall.end()}){Text(tr("Завершить"))}
            }
            if(LiveCall.direct && LiveCall.stage=="Соединено") {
                TextButton(onClick={LiveCall.end()}) { Text("Данные P2P с @"+LiveCall.label+" • Отключить",color=White) }
            }
            if (screenChat == null) Row(Modifier.fillMaxWidth().background(if(selected==0)Color(0xff000000) else MaterialTheme.colorScheme.surface).padding(horizontal = 8.dp, vertical = if(selected==0)4.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick={scope.launch{drawer.open()}},modifier=Modifier.size(48.dp).press239().background(Bg,RoundedCornerShape(12.dp))) {
                    Icon(painterResource(R.drawable.scp_logo), contentDescription = "Открыть меню", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    if(selected==0)Text("SCP  //  COMMS    •    L$earnedLevel",fontFamily=FontFamily.Monospace,fontSize=10.sp,letterSpacing=1.sp,color=Color(0xff8fe1c5),maxLines=1) else Text("SCP   /   MESSENGER",fontFamily=FontFamily.Monospace,fontSize=10.sp,letterSpacing=1.6.sp,color=MaterialTheme.colorScheme.primary)
                    Text(listOf(tr("Сообщения"),tr("Контакты"),tr("Файлы"),tr("Мой профиль"))[selected],fontSize=22.sp,fontWeight=FontWeight.Bold,maxLines=1)
                }
                IconButton(onClick={options=6}){Icon(Icons.Default.Star,"Фонд SCP")}
                PersonnelPanel(session.uid,localStaff=hasLocalPost(user))
            }
            if (screenChat == null) {
                AnimatedContent(
                    targetState = selected,
                    modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
                    transitionSpec = {
                        val direction = if (targetState > initialState) 1 else -1
                        (slideInHorizontally(tween(if(look.motion && !lite500)210 else 0)) { it * direction / 5 } + androidx.compose.animation.fadeIn(tween(if(look.motion && !lite500)180 else 0))) togetherWith
                            (slideOutHorizontally(tween(if(look.motion && !lite500)180 else 0)) { -it * direction / 5 } + androidx.compose.animation.fadeOut(tween(if(look.motion && !lite500)130 else 0)))
                    },
                    label = "main-tab-slide"
                ) { tab ->
                var filter116 by remember{mutableStateOf("")}
                var searching116 by remember{mutableStateOf(false)}
                var bots300 by remember{mutableStateOf(false)}
                val search = if (tab == 1) query.trim().removePrefix("@") else filter116.trim().removePrefix("@")
                val matches = nearby.filter { tab==1 && search.isNotBlank() && it.username.contains(search, ignoreCase = true) }
                val folders=remember(trusted,layoutRevision){trusted.associate{it.id to shelves.getString("folder-"+it.id,"").orEmpty()}}
                val archiveIds=remember(trusted,layoutRevision){trusted.filter{shelves.getBoolean("archive-"+it.id,false)}.map{it.id}.toSet()}
                val shownTrusted = trusted.filter { (tab!=0 || (hiddenChats[it.id]!=true && (it.id in archiveIds)==archived)) && (tab!=0 || folder.isEmpty() || folders[it.id]==folder) && (search.isBlank() || it.username.contains(search, ignoreCase = true) || shelves.getString("alias-"+it.id,null).orEmpty().contains(search,true)) }.sortedByDescending{tab==0 && shelves.getBoolean("pin-"+it.id,false)}
                Row(Modifier.fillMaxSize().background(if(tab==0)Color(0xff000000) else Bg)){
                if(tab==0)Column(Modifier.width(64.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical=6.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)){
                    Rail116(Icons.Default.ChatBubble,tr("Чаты"),true){archived=false;folder="";filter116="";searching116=false;bots300=false;scope.launch{chatsScroll.animateScrollToItem(0)}}
                    Box(Modifier.size(34.dp,1.dp).background(Color(0xff44454b)))
                    GroupChats(store,session,trusted,historyRevision,customWallpaper,weather,::openOrExport,earnedLevel,publicProfiles)
                    Rail116(Icons.Default.Star,tr("Избранное")){selectedChat=favorite;sent=emptyList();message=""}
                    Rail116(Icons.Default.SmartToy,tr("Боты"),bots300){bots300=!bots300}
                    Rail116(Icons.Default.Person,tr("Мой профиль")){selected=3}
                }
                Column(Modifier.weight(1f).fillMaxHeight().then(if(tab==0)Modifier.clip(RoundedCornerShape(topStart=21.dp)).background(Color(0xff000000)).padding(horizontal=10.dp) else Modifier.padding(horizontal=16.dp))) {
                    Spacer(Modifier.height(10.dp))
                    if(tab==3)Row(verticalAlignment=Alignment.CenterVertically){
                        Text("L$earnedLevel   /   "+(points?:0L)+" XP   /   "+(balance992?.toString()?:"—")+" SC",Modifier.weight(1f),fontFamily=FontFamily.Monospace,color=Muted)
                        LevelInfo(earnedLevel,points?:0L)
                    }
                    if(tab==3){
                        if(address992.isNotBlank())Text(tr("Сетевой адрес")+" · @$address992",color=Muted,fontSize=13.sp)
                        if(profileError992.isNotBlank())Text(profileError992,color=Muted,fontSize=12.sp)
                    }
                    if (tab in 0..1) {
                        if (tab == 0) {
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(7.dp),verticalAlignment=Alignment.CenterVertically){
                                Rail116(Icons.Default.Search,tr("Поиск"),searching116){searching116=!searching116;filter116=""}
                                Row(Modifier.weight(1f).heightIn(min=44.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xff101113)).clickable{query="";selected=1},horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){
                                    Icon(Icons.Default.PersonAdd,null,Modifier.size(18.dp),tint=Color.White)
                                    Text(tr("Добавить друзей"),Modifier.padding(start=5.dp),fontSize=13.sp,maxLines=2,color=Color.White)
                                }
                            }
                            if(searching116)OutlinedTextField(filter116,{filter116=it},Modifier.fillMaxWidth(),singleLine=true,placeholder={Text(tr("Поиск"))})
                            if(!searching116 && !bots300 && trusted.isNotEmpty()){
                                Stories119(store,session,trusted.filterNot{trust.isBlocked(it.id)},publicProfiles,historyRevision,{wakeRelay.trySend(Unit);historyRevision++}){p->
                                    message="";selectedChat=Chat(name=p.username,id=p.id,message="",time="",online=nearby.any{it.id==p.id} || p.id in globalOnline,unread=0,symbol=p.username.take(2).uppercase());sent=emptyList()
                                }
                            }
                            if(bots300){
                                HelperChat(session.uid,user,points?:0L,profileLevel(points?:0L,user))
                                BotFather(session.uid,points,earnedLevel)
                            }
                        }
                        if (tab == 1) OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text(tr("Поиск людей и ботов"), color = Muted) }, leadingIcon = { Icon(Icons.Default.Search, null, tint = Muted) }, singleLine = true, shape = RoundedCornerShape(12.dp), colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Line, focusedBorderColor = Cyan, unfocusedContainerColor = Panel, focusedContainerColor = Panel))
                        if (tab == 1 && globalDirectory.configured) {
                            BotResults(session.uid,search,points,earnedLevel)
                            OutlinedButton(onClick = {
                                val requested = search.trim().removePrefix("@")
                                globalResult = null
                                globalStatus = "Поиск в глобальном реестре…"
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) { runCatching {
                                        val entry = globalDirectory.lookup(requested)
                                        entry to (entry != null && entry.fingerprint == PeerIdentity(user.getString("id")).fingerprint)
                                    } }
                                    if (selected == 1 && query.trim().removePrefix("@") == requested) {
                                        result.onSuccess { (entry, self) ->
                                            globalResult = if (self) null else entry
                                            globalStatus = when {
                                                self -> "Это ваш адрес"
                                                entry == null -> "Пользователь с таким адресом не найден"
                                                else -> "Пользователь найден"
                                            }
                                        }
                                            .onFailure { globalStatus = "Глобальный поиск недоступен" }
                                    }
                                }
                            }, enabled = search.matches(Regex("[a-zA-Z0-9_]{3,32}")), modifier = Modifier.fillMaxWidth()) { Text(tr("Поиск по всему миру")) }
                            if (globalStatus.isNotBlank()) Text(globalStatus, color = Muted, fontSize = 12.sp)
                            globalResult?.let { entry ->
                                Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(8.dp)).padding(12.dp)) {
                                    Text("@" + entry.username, color = White, fontWeight = FontWeight.Bold)
                                    MemberStatus(session.uid,entry.username,entry.fingerprint,initial=entry)
                                    TextButton(onClick = { startConversation(TrustedPeer(entry.fingerprint, entry.username)) }) { Text(tr("Написать")) }
                                }
                            }
                        }
                        var network300 by remember{mutableStateOf(false)}
                        Row(Modifier.fillMaxWidth().clickable{network300=!network300}.padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically){
                            Text(if(tab==0)tr("ДИАЛОГИ")+"  /  "+shownTrusted.size else tr("КОНТАКТЫ")+"  /  "+trusted.size,Modifier.weight(1f),fontSize=11.sp,fontFamily=FontFamily.Monospace,color=Muted)
                            Text(if(network300)tr("Скрыть сеть")+" ↑" else tr("Сеть")+" ↓",fontSize=12.sp,color=MaterialTheme.colorScheme.primary)
                        }
                        if(network300 || globalTransportStatus.isNotBlank() && !globalTransportStatus.contains("Интернет-канал подключён")){
                            Text(globalTransportStatus,color=Muted,fontSize=12.sp)
                            if(network300)Text(networkStatus+ " · "+tr("Рядом")+" "+nearby.size,color=Muted,fontSize=11.sp)
                        }
                        if (search.isNotBlank() && matches.isEmpty() && shownTrusted.isEmpty()) Text(if(tab==0)tr("Чаты не найдены") else tr("В локальной сети пользователи не найдены"), color = Muted, fontSize = 12.sp)
                        else if (search.isBlank() && shownTrusted.isEmpty()) Text(if (tab == 1) tr("Введите никнейм для поиска в интернете или в сети Wi-Fi") else if(archived)tr("В архиве пока нет чатов") else tr("Нет переписок. Добавьте собеседника в разделе «Контакты»."), color = Muted, fontSize = 12.sp)
                        if (trustError.isNotBlank()) Text(trustError, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                        if(tab==0 && (archived || archiveIds.isNotEmpty() || folder.isNotEmpty() || folders.values.any{it.isNotBlank()})){
                            androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                                item{FilterChip(archived,{archived=!archived;folder=""},{Text(tr("Архив")+" · "+archiveIds.count{hiddenChats[it]!=true})})}
                                items((listOf("")+folders.values).distinct()){f->FilterChip(selected=!archived&&f==folder,onClick={archived=false;folder=f},label={Text(f.ifBlank{tr("Все")})})}
                            }
                        }
                        LazyColumn(state = if (tab == 0) chatsScroll else contactsScroll, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(shownTrusted, key = { "trusted-" + it.id }) { peer ->
                                val online = nearby.any { it.id == peer.id } || peer.id in globalOnline
                                val openChannel: () -> Unit = {
                                    message = ""
                                    selectedChat = Chat(name = peer.username, id = peer.id, message = "", time = "", online = online, unread = 0, symbol = peer.username.take(2).uppercase())
                                    sent = emptyList()
                                }
                                val member116=if(tab==0)rememberMemberCard(session.uid,peer.username,peer.id) else null
                                val active116=online || member116?.online==true
                                Row(Modifier.fillMaxWidth().press239().clip(RoundedCornerShape(12.dp)).background(if(tab==0){if((unread600[peer.id]?:0)>0)Color(0xff101c1a) else Color.Transparent}else MaterialTheme.colorScheme.surface).pointerInput(peer.id,tab,revisionLook){
                                    if(tab==0){
                                        var dx=0f
                                        detectHorizontalDragGestures(onDragStart={dx=0f},onDragEnd={
                                            if(dx < -72.dp.toPx())when(presencePrefs.getInt("swipe",0)){
                                                1->{val k="pin-"+peer.id;shelves.edit().putBoolean(k,!shelves.getBoolean(k,false)).apply();layoutRevision++}
                                                2->{swipeDelete=peer.id;openChannel()}
                                                else->organizing=peer.id
                                            }
                                        }){change,amount->change.consume();dx+=amount}
                                    }
                                }.clickable { openChannel() }.padding(if(tab==0)5.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box{
                                        ChatAvatar(store,session,peer,publicProfiles[peer.id],if(tab==0)38 else 48)
                                        if(member116!=null && !member116.concealed && (active116 || member116.online!=null))
                                            Box(Modifier.align(Alignment.BottomEnd).size(13.dp).background(if(active116)Color(0xff32bb84) else Color(0xff888b96),CircleShape).border(2.dp,Color(0xff000000),CircleShape))
                                    }
                                    Spacer(Modifier.width(9.dp))
                                    Column(Modifier.weight(1f)) {
                                        Row(verticalAlignment=Alignment.CenterVertically){
                                            Text(shelves.getString("alias-"+peer.id,null)?:"@"+peer.username,Modifier.weight(1f,false), color = inkChoices[look.name], fontWeight = FontWeight.SemiBold, maxLines = 1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                            if(member116!=null){
                                                if(member116.premiumEnd>System.currentTimeMillis())Text(" ✦",color=Color(0xffffd587))
                                                val badge=member116.badge.ifBlank{member116.role.takeUnless{it.equals("user",true)}.orEmpty()}
                                                if(badge.isNotBlank())Text(badge,Modifier.padding(start=4.dp).widthIn(max=76.dp).background(Color(0xff1c2226),RoundedCornerShape(5.dp)).padding(horizontal=4.dp),color=Color.White,fontSize=10.sp,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                            }
                                        }
                                        if(pinSet(context,session.uid,"d-"+peer.id))Text(tr("Чат защищён PIN"),color=Muted,fontSize=12.sp) else if(tab==0 && (drafts[peer.id]?.isNotBlank() ?: (peer.id in savedDrafts)))Text(tr("Черновик"),color=Color(0xffffb577),fontSize=13.sp)
                                        else if(tab==0 && presencePrefs.getInt("lines",0)==1){
                                            val last by produceState("",peer.id,historyRevision){
                                                value=withContext(Dispatchers.IO){runCatching{store.latestPreview(peer.id)}.getOrDefault("")}
                                            }
                                            Text(last.ifBlank{tr("Нет сообщений")},color=Muted,maxLines=1,fontSize=13.sp)
                                        }
                                        else if(tab==0 && member116?.concealed!=true && bans[peer.id]==null)Text(when{active116->tr("В сети");member116?.online==false->tr("Не в сети");else->tr("Статус неизвестен")},color=Muted,maxLines=1,fontSize=13.sp)
                                        if(tab==0)bans[peer.id]?.let{Text(banLabel(it),color=Muted,fontSize=12.sp)}
                                        if(tab==1)MemberStatus(session.uid,peer.username,peer.id,online,
                                            bans[peer.id]?.let{banLabel(it)}?:if(peer.id in typingPeers)"Печатает…" else null,compact=true)
                                    }
                                    val count600=unread600[peer.id]?:0
                                    if(tab==0 && count600>0 && !pinSet(context,session.uid,"d-"+peer.id)){
                                        Text(if(count600>99)"99+" else count600.toString(),Modifier.background(MaterialTheme.colorScheme.primary,CircleShape).padding(horizontal=8.dp,vertical=4.dp),color=Color.Black,fontSize=12.sp,fontWeight=FontWeight.Bold)
                                    }
                                    if(tab==0)IconButton(onClick={organizing=peer.id}){
                                        if(shelves.getBoolean("pin-"+peer.id,false))Text("📌") else Icon(Icons.Default.MoreVert,"Папка и закрепление")
                                    }
                                    if (tab == 1) IconButton(onClick = { removing = peer }) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = tr("Удалить доверие"), tint = Muted)
                                    }
                                    if(tab==1)Icon(Icons.Default.ChevronRight, null, tint = Muted)
                                }
                            }
                            items(matches.filter { it.id !in trustedIds }, key = { "found-" + it.id }) { peer ->
                                Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(14.dp)) {
                                    Text("@" + peer.username, color = White, fontWeight = FontWeight.SemiBold)
                                    Text(tr("В локальной сети"), color = Green, fontSize = 11.sp)
                                    TextButton(onClick = { startConversation(TrustedPeer(peer.id, peer.username)) }) {
                                        Text(tr("Написать"))
                                    }
                                }
                            }
                        }
                    } else {
                        when(tab) {
                            1 -> LazyColumn { items(chats) { chat -> ChatRow(chat) { selectedChat = chat; sent = store.history(chat.name) } } }
                            2 -> {
                                if(filesError.isNotEmpty())Text(filesError)
                                Archive(store,localFiles.filterNot{pinSet(context,session.uid,"d-"+it.peer)},::openOrExport,{peer->if(peer==FAVORITES_ID)"Избранное" else trusted.find{it.id==peer}?.let{"@"+it.username}?:"Вложение"}){historyRevision++}
                            }
                            else -> SettingsPanel(store,historyRevision,ownBadge,points,user, weather, onWeather, onLogout, customWallpaper != null, wallpaperBusy, wallpaperError,
                                { wallpaperPicker.launch(arrayOf("image/*")) }, {
                                    if (!wallpaperBusy) {
                                        wallpaperBusy = true
                                        scope.launch {
                                            val result = withContext(Dispatchers.IO) { runCatching { wallpaper.reset() } }
                                            result.onSuccess { customWallpaper = null; wallpaperError = "" }.onFailure { wallpaperError = "Не удалось сбросить фон" }
                                            wallpaperBusy = false
                                        }
                                    }
                                })
                        }
                    }
                }
                }
                }
            } else {
                val chat = screenChat
                Row(Modifier.fillMaxWidth().background(Panel).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { if(selectionIds.isNotEmpty()) selectionIds = emptySet() else { selectedChat = null; message = ""; replyItem = null } }) { Icon(if(selectionIds.isNotEmpty()) Icons.Default.Close else Icons.Default.ArrowBack, null, tint = White) }
                    if (selectionIds.isNotEmpty()) {
                        Text(tr("Выбрано: ") + selectedItems.size, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        IconButton(enabled = selectedItems.isNotEmpty() && !actionBusy, onClick = { forwardItems = selectedItems }) { Icon(Icons.Default.Forward, tr("Переслать выбранное"), tint = White) }
                        IconButton(enabled = selectedItems.isNotEmpty() && !actionBusy, onClick = { deleteEveryone = false; deleteItems = selectedItems }) { Icon(Icons.Default.DeleteOutline, tr("Удалить у себя"), tint = White) }
                        if(selectedItems.isNotEmpty() && selectedItems.all { it.outgoing && it.peer != FAVORITES_ID }) IconButton(enabled = !actionBusy, onClick = { deleteEveryone = true; deleteItems = selectedItems }) { Icon(Icons.Default.DeleteForever, tr("Удалить у всех"), tint = White) }
                    } else Row(Modifier.weight(1f).clickable(enabled = chat.id != FAVORITES_ID) { profileTarget = chat }, verticalAlignment = Alignment.CenterVertically) {
                        val profile = publicProfiles[chat.id]
                        if(chat.id != FAVORITES_ID) { Portrait(profile?.bitmap,profile?.showcase,44); Spacer(Modifier.width(10.dp)) }
                        Column(Modifier.weight(1f)) {
                        Text(if (chat.id == FAVORITES_ID) chat.name else (shelves.getString("alias-"+chat.id,null) ?: profile?.name ?: chat.name)+" "+profile?.showcase?.emoji.orEmpty(),style=gradient108(profile?.showcase,White), fontWeight = FontWeight.SemiBold,maxLines=1)
                        if(chat.id==FAVORITES_ID)Text(tr("Личный архив • без передачи в сеть"),color=White,fontSize=11.sp)
                        else MemberStatus(session.uid,chat.name,chat.id,nearby.any{it.id==chat.id} || chat.id in globalOnline,
                            bans[chat.id]?.let{banLabel(it)}?:if(chat.id in typingPeers)"Печатает…" else null,header=true)
                        }
                    }
                    if(selectionIds.isEmpty()){
                        val real=chat.id!=FAVORITES_ID
                        if(real)CallPicker(chat.id,chat.name)
                        var muted by remember(chat.id,profileTarget){mutableStateOf(alerts.getBoolean(chat.id,false))}
                        DeckMenu(deck,if(real)muted else null,{muted=!muted;alerts.edit().putBoolean(chat.id,muted).apply()},
                            if(real)({LiveCall.dial(chat.id,chat.name,true)}) else null,true)
                    }
                }
                val retryPeer by session.retrying120.collectAsState()
                var pressed120 by remember(chat.id){mutableStateOf(false)}
                LaunchedEffect(pressed120){if(pressed120){delay(550L);pressed120=false}}
                val busy120=pressed120 || retryPeer==chat.id
                val queued by produceState(0,chat.id,historyRevision,onRelay,busy120){
                    do {
                        value=withContext(Dispatchers.IO){runCatching{store.queuedCount(chat.id,onRelay)}.getOrDefault(0)}
                        if(value>0)delay(900L)
                    }while(value>0)
                }
                if(queued>0 || busy120)Row(Modifier.fillMaxWidth().clickable(enabled=retryPeer==null && !pressed120){
                    pressed120=true
                    session.retryPeer119(chat.id)
                }.padding(horizontal=10.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically){
                    Text(tr("В очереди")+" · $queued",color=Muted,fontSize=12.sp)
                    Spacer(Modifier.width(10.dp))
                    if(busy120){
                        CircularProgressIndicator(modifier=Modifier.size(15.dp),color=White,strokeWidth=2.dp)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(tr(if(busy120)"Повторяем…" else "Повторить"),color=White,fontSize=12.sp)
                    Spacer(Modifier.width(10.dp))
                    val info120=if(DirectoryRoute.offline)tr("Нет сети. Ожидаем подключения.") else globalPeerStatuses[chat.id]
                    if(!info120.isNullOrBlank())Text(info120,color=Muted,fontSize=11.sp,maxLines=2)
                }
                if(deck.page.startsWith("Перевод"))TranslateDraft(deck,message){message=it;sticker=false;draft(chat.id,it)}
                if(deck.page in listOf("Очистить историю","Удалить чат")){
                    val remove=deck.page=="Удалить чат"
                    AlertDialog(onDismissRequest={deck.page=""},title={Text(deck.page+"?")},text={Text(tr("Сообщения и вложения будут удалены только на этом устройстве. Отложенные отправки отменятся. Контакт сохранится."))},
                        confirmButton={TextButton(enabled=!actionBusy,onClick={
                            deck.page=""
                            val targetPeer=chat.id
                            actionBusy=true
                            scope.launch{
                                val result=withContext(Dispatchers.IO){runCatching{store.cancelPlan(targetPeer);store.history(targetPeer).forEach{store.deleteMessage(it,false)}}}
                                actionBusy=false;historyRevision++
                                if(result.isSuccess){
                                    deck.pins=emptyList()
                                    deck.prefs.edit().remove("pin-"+deck.key).putString("pins-"+deck.key,"").putBoolean("removed-"+chat.id,remove).apply()
                                    if(selectedChat?.id==chat.id){
                                        replyItem=null;editingItem=null
                                        if(remove){hiddenChats[chat.id]=true;message="";draft(chat.id,"");selectedChat=null}
                                    }
                                }else android.widget.Toast.makeText(context,"Не удалось очистить всю историю",0).show()
                            }
                        }){Text(tr("Удалить у себя"))}},dismissButton={TextButton(onClick={deck.page=""}){Text(tr("Отмена"))}})
                }
                if(deck.page=="network")AlertDialog(onDismissRequest={deck.page=""},title={Text(tr("Соединение"))},text={Column{
                    Text(globalTransportStatus.ifBlank{"Статус неизвестен"})
                    globalPeerStatuses[chat.id]?.let{Text(it)}
                    if(LiveCall.stage.isEmpty())TextButton(onClick={deck.page="";LiveCall.dial(chat.id,chat.name,dataOnly=true)}){Text(tr("Подключить P2P"))}
                }},confirmButton={TextButton(onClick={deck.page=""}){Text(tr("Закрыть"))}})
                if (storageError.isNotBlank()) Text(storageError, color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth().padding(8.dp), fontSize = 12.sp)
                val listState = rememberLazyListState()
                val arrivals=chatParcels991(inbox991,session.uid,chat.id,chat.name,resumed600 && selectedChat?.id==chat.id)
                val timeline:List<Any> = remember(sent,arrivals){
                    if(arrivals.isEmpty())sent else (sent+arrivals).sortedBy{
                        if(it is Parcel991)it.stamp else (it as LocalMessage).createdAt
                    }
                }
                val individual=ConversationTools(session.uid,chat.id,sent,false,deck){n->
                    val target=sent.getOrNull(n-1)
                    scope.launch{listState.scrollToItem(if(target==null)0 else timeline.indexOf(target)+1)}
                }
                LaunchedEffect(listState, chat.id, selectedChat?.id, historyRevision, resumed600) {
                    if (selectedChat?.id != chat.id || !resumed600 || chat.id == FAVORITES_ID) return@LaunchedEffect
                    androidx.compose.runtime.snapshotFlow {
                        listState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String }
                    }.collect { ids ->

                        val changed = withContext(Dispatchers.IO) { runCatching { store.markVisibleRead(chat.id, ids) }.getOrDefault(false) }
                        if (changed) { wakeRelay.trySend(Unit); historyRevision++ }
                    }
                }
                LaunchedEffect(roundSource){
                    if(roundSource!=null && roundItem?.peer==chat.id){
                        kotlinx.coroutines.delay(310)
                        val idx=timeline.indexOfFirst{it is LocalMessage && it.id==roundItem?.id}
                        if(idx>=0 && !listState.isScrollInProgress && roundAnchor==null)listState.animateScrollToItem(idx+1)
                    }
                }
                var previousCount991 by remember(chat.id){mutableIntStateOf(-1)}
                LaunchedEffect(chat.id,sent.size,arrivals) {
                    if(timeline.isNotEmpty() && (previousCount991!=sent.size || !listState.canScrollForward || previousCount991==0))
                        listState.scrollToItem(timeline.size)
                    previousCount991=sent.size
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                val image = individual ?: customWallpaper
                if (image != null) Image(image, contentDescription = null, modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                else Image(painterResource(R.drawable.scp_chat_background), contentDescription = null, modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                Box(Modifier.matchParentSize().background(if(look.light)Color.White.copy(alpha=.64f) else Color.Black.copy(alpha = 0.26f)))
                SignalWall(Modifier.matchParentSize())
                if(!LocalLite500.current)WeatherLayer(Modifier.matchParentSize(), weather)
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), state = listState, verticalArrangement = Arrangement.Bottom, contentPadding = PaddingValues(vertical = 12.dp)) {
                    item {
                    Box(Modifier.fillMaxWidth().padding(bottom = 14.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Default.Lock, null, tint = Muted, modifier = Modifier.size(16.dp))
                            Text(tr("ЛОКАЛЬНЫЙ АРХИВ // НАЧАЛО"), color = Muted, fontSize = 9.sp, letterSpacing = 1.sp)
                            Text(if (chat.id == FAVORITES_ID) "Заметки не покидают устройство" else "Сообщения защищены шифрованием", color = White, fontSize = 10.sp)
                        }
                    }
                    }
                    itemsIndexed(timeline, key = { i,row -> if(row is LocalMessage) row.id else i }) { _,item ->
                        if(item !is LocalMessage){
                            ParcelCard991(item as Parcel991)
                            return@itemsIndexed
                        }
                        Box(Modifier.fillMaxWidth().clickable(enabled=item.kind!="call"){if(selectionIds.isNotEmpty())toggleSelection(item) else actionItem=item}){
                        QuickReply(item.id,selectionIds.isEmpty() && editingItem==null && item.kind!="call",{replyItem=item}){
                        if(item.kind=="call") Text(item.body+"  •  "+java.text.SimpleDateFormat("HH:mm",java.util.Locale.getDefault()).format(java.util.Date(item.createdAt)),Modifier.fillMaxWidth().padding(vertical=6.dp).background(Panel,RoundedCornerShape(12.dp)).padding(12.dp),color=White,fontSize=13.sp)
                        else if(item.kind=="file" && !item.linked && item.body.matches(Regex("round-[0-9]+[.]mp4"))){
                            RoundTile(store,item,item.id in onRelay,roundItem?.id==item.id && roundItem?.peer==chat.id && roundSource!=null && selectedChat?.id==chat.id,
                                item.id in selectionIds,{rect->if(roundItem?.id==item.id){roundAnchor=rect;roundScroll=listState}},
                                {if(selectionIds.isNotEmpty())toggleSelection(item) else if(item.state !in setOf("file_deleted","file_delete_pending","revoked","download_requested"))openOrExport(item)},
                                {if(selectionIds.isNotEmpty())toggleSelection(item) else actionItem=item})
                        }
                        else MessageBubble(store,item, sender991=chat.name, queuedOnServer = item.id in onRelay, playing = playingVoice == item.id, paused = voicePaused && playingVoice == item.id, audioPosition = if (playingVoice == item.id) voicePosition else 0, audioDuration = knownDurations[item.id] ?: 0, onSeek = { if (playingVoice == item.id) player.seek(it) }, selected = item.id in selectionIds, selecting = selectionIds.isNotEmpty(),
                            onLongPress = { if(selectionIds.isNotEmpty()) toggleSelection(item) else actionItem = item },
                            onTap = { if(selectionIds.isNotEmpty()) toggleSelection(item) else actionItem=item },
                            onReplyJump = { target -> val index = timeline.indexOfFirst { it is LocalMessage && it.id == target }; if(index >= 0) scope.launch { listState.animateScrollToItem(index+1) } },
                            onExport = { if(selectionIds.isNotEmpty()) toggleSelection(item) else openOrExport(item) })
                        }
                        }
                    }
                }
                }
                editingItem?.let { item ->
                    Row(Modifier.fillMaxWidth().background(Card).padding(horizontal=12.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically) {
                        Icon(Icons.Default.Edit,null,tint=White)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) { Text(tr("Редактировать"),fontWeight=FontWeight.Bold,color=White); Text(item.summary6(),maxLines=1,color=Muted,fontSize=12.sp) }
                        IconButton(enabled=!sending,onClick={cancelEditing()}) { Icon(Icons.Default.Close,tr("Отмена")) }
                    }
                }
                if(editingItem == null) replyItem?.let { reply ->
                    Row(Modifier.fillMaxWidth().background(Card).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Reply, null, tint = White)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(tr("Ответ на сообщение"), color = White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(if(reply.body.matches(Regex("round-[0-9]+[.]mp4")))"Видеосообщение" else reply.summary6(), color = Muted, maxLines = 2, fontSize = 12.sp)
                        }
                        IconButton(onClick = { replyItem = null }) { Icon(Icons.Default.Close,tr("Отменить ответ"), tint = White) }
                    }
                }
                if (voicePeer == chat.id) Row(Modifier.fillMaxWidth().background(Panel).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment=Alignment.CenterVertically){Pulse119();Text("  %02d:%02d".format(voiceSeconds / 60, voiceSeconds % 60), color = White)}
                        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(26.dp)) {
                            val step = size.width / liveWave.size
                            liveWave.forEachIndexed { index, amplitude ->
                                val height = (size.height * kotlin.math.sqrt(amplitude)).coerceAtLeast(2.dp.toPx())
                                val x = step * (index + 0.5f)
                                drawLine(Color.White, androidx.compose.ui.geometry.Offset(x, (size.height-height)/2), androidx.compose.ui.geometry.Offset(x, (size.height+height)/2), strokeWidth = (step * 0.55f).coerceAtLeast(1f), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                            }
                        }
                    }
                    TextButton(onClick = { voice.cancel(); voicePeer = null }) { Text(tr("Отмена")) }
                    IconButton(onClick = { finishVoice() }) { Icon(Icons.Default.Send, tr("Отправить")) }
                } else Row(Modifier.fillMaxWidth().background(Panel).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if(editingItem==null){
                        IconButton(enabled=!sending,onClick={tools=true}){
                            if(mask || lifetime>0 || sticker)Text(if(mask)"🙈" else if(sticker)"★" else "⏳") else Icon(Icons.Default.Add,"Стикеры, спойлер и таймер")
                        }
                        if(planning)PlanSheet(store,chat.id,if(replyItem==null&&!mask&&!sticker&&lifetime==0L)message else "",historyRevision,{planning=false}){
                            planning=false
                            if(selectedChat?.id==chat.id){message="";draft(chat.id,"")}
                            wakeRelay.trySend(Unit)
                            android.widget.Toast.makeText(context,tr("Сообщение запланировано"),0).show()
                        }
                        if(tools)AlertDialog(onDismissRequest={draft(chat.id,message);tools=false},title={Text(tr("Сообщение"))},text={Column(Modifier.verticalScroll(rememberScrollState())){
                            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                                FilterChip(stickerPanel,{stickerPanel=!stickerPanel},{Text(tr("Стикеры"))})
                                FilterChip(mask,{mask=!mask;sticker=false},{Text(tr("Спойлер"))})
                            }
                            if(chat.id!=FAVORITES_ID)TextButton(enabled=!sending,onClick={tools=false;planning=true}){
                                Icon(Icons.Default.Schedule,null);Text(tr(" Отложенные сообщения"))
                            }
                            if(stickerPanel)Row(Modifier.horizontalScroll(rememberScrollState())){
                                listOf("🔥","❤️","😂","👍","🎉","😱","☢️","👀","🫡","💀").forEach{emoji->
                                    TextButton(enabled=!actionBusy && !sending,onClick={
                                        val reply=replyItem
                                        val stamp=if(lifetime>0)System.currentTimeMillis()+lifetime else 0L
                                        runMessageAction{store.enqueue(chat.id,NoteStyle(emoji,sticker=true,until=stamp).wire(),reply)}
                                        tools=false;replyItem=null
                                    }){Text(emoji,fontSize=26.sp)}
                                }
                            }
                            if(stickerPanel)StickerMaker(session.uid){raw->
                                tools=false
                                val reply=replyItem
                                runMessageAction{store.enqueue(chat.id,raw,reply)}
                                replyItem=null
                            }
                            Text(tr("Таймер после отправки"),style=MaterialTheme.typography.labelMedium)
                            Row(horizontalArrangement=Arrangement.spacedBy(4.dp),modifier=Modifier.fillMaxWidth()){
                                listOf(0L to "∞",60000L to "00:01",3600000L to "01:00",86400000L to "24:00").forEach{(ms,label)->
                                    TextButton(onClick={lifetime=ms},modifier=Modifier.weight(1f),contentPadding=PaddingValues(0.dp),colors=ButtonDefaults.textButtonColors(containerColor=if(lifetime==ms)White else Panel,contentColor=if(lifetime==ms)Color.Black else White)){Text(label,fontSize=12.sp)}
                                }
                            }
                            if(message.isNotEmpty())TextButton(onClick={message="";mask=false;sticker=false;lifetime=0L;draft(chat.id,"")}){Text(tr("Очистить черновик"))}
                            Text(tr("Для таймера и спойлеров обоим нужна версия 0.2.1.6 или новее."),fontSize=12.sp)
                        }},confirmButton={TextButton(onClick={draft(chat.id,message);tools=false}){Text(tr("Готово"))}})
                    }
                    IconButton(onClick = { attachTarget = chat.id; attachmentPicker.launch(arrayOf("*/*")) }, enabled = !sending && editingItem == null) { Icon(Icons.Default.AttachFile, tr("Прикрепить файл"), tint = White) }
                    val sendCurrent:()->Unit={
                        if(!sending && (message.isNotBlank() || editingItem?.kind=="file")){
                        val body = message
                        val reply = replyItem
                        val edit = editingItem
                        val style=edit?.style6()?.copy(text=body)?:NoteStyle(body,mask,sticker,if(lifetime>0)System.currentTimeMillis()+lifetime else 0L)
                        sending = true
                        scope.launch {
                            val result = withContext(Dispatchers.IO) { runCatching { if(edit != null) store.editMessage(edit,style.wire()) else store.enqueue(chat.id, style.wire(), reply) } }
                            result.onSuccess { wakeRelay.trySend(Unit); if(edit==null && (drafts[chat.id]?:body)==body)draft(chat.id,""); if (selectedChat?.id == chat.id && message == body) { if(edit != null) cancelEditing() else { message = ""; replyItem = null;mask=false;sticker=false;lifetime=0L } }; storageError = ""; historyRevision++ }.onFailure {
                                storageError = (it as? RankLimit)?.message ?: "Не удалось сохранить сообщение (" + it.javaClass.simpleName + ")"
                            }
                            sending = false
                        }
                    }
                    }
                    val enter=remember(revisionLook){presencePrefs.getBoolean("enter",false)}
                    OutlinedTextField(value = message,
                        keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(imeAction=if(enter)androidx.compose.ui.text.input.ImeAction.Send else androidx.compose.ui.text.input.ImeAction.Default),
                        keyboardActions=androidx.compose.foundation.text.KeyboardActions(onSend={sendCurrent()}),
                        onValueChange = { if (it.toByteArray(Charsets.UTF_8).size <= LanTransport.MAX_BYTES) {
                        message = it
                        if(editingItem==null){sticker=false;draft(chat.id,it)}
                        if (it.isNotBlank() && chat.id != FAVORITES_ID) session.typing(chat.id)
                    } }, modifier = Modifier.weight(1f).focusRequester(composerFocus), placeholder = { Text(tr("Сообщение…")) }, maxLines = 5, shape = RoundedCornerShape(24.dp), colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Line, focusedBorderColor = Cyan, unfocusedContainerColor = Bg, focusedContainerColor = Bg))
                    if (message.isBlank() && editingItem == null) Box(
                        Modifier.size(48.dp).pointerInput(recordMode, sending, chat.id) {
                            if (!sending) awaitEachGesture {
                                val down = awaitFirstDown()
                                down.consume()
                                arming119=true
                                val early = try{withTimeoutOrNull(500L) {
                                    var released = false
                                    while (!released) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                        released = change == null || !change.pressed
                                        change?.consume()
                                    }
                                    true
                                }}finally{arming119=false}
                                if (early == true) { recordMode = if (recordMode == 1) 2 else 1 }
                                else if (recordMode == 1) {
                                    if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) beginVoice()
                                    else micPermission.launch(android.Manifest.permission.RECORD_AUDIO)
                                } else if (recordMode == 2) beginVideo()
                            }
                        }, contentAlignment = Alignment.Center
                    ) { RecordSymbol(recordMode);if(arming119)Arm119() }
                    else IconButton(modifier=Modifier.press239(),enabled = !sending && (message.isNotBlank() || editingItem?.kind == "file"), onClick = sendCurrent
                        ) { Icon(if(editingItem != null) Icons.Default.Check else Icons.Default.Send, if(editingItem != null) tr("Сохранить") else tr("Отправить"), tint = Green) }
                }
            }
        }
        }
        if(selectedChat == null && !LocalLite500.current) WeatherLayer(Modifier.matchParentSize(),weather, opacity = 0.48f)
        if(LiveCall.video && LiveCall.minimized) Mini995(Modifier.align(Alignment.TopEnd).padding(top=62.dp,end=10.dp))
        roundSource?.let{ source-> androidx.compose.runtime.key(source){
            RoundPlayback(source,if(roundItem?.peer==selectedChat?.id)roundAnchor else null,roundScroll){
                roundSource=null;roundItem=null;roundAnchor=null;roundScroll=null
            }
        }}
        }
    }
    }
    }
    previous?.let{item->
        val live=sent.find{it.id==item.id&&it.peer==item.peer}
        if(live!=null)EditLog(store,live){previous=null}
    }
    if(burst994.isNotEmpty() && LocalEffects.current)key(burst994){Burst994(burst994){burst994=""}}
    actionItem?.let { item ->
        MessageActionsDialog(item,store,session.uid,deck,onHistory={actionItem=null;previous=item},onFavorite={runMessageAction{store.forward(item,FAVORITES_ID)}},onSave={
            actionItem=null
            if(item.state in setOf("offered","download_unavailable","download_requested"))openOrExport(item)
            else if(android.os.Build.VERSION.SDK_INT<29){exportTarget=item;exportPicker.launch(item.body)}
            else scope.launch{saveGallery(context,item.body){store.writeAttachment(item,it)}}
        }, onClose = { actionItem = null },
            onReply = { replyItem = item; actionItem = null },
            onEdit = { if(editingItem == null) savedDraft = message; editingItem = item; message = item.style6().text; replyItem = null; actionItem = null },
            onForward = { forwardItems = listOf(item); actionItem = null },
            onSelect = { selectionIds = setOf(item.id); actionItem = null },
            onDelete = { everyone -> deleteEveryone = everyone; deleteItems = listOf(item); actionItem = null },
            onReact = { emoji -> burst994=emoji;runMessageAction { store.react(item,emoji) } })
    }
    profileTarget?.let { target ->
        val savedProfile by produceState<PublicProfile?>(null,target.id, trusted){
            value=withContext(Dispatchers.IO){trusted.find{it.id==target.id}?.let{store.cachedProfile(it)}}
        }
        val profile = publicProfiles[target.id]?:savedProfile
        var waiting by remember(target.id) { mutableStateOf(true) }
        LaunchedEffect(target.id) {
            session.profile(target.id)
            delay(12000L)
            waiting = false
        }
        ChatWindow({profileTarget=null}){
            PeerPage(store,target.id,target.name,profile?.name?:target.name,sent,alerts,shelves,
                close={profileTarget=null;layoutRevision++},remove={profileTarget=null;removing=trusted.find{it.id==target.id}},
                timer={profileTarget=null;tools=true;stickerPanel=false},
                jump={id->profileTarget=null;deck.page="go:"+id},
                portrait={Portrait(profile?.bitmap,profile?.showcase,78)},status={
                MemberStatus(session.uid,target.name,target.id,target.id in globalOnline || nearby.any{it.id==target.id},bans[target.id]?.let{banLabel(it)},profileView=true)
            },gift={send->
                SendGift(send,session.uid,target.name,target.id){which->send();profileTarget=null
                    scope.launch{
                        val r=withContext(Dispatchers.IO){runCatching{store.enqueue(target.id,giftText(which))}}
                        r.onSuccess{wakeRelay.trySend(Unit);historyRevision++}.onFailure{storageError="Подарок не отправлен"}
                    }
                }
            }){
                profile?.let{Cover217(it.showcase)}
                if(profile?.description?.isNotBlank()==true) MessageText(profile.description,color=White)
                profile?.let{ShowcaseBody(it.showcase)}
                SharedSpaces(store,session.uid,target.id)
                ProfileReport(session.uid,target.id,target.name)
                if(profile==null) Text(if (waiting) "Запрашиваем профиль…" else "Нет ответа. Убедитесь, что у собеседника установлена новая версия приложения.",color=Muted,fontSize=12.sp)
            }
        }
    }
    pendingAttachment?.let { uri ->
        var offline998 by remember(uri){mutableStateOf(pendingAttachmentPeer!=FAVORITES_ID &&
            pendingAttachmentName.substringAfterLast('.',"").lowercase() in setOf("jpg","jpeg","png","webp","bmp","heif","heic","gif","avif"))}
        var expiry107 by remember(uri){mutableLongStateOf(0L)}
        val peer=pendingAttachmentPeer
        AlertDialog(onDismissRequest={if(!sending){pendingAttachment=null;pendingAttachmentPeer=null}},title={Text(tr("Отправить файл"))},text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically){Icon(Icons.Default.AttachFile,null);Spacer(Modifier.width(8.dp));Text(pendingAttachmentName,maxLines=2)}
                OutlinedTextField(value=attachmentCaption,onValueChange={if(it.toByteArray(Charsets.UTF_8).size<=LanTransport.MAX_BYTES) attachmentCaption=it},label={Text(tr("Подпись к файлу"))},placeholder={Text(tr("Добавить сообщение…"))},modifier=Modifier.fillMaxWidth(),minLines=2,maxLines=5)
                FilterChip(photoMask,{photoMask=!photoMask},{Text(tr("Скрыть вложение под спойлером"))})
                Text(tr("Оригинал без сжатия"))
                Text(tr("Скрыть после отправки"))
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    listOf(0L to "∞",60000L to "00:01:00",3600000L to "01:00:00",86400000L to "24:00:00").forEach{(ms,label)->
                        FilterChip(expiry107==ms,{expiry107=ms},{Text(label)},enabled=!sending)
                    }
                }
                if(peer!=FAVORITES_ID)Row(verticalAlignment=Alignment.CenterVertically){
                    Checkbox(offline998,{offline998=it},enabled=!sending)
                    Text(tr("Зашифрованная копия на сервере · 24 ч · до 80 МиБ"),fontSize=12.sp)
                }
                if(expiry107>0L)Text(tr("Нужна новая версия у обоих. Сохранённые копии останутся."),fontSize=12.sp)
                Text(tr("Получатель скачает файл только по желанию."),color=Muted,fontSize=11.sp)
            }
        },confirmButton={TextButton(enabled=!sending && peer!=null,onClick={
            val destination=peer ?: return@TextButton
            val caption=NoteStyle(attachmentCaption,photoMask,until=if(expiry107>0L)System.currentTimeMillis()+expiry107 else 0L)
            val name=pendingAttachmentName
            val reply=replyItem?.takeIf{it.peer==destination}
            sending=true
            scope.launch {
                val result=withContext(Dispatchers.IO){runCatching{store.saveAttachment(destination,name,uri,caption.wire(),reply,offline998)}}
                sending=false
                result.onSuccess{wakeLan122.trySend(Unit);wakeRelay.trySend(Unit);pendingAttachment=null;pendingAttachmentPeer=null;if(selectedChat?.id==destination){draft(destination,"");message="";replyItem=null};historyRevision++;storageError=""}
                    .onFailure{android.widget.Toast.makeText(context,(it as? RankLimit)?.message ?: "Не удалось прикрепить файл",android.widget.Toast.LENGTH_LONG).show()}
            }
        }){Text(if(sending)tr("Отправка…") else tr("Отправить"))}},dismissButton={TextButton(enabled=!sending,onClick={pendingAttachment=null;pendingAttachmentPeer=null}){Text(tr("Отмена"))}})
    }
    if(forwardItems.isNotEmpty()) {
        val batch = forwardItems
        AlertDialog(onDismissRequest = { if(!actionBusy) forwardItems = emptyList() }, title = { Text(tr("Переслать в чат")) }, text = {
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tr("Выбрано: ") + batch.size, color = Muted, fontSize = 12.sp)
                Text(tr("Для пересылки полученный файл нужно сначала скачать."), color = Muted, fontSize = 11.sp)
                if(batch.none { it.peer == FAVORITES_ID }) TextButton(enabled = !actionBusy, onClick = { runMessageAction { batch.forEach { store.forward(it,FAVORITES_ID) } } }, modifier = Modifier.fillMaxWidth()) { Text(tr("★ Избранное")) }
                trusted.filter { peer -> batch.none { it.peer == peer.id } }.forEach { peer ->
                    TextButton(enabled = !actionBusy, onClick = { runMessageAction { batch.forEach { store.forward(it,peer.id) } } }, modifier = Modifier.fillMaxWidth()) { Text("@" + peer.username) }
                }
            }
        }, confirmButton = { TextButton(enabled = !actionBusy, onClick = { forwardItems = emptyList() }) { Text(tr("Отмена")) } })
    }
    if(deleteItems.isNotEmpty()) {
        val batch = deleteItems
        val everyone = deleteEveryone
        AlertDialog(onDismissRequest = { if(!actionBusy) deleteItems = emptyList() },
            title = { Text(if(everyone) tr("Удалить у всех?") else tr("Удалить у себя?")) },
            text = { Text(tr("Выбрано: ") + batch.size + ". " + if(everyone) "Сообщения будут удалены у собеседника после доставки команды. Уже экспортированные файлы удалить нельзя." else "Сообщения исчезнут только на этом устройстве. Оригиналы файлов вне приложения останутся.") },
            confirmButton = { TextButton(enabled = !actionBusy, onClick = { runMessageAction { batch.forEach { store.deleteMessage(it,everyone) } } }) { Text(if(actionBusy) tr("Удаление…") else tr("Удалить")) } },
            dismissButton = { TextButton(enabled = !actionBusy, onClick = { deleteItems = emptyList() }) { Text(tr("Отмена")) } })
    }
    removing?.let { peer ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text(tr("Удалить доверие?")) },
            text = { Text("Контакт @" + peer.username + " будет удалён, отложенные отправки отменятся, новые сообщения от него будут заблокированы до повторного добавления.") },
            confirmButton = { TextButton(onClick = {
                runCatching { store.cancelPlan(peer.id);trust.remove(peer.id) }.onSuccess { if(selectedChat?.id==peer.id)selectedChat=null; trusted = trust.list(); trustError = "" }.onFailure { trustError = "Не удалось удалить контакт" }
                removing = null
            }) { Text(tr("Удалить")) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(tr("Отмена")) } })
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

internal fun attachmentAction(item: LocalMessage): String = when {
    item.body.matches(Regex("voice-[0-9]+[.]m4a")) && item.state in setOf("saved","pending","delivered") -> "▶ / ■"
    else -> when (item.state) {
    "offered" -> tr("Скачать")
    "download_requested" -> tr("Загрузка от отправителя…")
    "download_unavailable" -> tr("Повторить загрузку")
    else -> if (item.linked) tr("Открыть оригинал") else tr("Сохранить файл")
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(store:LocalStore,message: LocalMessage,sender991:String, queuedOnServer: Boolean, playing: Boolean, paused: Boolean, audioPosition: Int, audioDuration: Int, onSeek: (Int) -> Unit, selected: Boolean, selecting: Boolean, onLongPress: () -> Unit, onTap: () -> Unit, onReplyJump: (String) -> Unit, onExport: () -> Unit) {
    val mine = message.outgoing
    val art=remember(message){message.style6()}
    val design991=giftNumber(message.body)
    if(!mine && message.kind=="text" && design991!=null && !art.hidden && !message.forwarded && message.replyTo==null && !selecting){
        val gift=gifts[design991]
        Column(Modifier.fillMaxWidth().combinedClickable(onClick=onTap,onLongClick=onLongPress),horizontalAlignment=Alignment.CenterHorizontally){
            ParcelCard991(Parcel991(gift.substringAfter(" "),gift.substringBefore(" "),"@$sender991",message.createdAt,message.id,gift=true))
            if(message.reaction!=null || message.peerReaction!=null)Text(listOfNotNull(message.reaction,message.peerReaction).joinToString(" "),color=White)
        }
        return
    }
    if(message.kind=="text" && !art.hidden && (art.sticker || isArt(art.text))){
        Row(Modifier.fillMaxWidth().padding(vertical=5.dp),horizontalArrangement=if(mine)Arrangement.End else Arrangement.Start){
            if(selecting)Checkbox(selected,{onTap()})
            Column(Modifier.combinedClickable(onClick=onTap,onLongClick=onLongPress),horizontalAlignment=Alignment.End){
                message.replyTo?.let{target->Text("↩ "+message.replyPreview.orEmpty(),Modifier.widthIn(max=170.dp).background(Panel).clickable{onReplyJump(target)},color=White,maxLines=1)}
                if(art.sticker){
                    val bounce=remember(message.id){androidx.compose.animation.core.Animatable(1f)}
                    val animate=LocalChatLook.current.stickers && LocalChatLook.current.motion && !LocalLite500.current
                    LaunchedEffect(message.id,animate){
                        bounce.snapTo(1f)
                        if(animate)repeat(2){
                            bounce.animateTo(1.13f,tween(160))
                            bounce.animateTo(1f,tween(220))
                        }
                    }
                    Text(art.text,Modifier.graphicsLayer{scaleX=bounce.value;scaleY=bounce.value},fontSize=86.sp,lineHeight=100.sp)
                }else StickerArt(art.text,156)
                val time=java.text.SimpleDateFormat("HH:mm",java.util.Locale.getDefault()).format(java.util.Date(message.createdAt))
                Text(listOfNotNull(message.reaction,message.peerReaction,time).joinToString(" ")+(if(!mine)"" else when(message.state){"pending"->if(queuedOnServer)" ✓" else " ◷";"read","delivered"->" ✓✓";else->""}),Modifier.background(Color(0x99000000),RoundedCornerShape(12.dp)).padding(horizontal=7.dp,vertical=2.dp),fontSize=11.sp,color=White)
            }
        }
        return
    }
    val look=LocalChatLook.current
    val shape = RoundedCornerShape(look.corners.dp)
    val configuration = LocalViewConfiguration.current
    val holdConfiguration = remember(configuration) { object : ViewConfiguration by configuration { override val longPressTimeoutMillis: Long = 600L } }
    CompositionLocalProvider(LocalViewConfiguration provides holdConfiguration) {
    Row(Modifier.fillMaxWidth().background(if(selected) Color.White.copy(alpha = 0.18f) else Color.Transparent), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start, verticalAlignment = Alignment.CenterVertically) {
        if(selecting) Checkbox(checked = selected, onCheckedChange = { onTap() })
        Column(Modifier.padding(vertical = 4.dp).widthIn(max = 300.dp).background(if (mine) inkChoices[look.bubble] else Color(0xEE151515), shape).border(if(selected) 2.dp else 1.dp, if (mine || selected) Color.White else Line, shape).combinedClickable(onClick = onTap, onLongClick = onLongPress, onLongClickLabel = tr("Действия с сообщением")).padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if(message.forwarded) Text(tr("Пересланное сообщение"), color = if(mine) Color.DarkGray else Muted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
            message.replyTo?.let { target ->
                Column(Modifier.fillMaxWidth().background(if(mine) Color(0xFFE0E0E0) else Card,RoundedCornerShape(4.dp)).clickable { onReplyJump(target) }.padding(6.dp)) {
                    Text(tr("Ответ"), color = if(mine) Color.DarkGray else Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(message.replyPreview.orEmpty(), color = if(mine) Color.Black else White, fontSize = 11.sp, maxLines = 2)
                }
            }
            val note=remember(message){message.style6()}
            var revealed by remember(message.id,message.revision){mutableStateOf(false)}
            if(note.until>0)Text("⏳ "+java.text.SimpleDateFormat("HH:mm:ss",java.util.Locale.getDefault()).format(java.util.Date(note.until)),fontSize=11.sp,color=if(mine)Color.DarkGray else Muted)
            if(note.hidden && !revealed){
                Text(tr("░░░   Показать спойлер   ░░░"),Modifier.background(Color.DarkGray,RoundedCornerShape(8.dp)).clickable{revealed=true}.padding(14.dp),color=Color.White,fontSize=13.sp)
            }else if(message.kind=="text" && giftNumber(message.body)!=null){
                val gift=gifts[giftNumber(message.body)!!]
                Text(gift.substringBefore(" "),fontSize=62.sp,lineHeight=76.sp)
                Text(gift.substringAfter(" "),color=if(mine)Color.Black else White,fontWeight=FontWeight.Bold)
                Text(tr("Подарок Фонда"),color=if(mine)Color.DarkGray else Muted,fontSize=12.sp)
            }else if(note.sticker && message.kind=="text")Text(note.text,fontSize=68.sp,lineHeight=80.sp)
            else if (message.kind == "file" && message.body.matches(Regex("voice-[0-9]+[.]m4a"))) {
                val ink = if (mine) Color.Black else White
                val unavailable = message.state in setOf("file_deleted", "file_delete_pending")
                val needsDownload = message.state in setOf("offered", "download_requested", "download_unavailable")
                Row(Modifier.width(220.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(onClick = onExport, enabled = !unavailable && message.state != "download_requested", modifier = Modifier.size(44.dp).background(ink.copy(alpha = 0.12f), CircleShape)) {
                        Icon(when { unavailable -> Icons.Default.Block; needsDownload -> Icons.Default.Download; playing && !paused -> Icons.Default.Pause; else -> Icons.Default.PlayArrow }, "Голосовое сообщение", tint = ink)
                    }
                    Column(Modifier.weight(1f)) {
                        if(!unavailable && !needsDownload)Wave119(store,message,ink,playing,audioPosition,audioDuration,onSeek)
                        Spacer(Modifier.height(6.dp))
                        Text(when { unavailable -> "Запись удалена"; needsDownload -> attachmentAction(message); playing -> "%d:%02d / %d:%02d".format(audioPosition / 60000, audioPosition / 1000 % 60, audioDuration / 60000, audioDuration / 1000 % 60); audioDuration > 0 -> "%d:%02d".format(audioDuration / 60000, audioDuration / 1000 % 60); else -> "Голосовое сообщение" }, color = ink, fontSize = 11.sp)
                    }
                }
            } else if(message.visual() && !selecting){
                ChatMedia(store,message,onExport)
                if(note.text.isNotBlank())MessageText(note.text,color=if(mine)Color.Black else White,fontSize=look.font.sp)
            } else if (message.kind == "file") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.AttachFile, null, tint = if (mine) Color.Black else White)
                    Text(message.body, color = if (mine) Color.Black else White, fontSize = 14.sp, modifier = Modifier.weight(1f, fill = false))
                }
                if(note.text.isNotBlank()) MessageText(note.text,color=if(mine) Color.Black else White,fontSize=look.font.sp)
                if (message.size >= 0) Text(android.text.format.Formatter.formatFileSize(LocalContext.current,message.size), color = if (mine) Color.DarkGray else Muted, fontSize = 11.sp)
                if (message.state in setOf("file_deleted", "file_delete_pending")) {
                    Text(tr("Удалён с устройства"), color = if (mine) Color.DarkGray else Muted, fontSize = 11.sp)
                } else TextButton(onClick = onExport, enabled = message.state != "download_requested", colors = ButtonDefaults.textButtonColors(contentColor = if (mine) Color.Black else White)) { Text(attachmentAction(message)) }
            } else MessageText(note.text, color = if (mine) Color.Black else White, fontSize = look.font.sp)
            if(mine && message.kind=="file" && message.linked)CacheLabel998(store,message)
            if(message.kind=="file" && message.state=="download_requested")Download994(store,message)
            if(message.reaction != null || message.peerReaction != null) Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOfNotNull(message.reaction,message.peerReaction).groupingBy { it }.eachCount().forEach { (emoji,count) -> Text(emoji + if(count>1) " "+count else "", modifier = Modifier.reaction240(emoji+count).background(if(mine) Color(0xFFE8E8E8) else Card,RoundedCornerShape(12.dp)).padding(horizontal = 7.dp, vertical = 3.dp), color = if(mine) Color.Black else White, fontSize = 13.sp) }
            }
            Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if(message.revision>0) Text(tr("Изменено"),color=if(mine) Color.DarkGray else Muted,fontSize=10.sp)
                Text(java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(message.createdAt)), color = if (mine) Color.DarkGray else Muted, fontSize = 10.sp)
                if (message.state == "source_unavailable") Text(tr("Оригинал недоступен"), color = Color.DarkGray, fontSize = 10.sp)
                if (mine && message.peer != FAVORITES_ID && message.state !in setOf("file_deleted", "file_delete_pending")) {
                    if (message.state == "pending" && queuedOnServer) {
                        val offer=message.kind=="file" && !message.isRoundClip() &&
                            (message.linked || message.size !in 1L..InternetTransport.MAX_VOICE || !message.body.matches(Regex("voice-[0-9]+[.]m4a")))
                        if(offer)Text(tr("Описание файла"),color=Color.DarkGray,fontSize=10.sp)
                        Icon(Icons.Default.Done,tr("Принято сервером"),tint=Color.DarkGray,modifier=Modifier.size(14.dp))
                    } else if (message.state == "pending" && message.kind == "file" &&
                        !message.isRoundClip() && (message.linked || message.size > InternetTransport.MAX_VOICE || !message.body.matches(Regex("voice-[0-9]+[.]m4a")))) {
                        Text(tr("Отправка описания"), color = Color.DarkGray, fontSize = 10.sp)
                    } else Icon(when (message.state) { "read" -> Icons.Default.DoneAll; "delivered" -> Icons.Default.DoneAll; "source_unavailable" -> Icons.Default.ErrorOutline; else -> Icons.Default.Schedule }, contentDescription = when (message.state) { "read" -> tr("Прочитано"); "delivered" -> tr("Доставлено"); "source_unavailable" -> "Оригинал недоступен"; else -> tr("В очереди") }, tint = if (message.state == "read") Color(0xFF168BFF) else Color.DarkGray, modifier = Modifier.size(14.dp))
                }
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
private fun SettingsPanel(store:LocalStore,revision:Int,ownBadge:MutableState<org.json.JSONObject?>,points:Long?,user: org.json.JSONObject, weather: String, onWeather: (String) -> Unit, onLogout: () -> Unit,

                          customWallpaper: Boolean, wallpaperBusy: Boolean, wallpaperError: String,
                          onChooseWallpaper: () -> Unit, onResetWallpaper: () -> Unit) {
    val profileContext = LocalContext.current
    val profileStore = remember(user.getString("id")) { ProfileAppearance(profileContext.applicationContext,user.getString("id")) }
    val profileScope = rememberCoroutineScope()
    var extra by remember(profileStore){mutableStateOf(profileStore.extras())}
    val card by produceState(Showcase(),extra){
        value=withContext(Dispatchers.Default){Showcase.parse(extra)}
    }
    val presents by produceState(emptyList<Pair<Int,Int>>(),revision,store){
        value=withContext(Dispatchers.IO){store.receivedGifts()}
    }
    var badgeInfo by ownBadge
    var displayName by remember(profileStore) { mutableStateOf(profileStore.name(user.optString("username"))) }
    var avatar by remember(profileStore) { mutableStateOf<ImageBitmap?>(null) }
    var editName by remember { mutableStateOf(false) }
    var draftName by remember { mutableStateOf("") }
    var description by remember(profileStore) { mutableStateOf(profileStore.description()) }
    var editDescription by remember { mutableStateOf(false) }
    var descriptionDraft by remember { mutableStateOf("") }
    var profileBusy by remember { mutableStateOf(false) }
    var profileError by remember { mutableStateOf("") }
    LaunchedEffect(profileStore) {
        avatar = withContext(Dispatchers.IO) { runCatching { profileStore.loadAvatar()?.asImageBitmap() }.getOrNull() }
    }
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri != null && !profileBusy) {
            profileBusy = true
            profileScope.launch {
                val result = withContext(Dispatchers.IO) { runCatching { profileStore.saveAvatar(uri).asImageBitmap() } }
                result.onSuccess { avatar = it; profileError = "" }.onFailure { profileError = "Не удалось загрузить аватар" }
                profileBusy = false
            }
        }
    }
    var confirmLogout by remember { mutableStateOf(false) }
    var showUpdateHistory by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).border(1.dp, Line, RoundedCornerShape(14.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr("SCP   /   ЛИЧНОЕ ДЕЛО"), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 10.sp, letterSpacing = 1.sp)
            HorizontalDivider(color = Line)
            Cover217(card)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(76.dp).clickable(enabled = !profileBusy) { avatarPicker.launch(arrayOf("image/*")) }, contentAlignment = Alignment.Center) {
                    Portrait(avatar,card,76)
                    Box(Modifier.align(Alignment.BottomEnd).size(24.dp).background(Color.Black,CircleShape).border(1.dp,White,CircleShape),contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Edit,tr("Изменить аватар"),tint = White,modifier = Modifier.size(14.dp))
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val premium994=RelaySession.current()?.takeIf{it.uid==user.getString("id")}?.myPremium994?.collectAsState()?.value
                    Text(displayName, style=gradient108(card.takeIf{(premium994?.first?:0L)>System.currentTimeMillis()},White), fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                    Text("@" + user.optString("username"), color = Muted, fontSize = 13.sp)
                    badgeInfo?.let{info->
                        RolePlate(info.optString("role","user"),info.optString("badge"))
                        Text(tr("ДОПУСК")+" L"+info.optInt("clearance",1),color=Muted,fontSize=10.sp)
                    }
                    PremiumBadge994(premium994?.first?:0L,premium994?.second?:0)
                }
            }
            ShowcaseBody(card)
            Studio(user.getString("id"),profileStore,extra,points?:0L){extra=it}
            CollectionShelf(points?:0L)
            Text(tr("ПОДАРКИ")+"  /  "+presents.sumOf{it.second},color=Muted,fontSize=12.sp)
            presents.forEach{(id,n)->Text(gifts[id]+"  ×  "+n)}
            BadgeVisibility(user.getString("id")){badgeInfo=it}
            points?.let { ExperienceCard(it,user) }
            AgentCode(user.getString("id"))
            OutlinedButton(onClick = { draftName = displayName; editName = true }, enabled = !profileBusy, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Edit,null,modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp)); Text(tr("Изменить отображаемое имя")) }
            OutlinedButton(onClick = { avatarPicker.launch(arrayOf("image/*")) }, enabled = !profileBusy, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Image,null,modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp)); Text(tr("Изменить аватар")) }
            if(avatar != null) TextButton(enabled = !profileBusy, onClick = {
                profileBusy = true
                profileScope.launch {
                    val result = withContext(Dispatchers.IO) { runCatching { profileStore.clearAvatar() } }
                    result.onSuccess { avatar = null; profileError = "" }.onFailure { profileError = "Не удалось удалить аватар" }
                    profileBusy = false
                }
            }) { Text(tr("Убрать аватар")) }
            if(description.isNotBlank()) MessageText(description,color=White,fontSize=14.sp)
            OutlinedButton(onClick={descriptionDraft=description;editDescription=true},modifier=Modifier.fillMaxWidth()){Text(tr("Изменить описание"))}
            Password261(user.getString("id"))
            Text(tr("Никнейм, аватар и описание доступны доверенным контактам. Пароль, коды и личные данные не передаются."), color = Muted,fontSize = 11.sp)
            if(profileError.isNotBlank()) Text(profileError,color = MaterialTheme.colorScheme.error,fontSize = 12.sp)
            Text("SCP Messenger   /   "+BuildConfig.VERSION_NAME, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
        }
        Text(tr("01 // БЕЗОПАСНОСТЬ"), color = Muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).border(1.dp, Line, RoundedCornerShape(14.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Lock, null, tint = Green)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(tr("Локальное хранилище"), color = White, fontWeight = FontWeight.SemiBold)
                    Text(tr("Текст сообщений • AES-256-GCM"), color = Muted, fontSize = 11.sp)
                }
            }
        }
        val uid = user.getString("id")
        Beta500(uid)
        RequestDesk(uid)
        SyncPanel258(uid,store)
        BackupPanel(uid)
        if(user.optString("username").equals("admin",true) && !LocalAuth(profileContext).hasOwner())OwnerPanel()
        val notices = remember(uid) { MessageAlerts.prefs(profileContext,uid) }
        var enabled by remember(uid) { mutableStateOf(notices.getBoolean("enabled",true)) }
        var background by remember(uid) { mutableStateOf(notices.getBoolean("background",true)) }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) profileContext.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,profileContext.packageName))
        }
        var blocked by remember(uid) { mutableStateOf(false) }
        DisposableEffect(profileContext,uid) {
            val owner=profileContext as? androidx.lifecycle.LifecycleOwner
            val observer=LifecycleEventObserver { _, event ->
                if (event==Lifecycle.Event.ON_RESUME) {
                    val nm=profileContext.getSystemService(android.app.NotificationManager::class.java)
                    blocked=nm?.areNotificationsEnabled()!=true || nm?.getNotificationChannel(MessageAlerts.channelFor(profileContext,uid))?.importance==android.app.NotificationManager.IMPORTANCE_NONE
                }
            }
            owner?.lifecycle?.addObserver(observer)
            onDispose { owner?.lifecycle?.removeObserver(observer) }
        }
        ProfileTools111(uid)
        Text(tr("УВЕДОМЛЕНИЯ"),color=Muted,fontSize=11.sp,fontFamily=FontFamily.Monospace)
        Column(Modifier.fillMaxWidth().background(Panel,RoundedCornerShape(14.dp)).padding(14.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(tr("Сообщения из всех чатов"),Modifier.weight(1f),color=White)
                Switch(checked=enabled,onCheckedChange={ value ->
                    enabled=value
                    notices.edit().putBoolean("enabled",value).apply()
                    if (!value) {
                        val nm=profileContext.getSystemService(android.app.NotificationManager::class.java)
                        nm?.activeNotifications?.filter { it.id==1 && it.tag?.contains(':')!=true }?.forEach { nm?.cancel(it.tag,it.id) }
                    }
                    if (value && android.os.Build.VERSION.SDK_INT >= 33) permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                })
            }
            if (enabled && blocked) Text(tr("Android блокирует уведомления о сообщениях. Разрешите их в системных настройках."), color=MaterialTheme.colorScheme.error,fontSize=12.sp)
            Text(tr("Колокольчик в чате отключает уведомления только для него."),color=Muted,fontSize=12.sp)
            TextButton(onClick = {
                profileContext.startActivity(android.content.Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,profileContext.packageName)
                    .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID,MessageAlerts.channelFor(profileContext,uid)))
            }) { Text(tr("Настройки сообщений в Android")) }
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(tr("Принимать в фоне"),Modifier.weight(1f),color=White)
                Switch(checked=background,onCheckedChange={ value ->
                    background=value
                    notices.edit().putBoolean("background",value).apply()
                    if (value) MessageAlerts.start(profileContext,uid) else MessageAlerts.stop(profileContext)
                })
            }
            Text(tr("Служба работает при закрытом окне и показывает постоянное уведомление. Может увеличить расход батареи."),color=Muted,fontSize=12.sp)
        }
        Text(tr("02 // ОФОРМЛЕНИЕ"), color = Muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).border(1.dp, Line, RoundedCornerShape(14.dp)).padding(14.dp)) {
            Text(tr("Снег и дождь • все экраны"), color = White, fontWeight = FontWeight.SemiBold)
            Box(Modifier.fillMaxWidth().height(100.dp).background(Color.Black, RoundedCornerShape(6.dp)).border(1.dp, Line, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                if(!LocalLite500.current)WeatherLayer(Modifier.matchParentSize(), weather)
                Text(when(weather) { "snow" -> tr("СНЕГ"); "rain" -> tr("ДОЖДЬ"); else -> tr("ЭФФЕКТЫ ВЫКЛ.") }, color = White, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf("snow" to tr("Снег"), "rain" to tr("Дождь"), "off" to tr("Выкл.")).forEach { (mode, label) ->
                    FilterChip(selected = weather == mode, onClick = { onWeather(mode) }, label = { Text(label) })
                }
            }
            WeatherControls()
        }
        Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).border(1.dp, Line, RoundedCornerShape(14.dp)).padding(14.dp)) {
            Text(tr("Фон переписок"), color = White, fontWeight = FontWeight.SemiBold)
            Text(if (customWallpaper) tr("Своё изображение • оригинал сохранён") else tr("Стандартный SCP-фон"), color = Muted, fontSize = 11.sp)
            OutlinedButton(onClick = onChooseWallpaper, enabled = !wallpaperBusy, modifier = Modifier.fillMaxWidth()) { Text(tr("Выбрать изображение")) }
            if (customWallpaper) TextButton(onClick = onResetWallpaper, enabled = !wallpaperBusy) { Text(tr("Вернуть стандартный фон")) }
            if (wallpaperError.isNotBlank()) Text(wallpaperError, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
        }
        LanguageSettings()
        Text(tr("03 // СИСТЕМА"), color = Muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).border(1.dp, Line, RoundedCornerShape(14.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("Версия ") + BuildConfig.VERSION_NAME, fontFamily = FontFamily.Monospace, color = White)
            Text(tr("Локальная сеть • экспериментальный TLS-канал"), color = Muted, fontSize = 12.sp)
            HorizontalDivider(color = Line)
            Row(Modifier.fillMaxWidth().clickable { showUpdateHistory = true }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.History, tr("История обновлений"), tint = White)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr("История обновлений"), color = White, fontWeight = FontWeight.SemiBold)
                    Text(tr("Все версии • журнал изменений"), color = Muted, fontSize = 11.sp)
                }
                Icon(Icons.Default.ChevronRight, null, tint = White)
            }
        }
        OutlinedButton(onClick = { confirmLogout = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp)) {
            Icon(Icons.Default.ExitToApp, null)
            Spacer(Modifier.width(8.dp))
            Text(tr("ЗАВЕРШИТЬ СЕАНС"))
        }
    }
    if(editDescription) AlertDialog(onDismissRequest={editDescription=false},title={Text(tr("Описание аккаунта"))},text={OutlinedTextField(value=descriptionDraft,onValueChange={if(it.length<=300)descriptionDraft=it},minLines=3,maxLines=5,label={Text(tr("О себе"))})},confirmButton={TextButton(onClick={runCatching{profileStore.saveDescription(descriptionDraft)}.onSuccess{description=descriptionDraft;editDescription=false}.onFailure{profileError="Не удалось сохранить описание"}}){Text(tr("Сохранить"))}},dismissButton={TextButton(onClick={editDescription=false}){Text(tr("Отмена"))}})
    if(editName) AlertDialog(onDismissRequest = { if(!profileBusy) editName = false },title = { Text(tr("Изменить отображаемое имя")) },text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = draftName,onValueChange = { if(it.length <= 48 && it.none { ch -> ch.isISOControl() }) draftName = it },label = { Text(tr("Отображаемое имя")) },singleLine = true)
            Text(tr("До 48 символов. @username остаётся прежним."),color = Muted,fontSize = 12.sp)
        }
    },confirmButton = { TextButton(enabled = draftName.isNotBlank() && !profileBusy,onClick = {
        profileBusy = true
        val name = draftName.trim()
        profileScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { profileStore.saveName(name) } }
            result.onSuccess {
                displayName = name; editName = false; profileError = ""
                profileScope.launch(Dispatchers.IO) {
                    runCatching { personnel(user.getString("id"),null,"alias:"+staffText(name)) }
                }
            }.onFailure { profileError = "Не удалось сохранить никнейм"; editName = false }
            profileBusy = false
        }
    }) { Text(tr("Сохранить")) } },dismissButton = { TextButton(enabled = !profileBusy,onClick = { editName = false }) { Text(tr("Отмена")) } })
    if (showUpdateHistory) UpdateHistoryDialog { showUpdateHistory = false }
    if (confirmLogout) AlertDialog(onDismissRequest = { confirmLogout = false }, title = { Text(tr("Завершить сеанс?")) },
        text = { Text(tr("Аккаунт и локальная история останутся на телефоне. Для повторного входа потребуется пароль.")) },
        confirmButton = { TextButton(onClick = { confirmLogout = false; onLogout() }) { Text(tr("Выйти")) } },
        dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text(tr("Отмена")) } })
}

internal val milestones=longArrayOf(0,500,2_000,10_000,50_000)
private fun activityLevel(points:Long)=milestones.count { points>=it }.coerceAtLeast(1)

internal fun profileLevel(points:Long,user:org.json.JSONObject)=
    maxOf(activityLevel(points),user.optInt("clearance_level",1).coerceIn(1,5))

@Composable
private fun ExperienceCard(points:Long,user:org.json.JSONObject) {
    val level=profileLevel(points,user)
    val start=milestones[level-1]
    val next=milestones.getOrNull(level)
    val fraction=if(next==null)1f else if(level>activityLevel(points))points.toFloat()/next else (points-start).toFloat()/(next-start)
    var details by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(Color(0xff101010),RoundedCornerShape(12.dp))
        .border(1.dp,Color.DarkGray,RoundedCornerShape(12.dp)).clickable {details=!details}.padding(14.dp),
        verticalArrangement=Arrangement.spacedBy(8.dp)) {
        TerminalCode(tr("SCP   //   ЗВАНИЕ   •   300 XP / ДЕНЬ"))
        Text(if(UiLanguage.current=="ru") rewards(level).replace("каналов¹","каналов (серверный L4)") else
            tr("Файлы до")+" "+fileLimits[level-1].replace("МБ","MB").replace("ГБ","GB")+" • "+
            (if(level==5)tr("без паузы") else tr("пауза")+" "+(5-level)+" s")+
            (if(level>=4)"\n"+tr("Создание групп и каналов (серверный L4)") else ""),color=Color.LightGray,fontSize=13.sp)
        Text(tr(rankTitles[level-1]),color=White,fontFamily=FontFamily.Monospace,fontWeight=FontWeight.Bold,fontSize=16.sp)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Text(tr("Уровень")+" L"+level,color=White,fontWeight=FontWeight.Bold)
            Text("$points XP",color=White,fontFamily=FontFamily.Monospace)
        }
        LinearProgressIndicator(progress={fraction},modifier=Modifier.fillMaxWidth().height(6.dp),color=White,trackColor=Color.DarkGray)
        if(level>activityLevel(points)) Text(tr("Уровень")+" по допуску · XP учитывается отдельно",color=Muted,fontSize=12.sp)
        Text(if(next==null)tr("Максимальный уровень") else tr("Осталось")+" → L"+(level+1)+" · "+(next-points)+" XP",color=Muted,fontSize=13.sp)
        Text(if(details)tr("Скрыть правила ↑") else tr("Как получить опыт ↓"),color=White,fontSize=13.sp)
        if(details) {
            Text(tr("За доставленное сообщение или файл +5 XP. В группе отправка считается один раз. За первое доставленное сообщение дня ещё +10 XP. Бонусы за 3, 10 и 20 доставок — ещё 10, 20 и 30 XP. Всего до 300 XP за сутки UTC."),color=Color.LightGray,fontSize=13.sp)
            Text(milestones.mapIndexed { i,v -> "L"+(i+1)+" · "+v+" XP" }.joinToString("   /   "),color=White,fontSize=12.sp)
            Text(tr("Опыт хранится на устройстве. Уровень активности не меняет должность и права доступа."),color=Muted,fontSize=12.sp)
        }
    }
}
