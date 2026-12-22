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
    Text("Золотой значок, анимированная рамка, две темы и шесть реакций. Темы доступны в настройках чатов.")
    Text(reactions246.joinToString("  "),fontSize=22.sp)
    Text("30 дней · $price SC. Без автопродления. Новый срок добавляется к оставшимся дням.")
    if(!open)Text("Продажи временно закрыты")
    Operation245(uid,"plus","premium:$address:$price","Добавить 30 дней за $price SC",open && valid245(address),refresh)
    HorizontalDivider()
    var name by remember(uid){mutableStateOf("")}
    OutlinedTextField(name,{name=handle245(it)},label={Text("@получатель Premium")},singleLine=true)
    Operation245(uid,"plusgift","premium:$name:$price","Подарить @$name 30 дней за $price SC",open && valid245(name) && name!=address,refresh)
}
@Composable internal fun Grant246(uid:String,name:String){
    var days by remember(name){mutableStateOf("30")}
    OutlinedTextField(days,{days=it.filter{c->c in '0'..'9'}.trimStart('0').take(3)},label={Text("Дней Premium · 1–365")},singleLine=true)
    Operation245(uid,"grant-$name","grant:$name:$days","Выдать @$name Premium на $days дн.",(days.toIntOrNull()?:0) in 1..365){}
}
