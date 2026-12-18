package com.scp.messenger

import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.Base64
import javax.net.ssl.HttpsURLConnection

internal data class DirectoryEntry(val username: String, val fingerprint: String)
internal class DirectoryClient(private val origin: String = BuildConfig.DIRECTORY_ORIGIN) {
    val configured: Boolean get() = origin.isNotBlank()

    private fun normalize(name: String): String {
        require(name.matches(Regex("[a-zA-Z0-9_]{3,32}"))) { "Неверный никнейм" }
        return name.lowercase(Locale.ROOT)
    }

    internal fun request(path: String, body: JSONObject? = null, maxResponse: Int = 4096): Pair<Int, JSONObject> {
        require(configured) { "Глобальный реестр ещё не подключён" }
        val url = URL(origin.trimEnd('/') + path)
        require(url.protocol == "https" && url.userInfo == null)
        val supabase = origin.trimEnd('/').endsWith("/functions/v1/scp-api")
        if (supabase) {
            require(BuildConfig.SUPABASE_ANON_KEY.isNotBlank()) { "Не настроен публичный ключ Supabase" }
            require(path == "/health" || path.startsWith("/v1/lookup?") || path == "/v1/claim") {
                "Этот маршрут Supabase ещё не реализован"
            }
        }
        val c = url.openConnection() as HttpsURLConnection
        try {
            c.connectTimeout = 15000
            c.readTimeout = 20000
            c.instanceFollowRedirects = false
            c.useCaches = false
            c.setRequestProperty("Accept", "application/json")
            if (supabase) {
                c.setRequestProperty("Authorization", "Bearer " + BuildConfig.SUPABASE_ANON_KEY)
                c.setRequestProperty("apikey", BuildConfig.SUPABASE_ANON_KEY)
            }
            if (body != null) {
                val bytes = body.toString().toByteArray(Charsets.UTF_8)
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.setFixedLengthStreamingMode(bytes.size)
                c.outputStream.use { it.write(bytes) }
            }
            val status = c.responseCode
            val stream = if (status in 200..299) c.inputStream else c.errorStream
            val result = stream?.use {
                require(maxResponse in 1..262144)
                val buffer = ByteArray(maxResponse + 1)
                var n = 0
                while (n < buffer.size) {
                    val read = it.read(buffer, n, buffer.size - n)
                    if (read < 0) break
                    n += read
                }
                require(n <= maxResponse) { "Ответ реестра слишком большой" }
                runCatching { JSONObject(String(buffer, 0, n, Charsets.UTF_8)) }.getOrElse { error("Некорректный ответ реестра (HTTP $status)") }
            } ?: JSONObject()
            return status to result
        } catch (e: java.net.SocketTimeoutException) {
            throw IllegalStateException("Глобальный реестр не ответил. Проверьте интернет и повторите попытку с тем же никнеймом.", e)
        } catch (e: java.net.UnknownHostException) {
            throw IllegalStateException("Не удалось найти адрес глобального реестра. Проверьте интернет.", e)
        } finally { c.disconnect() }
    }

    private fun entry(body: JSONObject, expected: String): DirectoryEntry {
        val name = normalize(body.getString("username"))
        require(name == expected)
        val bytes = Base64.getDecoder().decode(body.getString("key"))
        require(bytes.size in 80..160)
        val publicKey = java.security.KeyFactory.getInstance("EC").generatePublic(java.security.spec.X509EncodedKeySpec(bytes)) as java.security.interfaces.ECPublicKey
        require(publicKey.params.curve.field.fieldSize == 256)
        val fingerprint = PeerIdentity.fingerprint(bytes)
        require(fingerprint == body.getString("fingerprint")) { "Некорректный отпечаток ключа" }
        return DirectoryEntry(name, fingerprint)
    }

    fun lookup(username: String): DirectoryEntry? {
        val name = normalize(username)
        val (status, body) = request("/v1/lookup?username=" + URLEncoder.encode(name, "UTF-8"))
        if (status == 404 && body.optString("error") == "not_found") return null
        require(status == 200) { "Глобальный поиск недоступен (HTTP $status)" }
        return entry(body, name)
    }

    fun claim(username: String, identity: PeerIdentity): DirectoryEntry {
        val name = normalize(username)
        val (status, body) = request("/v1/claim", identity.directoryClaim(name))
        when (status) {
            409 -> error("Никнейм занят или ключ уже зарегистрирован")
            403 -> error("Этот никнейм зарезервирован")
        }
        require(status == 200 || status == 201) { "Не удалось подтвердить никнейм (HTTP $status)" }
        return entry(body, name).also { require(it.fingerprint == identity.fingerprint) }
    }
}
