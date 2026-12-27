package com.scp.messenger

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.media.MediaMetadataRetriever
import android.util.Base64
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream

// A single, bounded JPEG atlas keeps the encrypted card inside the LAN envelope.
internal fun motionTile(ctx:android.content.Context,uri:android.net.Uri,wide:Boolean):String {
    val reader=MediaMetadataRetriever()
    try{
        reader.setDataSource(ctx,uri)
        val ms=checkNotNull(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull())
        require(ms>=300)
        val w=if(wide)210 else 108
        val h=if(wide)70 else 108
        val sheet=Bitmap.createBitmap(3*w,3*h,Bitmap.Config.ARGB_8888)
        val canvas=android.graphics.Canvas(sheet)
        val paint=android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        for(i in 0..8){
            val time=i*minOf(ms,1800L)*1000L/9
            val src=checkNotNull(if(android.os.Build.VERSION.SDK_INT>=27)
                reader.getScaledFrameAtTime(time,MediaMetadataRetriever.OPTION_CLOSEST,640,640)
                else reader.getFrameAtTime(time,MediaMetadataRetriever.OPTION_CLOSEST))
            val cw=minOf(src.width,src.height*w/h).coerceAtLeast(1)
            val ch=minOf(src.height,cw*h/w).coerceAtLeast(1)
            val x=(src.width-cw)/2
            val y=(src.height-ch)/2
            val dx=i%3*w
            val dy=i/3*h
            canvas.drawBitmap(src,Rect(x,y,x+cw,y+ch),Rect(dx,dy,dx+w,dy+h),paint)
            src.recycle()
        }
        for(q in listOf(82,62,42,24,12)){
            val out=ByteArrayOutputStream()
            sheet.compress(Bitmap.CompressFormat.JPEG,q,out)
            if(out.size()<=23500)return Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP)
        }
        error("Слишком много деталей")
    }finally{reader.release()}
}

@Composable internal fun LiveTile(image:ImageBitmap,modifier:Modifier){
    val move=LocalChatLook.current.motion
    var index by remember(image,move){mutableIntStateOf(0)}
    LaunchedEffect(image,move){while(move&&isActive){delay(200);index=(index+1)%9}}
    Canvas(modifier){
        val w=image.width/3
        val h=image.height/3
        if(w>0&&h>0)drawImage(image,srcOffset=IntOffset(index%3*w,index/3*h),srcSize=IntSize(w,h),
            dstSize=IntSize(size.width.toInt(),size.height.toInt()))
    }
}

@Composable internal fun SharedSpaces(store:LocalStore,uid:String,peer:String){
    var open by remember(peer){mutableStateOf(false)}
    var groups by remember(peer){mutableStateOf<List<String>?>(null)}
    var feeds by remember(peer){mutableStateOf<List<String>?>(null)}
    var failed by remember(peer){mutableStateOf(false)}
    TextButton(onClick={open=!open}){Text(if(open)"Свернуть список" else "Общие группы и каналы")}
    if(open){
        LaunchedEffect(peer){
            failed=false
            groups=withContext(Dispatchers.IO){runCatching{store.rooms().filter{peer in it.members}.map{it.display}}.getOrNull()}
            feeds=withContext(Dispatchers.IO){runCatching{
                val arr=personnel(uid,peer,"shared").getJSONArray("items")
                List(arr.length()){arr.getJSONObject(it).getString("title")}
            }.getOrNull()}
            failed=feeds==null||groups==null
        }
        if(!failed&&(groups==null||feeds==null))LinearProgressIndicator(Modifier.fillMaxWidth())
        groups?.forEach{Text("Группа · $it")}
        feeds?.forEach{Text("Канал · $it")}
        if(failed)Text(tr("Часть данных недоступна. Для каналов нужна подтверждённая связь через интернет."),fontSize=13.sp)
        else if(groups?.isEmpty()==true&&feeds?.isEmpty()==true)Text(tr("Нет общих групп и каналов"))
    }
}

@Composable internal fun CollectionShelf(xp:Long){
    Text(tr("Коллекция Фонда"),style=MaterialTheme.typography.titleMedium)
    awards.forEach{(target,title)->
        val unlocked=xp>=target
        Row(Modifier.fillMaxWidth().background(if(unlocked)Color(0xff192a36)else Color(0xff191b20),RoundedCornerShape(14.dp)).padding(12.dp)){
            Text(if(unlocked)"★  " else "☆  ",color=if(unlocked)Color(0xffffcf75)else Color.Gray)
            Column(Modifier.weight(1f)){
                Text(tr(title),color=Color.White)
                Text(if(unlocked)tr("Получено")+" · $target XP" else tr("Осталось")+" ${target-xp} XP",color=Color.LightGray,fontSize=12.sp)
            }
        }
    }
}
