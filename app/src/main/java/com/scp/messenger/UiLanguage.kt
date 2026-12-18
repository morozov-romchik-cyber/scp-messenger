package com.scp.messenger
import android.content.Context
import androidx.compose.runtime.*
import org.json.JSONObject

internal object UiLanguage {
    val choices = linkedMapOf("ru" to "Русский","en" to "English","zh" to "简体中文","de" to "Deutsch","fr" to "Français","es" to "Español")
    private var table by mutableStateOf<Map<String,String>>(emptyMap())
    var current by mutableStateOf("ru")
        private set
    fun select(context: Context, code: String) {
        require(code in choices)
        val next=if(code=="ru") emptyMap() else runCatching {
            val obj=JSONObject(context.assets.open("lang/"+code+".json").bufferedReader(Charsets.UTF_8).use{it.readText()})
            obj.keys().asSequence().associateWith{obj.getString(it)}
        }.getOrDefault(emptyMap())
        table=next
        current=code
        context.getSharedPreferences("scp_appearance",Context.MODE_PRIVATE).edit().putString("language",code).apply()
    }
    fun load(context: Context) { select(context,context.getSharedPreferences("scp_appearance",Context.MODE_PRIVATE).getString("language","ru")?.takeIf{it in choices}?:"ru") }
    fun text(value: String): String = table[value] ?: value
}
internal fun tr(value: String): String = UiLanguage.text(value)
