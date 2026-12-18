package com.scp.messenger

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean

data class NearbyPeer(val id: String, val username: String, val address: String, val issuedAt: Long)

// Presence only: no passwords, messages, roles or recovery codes leave the device.
// Signed announcements identify a signing key, not the human behind a nickname.
class NearbyDiscovery(
    context: Context,
    private val id: String,
    private val username: String,
    private val onPeers: (List<NearbyPeer>) -> Unit,
    private val onStatus: (String) -> Unit,
    private val visible: () -> Boolean = { true }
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
            val identity = PeerIdentity(id)
            val peers = mutableMapOf<String, Seen>()
            var nextAnnouncement = 0L
            val buffer = ByteArray(1024)
            status("Поиск в локальной сети")
            while (!stopped.get()) {
                val now = SystemClock.elapsedRealtime()
                if (now >= nextAnnouncement) {
                    if (visible()) {
                        val payload = identity.announcement(username)
                        s.send(DatagramPacket(payload, payload.size, address, port))
                    }
                    nextAnnouncement = now + 2500L
                }
                try {
                    val packet = DatagramPacket(buffer, buffer.size)
                    s.receive(packet)
                    if (packet.length < buffer.size) {
                        runCatching {
                            val peer = PeerIdentity.verify(packet.data.copyOfRange(packet.offset, packet.offset + packet.length), packet.address.hostAddress ?: "")
                            val previous = peers[peer.id]
                            if (peer.id != identity.fingerprint &&
                                (previous != null || peers.size < 256) &&
                                (previous == null || peer.issuedAt > previous.peer.issuedAt)) {
                                peers[peer.id] = Seen(peer, SystemClock.elapsedRealtime())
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
