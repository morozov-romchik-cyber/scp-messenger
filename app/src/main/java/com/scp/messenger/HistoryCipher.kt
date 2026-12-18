package com.scp.messenger

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.io.InputStream
import java.io.OutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.MessageDigest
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

    private val fileMagic = "SCPF2GCM".toByteArray(Charsets.US_ASCII)
    private fun chunkAad(id: String, peer: String, index: Long, length: Int): ByteArray =
        ("scp-file-v2:$id:$peer:$index:$length").toByteArray(Charsets.UTF_8)

    /** Each chunk has its own random nonce and authenticated position.
     * An authenticated empty final chunk detects truncation. Memory is bounded.
     */
    fun encryptStream(id: String, peer: String, input: InputStream, output: OutputStream, checkSpace: () -> Unit): ByteArray {
        val out = DataOutputStream(output)
        val digest = MessageDigest.getInstance("SHA-256")
        val secret = key(true)
        val buffer = ByteArray(64 * 1024)
        var index = 0L
        out.write(fileMagic)
        while (true) {
            val n = input.read(buffer)
            if (n == 0) continue
            val length = maxOf(0, n)
            checkSpace()
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, secret)
            c.updateAAD(chunkAad(id, peer, index, length))
            require(c.iv.size == 12)
            out.writeInt(length)
            out.write(c.iv)
            out.write(c.doFinal(buffer, 0, length))
            if (length == 0) break
            digest.update(buffer, 0, length)
            index++
        }
        out.flush()
        return digest.digest()
    }

    fun decryptStream(id: String, peer: String, input: InputStream, output: OutputStream) {
        val source = java.io.PushbackInputStream(input, fileMagic.size)
        val header = ByteArray(fileMagic.size)
        DataInputStream(source).readFully(header)
        if (!header.contentEquals(fileMagic)) {
            // Previous releases stored a single AES-GCM record, max 8 MiB.
            source.unread(header)
            val old = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(65536)
            while (true) {
                val n = source.read(buffer)
                if (n < 0) break
                require(old.size() + n <= 8 * 1024 * 1024 + 28) { "Invalid legacy attachment" }
                old.write(buffer, 0, n)
            }
            output.write(decryptFile(id, peer, old.toByteArray()))
            return
        }
        val data = DataInputStream(source)
        val secret = key(false)
        var index = 0L
        while (true) {
            val n = data.readInt()
            require(n in 0..65536)
            val iv = ByteArray(12).also { data.readFully(it) }
            val encrypted = ByteArray(n + 16).also { data.readFully(it) }
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, iv))
            c.updateAAD(chunkAad(id, peer, index, n))
            val plain = c.doFinal(encrypted)
            if (n == 0) {
                require(data.read() == -1) { "Unexpected trailing bytes" }
                break
            }
            output.write(plain)
            index++
        }
    }


    // Seek over earlier encrypted records without loading the complete clip into RAM.
    fun range(file: java.io.File,id: String,peer: String,offset: Long,length: Int): ByteArray {
        val result = ByteArray(length)
        val secret = key(false)
        java.io.RandomAccessFile(file,"r").use { input ->
            require(ByteArray(fileMagic.size).also { input.readFully(it) }.contentEquals(fileMagic))
            var pos = 0L
            var index = 0L
            while (pos < offset + length) {
                val n = input.readInt()
                require(n in 1..65536)
                if (pos+n <= offset) input.seek(input.filePointer + 28L + n)
                else {
                    val iv = ByteArray(12).also { input.readFully(it) }
                    val ciphertext = ByteArray(n+16).also { input.readFully(it) }
                    val c = Cipher.getInstance("AES/GCM/NoPadding")
                    c.init(Cipher.DECRYPT_MODE,secret,GCMParameterSpec(128,iv))
                    c.updateAAD(chunkAad(id,peer,index,n))
                    c.doFinal(ciphertext).copyInto(result,maxOf(0L,pos-offset).toInt(),maxOf(0L,offset-pos).toInt(),minOf(n.toLong(),offset+length-pos).toInt())
                }
                pos += n
                index++
            }
        }
        return result
    }
}
