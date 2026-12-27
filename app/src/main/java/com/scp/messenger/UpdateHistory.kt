package com.scp.messenger

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class UpdateNote(val code: Int, val version: String, val title: String, val changes: List<String>)

@Composable
internal fun UpdateHistoryDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    fun order(v:String)=v.split(".").take(6).let { parts -> (0..5).fold(0L){n,i->n*100+(parts.getOrNull(i)?.toLongOrNull()?:0L)} }
    val current = order(BuildConfig.VERSION_NAME)
    val prefs=remember(context){context.getSharedPreferences("scp_releases",android.content.Context.MODE_PRIVATE)}
    fun parse(array:JSONArray):List<UpdateNote> = (0 until array.length()).map { i ->
        val item=array.getJSONObject(i)
        val changes=item.getJSONArray("changes")
        UpdateNote(item.getInt("code"),item.getString("version"),item.getString("title"),
            (0 until changes.length()).map{changes.getString(it)})
    }
    fun latest(list:List<UpdateNote>)=list.filterNot{it.code==241 || it.version.endsWith("-fix")}.sortedByDescending{order(it.version)}.distinctBy{it.version}
    val local=remember(context){
        val bundled=runCatching{context.assets.open("update_history.json").bufferedReader().use{parse(JSONArray(it.readText()))}}.getOrDefault(emptyList())
        val cached=runCatching{parse(JSONArray(prefs.getString("latest","[]")?:"[]"))}.getOrDefault(emptyList())
        latest(bundled+cached)
    }
    var notes by remember{mutableStateOf(local)}
    var source by remember{mutableStateOf("Проверяем обновления…")}
    LaunchedEffect(context){
        val fetched=withContext(Dispatchers.IO){
            runCatching{
                val (status,response)=DirectoryClient().request("/v1/updates",null,262144)
                check(status==200)
                val items=response.getJSONArray("items")
                val fresh=parse(items)
                check(fresh.isNotEmpty())
                if(fresh.maxOf{order(it.version)}>=(local.maxOfOrNull{order(it.version)}?:0L))prefs.edit().putString("latest",items.toString()).apply()
                fresh
            }.getOrNull()
        }
        if(fetched!=null)notes=latest(local+fetched)
        source=if(fetched==null)"Сохранённые записи · сервер недоступен" else "Все записи"
    }
    val language=UiLanguage.current
    val archive=remember(language){ArchiveTranslation(language)}
    DisposableEffect(archive){onDispose{archive.close()}}
    AlertDialog(
        modifier=Modifier.fillMaxWidth().widthIn(max=480.dp),
        onDismissRequest = onClose,
        containerColor = Color(0xFF111111),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tr("ИСТОРИЯ ОБНОВЛЕНИЙ"), fontFamily = FontFamily.Monospace, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(tr(source)+if(source=="Все записи")" · "+notes.size else "", color = Color(0xFFB0B0B0), fontFamily = FontFamily.Monospace, fontSize = 10.sp)
            }
        },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(notes,key={it.version}) { note ->
                    Column(Modifier.fillMaxWidth().background(Color.Black, RoundedCornerShape(8.dp))
                        .border(1.dp, Color(0xFF444444), RoundedCornerShape(8.dp)).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(note.version, color = Color.White, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, fontSize = 19.sp)
                        if(order(note.version)>current)Text(tr("НОВЕЕ УСТАНОВЛЕННОЙ"),fontSize=10.sp,color=Color.LightGray)
                        if (order(note.version) == current) Text(tr("УСТАНОВЛЕНО"), color = Color(0xFFB0B0B0), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                        val lines=listOf(note.title)+note.changes
                        val translated=archive.render(lines)
                        Text(translated.first(), fontWeight = FontWeight.SemiBold, color = Color.White, fontSize = 14.sp)
                        HorizontalDivider(color = Color(0xFF444444))
                        translated.drop(1).forEach { change ->
                            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text("•", color = Color.White, fontSize = 13.sp)
                                Text(change, modifier = Modifier.weight(1f), color = Color(0xFFD8D8D8), fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick={
            runCatching{
                context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://github.com/morozov-romchik-cyber/scp-messenger/actions/workflows/android-apk.yml?query=branch%3Aandroid-p2p-prototype+is%3Asuccess")))
            }.onFailure{android.widget.Toast.makeText(context,tr("Нет браузера"),0).show()}
        }){Text(tr("Сборки на GitHub"))} },
        confirmButton = { TextButton(onClick = onClose) { Text(tr("ЗАКРЫТЬ"), color = Color.White) } }
    )
}


// One translator per open history dialog. Only public release notes are translated.
private class ArchiveTranslation(private val language:String) {
    private var translator:com.google.mlkit.nl.translate.Translator?=null
    private var ready by mutableStateOf(false)
    private var downloading by mutableStateOf(false)
    private var failed by mutableStateOf(false)
    private var closed=false
    private val results=mutableStateMapOf<String,String>()
    private val pending=mutableSetOf<String>()
    private val errors=mutableStateMapOf<String,Boolean>()

    fun close(){
        closed=true
        translator?.close()
    }
    private fun download(){
        downloading=true
        failed=false
        runCatching {
            val client=translator?:com.google.mlkit.nl.translate.Translation.getClient(
                com.google.mlkit.nl.translate.TranslatorOptions.Builder()
                    .setSourceLanguage("ru").setTargetLanguage(language).build()
            ).also{translator=it}
            client.downloadModelIfNeeded().addOnCompleteListener{ task->
                if(!closed){
                    downloading=false
                    ready=task.isSuccessful
                    failed=!ready
                }
            }
        }.onFailure{downloading=false;failed=true}
    }
    private fun translate(lines:List<String>){
        val client=translator?:return
        lines.forEach{ line->
            if(results.containsKey(line)||!pending.add(line))return@forEach
            errors.remove(line)
            client.translate(line).addOnCompleteListener{ task->
                pending.remove(line)
                if(!closed){
                    if(task.isSuccessful)results[line]=task.result else errors[line]=true
                }
            }
        }
    }
    @Composable fun render(lines:List<String>):List<String>{
        if(language=="ru")return lines
        val missing=lines.filter{it==tr(it) && it.any{c->c in 'А'..'я'||c=='ё'||c=='Ё'}}
        if(missing.isEmpty())return lines.map(::tr)
        var original by remember(lines){mutableStateOf(false)}
        if(ready)LaunchedEffect(lines){translate(missing)}
        val done=missing.all{results.containsKey(it)}
        when{
            done->Text(tr("Машинный перевод"),fontSize=11.sp)
            downloading->Text(tr("Перевод…"))
            !ready->TextButton(onClick={download()}){
                Text(tr(if(failed)"Повторить перевод" else "Перевести архив · загрузить языковые пакеты"))
            }
            missing.any{errors[it]==true}->TextButton(onClick={translate(missing)}){Text(tr("Повторить перевод"))}
            else->Text(tr("Перевод…"))
        }
        TextButton(onClick={original=!original}){Text(tr(if(original)"Скрыть" else "Оригинал"))}
        if(original)return lines
        return if(done)lines.map{results[it]?:tr(it)} else listOf("")
    }
}
