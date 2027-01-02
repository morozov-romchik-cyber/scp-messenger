package com.scp.messenger

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONObject
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.UUID

/** A device-local signing identity, separate from the local login password. */
internal class PeerIdentity(accountId: String) {
    private val alias = "scp_peer_v1_" + UUID.fromString(accountId).toString()
    private val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    init {
        synchronized(PeerIdentity::class.java) {
            keyStore.load(null)
            if (!keyStore.containsAlias(alias)) {
                KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply {
                    initialize(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                        .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .build())
                }.generateKeyPair()
                keyStore.load(null)
            }
        }
    }

    private val publicBytes = keyStore.getCertificate(alias).publicKey.encoded
    val fingerprint = fingerprint(publicBytes)

    internal fun signSignal(payload: ByteArray): String {
        require(payload.size in 1..24576)
        val signed = Signature.getInstance("SHA256withECDSA").apply {
            initSign(keyStore.getKey(alias, null) as java.security.PrivateKey)
            update(payload)
        }.sign()
        return Base64.getEncoder().encodeToString(signed)
    }

    internal fun signRelay(payload: ByteArray): String {
        require(payload.size in 1..190000)
        return Base64.getEncoder().encodeToString(Signature.getInstance("SHA256withECDSA").apply { initSign(keyStore.getKey(alias,null) as java.security.PrivateKey)
            var pos=0
            while(pos<payload.size){
                val n=minOf(8192,payload.size-pos)
                update(payload,pos,n)
                pos+=n
            }
        }.sign())
    }

    fun directoryClaim(username: String): JSONObject {
        require(validName(username))
        val name = username.lowercase(java.util.Locale.ROOT)
        val time = System.currentTimeMillis()
        val signature = Signature.getInstance("SHA256withECDSA").apply {
            initSign(keyStore.getKey(alias, null) as java.security.PrivateKey)
            update(("scp-directory-claim-v1\n" + name + "\n" + time).toByteArray(Charsets.UTF_8))
        }.sign()
        return JSONObject().put("username", name).put("issuedAt", time)
            .put("key", Base64.getEncoder().encodeToString(publicBytes))
            .put("signature", Base64.getEncoder().encodeToString(signature))
    }

    fun announcement(username: String): ByteArray {
        require(validName(username))
        val time = System.currentTimeMillis()
        val signature = Signature.getInstance("SHA256withECDSA").apply {
            initSign(keyStore.getKey(alias, null) as java.security.PrivateKey)
            update(payload(username, time))
        }.sign()
        return JSONObject().put("protocol", PROTOCOL).put("username", username)
            .put("issuedAt", time).put("key", Base64.getEncoder().encodeToString(publicBytes))
            .put("signature", Base64.getEncoder().encodeToString(signature))
            .toString().toByteArray(Charsets.UTF_8)
    }

    companion object {
        private const val PROTOCOL = "scp-presence-2"
        private fun validName(name: String) = name.matches(Regex("[a-zA-Z0-9_]{3,32}"))
        private fun payload(name: String, time: Long) =
            (PROTOCOL + "\n" + name + "\n" + time).toByteArray(Charsets.UTF_8)

        fun fingerprint(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
            .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }

        /** Proof of key possession, NOT proof of a globally unique username.
         * A replay within the time window remains possible; authenticate the
         * live connection separately before any message exchange.
         */
        fun verify(packet: ByteArray, address: String, now: Long = System.currentTimeMillis()): NearbyPeer {
            require(packet.size in 1..1023)
            val obj = JSONObject(String(packet, Charsets.UTF_8))
            require(obj.getString("protocol") == PROTOCOL)
            val name = obj.getString("username")
            require(validName(name))
            val time = obj.getLong("issuedAt")
            require(time >= now - 60_000L && time <= now + 60_000L)
            val encoded = Base64.getDecoder().decode(obj.getString("key"))
            require(encoded.size in 80..160)
            val publicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(encoded)) as ECPublicKey
            require(publicKey.params.curve.field.fieldSize == 256)
            val signature = Base64.getDecoder().decode(obj.getString("signature"))
            require(signature.size in 8..80)
            require(Signature.getInstance("SHA256withECDSA").apply {
                initVerify(publicKey)
                update(payload(name, time))
            }.verify(signature))
            return NearbyPeer(fingerprint(encoded), name, address, time)
        }
    }
}
