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
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

/** Store-and-forward internet transport. TLS plus signed hybrid-encrypted envelopes.
 * The relay sees routing metadata but not text. No forward-secrecy guarantee.
 * This prototype transports text only; attachments retain the LAN transport.
 */
internal class InternetTransport(
    accountId: String,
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
    private val keys=mutableMapOf<String,java.security.PublicKey>()
    private val submitted=mutableMapOf<String,Long>()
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
        val b=JSONObject().put("action",action).put("sender",identity.fingerprint).put("recipient",recipient)
            .put("id",id).put("data",data).put("nonce",UUID.randomUUID().toString()).put("issuedAt",System.currentTimeMillis())
        b.put("signature",sign(b))
        return directory.request("/v1/relay",b,262144)
    }
    private fun verify(b:JSONObject,encoded:String,expected:String){
        val bytes=decoder.decode(encoded)
        require(PeerIdentity.fingerprint(bytes)==expected && b.getString("sender")==expected)
        val public=KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes))
        require(Signature.getInstance("SHA256withECDSA").apply{initVerify(public);update(canonical(b))}
            .verify(decoder.decode(b.getString("signature"))))
    }
    private fun recipientKey(peer:String):java.security.PublicKey{
        require(trust.list().any{it.id==peer})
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
    private fun encrypt(peer:String,id:String,body:JSONObject):String{
        val key=ByteArray(32).also{random.nextBytes(it)}
        val iv=ByteArray(12).also{random.nextBytes(it)}
        try{
            val rsa=Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
            rsa.init(Cipher.ENCRYPT_MODE,recipientKey(peer),oaep)
            val wrapped=rsa.doFinal(key)
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE,SecretKeySpec(key,"AES"),GCMParameterSpec(128,iv))
            cipher.updateAAD(aad(identity.fingerprint,peer,id))
            val encrypted=cipher.doFinal(body.toString().toByteArray(Charsets.UTF_8))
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
            return JSONObject(String(cipher.doFinal(bytes.copyOfRange(268,bytes.size)),Charsets.UTF_8))
        }finally{key.fill(0)}
    }
    private fun ensureReady(){
        if(ready)return
        networkName = directory.register(username,identity).username
        val (status,response)=request("key",data=encoder.encodeToString(ks.getCertificate(alias).publicKey.encoded))
        require(status==200){"Не удалось зарегистрировать ключ шифрования: "+response.optString("error",status.toString())}
        ready=true
    }
    private fun sendEnvelope(peer:String,id:String,body:JSONObject):Boolean{
        val (status,response)=request("send",peer,id,encrypt(peer,id,body))
        require(status==201) { "Ретранслятор: " + response.optString("error",status.toString()) }
        return true
    }
    private fun receiptId(sender:String,id:String)=UUID.nameUUIDFromBytes(("scp-receipt-v1\n"+sender+"\n"+id).toByteArray(Charsets.UTF_8)).toString()
    private fun poll():Boolean{
        val (status,response)=request("poll");require(status==200) { "Приём: " + response.optString("error", "HTTP $status") }
        updateContacts(response)
        val item=response.optJSONObject("item")?:return false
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
        val known = trust.list().any { it.id == sender }
        if (!known) {
            if (payload.optString("kind") != "text") { request("ack",sender,id); return false }
            val name = item.optString("username").ifBlank { payload.optString("username") }
            if (!name.matches(Regex("[a-zA-Z0-9_]{3,32}"))) { request("ack",sender,id); return false }
            val text = payload.optString("body")
            if (text.isBlank() || text.toByteArray(Charsets.UTF_8).size > LanTransport.MAX_BYTES) { request("ack",sender,id); return false }
            val registered = directory.lookup(name)
            if (registered?.fingerprint != sender || !trust.addIncoming(TrustedPeer(sender,name))) {
                warning = "Проверьте ключ контакта @$name"
                request("defer",sender,id); return false
            }
        }
        when(payload.getString("kind")){
            "receipt" -> {
                val target=UUID.fromString(payload.getString("target")).toString()
                store.acknowledge(sender,target)
                submitted.remove(target)
            }
            "text" -> {
                val body=payload.getString("body")
                require(body.isNotBlank() && body.toByteArray(Charsets.UTF_8).size<=LanTransport.MAX_BYTES)
                val reply=payload.optString("replyTo").takeIf{it.isNotEmpty()}?.let{UUID.fromString(it).toString()}
                val preview=payload.optString("replyPreview").takeIf{reply!=null}?.take(160)
                val revision=payload.optLong("revision");require(revision>=0)
                val saved=store.receiveText(LocalMessage(id,sender,body,false,payload.getLong("time"),"delivered",
                    replyTo=reply,replyPreview=preview,forwarded=payload.optBoolean("forwarded"),revision=revision))
                if(!saved){ request("defer",sender,id); return false }
                if(!sendEnvelope(sender,receiptId(sender,id),JSONObject().put("kind","receipt").put("target",id)))return false
            }
            "control" -> {
                if(!store.receiveControl(sender,id,payload.getLong("time"),payload.getString("body"))){ request("defer",sender,id); return false }
                if(!sendEnvelope(sender,receiptId(sender,id),JSONObject().put("kind","receipt").put("target",id)))return false
            }
            else -> {request("ack",sender,id);return false}
        }
        val (ack,_)=request("ack",sender,id);require(ack==200)
        return true
    }
    /** Called serially on an IO dispatcher, only during foreground lifecycle. */
    fun step():Boolean{
        ensureReady()
        warning = null
        // A failed receipt, malformed item or contact sync must not stop the outbox.
        val changed = try { poll() } catch (e: Exception) {
            warning = "Приём: " + (e.message ?: "повторим попытку").take(120)
            // A local insert may have succeeded before a receipt request failed.
            true
        }
        try { syncContacts() } catch (e: Exception) {
            if (warning == null) warning = "Ошибка синхронизации контактов"
        }
        val now=android.os.SystemClock.elapsedRealtime()
        // Rotate contacts and prioritise new items over retries. Otherwise an
        // offline peer with a long queue can starve all subsequent contacts.
        submitted.entries.removeAll { now - it.value > 86400000L }
        val contacts = trust.list()
        val start = contacts.indexOfFirst { it.id == lastSentPeer } + 1
        for(peer in contacts.drop(start) + contacts.take(start)){
            if (trust.isBlocked(peer.id)) continue
            if (outgoingInvites[peer.id] == "declined" && peer.id !in acceptedPeers) {
                peerStatuses = peerStatuses + (peer.id to "Контакт ограничил общение")
                continue
            }
            if (peerStatuses[peer.id]?.startsWith("Отправка:") != true) peerStatuses = peerStatuses - peer.id
            val item = store.pending(peer.id).asSequence()
                .filter { it.kind == "text" || it.kind == "control" }
                .filter { now - (submitted[it.id] ?: -300000L) > 60000L }
                .minByOrNull { submitted[it.id] ?: -1L } ?: continue
            val body=JSONObject().put("kind",item.kind).put("body",item.body).put("time",item.createdAt)
                .put("replyTo",item.replyTo.orEmpty()).put("replyPreview",item.replyPreview.orEmpty())
                .put("forwarded",item.forwarded).put("revision",item.revision).put("username",networkName)
            val attempt=runCatching{sendEnvelope(peer.id,item.id,body)}
            if(attempt.getOrDefault(false)) {
                peerStatuses = peerStatuses - peer.id
                lastSentPeer = peer.id
                submitted[item.id]=now
                // HTTP 201 only confirms queuing. Only the authenticated peer can confirm delivery.
                break
            } else {
                peerStatuses = peerStatuses + (peer.id to ("Отправка: " + (attempt.exceptionOrNull()?.message ?: "нет подтверждения")).take(160))
            }
        }
        return changed
    }
}
