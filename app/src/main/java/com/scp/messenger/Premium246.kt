package com.scp.messenger

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import kotlinx.coroutines.*

internal val reactions246=listOf("🛸","🧬","🦋","🪐","⚡","💎")
internal fun active246(p:android.content.SharedPreferences)=p.getLong("premiumEnd",0)>System.currentTimeMillis()

@Composable internal fun Frame246(size:Int,content:@Composable ()->Unit){
    val light=if(LocalEffects.current){
        val motion=rememberInfiniteTransition(label="premium")
        motion.animateFloat(.2f,1f,infiniteRepeatable(tween(1100),RepeatMode.Reverse),label="shine").value
    }else 1f
    Box(Modifier.size(size.dp)){
        content()
        Box(Modifier.matchParentSize().border(2.dp,androidx.compose.ui.graphics.lerp(Color(0xff978bff),Color(0xffffd477),light),CircleShape))
    }
}
@Composable internal fun Premium246(uid:String,r:JSONObject?,refresh:()->Unit){
    val cfg=r?.optJSONObject("config")
    if(r==null||cfg==null){Text("Для Premium обновите данные Фонда и сервер.");return}
    val address=r.optString("address")
    val price=cfg.optInt("premiumPrice")
    val end=r.optLong("premiumEnd")
    val open=cfg.optInt("shop")==1 && cfg.optInt("premium")==1
    Text("✦  SCP PREMIUM",color=Color(0xffffd477),fontSize=22.sp)
    Text(if(end>System.currentTimeMillis())"Активна до "+date245(end) else "Подписка не активна")
    Benefits994()
    if(end>System.currentTimeMillis()){
        if(r.has("premiumMark"))Emblem994(uid,r.optInt("premiumMark"),refresh)
        else Text("Для выбора значка обновите сервер Фонда.")
    }

    Text("30 дней · $price SC. Без автопродления. Новый срок добавляется к оставшимся дням.")
    if(!open)Text("Продажи временно закрыты")
    Operation245(uid,"plus","premium:$address:$price","Добавить 30 дней за $price SC",open && valid245(address),refresh)
    HorizontalDivider()
    var name by remember(uid){mutableStateOf("")}
    Text("🎁  Premium в подарок",fontSize=19.sp)
    Text(if(r.has("premiumMark"))"Подписка активируется сразу. Получателю придёт карточка в SCP-Helper." else "Подписка активируется сразу. Карточки подарков требуют обновления сервера.")
    OutlinedTextField(name,{name=handle245(it)},label={Text("@получатель Premium")},singleLine=true)
    Operation245(uid,"plusgift","premium:$name:$price","Подарить @$name 30 дней за $price SC",open && valid245(name) && name!=address,refresh)
}
@Composable internal fun Grant246(uid:String,name:String){
    var days by remember(name){mutableStateOf("30")}
    OutlinedTextField(days,{days=it.filter{c->c in '0'..'9'}.trimStart('0').take(3)},label={Text("Дней Premium · 1–365")},singleLine=true)
    Operation245(uid,"grant-$name","grant:$name:$days","Выдать @$name Premium на $days дн.",(days.toIntOrNull()?:0) in 1..365){}
}

private val marks994=listOf("✔","💎","👑","🛸","🪐","⚡","🦋")
@Composable internal fun PremiumBadge994(end:Long,mark:Int){
    var visible by remember(end){mutableStateOf(end>System.currentTimeMillis())}
    LaunchedEffect(end){
        if(visible){delay((end-System.currentTimeMillis()).coerceAtLeast(0L));visible=false}
    }
    if(visible)Text((marks994.getOrNull(mark)?:marks994.first())+" PREMIUM",color=Color(0xffffd477),fontSize=12.sp)
}

@Composable private fun Benefits994(){
    Column(Modifier.fillMaxWidth().background(Color(0xff211d30),androidx.compose.foundation.shape.RoundedCornerShape(18.dp)).padding(16.dp),
        verticalArrangement=Arrangement.spacedBy(9.dp)){
        Text("Что даёт Premium",color=Color(0xffffd477),fontSize=19.sp)
        Text("✔  Галочка или эмодзи рядом с подписью Premium в чатах и профиле.",color=Color.White)
        Text("◯  Переливающаяся рамка аватара в списке чатов.",color=Color.White)
        Text("◈  Темы «Затмение» и «Аврора» в настройках чатов.",color=Color.White)
        Text("♡  Шесть дополнительных реакций на сообщения. Удерживайте сообщение, чтобы выбрать реакцию.",color=Color.White)
        Text(reactions246.joinToString("  "),fontSize=21.sp)
    }
}

@Composable private fun Emblem994(uid:String,initial:Int,refresh:()->Unit){
    var mark by remember(uid,initial){mutableIntStateOf(initial)}
    var busy by remember{mutableStateOf(false)}
    var status by remember{mutableStateOf("")}
    val scope=rememberCoroutineScope()
    Text("Мой значок Premium",fontSize=18.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
        marks994.forEachIndexed{i,icon->
            FilterChip(selected=mark==i,enabled=!busy,onClick={
                busy=true
                status="Сохраняем…"
                scope.launch{
                    try{
                        val result=withContext(Dispatchers.IO){personnel(uid,null,"ledger:emblem:$i")}
                        check(result.optBoolean("ok") && result.optInt("mark",-1)==i)
                        mark=i
                        badgeRefresh++
                        status="Значок сохранён"
                        refresh()
                    }catch(e:CancellationException){throw e}
                    catch(e:Exception){status=e.message?:"Не удалось сохранить значок"}
                    finally{busy=false}
                }
            },label={Text(icon,fontSize=20.sp)})
        }
    }
    if(status.isNotBlank())Text(status)
}

@Composable internal fun PremiumGift994(uid:String,name:String,peer:String){
    var data by remember(uid,peer){mutableStateOf<JSONObject?>(null)}
    var error by remember(uid,peer){mutableStateOf("")}
    var sent by remember(uid,peer){mutableStateOf(false)}
    LaunchedEffect(uid,peer){
        try{
            data=withContext(Dispatchers.IO){personnel(uid,null,"foundation")}
        }catch(e:CancellationException){throw e}
        catch(e:Exception){error=e.message?:"Не удалось узнать цену"}
    }
    val r=data
    if(r==null){Text(error.ifEmpty{"Проверяем цену…"});return}
    val cfg=r.optJSONObject("config")
    val price=cfg?.optInt("premiumPrice")?:0
    val recipient=handle245(name)
    if(!r.has("premiumMark")){Text("Обновите сервер Фонда для подарка из профиля.");return}
    if(sent){Text("Готово! Подписка активирована для @$recipient. Карточка отправлена в SCP-Helper.");return}
    Text("30 дней для @$recipient · $price SC")
    Text("Без автопродления. Если подписка уже есть, срок увеличится на 30 дней. Подарок появится в SCP-Helper.")
    Benefits994()
    val open=cfg?.optInt("shop")==1 && cfg.optInt("premium")==1 && price>0
    if(!open)Text("Продажи временно закрыты")
    Operation245(uid,"premium994-$peer","premium:$recipient:$price:$peer",
        "Подарить Premium @$recipient за $price SC",open && valid245(recipient) && peer.matches(Regex("[a-f0-9]{64}"))){
        sent=true
    }
}
