package com.scp.messenger

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

data class NearbyPeer(val id: String, val username: String, val address: String)

// Presence only: no passwords, messages, roles or recovery codes leave the device.
// Announcements are not proof of identity. Never trust a nickname as a cryptographic identity.
class NearbyDiscovery(
    context: Context,
    private val id: String,
    private val username: String,
    private val onPeers: (List<NearbyPeer>) -> Unit,
    private val onStatus: (String) -> Unit
) : AutoCloseable {
    private val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val main = Handler(Looper.getMainLooper())
    private val stopped = AtomicBoolean(false)
    @Volatile private var socket: MulticastSocket? = null
    private val group = "239.255.83.67"
    private val port = 43783
    private data class Seen(val peer: NearbyPeer, val lastSeen: Long)

    fun start() {
        Thread({ runDiscovery() }, "scp-nearby-discovery").start()
    }

    private fun publish(peers: List<NearbyPeer>) {
        main.post { if (!stopped.get()) onPeers(peers) }
    }

    private fun status(value: String) {
        main.post { if (!stopped.get()) onStatus(value) }
    }

    @Suppress("DEPRECATION")
    private fun runDiscovery() {
        val lock = wifi.createMulticastLock("scp-nearby").apply { setReferenceCounted(false) }
        var active: MulticastSocket? = null
        try {
            lock.acquire()
            val address = InetAddress.getByName(group)
            val s = MulticastSocket(null)
            active = s
            socket = s
            if (stopped.get()) return
            s.reuseAddress = true
            s.bind(InetSocketAddress(port))
            s.timeToLive = 1
            s.soTimeout = 750
            s.joinGroup(address)
            val payload = JSONObject().put("protocol", "scp-presence-1")
                .put("id", id).put("username", username).toString().toByteArray(Charsets.UTF_8)
            val peers = mutableMapOf<String, Seen>()
            var nextAnnouncement = 0L
            val buffer = ByteArray(1024)
            status("Поиск в локальной сети")
            while (!stopped.get()) {
                val now = SystemClock.elapsedRealtime()
                if (now >= nextAnnouncement) {
                    s.send(DatagramPacket(payload, payload.size, address, port))
                    nextAnnouncement = now + 2500L
                }
                try {
                    val packet = DatagramPacket(buffer, buffer.size)
                    s.receive(packet)
                    if (packet.length < buffer.size) {
                        runCatching {
                            val obj = JSONObject(String(packet.data, packet.offset, packet.length, Charsets.UTF_8))
                            require(obj.getString("protocol") == "scp-presence-1")
                            val peerId = UUID.fromString(obj.getString("id")).toString()
                            val name = obj.getString("username")
                            require(name.matches(Regex("[a-zA-Z0-9_]{3,32}")))
                            if (peerId != id && (peers.size < 256 || peers.containsKey(peerId))) {
                                peers[peerId] = Seen(NearbyPeer(peerId, name, packet.address.hostAddress ?: ""), SystemClock.elapsedRealtime())
                            }
                        }
                    }
                } catch (_: SocketTimeoutException) { }
                val cutoff = SystemClock.elapsedRealtime() - 10000L
                peers.entries.removeAll { it.value.lastSeen < cutoff }
                publish(peers.values.map { it.peer }.sortedBy { it.username.lowercase() })
            }
        } catch (_: Exception) {
            status("Локальная сеть недоступна")
            publish(emptyList())
        } finally {
            active?.close()
            socket = null
            if (lock.isHeld) lock.release()
        }
    }

    override fun close() {
        stopped.set(true)
        socket?.close()
    }
}
