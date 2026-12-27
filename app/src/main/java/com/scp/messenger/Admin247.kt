package com.scp.messenger

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import org.json.JSONObject

private val options247=linkedMapOf(
    "shop" to "Продажи в магазине","transfers" to "Переводы SC","gifts" to "Подарки",
    "premium" to "Продажа Premium","codes" to "Промокоды","channels" to "Создание каналов",
    "posting" to "Новые публикации","draws" to "Создание розыгрышей"
)
internal fun setting247(data:String):String{
    val k=data.substringBefore(":")
    val v=data.substringAfter(":")
    val name=options247[k]?:if(k=="giftPrice")"Цена подарка" else "Цена Premium"
    return name+" · "+if(k.endsWith("Price"))"$v SC" else if(v=="1")"вкл." else "выкл."
}

@Composable internal fun Log247(uid:String,name:String?=null){
    var stack by remember(name){mutableStateOf(listOf(0L))}
    var tick by remember{mutableIntStateOf(0)}
    var error by remember{mutableStateOf("")}
    var items by remember(stack,tick,name){mutableStateOf<List<JSONObject>?>(null)}
    LaunchedEffect(stack,tick,name){
        error=""
        val query=if(name==null)"audit:all" else "penalties:$name"
        try{
            val list=withContext(Dispatchers.IO){personnel(uid,null,"ledger:$query:"+stack.last()).getJSONArray("items")}
            items=List(list.length()){list.getJSONObject(it)}
        }catch(e:CancellationException){throw e}catch(e:Exception){error=e.message.orEmpty()}
    }
    Row(verticalAlignment=Alignment.CenterVertically){
        Text("Страница "+stack.size,Modifier.weight(1f))
        TextButton(onClick={stack=listOf(0L);tick++}){Text(tr("Обновить"))}
    }
    if(error.isNotBlank())Text(error)
    else if(items==null)LinearProgressIndicator()
    else if(items.isNullOrEmpty())Text(tr("Нет записей"))
    items?.forEach{row->
        OutlinedCard(Modifier.fillMaxWidth()){
            Column(Modifier.padding(12.dp)){
                Text(date245(row.getLong("stamp")),fontSize=12.sp)
                Text(auditLabel(row.getString("change")),fontWeight=FontWeight.Bold)
                Text("@"+row.optString("actor","удалён")+" → @"+row.optString("target","удалён"),fontSize=13.sp)
            }
        }
    }
    Row{
        if(stack.size>1)TextButton(onClick={stack=stack.dropLast(1)}){Text(tr("Новее"))}
        if(items?.size==25)TextButton(onClick={stack=stack+items!!.last().getLong("pos")}){Text(tr("Старее"))}
    }
}

@Composable internal fun Control247(uid:String,stats:Boolean,revision:Int=0){
    var tick by remember{mutableIntStateOf(0)}
    var data by remember{mutableStateOf<JSONObject?>(null)}
    var error by remember{mutableStateOf("")}
    LaunchedEffect(uid,tick,revision){
        error=""
        try{data=withContext(Dispatchers.IO){personnel(uid,null,"ledger:activity")}}
        catch(e:CancellationException){throw e}catch(e:Exception){error=e.message.orEmpty()}
    }
    if(error.isNotBlank())Text(error)
    val d=data?:return
    if(stats){
        Text(tr("Доставленные пакеты · 7 дней, UTC"),fontWeight=FontWeight.Bold)
        val a=d.getJSONArray("items")
        val first=d.getLong("first")
        val days=LongArray(7)
        for(i in 0 until a.length()){
            val row=a.getJSONObject(i)
            val index=(row.getLong("day")-first).toInt()
            if(index in 0..6)days[index]=row.getLong("n")
        }
        val peak=days.maxOrNull()?.coerceAtLeast(1L)?:1L
        val fmt=java.text.SimpleDateFormat("dd.MM",java.util.Locale.ROOT).apply{timeZone=java.util.TimeZone.getTimeZone("UTC")}
        days.forEachIndexed{i,n->
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                Text(fmt.format(java.util.Date((first+i)*86400000L)))
                LinearProgressIndicator(progress={n.toFloat()/peak},modifier=Modifier.weight(1f))
                Text(n.toString())
            }
        }
        return
    }
    val cfg=d.getJSONObject("config")
    Text(tr("Массовое начисление SC"),fontWeight=FontWeight.Bold)
    val address=RelaySession.current()?.takeIf{it.uid==uid}?.address992?.collectAsState()?.value.orEmpty()
    if(address.isNotEmpty())Text("Ваш сетевой адрес · @$address")
    var input by remember{mutableStateOf("")}
    var amount by remember{mutableStateOf("")}
    OutlinedTextField(input,{input=it.take(700)},label={Text(tr("До 20 ников через запятую"))})
    OutlinedTextField(amount,{amount=it.filter{c->c in '0'..'9'}.trimStart('0').take(6)},label={Text(tr("SC каждому"))},singleLine=true)
    val names=input.split(",").map{handle245(it)}
    if(address.isNotEmpty() && address !in names)TextButton(onClick={
        input=listOf(input.trim().trimEnd(','),address).filter{it.isNotBlank()}.joinToString(",")
    }){Text(tr("Добавить себя"))}
    if(address.isNotEmpty() && input.isNotBlank())Text(if(address in names)"Вы есть в списке получателей" else "Вас нет в списке получателей")
    val valid=names.size in 1..20 && names.distinct().size==names.size && names.all{valid245(it)} &&
        input.split(",").all{it.trim().removePrefix("@").length<=32} && amount.isNotEmpty()
    val total=(amount.toLongOrNull()?:0L)*names.size
    Operation245(uid,"batch","batch:"+names.joinToString(",")+":"+amount,
        "Начислить $total SC · по $amount SC для "+names.joinToString(", "),valid){input="";amount=""}
    HorizontalDivider()
    Text(tr("Магазин · цены в SC"),fontWeight=FontWeight.Bold)
    for((k,label) in listOf("giftPrice" to "Коллекционный подарок","premiumPrice" to "Premium · 30 дней")){
        key(k){
            var value by remember(cfg){mutableStateOf(cfg.getInt(k).toString())}
            OutlinedTextField(value,{value=it.filter{c->c in '0'..'9'}.trimStart('0').take(4)},label={Text(label)},singleLine=true)
            Operation245(uid,k,"setting:$k:$value","Установить $value SC · $label",value.isNotEmpty() && value!=cfg.getInt(k).toString()){tick++}
        }
    }
    HorizontalDivider()
    Text(tr("Функции приложения"),fontWeight=FontWeight.Bold)
    Text(tr("Отключение продаж не отменяет действующие подписки и уже купленные предметы."),fontSize=13.sp)
    options247.forEach{(k,label)->
        key(k){
            val on=cfg.optInt(k)==1
            Operation245(uid,k,"setting:$k:"+if(on)"0" else "1",(if(on)"Отключить" else "Включить")+" · "+label,true){tick++}
        }
    }
}
