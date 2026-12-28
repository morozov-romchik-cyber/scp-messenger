package com.scp.messenger

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.ByteArrayOutputStream

private val statusIcons=listOf("🟢","🌙","🎮","🎧","🛡️","🧪","☣️","🚨","👑","🛰️","📚","☕")
internal val awards=listOf(5L to "Первая связь",100L to "Связист",500L to "Куратор сети",2000L to "Ветеран Фонда")
private val rims=listOf("Классика","Серебро","Аврора","Золото","Полюс","Сигнал","Плазма","О5")
internal val gifts=listOf("🧸 Медведь SCP-1048","🗿 Статуэтка","🛸 Артефакт","🖤 Сердце Фонда","🌹 Роза","🏆 Кубок O5")
internal fun giftText(n:Int)="🎁 Подарок Фонда\n"+gifts[n]
internal fun giftNumber(body:String)=gifts.indices.firstOrNull{body==giftText(it)}

private fun decodeCard(value:String):ImageBitmap? {
    if(value.isEmpty() || value.length>32000)return null
    return runCatching{
        val b=Base64.decode(value,Base64.NO_WRAP)
        val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeByteArray(b,0,b.size,opts)
        require(opts.outWidth in 1..640 && opts.outHeight in 1..640)
        BitmapFactory.decodeByteArray(b,0,b.size)?.asImageBitmap()
    }.getOrNull()
}
internal data class Showcase(val status:String="",val rim:Int=0,val sample:String="",val track:String="",val joined:Long=0,val earned:Int=0,val banner:ImageBitmap?=null,val second:ImageBitmap?=null,val birthday:String="",val division:Int=0,val uniform:Int=0,val serial:Long=0,val portraitLoop:ImageBitmap?=null,val coverLoop:ImageBitmap?=null,val emoji:String="",val rgb996:Int=-1,val gradient108:Boolean=false){
    companion object{
        fun parse(j:JSONObject)=Showcase(j.optString("status").take(64).filterNot{it.isISOControl()},
            j.optInt("rim").coerceIn(0,7),j.optString("sample").take(32000),j.optString("track").take(512).takeIf{it.startsWith("https://")}.orEmpty(),j.optLong("joined").takeIf{it in 1L..System.currentTimeMillis()}?:0L,
            j.optInt("earned").coerceIn(0,4),decodeCard(j.optString("banner")),decodeCard(j.optString("second")),j.optString("birthday").takeIf{it.matches(Regex("[0-9]{2}[.][0-9]{2}"))}.orEmpty(),j.optInt("division").coerceIn(0,4),j.optInt("uniform").coerceIn(0,3),j.optLong("serial"),decodeCard(j.optString("portraitLoop")),decodeCard(j.optString("coverLoop")),j.optString("emoji").takeIf{it in statusIcons}.orEmpty(),j.optInt("rgb996",-1),j.optBoolean("gradient108"))
    }
}
@Composable internal fun Portrait(photo:ImageBitmap?,card:Showcase?,size:Int){
    val colors=if(card!=null && card.uniform>0 && card.rim==0)listOf(uniforms[card.uniform],Color.White,uniforms[card.uniform]) else when(card?.rim){
        4->listOf(Color(0xff85ffec),Color(0xff2977ef),Color(0xff85ffec))
        5->listOf(Color(0xffff4040),Color(0xffffdf91),Color(0xffff4040))
        6->listOf(Color(0xffbe7fff),Color(0xfffc5a95),Color(0xffbe7fff))
        7->listOf(Color(0xffffbe43),Color.White,Color(0xffa66aff),Color(0xffffbe43))
        1->listOf(Color.White,Color.Gray,Color.White)
        2->listOf(Color.Cyan,Color.Magenta,Color.Cyan)
        3->listOf(Color(0xff996515),Color(0xffffedaa),Color(0xff996515))
        else->listOf(Color.Transparent,Color.Transparent)
    }
    Box(Modifier.size(size.dp).border(if(card?.rim==0 && card.uniform==0)0.dp else 3.dp,Brush.sweepGradient(colors),CircleShape).padding(3.dp)){
        ProfileAvatar(photo,Modifier.fillMaxSize())
        if(card?.portraitLoop!=null)LiveTile(card.portraitLoop,Modifier.fillMaxSize().clip(CircleShape))
        else if(LocalChatLook.current.motion)card?.second?.let{second->
            val motion=rememberInfiniteTransition(label="portrait")
            val fade by motion.animateFloat(0f,1f,infiniteRepeatable(tween(1800,delayMillis=1400),RepeatMode.Reverse),label="fade")
            Box(Modifier.fillMaxSize().graphicsLayer{alpha=fade}){ProfileAvatar(second,Modifier.fillMaxSize())}
        }
    }
}
@Composable internal fun Cover217(card:Showcase){
    if(card.coverLoop!=null)LiveTile(card.coverLoop,Modifier.fillMaxWidth().aspectRatio(3f).clip(RoundedCornerShape(14.dp)))
    else card.banner?.let{Image(it,"Баннер",Modifier.fillMaxWidth().height(106.dp).clip(RoundedCornerShape(14.dp)),contentScale=ContentScale.Crop)}
}
@Composable internal fun ShowcaseBody(card:Showcase){
    if(card.status.isNotBlank()||card.emoji.isNotEmpty())Text(listOf(card.emoji,card.status).filter{it.isNotEmpty()}.joinToString("  "),fontSize=16.sp)
    if(card.serial>0)Text("SCP-"+card.serial.toString().padStart(6,'0')+" · "+divisions[card.division],color=uniforms[card.uniform])
    if(card.birthday.isNotEmpty())Text("День рождения · "+card.birthday,color=Color.White)
    if(card.joined>0)Text(tr("В Фонде с")+" "+java.text.SimpleDateFormat("dd.MM.yyyy",java.util.Locale.getDefault()).format(java.util.Date(card.joined)),fontSize=12.sp,color=Color.LightGray)
    else Text(tr("Дата регистрации неизвестна"),fontSize=12.sp,color=Color.Gray)
    if(card.earned>0){
        Text(tr("ВИТРИНА ДОСТИЖЕНИЙ"),fontSize=11.sp,color=Color.LightGray)
        awards.take(card.earned).chunked(2).forEach{pair->Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
            pair.forEach{Text("★ "+it.second,Modifier.background(Color(0xff262626),RoundedCornerShape(10.dp)).padding(8.dp),fontSize=12.sp)}
        }}
    }
}
private fun smallPhoto(context:android.content.Context,uri:android.net.Uri,cover:Boolean):String{
    val b=Base64.decode(postImage(context,uri),Base64.URL_SAFE or Base64.NO_WRAP)
    val original=checkNotNull(BitmapFactory.decodeByteArray(b,0,b.size))
    val ratio=if(cover)3f else 1f
    val w=minOf(original.width,(original.height*ratio).toInt()).coerceAtLeast(1)
    val h=minOf(original.height,(w/ratio).toInt()).coerceAtLeast(1)
    val crop=Bitmap.createBitmap(original,(original.width-w)/2,(original.height-h)/2,w,h)
    val image=Bitmap.createScaledBitmap(crop,if(cover)540 else 192,if(cover)180 else 192,true)
    for(q in listOf(85,70,50,30,15)){
        val out=ByteArrayOutputStream()
        image.compress(Bitmap.CompressFormat.JPEG,q,out)
        if(out.size()<=21000)return Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP)
    }
    error("Фото слишком большое")
}
@Composable internal fun Studio(uid:String,store:ProfileAppearance,data:JSONObject,xp:Long,changed:(JSONObject)->Unit){
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var open by remember{mutableStateOf(false)}
    var field by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var problem by remember{mutableStateOf("")}
    var status by remember(data.optString("status")){mutableStateOf(data.optString("status"))}
    fun save(k:String,v:Any){
        val updated=store.extras().put(k,v)
        if(v is String && v.isNotEmpty())when(k){
            "coverLoop"->updated.remove("banner")
            "banner"->updated.remove("coverLoop")
            "portraitLoop"->updated.remove("second")
            "second"->updated.remove("portraitLoop")
        }
        store.saveExtras(updated)
        changed(updated)
    }
    val pick=androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()){uri->
        if(uri!=null){
            busy=true;problem=""
            scope.launch{
                try{save(field,withContext(Dispatchers.IO){if(field.endsWith("Loop"))motionTile(ctx,uri,field=="coverLoop") else smallPhoto(ctx,uri,field=="banner")})}
                catch(e:Exception){problem="Не удалось обработать файл. Попробуйте другое фото или видео от 0,3 с."}
                finally{busy=false}
            }
        }
    }
    OutlinedButton(modifier=Modifier.fillMaxWidth(),onClick={open=!open}){Text(if(open)tr("Свернуть оформление") else tr("Оформление и статус"))}
    var guide by remember{mutableStateOf(false)}
    TextButton(onClick={guide=true}){Text(tr("Как оформить профиль и получить рамки"))}
    if(guide)AlertDialog(onDismissRequest={guide=false},title={Text(tr("Профили 2.0"))},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
            Text(tr("1. Откройте «Оформление и статус». Нажмите эмодзи для установки, повторно — для сброса. Введите текст и нажмите «Сохранить статус»."))
            Text(tr("2. Выберите видеоаватар или видеообложку. Первые 1,8 секунды превращаются в цикл из 9 кадров без звука. Короткий ролик воспроизводится медленнее. Центр кадра обрезается до квадрата или полосы 3 к 1."))
            Text(tr("3. Видео заменяет второй кадр или баннер. Кнопка «Убрать» возвращает обычный аватар или снимает обложку. Выключите анимации в настройках чатов, чтобы видеть первый кадр."))
            Text(tr("4. Получайте XP за общение и задания. Нажмите доступную рамку. Четыре коллекционные рамки открываются на 5, 100, 500 и 2000 XP. Витрину можно скрыть отдельно."))
            Text(tr("5. Нажмите имя собеседника в чате → «Общие группы и каналы». Группы берутся с устройства, до 100 общих каналов доступны подтверждённым контактам через интернет."))
            Text(tr("Фото и видео скрываются вместе в разделе «Конфиденциальность». Для просмотра новых эффектов собеседнику нужна версия 0.2.3.8 или новее."))
        }
    },confirmButton={TextButton(onClick={guide=false}){Text(tr("Понятно"))}})
    if(open){
        Styles996(uid,store,data,changed)
        Text(tr("Эмодзи-статус"))
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp)){
            statusIcons.forEach{icon->
                val selected=data.optString("emoji")==icon
                FilterChip(selected,{save("emoji",if(selected)"" else icon)},{Text(icon,fontSize=19.sp)})
            }
        }
        OutlinedTextField(status,{status=it.take(64)},label={Text(tr("Статус"))},singleLine=true,modifier=Modifier.fillMaxWidth())
        Button(enabled=status!=data.optString("status"),onClick={save("status",status.trim());status=status.trim()}){Text(tr("Сохранить статус"))}
        listOf("portraitLoop" to "Видеоаватар","coverLoop" to "Видеообложка","banner" to "Баннер","second" to "Второй кадр аватара").forEach{(k,title)->
            Row{
                OutlinedButton(enabled=!busy,onClick={field=k;pick.launch(if(k.endsWith("Loop"))"video/*" else "image/*")}){Text(title)}
                if(data.optString(k).isNotEmpty())TextButton(enabled=!busy,onClick={save(k,"")}){Text(tr("Убрать"))}
            }
        }
        if(busy)LinearProgressIndicator()
        if(problem.isNotBlank())Text(problem)
        listOf("rim" to rims).forEach{(k,names)->
            Text(tr("Рамка аватара"))
            names.indices.chunked(2).forEach{pair->Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                pair.forEach{i->
                    val need=awards.getOrNull(i-4)?.first?:0L
                    FilterChip(data.optInt(k)==i,{save(k,i)},{Text(names[i]+if(xp<need)" · $need XP" else "",fontSize=12.sp)},enabled=xp>=need || active246(access(ctx,uid)))
                }
            }}
        }

        Row{Checkbox(data.optBoolean("display",true),{save("display",it)});Text(tr("Показывать достижения контактам"),Modifier.padding(top=12.dp))}
    }
}
@Composable internal fun SendGift(close:()->Unit,uid:String,name:String,peer:String,send:(Int)->Unit){
    var choice by remember{mutableIntStateOf(0)}
    AlertDialog(onDismissRequest={close()},title={Text(tr("Подарки Фонда"))},text={
        Column(Modifier.verticalScroll(rememberScrollState())){
            if(peer!=FAVORITES_ID){
                FilterChip(choice<0,{choice=if(choice<0)0 else -1},{Text(tr("🎁  Подарить Premium"))})
            }
            if(choice<0)PremiumGift994(uid,name,peer) else
            Text(tr("Бесплатный подарок появится в личном чате."),fontSize=13.sp)
            gifts.forEachIndexed{i,g->Row(Modifier.fillMaxWidth().clickable{choice=i}){
                RadioButton(i==choice,{choice=i});Text(g,Modifier.padding(top=12.dp))
            }}
        }
    },confirmButton={if(choice>=0)TextButton(onClick={close();send(choice)}){Text(tr("Отправить"))}},dismissButton={TextButton(onClick={close()}){Text(tr("Отмена"))}})
}
