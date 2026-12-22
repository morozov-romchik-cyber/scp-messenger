package com.scp.messenger

import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.Base64
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow

internal object DirectoryRoute {
    private fun fresh()=OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .connectTimeout(5,TimeUnit.SECONDS).readTimeout(8,TimeUnit.SECONDS)
        .writeTimeout(10,TimeUnit.SECONDS).callTimeout(16,TimeUnit.SECONDS).build()
    @Volatile var client=fresh()
        private set
    val changes=MutableStateFlow(0L)
    @Volatile var offline=false
        private set
    private var network:android.net.Network?=null
    @Synchronized fun update(next:android.net.Network?,lost:android.net.Network?=null,force:Boolean=false){
        if(lost!=null && network!=lost)return
        if(!force && next==network && offline==(next==null))return
        val initial=network==null && !offline && next!=null
        network=next
        offline=next==null
        if(initial)return
        val old=client
        client=fresh()
        old.dispatcher.cancelAll()
        old.connectionPool.evictAll()
        if(next!=null)changes.value++
    }
}


internal data class DirectoryEntry(val username: String, val fingerprint: String, val role:String? = null, val clearance:Int = 1,val badge:String="")
internal class RemovedAccount:IllegalStateException("Сетевой аккаунт удалён")
internal class DirectoryClient(private val origin: String = BuildConfig.DIRECTORY_ORIGIN) {
    private companion object {
        @Volatile var retryAt=0L
        const val quotaMessage="Исчерпан дневной лимит Cloudflare. Сброс в 03:00 по Москве."
    }
    val configured: Boolean get() = origin.isNotBlank()

    private fun normalize(name: String): String {
        require(name.matches(Regex("[a-zA-Z0-9_]{3,32}"))) { "Неверный никнейм" }
        return name.lowercase(Locale.ROOT)
    }

    internal fun request(path: String, body: JSONObject? = null, maxResponse: Int = 4096): Pair<Int, JSONObject> {
        check(android.os.SystemClock.elapsedRealtime()>=retryAt){quotaMessage}
        require(configured) { "Глобальный реестр ещё не подключён" }
        val url = URL(origin.trimEnd('/') + path)
        require(url.protocol == "https" && url.userInfo == null)
        val supabase = origin.trimEnd('/').endsWith("/functions/v1/scp-api")
        if (supabase) {
            require(BuildConfig.SUPABASE_ANON_KEY.isNotBlank()) { "Не настроен публичный ключ Supabase" }
            require(path == "/health" || path.startsWith("/v1/lookup?") || path == "/v1/claim" || path == "/v1/relay") {
                "Этот маршрут Supabase ещё не реализован"
            }
        }
        require(maxResponse in 1..262144)
        val route=DirectoryRoute.client
        val request=Request.Builder().url(url).header("Accept","application/json")
        if(supabase){
            request.header("Authorization","Bearer "+BuildConfig.SUPABASE_ANON_KEY)
            request.header("apikey",BuildConfig.SUPABASE_ANON_KEY)
        }
        if(body!=null)request.post(body.toString().toRequestBody("application/json".toMediaType()))
        val call=route.newCall(request.build())
        val op=if(body?.optString("action")=="staff")body.optString("data").substringBefore(":") else ""
        if(body==null || (body.optString("action")=="staff" && op in setOf("feeds","read","inspect","mybadge","badges")))
            call.timeout().timeout(if(op=="feeds" || op=="read")6L else 8L,TimeUnit.SECONDS)
        try {
            check(route===DirectoryRoute.client){"Сеть сменилась. Обновите данные."}
            call.execute().use { response->
            check(route===DirectoryRoute.client){"Сеть сменилась. Обновите данные."}
            val status=response.code
            val result = response.body?.byteStream()?.use {
                val buffer = ByteArray(maxResponse + 1)
                var n = 0
                while (n < buffer.size) {
                    val read = it.read(buffer, n, buffer.size - n)
                    if (read < 0) break
                    n += read
                }
                require(n <= maxResponse) { "Ответ реестра слишком большой" }
                if(n==0)JSONObject() else runCatching { JSONObject(String(buffer, 0, n, Charsets.UTF_8)) }.getOrElse { error("Некорректный ответ реестра (HTTP $status)") }
            } ?: JSONObject()
            if(status==503 && result.optString("error")=="daily_storage_limit"){
                val pause=(result.optLong("reset")-System.currentTimeMillis()).coerceIn(10000L,300000L)
                retryAt=android.os.SystemClock.elapsedRealtime()+pause
                error(quotaMessage)
            }
            return status to result
            }
        } catch (e: java.io.InterruptedIOException) {
            throw IllegalStateException(if(path=="/v1/claim")"Глобальный реестр не ответил. Проверьте интернет и повторите попытку с тем же никнеймом." else "Сервер не ответил вовремя. Проверьте подключение и обновите данные.", e)
        } catch (e: java.net.UnknownHostException) {
            throw IllegalStateException("Не удалось найти адрес глобального реестра. Проверьте интернет.", e)
        } catch(e:java.io.IOException){
            val reason=if(route!==DirectoryRoute.client)"Соединение изменилось. Обновите данные." else "Сервер недоступен в текущей сети. Повторите попытку позже."
            throw IllegalStateException(reason,e)
        }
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
        val role = body.optString("role").takeIf { it in setOf("sysadmin","admin","moderator","helper","user") }
        return DirectoryEntry(name, fingerprint, role,body.optInt("clearance",1).coerceIn(1,5),body.optString("badge").take(24))
    }

    fun lookup(username: String): DirectoryEntry? {
        val name = normalize(username)
        val (status, body) = request("/v1/lookup?username=" + URLEncoder.encode(name, "UTF-8"))
        if (status == 404 && body.optString("error") == "not_found") return null
        require(status == 200) { "Глобальный поиск недоступен (HTTP $status)" }
        return entry(body, name)
    }

    fun findPeople(uid:String,query:String):List<DirectoryEntry>{
        val prefix=normalize(query)
        val me=PeerIdentity(uid).fingerprint
        val matches=runCatching{
            val rows=personnel(uid,null,"find243:"+prefix).getJSONArray("items")
            List(rows.length()){i->
                val row=rows.getJSONObject(i)
                val name=normalize(row.getString("username"))
                require(name.startsWith(prefix))
                entry(row,name)
            }.filter{it.fingerprint!=me}
        }.getOrNull()
        if(matches!=null)return matches
        return listOfNotNull(lookup(prefix)?.takeUnless{it.fingerprint==me})
    }

    private class NameUnavailable : IllegalStateException("Имя недоступно")

    // A display name is not authority to replace an existing signing key.
    fun register(username: String, identity: PeerIdentity): DirectoryEntry {
        val preferred = normalize(username)
        val alias = "user_" + identity.fingerprint.take(16)
        for (name in listOf(preferred, alias).distinct()) {
            val entry = try {
                lookup(name) ?: claim(name, identity)
            } catch (_: NameUnavailable) {
                lookup(name) ?: continue
            }
            if (entry.fingerprint == identity.fingerprint) return entry
        }
        error("Не удалось связать сетевое имя с ключом устройства")
    }

    fun claim(username: String, identity: PeerIdentity): DirectoryEntry {
        val name = normalize(username)
        val (status, body) = request("/v1/claim", identity.directoryClaim(name))
        when (status) {
            409 -> {
                if(body.optString("error")=="key_already_registered" && body.has("username")){
                    lookup(body.getString("username"))?.takeIf{it.fingerprint==identity.fingerprint}?.let{return it}
                }
                throw NameUnavailable()
            }
            403 -> if(body.optString("error")=="removed") throw RemovedAccount() else if (body.optString("error") == "reserved_username") throw NameUnavailable()
                   else error("Сервер отклонил регистрацию (HTTP 403)")
        }
        require(status == 200 || status == 201) { "Не удалось подтвердить никнейм (HTTP $status)" }
        return entry(body, name).also { require(it.fingerprint == identity.fingerprint) }
    }
}

