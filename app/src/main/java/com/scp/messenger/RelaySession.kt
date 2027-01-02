package com.scp.messenger

import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow

internal data class RelayView(
    val revision: Long = 0,
    val status: String = "Подключение…",
    val accepted: Set<String> = emptySet(),
    val online: Set<String> = emptySet(),
    val requests: List<DirectoryEntry> = emptyList(),
    val statuses: Map<String,String> = emptyMap(),
    val typing: Map<String,Long> = emptyMap(),
    val profiles: Map<String,PublicProfile> = emptyMap()
)

// One worker per signed-in account. A service and an activity can both hold it.
internal class RelaySession(context: Context, val uid: String, val name: String, val dbKey: String) {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private var worker: Job? = null
    private var ui = false
    private var service = false
    val address992=MutableStateFlow("")
    val credits260=MutableStateFlow<Long?>(null)
    private val rewards260=app.getSharedPreferences("profile_cache_"+dbKey,Context.MODE_PRIVATE)
    val xp260=MutableStateFlow(rewards260.getLong("granted-xp",0L))
    @Synchronized fun rewards260(row:org.json.JSONObject){
        if(row.has("premiumEnd")){
            val until=row.optLong("premiumEnd")
            myPremium994.value=until to row.optInt("premiumMark",myPremium994.value.second)
            val prefs=access(app,uid)
            if(prefs.getLong("premiumEnd",0)!=until)prefs.edit().putLong("premiumEnd",until).apply()
        }
        val own=row.optBoolean("self")
        val address=if(own)row.optString("username") else row.optString("address")
        if(valid245(address))address992.value=address
        val total=row.optLong("granted")
        if(total>xp260.value){
            rewards260.edit().putLong("granted-xp",total).apply()
            xp260.value=total
        }
        if(row.has("credits"))credits260.value=row.getLong("credits")
        else if(own && row.has("recipientCredits"))credits260.value=row.getLong("recipientCredits")
    }
    val helperRewards=MutableStateFlow(0 to "")
    val myPremium994=MutableStateFlow(access(app,uid).getLong("premiumEnd",0L) to 0)
    val invites=MutableStateFlow(0 to "")
    val bans=MutableStateFlow<Map<String,Long>>(emptyMap())
    val expelled=MutableStateFlow(0L)
    val announcement=MutableStateFlow("")
    val view = MutableStateFlow(RelayView())
    private val retry119=java.util.concurrent.atomic.AtomicReference<Pair<String,String?>?>(null)
    val retrying120=MutableStateFlow<String?>(null)
    fun retryPeer119(peer:String,id:String?=null){
        if(!retrying120.compareAndSet(null,peer))return
        retry119.set(peer to id)
        wake.trySend(Unit)
    }
    val wake = Channel<Unit>(Channel.CONFLATED)
    private val typingRequest = java.util.concurrent.atomic.AtomicReference<Pair<String,Long>?>(null)
    private val avatarQueue=java.util.concurrent.ArrayBlockingQueue<String>(48)
    private val requestedAvatars=android.util.LruCache<String,Long>(128)
    fun avatar(peer:String){
        val now=android.os.SystemClock.elapsedRealtime()
        if(now-(requestedAvatars.get(peer)?:-300000L)<300000L)return
        if(avatarQueue.offer(peer)){
            requestedAvatars.put(peer,now)
            wake.trySend(Unit)
        }
    }
    private val profileRequest = java.util.concurrent.atomic.AtomicReference<String?>(null)
    private var lastTyped = 0L
    private var lastPeer = ""
    fun typing(peer: String) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastPeer == peer && now-lastTyped < 3500L) return
        lastPeer=peer
        lastTyped=now
        typingRequest.set(peer to now)
        wake.trySend(Unit)
    }
    fun profile(peer: String) {
        profileRequest.set(peer)
        wake.trySend(Unit)
    }
    private var videoHold=false
    @Synchronized fun holdVideo(enabled:Boolean){
        videoHold=enabled
        hold(true,ui)
    }
    @Synchronized fun hold(foreground: Boolean, enabled: Boolean) {
        if (foreground) ui=enabled else service=enabled
        if (!ui && !service && !videoHold) {
            worker?.cancel()
            worker=null
        } else if (worker?.isActive != true && scope.isActive) {
            worker=scope.launch {
                val linked=launch{monitor105(app,uid)}
                try{runRelay()}finally{linked.cancel()}
            }
        }
        wake.trySend(Unit)
    }
    private suspend fun runRelay() {
        val storage = LocalStore(app,dbKey)
        storage.alertAccount=uid
        val peers=TrustedPeers(app,uid)
        var client: InternetTransport?=null
        var revision=view.value.revision
        val networks=app.getSystemService(android.net.ConnectivityManager::class.java)
        val reconnect=java.util.concurrent.atomic.AtomicBoolean(false)
        val stableAt=java.util.concurrent.atomic.AtomicLong(0L)
        var failures=0
        val callback=object: android.net.ConnectivityManager.NetworkCallback() {
            private var current:android.net.Network?=null
            private var vpn:Boolean?=null
            private fun changed(next:android.net.Network?,force:Boolean=false){
                if(current==next && !force)return
                if(current!=next)vpn=null
                current=next
                DirectoryRoute.update(next,force=force)
                stableAt.set(android.os.SystemClock.elapsedRealtime()+350L)
                reconnect.set(true)
                wake.trySend(Unit)
            }
            override fun onCapabilitiesChanged(network:android.net.Network,caps:android.net.NetworkCapabilities){
                if(current!=network)return
                val next=caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)
                if(vpn!=null && vpn!=next)changed(network,true)
                vpn=next
            }
            override fun onAvailable(network:android.net.Network){changed(network)}
            override fun onLost(network:android.net.Network){
                if(network==current)changed(networks?.activeNetwork?.takeUnless{it==network})
            }
        }
        val watching=runCatching {
            networks?.registerDefaultNetworkCallback(callback)
            networks!=null
        }.getOrDefault(false)
        try {
            while (currentCoroutineContext().isActive && expelled.value==0L) {
                if(runCatching{storage.releasePlan{peers.list().map{it.id}.toSet()}}.getOrDefault(false)){
                    revision++
                    view.value=view.value.copy(revision=revision)
                }
                if(watching && DirectoryRoute.offline){
                    val restored=runCatching{networks?.activeNetwork}.getOrNull()
                    if(restored!=null){
                        DirectoryRoute.update(restored)
                        reconnect.set(true)
                        continue
                    }
                    retry119.getAndSet(null)?.let{retrying120.compareAndSet(it.first,null)}
                    view.value=view.value.copy(status="Нет сети. Ожидаем подключения.",online=emptySet())
                    withTimeoutOrNull(if(!MessageAlerts.visible && storage.economic())30000L else 5000L){wake.receive()}
                    continue
                }
                val remaining=stableAt.get()-android.os.SystemClock.elapsedRealtime()
                if(remaining>0){
                    delay(remaining)
                    continue
                }
                val retry=retry119.getAndSet(null)
                val pause = try {
                    val relay=client ?: InternetTransport(uid,name,DirectoryClient(),peers,storage).also { client=it }
                    if (reconnect.getAndSet(false)){failures=0;relay.reconnect()}
                    retry?.let{relay.retryPeer119(it.first,it.second)}
                    val bg = !MessageAlerts.visible
                    val type = typingRequest.getAndSet(null)
                    val ask = profileRequest.getAndSet(null) ?: if(!bg && !DirectoryRoute.offline)avatarQueue.poll() else null
                    val changed = synchronized(MessageAlerts.relayLock) {
                        if (storage.alertAccount == null) false else relay.step(bg,type,ask)
                    }
                    failures=0
                    if (changed) revision++
                    LiveCall.checkRoom999(uid,storage,peers)
                    val label="Ваш адрес: @"+relay.networkName+" • "+(relay.warning ?: "Интернет-канал подключён")
                    view.value=RelayView(revision,label,relay.acceptedIds(),relay.onlinePeers,relay.incomingRequests,
                        relay.peerStatuses,relay.typingUntil.toMap(),relay.remoteProfiles.toMap())
                    if(!bg && avatarQueue.isNotEmpty())relay.sleepMs.coerceAtMost(900L) else relay.sleepMs
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    view.value=view.value.copy(status="Интернет-канал: "+(e.message ?: "нет ответа").take(130),online=emptySet())
                    failures=(failures+1).coerceAtMost(5)
                    if(!MessageAlerts.visible)1500L shl (failures-1) else (750L shl (failures-1)).coerceAtMost(6000L)
                }
                if(retry!=null)retrying120.compareAndSet(retry.first,null)
                withTimeoutOrNull(pause.coerceAtLeast(20L)) { wake.receive() }
            }
        } finally {
            runCatching { networks?.unregisterNetworkCallback(callback) }
            storage.alertAccount=null
            storage.close()
        }
    }
    companion object {
        @Volatile private var active: RelaySession?=null
        @Synchronized fun connect(c:Context,id:String,name:String,key:String):RelaySession {
            active?.let { if (it.uid==id && it.dbKey==key) return it }
            clear()
            return RelaySession(c,id,name,key).also { active=it }
        }
        fun current()=active
        @Synchronized fun clear() {
            active?.scope?.cancel()
            active=null
        }
    }
}

