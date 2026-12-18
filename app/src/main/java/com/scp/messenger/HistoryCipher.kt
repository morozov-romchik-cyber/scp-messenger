package com.scp.messenger

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Account-specific, non-exportable encryption key. Never reuse a GCM IV. */
internal class HistoryCipher(accountKey: String) {
    private val alias = "scp_history_v1_" + accountKey

    private fun key(create: Boolean): SecretKey = synchronized(HistoryCipher::class.java) {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return@synchronized it }
        check(create) { "Ключ локальной истории недоступен" }
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build())
        }.generateKey()
    }

    private fun aad(id: String, peer: String): ByteArray =
        ("scp-history-v1:" + id.length + ":" + id + ":" + peer).toByteArray(Charsets.UTF_8)

    fun encrypt(id: String, peer: String, text: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(true))
        c.updateAAD(aad(id, peer))
        val encrypted = c.doFinal(text.toByteArray(Charsets.UTF_8))
        return "gcm1:" + Base64.encodeToString(c.iv + encrypted, Base64.NO_WRAP)
    }

    fun decrypt(id: String, peer: String, encoded: String): String {
        require(encoded.startsWith("gcm1:")) { "Неизвестный формат истории" }
        val bytes = Base64.decode(encoded.substring(5), Base64.NO_WRAP)
        require(bytes.size >= 28) { "Повреждённая запись" }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        c.updateAAD(aad(id, peer))
        return String(c.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)
    }
    // Separate authenticated domain for binary attachments.
    fun encryptFile(id: String, peer: String, data: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(true))
        c.updateAAD("scp-file-v1:$id:$peer".toByteArray(Charsets.UTF_8))
        return c.iv + c.doFinal(data)
    }

    fun decryptFile(id: String, peer: String, bytes: ByteArray): ByteArray {
        require(bytes.size >= 28)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        c.updateAAD("scp-file-v1:$id:$peer".toByteArray(Charsets.UTF_8))
        return c.doFinal(bytes.copyOfRange(12, bytes.size))
    }

}
