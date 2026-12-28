package com.scp.messenger

import android.content.Context
import android.util.Base64
import org.json.JSONObject
import org.json.JSONArray
import java.security.SecureRandom
import java.security.MessageDigest
import java.util.UUID
import java.util.Locale
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

internal const val PRIVACY_POLICY_VERSION = 1

data class AuthResult(val user: JSONObject, val sessionCookie: String, val recoveryCodes: List<String>, val warning: String?)

internal data class Account103(val slot:String,val uid:String,val name:String)

class LocalAuth(context: Context) {
    private val primary=context.applicationContext.getSharedPreferences("scp_local_account",Context.MODE_PRIVATE)
    private val portable=context.applicationContext.getSharedPreferences("scp_owner_account_v1",Context.MODE_PRIVATE)
    private val app=context.applicationContext
    internal fun slot()=primary.getString("slot103",null)?:if(primary.getBoolean("ownerSlot",false))"owner" else "primary"
    private fun storage(name:String):android.content.SharedPreferences {
        val replacement=primary.getString("replacement104_"+name,null)
        if(replacement!=null)return app.getSharedPreferences("scp_slot104_"+replacement,Context.MODE_PRIVATE)
        return originalStorage(name)
    }
    private fun originalStorage(name:String)=when(name){
        "primary"->primary
        "owner"->portable
        else->{
            require(name.matches(Regex("extra_[a-z0-9_]{3,32}")))
            app.getSharedPreferences("scp_103_"+name,Context.MODE_PRIVATE)
        }
    }
    private val prefs get()=storage(slot())
    fun ownerSelected()=slot()=="owner"
    fun hasOwner()=storage("owner").contains("profile")
    // Only the UID recorded by the server removal event is retired.
    // Keep the old preferences, identity and message store untouched.
    @Synchronized internal fun leaveRemoved(uid:String){
        logout()
        val saved=accounts()
        val removed=saved.firstOrNull{it.uid==uid}
        val next=saved.firstOrNull{it.uid!=uid}?.slot?:"primary"
        val edit=primary.edit()
        if(removed!=null){
            edit.putString("replacement104_"+removed.slot,UUID.randomUUID().toString())
            if(removed.slot.startsWith("extra_")){
                edit.putStringSet("extras103",primary.getStringSet("extras103",emptySet()).orEmpty()-removed.slot)
            }
        }
        check(edit.putString("slot103",next).putBoolean("ownerSlot",next=="owner").commit())
    }
    private fun activate(name:String){
        check(primary.edit().putString("slot103",name).putBoolean("ownerSlot",name=="owner").commit())
    }
    @Synchronized fun selectSlot(owner:Boolean)=selectSignedOut(if(owner)"owner" else "primary")
    internal fun selectSignedOut(name:String){
        require(name=="primary" || accounts().any{it.slot==name})
        sessions.clear()
        activate(name)
    }
    internal fun accounts():List<Account103>{
        val extra=primary.getStringSet("extras103",emptySet()).orEmpty().sorted()
        return (listOf("primary","owner")+extra).mapNotNull{key->
            val info=storage(key).getString("profile",null)?:return@mapNotNull null
            val obj=JSONObject(info)
            Account103(key,obj.getString("id"),obj.getString("username"))
        }
    }
    // A grant belongs to the current authenticated session. A standalone login
    // never inherits the accounts that were unlocked in another session.
    private fun grants(uid:String):Set<String>{
        val token=sessions.load("local",uid)?:return emptySet()
        val fields=token.split('|')
        if(fields.first()!="token=local-session-v1")return emptySet()
        return fields.drop(1).toSet()+uid
    }
    internal fun unlocked(uid:String)=grantsFor(uid).let{allowed->accounts().filter{it.uid in allowed}}
    private fun grantsFor(uid:String):Set<String>{
        check(profile().getString("id")==uid)
        return grants(uid)
    }
    internal fun privileged(uid:String):Boolean{
        val self=personnel(uid,null,"mybadge")
        return self.optString("role") in setOf("admin","sysadmin") && self.optInt("blocked")==0
    }
    private fun authorize(uid:String){
        check(uid in grantsFor(uid) && privileged(uid)){tr("Требуются права администратора")}
    }
    private fun include(uid:String,other:String)=synchronized(SessionStore::class.java){
        val allowed=grantsFor(uid)
        check(uid in allowed)
        sessions.save("local",uid,"token=local-session-v1|"+(allowed+other).joinToString("|"))
    }
    internal fun addAccount(uid:String,name:String,password:String,consent:Boolean):AuthResult{
        require(consent && password.isNotBlank() && name.matches(Regex("[a-zA-Z0-9_]{3,32}")))
        val normalized=name.lowercase(Locale.ROOT)
        require(normalized !in setOf("admin","sysadmin","moderator","helper"))
        require(accounts().none{it.name.equals(name,true)})
        authorize(uid)
        val key="extra_"+normalized
        val index=primary.getStringSet("extras103",emptySet()).orEmpty()+key
        check(primary.edit().putStringSet("extras103",index).commit())
        val auth=create(name,password,PRIVACY_POLICY_VERSION,null,storage(key))
        include(uid,auth.user.getString("id"))
        return auth
    }
    internal fun connectSaved(uid:String,target:Account103,password:String){
        authorize(uid)
        val dest=storage(target.slot)
        require(JSONObject(dest.getString("profile",null)!!).getString("id")==target.uid)
        checkRateLimit(dest)
        val expected=decode(dest.getString("verifier",null)!!)
        val actual=hash(password,decode(dest.getString("salt",null)!!))
        if(!MessageDigest.isEqual(expected,actual))rejectCredentials(dest)
        resetRateLimit(dest)
        include(uid,target.uid)
    }
    internal fun switchTo(uid:String,target:Account103):AuthResult=synchronized(SessionStore::class.java){
        val allowed=grantsFor(uid)
        check(uid in allowed && target.uid in allowed)
        val user=JSONObject(storage(target.slot).getString("profile",null)!!)
        check(user.getString("id")==target.uid)
        sessions.save("local",target.uid,"token=local-session-v1|"+allowed.joinToString("|"))
        activate(target.slot)
        result(user)
    }
    private val random = SecureRandom()
    private val sessions = SessionStore(context)

    fun registeredUsername(): String? = runCatching { profile().getString("username") }.getOrNull()

    @Synchronized fun rememberLogin(auth: AuthResult) {
        val user = profile()
        require(user.getString("id") == auth.user.getString("id"))
        sessions.save("local", user.getString("id"), "token=local-session-v1")
    }

    @Synchronized fun restoreLogin(): AuthResult? = runCatching {
        val user = profile()
        if (user.getString("id") in grants(user.getString("id"))) result(user) else null
    }.getOrNull()

    @Synchronized fun logout() { synchronized(SessionStore::class.java){sessions.clear()} }

    private fun encode(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun decode(s: String) = Base64.decode(s, Base64.NO_WRAP)
    private fun randomBytes(n: Int) = ByteArray(n).also { random.nextBytes(it) }

    private fun hash(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, 600000, 256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
    }

    private fun codeHash(code: String): String = encode(MessageDigest.getInstance("SHA-256")
        .digest(code.trim().uppercase(Locale.ROOT).toByteArray(Charsets.UTF_8)))

    private fun checkRateLimit(prefs:android.content.SharedPreferences=this.prefs) {
        val remaining = prefs.getLong("auth_retry_after", 0L) - System.currentTimeMillis()
        require(remaining <= 0L) { "Повторите через " + ((remaining + 999L) / 1000L) + " сек." }
    }

    private fun rejectCredentials(prefs:android.content.SharedPreferences=this.prefs): Nothing {
        val count = (prefs.getInt("auth_failed", 0) + 1).coerceAtMost(12)
        val wait = if (count < 5) 0L else (30_000L * (1L shl (count - 5))).coerceAtMost(900_000L)
        check(prefs.edit().putInt("auth_failed", count).putLong("auth_retry_after", System.currentTimeMillis() + wait).commit())
        error("Неверные учётные данные" + if (wait > 0) ". Повторите через " + (wait / 1000L) + " сек." else "")
    }

    private fun resetRateLimit(prefs:android.content.SharedPreferences=this.prefs) {
        check(prefs.edit().remove("auth_failed").remove("auth_retry_after").commit())
    }

    private fun profile(): JSONObject = JSONObject(prefs.getString("profile", null) ?: error("На этом телефоне нет сохранённого аккаунта. Создайте локальный аккаунт; вход с другого телефона пока не поддерживается."))
    private fun result(user: JSONObject, codes: List<String> = emptyList()) = AuthResult(user, "", codes, null)

    @Synchronized fun register(username: String, password: String, privacyVersion: Int): AuthResult {
        require(slot()=="primary"){tr("Другой аккаунт")}
        require(!username.equals("admin",true)){tr("Для @admin выберите восстановление из файла.")}
        return create(username,password,privacyVersion,null)
    }

    @Synchronized internal fun restoreOwner(ctx:Context,file:android.net.Uri,phrase:String,password:String):AuthResult{
        check(!hasOwner() && password.length>=10)
        val uid=OwnerKit.install(ctx,file,phrase)
        try{
            val auth=create("admin",password,PRIVACY_POLICY_VERSION,uid)
            selectSlot(true)
            return auth
        }catch(e:Exception){
            if(!hasOwner())runCatching{OwnerKit.discard(uid)}
            throw e
        }
    }

    private fun create(username:String,password:String,privacyVersion:Int,ownerId:String?,dest:android.content.SharedPreferences=storage(if(ownerId==null)"primary" else "owner")):AuthResult{
        require(privacyVersion == PRIVACY_POLICY_VERSION) { "Ознакомьтесь с политикой конфиденциальности" }
        require(!dest.contains("profile")) { "На устройстве уже есть аккаунт. Войдите или восстановите пароль." }
        require(username.matches(Regex("[a-zA-Z0-9_]{3,32}"))) { "Ник: 3–32 символа (a-z, 0-9, _)" }
        require(password.length >= 10) { "Пароль: минимум 10 символов" }
        val directory = DirectoryClient()
        val normalized = username.lowercase(Locale.ROOT)
        val pendingKey = "pending_identity_" + normalized
        val id = ownerId ?: if (directory.configured) {
            dest.getString(pendingKey, null) ?: UUID.randomUUID().toString().also {
                check(dest.edit().putString(pendingKey, it).commit())
            }
        } else UUID.randomUUID().toString()
        val admin = ownerId!=null
        val user = JSONObject().put("id", id).put("username", username)
            .put("role", if (admin) "sysadmin" else "user").put("clearance_level", if (admin) 5 else 1)
        val salt = randomBytes(32)
        val codes = List(12) { randomBytes(16).joinToString("") { "%02X".format(it.toInt() and 255) } }
        val hashes = JSONArray(codes.map { codeHash(it) })
        val verifier = encode(hash(password, salt))
        // Reserve before committing registration. Retry retains the same key if the response was lost.
        // Owner imports have already been verified by the registry.
        if (directory.configured && !admin) directory.claim(normalized, PeerIdentity(id))
        check(dest.edit().putString("profile", user.toString()).putString("salt", encode(salt))
            .putString("verifier", verifier).putString("recovery", hashes.toString())
            .putInt("privacy_policy_version", privacyVersion).putLong("privacy_policy_accepted_at", System.currentTimeMillis())
            .remove(pendingKey).commit())
        return result(user, codes)
    }

    @Synchronized fun login(username: String, password: String): AuthResult {
        checkRateLimit()
        val user = profile()
        val salt = decode(prefs.getString("salt", "")!!)
        val verifier = decode(prefs.getString("verifier", "")!!)
        val validPassword = MessageDigest.isEqual(verifier, hash(password, salt))
        if (!validPassword || !user.getString("username").equals(username, true)) rejectCredentials()
        resetRateLimit()
        return result(user)
    }

    fun changePassword(accountId:String, oldPassword:String, newPassword:String) = synchronized(prefs) {
        require(newPassword.length >= 10 && newPassword.isNotBlank()) { "Новый пароль должен содержать минимум 10 символов" }
        require(newPassword != oldPassword) { "Новый пароль совпадает со старым" }
        checkRateLimit()
        check(profile().getString("id") == accountId) { "Аккаунт изменился. Откройте профиль заново." }
        val salt=decode(requireNotNull(prefs.getString("salt",null)))
        val expected=decode(requireNotNull(prefs.getString("verifier",null)))
        val actual=hash(oldPassword,salt)
        val valid=try { MessageDigest.isEqual(expected,actual) } finally { actual.fill(0) }
        if(!valid)rejectCredentials()
        val nextSalt=randomBytes(32)
        val next=hash(newPassword,nextSalt)
        try {
            check(prefs.edit().putString("salt",encode(nextSalt)).putString("verifier",encode(next))
                .remove("auth_failed").remove("auth_retry_after").commit()) { "Не удалось сохранить пароль" }
        } finally { next.fill(0) }
    }

    @Synchronized fun recover(username: String, code: String, newPassword: String): AuthResult {
        checkRateLimit()
        val user = profile()
        if (!user.getString("username").equals(username, true)) rejectCredentials()
        require(newPassword.length >= 10) { "Пароль: минимум 10 символов" }
        val hashes = JSONArray(prefs.getString("recovery", "[]"))
        val candidate = codeHash(code)
        val index = (0 until hashes.length()).firstOrNull { MessageDigest.isEqual(hashes.getString(it).toByteArray(), candidate.toByteArray()) }
            ?: rejectCredentials()
        hashes.remove(index)
        val salt = randomBytes(32)
        check(prefs.edit().putString("salt", encode(salt)).putString("verifier", encode(hash(newPassword, salt)))
            .putString("recovery", hashes.toString()).remove("auth_failed").remove("auth_retry_after").commit())
        return result(user)
    }
}
