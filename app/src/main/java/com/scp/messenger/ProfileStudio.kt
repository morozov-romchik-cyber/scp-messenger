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

internal val awards=listOf(5L to "Первая связь",100L to "Связист",500L to "Куратор сети",2000L to "Ветеран Фонда")
private val tracks=listOf("Без музыки","Сигнал 19","Полярная ночь","Орбита")
private val rims=listOf("Классика","Серебро","Аврора","Золото")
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
internal data class Showcase(val status:String="",val rim:Int=0,val music:Int=0,val joined:Long=0,val earned:Int=0,val banner:ImageBitmap?=null,val second:ImageBitmap?=null){
    companion object{
        fun parse(j:JSONObject)=Showcase(j.optString("status").take(64).filterNot{it.isISOControl()},
            j.optInt("rim").coerceIn(0,3),j.optInt("music").coerceIn(0,3),j.optLong("joined").takeIf{it in 1L..System.currentTimeMillis()}?:0L,
            j.optInt("earned").coerceIn(0,4),decodeCard(j.optString("banner")),decodeCard(j.optString("second")))
    }
}
@Composable internal fun Portrait(photo:ImageBitmap?,card:Showcase?,size:Int){
    val colors=when(card?.rim){
        1->listOf(Color.White,Color.Gray,Color.White)
        2->listOf(Color.Cyan,Color.Magenta,Color.Cyan)
        3->listOf(Color(0xff996515),Color(0xffffedaa),Color(0xff996515))
        else->listOf(Color.Transparent,Color.Transparent)
    }
    Box(Modifier.size(size.dp).border(if(card?.rim==0)0.dp else 3.dp,Brush.sweepGradient(colors),CircleShape).padding(3.dp)){
        ProfileAvatar(photo,Modifier.fillMaxSize())
        card?.second?.let{second->
            val motion=rememberInfiniteTransition(label="portrait")
            val fade by motion.animateFloat(0f,1f,infiniteRepeatable(tween(1800,delayMillis=1400),RepeatMode.Reverse),label="fade")
            Box(Modifier.fillMaxSize().graphicsLayer{alpha=fade}){ProfileAvatar(second,Modifier.fillMaxSize())}
        }
    }
}
@Composable internal fun Cover217(card:Showcase){
    card.banner?.let{Image(it,"Баннер",Modifier.fillMaxWidth().height(106.dp).clip(RoundedCornerShape(14.dp)),contentScale=ContentScale.Crop)}
}
@Composable internal fun ShowcaseBody(card:Showcase){
    if(card.status.isNotBlank())Text(card.status,fontSize=16.sp)
    if(card.joined>0)Text("В Фонде с "+java.text.SimpleDateFormat("dd.MM.yyyy",java.util.Locale.getDefault()).format(java.util.Date(card.joined)),fontSize=12.sp,color=Color.LightGray)
    if(card.music>0)key(card.music){Tune(card.music)}
    if(card.earned>0){
        Text("ВИТРИНА ДОСТИЖЕНИЙ",fontSize=11.sp,color=Color.LightGray)
        awards.take(card.earned).chunked(2).forEach{pair->Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
            pair.forEach{Text("★ "+it.second,Modifier.background(Color(0xff262626),RoundedCornerShape(10.dp)).padding(8.dp),fontSize=12.sp)}
        }}
    }
}
@Composable private fun Tune(track:Int){
    var playing by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf(false)}
    OutlinedButton(onClick={playing=!playing;error=false}){Text((if(playing)"■  " else "▶  ")+tracks[track])}
    if(error)Text("Не удалось включить музыку")
    LaunchedEffect(playing){
        if(!playing)return@LaunchedEffect
        try{
            withContext(Dispatchers.Default){
                val notes=when(track){
                    1->listOf(57,64,69,72,71,64,60,64)
                    2->listOf(50,57,62,65,64,60,57,53)
                    else->listOf(60,67,71,76,74,71,69,67)
                }
                val pcm=ShortArray(8000*notes.size){i->
                    val x=(i%8000)/8000.0
                    val f=440*Math.pow(2.0,(notes[i/8000]-69)/12.0)
                    val a=Math.PI*f*x
                    ((Math.sin(a)+0.3*Math.sin(a/2))*Math.sin(Math.PI*x)*6500).toInt().toShort()
                }
                val player=android.media.AudioTrack.Builder().setAudioFormat(android.media.AudioFormat.Builder()
                    .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT).setSampleRate(16000).setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(android.media.AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size*2).build()
                try{
                    check(player.write(pcm,0,pcm.size)==pcm.size)
                    player.setLoopPoints(0,pcm.size,2)
                    player.play()
                    delay(12000)
                }finally{player.release()}
            }
        }catch(e:CancellationException){throw e}catch(e:Exception){error=true}
        playing=false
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
@Composable internal fun Studio(store:ProfileAppearance,data:JSONObject,changed:(JSONObject)->Unit){
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var open by remember{mutableStateOf(false)}
    var field by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var problem by remember{mutableStateOf("")}
    var status by remember{mutableStateOf(data.optString("status"))}
    fun save(k:String,v:Any){
        val updated=store.extras().put(k,v)
        store.saveExtras(updated)
        changed(updated)
    }
    val pick=androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()){uri->
        if(uri!=null){
            busy=true;problem=""
            scope.launch{
                try{save(field,withContext(Dispatchers.IO){smallPhoto(ctx,uri,field=="banner")})}
                catch(e:Exception){problem="Не удалось подготовить фото"}
                finally{busy=false}
            }
        }
    }
    OutlinedButton(modifier=Modifier.fillMaxWidth(),onClick={open=!open}){Text(if(open)"Свернуть оформление" else "Оформление и статус")}
    if(open){
        OutlinedTextField(status,{status=it.take(64)},label={Text("Статус")},singleLine=true,modifier=Modifier.fillMaxWidth())
        Button(enabled=status!=data.optString("status"),onClick={save("status",status.trim());status=status.trim()}){Text("Сохранить статус")}
        listOf("banner" to "Баннер","second" to "Второй кадр аватара").forEach{(k,title)->
            Row{
                OutlinedButton(enabled=!busy,onClick={field=k;pick.launch("image/*")}){Text(title)}
                if(data.optString(k).isNotEmpty())TextButton(enabled=!busy,onClick={save(k,"")}){Text("Убрать")}
            }
        }
        if(busy)LinearProgressIndicator()
        if(problem.isNotBlank())Text(problem)
        listOf("rim" to rims,"music" to tracks).forEach{(k,names)->
            Text(if(k=="rim")"Рамка аватара" else "Музыка профиля")
            names.indices.chunked(2).forEach{pair->Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                pair.forEach{i->FilterChip(data.optInt(k)==i,{save(k,i)},{Text(names[i])})}
            }}
        }
        Row{Checkbox(data.optBoolean("display",true),{save("display",it)});Text("Показывать достижения контактам",Modifier.padding(top=12.dp))}
    }
}
@Composable internal fun SendGift(send:(Int)->Unit){
    var show by remember{mutableStateOf(false)}
    var choice by remember{mutableIntStateOf(0)}
    OutlinedButton(onClick={show=true}){Text("🎁  Отправить подарок")}
    if(show)AlertDialog(onDismissRequest={show=false},title={Text("Подарки Фонда")},text={
        Column(Modifier.verticalScroll(rememberScrollState())){
            Text("Бесплатный подарок появится в личном чате.",fontSize=13.sp)
            gifts.forEachIndexed{i,g->Row(Modifier.fillMaxWidth().clickable{choice=i}){
                RadioButton(i==choice,{choice=i});Text(g,Modifier.padding(top=12.dp))
            }}
        }
    },confirmButton={TextButton(onClick={show=false;send(choice)}){Text("Отправить")}},dismissButton={TextButton(onClick={show=false}){Text("Отмена")}})
}
