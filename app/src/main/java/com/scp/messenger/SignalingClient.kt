package com.scp.messenger

import org.json.JSONObject
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.UUID

/** WebRTC signaling only. No chat messages or attachments are sent to this service. */
internal data class ConnectionSignal(
    val id: String,
    val sender: String,
    val session: String,
    val kind: String,
    val data: ByteArray
)

internal class SignalingClient(
    private val directory: DirectoryClient,
    private val identity: PeerIdentity
) {
    private val fingerprint = Regex("[0-9a-f]{64}")
    private val kinds = setOf("offer", "answer", "ice")

    private fun canonical(body: JSONObject): ByteArray =
        listOf("scp-signal-v1", body.getString("action"), body.getString("sender"),
            body.getString("recipient"), body.getString("session"), body.getString("kind"),
            body.getString("data"), body.getString("nonce"), body.getLong("issuedAt").toString())
            .joinToString("\n").toByteArray(Charsets.UTF_8)

    private fun signed(action: String, recipient: String = "", session: String = "",
                       kind: String = "", data: ByteArray = byteArrayOf()): JSONObject {
        val body = JSONObject().put("action", action).put("sender", identity.fingerprint)
            .put("recipient", recipient).put("session", session).put("kind", kind)
            .put("data", Base64.getEncoder().encodeToString(data))
            .put("nonce", UUID.randomUUID().toString()).put("issuedAt", System.currentTimeMillis())
        return body.put("signature", identity.signSignal(canonical(body)))
    }

    fun send(recipient: String, session: UUID, kind: String, data: ByteArray) {
        require(fingerprint.matches(recipient) && recipient != identity.fingerprint)
        require(kind in kinds && data.size in 1..16384)
        val (status, _) = directory.request("/v1/signal", signed("send", recipient, session.toString(), kind, data))
        require(status == 201) { "Не удалось передать параметры соединения ($status)" }
    }

    /** Fetch at most one signal. The caller must acknowledge it only after
     * processing, and accept a session only from an explicitly trusted key.
     * Untrusted or malformed envelopes should be discarded and acknowledged.
     */
    fun poll(trusted: (String) -> Boolean): ConnectionSignal? {
        val (status, response) = directory.request("/v1/signal", signed("poll"), 32768)
        require(status == 200) { "Сигнальный канал недоступен ($status)" }
        val list = response.getJSONArray("signals")
        if (list.length() == 0) return null
        require(list.length() == 1)
        val body = list.getJSONObject(0)
        val id = UUID.fromString(body.getString("id")).toString()
        val verified = runCatching {
            val sender = body.getString("sender")
            require(fingerprint.matches(sender) && trusted(sender))
            require(body.getString("action") == "send" && body.getString("recipient") == identity.fingerprint)
            val session = UUID.fromString(body.getString("session")).toString()
            require(UUID.fromString(body.getString("nonce")).toString() == body.getString("nonce"))
            val time = body.getLong("issuedAt")
            val now = System.currentTimeMillis()
            require(time >= now - 120000 && time <= now + 120000)
            val kind = body.getString("kind")
            require(kind in kinds)
            val key = Base64.getDecoder().decode(body.getString("key"))
            require(key.size in 80..160 && PeerIdentity.fingerprint(key) == sender)
            val publicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(key))
            val signature = Base64.getDecoder().decode(body.getString("signature"))
            require(signature.size in 8..80)
            require(Signature.getInstance("SHA256withECDSA").apply {
                initVerify(publicKey)
                update(canonical(body))
            }.verify(signature))
            val bytes = Base64.getDecoder().decode(body.getString("data"))
            require(bytes.size in 1..16384)
            ConnectionSignal(id, sender, session, kind, bytes)
        }.getOrNull()
        if (verified == null) acknowledge(id)
        return verified
    }

    fun acknowledge(id: String) {
        require(UUID.fromString(id).toString() == id)
        val (status, _) = directory.request("/v1/signal", signed("ack", session = id))
        require(status == 200) { "Не удалось подтвердить сигнал ($status)" }
    }
}
