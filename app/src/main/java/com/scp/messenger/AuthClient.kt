package com.scp.messenger

import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

data class AuthResult(val user: JSONObject, val sessionCookie: String, val recoveryCodes: List<String>, val warning: String?)

class AuthClient(private val baseUrl: String) {
    fun login(username: String, password: String, deviceId: String): AuthResult =
        request("login", JSONObject().put("username", username).put("password", password).put("device_id", deviceId))

    fun register(username: String, password: String, invite: String, acceptedPrivacy: Boolean, deviceId: String): AuthResult {
        require(acceptedPrivacy) { "Необходимо принять политику конфиденциальности" }
        require(username.matches(Regex("[a-zA-Z0-9_]{3,32}"))) { "Неверный никнейм" }
        require(password.length >= 10) { "Пароль: минимум 10 символов" }
        val body = JSONObject().put("username", username).put("password", password)
            .put("accepted_privacy", true).put("device_id", deviceId)
        if (invite.isNotBlank()) body.put("invited_by", invite.trim())
        return request("register", body)
    }

    // Invoke from a background thread. Keep session cookies out of logs and plaintext preferences.
    private fun request(action: String, body: JSONObject): AuthResult {
        val url = URL(baseUrl.trimEnd('/') + "/api/" + action)
        require(url.protocol == "https" && url.userInfo == null) { "Требуется HTTPS" }
        val connection = url.openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.requestMethod = "POST"
            connection.connectTimeout = 15000
            connection.readTimeout = 30000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty("User-Agent", "SCP Messenger Android")
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: "{}"
            val json = JSONObject(response)
            if (status !in 200..299) error(json.optString("error", "Ошибка сервера: " + status))
            val cookie = connection.headerFields.entries
                .filter { it.key?.equals("Set-Cookie", ignoreCase = true) == true }
                .flatMap { it.value }.map { it.substringBefore(';') }
                .firstOrNull { it.startsWith("token=") } ?: error("Сервер не выдал сессию")
            val codes = json.optJSONArray("recoveryCodes")
            return AuthResult(json.getJSONObject("user"), cookie,
                if (codes == null) emptyList() else (0 until codes.length()).map { codes.getString(it) },
                if (json.isNull("warning")) null else json.optString("warning"))
        } finally {
            connection.disconnect()
        }
    }
}
