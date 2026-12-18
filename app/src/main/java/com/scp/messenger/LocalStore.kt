package com.scp.messenger

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import org.json.JSONObject
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.UUID
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest

data class LocalMessage(val id: String, val peer: String, val body: String, val outgoing: Boolean, val createdAt: Long, val state: String, val kind: String = "text", val linked: Boolean = false, val size: Long = -1L)

class LocalStore(context: Context, accountKey: String) : SQLiteOpenHelper(context.applicationContext, "scp_" + accountKey + ".db", null, 6) {
    private val resolver = context.applicationContext.contentResolver
    private val attachments = File(context.applicationContext.filesDir, "scp_files_" + accountKey)
    private val cipher = HistoryCipher(accountKey)

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        // This PRAGMA returns a result row; execSQL can reject it on Android SQLite.
        db.rawQuery("PRAGMA secure_delete = ON", null).use { it.moveToFirst() }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE messages (id TEXT PRIMARY KEY, peer TEXT NOT NULL, body TEXT NOT NULL, outgoing INTEGER NOT NULL, created_at INTEGER NOT NULL, state TEXT NOT NULL, kind TEXT NOT NULL DEFAULT 'text', source TEXT, file_size INTEGER NOT NULL DEFAULT -1)")
        db.execSQL("CREATE TABLE contacts (peer TEXT PRIMARY KEY)")
        db.execSQL("CREATE INDEX messages_peer_time ON messages(peer, created_at)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        require(oldVersion in 1..5 && newVersion == 6) { "Unsupported database migration" }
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
        if (oldVersion < 4) db.execSQL("ALTER TABLE messages ADD COLUMN kind TEXT NOT NULL DEFAULT 'text'")
        if (oldVersion < 5) db.execSQL("ALTER TABLE messages ADD COLUMN source TEXT")
        db.execSQL("ALTER TABLE messages ADD COLUMN file_size INTEGER NOT NULL DEFAULT -1")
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

    fun insert(message: LocalMessage, source: String? = null): Boolean {
        require(source == null || (message.outgoing && message.kind == "file"))
        val values = ContentValues().apply {
            put("id", message.id)
            put("peer", message.peer)
            put("body", cipher.encrypt(message.id, message.peer, message.body))
            put("outgoing", if (message.outgoing) 1 else 0)
            put("created_at", message.createdAt)
            put("state", message.state)
            put("kind", message.kind)
            put("file_size", message.size)
            if (source != null) put("source", source)
        }
        return writableDatabase.insertWithOnConflict("messages", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    companion object {
        fun safeFileName(value: String): String = value.substringAfterLast('/').substringAfterLast('\\')
            .filter { !it.isISOControl() }.take(160).trim().ifBlank { "attachment" }
    }

    private fun attachmentPath(id: String): File = File(attachments, UUID.fromString(id).toString() + ".enc")

    private data class Original(val uri: Uri, val hash: ByteArray)

    class SourceUnavailable : java.io.IOException("Исходный файл удалён, изменён или недоступен. Прикрепите его заново.")

    private fun original(message: LocalMessage): Original? {
        val encrypted = readableDatabase.query("messages", arrayOf("source"), "id = ? AND peer = ? AND outgoing = 1", arrayOf(message.id, message.peer), null, null, null).use {
            if (it.moveToFirst() && !it.isNull(0)) it.getString(0) else null
        } ?: return null
        val data = JSONObject(cipher.decrypt(message.id + "-source", message.peer, encrypted))
        return Original(Uri.parse(data.getString("uri")), Base64.decode(data.getString("sha256"), Base64.NO_WRAP))
    }

    private fun openOriginal(uri: Uri): InputStream = try {
        resolver.openInputStream(uri) ?: throw SourceUnavailable()
    } catch (e: SourceUnavailable) { throw e }
      catch (e: java.io.IOException) { throw SourceUnavailable() }
      catch (e: SecurityException) { throw SourceUnavailable() }

    private fun readOriginal(input: InputStream, buffer: ByteArray): Int = try {
        input.read(buffer)
    } catch (e: java.io.IOException) { throw SourceUnavailable() }
      catch (e: SecurityException) { throw SourceUnavailable() }

    private fun scanOriginal(uri: Uri): Pair<ByteArray, Long> = openOriginal(uri).use { input ->
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65536)
        var size = 0L
        while (true) {
            val n = readOriginal(input, buffer)
            if (n < 0) break
            if (n > 0) { digest.update(buffer, 0, n); size += n }
        }
        digest.digest() to size
    }

    private fun digestOriginal(uri: Uri): ByteArray = scanOriginal(uri).first

    /** Outgoing files and favorites retain a read-only document reference, never a private copy. */
    fun saveAttachment(peer: String, name: String, uri: Uri): LocalMessage {
        require(uri.scheme == "content")
        try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            error("Выберите файл из постоянного хранилища телефона")
        }
        val (hash, size) = scanOriginal(uri)
        val message = LocalMessage(UUID.randomUUID().toString(), peer, safeFileName(name), true,
            System.currentTimeMillis(), if (peer == "local-favorites") "saved" else "pending", "file", true, size)
        val metadata = JSONObject().put("uri", uri.toString()).put("sha256", Base64.encodeToString(hash, Base64.NO_WRAP))
        val encrypted = cipher.encrypt(message.id + "-source", peer, metadata.toString())
        check(insert(message, encrypted)) { "Не удалось сохранить ссылку на файл" }
        return message
    }

    fun originalUri(message: LocalMessage): Uri {
        val source = original(message) ?: throw SourceUnavailable()
        if (!MessageDigest.isEqual(digestOriginal(source.uri), source.hash)) throw SourceUnavailable()
        return source.uri
    }

    fun markSourceUnavailable(message: LocalMessage) {
        if (!message.outgoing || !message.linked || message.state != "pending") return
        writableDatabase.update("messages", ContentValues().apply { put("state", "source_unavailable") },
            "id = ? AND peer = ? AND state = 'pending'", arrayOf(message.id, message.peer))
    }

    fun message(peer: String, id: String): LocalMessage? = read("peer = ? AND id = ?", arrayOf(peer,id)).firstOrNull()

    fun receiveOffer(offer: LocalMessage): Boolean {
        require(!offer.outgoing && offer.kind == "file" && offer.body == safeFileName(offer.body) && offer.size >= -1)
        val old = message(offer.peer, offer.id)
        if (old != null) return !old.outgoing && (old.state == "revoked" || old.state == "hidden" ||
            (old.kind == "file" && old.body == offer.body))
        return insert(offer.copy(state = "offered"))
    }

    fun requestDownload(item: LocalMessage) {
        require(!item.outgoing && item.kind == "file")
        check(writableDatabase.update("messages", ContentValues().apply { put("state", "download_requested") },
            "id = ? AND peer = ? AND outgoing = 0 AND kind = 'file' AND state IN ('offered','download_unavailable')",
            arrayOf(item.id,item.peer)) == 1) { "Файл недоступен" }
    }
    fun downloads(peer: String): List<LocalMessage> =
        read("peer = ? AND outgoing = 0 AND kind = 'file' AND state = 'download_requested'", arrayOf(peer))
    fun downloadRequested(item: LocalMessage): Boolean = fileState(item) == "download_requested"
    fun markDownloadUnavailable(item: LocalMessage) {
        writableDatabase.update("messages", ContentValues().apply { put("state", "download_unavailable") },
            "id = ? AND peer = ? AND outgoing = 0 AND state = 'download_requested'", arrayOf(item.id,item.peer))
    }
    fun canServe(item: LocalMessage): Boolean =
        item.outgoing && item.kind == "file" && item.peer != "local-favorites" && fileState(item) in setOf("pending","delivered")

    fun receiveDownload(item: LocalMessage, data: InputStream): Boolean {
        require(!item.outgoing && item.kind == "file" && downloadRequested(item))
        check(attachments.isDirectory || attachments.mkdirs())
        val temp = File.createTempFile("scp-download-", ".tmp", attachments)
        var count = 0L
        val counted = object : java.io.FilterInputStream(data) {
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                val n = super.read(b,off,len)
                if (n > 0) { count += n; require(item.size < 0 || count <= item.size) }
                return n
            }
        }
        try {
            temp.outputStream().buffered().use { out ->
                cipher.encryptStream(item.id,item.peer,counted,out) {
                    check(downloadRequested(item))
                    check(attachments.usableSpace > 32L * 1024 * 1024) { "Недостаточно свободного места" }
                }
            }
            require(item.size < 0 || count == item.size)
            synchronized(this) {
                if (!downloadRequested(item)) return false
                val target = attachmentPath(item.id)
                check(!target.exists() || target.delete())
                check(temp.renameTo(target))
                try {
                    val updated = writableDatabase.update("messages",ContentValues().apply {
                        put("state","delivered"); put("file_size",count)
                    },"id = ? AND peer = ? AND state = 'download_requested'",arrayOf(item.id,item.peer))
                    if (updated != 1) { target.delete(); return false }
                } catch(e: Exception) { target.delete(); throw e }
            }
            return true
        } finally { temp.delete() }
    }

    private fun fileState(message: LocalMessage): String? =
        readableDatabase.query("messages", arrayOf("state"), "id = ? AND peer = ? AND kind = 'file'",
            arrayOf(message.id, message.peer), null, null, null).use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    fun filePending(message: LocalMessage): Boolean = fileState(message) == "pending"

    /** Only delete app-owned encrypted blobs. Never delete the document URI or an exported file.
     * A durable tombstone prevents queued retries and incoming duplicates from restoring it.
     */
    @Synchronized fun deleteAttachment(message: LocalMessage) {
        require(message.kind == "file")
        val db = writableDatabase
        val args = arrayOf(message.id, message.peer)
        val state = fileState(message) ?: error("Файл не найден")
        if (state == "file_deleted") return
        val mark = ContentValues().apply { put("state", "file_delete_pending"); putNull("source") }
        check(db.update("messages", mark, "id = ? AND peer = ? AND kind = 'file'", args) == 1)
        val target = attachmentPath(message.id)
        if (target.exists()) check(target.delete() || !target.exists()) { "Не удалось удалить локальную копию" }
        check(db.update("messages", ContentValues().apply { put("state", "file_deleted") },
            "id = ? AND peer = ? AND state = 'file_delete_pending'", args) == 1)
    }

    fun writeAttachment(message: LocalMessage, output: OutputStream) {
        require(message.kind == "file")
        val state = fileState(message)
        check(state != null && state !in setOf("file_deleted", "file_delete_pending", "offered", "download_requested", "download_unavailable", "hidden", "revoked")) { "Файл удалён с устройства" }
        val source = original(message)
        if (source != null) {
            // Validate before transmitting, then verify the exact bytes streamed.
            if (!MessageDigest.isEqual(digestOriginal(source.uri), source.hash)) throw SourceUnavailable()
            val digest = MessageDigest.getInstance("SHA-256")
            openOriginal(source.uri).use { input ->
                val buffer = ByteArray(65536)
                while (true) {
                    val n = readOriginal(input, buffer)
                    if (n < 0) break
                    if (n > 0) {
                        digest.update(buffer, 0, n)
                        output.write(buffer, 0, n)
                    }
                }
            }
            if (!MessageDigest.isEqual(digest.digest(), source.hash)) throw SourceUnavailable()
        } else {
            attachmentPath(message.id).inputStream().buffered().use {
                cipher.decryptStream(message.id, message.peer, it, output)
            }
        }
    }

    fun acknowledge(peer: String, id: String): Boolean {
        val values = ContentValues().apply { put("state", "delivered") }
        return writableDatabase.update("messages", values, "peer = ? AND id = ? AND outgoing = 1 AND state = 'pending'", arrayOf(peer, id)) == 1
    }

    fun files(): List<LocalMessage> = read("kind = ? AND state != ?", arrayOf("file", "file_deleted")).asReversed()

    fun history(peer: String): List<LocalMessage> = read("peer = ?", arrayOf(peer))

    fun pending(peer: String): List<LocalMessage> = read("peer = ? AND outgoing = 1 AND state = 'pending'", arrayOf(peer))

    private fun read(selection: String, args: Array<String>): List<LocalMessage> {
        val result = mutableListOf<LocalMessage>()
        readableDatabase.query("messages", arrayOf("id", "peer", "body", "outgoing", "created_at", "state", "kind", "source", "file_size"), selection, args, null, null, "created_at ASC, id ASC").use { cursor ->
            while (cursor.moveToNext()) {
                result.add(LocalMessage(cursor.getString(0), cursor.getString(1), cipher.decrypt(cursor.getString(0), cursor.getString(1), cursor.getString(2)), cursor.getInt(3) != 0, cursor.getLong(4), cursor.getString(5), cursor.getString(6), !cursor.isNull(7), cursor.getLong(8)))
            }
        }
        return result
    }
}
