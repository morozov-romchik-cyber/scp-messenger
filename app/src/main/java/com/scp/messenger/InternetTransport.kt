package com.scp.messenger

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONObject
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

/** Store-and-forward internet transport. TLS plus signed hybrid-encrypted envelopes.
 * The relay sees routing metadata but not text. No forward-secrecy guarantee.
 * Short voice notes fit one encrypted envelope. Larger attachments use LAN.
 */
internal class InternetTransport(
    private val accountId: String,
    private val username: String,
    private val directory: DirectoryClient,
    private val trust: TrustedPeers,
    private val store: LocalStore
) {
    private val identity=PeerIdentity(accountId)
    private val alias="scp_relay_rsa_v1_"+UUID.fromString(accountId)
    private val ks=KeyStore.getInstance("AndroidKeyStore").apply {load(null)}
    private val random=SecureRandom()
    private val encoder=Base64.getEncoder()
    private val decoder=Base64.getDecoder()
    private val oaep=OAEPParameterSpec("SHA-256","MGF1",MGF1ParameterSpec.SHA1,PSource.PSpecified.DEFAULT)
    private var throttle252=0
    private val keys=mutableMapOf<String,java.security.PublicKey>()
    companion object { const val MAX_VOICE = 88000L }
    val typingUntil = mutableMapOf<String,Long>()
    val remoteProfiles = mutableMapOf<String,PublicProfile>()
    private val profileSent = mutableMapOf<String,Long>()
    private val asked = mutableMapOf<String,Long>()
    private var profilePending: String? = null
    private var typed: Pair<String,Long>? = null
    private var prefetched: JSONObject? = null
    private var canChain = false
    private var chainCount = 0
    private var directYield997=false
    private var wasBackground = false
    private var idlePolls = 0
    private var nextPoll = 0L
    private var activeUntil = 0L
    private var blockedUntil = 0L
    private val recent = java.util.ArrayDeque<Long>()
    private fun clock() = android.os.SystemClock.elapsedRealtime()
    private val retryAfter = mutableMapOf<String,Long>()
    var sleepMs = 0L
        private set
    fun acceptedIds(): Set<String> = submitted.keys.toSet()
    // Rebuild monotonic retry timestamps across restarts, without treating relay acceptance as a peer receipt.
    private val submitted=mutableMapOf<String,Long>().apply {
        val now=System.currentTimeMillis()
        val elapsed=clock()
        val cleanup=store.relayAccepted.edit()
        for((id,time) in store.relayAccepted.all){
            val age=now-(time as? Long ?: 0L)
            if(age in 0L..86400000L)put(id,elapsed-age) else cleanup.remove(id)
        }
        cleanup.apply()
    }
    var networkName = username
        private set
    var warning: String? = null
        private set
    private var lastSentPeer: String? = null
    private var ready=false
    var incomingRequests: List<DirectoryEntry> = emptyList()
        private set
    var onlinePeers: Set<String> = emptySet()
        private set
    var acceptedPeers: Set<String> = emptySet()
        private set
    var peerStatuses: Map<String,String> = emptyMap()
        private set
    private var outgoingInvites: Map<String,String> = emptyMap()
    private val lastInvite = mutableMapOf<String, Long>()
    var contactsSupported = false
        private set
    private fun fingerprints(array: org.json.JSONArray?): Set<String> =
        if (array == null) emptySet() else (0 until array.length()).mapNotNull { array.optString(it).takeIf { id -> id.matches(Regex("[0-9a-f]{64}")) } }.toSet()
    private fun updateContacts(response: JSONObject) {
        contactsSupported = response.has("accepted") && response.has("requests")
        acceptedPeers = fingerprints(response.optJSONArray("accepted"))
        onlinePeers = fingerprints(response.optJSONArray("online"))
        val requests = response.optJSONArray("requests")
        incomingRequests = if (requests == null) emptyList() else (0 until requests.length()).mapNotNull { i ->
            val item = requests.optJSONObject(i) ?: return@mapNotNull null
            val name = item.optString("username")
            val id = item.optString("fingerprint")
            if (name.matches(Regex("[a-zA-Z0-9_]{3,32}")) && id.matches(Regex("[0-9a-f]{64}"))) DirectoryEntry(name,id) else null
        }
        val outgoing = response.optJSONArray("outgoing")
        outgoingInvites = if (outgoing == null) emptyMap() else (0 until outgoing.length()).mapNotNull { i ->
            val item = outgoing.optJSONObject(i) ?: return@mapNotNull null
            val id = item.optString("fingerprint")
            if (id.matches(Regex("[0-9a-f]{64}"))) id to item.optString("state") else null
        }.toMap()
    }
    private fun syncContacts() {
        if (!contactsSupported) return
        val removed = trust.pendingGlobalRemovals().firstOrNull()
        if (removed != null) {
            if (request("forget",removed).first == 200) trust.finishGlobalRemoval(removed)
            return
        }
        val trusted = trust.list().map { it.id }.toSet()
        val approved = incomingRequests.firstOrNull { it.fingerprint in trusted }
        if (approved != null) {
            val (status,response) = request("accept",approved.fingerprint)
            if (status == 200) acceptedPeers = acceptedPeers + approved.fingerprint
            else peerStatuses = peerStatuses + (approved.fingerprint to ("Не удалось принять запрос: " + response.optString("error",status.toString())))
            return
        }
        val now = android.os.SystemClock.elapsedRealtime()
        val peer = trusted.firstOrNull { it !in acceptedPeers && it !in outgoingInvites && now-(lastInvite[it] ?: -120000L)>60000L }
        if (peer != null) {
            lastInvite[peer] = now
            val (status,response) = request("invite",peer)
            if (status == 200) {
                val state = response.optString("state")
                outgoingInvites = outgoingInvites + (peer to state)
                if (state == "accepted") acceptedPeers = acceptedPeers + peer
            } else peerStatuses = peerStatuses + (peer to ("Ошибка запроса: " + response.optString("error",status.toString())))
        }
    }

    init {
        synchronized(InternetTransport::class.java){
            ks.load(null)
            if(!ks.containsAlias(alias)) KeyPairGenerator.getInstance("RSA","AndroidKeyStore").apply {
                initialize(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(2048).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
                    .setDigests(KeyProperties.DIGEST_SHA256,KeyProperties.DIGEST_SHA1).build())
            }.generateKeyPair()
            ks.load(null)
        }
    }

    private fun canonical(b:JSONObject)=listOf("scp-relay-v1",b.getString("action"),b.getString("sender"),
        b.getString("recipient"),b.getString("id"),b.getString("data"),b.getString("nonce"),b.getLong("issuedAt").toString())
        .joinToString("\n").toByteArray(Charsets.UTF_8)
    private fun sign(b:JSONObject):String {
        // PeerIdentity's existing signaling signature API is bounded; relay messages
        // use the same signing identity with a separately bounded payload.
        return identity.signRelay(canonical(b))
    }
    private fun request(action:String,recipient:String="",id:String="",data:String=""):Pair<Int,JSONObject>{
        val b=signed118(action,recipient,id,data)
        check(clock() >= blockedUntil) { "Сервер занят, повторим автоматически" }
        return checked118(action,directory.request("/v1/relay",b,262144))
    }
    private fun signed118(action:String,recipient:String,id:String,data:String):JSONObject{
        val b=JSONObject().put("action",action).put("sender",identity.fingerprint).put("recipient",recipient)
            .put("id",id).put("data",data).put("nonce",UUID.randomUUID().toString()).put("issuedAt",System.currentTimeMillis())
        b.put("signature",sign(b))
        return b
    }
    private fun checked118(action:String,result:Pair<Int,JSONObject>):Pair<Int,JSONObject>{
        if(result.first==403) {
            val reply=result.second
            val subject=reply.optString("subject")
            if(reply.optString("error") in setOf("blocked","removed") && (subject==identity.fingerprint || (subject.isEmpty() && action in setOf("poll","quiet","key")))) {
                store.expel(if(reply.optString("error")=="removed") -2L else reply.optLong("until",-1))
                error("Доступ закрыт")
            }
        }
        if(result.first in 200..299)throttle252=0
        recent.addLast(clock())
        while (recent.isNotEmpty() && clock() - recent.first > 60000L) recent.removeFirst()
        if (result.first == 429 && result.second.optString("error") == "mailbox_full") {
            // A full outbox must not prevent polling and acknowledging incoming items.
            error("Очередь сервера заполнена")
        }
        if (result.first == 429) {
            blockedUntil = clock() + (6000L shl throttle252.coerceAtMost(3)) + kotlin.random.Random.nextLong(1000L)
            throttle252=(throttle252+1).coerceAtMost(3)
            error(if (result.second.optString("error") == "mailbox_full") "Очередь сервера заполнена" else "Лимит запросов сервера, повторим автоматически")
        }
        return result
    }
    private fun verify(b:JSONObject,encoded:String,expected:String){
        val bytes=decoder.decode(encoded)
        require(PeerIdentity.fingerprint(bytes)==expected && b.getString("sender")==expected)
        val public=KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes))
        require(Signature.getInstance("SHA256withECDSA").apply{initVerify(public);update(canonical(b))}
            .verify(decoder.decode(b.getString("signature"))))
    }
    private var nextDevice114=0L
    private val pcCalls113=mutableMapOf<String,String>()
    private fun linked113(owner:String):String?{
        if(!store.unlocked113(owner) || trust.isBlocked(owner) || trust.list().none{it.id==owner})return null
        val p=store.prefs113()
        val pc=p.getString("allow113"+owner,"").orEmpty()
        return pc.takeIf{it.length==64 && it==p.getString("pending113"+owner,"") && p.getLong("expires113"+owner,0L)>System.currentTimeMillis() && !trust.isBlocked(it)}
    }
    private fun pc113(owner:String,op:String,msg:JSONObject){
        val pc=linked113(owner)?:return
        val body=JSONObject().put("kind","rtc").put("event","mirror113").put("owner",owner).put("op",op).put("msg",msg).put("time",System.currentTimeMillis())
        val id=UUID.randomUUID().toString()
        val data=encrypt(pc,id,body,recipientKey(pc,owner))
        check(request("send",pc,id,data).first==201)
    }
    private fun device113(sender:String,b:JSONObject){
        val prefs=store.prefs113()
        val pc=b.optString("pc")
        val stamp=b.optLong("time")
        val now=System.currentTimeMillis()
        if(stamp<=0 || stamp>now+30000L || (stamp<now-86400000L && pc.isNotEmpty() && !b.optBoolean("continuous") && !b.has("grant")))return
        if(b.optString("event")=="device113"){
            if(stamp<=prefs.getLong("version113"+sender,0L) || (pc!="" && !pc.matches(Regex("[a-f0-9]{64}"))))return
            prefs.edit().putLong("version113"+sender,stamp).putLong("expires113"+sender,if(b.optBoolean("continuous"))continuous114 else stamp+86400000L)
                .putString("pending113"+sender,pc).remove("allow113"+sender).apply()
        }else if(pc.isNotEmpty() && pc==prefs.getString("desktop112","") && store.unlocked113(sender)){
            val until=prefs.getLong("invite113"+sender,0L)
            if(until==continuous114 && b.optLong("grant")!=prefs.getLong("stamp114"+sender,0L))return
            if(stamp<=prefs.getLong("decision114"+sender,0L))return
            if(until>now && until==b.optLong("until")){
                val end=if(b.optBoolean("stop"))0L else until
                prefs.edit().putLong("decision114"+sender,stamp).putLong("ok114"+sender,end).apply()
                runCatching{sendEnvelope(pc,UUID.randomUUID().toString(),JSONObject()
                    .put("kind","rtc").put("event","desktop112").put("op","approved").put("peer",sender).put("until",end).put("time",now))}
            }
        }
    }
    private fun recipientKey(peer:String,owner:String?=null):java.security.PublicKey{
        require(trust.list().any{it.id==peer} || (owner!=null && linked113(owner)==peer))
        return keys[peer] ?: run {
            val (status,response)=request("get",peer)
            require(status==200){"Ключ собеседника ещё не доступен ("+response.optString("error",status.toString())+")"}
            val proof=response.getJSONObject("proof")
            require(proof.getString("action")=="key")
            verify(proof,response.getString("key"),peer)
            val key=KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(decoder.decode(proof.getString("data")))) as java.security.interfaces.RSAPublicKey
            require(key.modulus.bitLength()==2048)
            keys[peer]=key
            key
        }
    }
    private fun aad(sender:String,recipient:String,id:String)=("scp-envelope-v1\n"+sender+"\n"+recipient+"\n"+id).toByteArray(Charsets.UTF_8)
    private fun encrypt(peer:String,id:String,body:JSONObject,recipient:java.security.PublicKey=recipientKey(peer),block124:ByteArray?=null):String{
        val key=ByteArray(32).also{random.nextBytes(it)}
        val iv=ByteArray(12).also{random.nextBytes(it)}
        try{
            val rsa=Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
            rsa.init(Cipher.ENCRYPT_MODE,recipient,oaep)
            val wrapped=rsa.doFinal(key)
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE,SecretKeySpec(key,"AES"),GCMParameterSpec(128,iv))
            cipher.updateAAD(aad(identity.fingerprint,peer,id))
            // Keep the metadata and the raw block under the same authenticated envelope.
            val header=body.toString().toByteArray(Charsets.UTF_8)
            val plain=if(block124==null)header else {
                require(header.size in 1..2048 && block124.size<=VIDEO_BLOCK)
                java.nio.ByteBuffer.allocate(4+header.size+block124.size)
                    .putInt(header.size).put(header).put(block124).array()
            }
            val encrypted=cipher.doFinal(plain)
            return encoder.encodeToString(wrapped+iv+encrypted)
        }finally{key.fill(0)}
    }
    private fun decrypt(sender:String,id:String,data:String):JSONObject{
        val bytes=decoder.decode(data);require(bytes.size in 284..135000)
        val rsa=Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
        rsa.init(Cipher.DECRYPT_MODE,ks.getKey(alias,null) as java.security.PrivateKey,oaep)
        val key=rsa.doFinal(bytes.copyOfRange(0,256))
        try{
            require(key.size==32)
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE,SecretKeySpec(key,"AES"),GCMParameterSpec(128,bytes.copyOfRange(256,268)))
            cipher.updateAAD(aad(sender,identity.fingerprint,id))
            val plain=cipher.doFinal(bytes.copyOfRange(268,bytes.size))
            if(plain.size<4 || plain[0].toInt()!=0)return JSONObject(String(plain,Charsets.UTF_8))
            val n=java.nio.ByteBuffer.wrap(plain).int
            require(n in 1..2048 && plain.size-4-n in 0..VIDEO_BLOCK)
            val meta=JSONObject(String(plain,4,n,Charsets.UTF_8))
            val codec=if(meta.optString("kind")=="part")Base64.getUrlEncoder() else encoder
            return meta.put("bytes",codec.encodeToString(plain.copyOfRange(4+n,plain.size)))
        }finally{key.fill(0)}
    }
    private var checked250=false
    private fun checkEnvelope250(){
        if(checked250)return
        val me=identity.fingerprint
        val id=UUID.randomUUID().toString()
        val probe=JSONObject().put("text","SCP • "+UUID.randomUUID())
        val wire=encrypt(me,id,probe,ks.getCertificate(alias).publicKey)
        check(decrypt(me,id,wire).getString("text")==probe.getString("text"))
        checked250=true
    }
    private fun ensureReady(){
        if(ready)return
        try {networkName = directory.register(username,identity).username}
        catch(e:RemovedAccount){store.expel(-2L);throw e}
        checkEnvelope250()
        val (status,response)=request("key",data=encoder.encodeToString(ks.getCertificate(alias).publicKey.encoded))
        require(status==200){"Не удалось зарегистрировать ключ шифрования: "+response.optString("error",status.toString())}
        ready=true
    }
    private val directPending=mutableMapOf<String,Long>()
    // Retries within a short window address the same server slot, even after restart.
    // These ids are never used for chat messages, offers, durable receipts or calls.
    private val binaryPeers124=mutableSetOf<String>()
    private val pullIds123=linkedMapOf<String,String>()
    private fun transient123(peer:String,kind:String,target:String="",offset:Long=0L):String{
        val slotKey="$peer:$kind:$target"
        val pull=kind=="pull" || kind=="hash"
        if(pull)pullIds123[slotKey]?.let{if(it.startsWith("$offset:"))return it.substringAfter(':')}
        val span=if(kind=="typing" || kind=="part" || kind=="missing" || pull)5000L else if(peer in onlinePeers)15000L else 120000L
        val slot=System.currentTimeMillis()/span
        val seed="relay123:$peer:$kind:$target:$offset:$span:$slot"
        val id=UUID.nameUUIDFromBytes(seed.toByteArray(Charsets.UTF_8)).toString()
        val marked="f123"+id.substring(4,14)+"8"+id.substring(15)
        if(pull){
            if(pullIds123.size>=256)pullIds123.remove(pullIds123.keys.first())
            pullIds123[slotKey]="$offset:$marked"
        }
        return marked
    }
    private fun sendEnvelope(peer:String,id:String,body:JSONObject,block124:ByteArray?=null,onDirect:()->Unit={}):Boolean{
        val encrypted=encrypt(peer,id,body,block124=block124)
        val pipe=LiveCall.pipe
        if(body.optString("kind")!="story124" && !secondary105 && pipe!=null && peer==pipe.peer && body.getString("kind")!="rtc" &&
            (LiveCall.direct || body.getString("kind") in setOf("text","control","receipt")) && id !in directPending) {
            val bytes=JSONObject().put("id",id).put("data",encrypted).toString().toByteArray()
            if(runCatching{pipe.send(bytes)}.getOrDefault(false)) {
                onDirect()
                if(body.getString("kind") in setOf("text","offer","control","fanout","voice")) directPending[id]=clock()
                return true
            }
        }
        directPending.remove(id)
        val (status,response)=request("send",peer,id,encrypted)
        if(status==201 && response.optBoolean("consumed") && body.optString("kind")=="pull"){
            val action=if(body.optBoolean("needHash"))"hash" else "pull"
            pullIds123.remove("$peer:$action:"+body.getString("target"))
        }
        require(status==201) { "Ретранслятор: " + response.optString("error",status.toString()) }
        return true
    }
    private val sessionKey=store.loginSession()
    private val model=staffText(android.os.Build.MODEL.take(40).replace(Regex("[\\p{Cntrl}]")," ").trim().ifBlank{"Android"})
    private var sessions=true
    private var supportsPrivacy=true
    private var lastPrivacy=""
    private var fullSyncAt=0L
    private var pollFailures=0
    private val nextPull123=mutableMapOf<String,Long>()
    private val pullAttempts119=mutableMapOf<String,Int>()
    private var preferred119:String?=null
    private var focus121:String?=null
    fun retryPeer119(peer:String,id:String?=null){
        focus121=id
        for(item in store.relayPending(peer))if(item.id !in submitted){
            retryAfter.remove(item.id)
            directPending.remove(item.id)
        }
        for(item in store.downloads(peer)){
            pulls.remove(item.id)
            pullAttempts119.remove(item.id)
            nextPull123.remove(item.id)
            pullIds123.remove("$peer:pull:"+item.id)
            pullIds123.remove("$peer:hash:"+item.id)
            singleDownload121.add(item.id)
        }
        preferred119=peer
        downloadFirst120=peer
        uploadFirst120=peer
        val prefs=store.cache998
        for((k,v) in prefs.all) if(k.startsWith("failed:") && v==true){
            val target=k.removePrefix("failed:")
            if((id==null || id==target) && System.currentTimeMillis()-prefs.getLong("since:"+target,0) in 0L..86400000L &&
                store.message(peer,target)?.let{store.canServe(it)}==true){
                prefs.edit().remove(k).putString("job:"+target,peer).apply()
            }
        }
        for((k,v) in store.cache998.all) if(k.startsWith("job:") && v==peer){
            retryUpload120.remove(k)
            singleUpload121.add(k)
        }
        activeUntil=clock()+15000L
        nextPoll=0L
        pollFailures=0
    }
    fun reconnect() {
        nextPull123.clear()
        pullAttempts119.clear()
        fullSyncAt=0L
        pollFailures=0
        nextPoll=0L
        idlePolls=0
        directPending.clear()
        retryAfter.clear()
        receiptRetry.clear()
        pulls.clear()
        retryUpload120.clear()
        nextDevice114=0L
    }

    // Persist delivery work before removing the inbox item. Even a full
    // reverse mailbox can no longer prevent the recipient draining its inbox.
    private val receiptRetry = mutableMapOf<String,Long>()
    private fun queueReceipt(sender:String,target:String) {
        check(store.receipts.edit().putString(receiptId(sender,target),sender+":"+target).commit())
    }
    private fun deliverReceipt() {
        if (clock()<blockedUntil) return
        val pending = store.receipts.all.entries.firstOrNull { (receiptRetry[it.key] ?: 0L) <= clock() } ?: return
        val key = pending.key
        val parts = pending.value.toString().split(":")
        val sender = parts.first()
        if (parts.size!=2 || trust.isBlocked(sender) || trust.list().none { it.id==sender }) {
            store.receipts.edit().remove(key).apply()
            return
        }
        runCatching {
            sendEnvelope(sender,key,JSONObject().put("kind","receipt").put("target",parts.last()))
        }.onSuccess {
            receiptRetry.remove(key)
            store.receipts.edit().remove(key).apply()
        }.onFailure { receiptRetry[key]=clock()+3500L }
    }
    private fun receiptId(sender:String,id:String)=UUID.nameUUIDFromBytes(("scp-receipt-v1\n"+sender+"\n"+id).toByteArray(Charsets.UTF_8)).toString()
    private fun clipId(target:String,index:Int) =
        UUID.nameUUIDFromBytes("scp-clip-v1:$target:$index".toByteArray(Charsets.UTF_8)).toString()
    private var historyChanged = false
    private var quietSupported = true
    private fun poll(background:Boolean):Boolean{
        val queued = prefetched
        prefetched = null
        if (queued != null) return consume(queued)
        chainCount = 0
        val quiet = background && quietSupported
        val privacy=store.privacyPoll()
        val lightweight=privacy==lastPrivacy && clock()<fullSyncAt
        val mode=if(quiet)"quiet" else "poll"
        val basic=if(lightweight)"lite" else if(supportsPrivacy)privacy else ""
        val payload=if(!sessions || basic.isEmpty())basic else if(lightweight)"lite:$sessionKey" else "$basic:$sessionKey:$model"
        val attempt=request(mode,data=payload)
        if(attempt.first==403 && attempt.second.optString("error")=="ended_session"){
            store.expel(ENDED_LOGIN)
            error("Сеанс завершён")
        }
        val first=if((supportsPrivacy || lightweight) && attempt.first==400){
            fullSyncAt=0L
            sessions=false
            request(mode,data=if(supportsPrivacy && payload!=basic)store.privacyPoll() else "")
        }else attempt
        val (status,response) = if (quiet && first.first == 400) {
            quietSupported = false
            request("poll")
        } else first
        require(status==200) { "Приём: " + response.optString("error", "HTTP $status") }
        RelaySession.current()?.takeIf{it.uid==accountId}?.rewards260(response)
        if(response.optBoolean("lite")){
            if(store.clearBefore(response.optLong("wipe")))historyChanged=true
            canChain=response.optBoolean("ackNext")
            return consume(response.optJSONObject("item") ?: return false)
        }
        if(response.has("premiumEnd"))store.syncPremium(response.optLong("premiumEnd"))

        sessions=response.optBoolean("sessionsSupported")
        lastPrivacy=privacy
        if(response.has("canHidePresence"))store.syncPresenceRole(response.optBoolean("canHidePresence"))
        supportsPrivacy=response.optBoolean("privacySupported")
        fullSyncAt=if(response.optBoolean("liteSupported"))clock()+(if(background)60000L else 12000L) else 0L
        quietSupported = response.optBoolean("quietSupported")
        if(response.has("rewardCount"))RelaySession.current()?.takeIf{it.uid==accountId}?.helperRewards?.value=
            response.optInt("rewardCount") to response.optString("rewardLast")
        RelaySession.current()?.takeIf{it.uid==accountId}?.invites?.value=response.optInt("inviteCount") to response.optString("inviteLast")
        val limits=response.optJSONObject("bans")
        if(limits!=null) RelaySession.current()?.takeIf {it.uid==accountId}?.bans?.value=limits.keys().asSequence().associateWith{limits.optLong(it)}
        val cleaned=store.clearBefore(response.optLong("wipe"))
        if(cleaned)historyChanged=true
        response.optJSONObject("bulletin")?.let { store.bulletin(it) }
        updateContacts(response)
        canChain = response.optBoolean("ackNext")
        return consume(response.optJSONObject("item") ?: return false)
    }
    // A linked profile only receives messages. Never attach it to the active call.
    private var secondary105=false
    fun drain105(authorized:()->Boolean){
        secondary105=true
        repeat(5){
            if(!authorized())return
            val (code,response)=request("quiet",data="lite:$sessionKey")
            if(code!=200 || !authorized())return
            store.clearBefore(response.optLong("wipe"))
            val item=response.optJSONObject("item")?:return
            if(!consume(item))return
        }
    }
    private fun consume(item:JSONObject):Boolean {
        val sender=item.getString("sender");val id=UUID.fromString(item.getString("id")).toString()
        require(sender.matches(Regex("[0-9a-f]{64}")) && item.getString("recipient")==identity.fingerprint)
        if(trust.isBlocked(sender)){ request("ack",sender,id);return false }
        val payload=runCatching{
            val proof=JSONObject(item.getString("signature"))
            val signed=JSONObject().put("action","send").put("sender",sender).put("recipient",identity.fingerprint)
                .put("id",id).put("data",item.getString("data")).put("nonce",proof.getString("nonce"))
                .put("issuedAt",proof.getLong("issuedAt")).put("signature",proof.getString("signature"))
            verify(signed,item.getString("key"),sender)
            decrypt(sender,id,item.getString("data"))
        }.getOrNull()
        if(payload==null) {
            warning = "Не удалось проверить или расшифровать сообщение. Оно оставлено на сервере"
            request("defer",sender,id)
            return false
        }
        try {
            if(secondary105 && payload.optString("kind") !in setOf("text","voice","offer","control","receipt","fanout")){
                request("defer",sender,id)
                return false
            }
            return process(sender,id,item,payload)
        } catch (e: Exception) {
            // Keep the original for retry, but let later messages through.
            if (clock() >= blockedUntil) runCatching { request("defer",sender,id) }
            throw e
        }
    }
    private fun process(sender:String,id:String,item:JSONObject,payload:JSONObject,direct:Boolean=false):Boolean {
        if(!direct && payload.optString("kind")=="rtc" && payload.optString("event")=="fromPC113"){
            val owner=payload.optString("owner")
            if(linked113(owner)==sender){
                val msg=payload.getJSONObject("msg")
                if(payload.optString("op")=="text"){
                    val text=msg.optString("body")
                    if(text.isNotBlank() && text.toByteArray().size<=16384 && store.acceptsIncoming("text",text,true)){
                        if(store.receiveText(LocalMessage(id,owner,text,false,System.currentTimeMillis(),"delivered")))
                            pc113(owner,"received",JSONObject().put("id",id))
                    }
                }else if(msg.optString("event") in setOf("offer","end","screen995","ice")){
                    val call=UUID.fromString(msg.getString("call")).toString()
                    if(msg.optString("event")=="offer" && kotlin.math.abs(msg.optLong("time")-System.currentTimeMillis())<60000)pcCalls113[owner]=call
                    if(pcCalls113[owner]==call)store.incomingCall(owner,msg.put("direct",false))
                }
            }
            request("ack",sender,id)
            return true
        }
        val known = trust.list().any { it.id == sender }
        if(known && payload.optBoolean("binary124"))binaryPeers124.add(sender)
        if(payload.optString("kind")=="story124"){
            val format=payload.optString("format124")
            val style=noteStyle(payload.optString(if(format=="offer")"caption" else "body"))
            val now=System.currentTimeMillis()
            if(!known || trust.isBlocked(sender) || format !in setOf("text","offer") ||
                !style.isStory124() || style.until<=now || style.until>now+86520000L){
                if(!direct)request("ack",sender,id)
                return false
            }
            payload.put("kind",format)
        }
        val incomingKind=payload.optString("kind")
        if(incomingKind in setOf("text","voice","clip","offer") && !store.acceptsIncoming(incomingKind,payload.optString("body"),known)){
            if(!direct)require(request("ack",sender,id).first==200)
            return true
        }
        if(direct && (!known || trust.isBlocked(sender) || payload.optString("kind")=="rtc"))return false
        if (!known) {
            if (payload.optString("kind") !in setOf("text","voice","clip","offer")) { if(!direct)request("ack",sender,id); return false }
            val name = item.optString("username").ifBlank { payload.optString("username") }
            if (!name.matches(Regex("[a-zA-Z0-9_]{3,32}"))) { if(!direct)request("ack",sender,id); return false }
            val text = payload.optString("body")
            if (text.isBlank() || text.toByteArray(Charsets.UTF_8).size > LanTransport.MAX_BYTES) { if(!direct)request("ack",sender,id); return false }
            val registered = directory.lookup(name)
            if (registered?.fingerprint != sender || !trust.addIncoming(TrustedPeer(sender,name))) {
                warning = "Проверьте ключ контакта @$name"
                if(!direct)request("defer",sender,id); return false
            }
        }
        historyChanged = payload.optString("kind") in setOf("text","control","receipt","voice")
        when(payload.getString("kind")){
            "rtc" -> if(payload.optString("event") in setOf("device113","approved113")){
                device113(sender,payload)
            }else if(payload.optString("event")=="desktop112"){
                store.desktop112(sender,payload,id)?.let{reply->
                    if(reply.optString("op")=="console114"){
                        val cmd=payload.optString("cmd")
                        val target=payload.optString("target").ifEmpty{identity.fingerprint}
                        val regular=cmd in setOf("feeds","bots","ledger") || cmd.matches(Regex("read:[a-f0-9-]{36}"))
                        val staff=cmd in setOf("roster","audit","reports","unblock","metrics") ||
                            cmd.matches(Regex("people:[0-9]{1,6}|ban:(-1|[1-9][0-9]{0,6})|(user|helper|moderator|admin):[1-5]"))
                        val allowed=regular || (staff && store.prefs113().getLong("deskAdmin114",0L)>System.currentTimeMillis())
                        if(allowed && target.matches(Regex("[a-f0-9]{64}"))){
                            val (status,data)=request("staff",target,data=cmd)
                            if(status==200){
                                if(cmd=="feeds" || cmd.startsWith("read:")){
                                    val input=data.optJSONArray("items") ?: org.json.JSONArray()
                                    val output=org.json.JSONArray()
                                    var left=22000
                                    for(i in 0 until input.length()){
                                        val item=input.optJSONObject(i) ?: continue
                                        val lite=JSONObject()
                                        for(field in listOf("id","title","byline","body"))if(item.has(field))lite.put(field,item.optString(field))
                                        left-=lite.toString().toByteArray().size
                                        if(left<0)break
                                        output.put(lite)
                                    }
                                    reply.put("result",JSONObject().put("items",output))
                                }else reply.put("result",data)
                            }
                        }
                        reply.put("cmd",cmd)
                    }
                    if(reply.optString("op")=="stats113"){
                        val (code,stats)=request("staff",identity.fingerprint,data="stats")
                        if(code==200)reply.put("stats",stats)
                    }
                    sendEnvelope(sender,UUID.randomUUID().toString(),reply)
                }
                historyChanged=payload.optString("op") in setOf("text","copy","revise114")
            }else store.incomingCall(sender,payload)
            "fanout" -> {
                val data=JSONObject(payload.getString("body"))
                store.incoming242(data,sender,identity.fingerprint,id,payload.getLong("time"))
                historyChanged=true
                queueReceipt(sender,id)
            }
            "offer" -> {
                val caption=payload.optString("caption")
                val size=payload.getLong("size")
                val reply=payload.optString("replyTo").takeIf { it.isNotEmpty() }?.let { UUID.fromString(it).toString() }
                require(size>=0 && caption.toByteArray().size<=LanTransport.MAX_BYTES)
                val offer=LocalMessage(id,sender,payload.getString("body"),false,payload.getLong("time"),"offered","file",false,size,
                    replyTo=reply,replyPreview=payload.optString("replyPreview").takeIf { reply!=null }?.take(160),
                    forwarded=payload.optBoolean("forwarded"),caption=caption,revision=payload.optLong("revision"))
                val hash=payload.getString("hash")
                require(decoder.decode(hash).size==32)
                if(store.receiveOffer(offer)) {
                    store.rememberDigest(offer,hash)
                    if(payload.optBoolean("offline998"))store.cache998.edit().putBoolean("get:"+id,true).apply()
                    if(offer.isRoundClip() && store.message(sender,id)?.state=="offered")store.requestDownload(offer)
                    queueReceipt(sender,id)
                    historyChanged=true
                }
            }
            "pull" -> {
                val target=UUID.fromString(payload.getString("target")).toString()
                val offset=payload.getLong("offset")
                val source=store.message(sender,target)
                // Older clients omit the window and still receive a single block.
                val want=payload.optInt("window",1).coerceIn(1,4)
                val count=if(recent.size>=78 || LiveCall.stage.isNotEmpty() && !direct)1 else want
                val window=if(source!=null && offset>=0L && offset<source.size && offset%VIDEO_BLOCK==0L && store.canServe(source)){
                    val length=minOf(count.toLong(),1L+(source.size-1L-offset)/VIDEO_BLOCK).toInt()
                    runCatching{store.window122(source,offset,length)}.getOrNull()
                }else null
                for(i in 0 until count){
                    val at=offset+i.toLong()*VIDEO_BLOCK
                    val bytes=if(source!=null && store.canServe(source))(window?.getOrNull(i) ?: runCatching{store.serveRange(source,at)}.getOrNull()) else null
                    val reply=JSONObject().put("target",target).put("offset",at)
                    if(bytes==null)reply.put("kind","missing")
                    else reply.put("kind","part").put("bytes",Base64.getUrlEncoder().encodeToString(bytes))
                        .put("more",i+1<count && at+bytes.size<requireNotNull(source).size)
                    if(bytes!=null && i==0 && payload.optBoolean("needHash"))reply.put("hash",store.fileDigest(requireNotNull(source)))
                    val raw=bytes?.takeIf{payload.optBoolean("binary124")}
                    if(raw!=null)reply.remove("bytes")
                    try{
                        sendEnvelope(sender,transient123(sender,reply.getString("kind"),target,at),reply,raw)
                    }catch(e:Exception){
                        peerStatuses=peerStatuses+(sender to fileError124(e))
                        // Do not acknowledge a pull for which no bytes were sent.
                        if(i==0 && !direct)throw e
                        break
                    }
                    if(!reply.optBoolean("more"))break
                }
            }
            "part","missing" -> {
                val target=UUID.fromString(payload.getString("target")).toString()
                val note=store.message(sender,target)
                if(note!=null && !note.outgoing && note.kind=="file" && store.downloadRequested(note) &&
                    payload.getLong("offset")==store.nextOffset(note)) {
                    if(store.expected(note)==null && payload.has("hash"))store.rememberDigest(note,payload.getString("hash"))
                    val offset=payload.getLong("offset")
                    pulls.remove(target)
                    nextPull123.remove(target)
                    pullAttempts119.remove(target)
                    val done=runCatching {
                        require(payload.getString("kind")=="part" && store.expected(note)!=null)
                        store.acceptRange(note,offset,Base64.getUrlDecoder().decode(payload.getString("bytes")))
                    }.getOrElse {
                        store.markDownloadUnavailable(note)
                        warning="Файл недоступен или не прошёл проверку"
                        true
                    }
                    if(!done && payload.optBoolean("more"))pulls[target]=clock()+1200L
                    singleDownload121.remove(target)
                    if(done && store.message(sender,target)?.state=="delivered")store.cache998.edit().remove("get:"+target).apply()
                    historyChanged=done
                    if(done) peerStatuses=peerStatuses-sender
                }
            }
            "typing" -> {
                val age = System.currentTimeMillis() - payload.optLong("time")
                if (age in -3000L..5999L) typingUntil[sender] = clock() + 6000L - maxOf(0L,age)
            }
            "profileRequest" -> {
                // Do not share the profile with an unknown key or a blocked contact.
                if (known && clock() - (profileSent[sender] ?: -30000L) >= 10000L) {
                    val profile = store.myProfile(networkName)
                    sendEnvelope(sender,transient123(sender,"profile"),JSONObject()
                        .put("kind","profile").put("binary124",true).put("card",profile))
                    profileSent[sender] = clock()
                }
            }
            "profile" -> {
                val contact = trust.list().firstOrNull { it.id == sender }
                if (contact != null) runCatching {
                    val card = payload.getJSONObject("card")
                    val parsed = PublicProfile.parse(card,contact.username)
                    store.cacheProfile(sender,card)
                    remoteProfiles[sender] = parsed
                }
            }
            "receipt" -> {
                val target=UUID.fromString(payload.getString("target")).toString()
                store.acknowledge(sender,target)
                directPending.remove(target)
                submitted.remove(target)
                store.relayAccepted.edit().remove(target).apply()
                if (store.clipProgress.contains(target)) store.clipProgress.edit().remove(target).remove("pipe:"+target).apply()
            }
            "clip" -> {
                val target = UUID.fromString(payload.getString("target")).toString()
                val index = payload.getInt("index")
                require(id == clipId(target,index))
                val note = LocalMessage(target,sender,payload.getString("body"),false,payload.getLong("time"),
                    "offered","file",false,payload.getLong("size"))
                val bytes = Base64.getUrlDecoder().decode(payload.getString("block"))
                if (store.collectVideo(note,index,bytes)) {
                    historyChanged = true
                    queueReceipt(sender,target)
                }
            }
            "voice" -> {
                val name = payload.getString("body")
                val bytes = Base64.getUrlDecoder().decode(payload.getString("audio"))
                require(name.matches(Regex("voice-[0-9]+[.]m4a")) && bytes.size.toLong() in 1L..MAX_VOICE)
                val note = LocalMessage(id,sender,name,false,payload.getLong("time"),"offered","file",false,bytes.size.toLong())
                if (!store.receiveVoice(note,bytes)) { if(!direct)request("defer",sender,id); return false }
                queueReceipt(sender,id)
            }
            "text" -> {
                typingUntil.remove(sender)
                val body=payload.getString("body")
                require(body.isNotBlank() && body.toByteArray(Charsets.UTF_8).size<=LanTransport.MAX_BYTES)
                val reply=payload.optString("replyTo").takeIf{it.isNotEmpty()}?.let{UUID.fromString(it).toString()}
                val preview=payload.optString("replyPreview").takeIf{reply!=null}?.take(160)
                val revision=payload.optLong("revision");require(revision>=0)
                val saved=store.receiveText(LocalMessage(id,sender,body,false,payload.getLong("time"),"delivered",
                    replyTo=reply,replyPreview=preview,forwarded=payload.optBoolean("forwarded"),revision=revision))
                if(!saved){ if(!direct)request("defer",sender,id); return false }
                queueReceipt(sender,id)
            }
            "control" -> {
                val control = payload.getString("body")
                val op = JSONObject(control)
                // A read notification for locally removed history cannot be applied.
                // Do not leave it blocking all subsequent messages in the inbox.
                val obsolete = op.optString("op") == "read" && store.message(sender,op.getString("target")) == null
                if (!obsolete && !store.receiveControl(sender,id,payload.getLong("time"),control)) {
                    if(!direct)request("defer",sender,id)
                    return false
                }
                queueReceipt(sender,id)
            }
            else -> {if(!direct)request("ack",sender,id);return false}
        }
        if(direct)return true
        val chain = canChain && chainCount < 8
        val (ack,result)=request(if (chain) "ackNext" else "ack",sender,id)
        require(ack==200)
        if (chain) {
            prefetched=result.optJSONObject("item")
            chainCount++
        }
        return true
    }
    /** Called serially on an IO dispatcher, shared between the UI and background service. */
    private fun sendSignals() {
        if (blockedUntil > clock()) return
        val requestPeer=profilePending
        if (requestPeer != null) {
            val peer=trust.list().find { it.id==requestPeer }
            if (peer != null && !trust.isBlocked(peer.id)) {
                if (remoteProfiles[peer.id] == null) store.cachedProfile(peer)?.let { remoteProfiles[peer.id]=it }
                if (clock() - (asked[peer.id] ?: -15000L) >= 10000L) {
                    sendEnvelope(peer.id,transient123(peer.id,"profileRequest"),JSONObject().put("kind","profileRequest").put("binary124",true))
                    asked[peer.id]=clock()
                }
            }
            profilePending=null
        }
        val signal=typed ?: return
        typed=null
        val peer=signal.first
        if (clock()-signal.second < 2500L && peer in onlinePeers && !trust.isBlocked(peer) && recent.size < 92) {
            sendEnvelope(peer,transient123(peer,"typing"),JSONObject().put("kind","typing").put("time",System.currentTimeMillis()))
        }
    }
    fun step(background:Boolean = false,typing:Pair<String,Long>? = null,profile:String? = null):Boolean {
        while(recent.isNotEmpty() && clock()-recent.first>=60000L)recent.removeFirst()
        if(lastPrivacy!=store.privacyPoll())nextPoll=0L
        if (background != wasBackground) { fullSyncAt=0L; wasBackground=background; nextPoll=0L; idlePolls=0 }
        if (typing != null) typed=typing
        if (profile != null) profilePending=profile
        typingUntil.entries.removeAll { it.value <= clock() }
        var changed = false
        val pipe=LiveCall.pipe
        if(pipe!=null) {
            for(i in 0 until 8) {
                val bytes=pipe.inbox.poll() ?: break
                runCatching {
                    val packet=JSONObject(String(bytes,Charsets.UTF_8))
                    val id=UUID.fromString(packet.getString("id")).toString()
                    val body=decrypt(pipe.peer,id,packet.getString("data"))
                    if(pipe===LiveCall.pipe && process(pipe.peer,id,packet,body,true)) changed=true
                }
            }
        }
        // Publish direct chat changes before a potentially slow HTTP poll.
        // Alternate when busy so inbound traffic never starves outgoing messages.
        if(changed && !directYield997){
            directYield997=true
            sleepMs=20L
            return true
        }
        directYield997=false
        sleepMs = 5000L
        if (clock() < blockedUntil) {
            sleepMs = if(pipe?.inbox?.isEmpty()==false)20L else blockedUntil-clock()
            return changed
        }
        ensureReady()
        RelaySession.current()?.takeIf{it.uid==accountId}?.address992?.value?.takeIf{valid245(it)}?.let{networkName=it}
        warning = null
        // Wake-ups from the composer flush immediately, without an extra poll.
        (LiveCall.next() ?: Sync258.next(accountId) ?: Radio257.next(accountId))?.let { packet ->
            if(!trust.isBlocked(packet.peer) && trust.list().any{it.id==packet.peer}) {
                runCatching {
                    if(pcCalls113[packet.peer]==packet.payload.optString("call") && linked113(packet.peer)!=null)
                        pc113(packet.peer,"signal",packet.payload)
                    else sendEnvelope(packet.peer,UUID.randomUUID().toString(),packet.payload)
                }
                    .onFailure { if(packet.payload.optString("event") !in setOf("radio257","sync258"))LiveCall.retry(packet) }
                activeUntil=clock()+15000L
                nextPoll=clock()
            }
        }
        if(!secondary105 && clock()>nextDevice114){
            nextDevice114=clock()+3000L
            val prefs=store.prefs113()
            val item=prefs.all.entries.firstOrNull{it.key.startsWith("send114") && it.value is String}
            if(item!=null){
                val peer=item.key.takeLast(64)
                val packet=JSONObject(item.value as String)
                val success=runCatching{
                    if(packet.optString("pc").isNotEmpty() && (trust.isBlocked(peer) || trust.list().none{it.id==peer}))true
                    else sendEnvelope(peer,UUID.randomUUID().toString(),packet)
                }.getOrDefault(false)
                if(success && prefs.getString(item.key,null)==item.value)prefs.edit().remove(item.key).apply()
                if(!success)nextDevice114=clock()+30000L
            }
        }
        clipBurst118=false
        var sent = 0
        if (flushOne()) sent++
        if(sent>0)nextPoll=minOf(nextPoll,clock()+250L)
        if(sent>0 && !clipBurst118 && prefetched==null && clock()<nextPoll && !LiveCall.queued999()){
            sleepMs=25L
            return changed
        }
        if (!background && prefetched==null) runCatching { sendSignals() }.onFailure {
            if (profilePending != null) {
                profilePending = null
                warning = "Не удалось запросить профиль"
            }
        }
        if (sent > 0) {
            activeUntil = clock() + 15000L
            if (recent.size < 90) nextPoll = minOf(nextPoll,clock()+300L)
        }
        if(pipe!=null && store.receipts.all.isNotEmpty())deliverReceipt()
        if (clock() >= nextPoll && clock() >= blockedUntil) {
            var received = false
            try {
                historyChanged = false
                received = poll(background)
                pollFailures=0
                changed = changed || historyChanged
                if (received) activeUntil = clock() + 15000L
                if (!received) syncContacts()
            } catch (e: Exception) {
                pollFailures=(pollFailures+1).coerceAtMost(5)
                warning = (e.message ?: "Ошибка приёма").take(120)
                changed = true // local insert may have succeeded before a failed ack
            }
            idlePolls=if(received || sent>0 || clock()<activeUntil)0 else (idlePolls+1).coerceAtMost(12)
            nextPoll = clock() + when {
                pollFailures>0 -> if(background)(1500L shl (pollFailures-1)) else (750L shl (pollFailures-1)).coerceAtMost(6000L)
                warning != null -> 4000L
                prefetched!=null -> 0L
                received -> 25L
                Radio257.active?.startsWith(accountId+"/")==true -> 1100L
                pulls.values.any{it>clock()} && recent.size<45 -> 550L
                recent.size>=90 && LiveCall.stage.isEmpty() -> 4500L
                recent.size >= 105 -> 4000L
                background && idlePolls>=8 && store.economic() -> 35000L
                background && idlePolls>=5 -> 15000L
                background -> 3000L
                recent.size >= 90 -> 2100L
                clock() < activeUntil -> 850L
                idlePolls>=10 && store.economic() -> 10000L
                idlePolls>=10 -> 1700L
                idlePolls>=4 -> if(store.economic())2500L else 1300L
                recent.size < 65 -> 1000L
                else -> 1500L
            }
        }
        deliverReceipt()
        cacheProgress=false
        historyChanged=false
        requestBlock()
        if(historyChanged)changed=true
        if((uploadFirst120!=null || !cacheProgress || !lastUpload120) && recent.size<108 && LiveCall.stage.isEmpty() && clock()>=blockedUntil){
            lastUpload120=false
            runCatching{pushCache998()}.onFailure{
                val peer=store.cache998.getString(lastJob120,null)
                if(peer!=null)peerStatuses=peerStatuses+(peer to fileError124(it))
            }
        }else lastUpload120=false
        
        if (sent > 0 && prefetched == null) {
            while (sent < 3 && !clipBurst118 && flushOne()) sent++
        }
        sleepMs = when {
            clock() < blockedUntil -> blockedUntil - clock()
            LiveCall.queued999() && recent.size<90 -> 80L
            LiveCall.pipe?.inbox?.isEmpty()==false -> 10L
            prefetched != null -> 20L
            directPending.isNotEmpty() && pipe!=null -> (nextPoll-clock()).coerceIn(20L,750L)
            store.receipts.all.keys.any { (receiptRetry[it] ?: 0L) <= clock() } -> 50L
            cacheProgress -> 5L
            retryAfter.isNotEmpty() -> minOf(nextPoll,retryAfter.values.minOrNull()?:nextPoll).minus(clock()).coerceIn(30L,3000L)
            clipBurst118 || sent == 3 -> 33L
            background && idlePolls>=5 && sent==0 && directPending.isEmpty() && store.economic() -> (nextPoll-clock()).coerceIn(20L,35000L)
            else -> (nextPoll - clock()).coerceIn(20L,8000L)
        }
        // A transfer retry must not sleep until the next idle presence poll.
        val time=clock()
        if(time>=blockedUntil && recent.size<108){
            val deadline=(retryUpload120.values+pulls.values).filter{it>time}.minOrNull()
            if(deadline!=null)sleepMs=minOf(sleepMs,(deadline-time).coerceAtLeast(30L))
        }
        return changed
    }

    private val pulls=mutableMapOf<String,Long>()
    private var cacheProgress=false
    private val retryUpload120=mutableMapOf<String,Long>()
    private var uploadFirst120:String?=null
    private var downloadFirst120:String?=null
    private var lastUpload120=false
    private val singleUpload121=mutableSetOf<String>()
    private val singleDownload121=mutableSetOf<String>()
    private var lastJob120=""
    private var lastDownload120=""
    private fun chunk998(id:String,offset:Long)=UUID.nameUUIDFromBytes("file998:$id:$offset".toByteArray()).toString()
    private fun fileError124(t:Throwable):String=when(t){
        is LocalStore.SourceUnavailable -> "Исходное фото недоступно"
        else -> "Файл · "+(t.cause?:t).javaClass.simpleName
    }
    private fun pushCache998(){
        val prefs=store.cache998
        val preferred=uploadFirst120
        uploadFirst120=null
        val jobs=prefs.all.entries.filter{it.key.startsWith("job:") && (retryUpload120[it.key]?:0L)<=clock()}
            .sortedBy{it.key}
        val job=jobs.firstOrNull{it.value==preferred && it.key=="job:"+focus121} ?: jobs.firstOrNull{it.value==preferred} ?: jobs.firstOrNull{it.key>lastJob120} ?: jobs.firstOrNull() ?: return
        lastJob120=job.key
        val id=job.key.removePrefix("job:")
        val peer=job.value as String
        val m=store.message(peer,id)
        val since=prefs.getLong("since:"+id,0)
        if(m==null || !store.canServe(m) || trust.isBlocked(peer) || trust.list().none{it.id==peer} ||
            System.currentTimeMillis()-since !in 0L..86400000L){
            retryUpload120.remove(job.key)
            singleUpload121.remove(job.key)
            prefs.edit().remove(job.key).remove("since:"+id).remove("offset:"+id).apply()
            return
        }
        val pos=prefs.getLong("offset:"+id,0)
        // Acknowledge only a continuous prefix. A lost reply can safely repeat the same chunk id.
        val width=if(recent.size<90 && job.key !in singleUpload121)store.transferWidth122() else 1
        singleUpload121.add(job.key)
        retryUpload120[job.key]=clock()+(if(width>1)800L else 3500L)
        val offsets=(0 until width).map{pos+it*VIDEO_BLOCK.toLong()}.filter{it<m.size}
        val blocks=store.window122(m,pos,offsets.size)
        val packets=offsets.mapIndexed{i,at->
            val key=chunk998(id,at)
            val body=JSONObject().put("target",id).put("offset",at)
            val raw=blocks[i].takeIf{peer in binaryPeers124 || m.isStory124()}
            if(raw==null)body.put("bytes",encoder.encodeToString(blocks[i]))
            signed118("put998",peer,key,encrypt(peer,key,body,block124=raw))
        }
        val results=kotlinx.coroutines.runBlocking{
            packets.map{packet->async(kotlinx.coroutines.Dispatchers.IO){
                runCatching{directory.request("/v1/relay",packet,262144)}
            }}.awaitAll()
        }
        var cursor=pos
        var denied=false
        for(i in results.indices){
            val result=results[i].getOrElse{
                peerStatuses=peerStatuses+(peer to fileError124(it))
                null
            }?:continue
            val code=checked118("put998",result).first
            if(code==201 && cursor==offsets[i]){
                cursor=minOf(m.size,cursor+VIDEO_BLOCK)
                // A later rate-limit exception must not undo an accepted range.
                if(cursor<m.size)prefs.edit().putLong("offset:"+id,cursor).apply()
            }
            if(code!=201)peerStatuses=peerStatuses+(peer to "Файл · HTTP $code")
            if(code in listOf(403,409))denied=true
        }
        val edit=prefs.edit().putLong("offset:"+id,cursor)
        if(denied)edit.remove(job.key).putBoolean("failed:"+id,true)
        if(cursor>=m.size)edit.remove(job.key)
        edit.apply()
        if(denied || cursor>=m.size || cursor==pos+offsets.size*VIDEO_BLOCK.toLong())singleUpload121.remove(job.key)
        if(cursor==pos && !denied)retryUpload120[job.key]=clock()+(if(width>1)800L else 3500L)
        if(cursor>pos || denied){
            if(!denied)peerStatuses=peerStatuses-peer
            retryUpload120.remove(job.key)
            lastUpload120=true
            cacheProgress=true
        }
    }
    private fun pullCache998(m:LocalMessage,pos:Long):Boolean{
        val width=if(recent.size<85 && LiveCall.stage.isEmpty() && pos>0 && m.id !in singleDownload121)store.transferWidth122() else 1
        singleDownload121.add(m.id)
        val offsets=(0 until width).map{pos+it*VIDEO_BLOCK.toLong()}.filter{it<m.size}
        if(offsets.isEmpty())return false
        val requests=offsets.map{signed118("get998",m.peer,chunk998(m.id,it),"")}
        val replies=kotlinx.coroutines.runBlocking{
            requests.map{packet->async(kotlinx.coroutines.Dispatchers.IO){
                runCatching{directory.request("/v1/relay",packet,262144)}
            }}.awaitAll()
        }
        var advanced=false
        var gap=false
        for(i in replies.indices){
            val result=replies[i].getOrNull()
            if(result==null){gap=true;continue}
            val (status,item)=checked118("get998",result)
            if(status!=200)gap=true
            if(!gap){
                acceptCache119(m,offsets[i],item)
                advanced=true
            }
        }
        if(!gap)singleDownload121.remove(m.id)
        return advanced
    }
    private fun acceptCache119(m:LocalMessage,pos:Long,item:JSONObject):Boolean{
        val key=chunk998(m.id,pos)
        val signed=JSONObject(item.getString("proof")).put("action","put998").put("sender",m.peer)
            .put("recipient",identity.fingerprint).put("id",key).put("data",item.getString("data"))
        verify(signed,item.getString("key"),m.peer)
        val body=decrypt(m.peer,key,item.getString("data"))
        require(body.getString("target")==m.id && body.getLong("offset")==pos)
        val done=store.acceptRange(m,pos,decoder.decode(body.getString("bytes")))
        if(done){
            historyChanged=true
            store.cache998.edit().remove("get:"+m.id).apply()
            peerStatuses=peerStatuses-m.peer
        }
        peerStatuses=peerStatuses-m.peer
        pulls.remove(m.id)
        nextPull123.remove(m.id)
        pullAttempts119.remove(m.id)
        return true
    }
    private fun requestBlock() {
        if (clock()<blockedUntil) return
        val preferred=downloadFirst120
        downloadFirst120=null
        for(peer in trust.list().sortedByDescending{it.id==preferred}) {
            if(trust.isBlocked(peer.id)) continue
            val note=store.downloads(peer.id).sortedBy{if(preferred==peer.id && it.id==focus121)0 else if(it.id==lastDownload120)2 else 1}.firstOrNull {
                (pulls[it.id] ?: 0L)<=clock() && store.lanProgress122(it)==null
            } ?: continue
            lastDownload120=note.id
            val pos=store.nextOffset(note)
            val needHash=store.expected(note)==null
            val cached=store.cache998.getBoolean("get:"+note.id,false) && !needHash
            if(recent.size>=108){
                pulls[note.id]=recent.first+60050L
                return
            }
            if(cached){
                val fetched=runCatching{pullCache998(note,pos)}.getOrElse{
                    // A later failure in the batch cannot invalidate earlier verified bytes.
                    store.nextOffset(note)>pos
                }
                if(fetched){cacheProgress=true;return}
            }
            val tries=pullAttempts119[note.id]?:0
            pullAttempts119[note.id]=(tries+1).coerceAtMost(3)
            pulls[note.id]=clock()+(if(recent.size<92)900L shl tries else 4500L)
            if((cached && tries==0 && preferred!=peer.id && peer.id !in onlinePeers) || clock()<blockedUntil || recent.size>=108)return
            // Keep checking the offline copy, but avoid piling up pulls while the source sleeps.
            if(peer.id !in onlinePeers && tries>0 && preferred!=peer.id && (nextPull123[note.id]?:0L)>clock())return
            val percent=(100.0*pos/maxOf(1L,note.size)).toInt()
            peerStatuses=peerStatuses+(peer.id to "Загрузка файла: $percent%")
            runCatching {
                val requestId=transient123(peer.id,if(needHash)"hash" else "pull",note.id,pos)
                sendEnvelope(peer.id,requestId,JSONObject().put("kind","pull").put("binary124",true).put("needHash",needHash).put("window",if(recent.size<78 && tries==0 && note.id !in singleDownload121)4 else 1).put("target",note.id).put("offset",pos))
                nextPull123[note.id]=clock()+30000L
            }.onFailure { peerStatuses=peerStatuses+(peer.id to fileError124(it)); pulls[note.id]=clock()+2000L }
            nextPoll=minOf(nextPoll,clock()+160L)
            return
        }
    }

    private var clipBurst118=false
    private var nextClip118=0L
    // Sign and advance the durable cursor only on the serial relay worker.
    // Only the HTTP exchanges overlap. Retries reuse stable block IDs.
    private fun burst118(item:LocalMessage,index:Int,count:Int,part:(Int)->JSONObject):Int{
        val route=DirectoryRoute.client
        val packets=(index until minOf(index+3,count)).map{ i->
            val id=clipId(item.id,i)
            signed118("send",item.peer,id,encrypt(item.peer,id,part(i)))
        }
        check(route===DirectoryRoute.client && clock()>=blockedUntil)
        val replies=kotlinx.coroutines.runBlocking{
            packets.map{packet->async(kotlinx.coroutines.Dispatchers.IO){
                runCatching{
                    check(route===DirectoryRoute.client)
                    directory.request("/v1/relay",packet,262144)
                }
            }}.awaitAll()
        }
        var cursor=index
        var failure:Throwable?=null
        for(reply in replies){
            try{
                val (code,json)=checked118("send",reply.getOrThrow())
                require(code==201){"Ретранслятор: "+json.optString("error",code.toString())}
                if(failure==null)cursor++
            }catch(e:Exception){if(failure==null)failure=e}
        }
        if(failure!=null){
            if(cursor>index)store.clipProgress.edit().putInt(item.id,cursor).apply()
            throw failure
        }
        return cursor
    }
    private fun flushOne():Boolean {
        if (clock() < blockedUntil) return false
        val now=android.os.SystemClock.elapsedRealtime()
        // Rotate contacts and prioritise new items over retries. Otherwise an
        // offline peer with a long queue can starve all subsequent contacts.
        retryAfter.entries.removeAll { it.value <= now }
        directPending.entries.removeAll { now-it.value>86400000L }
        submitted.entries.removeAll { now - it.value > 86400000L }
        val contacts = trust.list()
        val pending700=store.pendingPeers700()
        val start = contacts.indexOfFirst { it.id == lastSentPeer } + 1
        val preferred=preferred119
        preferred119=null
        val ordered=contacts.drop(start)+contacts.take(start)
        for(peer in if(preferred==null)ordered else ordered.sortedByDescending{it.id==preferred}){
            if (trust.isBlocked(peer.id)) continue
            if (outgoingInvites[peer.id] == "declined" && peer.id !in acceptedPeers) {
                peerStatuses = peerStatuses + (peer.id to "Контакт ограничил общение")
                continue
            }
            if (peerStatuses[peer.id] == "Контакт ограничил общение") peerStatuses = peerStatuses - peer.id
            if(peer.id !in pending700)continue
            val item = store.relayPending(peer.id).asSequence()
                .filter { !it.isRoundClip() || now>=nextClip118 }
                .filter { it.id !in retryAfter && it.kind in setOf("text","control","file","fanout") }
                .filter { LiveCall.pipe==null || now - (directPending[it.id] ?: -300000L) > 3000L }
                .filter { submitted[it.id]?.let { stamp -> now-stamp > (if(peer.id in onlinePeers)60000L else 900000L) } ?: true }
                .minWithOrNull(compareBy<LocalMessage> { it.id in submitted }
                    .thenBy { it.kind!="text" }
                    .thenBy { it.kind == "control" && it.body.contains("\"op\":\"read\"") }
                    .thenBy { it.isRoundClip() }
                    .thenBy { submitted[it.id] ?: it.createdAt }) ?: continue
            val body=JSONObject().put("kind",item.kind).put("body",item.body).put("time",item.createdAt)
                .put("replyTo",item.replyTo.orEmpty()).put("replyPreview",item.replyPreview.orEmpty())
                .put("forwarded",item.forwarded).put("revision",item.revision).put("username",networkName)
            var complete = true
            val attempt=runCatching {
                // Keep the normal mailbox available for chat, including during a long offline call backlog.
                val cachedClip=item.isRoundClip() && (store.cache998.contains("since:"+item.id) ||
                    (!LiveCall.direct && item.size>VIDEO_BLOCK && item.id !in submitted))
                if(cachedClip && !store.cache998.contains("since:"+item.id)){
                    check(store.cache998.edit().putLong("since:"+item.id,System.currentTimeMillis())
                        .putString("job:"+item.id,peer.id).commit())
                }
                if (item.isRoundClip() && !cachedClip) {
                    val count = (item.size.toInt()+VIDEO_BLOCK-1)/VIDEO_BLOCK
                    val index = store.clipProgress.getInt(item.id,0).coerceIn(0,count-1)
                    fun part(i:Int)=JSONObject().put("kind","clip").put("target",item.id).put("body",item.body)
                        .put("index",i).put("size",item.size).put("time",item.createdAt)
                        .put("block",Base64.getUrlEncoder().encodeToString(store.videoBlock(item,i))).put("username",networkName)
                    val viaPipe="pipe:"+item.id
                    var directClip=store.clipProgress.getBoolean(viaPipe,false)
                    while(recent.isNotEmpty() && now-recent.first>=60000L)recent.removeFirst()
                    if(recent.size>=94 && !LiveCall.direct){
                        nextClip118=recent.first+60050L
                        return false
                    }
                    val next=if(index+1<count && LiveCall.stage.isEmpty() && LiveCall.pipe==null && recent.size<90){
                        clipBurst118=true
                        burst118(item,index,count,::part)
                    }else{
                        sendEnvelope(peer.id,clipId(item.id,index),part(index)){directClip=true}
                        index+1
                    }
                    complete = next == count
                    val progress=store.clipProgress.edit()
                    if(complete && directClip){
                        // The relay did not receive every block. Wait for the peer, then retry from block zero.
                        directPending[item.id]=now
                        progress.remove(item.id).remove(viaPipe)
                    }else progress.putInt(item.id,next).putBoolean(viaPipe,directClip)
                    progress.apply()
                    peerStatuses = peerStatuses + (peer.id to "Видео: "+(next*100/count)+"%")
                    return@runCatching true
                }
                if (item.kind == "file" && (item.linked || item.size !in 1L..MAX_VOICE || !item.body.matches(Regex("voice-[0-9]+[.]m4a")))) {
                    body.put("kind","offer").put("offline998",store.cache998.contains("since:"+item.id)).put("size",item.size).put("caption",item.caption).put("hash",store.fileDigest(item))
                } else if (item.kind == "file") {
                    val out = java.io.ByteArrayOutputStream()
                    store.writeAttachment(item,out)
                    require(out.size().toLong() == item.size)
                    body.put("kind","voice").put("audio",Base64.getUrlEncoder().encodeToString(out.toByteArray()))
                }
                if(item.isStory124())body.put("format124",body.getString("kind")).put("kind","story124")
                sendEnvelope(peer.id,item.id,body.put("binary124",true))
                if(item.kind=="text" && item.style6().until==0L && !item.style6().hidden && linked113(peer.id)!=null)
                    runCatching{pc113(peer.id,"text",JSONObject().put("id",item.id).put("body",item.style6().text).put("time",item.createdAt))}
                true
            }
            if(attempt.getOrDefault(false)) {
                if (complete) peerStatuses = peerStatuses - peer.id
                lastSentPeer = peer.id
                if (complete && item.id !in directPending) {
                    submitted[item.id]=clock()
                    if(item.kind=="text" || item.kind=="file"){
                        store.relayAccepted.edit().putLong(item.id,System.currentTimeMillis()).apply()
                    }
                }
                if (item.kind == "text" && typed?.first == peer.id) typed=null
                // HTTP 201 only confirms queuing. Only the authenticated peer can confirm delivery.
                return true
            } else {
                retryAfter[item.id] = clock() + when{
                    attempt.exceptionOrNull()?.message=="Очередь сервера заполнена" -> 15000L
                    item.kind=="text" && attempt.exceptionOrNull() is java.io.IOException -> 1000L
                    else -> 3000L
                }
                peerStatuses = peerStatuses + (peer.id to ("Отправка: " + (attempt.exceptionOrNull()?.message ?: "нет подтверждения")).take(160))
            }
        }
        return false
    }
}

