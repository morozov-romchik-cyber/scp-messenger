package com.scp.messenger

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import org.json.JSONObject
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
    private val publicProfile: () -> JSONObject,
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
        socket.tcpNoDelay=true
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
        fun allowed() = !stopped.get() && trusted.list().any { it.id == remote }
        require(allowed())
        val input = DataInputStream(socket.inputStream)
        val output = DataOutputStream(socket.outputStream.buffered(131072))
        val protocol = input.readUTF()
        if(protocol=="scp-profile-1") {
            require(allowed())
            val bytes=publicProfile().toString().toByteArray(Charsets.UTF_8)
            require(bytes.size in 1..131072)
            output.writeInt(bytes.size);output.write(bytes);output.flush();return
        }
        val id = UUID.fromString(input.readUTF()).toString()
        if (protocol == PULL_PROTOCOL) {
            val item = store.message(remote,id)
            if (item == null || !store.canServe(item)) {
                output.writeBoolean(false); output.flush(); return
            }
            output.writeBoolean(true)
            output.flush()
            val framed = ChunkOutput(output) { check(allowed() && store.canServe(item)) }
            store.writeLan122(item,framed)
            require(allowed() && store.canServe(item))
            output.writeInt(0)
            output.flush()
            return
        }
        require(protocol in setOf(PROTOCOL,TEXT_PROTOCOL,FILE_PROTOCOL,LEGACY_OFFER,OLD_OFFER,CONTROL_PROTOCOL))
        val time = input.readLong()
        require(allowed())
        if (protocol in setOf(FILE_PROTOCOL,LEGACY_OFFER,OLD_OFFER)) {
            val filename = LocalStore.safeFileName(input.readUTF())
            val size = input.readLong()
            val forwarded = if(protocol!=LEGACY_OFFER) input.readBoolean() else false
            val caption = if(protocol==FILE_PROTOCOL) input.readUTF() else ""
            require(caption.toByteArray(Charsets.UTF_8).size<=MAX_BYTES)
            val replyTo = if(protocol==FILE_PROTOCOL) input.readUTF().takeIf{it.isNotEmpty()}?.let{UUID.fromString(it).toString()} else null
            val preview = if(protocol==FILE_PROTOCOL) input.readUTF().takeIf{replyTo!=null}?.take(160) else null
            val revision = if(protocol==FILE_PROTOCOL) input.readLong() else 0L
            require(revision>=0)
            if(store.acceptsIncoming("offer",filename,true))require(store.receiveOffer(LocalMessage(id,remote,filename,false,time,"offered","file",false,size,replyTo=replyTo,replyPreview=preview,forwarded=forwarded,caption=caption,revision=revision)))
        } else {
            val length = input.readInt()
            require(length in 1..(if(protocol==TEXT_PROTOCOL || protocol==CONTROL_PROTOCOL) MAX_ENVELOPE else MAX_BYTES))
            val bytes = ByteArray(length).also { input.readFully(it) }
            val raw = String(bytes, Charsets.UTF_8)
            require(allowed())
            if(protocol==CONTROL_PROTOCOL) require(store.receiveControl(remote,id,time,raw))
            else {
                val envelope=if(protocol==TEXT_PROTOCOL) JSONObject(raw) else null
                val body=envelope?.getString("body") ?: raw
                require(body.isNotBlank() && body.toByteArray(Charsets.UTF_8).size<=MAX_BYTES)
                val replyTo=envelope?.optString("replyTo")?.takeIf{it.isNotEmpty()}?.let{UUID.fromString(it).toString()}
                val preview=envelope?.optString("replyPreview")?.takeIf{replyTo!=null}?.take(160)
                if(store.acceptsIncoming("text",body,true))require(store.receiveText(LocalMessage(id,remote,body,false,time,"delivered",replyTo=replyTo,replyPreview=preview,forwarded=envelope?.optBoolean("forwarded")?:false,revision=(envelope?.optLong("revision")?:0L).also{require(it>=0)})))
            }
        }
        output.writeUTF(id)
        output.flush()
        changed()
    }

    private fun <T> connect(peer: NearbyPeer, action: (SSLSocket)->T): T {
        require(!stopped.get() && trusted.list().any { it.id == peer.id })
        val socket = context(peer.id).socketFactory.createSocket() as SSLSocket
        outbound = socket
        try {
            socket.use {
                require(!stopped.get())
                configure(it)
                it.connect(InetSocketAddress(peer.address,PORT),3500)
                it.startHandshake()
                require(!stopped.get() && trusted.list().any { p -> p.id == peer.id })
                return action(it)
            }
        } finally { outbound = null }
    }

    fun fetchProfile(peer: NearbyPeer): PublicProfile? = runCatching {
        connect(peer) { socket ->
            val output=DataOutputStream(socket.outputStream);output.writeUTF("scp-profile-1");output.flush()
            val input=DataInputStream(socket.inputStream);val size=input.readInt();require(size in 1..131072)
            val bytes=ByteArray(size);input.readFully(bytes)
            PublicProfile.parse(JSONObject(String(bytes,Charsets.UTF_8)),peer.username)
        }
    }.getOrNull()

    fun send(peer: NearbyPeer, message: LocalMessage): Boolean = runCatching {
        require(peer.id == message.peer && message.outgoing)
        val file = message.kind == "file"
        require(store.isPending(message))
        val protocol=when { file -> FILE_PROTOCOL; message.kind=="control" -> CONTROL_PROTOCOL; message.replyTo!=null || message.forwarded || message.revision>0 -> TEXT_PROTOCOL; else -> PROTOCOL }
        connect(peer) {
            val output = DataOutputStream(it.outputStream.buffered(8192))
            output.writeUTF(protocol)
            output.writeUTF(message.id)
            output.writeLong(message.createdAt)
            if(file) {
                output.writeUTF(message.body)
                output.writeLong(message.size)
                output.writeBoolean(message.forwarded)
                output.writeUTF(message.caption)
                output.writeUTF(message.replyTo.orEmpty())
                output.writeUTF(message.replyPreview.orEmpty())
                output.writeLong(message.revision)
            } else {
                val content=if(protocol==TEXT_PROTOCOL) JSONObject().put("body",message.body)
                    .put("replyTo",message.replyTo.orEmpty()).put("replyPreview",message.replyPreview.orEmpty())
                    .put("forwarded",message.forwarded).put("revision",message.revision).toString() else message.body
                val bytes = content.toByteArray(Charsets.UTF_8)
                require(bytes.size in 1..(if(protocol==TEXT_PROTOCOL || protocol==CONTROL_PROTOCOL) MAX_ENVELOPE else MAX_BYTES))
                output.writeInt(bytes.size)
                output.write(bytes)
            }
            output.flush()
            require(DataInputStream(it.inputStream).readUTF()==message.id)
            store.acknowledge(peer.id,message.id)
        }
    }.getOrDefault(false)

    fun download(peer: NearbyPeer, item: LocalMessage): Boolean = runCatching {
        require(peer.id == item.peer && store.downloadRequested(item))
        connect(peer) {
            val output = DataOutputStream(it.outputStream.buffered(8192))
            val input = DataInputStream(it.inputStream.buffered(131072))
            output.writeUTF(PULL_PROTOCOL)
            output.writeUTF(item.id)
            output.flush()
            if (!input.readBoolean()) {
                store.markDownloadUnavailable(item)
                changed()
                return@connect false
            }
            store.lanProgress122(item,0L)
            try {
                val data = ChunkInput(input,{n->store.lanProgress122(item,n)}) {
                    check(!stopped.get() && store.downloadRequested(item) && trusted.list().any { p -> p.id == peer.id })
                }
                store.receiveDownload(item,data)
            }finally{store.lanProgress122(item,-1L)}
        }
    }.getOrDefault(false)

    private class ChunkInput(private val source: DataInputStream, private val progress:(Long)->Unit, private val allowed: () -> Unit) : InputStream() {
        private var transferred=0L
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
            transferred+=n
            progress(transferred)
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
        private const val FILE_PROTOCOL = "scp-lan-file-offer-5"
        private const val OLD_OFFER = "scp-lan-file-offer-4"
        private const val LEGACY_OFFER = "scp-lan-file-offer-3"
        private const val TEXT_PROTOCOL = "scp-lan-message-2"
        private const val CONTROL_PROTOCOL = "scp-lan-control-1"
        private const val MAX_ENVELOPE = 128 * 1024
        private const val PULL_PROTOCOL = "scp-lan-file-pull-3"
        const val MAX_BYTES = 16384
    }
}

