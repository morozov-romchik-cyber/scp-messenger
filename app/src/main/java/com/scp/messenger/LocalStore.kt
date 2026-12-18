package com.scp.messenger

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.UUID
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest

data class LocalMessage(val id: String, val peer: String, val body: String, val outgoing: Boolean, val createdAt: Long, val state: String, val kind: String = "text")

class LocalStore(context: Context, accountKey: String) : SQLiteOpenHelper(context.applicationContext, "scp_" + accountKey + ".db", null, 4) {
    private val attachments = File(context.applicationContext.filesDir, "scp_files_" + accountKey)
    private val cipher = HistoryCipher(accountKey)

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        // This PRAGMA returns a result row; execSQL can reject it on Android SQLite.
        db.rawQuery("PRAGMA secure_delete = ON", null).use { it.moveToFirst() }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE messages (id TEXT PRIMARY KEY, peer TEXT NOT NULL, body TEXT NOT NULL, outgoing INTEGER NOT NULL, created_at INTEGER NOT NULL, state TEXT NOT NULL, kind TEXT NOT NULL DEFAULT 'text')")
        db.execSQL("CREATE TABLE contacts (peer TEXT PRIMARY KEY)")
        db.execSQL("CREATE INDEX messages_peer_time ON messages(peer, created_at)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        require(oldVersion in 1..3 && newVersion == 4) { "Unsupported database migration" }
        if (oldVersion == 1) {
            db.execSQL("CREATE TABLE contacts (peer TEXT PRIMARY KEY)")
            db.execSQL("INSERT OR IGNORE INTO contacts SELECT DISTINCT peer FROM messages")
        }
        // SQLiteOpenHelper runs the upgrade in a transaction. Migrate bounded batches
        // without changing message IDs, timestamps, delivery state or contacts.
        if (oldVersion < 3) {
        var lastRow = 0L
        while (true) {
            val batch = mutableListOf<Triple<String, String, String>>()
            db.rawQuery("SELECT rowid, id, peer, body FROM messages WHERE rowid > ? ORDER BY rowid LIMIT 100", arrayOf(lastRow.toString())).use { cursor ->
                while (cursor.moveToNext()) {
                    lastRow = cursor.getLong(0)
                    batch.add(Triple(cursor.getString(1), cursor.getString(2), cursor.getString(3)))
                }
            }
            if (batch.isEmpty()) break
            for ((id, peer, body) in batch) {
                val values = ContentValues().apply { put("body", cipher.encrypt(id, peer, body)) }
                check(db.update("messages", values, "id = ?", arrayOf(id)) == 1)
            }
        }
        }
        db.execSQL("ALTER TABLE messages ADD COLUMN kind TEXT NOT NULL DEFAULT 'text'")
    }

    fun addContact(peer: String) {
        require(peer.matches(Regex("[a-zA-Z0-9_]{3,32}")))
        writableDatabase.insertWithOnConflict("contacts", null, ContentValues().apply { put("peer", peer.lowercase(java.util.Locale.ROOT)) }, SQLiteDatabase.CONFLICT_IGNORE)
    }

    fun contacts(): List<String> {
        val result = mutableListOf<String>()
        readableDatabase.query("contacts", arrayOf("peer"), null, null, null, null, "peer ASC").use {
            while (it.moveToNext()) result.add(it.getString(0))
        }
        return result
    }

    fun enqueue(peer: String, body: String): LocalMessage {
        require(peer.isNotBlank() && body.isNotBlank())
        val message = LocalMessage(UUID.randomUUID().toString(), peer, body, true, System.currentTimeMillis(), "pending")
        check(insert(message)) { "Не удалось сохранить сообщение" }
        return message
    }

    fun saveFavorite(body: String): LocalMessage {
        require(body.isNotBlank())
        val message = LocalMessage(UUID.randomUUID().toString(), "local-favorites", body, true, System.currentTimeMillis(), "saved")
        check(insert(message)) { "Не удалось сохранить заметку" }
        return message
    }

    fun insert(message: LocalMessage): Boolean {
        val values = ContentValues().apply {
            put("id", message.id)
            put("peer", message.peer)
            put("body", cipher.encrypt(message.id, message.peer, message.body))
            put("outgoing", if (message.outgoing) 1 else 0)
            put("created_at", message.createdAt)
            put("state", message.state)
            put("kind", message.kind)
        }
        return writableDatabase.insertWithOnConflict("messages", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    companion object {
        fun safeFileName(value: String): String = value.substringAfterLast('/').substringAfterLast('\\')
            .filter { !it.isISOControl() }.take(160).trim().ifBlank { "attachment" }
    }

    private fun attachmentPath(id: String): File = File(attachments, UUID.fromString(id).toString() + ".enc")

    fun saveAttachment(peer: String, name: String, data: InputStream): LocalMessage {
        val message = LocalMessage(UUID.randomUUID().toString(), peer, safeFileName(name), true,
            System.currentTimeMillis(), if (peer == "local-favorites") "saved" else "pending", "file")
        check(receiveAttachment(message, data)) { "Не удалось сохранить файл" }
        return message
    }

    @Synchronized fun receiveAttachment(message: LocalMessage, data: InputStream): Boolean {
        require(message.kind == "file" && message.body == safeFileName(message.body))
        val old = history(message.peer).firstOrNull { it.id == message.id }
        if (old != null && (old.kind != "file" || old.outgoing != message.outgoing || old.body != message.body)) return false
        check(attachments.isDirectory || attachments.mkdirs())
        val target = attachmentPath(message.id)
        if (old == null && target.exists()) return false
        val temp = File.createTempFile("scp-", ".tmp", attachments)
        try {
            val hash = temp.outputStream().buffered().use { out ->
                cipher.encryptStream(message.id, message.peer, data, out) {
                    check(attachments.usableSpace > 32L * 1024 * 1024) { "Недостаточно свободного места" }
                }
            }
            if (old != null) {
                val digest = MessageDigest.getInstance("SHA-256")
                writeAttachment(old, DigestOutputStream(object : OutputStream() {
                    override fun write(b: Int) {}
                    override fun write(b: ByteArray, off: Int, len: Int) {}
                }, digest))
                return MessageDigest.isEqual(hash, digest.digest())
            }
            check(temp.renameTo(target))
            try {
                if (!insert(message)) { target.delete(); return false }
            } catch (e: Exception) { target.delete(); throw e }
            return true
        } finally { temp.delete() }
    }

    fun writeAttachment(message: LocalMessage, output: OutputStream) {
        require(message.kind == "file")
        attachmentPath(message.id).inputStream().buffered().use {
            cipher.decryptStream(message.id, message.peer, it, output)
        }
    }

    fun acknowledge(peer: String, id: String): Boolean {
        val values = ContentValues().apply { put("state", "delivered") }
        return writableDatabase.update("messages", values, "peer = ? AND id = ? AND outgoing = 1", arrayOf(peer, id)) == 1
    }

    fun files(): List<LocalMessage> = read("kind = ?", arrayOf("file")).asReversed()

    fun history(peer: String): List<LocalMessage> = read("peer = ?", arrayOf(peer))

    fun pending(peer: String): List<LocalMessage> = read("peer = ? AND outgoing = 1 AND state = 'pending'", arrayOf(peer))

    private fun read(selection: String, args: Array<String>): List<LocalMessage> {
        val result = mutableListOf<LocalMessage>()
        readableDatabase.query("messages", arrayOf("id", "peer", "body", "outgoing", "created_at", "state", "kind"), selection, args, null, null, "created_at ASC, id ASC").use { cursor ->
            while (cursor.moveToNext()) {
                result.add(LocalMessage(cursor.getString(0), cursor.getString(1), cipher.decrypt(cursor.getString(0), cursor.getString(1), cursor.getString(2)), cursor.getInt(3) != 0, cursor.getLong(4), cursor.getString(5), cursor.getString(6)))
            }
        }
        return result
    }
}
