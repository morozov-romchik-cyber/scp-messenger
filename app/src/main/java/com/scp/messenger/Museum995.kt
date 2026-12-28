package com.scp.messenger
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable internal fun Museum995(uid:String){
    val scope=rememberCoroutineScope()
    var data by remember(uid){mutableStateOf<JSONObject?>(null)}
    var error by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var proposal by remember{mutableStateOf<Pair<String,String>?>(null)}
    var tag by remember{mutableStateOf("")}
    fun fetch(cmd:String=""){
        if(busy)return
        busy=true
        scope.launch{
            try{
                error=false
                data=withContext(Dispatchers.IO){
                    if(cmd.isNotEmpty())personnel(uid,null,"ledger:"+cmd+":"+java.util.UUID.randomUUID().toString().replace("-",""))
                    personnel(uid,null,"ledger:museum").also{require(it.has("mine"))}
                }
            }catch(e:Exception){error=true}
            finally{busy=false}
        }
    }
    LaunchedEffect(uid){fetch()}
    proposal?.let{(cmd,label)->
        AlertDialog(onDismissRequest={proposal=null},title={Text(label)},confirmButton={
            Button(onClick={proposal=null;fetch(cmd)}){Text(tr("Подтвердить"))}
        },dismissButton={TextButton(onClick={proposal=null}){Text(tr("Отмена"))}})
    }
    if(busy)LinearProgressIndicator()
    if(error)Text(tr("Проверьте связь и обновление сервера. Обновите список."),color=Color(0xffffb783))
    TextButton(enabled=!busy,onClick={fetch()}){Text(tr("Обновить"))}
    val d=data?:return
    Text(tr("Репутация за смены")+" · "+d.optInt("reputation")+"  /  "+d.optLong("credits")+" SC")
    Text(tr("Клан")+" · "+d.optString("clan").ifBlank{"—"}+"  ("+d.optInt("members")+")")
    OutlinedTextField(tag,{tag=it.uppercase().filter{c->c in 'A'..'Z'||c in '0'..'9'||c=='_'}.take(16)},label={Text(tr("Общий тег клана")+" · A–Z 0–9 _")},singleLine=true)
    Row{
        TextButton(enabled=!busy&&tag.length>=3,onClick={proposal="squad:$tag" to (tr("Вступить")+" · "+tag)}){Text(tr("Вступить"))}
        if(d.optString("clan").isNotBlank())TextButton(enabled=!busy,onClick={fetch("squad:0")}){Text(tr("Выйти из клана"))}
    }
    Text(tr("Зачёт недели")+" · "+d.optInt("completed")+" / 3")
    val week=d.getJSONArray("week")
    repeat(week.length()){i->
        val r=week.getJSONObject(i)
        Text((i+1).toString()+". "+tr(divisions.getOrElse(r.optInt("unit")){"—"})+" · "+r.optInt("n"))
    }
    if(d.optBoolean("weekly"))Button(enabled=!busy,onClick={fetch("relic:week")}){Text(tr("Получить предмет"))}
    if(d.optBoolean("monthly"))Button(enabled=!busy,onClick={fetch("relic:month")}){Text("✦ Premium · "+tr("Получить предмет"))}
    var rarity110 by remember(uid){mutableIntStateOf(0)}
    Row{
        for(r in 0..3)TextButton(onClick={rarity110=r}){
            Text((if(rarity110==r)"✓ " else "")+if(r==0)tr("Все") else "✦".repeat(r))
        }
    }
    for(section in listOf("mine","market")){
        val mine=section=="mine"
        val rows=d.getJSONArray(section)
        Text(tr(if(mine)"Коллекция" else "Торговая площадка")+" · "+rows.length(),style=MaterialTheme.typography.titleMedium)
        repeat(rows.length()){i->
            val row=rows.getJSONObject(i)
            val id=row.getLong("id")
            val rev=row.getLong("revision")
            val price=row.optInt("price")
            val rank=row.getInt("rarity").coerceIn(1,3)
            if(rarity110!=0 && rank!=rarity110)return@repeat
            key(id,rev){
                var value by remember{mutableStateOf("")}
                val action=tr(if(!mine)"Купить" else if(price==0)"Продать" else "Снять с продажи")
                Text("SCP #$id   "+"✦".repeat(rank)+(if(price>0)"  ·  $price SC" else ""),color=listOf(Color.White,Color.Cyan,Color(0xffffd477))[rank-1])
                if(mine && price==0)OutlinedTextField(value,{value=it.filter{c->c in '0'..'9'}.trimStart('0').take(6)},singleLine=true,label={Text("SC")})
                val amount=if(!mine)price else if(price>0)0 else value.toIntOrNull()
                TextButton(enabled=!busy&&amount!=null,onClick={
                    proposal=(if(mine)"list995:$id:$amount:$rev" else "buy995:$id:$amount:$rev") to "$action · SCP #$id · $amount SC"
                }){Text(action)}
            }
        }
    }
}
