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

data class AuthResult(val user: JSONObject, val sessionCookie: String, val recoveryCodes: List<String>, val warning: String?)

class LocalAuth(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("scp_local_account", Context.MODE_PRIVATE)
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
        if (sessions.load("local", user.getString("id")) == "token=local-session-v1") result(user) else null
    }.getOrNull()

    @Synchronized fun logout() { sessions.clear() }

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

    private fun profile(): JSONObject = JSONObject(prefs.getString("profile", null) ?: error("Сначала зарегистрируйтесь"))
    private fun result(user: JSONObject, codes: List<String> = emptyList()) = AuthResult(user, "", codes, null)

    @Synchronized fun register(username: String, password: String): AuthResult {
        require(!prefs.contains("profile")) { "На устройстве уже есть аккаунт. Войдите или восстановите пароль." }
        require(username.matches(Regex("[a-zA-Z0-9_]{3,32}"))) { "Ник: 3–32 символа (a-z, 0-9, _)" }
        require(password.length >= 10) { "Пароль: минимум 10 символов" }
        val admin = username.equals("admin", true)
        val user = JSONObject().put("id", UUID.randomUUID().toString()).put("username", username)
            .put("role", if (admin) "sysadmin" else "user").put("clearance_level", if (admin) 5 else 1)
        val salt = randomBytes(32)
        val codes = List(12) { randomBytes(16).joinToString("") { "%02X".format(it.toInt() and 255) } }
        val hashes = JSONArray(codes.map { codeHash(it) })
        check(prefs.edit().putString("profile", user.toString()).putString("salt", encode(salt))
            .putString("verifier", encode(hash(password, salt))).putString("recovery", hashes.toString()).commit())
        return result(user, codes)
    }

    @Synchronized fun login(username: String, password: String): AuthResult {
        val user = profile()
        require(user.getString("username").equals(username, true)) { "Неверный ник или пароль" }
        val salt = decode(prefs.getString("salt", "")!!)
        val verifier = decode(prefs.getString("verifier", "")!!)
        require(MessageDigest.isEqual(verifier, hash(password, salt))) { "Неверный ник или пароль" }
        return result(user)
    }

    @Synchronized fun recover(username: String, code: String, newPassword: String): AuthResult {
        val user = profile()
        require(user.getString("username").equals(username, true)) { "Неверный ник или код" }
        require(newPassword.length >= 10) { "Пароль: минимум 10 символов" }
        val hashes = JSONArray(prefs.getString("recovery", "[]"))
        val candidate = codeHash(code)
        val index = (0 until hashes.length()).firstOrNull { MessageDigest.isEqual(hashes.getString(it).toByteArray(), candidate.toByteArray()) }
            ?: error("Неверный или использованный код")
        hashes.remove(index)
        val salt = randomBytes(32)
        check(prefs.edit().putString("salt", encode(salt)).putString("verifier", encode(hash(newPassword, salt)))
            .putString("recovery", hashes.toString()).commit())
        return result(user)
    }
}
