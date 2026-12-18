package com.scp.messenger

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.*

internal object MessageAlerts {
    val relayLock = Any()
    @Volatile var visible = false
    @Volatile var openPeer: String? = null
    val tapped = androidx.compose.runtime.mutableStateOf<String?>(null)
    fun prefs(c: Context, id: String) = c.getSharedPreferences("alerts_" + id, Context.MODE_PRIVATE)
    fun channels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel("incoming", "Сообщения", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel("sync", "Фоновый приём", NotificationManager.IMPORTANCE_LOW))
    }
    fun open(c: Context, peer: String? = null): PendingIntent {
        val i = Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (peer != null) i.putExtra("peer",peer)
        return PendingIntent.getActivity(c,peer?.hashCode() ?: 0,i,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
    fun post(c: Context,id: String,peer: String) {
        val p = prefs(c,id)
        if ((visible && openPeer == peer) || !p.getBoolean("enabled",true) || p.getBoolean(peer,false)) return
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        val name = TrustedPeers(c,id).list().find { it.id == peer }?.username ?: return
        channels(c)
        val note = Notification.Builder(c,"incoming").setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle("@"+name).setContentText("Новое сообщение").setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(open(c,peer)).build()
        c.getSystemService(NotificationManager::class.java)?.notify(peer,1,note)
    }
    fun start(c: Context,id: String) {
        channels(c)
        if (prefs(c,id).getBoolean("background",true)) {
            runCatching { c.startForegroundService(Intent(c,MessageService::class.java).putExtra("account",id)) }
                .onFailure { android.widget.Toast.makeText(c,"Не удалось включить фоновый приём",android.widget.Toast.LENGTH_LONG).show() }
        }
    }
    fun stop(c: Context) {
        c.stopService(Intent(c,MessageService::class.java))
    }
}

class MessageService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var worker: Job? = null
    private var owner: String? = null
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        MessageAlerts.channels(this)
        startForeground(23,Notification.Builder(this,"sync")
            .setSmallIcon(android.R.drawable.ic_dialog_email).setContentTitle("SCP Messenger")
            .setContentText("Фоновый приём сообщений включён").setOngoing(true)
            .setContentIntent(MessageAlerts.open(this)).build())
        val requested = intent?.getStringExtra("account")
        if (worker?.isActive == true && requested == owner) return START_STICKY
        worker?.cancel()
        owner = requested
        worker = scope.launch {
            val user = runCatching { LocalAuth(applicationContext).restoreLogin()?.user }.getOrNull()
            if (user == null || (requested != null && user.getString("id") != requested)) {
                stopSelf(startId)
                return@launch
            }
            val id = user.getString("id")
            val prefs = MessageAlerts.prefs(applicationContext,id)
            val key = java.security.MessageDigest.getInstance("SHA-256").digest(("local\n"+id).toByteArray())
                .joinToString("") { "%02x".format(it.toInt() and 255) }
            val store = LocalStore(applicationContext,key)
            store.alertAccount = id
            try {
                var client: InternetTransport? = null
                while (isActive && prefs.getBoolean("background",true)) {
                    if (MessageAlerts.visible) { client = null; delay(1500); continue }
                    val pause = runCatching {
                        val relay = client ?: InternetTransport(id,user.getString("username"),DirectoryClient(),
                            TrustedPeers(applicationContext,id),store).also { client = it }
                        synchronized(MessageAlerts.relayLock) {
                            if (!MessageAlerts.visible && isActive) relay.step(background = true)
                        }
                        relay.sleepMs
                    }.getOrDefault(10000L)
                    delay(pause.coerceAtLeast(100L))
                }
            } finally { store.close() }
            stopSelf(startId)
        }
        return START_STICKY
    }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
