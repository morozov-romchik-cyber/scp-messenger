package com.scp.messenger

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.*

internal object MessageAlerts {
    val relayLock = Any()
    @Volatile var visible = false
    @Volatile var resumed = false
    @Volatile var openPeer: String? = null
    @Volatile var openGroup: String? = null
    val groupTap=androidx.compose.runtime.mutableStateOf<String?>(null)
    val tapped = androidx.compose.runtime.mutableStateOf<String?>(null)
    fun prefs(c: Context, id: String) = c.getSharedPreferences("alerts_" + id, Context.MODE_PRIVATE)
    fun channel108(c:Context,id:String):String{
        val key="msg108_"+id
        c.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(key,tr("Сообщения")+" · "+id.take(6),NotificationManager.IMPORTANCE_HIGH))
        return key
    }
    fun channelFor(c:Context,id:String)=if(prefs(c,id).getBoolean("ownSound108",false))channel108(c,id) else "incoming"
    fun channels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel("incoming", "Сообщения", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel("calls253","Звонки",NotificationManager.IMPORTANCE_HIGH).apply{setSound(null,null)})
        nm.createNotificationChannel(NotificationChannel("sync", "Фоновый приём", NotificationManager.IMPORTANCE_LOW))
    }
    fun open(c: Context, peer: String? = null): PendingIntent {
        val i = Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (peer != null) {
            i.putExtra("peer",peer)
            i.action="com.scp.messenger.CHAT."+peer
        }
        return PendingIntent.getActivity(c,peer?.hashCode() ?: 0,i,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
    fun post(c: Context,id: String,peer: String,chat:String=peer,group:String?=null,call:Boolean=false) {
        val active=RelaySession.current()?.uid ?: return
        val linked=if(active==id)null else (LocalAuth(c).unlocked(active).firstOrNull{it.uid==id} ?: return)
        val p = prefs(c,id)
        if ((linked==null && !call && visible && resumed && (openGroup ?: openPeer) == chat) || !p.getBoolean("enabled",true) || p.getBoolean(chat,false)) return
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        val name = TrustedPeers(c,id).list().find { it.id == peer }?.username ?: peer.take(10)
        channels(c)
        val sender = RelaySession.current()?.takeIf{it.uid==id}?.view?.value?.profiles?.get(peer)?.name?.let {
            if (it.equals(name,true)) "@"+name else it+" (@"+name+")"
        } ?: "@"+name
        val note = Notification.Builder(c,if(call)"calls253" else channelFor(c,id)).setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle(if(linked==null)group ?: sender else "@"+linked.name+" · "+(group ?: sender)).setContentText(tr(if(call)"Входящий звонок от @" else "Новое сообщение от @")+name)
            .setCategory(if(call) Notification.CATEGORY_CALL else Notification.CATEGORY_MESSAGE).setShowWhen(true).setAutoCancel(true)
            .setTimeoutAfter(if(call)75000L else 0L)
            .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(open(c,if(linked==null)chat else null)).build()
        c.getSystemService(NotificationManager::class.java)?.notify(if(linked==null)chat else "$id:$chat",if(call)253 else 1,note)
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
    private var session: RelaySession? = null
    private var restoring: Job? = null
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        MessageAlerts.channels(this)
        startForeground(23,Notification.Builder(this,"sync")
            .setSmallIcon(android.R.drawable.ic_dialog_email).setContentTitle("SCP Messenger")
            .setContentText("Фоновый приём сообщений включён").setOngoing(true)
            .setContentIntent(MessageAlerts.open(this)).build())
        val requested = intent?.getStringExtra("account")
        restoring?.cancel()
        val running = RelaySession.current()
        if (running != null && (requested == null || running.uid == requested)) {
            attach(running,startId)
        } else {
            restoring=scope.launch {
                val user=runCatching { LocalAuth(applicationContext).restoreLogin()?.user }.getOrNull()
                withContext(Dispatchers.Main) {
                    if (user == null || (requested != null && requested != user.getString("id"))) {
                        stopSelf(startId)
                    } else {
                        val id=user.getString("id")
                        val key=java.security.MessageDigest.getInstance("SHA-256").digest(("local\n"+id).toByteArray())
                            .joinToString("") { "%02x".format(it.toInt() and 255) }
                        attach(RelaySession.connect(applicationContext,id,user.getString("username"),key),startId)
                    }
                }
            }
        }
        return START_STICKY
    }
    private fun attach(next: RelaySession,startId:Int) {
        if (!MessageAlerts.prefs(this,next.uid).getBoolean("background",true)) {
            stopSelf(startId)
            return
        }
        if (session !== next) session?.hold(false,false)
        session=next
        next.hold(false,true)
    }
    override fun onDestroy() {
        session?.hold(false,false)
        scope.cancel()
        super.onDestroy()
    }
}

