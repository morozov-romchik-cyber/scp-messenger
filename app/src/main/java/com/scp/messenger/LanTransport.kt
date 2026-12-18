package com.scp.messenger

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.security.cert.CertificateException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.*

/** Experimental mutually authenticated TLS transport, restricted to explicitly
 * approved public-key fingerprints. No plaintext fallback or central relay.
 */
internal class LanTransport(
    private val accountId: String,
    private val trusted: TrustedPeers,
    private val store: LocalStore,
    private val changed: () -> Unit
) : AutoCloseable {
    private val stopped = AtomicBoolean(false)
    @Volatile private var listener: SSLServerSocket? = null
    @Volatile private var inbound: SSLSocket? = null
    @Volatile private var outbound: SSLSocket? = null

    private fun context(expected: String? = null): SSLContext {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias = "scp_peer_v1_" + UUID.fromString(accountId).toString()
        PeerIdentity(accountId)
        ks.load(null)
        val cert = ks.getCertificate(alias) as X509Certificate
        val privateKey = ks.getKey(alias, null) as PrivateKey
        val km = object : X509ExtendedKeyManager() {
            override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? =
                if (keyType?.startsWith("EC") == true) arrayOf(alias) else null
            override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? = getClientAliases(keyType, issuers)
            override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?): String? =
                if (keyType?.any { it.startsWith("EC") } == true) alias else null
            override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?): String? =
                if (keyType?.startsWith("EC") == true) alias else null
            override fun getCertificateChain(name: String?): Array<X509Certificate>? = if (name == alias) arrayOf(cert) else null
            override fun getPrivateKey(name: String?): PrivateKey? = if (name == alias) privateKey else null
        }
        val tm = object : X509TrustManager {
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            private fun verify(chain: Array<out X509Certificate>?) {
                val leaf = chain?.firstOrNull() ?: throw CertificateException("Missing identity")
                val id = PeerIdentity.fingerprint(leaf.publicKey.encoded)
                if ((expected != null && id != expected) || trusted.list().none { it.id == id })
                    throw CertificateException("Untrusted device")
                // TLS proves possession of the pinned key; it is not a CA identity.
            }
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = verify(chain)
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = verify(chain)
        }
        return SSLContext.getInstance("TLS").apply { init(arrayOf<KeyManager>(km), arrayOf<TrustManager>(tm), null) }
    }

    private fun configure(socket: SSLSocket) {
        socket.enabledProtocols = socket.supportedProtocols.filter { it == "TLSv1.3" || it == "TLSv1.2" }.toTypedArray()
        socket.soTimeout = 5000
    }

    fun start() {
        Thread({
            try {
                val server = context().serverSocketFactory.createServerSocket() as SSLServerSocket
                listener = server
                server.use {
                    if (stopped.get()) return@use
                    server.reuseAddress = true
                    server.bind(InetSocketAddress(PORT))
                    server.needClientAuth = true
                    server.enabledProtocols = server.supportedProtocols.filter { it == "TLSv1.3" || it == "TLSv1.2" }.toTypedArray()
                    while (!stopped.get()) {
                        val socket = server.accept() as SSLSocket
                        inbound = socket
                        try {
                            socket.use {
                                if (!stopped.get()) receive(it)
                            }
                        } catch (_: Exception) { } finally { inbound = null }
                    }
                }
            } catch (_: Exception) { } finally { listener = null }
        }, "scp-tls-listener").start()
    }

    private fun receive(socket: SSLSocket) {
        configure(socket)
        socket.startHandshake()
        val remote = PeerIdentity.fingerprint(socket.session.peerCertificates.first().publicKey.encoded)
        require(trusted.list().any { it.id == remote })
        val input = DataInputStream(socket.inputStream)
        val output = DataOutputStream(socket.outputStream)
        val protocol = input.readUTF()
        require(protocol == PROTOCOL || protocol == FILE_PROTOCOL)
        val id = UUID.fromString(input.readUTF()).toString()
        val time = input.readLong()
        val filename = if (protocol == FILE_PROTOCOL) LocalStore.safeFileName(input.readUTF()) else ""
        require(!stopped.get() && trusted.list().any { it.id == remote })
        if (protocol == FILE_PROTOCOL) {
            val framed = ChunkInput(input) { check(!stopped.get() && trusted.list().any { it.id == remote }) }
            require(store.receiveAttachment(LocalMessage(id, remote, filename, false, time, "delivered", "file"), framed))
        } else {
            val length = input.readInt()
            require(length in 1..MAX_BYTES)
            val bytes = ByteArray(length).also { input.readFully(it) }
            val body = String(bytes, Charsets.UTF_8)
            require(body.isNotBlank())
            val saved = store.insert(LocalMessage(id, remote, body, false, time, "delivered"))
            if (!saved) require(store.history(remote).any { it.id == id && !it.outgoing && it.kind == "text" && it.body == body })
        }
        output.writeUTF(id)
        output.flush()
        changed()
    }

    fun send(peer: NearbyPeer, message: LocalMessage): Boolean = runCatching {
        require(!stopped.get() && peer.id == message.peer && message.outgoing)
        require(trusted.list().any { it.id == peer.id })
        val file = message.kind == "file"
        if (file) require(store.filePending(message))
        val bytes = if (file) null else message.body.toByteArray(Charsets.UTF_8)
        if (bytes != null) require(bytes.size in 1..MAX_BYTES)
        val socket = context(peer.id).socketFactory.createSocket() as SSLSocket
        outbound = socket
        try {
        socket.use {
            require(!stopped.get())
            configure(it)
            it.connect(InetSocketAddress(peer.address, PORT), 3500)
            it.startHandshake()
            require(!stopped.get() && trusted.list().any { p -> p.id == peer.id })
            val output = DataOutputStream(it.outputStream)
            output.writeUTF(if (file) FILE_PROTOCOL else PROTOCOL)
            output.writeUTF(message.id)
            output.writeLong(message.createdAt)
            if (file) {
                output.writeUTF(message.body)
                val framed = ChunkOutput(output) { check(!stopped.get() && store.filePending(message) && trusted.list().any { p -> p.id == peer.id }) }
                try {
                    store.writeAttachment(message, framed)
                } catch (e: LocalStore.SourceUnavailable) {
                    store.markSourceUnavailable(message)
                    changed()
                    throw e
                }
                // Only complete the receiver's file after source verification and a final queue check.
                require(store.filePending(message))
                output.writeInt(0)
            } else {
                val text = requireNotNull(bytes)
                output.writeInt(text.size)
                output.write(text)
            }
            output.flush()
            require(DataInputStream(it.inputStream).readUTF() == message.id)
            store.acknowledge(peer.id, message.id)
        }
        } finally { outbound = null }
    }.getOrDefault(false)

    private class ChunkInput(private val source: DataInputStream, private val allowed: () -> Unit) : InputStream() {
        private var remaining = 0
        private var ended = false
        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 255
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (ended) return -1
            allowed()
            if (remaining == 0) {
                remaining = source.readInt()
                require(remaining in 0..65536)
                if (remaining == 0) { ended = true; return -1 }
            }
            val n = minOf(len, remaining)
            source.readFully(b, off, n)
            remaining -= n
            return n
        }
    }

    private class ChunkOutput(private val target: DataOutputStream, private val allowed: () -> Unit) : OutputStream() {
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
        override fun write(b: ByteArray, off: Int, len: Int) {
            var position = off
            val end = off + len
            while (position < end) {
                allowed()
                val n = minOf(65536, end - position)
                target.writeInt(n)
                target.write(b, position, n)
                position += n
            }
        }
    }

    override fun close() {
        stopped.set(true)
        runCatching { listener?.close() }
        runCatching { inbound?.close() }
        runCatching { outbound?.close() }
    }

    companion object {
        private const val PORT = 43784
        private const val PROTOCOL = "scp-lan-message-1"
        private const val FILE_PROTOCOL = "scp-lan-file-2"
        const val MAX_BYTES = 16384
    }
}
