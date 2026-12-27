package com.scp.messenger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import org.json.JSONArray

internal const val general242="Общая"
internal data class Rules242(
    val version:Long=0,
    val topics:List<String> = listOf(general242),
    val jobs:Map<String,String> = emptyMap(),
    val muted:Set<String> = emptySet(),
    val noFiles:Set<String> = emptySet(),
    val links:Boolean=false,
    val words:String="",
    val log:List<String> = emptyList(),
    val waiting:List<String> = emptyList()
){
    fun json()=JSONObject().put("v",version).put("topics",JSONArray(topics)).put("jobs",JSONObject(jobs))
        .put("muted",JSONArray(muted)).put("noFiles",JSONArray(noFiles)).put("links",links)
        .put("words",words).put("log",JSONArray(log)).put("waiting",JSONArray(waiting))
    fun event(label:String)=copy(log=(listOf(android.text.format.DateFormat.format("dd.MM HH:mm",System.currentTimeMillis()).toString()+" · "+label)+log).take(30))
    companion object{
        fun parse(j:JSONObject?):Rules242{
            if(j==null)return Rules242()
            fun list(key:String):List<String>{
                val a=j.optJSONArray(key)?:return emptyList()
                return List(a.length()){a.getString(it)}
            }
            val jobs=j.optJSONObject("jobs")?:JSONObject()
            return Rules242(j.getLong("v"),list("topics"),jobs.keys().asSequence().associateWith{jobs.getString(it)},
                list("muted").toSet(),list("noFiles").toSet(),j.optBoolean("links"),j.optString("words"),list("log"),list("waiting"))
        }
    }
}
internal fun Room.job242(id:String)=if(id==owner)"Владелец" else rules.jobs[id].orEmpty()
internal fun Room.denied242(id:String,text:String,file:Boolean):String?{
    if(id !in members)return "Вы не участник группы"
    if(owner.isEmpty() || id==owner)return null
    if(file)return if(id in rules.noFiles)"Отправка файлов запрещена" else null
    if(id in rules.muted)return "Отправка сообщений запрещена"
    if(isArt(text))return null
    if(rules.links && Regex("""(?i)(https?://|www[.]|t[.]me/)""").containsMatchIn(text))return "Бот «Ссылки» заблокировал сообщение"
    if(rules.words.split(',').map{it.trim()}.any{it.isNotBlank() && text.contains(it,true)})return "Бот «Фильтр» заблокировал сообщение"
    return null
}

@Composable internal fun GroupPanel242(g:Room,me:String,busy:Boolean,member:(String)->String,save:(Room,String)->Unit){
    val ctx=LocalContext.current
    val r=g.rules
    if(g.owner.isBlank()){Text(tr("Прежний формат. Для управления составом создайте новую группу."));return}
    val admin=g.owner==me
    var page by remember(g.id){mutableStateOf("")}
    Row(Modifier.horizontalScroll(rememberScrollState())){
        for(t in listOf("Темы","Журнал","Боты") + if(admin)listOf("Заявки","Права") else emptyList()){
            FilterChip(page==t,{page=if(page==t)"" else t},{Text(if(t=="Заявки")"$t · ${r.waiting.size}" else t)})
        }
    }
    when(page){
        "Темы"->{
            Text(r.topics.joinToString(" · "))
            if(admin){
                var name by remember{mutableStateOf("")}
                OutlinedTextField(name,{name=it.filterNot{c->c.isISOControl()}.take(32)},label={Text(tr("Новая тема"))},singleLine=true)
                TextButton(enabled=!busy && name.isNotBlank() && name.trim() !in r.topics && r.topics.size<16,onClick={
                    save(g.copy(rules=r.copy(topics=r.topics+name.trim())),"Новая тема · "+name.trim());name=""
                }){Text(tr("Добавить тему"))}
            }
        }
        "Журнал"->r.log.forEach{Text(it,fontSize=13.sp)}
        "Заявки"->if(admin){
            Text(tr("Отправьте код контакту. Для обмена сообщениями всем участникам нужно добавить друг друга в контакты."))
            TextButton(onClick={copyMessage(ctx,"SCP2:"+g.owner+":"+g.id)}){Text(tr("Скопировать код группы"))}
            if(r.waiting.isEmpty())Text(tr("Нет заявок"))
            if(g.members.size>=16)Text(tr("В группе уже 16 участников"))
            for(id in r.waiting){
                Text(member(id))
                Row{
                    for(yes in listOf(true,false))TextButton(enabled=!busy && (!yes || g.members.size<16),onClick={
                        save(g.copy(members=if(yes)(g.members+id).sorted() else g.members,rules=r.copy(waiting=r.waiting-id)),
                            (if(yes)"Принят " else "Заявка отклонена · ")+id.take(10))
                    }){Text(if(yes)"Принять" else "Отклонить")}
                }
            }
        }
        "Права"->if(admin){
            var selected by remember(g.id){mutableStateOf(g.members.first{it!=me})}
            Row(Modifier.horizontalScroll(rememberScrollState())){
                g.members.filter{it!=me}.forEach{id->FilterChip(selected==id,{selected=id},{Text(member(id))})}
            }
            val id=selected
            var role by remember(id,r.version){mutableStateOf(r.jobs[id].orEmpty())}
            var chat by remember(id,r.version){mutableStateOf(id !in r.muted)}
            var files by remember(id,r.version){mutableStateOf(id !in r.noFiles)}
            OutlinedTextField(role,{role=it.filterNot{c->c.isISOControl()}.take(24)},singleLine=true,label={Text(tr("Должность в группе"))})
            Row(verticalAlignment=Alignment.CenterVertically){Checkbox(chat,{chat=it});Text(tr("Текст и стикеры"))}
            Row(verticalAlignment=Alignment.CenterVertically){Checkbox(files,{files=it});Text(tr("Вложения"))}
            Button(enabled=!busy && !role.trim().equals("Владелец",true),onClick={
                save(g.copy(rules=r.copy(jobs=r.jobs+(id to role.trim()),muted=if(chat)r.muted-id else r.muted+id,
                    noFiles=if(files)r.noFiles-id else r.noFiles+id)),"Права "+id.take(10)+" · "+role.trim()+" · текст "+(if(chat)"да" else "нет")+" · файлы "+(if(files)"да" else "нет"))
            }){Text(tr("Сохранить права"))}
        }
        "Боты"->{
            var links by remember(r.version){mutableStateOf(r.links)}
            var words by remember(r.version){mutableStateOf(r.words)}
            Text(tr("Встроенные боты проверяют текст участников на устройстве. Владелец освобождён от фильтров."))
            Row(verticalAlignment=Alignment.CenterVertically){Checkbox(links,{links=it},enabled=admin);Text(tr("Ссылки · HTTP, www, t.me"))}
            OutlinedTextField(words,{words=it.take(180)},enabled=admin,label={Text(tr("Фильтр · фразы через запятую"))})
            if(admin)Button(enabled=!busy,onClick={save(g.copy(rules=r.copy(links=links,words=words.trim())),"Боты · ссылки "+(if(links)"вкл" else "выкл")+" · фильтр "+(if(words.isBlank())"выкл" else "вкл"))}){Text(tr("Применить"))}
        }
    }
}
