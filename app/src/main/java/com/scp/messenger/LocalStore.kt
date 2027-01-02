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

data class LocalMessage(val id: String, val peer: String, val body: String, val outgoing: Boolean, val createdAt: Long, val state: String, val kind: String = "text", val linked: Boolean = false, val size: Long = -1L, val replyTo: String? = null, val replyPreview: String? = null, val reaction: String? = null, val peerReaction: String? = null, val forwarded: Boolean = false, val caption: String = "", val revision: Long = 0L)

internal class RankLimit(reason:String):IllegalStateException(reason)
class LocalStore(context: Context, accountKey: String) : SQLiteOpenHelper(context.applicationContext, "scp_" + accountKey + ".db", null, 9) {
    private val app = context.applicationContext
    @Volatile var alertAccount: String? = null
    private val maintenance=app.getSharedPreferences("maintenance_"+accountKey,Context.MODE_PRIVATE)
    internal fun expel(until:Long) {
        val uid=alertAccount ?: return
        val session=RelaySession.current()?.takeIf{it.uid==uid} ?: return
        if(until==ENDED_LOGIN)access(app,uid).edit().remove("login-device").commit() else app.getSharedPreferences("network_lock",Context.MODE_PRIVATE).edit().putLong("until",until).putString("uid",uid).commit()
        session.expelled.value=until
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            if(RelaySession.current()===session){
                runCatching{LocalAuth(app).logout()}
                LiveCall.logout()
                MessageAlerts.stop(app)
            }
        }
    }
    internal fun clearBefore(stamp:Long):Boolean {
        if(stamp<=maintenance.getLong("wipe",0L) || stamp>System.currentTimeMillis()+120000)return false
        val db=writableDatabase
        val where="created_at<=? AND peer!='local-favorites' AND kind!='room'"
        val args=arrayOf(stamp.toString())
        db.beginTransaction()
        try {
            read("$where AND kind='file' AND state NOT IN ('file_deleted','hidden','revoked')",args).forEach {deleteAttachment(it)}
            db.delete("messages",where,args)
            db.delete("planned",null,null)
            db.execSQL("DROP TABLE IF EXISTS local_trash")
            db.setTransactionSuccessful()
        } finally {db.endTransaction()}
        maintenance.edit().putLong("wipe",stamp).apply()
        return true
    }
    private fun trashTable(db:SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS local_trash (id TEXT PRIMARY KEY, peer TEXT, body TEXT, stamp INTEGER)")
        db.delete("local_trash","stamp<?",arrayOf((System.currentTimeMillis()-86400000L).toString()))
    }
    internal fun trash(clear:Boolean=false):List<String>{
        val db=writableDatabase
        trashTable(db)
        if(clear)db.delete("local_trash",null,null)
        return db.rawQuery("SELECT id,peer,body,stamp FROM local_trash ORDER BY stamp DESC LIMIT 100",null).use { c ->
            buildList {while(c.moveToNext())add(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(c.getLong(3)))+" • "+c.getString(1).take(10)+"\n"+cipher.decrypt("trash-"+c.getString(0),c.getString(1),c.getString(2)))}
        }
    }
    private val privacy get()=alertAccount?.let{app.getSharedPreferences("scp_presence_"+it,0)}
    internal val cache998=app.getSharedPreferences("offline998_"+accountKey,Context.MODE_PRIVATE)
    internal val relayAccepted=app.getSharedPreferences("relay_accepted_"+accountKey,Context.MODE_PRIVATE)
    internal fun queuedCount(peer:String,accepted:Set<String>)=readableDatabase.rawQuery("SELECT id FROM messages WHERE id NOT IN (SELECT id FROM stories124) AND peer=? AND state='pending' AND outgoing=1 AND kind IN ('text','file')",arrayOf(peer)).use{cursor->
        val uploads=cache998.all.filter{it.key.startsWith("job:") && it.value==peer}.keys.map{it.removePrefix("job:")}.toSet()
        var count=uploads.count{message(peer,it)?.isStory124()==false}
        while(cursor.moveToNext())if(cursor.getString(0) !in accepted && cursor.getString(0) !in uploads)count++
        count+=android.database.DatabaseUtils.longForQuery(readableDatabase,
            "SELECT count(*) FROM messages WHERE peer=? AND outgoing=0 AND state='download_requested' AND id NOT IN (SELECT id FROM stories124)",arrayOf(peer)).toInt()
        count
    }
    internal fun syncPremium(end:Long){
        val p=privacy?:return
        if(p.getLong("premiumEnd",0)!=end)p.edit().putLong("premiumEnd",end).apply()
    }
    internal fun economic()=privacy?.getBoolean("economy",true)!=false
    internal fun loginSession()=loginId(app,requireNotNull(alertAccount))
    internal fun syncPresenceRole(allowed:Boolean){
        val p=privacy?:return
        if(allowed!=p.getBoolean("canHidePresence",false)){
            val e=p.edit().putBoolean("canHidePresence",allowed)
            if(!allowed)e.remove("hidePresence")
            e.apply()
        }
    }
    internal fun privacyPoll():String{
        val p=privacy
        val hide=p?.getBoolean("canHidePresence",false)==true && p.getBoolean("hidePresence",false)
        return (if(hide)"privacy1" else "privacy0")+(p?.getInt("invites",0)?:0)
    }
    internal fun acceptsIncoming(kind:String,body:String,known:Boolean):Boolean{
        val prefs=privacy?:return true
        fun allows(k:String)=when(prefs.getInt(k,0)){0->true;1->known;else->false}
        if(!allows("messages"))return false
        if(kind=="voice" || kind=="offer" && body.matches(Regex("voice-[0-9]+[.]m4a")))return allows("audio")
        if(kind=="text" && giftNumber(noteStyle(body).text)!=null)return allows("gifts")
        return true
    }
    internal fun bulletin(json:JSONObject) {
        val uid=alertAccount ?: return
        val prefs=MessageAlerts.prefs(app,uid)
        if(prefs.getString("lastBulletin","")!=json.optString("id")){
            prefs.edit().putString("lastBulletin",json.optString("id")).apply()
            RelaySession.current()?.takeIf { it.uid==uid }?.announcement?.value=json.optString("detail").take(200)
        }
    }
    internal val receipts = app.getSharedPreferences("receipt_queue_"+accountKey,Context.MODE_PRIVATE)
    val clipProgress = app.getSharedPreferences("clip_queue_"+accountKey,Context.MODE_PRIVATE)
    private val resolver = context.applicationContext.contentResolver
    private val attachments = File(context.applicationContext.filesDir, "scp_files_" + accountKey)
    private val cipher = HistoryCipher(accountKey)

    private val cards = app.getSharedPreferences("profile_cache_"+accountKey,Context.MODE_PRIVATE)
    @Volatile private var pcRoute=""
    @Volatile private var pcUntil=0L
    private fun pcPacket(op:String)=JSONObject().put("kind","rtc").put("event","desktop112").put("time",System.currentTimeMillis()).put("op",op)
    internal fun prefs113()=requireNotNull(privacy)
    internal fun unlocked113(peer:String)=alertAccount?.let{!pinSet(app,it,"d-"+peer)}==true
    internal fun desktop112(sender:String,b:JSONObject,id:String):JSONObject?{
        val uid=alertAccount?:return null
        val trust=TrustedPeers(app,uid)
        val now=System.currentTimeMillis()
        if(RelaySession.current()?.uid!=uid || sender!=privacy?.getString("desktop112","") || trust.isBlocked(sender) || b.optLong("time") !in (now-60000)..(now+30000))return null
        val names=trust.list().associate{it.id to it.username}
        val op=b.getString("op")
        if(op=="stats113")return pcPacket("stats113")
        if(op=="attachment"){
            val peer=b.getString("peer")
            val key=b.getString("id")
            val offset=b.getLong("offset")
            val reply=pcPacket("attachment").put("id",key).put("peer",peer).put("offset",offset)
            val m=message(peer,key)?:return reply
            if(!unlocked113(peer) || m.kind!="file" || m.size !in 1L..33554432L || offset !in 0L until m.size || offset%VIDEO_BLOCK!=0L ||
               m.style6().hidden || m.style6().until!=0L || m.markedAdult() || m.state !in setOf("pending","delivered","read","saved"))return reply
            val bytes=runCatching{
                if(canServe(m))serveRange(m,offset) else {
                    val ref=blobOf(m)
                    cipher.range(attachmentPath(ref.first),ref.first,ref.second,offset,minOf(VIDEO_BLOCK.toLong(),m.size-offset).toInt())
                }
            }.getOrNull()?:return reply
            return reply.put("bytes",Base64.encodeToString(bytes,Base64.NO_WRAP))
        }
        if(op=="console114")return pcPacket(op)
        if(op=="revise114"){
            val peer=b.getString("peer")
            val m=message(peer,b.getString("id"))
            val result=runCatching {
                require(m!=null && m.kind=="text" && unlocked113(peer) && !m.style6().hidden && m.style6().until==0L && !trust.isBlocked(peer))
                when(b.getString("action")){
                    "edit" -> editMessage(m,b.getString("text"))
                    "hide" -> deleteMessage(m,false)
                    "delete" -> if(m.state!="revoked")deleteMessage(m,true)
                    else -> error("invalid")
                }
            }
            return pcPacket(op).put("ok",result.isSuccess)
        }
        if(op=="page"){
            val after=b.getLong("after")
            val rows=org.json.JSONArray()
            val roomsById=rooms().associate{it.id to it.display}
            val v4=b.optBoolean("changes")
            val keys=mutableListOf<Long>()
            val map=mutableMapOf<Long,Pair<String,String>>()
            val sql=if(v4)"SELECT seq,peer,mid FROM desktop114 WHERE seq>? ORDER BY seq LIMIT 81" else
                "SELECT rowid,peer,id FROM messages WHERE rowid>? AND kind IN ('text','group','file','call') AND state NOT IN ('hidden','revoked','file_deleted') ORDER BY rowid LIMIT 81"
            readableDatabase.rawQuery(sql,arrayOf(after.toString())).use{c->while(c.moveToNext()){
                val k=c.getLong(0)
                keys.add(k)
                map[k]=c.getString(1) to c.getString(2)
            }}
            var cursor=after
            var bytes=0
            for(k in keys.take(80)){
                val (peer,mid)=map.getValue(k)
                val m=read("peer=? AND id=? AND state NOT IN ('hidden','revoked','file_deleted','file_delete_pending')",arrayOf(peer,mid)).firstOrNull()
                if(v4 && m==null && peer!=sender && unlocked113(peer) && !pinSet(app,uid,"g-"+peer))
                    rows.put(JSONObject().put("peer",peer).put("id",mid).put("removed",true))
                if(m!=null && m.peer!=sender && !pinSet(app,uid,(if(m.kind=="group")"g-" else "d-")+m.peer)){
                    val group=if(m.kind=="group")JSONObject(m.body) else null
                    val style=if(group==null)m.style6() else noteStyle(group.optString("text"))
                    if(!style.hidden && style.until==0L && !m.markedAdult()){
                        val author=group?.optString("sender").orEmpty()
                        val body=(if(author.isNotEmpty() && !m.outgoing)"@"+(names[author]?:author.take(12))+" · " else "")+
                            (if(m.kind=="file")"📎 "+m.body+" " else "")+style.text
                        val row=JSONObject().put("id",m.id).put("peer",m.peer).put("name",roomsById[m.peer]?:names[m.peer]?:m.peer.take(16))
                            .put("chat",group==null && (m.peer=="local-favorites" || (m.peer in names && !trust.isBlocked(m.peer))))
                            .put("type",m.kind).put("revision",m.revision).put("mine",m.outgoing).put("body",body).put("time",m.createdAt)
                        if(m.kind=="file" && m.size in 1L..33554432L)
                            row.put("file",true).put("size",m.size).put("body",m.body).put("caption",style.text)
                        bytes+=row.toString().toByteArray().size
                        if(bytes>88000 && rows.length()>0)break
                        rows.put(row)
                    }
                }
                cursor=k
            }
            if(sender!=privacy?.getString("desktop112",""))return null
            val grants=JSONObject()
            for(peer in names.keys)if(unlocked113(peer) && !trust.isBlocked(peer)){
                val end=prefs113().getLong("ok114"+peer,0L)
                if(end>now)grants.put(peer,end)
            }
            return pcPacket(op).put("changes",v4).put("grants",grants).put("after",after).put("next",cursor).put("more",keys.isNotEmpty() && keys.last()!=cursor).put("rows",rows)
        }
        val target=b.getString("peer")
        require(target!=sender && (target in names || target=="local-favorites") && !trust.isBlocked(target) && !pinSet(app,uid,"d-"+target))
        if(op=="copy"){
            val text=b.getString("body")
            val key=UUID.fromString(b.getString("id")).toString()
            if(text.isNotBlank() && text.toByteArray().size<=16384 && message(target,key)==null)
                insert(LocalMessage(key,target,text,true,now,"delivered"))
            return pcPacket("sent").put("id",key)
        }
        if(op=="text"){
            val text=b.getString("body")
            require(text.isNotBlank() && text.toByteArray().size<=16384)
            if(message(target,id)==null)enqueue(target,text,desktopId=UUID.fromString(id).toString())
            return pcPacket("sent").put("id",id)
        }
        if(op=="signal" && target in names){
            val msg=b.getJSONObject("msg")
            val event=msg.getString("event")
            val call=UUID.fromString(msg.getString("call")).toString()
            require(event in setOf("offer","end","ice","screen995") && msg.optString("sdp").length<=50000)
            val route=sender+"/"+target+"/"+call
            if(event=="offer")pcRoute=route
            if(pcRoute!=route)return null
            pcUntil=now+14400000L
            LiveCall.enqueue999(CallPacket(target,msg.put("kind","rtc").put("time",now).put("direct",false)))
            if(event=="end")pcRoute=""
        }
        return null
    }
    internal fun incomingCall(peer:String,body:JSONObject) {
        if(body.optString("event")=="offer" && !body.optBoolean("direct") && privacy?.getInt("calls",0)==1)return
        val pc=privacy?.getString("desktop112","").orEmpty()
        if(pc.isNotBlank() && System.currentTimeMillis()<pcUntil && pcRoute==pc+"/"+peer+"/"+body.optString("call") && body.optString("event") in setOf("answer","ice","screen995","end","busy","decline")){
            LiveCall.enqueue999(CallPacket(pc,pcPacket("signal").put("peer",peer).put("msg",body)))
            return
        }
        alertAccount?.let { LiveCall.receive(app,it,peer,body) }
    }
    internal fun myProfile(username:String):JSONObject =
        ProfileAppearance(app,requireNotNull(alertAccount)).publicProfile(username,experience())
    internal fun cacheProfile(peer:String,json:JSONObject) {
        cards.edit().putString(peer,cipher.encrypt("public-profile",peer,json.toString())).apply()
    }
    internal fun cachedProfile(peer:TrustedPeer):PublicProfile? = runCatching {
        val data=cards.getString(peer.id,null) ?: return null
        PublicProfile.parse(JSONObject(cipher.decrypt("public-profile",peer.id,data)),peer.username)
    }.getOrNull()

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        // This PRAGMA returns a result row; execSQL can reject it on Android SQLite.
        db.rawQuery("PRAGMA secure_delete = ON", null).use { it.moveToFirst() }
    }

    override fun onOpen(db:SQLiteDatabase){
        super.onOpen(db)
        if(!db.isReadOnly){
            db.execSQL("CREATE TABLE IF NOT EXISTS desktop114(seq INTEGER PRIMARY KEY AUTOINCREMENT,mid TEXT UNIQUE NOT NULL,peer TEXT NOT NULL)")
            db.execSQL("INSERT OR IGNORE INTO desktop114(mid,peer) SELECT id,peer FROM messages WHERE kind IN ('text','file','group','call') AND NOT EXISTS(SELECT 1 FROM desktop114) ORDER BY rowid")
            for((event,ref) in listOf("INSERT" to "NEW","UPDATE" to "NEW","DELETE" to "OLD")){
                db.execSQL("CREATE TRIGGER IF NOT EXISTS desktop114_$event AFTER $event ON messages WHEN $ref.kind IN ('text','file','group','call') BEGIN DELETE FROM desktop114 WHERE mid=$ref.id; INSERT INTO desktop114(mid,peer) VALUES($ref.id,$ref.peer); END")
            }
            db.execSQL("CREATE TABLE IF NOT EXISTS gift_shelf(id TEXT PRIMARY KEY,design INTEGER NOT NULL)")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS forget_gift AFTER DELETE ON messages BEGIN DELETE FROM gift_shelf WHERE id=OLD.id; END")
            db.execSQL("CREATE TABLE IF NOT EXISTS timers(id TEXT PRIMARY KEY,deadline INTEGER NOT NULL)")
            db.execSQL("CREATE INDEX IF NOT EXISTS deadlines ON timers(deadline)")
            db.execSQL("CREATE TABLE IF NOT EXISTS stories124(id TEXT PRIMARY KEY NOT NULL)")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS forget_story124 AFTER DELETE ON timers BEGIN DELETE FROM stories124 WHERE id=OLD.id; END")
            // Index active posts from earlier releases without persisting plaintext.
            db.rawQuery("SELECT m.id,m.peer,m.kind,m.body,m.caption FROM messages m JOIN timers t ON m.id=t.id WHERE m.id NOT IN (SELECT id FROM stories124) AND t.deadline>?",arrayOf(System.currentTimeMillis().toString())).use{c->
                while(c.moveToNext()){
                    val id=c.getString(0)
                    val file=c.getString(2)=="file"
                    val raw=c.getString(if(file)4 else 3)?:continue
                    val style=runCatching{noteStyle(cipher.decrypt(if(file)id+"-caption" else id,c.getString(1),raw))}.getOrNull()
                    if(style?.isStory124()==true)db.execSQL("INSERT OR IGNORE INTO stories124 VALUES(?)",arrayOf(id))
                }
            }
            db.execSQL("CREATE TRIGGER IF NOT EXISTS forget_timer AFTER DELETE ON messages BEGIN DELETE FROM timers WHERE id=OLD.id; END")
            db.execSQL("CREATE TABLE IF NOT EXISTS planned(id TEXT PRIMARY KEY,peer TEXT NOT NULL,due INTEGER NOT NULL,content TEXT NOT NULL)")
            db.execSQL("CREATE INDEX IF NOT EXISTS planned_due ON planned(due)")
            db.execSQL("CREATE TABLE IF NOT EXISTS edits(mid TEXT,rev INTEGER,content TEXT NOT NULL,PRIMARY KEY(mid,rev))")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS erase_edits AFTER DELETE ON messages BEGIN DELETE FROM edits WHERE mid=OLD.id; END")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS hide_edits AFTER UPDATE OF state ON messages WHEN NEW.state IN ('hidden','revoked','file_deleted') BEGIN DELETE FROM edits WHERE mid=NEW.id; END")
            db.execSQL("CREATE TABLE IF NOT EXISTS drafts(peer TEXT PRIMARY KEY,content TEXT NOT NULL)")
            db.execSQL("CREATE INDEX IF NOT EXISTS outbox700 ON messages(peer,created_at,id) WHERE outgoing=1 AND state='pending'")
            db.execSQL("CREATE INDEX IF NOT EXISTS inbox700 ON messages(peer,kind,state,id) WHERE outgoing=0 AND state IN ('delivered','offered','download_requested','download_unavailable')")
            db.execSQL("CREATE TABLE IF NOT EXISTS seen_media(id TEXT PRIMARY KEY)")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS forget_media AFTER DELETE ON messages WHEN OLD.kind='file' BEGIN DELETE FROM seen_media WHERE id=OLD.id; END")
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE messages (id TEXT PRIMARY KEY, peer TEXT NOT NULL, body TEXT NOT NULL, outgoing INTEGER NOT NULL, created_at INTEGER NOT NULL, state TEXT NOT NULL, kind TEXT NOT NULL DEFAULT 'text', source TEXT, file_size INTEGER NOT NULL DEFAULT -1, reply_to TEXT, reply_preview TEXT, reaction TEXT, peer_reaction TEXT, forwarded INTEGER NOT NULL DEFAULT 0, blob_ref TEXT, blob_peer TEXT, caption TEXT, revision INTEGER NOT NULL DEFAULT 0)")
        db.execSQL("CREATE TABLE contacts (peer TEXT PRIMARY KEY)")
        db.execSQL("CREATE INDEX messages_peer_time ON messages(peer, created_at)")
        installExperience(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        require(oldVersion in 1..8 && newVersion == 9) { "Unsupported database migration" }
        if(oldVersion==8) { installExperience(db);return }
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
        if (oldVersion < 6) db.execSQL("ALTER TABLE messages ADD COLUMN file_size INTEGER NOT NULL DEFAULT -1")
        if (oldVersion < 7) {
        db.execSQL("ALTER TABLE messages ADD COLUMN reply_to TEXT")
        db.execSQL("ALTER TABLE messages ADD COLUMN reply_preview TEXT")
        db.execSQL("ALTER TABLE messages ADD COLUMN reaction TEXT")
        db.execSQL("ALTER TABLE messages ADD COLUMN peer_reaction TEXT")
        db.execSQL("ALTER TABLE messages ADD COLUMN forwarded INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE messages ADD COLUMN blob_ref TEXT")
        db.execSQL("ALTER TABLE messages ADD COLUMN blob_peer TEXT")
        }
        db.execSQL("ALTER TABLE messages ADD COLUMN caption TEXT")
        db.execSQL("ALTER TABLE messages ADD COLUMN revision INTEGER NOT NULL DEFAULT 0")
        installExperience(db)
    }

    private fun installExperience(db:SQLiteDatabase) {
        db.execSQL("CREATE TABLE activity_xp (event TEXT PRIMARY KEY, day INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX activity_day ON activity_xp(day)")
        db.execSQL("""INSERT OR IGNORE INTO activity_xp(event,day)
            SELECT CASE WHEN kind='fanout' THEN 'group:'||created_at ELSE id END,created_at/86400000
            FROM messages WHERE outgoing=1 AND kind IN ('text','file','fanout')
            AND state IN ('delivered','read') AND peer!='local-favorites'""")
        db.execSQL("""CREATE TRIGGER award_delivery AFTER UPDATE OF state ON messages
            WHEN NEW.outgoing=1 AND OLD.state='pending' AND NEW.state IN ('delivered','read')
            AND NEW.kind IN ('text','file','fanout') AND NEW.peer!='local-favorites'
            BEGIN
              INSERT OR IGNORE INTO activity_xp(event,day)
              VALUES(CASE WHEN NEW.kind='fanout' THEN 'group:'||NEW.created_at ELSE NEW.id END,NEW.created_at/86400000);
            END""")
    }

    private val missionStart=cards.getLong("missions-from",0L).takeIf{it>0} ?: (System.currentTimeMillis()/86400000L).also{cards.edit().putLong("missions-from",it).apply()}
    internal fun missionStats():List<Long>{
        val now=System.currentTimeMillis()/86400000L
        return readableDatabase.rawQuery("""SELECT COALESCE(MAX(CASE WHEN day=? THEN n END),0),COUNT(*),COALESCE(SUM(n),0),COALESCE(SUM(CASE WHEN n>=20 THEN 1 ELSE 0 END),0)
            FROM (SELECT day,COUNT(*) AS n FROM activity_xp GROUP BY day)""".replace("day=?","day=CAST(? AS INTEGER)"),arrayOf(now.toString())).use{
            it.moveToFirst();List(4){i->it.getLong(i)}
        }
    }
    internal fun experience():Long {
        return readableDatabase.rawQuery("""SELECT COALESCE(SUM(MIN(300,10+5*MIN(n,58)+CASE WHEN day<$missionStart THEN 0 WHEN n>=20 THEN 60 WHEN n>=10 THEN 30 WHEN n>=3 THEN 10 ELSE 0 END)),0)
            FROM (SELECT day,COUNT(*) AS n FROM activity_xp GROUP BY day)""",null).use { cursor ->
            cursor.moveToFirst()
            cursor.getLong(0)+cards.getLong("granted-xp",0L)
        }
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

    @Volatile internal var activeRank=1
    private var lastText=-10000L
    private fun checkInterval(){
        val remaining=(5-activeRank)*1000L-(android.os.SystemClock.elapsedRealtime()-lastText)
        if(remaining>0)throw RankLimit("Повторите через "+((remaining+999)/1000)+" с")
    }
    private fun checkSize(size:Long){
        val rank=activeRank
        if(size>fileCaps[rank-1])throw RankLimit("Лимит файла для L$rank — "+fileLimits[rank-1])
    }
    @Synchronized fun enqueue(peer: String, body: String, reply: LocalMessage? = null, forwarded: Boolean = false, desktopId:String?=null): LocalMessage {
        val timed=peer!="local-favorites" && !forwarded
        if(timed)checkInterval()
        require(peer.isNotBlank() && body.isNotBlank() && (reply == null || reply.peer == peer))
        val message = LocalMessage(desktopId?:UUID.randomUUID().toString(), peer, body, true, System.currentTimeMillis(), if (peer == "local-favorites") "saved" else "pending", replyTo = reply?.id, replyPreview = reply?.summary6()?.take(160), forwarded = forwarded)
        check(insert(message)) { "Не удалось сохранить сообщение" }
        if(timed)lastText=android.os.SystemClock.elapsedRealtime()
        return message
    }

    fun saveFavorite(body: String): LocalMessage {
        require(body.isNotBlank())
        val message = LocalMessage(UUID.randomUUID().toString(), "local-favorites", body, true, System.currentTimeMillis(), "saved")
        check(insert(message)) { "Не удалось сохранить заметку" }
        return message
    }

    fun insert(message: LocalMessage, source: String? = null, blob: Pair<String,String>? = null): Boolean {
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
            message.replyTo?.let { put("reply_to", it) }
            message.replyPreview?.let { put("reply_preview", cipher.encrypt(message.id + "-reply",message.peer,it)) }
            put("forwarded", if (message.forwarded) 1 else 0)
            if(message.caption.isNotEmpty()) put("caption",cipher.encrypt(message.id+"-caption",message.peer,message.caption))
            put("revision",message.revision)
            blob?.let { put("blob_ref",it.first); put("blob_peer",it.second) }
            if (source != null) put("source", source)
        }
        val deadline=if(message.kind in setOf("text","file"))message.style6().until else 0L
        val db=writableDatabase
        if(deadline>0)db.beginTransaction()
        val inserted=try{
            val ok=db.insertWithOnConflict("messages",null,values,SQLiteDatabase.CONFLICT_IGNORE)!=-1L
            if(deadline>0){
                if(ok)db.execSQL("INSERT INTO timers VALUES(?,?)",arrayOf<Any>(message.id,deadline))
                if(ok && message.isStory124())db.execSQL("INSERT INTO stories124 VALUES(?)",arrayOf(message.id))
                if(ok && deadline<=System.currentTimeMillis())hide(message.copy(body=""),"hidden")
                db.setTransactionSuccessful()
            }
            ok
        }finally{if(deadline>0)db.endTransaction()}
        if(inserted && !message.outgoing && message.kind=="text" && !message.forwarded && message.state!="revoked"){
            giftNumber(message.body)?.let{design->db.execSQL("INSERT OR IGNORE INTO gift_shelf VALUES(?,?)",arrayOf<Any>(message.id,design))}
        }
        if(deadline>0 && deadline<=System.currentTimeMillis())return inserted
        if (inserted && !message.outgoing && !message.isStory124() && message.kind in setOf("text","file") && message.state != "revoked") {
            alertAccount?.let { uid -> runCatching { MessageAlerts.post(app,uid,message.peer) } }
        }
        return inserted
    }

    companion object {
        private val lanBytes122=java.util.concurrent.ConcurrentHashMap<File,Long>()
        val REACTIONS = listOf("👍","❤️","😂","🔥","😮","😢","👎","👻","🤩","🤯","😎","💯","👌","🗿")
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

    // Build the per-block verification index during the initial read, including
    // short reads from document providers. Never persist the original bytes.
    private fun scanOriginal(uri:Uri,limited:Boolean=false,index:File?=null):Pair<ByteArray,Long>{
        val digest=MessageDigest.getInstance("SHA-256")
        val block=MessageDigest.getInstance("SHA-256")
        val buffer=ByteArray(VIDEO_BLOCK)
        var size=0L
        val temp=index?.let{
            check(attachments.isDirectory || attachments.mkdirs())
            File.createTempFile("parts-",".tmp",attachments)
        }
        try{
            temp?.outputStream()?.buffered().use { out->
                openOriginal(uri).use { input->
                    var filled=0
                    while(true){
                        val n=readOriginal(input,buffer)
                        if(n<0)break
                        if(n==0)continue
                        size+=n
                        if(limited)checkSize(size)
                        digest.update(buffer,0,n)
                        if(out!=null){
                            val take=minOf(n,VIDEO_BLOCK-filled)
                            block.update(buffer,0,take)
                            filled+=take
                            if(filled==VIDEO_BLOCK){
                                out.write(block.digest())
                                filled=n-take
                                if(filled>0)block.update(buffer,take,filled)
                            }
                        }
                    }
                    if(filled>0)out?.write(block.digest())
                }
            }
            if(temp!=null)check(temp.renameTo(requireNotNull(index)))
            return digest.digest() to size
        }finally{temp?.delete()}
    }

    private fun digestOriginal(uri: Uri): ByteArray = scanOriginal(uri).first

    /** Outgoing files and favorites retain a read-only document reference, never a private copy. */
    fun saveAttachment(peer: String, name: String, uri: Uri, caption: String = "", reply: LocalMessage? = null,offline:Boolean=false): LocalMessage {
        require(caption.toByteArray(Charsets.UTF_8).size <= LanTransport.MAX_BYTES && (reply == null || reply.peer == peer))
        require(uri.scheme == "content")
        try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            error("Выберите файл из постоянного хранилища телефона")
        }
        val id=UUID.randomUUID().toString()
        val (hash, size) = scanOriginal(uri,peer!="local-favorites",if(peer=="local-favorites")null else hashes(id))
        if(offline && size !in 1L..83886080L){hashes(id).delete();error("1 B – 80 MiB")}
        val message = LocalMessage(id, peer, safeFileName(name), true,
            System.currentTimeMillis(), if (peer == "local-favorites") "saved" else "pending", "file", true, size, replyTo = reply?.id, replyPreview = reply?.summary6()?.take(160), caption = caption)
        val metadata = JSONObject().put("uri", uri.toString()).put("sha256", Base64.encodeToString(hash, Base64.NO_WRAP))
        val encrypted = cipher.encrypt(message.id + "-source", peer, metadata.toString())
        check(insert(message, encrypted)) { "Не удалось сохранить ссылку на файл" }
        if(offline)cache998.edit().putString("job:"+message.id,peer).putLong("since:"+message.id,System.currentTimeMillis()).commit()
        return message
    }

    fun saveVoice(peer: String, file: File, video: Boolean = false): LocalMessage {
        require(file.length() in 1..(if (video) 32_000_000L else 8_000_000L))
        val item = LocalMessage(UUID.randomUUID().toString(), peer, (if (video) "round-" else "voice-") + System.currentTimeMillis() + (if (video) ".mp4" else ".m4a"), true,
            System.currentTimeMillis(), if (peer == "local-favorites") "saved" else "pending", "file", false, file.length())
        check(attachments.isDirectory || attachments.mkdirs())
        val target = attachmentPath(item.id)
        try {
            file.inputStream().use { input -> target.outputStream().use { output ->
                cipher.encryptStream(item.id, peer, input, output) { check(attachments.usableSpace > 32L * 1024 * 1024) }
            } }
            check(insert(item))
            return item
        } catch(e: Exception) { target.delete(); throw e }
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
    fun downloadRequested(item: LocalMessage): Boolean = messageState(item) == "download_requested"
    fun markDownloadUnavailable(item: LocalMessage) {
        writableDatabase.update("messages", ContentValues().apply { put("state", "download_unavailable") },
            "id = ? AND peer = ? AND outgoing = 0 AND state = 'download_requested'", arrayOf(item.id,item.peer))
    }
    fun canServe(item: LocalMessage): Boolean =
        item.outgoing && item.kind == "file" && item.peer != "local-favorites" && messageState(item) in setOf("pending","delivered","read")

    // The source stays with its owner. Only a digest list, never a copy of
    // the outgoing document, is kept to validate each requested range.
    private val transfers = app.getSharedPreferences("pull_"+accountKey,Context.MODE_PRIVATE)
    private fun partial(id:String) = File(attachments,UUID.fromString(id).toString()+".partial")
    private fun hashes(id:String) = File(attachments,UUID.fromString(id).toString()+".hashes")
    private fun keyFor(m:LocalMessage) = m.peer+":"+m.id
    internal fun expected(m:LocalMessage):String? = transfers.getString(keyFor(m),null)?.let {
        cipher.decrypt(m.id+"-file-digest",m.peer,it)
    }
    internal fun rememberDigest(m:LocalMessage,digest:String) {
        require(Base64.decode(digest,Base64.NO_WRAP).size==32)
        val old=expected(m)
        if(old==null) check(transfers.edit().putString(keyFor(m),cipher.encrypt(m.id+"-file-digest",m.peer,digest)).commit())
        else require(old==digest)
    }
    internal fun fileDigest(m:LocalMessage):String {
        val src=original(m)
        if (src!=null) return Base64.encodeToString(src.hash,Base64.NO_WRAP)
        val digest=MessageDigest.getInstance("SHA-256")
        writeAttachment(m,object:OutputStream(){
            override fun write(b:Int) { digest.update(b.toByte()) }
            override fun write(bytes:ByteArray,off:Int,len:Int) { digest.update(bytes,off,len) }
        })
        return Base64.encodeToString(digest.digest(),Base64.NO_WRAP)
    }
    internal fun transferWidth122():Int=runCatching{
        val cm=app.getSystemService(android.net.ConnectivityManager::class.java)?:return@runCatching 2
        val caps=cm.getNetworkCapabilities(cm.activeNetwork)?:return@runCatching 2
        when{
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)->3
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) && !cm.isActiveNetworkMetered->6
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)->4
            else->3
        }
    }.getOrDefault(2)

    internal fun lanProgress122(m:LocalMessage):Long?=lanBytes122[partial(m.id)]
    internal fun lanProgress122(m:LocalMessage,n:Long){
        val f=partial(m.id)
        if(n<0)lanBytes122.remove(f) else lanBytes122[f]=n
    }

    // One provider open and one seek per window. Validate each block before exposing it.
    private fun indexed122(m:LocalMessage,start:Long,end:Long,emit:(ByteArray,Int)->Unit):Boolean{
        val src=original(m)?:return false
        val index=hashes(m.id)
        if(!index.isFile || index.length()!=((m.size+VIDEO_BLOCK-1)/VIDEO_BLOCK)*32L || end<=start)return false
        require(start>=0L && start%VIDEO_BLOCK==0L && end<=m.size && (end==m.size || end%VIDEO_BLOCK==0L))
        check(canServe(m))
        java.io.RandomAccessFile(index,"r").use { hashesFile->
            hashesFile.seek(start/VIDEO_BLOCK*32L)
            openOriginal(src.uri).use { raw->
                val input=java.io.DataInputStream(raw)
                var left=start
                val buffer=ByteArray(VIDEO_BLOCK)
                while(left>0L){
                    val n=try{input.skip(left)}catch(e:java.io.IOException){return false}
                    if(n<=0L || n>left)return false
                    left-=n
                }
                val want=ByteArray(32)
                val digest=MessageDigest.getInstance("SHA-256")
                var at=start
                while(at<end){
                    val n=minOf(end-at,VIDEO_BLOCK.toLong()).toInt()
                    input.readFully(buffer,0,n)
                    hashesFile.readFully(want)
                    digest.update(buffer,0,n)
                    if(!MessageDigest.isEqual(want,digest.digest()))throw SourceUnavailable()
                    emit(buffer,n)
                    at+=n
                }
            }
        }
        check(canServe(m))
        return true
    }

    internal fun writeLan122(m:LocalMessage,out:OutputStream){
        if(!indexed122(m,0L,m.size){bytes,n->out.write(bytes,0,n)})writeAttachment(m,out)
    }

    internal fun window122(m:LocalMessage,start:Long,count:Int):List<ByteArray>{
        require(count in 1..6)
        if(count==1)return listOf(serveRange(m,start))
        val blocks=ArrayList<ByteArray>(count)
        val end=minOf(m.size,start+count*VIDEO_BLOCK.toLong())
        if(runCatching{indexed122(m,start,end){bytes,n->blocks.add(bytes.copyOf(n))}}.getOrDefault(false)){
            check(blocks.size==count)
            return blocks
        }
        return List(count){serveRange(m,start+it*VIDEO_BLOCK.toLong())}
    }

    internal fun serveRange(m:LocalMessage,offset:Long):ByteArray {
        require(canServe(m) && offset>=0 && offset%VIDEO_BLOCK==0L && (offset<m.size || offset==0L && m.size==0L))
        val length=minOf(VIDEO_BLOCK.toLong(),m.size-offset).toInt()
        val src=original(m)
        if(src==null) {
            val ref=blobOf(m)
            return cipher.range(attachmentPath(ref.first),ref.first,ref.second,offset,length)
        }
        check(attachments.isDirectory || attachments.mkdirs())
        val index=hashes(m.id)
        // Old imports and interrupted writes can leave a truncated index.
        if(!index.isFile || index.length()!=((m.size+VIDEO_BLOCK-1)/VIDEO_BLOCK)*32L) {
            val temp=File.createTempFile("parts-", ".tmp",attachments)
            try {
                val digest=MessageDigest.getInstance("SHA-256")
                val part=MessageDigest.getInstance("SHA-256")
                openOriginal(src.uri).use { stream ->
                    val input=java.io.DataInputStream(stream)
                    temp.outputStream().buffered().use { out ->
                        var pos=0L
                        val buf=ByteArray(VIDEO_BLOCK)
                        while(pos<m.size) {
                            val n=minOf(buf.size.toLong(),m.size-pos).toInt()
                            input.readFully(buf,0,n)
                            digest.update(buf,0,n)
                            part.update(buf,0,n)
                            out.write(part.digest())
                            pos+=n
                        }
                        if(input.read()!=-1 || !MessageDigest.isEqual(digest.digest(),src.hash)) throw SourceUnavailable()
                    }
                }
                check(temp.renameTo(index))
            } finally { temp.delete() }
        }
        if(length==0) return ByteArray(0)
        val bytes=ByteArray(length)
        val want=ByteArray(32)
        java.io.RandomAccessFile(index,"r").use { it.seek(offset/VIDEO_BLOCK*32);it.readFully(want) }
        fun readAt(sequential:Boolean){
            openOriginal(src.uri).use { stream ->
                val input=java.io.DataInputStream(stream)
                var left=offset
                if(sequential){
                    // Cloud galleries can expose pipes without seek support.
                    val scratch=ByteArray(32768)
                    while(left>0){
                        val n=minOf(left,scratch.size.toLong()).toInt()
                        input.readFully(scratch,0,n)
                        left-=n
                    }
                }else while(left>0){
                    val n=input.skip(left)
                    if(n<=0L || n>left)throw java.io.IOException()
                    left-=n
                }
                input.readFully(bytes)
            }
            if(!MessageDigest.isEqual(want,MessageDigest.getInstance("SHA-256").digest(bytes)))throw SourceUnavailable()
        }
        try { readAt(false) } catch(e:java.io.IOException){
            if(offset==0L)throw e
            readAt(true)
        }
        check(canServe(m))
        return bytes
    }
    internal fun nextOffset(m:LocalMessage):Long {
        val length=partial(m.id).length()
        return minOf(maxOf(0L,m.size-1)/VIDEO_BLOCK,length/(VIDEO_BLOCK+28L))*VIDEO_BLOCK
    }
    @Synchronized internal fun acceptRange(m:LocalMessage,offset:Long,bytes:ByteArray):Boolean {
        if(!downloadRequested(m) || nextOffset(m)!=offset) return false
        val hash=expected(m) ?: return false
        require(offset>=0 && offset<=m.size && bytes.size.toLong()==minOf(VIDEO_BLOCK.toLong(),m.size-offset))
        check(attachments.isDirectory || attachments.mkdirs())
        val f=partial(m.id)
        check(attachments.usableSpace>32L*1024*1024+bytes.size)
        fun tag(pos:Long)="pull-"+m.id+"-"+pos
        java.io.RandomAccessFile(f,"rw").use { out ->
            val start=offset/VIDEO_BLOCK*(VIDEO_BLOCK+28L)
            out.setLength(start)
            out.seek(start)
            out.write(cipher.encryptFile(tag(offset),m.peer,bytes))
            out.fd.sync()
        }
        if (offset+bytes.size<m.size) return false
        val input=java.io.DataInputStream(f.inputStream().buffered())
        try {
            val parts=object:java.util.Enumeration<InputStream>{
                var pos=0L
                override fun hasMoreElements()=pos<m.size
                override fun nextElement():InputStream {
                    val n=minOf(VIDEO_BLOCK.toLong(),m.size-pos).toInt()
                    val data=ByteArray(n+28)
                    input.readFully(data)
                    val block=cipher.decryptFile(tag(pos),m.peer,data)
                    pos+=n
                    return block.inputStream()
                }
            }
            val sum=MessageDigest.getInstance("SHA-256")
            val checked=object:java.security.DigestInputStream(java.io.SequenceInputStream(parts),sum) {
                private var verified=false
                override fun read(b:ByteArray,off:Int,len:Int):Int {
                    val n=super.read(b,off,len)
                    if(n<0 && !verified) {
                        require(MessageDigest.isEqual(sum.digest(),Base64.decode(hash,Base64.NO_WRAP)))
                        verified=true
                    }
                    return n
                }
            }
            return receiveDownload(m,checked)
        } finally { input.close(); f.delete() }
    }

    // Keep only one decrypted window per reader. MP4 metadata may be at either end.
    internal fun roundSource118(item:LocalMessage):android.media.MediaDataSource {
        require(item.isRoundClip())
        val state=messageState(item)
        check(state!=null && state !in setOf("file_deleted","file_delete_pending","offered","download_requested","download_unavailable","hidden","revoked"))
        val ref=blobOf(item)
        val file=attachmentPath(ref.first)
        check(file.isFile)
        return object:android.media.MediaDataSource(){
            private var start=-1L
            private var page=ByteArray(0)
            private var closed=false
            override fun getSize()=item.size
            @Synchronized override fun readAt(position:Long,buffer:ByteArray,offset:Int,size:Int):Int{
                if(size==0)return 0
                if(closed || position<0 || position>=item.size)return -1
                if(position<start || position>=start+page.size){
                    val base=position/262144L*262144L
                    val next=try{
                        cipher.range(file,ref.first,ref.second,base,minOf(262144L,item.size-base).toInt())
                    }catch(e:Exception){throw java.io.IOException(e)}
                    page.fill(0)
                    page=next
                    start=base
                }
                val at=(position-start).toInt()
                val n=minOf(size,page.size-at)
                page.copyInto(buffer,offset,at,at+n)
                return n
            }
            @Synchronized override fun close(){closed=true;page.fill(0)}
        }
    }

    fun videoBlock(item: LocalMessage, i: Int): ByteArray {
        check(item.isRoundClip() && isPending(item))
        val ref = blobOf(item)
        val offset = i * VIDEO_BLOCK
        return cipher.range(attachmentPath(ref.first),ref.first,ref.second,offset.toLong(),minOf(VIDEO_BLOCK,item.size.toInt()-offset))
    }

    // Acknowledge individual blocks only after encrypted storage. Blocks can
    // arrive out of order or be redelivered across process restarts.
    fun collectVideo(note: LocalMessage,index: Int,block: ByteArray): Boolean {
        require(note.isRoundClip() && !note.outgoing && note.peer.matches(Regex("[0-9a-f]{64}")))
        val count = (note.size.toInt()+VIDEO_BLOCK-1)/VIDEO_BLOCK
        require(index in 0 until count && block.size == minOf(VIDEO_BLOCK,note.size.toInt()-index*VIDEO_BLOCK))
        val previous = message(note.peer,note.id)
        if (previous != null && previous.state in setOf("delivered","hidden","revoked","file_deleted")) {
            require(!previous.outgoing)
            return true
        }
        val root = File(attachments,"incoming")
        val dir = File(root,note.peer+"-"+UUID.fromString(note.id)+"-"+note.size)
        check(dir.isDirectory || dir.mkdirs())
        if (index == 0) root.listFiles()?.filter { it != dir && it.lastModified() < System.currentTimeMillis()-8*86400000L }?.forEach { it.deleteRecursively() }
        check(dir.usableSpace > 64L*1024*1024) { "Недостаточно места для видео" }
        fun tag(i:Int) = "clip-"+note.id+"-"+note.size+"-"+i
        val part = android.util.AtomicFile(File(dir,index.toString()))
        val out = part.startWrite()
        try {
            out.write(cipher.encryptFile(tag(index),note.peer,block))
            part.finishWrite(out)
        } catch(e: Exception) { part.failWrite(out); throw e }
        if ((0 until count).any { !File(dir,it.toString()).isFile }) return false
        val streams = object : java.util.Enumeration<InputStream> {
            var n = 0
            override fun hasMoreElements() = n < count
            override fun nextElement(): InputStream {
                val i = n++
                return cipher.decryptFile(tag(i),note.peer,File(dir,i.toString()).readBytes()).inputStream()
            }
        }
        check(receiveOffer(note))
        val current = message(note.peer,note.id) ?: error("Не удалось сохранить видео")
        if (current.state in setOf("offered","download_unavailable")) requestDownload(current)
        if (current.state != "delivered") java.io.SequenceInputStream(streams).use { check(receiveDownload(current,it)) }
        dir.deleteRecursively()
        return true
    }

    fun receiveVoice(item: LocalMessage, bytes: ByteArray): Boolean {
        require(!item.outgoing && item.kind == "file" && item.size == bytes.size.toLong())
        if (!receiveOffer(item)) return false
        val current = message(item.peer,item.id) ?: return false
        if (current.state in setOf("delivered","file_deleted","hidden","revoked")) return true
        if (current.state in setOf("offered","download_unavailable")) requestDownload(current)
        return receiveDownload(current,bytes.inputStream())
    }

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

    private fun messageState(message: LocalMessage): String? =
        readableDatabase.query("messages", arrayOf("state"), "id = ? AND peer = ?",
            arrayOf(message.id, message.peer), null, null, null).use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    fun filePending(message: LocalMessage): Boolean = messageState(message) == "pending"
    fun isPending(message: LocalMessage): Boolean = messageState(message) == "pending"

    private fun blobOf(item: LocalMessage): Pair<String,String> =
        readableDatabase.query("messages",arrayOf("blob_ref","blob_peer"),"id = ? AND peer = ?",arrayOf(item.id,item.peer),null,null,null).use {
            if (it.moveToFirst() && !it.isNull(0) && !it.isNull(1)) it.getString(0) to it.getString(1) else item.id to item.peer
        }

    @Synchronized fun forward(item: LocalMessage, destination: String) {
        require(destination != item.peer)
        val current = message(item.peer,item.id) ?: error("Сообщение не найдено")
        require(current.state !in setOf("hidden","revoked","file_deleted","file_delete_pending","offered","download_requested","download_unavailable","source_unavailable")) {
            "Сначала скачайте файл или выберите доступное вложение"
        }
        if(current.kind=="text") { enqueue(destination,current.body,forwarded=true); return }
        require(current.kind=="file")
        if(destination!="local-favorites")checkSize(current.size)
        val fresh = current.copy(id=UUID.randomUUID().toString(),peer=destination,outgoing=true,
            createdAt=System.currentTimeMillis(),state=if(destination=="local-favorites") "saved" else "pending",
            replyTo=null,replyPreview=null,reaction=null,peerReaction=null,forwarded=true,revision=0L)
        val original = original(current)
        if(original!=null) {
            require(MessageDigest.isEqual(digestOriginal(original.uri),original.hash)) { "Оригинал недоступен" }
            val metadata=JSONObject().put("uri",original.uri.toString()).put("sha256",Base64.encodeToString(original.hash,Base64.NO_WRAP))
            check(insert(fresh.copy(linked=true),cipher.encrypt(fresh.id+"-source",destination,metadata.toString())))
        } else {
            val blob=blobOf(current)
            require(attachmentPath(blob.first).isFile) { "Локальный файл недоступен" }
            check(insert(fresh.copy(linked=false),blob=blob))
        }
    }

    /** Only delete app-owned encrypted blobs. Never delete the document URI or an exported file.
     * A durable tombstone prevents queued retries and incoming duplicates from restoring it.
     */
    @Synchronized fun deleteAttachment(message: LocalMessage) {
        require(message.kind == "file")
        val db = writableDatabase
        val args = arrayOf(message.id, message.peer)
        val state = messageState(message) ?: error("Файл не найден")
        if (state == "file_deleted") return
        partial(message.id).delete()
        hashes(message.id).delete()
        transfers.edit().remove(keyFor(message)).apply()
        val mark = ContentValues().apply { put("state", "file_delete_pending"); putNull("source") }
        check(db.update("messages", mark, "id = ? AND peer = ? AND kind = 'file'", args) == 1)
        val blob = blobOf(message)
        val inUse = db.rawQuery("SELECT 1 FROM messages WHERE kind = 'file' AND id != ? AND state NOT IN ('file_deleted','file_delete_pending','hidden','revoked') AND (id = ? OR blob_ref = ?) LIMIT 1",
            arrayOf(message.id,blob.first,blob.first)).use { it.moveToFirst() }
        val target = attachmentPath(blob.first)
        if (!inUse && target.exists()) check(target.delete() || !target.exists()) { "Не удалось удалить локальную копию" }
        check(db.update("messages", ContentValues().apply { put("state", "file_deleted") },
            "id = ? AND peer = ? AND state = 'file_delete_pending'", args) == 1)
    }

    fun writeAttachment(message: LocalMessage, output: OutputStream) {
        require(message.kind == "file")
        val state = messageState(message)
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
            val blob = blobOf(message)
            attachmentPath(blob.first).inputStream().buffered().use {
                cipher.decryptStream(blob.first, blob.second, it, output)
            }
        }
    }

    fun acknowledge(peer: String, id: String): Boolean {
        val values = ContentValues().apply { put("state", "delivered") }
        return writableDatabase.update("messages", values, "peer = ? AND id = ? AND outgoing = 1 AND state = 'pending'", arrayOf(peer, id)) == 1
    }

    internal fun cacheSizes(items:List<LocalMessage>):Map<String,Pair<String,Long>> = items.associate { item ->
        val blob=blobOf(item).first
        item.id to (blob to attachmentPath(blob).length())
    }
    fun files(): List<LocalMessage> = read("id NOT IN (SELECT id FROM stories124) AND kind = ? AND state NOT IN ('file_deleted','hidden','revoked')", arrayOf("file")).asReversed()

    private fun stored242(id:String)=message("rooms",id)?.let{Room.parse(JSONObject(it.body))}
    private fun put242(g:Room){
        if(stored242(g.id)==null){
            check(insert(LocalMessage(g.id,"rooms",g.details().toString(),false,System.currentTimeMillis(),"saved","room")))
        }else{
            val values=ContentValues().apply{put("body",cipher.encrypt(g.id,"rooms",g.details().toString()))}
            check(writableDatabase.update("messages",values,"peer=? AND id=?",arrayOf("rooms",g.id))==1)
        }
    }
    private fun packet242(peer:String,data:JSONObject){
        check(insert(LocalMessage(UUID.randomUUID().toString(),peer,data.toString(),true,System.currentTimeMillis(),"pending","fanout")))
    }
    @Synchronized internal fun publish242(g:Room,me:String,label:String,decided:String?=null){
        require(g.owner==me && me in g.members)
        val old=stored242(g.id)
        check(if(old==null)g.rules.version==0L else old.owner==me && old.rules.version==g.rules.version && g.members.containsAll(old.members))
        val unseen=old?.rules?.waiting.orEmpty().filter{it !in g.rules.waiting && it !in g.members}
        val queued=unseen.filterNot{it==decided}
        val next=g.copy(rules=g.rules.event(label).copy(version=g.rules.version+1,waiting=(g.rules.waiting+queued).distinct()),topic=general242)
        val db=writableDatabase
        db.beginTransaction()
        try{
            put242(next)
            val packet=next.copy(rules=next.rules.copy(waiting=emptyList())).details().put("policy242",true).put("sender",me)
            next.members.filter{it!=me}.forEach{packet242(it,packet)}
            db.setTransactionSuccessful()
        }finally{db.endTransaction()}
    }
    @Synchronized internal fun request242(target:String,group:String,me:String){
        require(group.matches(Regex("room-[a-f0-9]{64}")) && target!=me && stored242(group)==null)
        packet242(target,JSONObject().put("join242",group).put("sender",me))
    }
    @Synchronized internal fun incoming242(data:JSONObject,sender:String,me:String,id:String,time:Long){
        if(data.optString("sender")!=sender)return
        if(data.has("join242")){
            val key=data.optString("join242")
            if(!key.matches(Regex("room-[a-f0-9]{64}")))return
            val g=stored242(key)?:return
            if(g.owner!=me || sender in g.members || sender in g.rules.waiting || g.rules.waiting.size>=32)return
            val r=g.rules
            put242(g.copy(rules=r.copy(waiting=r.waiting+sender)))
            return
        }
        val room=Room.parse(data)
        if(me !in room.members || sender !in room.members)return
        if(room.owner.isEmpty()){
            if(data.optBoolean("roomUpdate"))applyRoomProfile(room,sender)
            else receiveGroup(room,sender,id,time,data.getString("text"),data.optString("attachment"),data.optString("quote"))
            return
        }
        val old=stored242(room.id)
        if(data.optBoolean("policy242")){
            if(sender!=room.owner || room.rules.waiting.isNotEmpty() || room.rules.version<1)return
            if(old==null || (room.rules.version>old.rules.version && room.members.containsAll(old.members)))put242(room.copy(topic=general242))
            return
        }
        // A message may arrive before the owner's roster on a different connection.
        if(old==null || old.rules.version<data.optLong("policyVersion"))error("Ожидание настроек группы")
        val text=data.getString("text")
        val attachment=data.optString("attachment")
        if(sender !in old.members || room.topic !in old.rules.topics || old.denied242(sender,text,attachment.isNotEmpty())!=null)return
        if(attachment.isNotEmpty() && (!text.startsWith("📎 ") || text.length>124 || runCatching{UUID.fromString(attachment)}.isFailure))return
        receiveGroup(old.copy(topic=room.topic),sender,id,time,text,attachment,data.optString("quote"))
    }
    private fun allowed242(g:Room,id:String,text:String,file:Boolean){
        if(g.owner.isBlank())return
        val current=checkNotNull(stored242(g.id))
        check(current.members==g.members && g.topic in current.rules.topics)
        current.denied242(id,text,file)?.let{throw RankLimit(it)}
    }
    internal fun rooms():List<Room> = read("kind='room'",emptyArray()).map { Room.parse(JSONObject(it.body)).copy(firstSeen=it.createdAt) }.asReversed()
    internal fun saveRoom(room:Room,time:Long) {
        if (message("rooms",room.id)==null) check(insert(LocalMessage(room.id,"rooms",room.encode().toString(),false,time,"saved","room")))
    }
    // Keep room-v1 identity independent of profile changes. Only signed profile events update it.
    @Synchronized internal fun updateRoom(room:Room,me:String,name:String,image:String){
        val stored=Room.parse(JSONObject(checkNotNull(message("rooms",room.id)).body))
        val next=stored.copy(display=name,avatar=image,editor=me,stamp=stored.stamp+1)
        if(stored.owner.isNotEmpty())publish242(next,me,"Профиль · "+name)
        else applyRoomProfile(next,me,true)
    }
    @Synchronized internal fun applyRoomProfile(change:Room,sender:String,local:Boolean=false){
        require(sender in change.members && sender==change.editor && change.stamp in 1..1000000000L)
        val db=writableDatabase
        db.beginTransaction()
        try {
            val now=System.currentTimeMillis()
            saveRoom(change,now)
            val old=Room.parse(JSONObject(checkNotNull(message("rooms",change.id)).body))
            if(change.stamp>old.stamp || (change.stamp==old.stamp && sender>old.editor)){
                val next=old.copy(display=change.display,avatar=change.avatar,stamp=change.stamp,editor=sender)
                val values=ContentValues().apply{put("body",cipher.encrypt(next.id,"rooms",next.details().toString()))}
                check(db.update("messages",values,"peer=? AND id=?",arrayOf("rooms",next.id))==1)
                if(local){
                    val packet=next.details().put("roomUpdate",true).put("sender",sender).put("text","Изменён профиль группы • "+next.display).toString()
                    next.members.filter{it!=sender}.forEach{
                        check(insert(LocalMessage(UUID.randomUUID().toString(),it,packet,true,now,"pending","fanout")))
                    }
                }
            }
            db.setTransactionSuccessful()
        } finally {db.endTransaction()}
    }
    internal fun groupFile(room:Room,me:String,uri:Uri) {
        require(me in room.members && uri.scheme=="content")
        resolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val name=resolver.query(uri,arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),null,null,null)?.use {
            if(it.moveToFirst())it.getString(0) else null
        }?.let{safeFileName(it)}?.take(120) ?: "file.bin"
        val (hash,size)=scanOriginal(uri,true)
        val metadata=JSONObject().put("uri",uri.toString()).put("sha256",Base64.encodeToString(hash,Base64.NO_WRAP)).toString()
        val time=System.currentTimeMillis()
        val db=writableDatabase
        db.beginTransaction()
        try {
            allowed242(room,me,name,true)
            val payload=room.encode().put("text","📎 "+name).put("sender",me)
            room.members.filter{it!=me}.forEachIndexed { i,member ->
                val file=LocalMessage(UUID.randomUUID().toString(),member,name,true,time,"pending","file",true,size,caption="Группа • "+room.display)
                check(insert(file,cipher.encrypt(file.id+"-source",member,metadata)))
                payload.put("attachment",file.id)
                check(insert(LocalMessage(UUID.randomUUID().toString(),member,payload.toString(),true,time+1,"pending","fanout")))
                if(i==0)check(insert(LocalMessage(UUID.randomUUID().toString(),room.id,JSONObject(payload.toString()).put("destination",member).toString(),true,time,"saved","group")))
            }
            db.setTransactionSuccessful()
        } finally {db.endTransaction()}
    }
    @Synchronized internal fun sendGroup(room:Room,me:String,text:String,quote:String="") {
        checkInterval()
        allowed242(room,me,text,false)
        require(me in room.members && text.isNotBlank() && text.toByteArray().size<=8192)
        val time=System.currentTimeMillis()
        val db=writableDatabase
        db.beginTransaction()
        try {
            saveRoom(room,time)
            val payload=room.encode().put("text",text).put("quote",quote.take(140)).put("sender",me).toString()
            check(insert(LocalMessage(UUID.randomUUID().toString(),room.id,payload,true,time,"saved","group")))
            room.members.filter { it!=me }.forEach { member ->
                check(insert(LocalMessage(UUID.randomUUID().toString(),member,payload,true,time,"pending","fanout")))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        lastText=android.os.SystemClock.elapsedRealtime()
    }
    @Synchronized internal fun receiveGroup(room:Room,sender:String,id:String,time:Long,text:String,attachment:String="",quote:String="") {
        require(sender in room.members && text.isNotBlank() && text.toByteArray().size<=8192)
        val payload=room.encode().put("text",text).put("sender",sender).put("attachment",attachment.take(36)).put("quote",quote.take(140)).toString()
        val db=writableDatabase
        db.beginTransaction()
        val added=try {
            saveRoom(room,time)
            val saved=insert(LocalMessage(id,room.id,payload,false,time,"delivered","group"))
            db.setTransactionSuccessful()
            saved
        } finally { db.endTransaction() }
        if(added) alertAccount?.let { uid -> runCatching { MessageAlerts.post(app,uid,sender,room.id,Room.parse(JSONObject(checkNotNull(message("rooms",room.id)).body)).display) } }
    }
    internal fun pendingPeers700():Set<String>{
        val peers=mutableSetOf<String>()
        readableDatabase.rawQuery("SELECT DISTINCT peer FROM messages WHERE outgoing=1 AND state='pending'",null).use{c->
            while(c.moveToNext())peers.add(c.getString(0))
        }
        return peers
    }
    internal fun hasHistory700(peer:String)=readableDatabase.rawQuery("SELECT 1 FROM messages WHERE id NOT IN (SELECT id FROM stories124) AND peer=? AND kind NOT IN ('control','fanout','room') AND state NOT IN ('hidden','revoked') LIMIT 1",arrayOf(peer)).use{it.moveToFirst()}
    internal fun relayPending(peer:String)=read("peer=? AND outgoing=1 AND state='pending'",arrayOf(peer))
    fun receivedGifts():List<Pair<Int,Int>>{
        val collection=mutableListOf<Pair<Int,Int>>()
        readableDatabase.rawQuery("SELECT design,count(*) FROM gift_shelf JOIN messages USING(id) WHERE state NOT IN ('hidden','revoked') GROUP BY design",null).use{
            while(it.moveToNext())collection.add(it.getInt(0) to it.getInt(1))
        }
        return collection
    }
    internal fun draftIds()=readableDatabase.rawQuery("SELECT peer FROM drafts",null).use{c->
        buildSet<String>{while(c.moveToNext())add(c.getString(0))}
    }
    internal fun plan(peer:String,text:String,due:Long){
        require(due>System.currentTimeMillis()&&text.isNotBlank()&&peer!="local-favorites")
        val id=UUID.randomUUID().toString()
        val raw=NoteStyle(text).wire()
        writableDatabase.execSQL("INSERT INTO planned VALUES(?,?,?,?)",arrayOf<Any>(id,peer,due,cipher.encrypt("plan-"+id,peer,raw)))
    }
    internal fun planned(peer:String)=readableDatabase.rawQuery("SELECT id,due,content FROM planned WHERE peer=? ORDER BY due",arrayOf(peer)).use{c->
        buildList<Triple<String,Long,String>>{
            while(c.moveToNext()){
                val id=c.getString(0)
                add(Triple(id,c.getLong(1),noteStyle(cipher.decrypt("plan-"+id,peer,c.getString(2))).text))
            }
        }
    }
    internal fun postpone(peer:String,id:String,previous:Long):Boolean{
        val db=writableDatabase
        val values=ContentValues().apply{put("due",maxOf(previous,System.currentTimeMillis())+3600000L)}
        return db.update("planned",values,"peer=? AND id=? AND due=?",arrayOf(peer,id,previous.toString()))==1
    }
    internal fun cancelPlan(peer:String,id:String?=null)=if(id==null)writableDatabase.delete("planned","peer=?",arrayOf(peer))
        else writableDatabase.delete("planned","peer=? AND id=?",arrayOf(peer,id))
    @Synchronized internal fun releasePlan(trusted:()->Set<String>):Boolean{
        val db=writableDatabase
        val now=System.currentTimeMillis()
        val args=arrayOf(now.toString())
        if(!db.rawQuery("SELECT 1 FROM planned WHERE due<=? LIMIT 1",args).use{it.moveToFirst()})return false
        val peers=trusted()
        db.beginTransaction()
        try{
            val first=db.rawQuery("SELECT id,peer,content FROM planned WHERE due<=? ORDER BY due,rowid LIMIT 1",args).use{
                if(!it.moveToFirst())return false
                Triple(it.getString(0),it.getString(1),it.getString(2))
            }
            val (id,peer,content)=first
            if(peer in peers)enqueue(peer,cipher.decrypt("plan-"+id,peer,content))
            check(cancelPlan(peer,id)==1)
            db.setTransactionSuccessful()
            return true
        }finally{db.endTransaction()}
    }
    private fun recordEdit(item:LocalMessage){
        val raw=if(item.kind=="file")item.caption else item.body
        val key="edit-"+item.id+"-"+item.revision
        writableDatabase.execSQL("INSERT OR IGNORE INTO edits VALUES(?,?,?)",arrayOf<Any>(item.id,item.revision,cipher.encrypt(key,item.peer,raw)))
    }
    internal fun revisions(item:LocalMessage)=readableDatabase.rawQuery("SELECT rev,content FROM edits JOIN messages ON mid=id WHERE mid=? AND peer=? AND state NOT IN ('hidden','revoked','file_deleted') ORDER BY rev DESC",arrayOf(item.id,item.peer)).use{c->
        buildList<Pair<Long,NoteStyle>>{
            while(c.moveToNext()){
                val rev=c.getLong(0)
                add(rev to noteStyle(cipher.decrypt("edit-"+item.id+"-"+rev,item.peer,c.getString(1))))
            }
        }
    }
    fun draft(peer:String):String=readableDatabase.rawQuery("SELECT content FROM drafts WHERE peer=?",arrayOf(peer)).use{
        if(it.moveToFirst())cipher.decrypt("draft",peer,it.getString(0)) else ""
    }
    fun saveDraft(peer:String,value:String){
        if(value.isEmpty())writableDatabase.delete("drafts","peer=?",arrayOf(peer))
        else writableDatabase.execSQL("INSERT OR REPLACE INTO drafts VALUES(?,?)",arrayOf(peer,cipher.encrypt("draft",peer,value)))
    }
    @Synchronized fun expireNotes():Boolean{
        val db=writableDatabase
        val now=System.currentTimeMillis()
        val due=db.rawQuery("SELECT id FROM timers WHERE deadline<=?",arrayOf(now.toString())).use{it.moveToFirst()}
        if(!due)return false
        db.beginTransaction()
        try{
            db.rawQuery("SELECT m.id,m.peer FROM messages m JOIN timers t ON m.id=t.id WHERE t.deadline<=? AND m.kind IN ('text','file')",arrayOf(now.toString())).use{
                while(it.moveToNext()){
                    val expired=message(it.getString(1),it.getString(0))?:continue
                    if(expired.state !in setOf("hidden","revoked"))hide(expired,"hidden")
                }
            }
            db.delete("timers","deadline<=?",arrayOf(now.toString()))
            db.setTransactionSuccessful()
        }finally{db.endTransaction()}
        return true
    }
    internal fun stories119(now:Long)=read("id IN (SELECT id FROM stories124) AND id IN (SELECT id FROM timers WHERE deadline>?) AND kind IN ('text','file') AND state NOT IN ('hidden','revoked','file_deleted','file_delete_pending','source_unavailable')",arrayOf(now.toString()))
        .filter{val note=it.style6();!note.hidden && note.until>now && note.text.startsWith("◉ 24h\n")}

    @Synchronized internal fun sendStory119(peers:Set<String>,text:String){
        checkInterval()
        val db=writableDatabase
        db.beginTransaction()
        try{
            for(peer in peers)check(insert(LocalMessage(UUID.randomUUID().toString(),peer,text,true,System.currentTimeMillis(),"pending")))
            db.setTransactionSuccessful()
            lastText=android.os.SystemClock.elapsedRealtime()
        }finally{db.endTransaction()}
    }
    fun history(peer: String): List<LocalMessage> { expireNotes();return read("id NOT IN (SELECT id FROM stories124) AND peer = ? AND kind NOT IN ('control','fanout','room') AND state NOT IN ('hidden','revoked')", arrayOf(peer)) }

    fun pending(peer: String): List<LocalMessage> = read("peer = ? AND outgoing = 1 AND kind != 'fanout' AND state = 'pending'", arrayOf(peer)).filter{it.kind !in setOf("text","file") || it.style6().until.let{t->t==0L || t>System.currentTimeMillis()}}

    fun receiveText(item: LocalMessage): Boolean {
        require(!item.outgoing && item.kind == "text")
        val old = message(item.peer,item.id)
        if (old != null) return !old.outgoing && (old.state in setOf("hidden","revoked") ||
            (old.kind=="text" && (old.revision>item.revision || old.body==item.body) && old.replyTo==item.replyTo && old.replyPreview==item.replyPreview && old.forwarded==item.forwarded))
        return insert(item)
    }

    internal fun unread600():Map<String,Int>{
        val counts=mutableMapOf<String,Int>()
        readableDatabase.rawQuery("""SELECT peer,COUNT(*) FROM messages m WHERE outgoing=0 AND state IN ('delivered','offered','download_requested','download_unavailable') AND
            ((kind='text' AND state='delivered') OR (kind='file' AND state IN ('offered','download_requested','download_unavailable','delivered')
            AND NOT EXISTS(SELECT 1 FROM seen_media s WHERE s.id=m.id)))
            AND m.id NOT IN (SELECT id FROM stories124) AND NOT EXISTS(SELECT 1 FROM timers t WHERE t.id=m.id AND t.deadline<=CAST(? AS INTEGER)) GROUP BY peer""",
            arrayOf(System.currentTimeMillis().toString())).use{c->while(c.moveToNext())counts[c.getString(0)]=c.getInt(1)}
        return counts
    }

    @Synchronized fun markVisibleRead(peer: String, ids: List<String>): Boolean {
        if (peer == "local-favorites") return false
        val db = writableDatabase
        var changed = false
        db.beginTransaction()
        try {
            val keys=ids.distinct().take(100)
            val rows=mutableListOf<Pair<String,String>>()
            if(keys.isNotEmpty()){
                val slots=keys.joinToString(","){"?"}
                db.rawQuery("""SELECT id,kind FROM messages WHERE peer=? AND outgoing=0 AND id IN ($slots)
                  AND ((kind='text' AND state='delivered') OR (kind='file' AND state IN ('offered','download_requested','download_unavailable','delivered')
                  AND NOT EXISTS(SELECT 1 FROM seen_media WHERE seen_media.id=messages.id)))""",(listOf(peer)+keys).toTypedArray()).use{c->
                    while(c.moveToNext())rows.add(c.getString(0) to c.getString(1))
                }
            }
            for ((id,kind) in rows) {
                if(kind=="file"){
                    if(db.insertWithOnConflict("seen_media",null,ContentValues().apply{put("id",id)},SQLiteDatabase.CONFLICT_IGNORE)!=-1L){
                        queueControl(peer,"read",id)
                        changed=true
                    }
                    continue
                }
                if (db.update("messages", ContentValues().apply { put("state", "read") },
                        "id = ? AND peer = ? AND outgoing = 0 AND state = 'delivered'", arrayOf(id, peer)) == 1) {
                    queueControl(peer, "read", id)
                    changed = true
                }
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        return changed
    }

    private fun queueControl(peer: String, op: String, target: String, emoji: String = "", edit: String = "", revision: Long = 0L) {
        if(peer=="local-favorites") return
        val body=JSONObject().put("op",op).put("target",target).put("emoji",if(emoji in reactions246)"🔥" else emoji).put("premiumEmoji",if(emoji in reactions246)emoji else "").put("edit",edit).put("revision",revision).toString()
        check(insert(LocalMessage(UUID.randomUUID().toString(),peer,body,true,System.currentTimeMillis(),"pending","control")))
    }

    private fun hide(item: LocalMessage, state: String) {
        if(item.kind=="text" && item.body.isNotBlank() && item.style6().until==0L && alertAccount?.let { MessageAlerts.prefs(app,it).getBoolean("trash",false) }==true){
            trashTable(writableDatabase)
            writableDatabase.execSQL("INSERT OR IGNORE INTO local_trash VALUES(?,?,?,?)",arrayOf<Any>(item.id,item.peer,cipher.encrypt("trash-"+item.id,item.peer,item.body),System.currentTimeMillis()))
        }
        if(item.kind=="file" && item.state !in setOf("file_deleted","hidden","revoked")) deleteAttachment(item)
        check(writableDatabase.update("messages",ContentValues().apply {
            put("state",state); put("body",cipher.encrypt(item.id,item.peer,""))
            putNull("reply_preview"); putNull("reaction"); putNull("peer_reaction"); putNull("source"); putNull("caption")
        },"id = ? AND peer = ?",arrayOf(item.id,item.peer))==1)
    }

    @Synchronized fun deleteMessage(item: LocalMessage, everyone: Boolean) {
        val current=message(item.peer,item.id) ?: return
        require(current.kind in setOf("text","file"))
        require(!everyone || (current.outgoing && current.peer!="local-favorites"))
        val db=writableDatabase
        // Blob deletion is intentionally local; exported documents cannot be recalled.
        if(current.kind=="file" && current.state !in setOf("file_deleted","hidden","revoked")) deleteAttachment(current)
        db.beginTransaction()
        try {
            hide(current.copy(state=if(current.kind=="file") "file_deleted" else current.state),if(everyone) "revoked" else "hidden")
            if(everyone) queueControl(current.peer,"delete",current.id)
            db.setTransactionSuccessful()
        } finally {db.endTransaction()}
    }

    @Synchronized fun editMessage(item: LocalMessage, replacement: String) {
        val current=message(item.peer,item.id) ?: error("Сообщение не найдено")
        require(current.outgoing && current.kind in setOf("text","file") && current.state !in setOf("hidden","revoked"))
        require(replacement.toByteArray(Charsets.UTF_8).size <= LanTransport.MAX_BYTES && (current.kind=="file" || replacement.isNotBlank()))
        if(replacement == (if(current.kind=="file") current.caption else current.body)) return
        val version=current.revision+1
        val db=writableDatabase
        db.beginTransaction()
        try {
            recordEdit(current)
            val values=ContentValues().apply {
                if(current.kind=="file") put("caption",cipher.encrypt(current.id+"-caption",current.peer,replacement))
                else put("body",cipher.encrypt(current.id,current.peer,replacement))
                put("revision",version)
            }
            check(db.update("messages",values,"id = ? AND peer = ? AND outgoing = 1",arrayOf(current.id,current.peer))==1)
            // Always enqueue an edit, even for pending messages: an earlier send may be in flight.
            queueControl(current.peer,"edit",current.id,edit=replacement,revision=version)
            db.setTransactionSuccessful()
        } finally {db.endTransaction()}
    }

    @Synchronized fun react(item: LocalMessage, emoji: String) {
        require(emoji in REACTIONS || (emoji in reactions246 && privacy?.let{active246(it)}==true))
        val current=message(item.peer,item.id) ?: error("Сообщение не найдено")
        require(current.kind in setOf("text","file") && current.state !in setOf("hidden","revoked"))
        val value=if(current.reaction==emoji) "" else emoji
        val db=writableDatabase
        db.beginTransaction()
        try {
            check(db.update("messages",ContentValues().apply { put("reaction",value) },"id = ? AND peer = ?",arrayOf(item.id,item.peer))==1)
            queueControl(item.peer,"reaction",item.id,value)
            db.setTransactionSuccessful()
        } finally {db.endTransaction()}
    }

    @Synchronized fun receiveControl(peer: String, id: String, time: Long, body: String): Boolean {
        val previous=message(peer,id)
        if(previous!=null) return !previous.outgoing && previous.kind=="control" && previous.body==body
        val op=JSONObject(body)
        val targetId=UUID.fromString(op.getString("target")).toString()
        require(targetId!=id)
        val target=message(peer,targetId)
        val action=op.getString("op")
        val emoji=op.optString("premiumEmoji").takeIf{it in reactions246}?:op.optString("emoji")
        if(action=="delete") {
            // A peer may revoke only its own incoming message, never ours or another chat's.
            if(target!=null && (target.outgoing || target.kind !in setOf("file","text"))) return false
            if(target?.kind=="file" && target.state !in setOf("file_deleted","hidden","revoked")) deleteAttachment(target)
        } else if(action=="edit") {
            if(target==null || target.outgoing || target.kind !in setOf("file","text")) return false
            val value=op.getString("edit")
            require(op.getLong("revision")>0 && value.toByteArray(Charsets.UTF_8).size<=LanTransport.MAX_BYTES && (target.kind=="file" || value.isNotBlank()))
        } else if(action=="read") {
            if (target == null || !target.outgoing || target.kind !in setOf("text","file")) return false
        } else if(action=="reaction") {
            require(emoji.isEmpty() || emoji in REACTIONS || emoji in reactions246)
            if(target==null || target.kind !in setOf("file","text")) return false
        } else return false
        val db=writableDatabase
        db.beginTransaction()
        try {
            if(action=="delete") {
                if(target==null) check(insert(LocalMessage(targetId,peer,"",false,time,"revoked")))
                else hide(target.copy(state=if(target.kind=="file") "file_deleted" else target.state),"revoked")
            } else if(action=="edit" && target!=null && target.state !in setOf("hidden","revoked")) {
                val version=op.getLong("revision")
                if(version>target.revision) recordEdit(target)
                if(version>target.revision) check(db.update("messages",ContentValues().apply {
                    val value=op.getString("edit")
                    if(target.kind=="file") put("caption",cipher.encrypt(target.id+"-caption",peer,value)) else put("body",cipher.encrypt(target.id,peer,value))
                    put("revision",version)
                },"id = ? AND peer = ? AND outgoing = 0",arrayOf(targetId,peer))==1)
            } else if(action=="read" && target!=null) {
                db.update("messages", ContentValues().apply { put("state","read") },
                    "id = ? AND peer = ? AND outgoing = 1 AND state IN ('pending','delivered')", arrayOf(targetId,peer))
            } else if(action=="reaction" && target!=null && target.state !in setOf("hidden","revoked")) {
                check(db.update("messages",ContentValues().apply { put("peer_reaction",emoji) },"id = ? AND peer = ?",arrayOf(targetId,peer))==1)
            }
            check(insert(LocalMessage(id,peer,body,false,time,"delivered","control")))
            db.setTransactionSuccessful()
            return true
        } finally {db.endTransaction()}
    }

    internal fun archivePage(after:Long):List<Pair<Long,LocalMessage>> {
        val keys=mutableListOf<Long>()
        readableDatabase.rawQuery("SELECT rowid FROM messages WHERE rowid>? AND kind IN ('text','group') AND state NOT IN ('hidden','revoked') ORDER BY rowid LIMIT 100",arrayOf(after.toString())).use { c -> while(c.moveToNext())keys.add(c.getLong(0)) }
        return keys.mapNotNull { k -> read("rowid=?",arrayOf(k.toString())).firstOrNull()?.let { k to it } }
    }
    internal fun latestPreview(peer:String):String {
        val last=read("id NOT IN (SELECT id FROM stories124) AND peer=? AND kind IN ('text','file','call') AND state NOT IN ('hidden','revoked','file_deleted')",arrayOf(peer),true).firstOrNull()?:return ""
        val style=last.style6()
        if(style.until>0 && style.until<=System.currentTimeMillis())return ""
        return if(style.hidden)"Спойлер" else if(last.markedAdult())"Медиа 18+" else last.summary6().take(140)
    }
    private fun read(selection: String, args: Array<String>, latest:Boolean=false): List<LocalMessage> {
        val result = mutableListOf<LocalMessage>()
        readableDatabase.query("messages", arrayOf("id", "peer", "body", "outgoing", "created_at", "state", "kind", "source", "file_size", "reply_to", "reply_preview", "reaction", "peer_reaction", "forwarded", "caption", "revision"), selection, args, null, null, if(latest)"created_at DESC, id DESC" else "created_at ASC, id ASC", if(latest)"1" else null).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(LocalMessage(cursor.getString(0), cursor.getString(1), cipher.decrypt(cursor.getString(0), cursor.getString(1), cursor.getString(2)), cursor.getInt(3) != 0, cursor.getLong(4), cursor.getString(5), cursor.getString(6), !cursor.isNull(7), cursor.getLong(8), cursor.getString(9), if(cursor.isNull(10)) null else cipher.decrypt(cursor.getString(0)+"-reply",cursor.getString(1),cursor.getString(10)), cursor.getString(11)?.takeIf { it.isNotEmpty() }, cursor.getString(12)?.takeIf { it.isNotEmpty() }, cursor.getInt(13)!=0, if(cursor.isNull(14)) "" else cipher.decrypt(cursor.getString(0)+"-caption",cursor.getString(1),cursor.getString(14)), cursor.getLong(15)))
            }
        }
        return result
    }
}



internal const val VIDEO_BLOCK = 88000
internal fun LocalMessage.isRoundClip() = kind == "file" && !linked && size in 1L..32000000L &&
    body.matches(Regex("round-[0-9]+[.]mp4"))


internal val scpStickers=listOf("☣️","👁️","🛸","👽","🧪","🕵️","🚨","🗿","💀","🖤","🔥","👻")
internal data class NoteStyle(val text:String,val hidden:Boolean=false,val sticker:Boolean=false,val until:Long=0){
    fun wire():String{
        val value=if(hidden||sticker||until>0||text.startsWith("[scp6:"))
            "[scp6:"+(if(hidden)"h" else if(sticker)"s" else "t")+":"+until+"]"+text else text
        require(value.toByteArray().size<=LanTransport.MAX_BYTES){"Слишком длинное сообщение"}
        return value
    }
}
private val noteHeader=Regex("^\\[scp6:([hst]):([0-9]{1,14})\\]")
internal fun noteStyle(raw:String):NoteStyle {
    val h=noteHeader.find(raw)?:return NoteStyle(raw)
    val text=raw.substring(h.value.length)
    return NoteStyle(text,h.groupValues[1]=="h",h.groupValues[1]=="s" && text in scpStickers,h.groupValues[2].toLong())
}
internal fun LocalMessage.style6()=noteStyle(if(kind=="file")caption else body)
internal fun LocalMessage.summary6():String{
    val m=style6()
    return when{
        m.hidden->"Спойлер"
        m.sticker || isArt(m.text)->"Стикер"
        m.until>0->"Исчезающее сообщение"
        kind=="file"->m.text.ifBlank{body}
        else->m.text
    }
}

internal fun NoteStyle.isStory124()=until>0L && text.startsWith("◉ 24h\n")
internal fun LocalMessage.isStory124()=kind in setOf("text","file") && style6().isStory124()
