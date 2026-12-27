package com.scp.messenger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import org.json.JSONObject
import java.util.UUID

internal fun ref245()=UUID.randomUUID().toString().replace("-","")
internal fun handle245(s:String)=s.trim().removePrefix("@").lowercase(java.util.Locale.ROOT).take(33)
internal fun valid245(s:String)=s.matches(Regex("[a-z0-9_]{3,32}"))
internal fun date245(ms:Long)=if(ms<=0)"Ранее" else java.text.DateFormat.getDateTimeInstance(3,3).format(java.util.Date(ms))
internal val relics245=listOf("◈ Кристалл","✦ Звезда O5","⬡ Капсула")

@Composable internal fun Operation245(uid:String,key:String,command:String,label:String,enabled:Boolean,done:()->Unit){
    val p=access(LocalContext.current,uid)
    val storage="pending245-$key"
    var saved by remember(uid,key){mutableStateOf(p.getString(storage,null))}
    var status by remember(uid,key){mutableStateOf("")}
    var confirm by remember(uid,key){mutableStateOf(false)}
    var running by remember(uid,key){mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val retry=saved!=null
    if(retry)Text("Проверьте предыдущую операцию · "+saved.orEmpty().substringAfter("|"),fontSize=13.sp)
    Button(enabled=!running && (enabled||retry),onClick={confirm=true}){
        Text(if(running)"Проверяем…" else if(retry)"Повторить с тем же номером" else label)
    }
    if(status.isNotBlank())Text(status,color=Color(0xff9edbff))
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text(tr("Подтверждение"))},
        text={Text(saved?.substringAfter("|")?:label)},dismissButton={TextButton(onClick={confirm=false}){Text(tr("Отмена"))}},
        confirmButton={TextButton(enabled=!running && (enabled||retry),onClick={
            confirm=false
            running=true
            val order=saved?:("ledger:"+command+":"+ref245()+"|"+label)
            saved=order
            scope.launch{
                try{
                    val r=withContext(Dispatchers.IO){
                        check(p.edit().putString(storage,order).commit())
                        personnel(uid,null,order.substringBefore("|"))
                    }
                    check(r.optBoolean("ok"))
                    if(r.has("credits"))RelaySession.current()?.takeIf{it.uid==uid}?.rewards260(r)
                    else if(key=="batch"){
                        val latest=withContext(Dispatchers.IO){runCatching{personnel(uid,null,"foundation")}.getOrNull()}
                        if(latest!=null)RelaySession.current()?.takeIf{it.uid==uid}?.rewards260(latest)
                    }
                    status=if(r.optBoolean("repeat"))"Уже выполнено. Повторного списания нет." else "Операция выполнена"
                    p.edit().remove(storage).apply();saved=null
                    done()
                }catch(e:CancellationException){throw e}
                catch(e:Exception){
                    status=e.message.orEmpty()
                    if(e is CreditRejected245){p.edit().remove(storage).apply();saved=null}
                }finally{running=false}
            }
        }){Text(tr("Подтвердить"))}})
    if(retry && !running)TextButton(onClick={saved=null;p.edit().remove(storage).apply();status="Перед новой операцией проверьте историю."}){Text(tr("Закрыть повтор без отмены операции"))}
}
internal class CreditRejected245(reason:String):IllegalStateException(reason)

@Composable internal fun Pages245(uid:String,query:String,tick:Int,render:@Composable (JSONObject)->Unit){
    var page by remember(uid,query,tick){mutableIntStateOf(0)}
    var rows by remember(uid,query,tick,page){mutableStateOf<List<JSONObject>?>(null)}
    var error by remember(uid,query,tick,page){mutableStateOf("")}
    LaunchedEffect(uid,query,tick,page){
        try{
            val a=withContext(Dispatchers.IO){personnel(uid,null,"ledger:$query:"+page*25).getJSONArray("items")}
            rows=List(a.length()){a.getJSONObject(it)}
        }catch(e:CancellationException){throw e}catch(e:Exception){error=e.message.orEmpty()}
    }
    if(error.isNotBlank())Text(error)
    else if(rows==null)LinearProgressIndicator()
    else if(rows.isNullOrEmpty())Text(tr("Пока нет записей"))
    rows?.forEach{render(it)}
    Row{
        if(page>0)TextButton(onClick={page--}){Text(tr("Назад"))}
        if(rows?.size==25)TextButton(onClick={page++}){Text(tr("Дальше"))}
    }
}

@Composable internal fun Wallet245(uid:String,r:JSONObject?,refresh:()->Unit){
    val ctx=LocalContext.current
    val config=r?.optJSONObject("config")
    if(r==null || config==null){Text(tr("Обновите данные Фонда. Для кошелька нужен сервер 0.2.4.5 или новее."));return}
    val root=r.optBoolean("root")
    var tab by remember{mutableIntStateOf(0)}
    var tick by remember{mutableIntStateOf(0)}
    val done:()->Unit={tick++;refresh()}
    Row(Modifier.horizontalScroll(rememberScrollState())){
        (listOf("История","Перевод","Промокод","Подарки")+if(root)listOf("Создать код")else emptyList()).forEachIndexed{i,t->
            FilterChip(tab==i,{tab=i},{Text(t)})
        }
    }
    var name by remember{mutableStateOf("")}
    var amount by remember(tab){mutableStateOf("")}
    val ok=(amount.toIntOrNull()?:0) in 1..999999
    if(tab==1 || tab==3)OutlinedTextField(name,{name=handle245(it)},singleLine=true,label={Text(tr("@получатель"))})
    if(tab==1 || tab==4)OutlinedTextField(amount,{amount=it.filter{c->c in '0'..'9'}.trimStart('0').take(6)},singleLine=true,label={Text(tr("Сумма в SC"))})
    when(tab){
        0->Pages245(uid,"history",tick){row->
            val n=row.optLong("amount")
            val parcel=receipt991(row)
            if(parcel!=null)ParcelCard991(parcel)
            else Row(Modifier.fillMaxWidth().background(Color(0xff171c24),RoundedCornerShape(12.dp)).padding(12.dp)){
                Column(Modifier.weight(1f)){Text(row.optString("label"));Text(date245(row.optLong("stamp")),fontSize=12.sp,color=Color.LightGray)}
                Text((if(n>0)"+" else "")+"$n SC",color=if(n>0)Color(0xff91ebc0)else Color(0xffffb89c),fontWeight=FontWeight.Bold)
            }
        }
        1->Operation245(uid,"send","transfer:$name:$amount","Перевести $amount SC пользователю @$name",ok && valid245(name) && name!=r.optString("address") && config.optInt("transfers")==1,done)
        2->{
            var code by remember{mutableStateOf("")}
            OutlinedTextField(code,{code=it.trim().uppercase(java.util.Locale.ROOT).take(32)},label={Text(tr("Одноразовый код"))},singleLine=true)
            Operation245(uid,"redeem","redeem:$code","Активировать промокод",code.matches(Regex("[A-Z0-9]{12,32}")) && config.optInt("codes")==1){code="";done()}
        }
        3->{
            var design by remember{mutableIntStateOf(1)}
            val price=config.optInt("giftPrice")
            relics245.forEachIndexed{i,t->FilterChip(design==i+1,{design=i+1},{Text(t)})}
            Operation245(uid,"gift","gift:$name:$price:$design","Подарить «"+relics245[design-1]+"» @$name за $price SC",valid245(name) && config.optInt("shop")==1 && config.optInt("gifts")==1,done)
            Text(tr("Моя коллекция"),fontWeight=FontWeight.Bold)
            Pages245(uid,"collection",tick){row->
                receipt991(row)?.let{ParcelCard991(it)}
            }
        }
        4->{
            var code by remember{mutableStateOf(ref245().take(16).uppercase())}
            Text(code)
            TextButton(onClick={copyMessage(ctx,code)}){Text(tr("Скопировать код"))}
            TextButton(onClick={code=ref245().take(16).uppercase()}){Text(tr("Новый номер"))}
            Operation245(uid,"issue","issue:$code:$amount","Создать $code на $amount SC",ok && config.optInt("codes")==1,done)
        }
    }
}
