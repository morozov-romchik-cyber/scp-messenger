package com.scp.messenger

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.effect.Presentation
import androidx.media3.transformer.*
import androidx.media3.transformer.Composition
import java.io.File
import kotlinx.coroutines.*

internal data class Edit241(val turns:Int=0,val square:Boolean=false,val mono:Boolean=false,val height:Int=0)
internal fun LocalMessage.album241()=Regex("^album-([a-f0-9]{12})-([0-9]+)-([0-9]+)[.]").find(body)?.groupValues

private fun photo241(ctx:Context,uri:Uri,e:Edit241,edge:Int):Bitmap{
    val resolver=ctx.contentResolver
    val o=BitmapFactory.Options().apply{inJustDecodeBounds=true;inSampleSize=1}
    resolver.openInputStream(uri)!!.use{BitmapFactory.decodeStream(it,null,o)}
    require(o.outWidth>0 && o.outHeight>0)
    while(maxOf(o.outWidth,o.outHeight)/o.inSampleSize>edge)o.inSampleSize*=2
    o.inJustDecodeBounds=false
    val raw=resolver.openInputStream(uri)!!.use{requireNotNull(BitmapFactory.decodeStream(it,null,o))}
    val orientation=resolver.openInputStream(uri)!!.use{runCatching{android.media.ExifInterface(it).getAttributeInt("Orientation",1)}.getOrDefault(1)}
    val matrix=android.graphics.Matrix().apply{
        if(orientation in listOf(2,4,5,7))postScale(-1f,1f)
        postRotate(90f*(e.turns+when(orientation){3,4->2;6,7->1;5,8->3;else->0}))
    }
    val side=minOf(raw.width,raw.height)
    val w=if(e.square)side else raw.width
    val h=if(e.square)side else raw.height
    val b=Bitmap.createBitmap(raw,(raw.width-w)/2,(raw.height-h)/2,w,h,matrix,true)
    if(!e.mono)return b
    return Bitmap.createBitmap(b.width,b.height,Bitmap.Config.ARGB_8888).also{
        val paint=android.graphics.Paint()
        paint.colorFilter=android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply{setSaturation(0f)})
        android.graphics.Canvas(it).drawBitmap(b,0f,0f,paint)
    }
}

@Composable internal fun MediaOptions241(files:List<Uri>,edit:Edit241,change:(Edit241)->Unit){
    val ctx=LocalContext.current
    val type=remember(files){runCatching{ctx.contentResolver.getType(files.first())}.getOrNull().orEmpty()}
    if(files.size>1){
        Text("Фотоальбом · "+files.size)
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp)){
            files.forEach{uri->
                val b by produceState<Bitmap?>(null,uri){value=withContext(Dispatchers.IO){runCatching{photo241(ctx,uri,Edit241(),180)}.getOrNull()}}
                b?.let{Image(it.asImageBitmap(),null,Modifier.size(72.dp))}
            }
        }
    }else if(type.startsWith("image/")){
        val b by produceState<Bitmap?>(null,files,edit){value=withContext(Dispatchers.IO){runCatching{photo241(ctx,files.first(),edit,600)}.getOrNull()}}
        b?.let{Image(it.asImageBitmap(),null,Modifier.fillMaxWidth().height(160.dp))}
        Row(Modifier.horizontalScroll(rememberScrollState())){
            TextButton({change(edit.copy(turns=(edit.turns+1)%4))}){Text("↻ 90°")}
            FilterChip(edit.square,{change(edit.copy(square=!edit.square))},{Text("1:1")})
            FilterChip(edit.mono,{change(edit.copy(mono=!edit.mono))},{Text("Ч/Б")})
            TextButton({change(Edit241())}){Text("Сброс")}
        }
        if(edit!=Edit241())Text("Отправится статичный JPEG до 2560 пикселей.",fontSize=12.sp)
    }else if(type.startsWith("video/")){
        Text("Качество видео")
        Row(Modifier.horizontalScroll(rememberScrollState())){
            listOf(0,720,480).forEach{h->FilterChip(edit.height==h,{change(Edit241(height=h))},{Text(if(h==0)"Оригинал" else "${h}p")})}
        }
    }
}

@androidx.media3.common.util.UnstableApi
private suspend fun convert241(ctx:Context,uri:Uri,h:Int,file:File)=withContext(Dispatchers.Main){
    val done=CompletableDeferred<Unit>()
    val trans=Transformer.Builder(ctx).addListener(object:Transformer.Listener{
        override fun onCompleted(composition:Composition,exportResult:ExportResult){done.complete(Unit)}
        override fun onError(composition:Composition,exportResult:ExportResult,exportException:ExportException){done.completeExceptionally(exportException)}
    }).build()
    val item=EditedMediaItem.Builder(MediaItem.fromUri(uri)).setEffects(Effects(emptyList(),listOf(Presentation.createForHeight(h)))).build()
    try{trans.start(item,file.absolutePath);done.await()}finally{if(!done.isCompleted)trans.cancel()}
}

internal suspend fun prepare241(ctx:Context,store:LocalStore,peer:String,uris:List<Uri>,name:String,e:Edit241,caption:String,reply:LocalMessage?){
    if(e==Edit241()){
        store.albumSend241(peer,uris,name,caption,reply)
        return
    }
    val video=e.height>0
    val file=File.createTempFile("edit-",if(video)".mp4" else ".jpg",ctx.cacheDir)
    try{
        if(video){check(file.delete());convert241(ctx,uris.single(),e.height,file)}
        else file.outputStream().use{check(photo241(ctx,uris.single(),e,2560).compress(Bitmap.CompressFormat.JPEG,92,it))}
        store.saveVoice(peer,file,editedName="media-${System.currentTimeMillis()}.${file.extension}",caption=caption,reply=reply)
    }finally{file.delete()}
}

@Composable internal fun Transfer241(store:LocalStore,m:LocalMessage){
    val ctx=LocalContext.current
    var pos by remember(m.id){mutableLongStateOf(0L)}
    var speed by remember(m.id){mutableLongStateOf(0L)}
    var paused by remember(m.id){mutableStateOf(false)}
    LaunchedEffect(m.id,paused){
        var last=withContext(Dispatchers.IO){store.nextOffset(m)}
        pos=last
        var time=android.os.SystemClock.elapsedRealtime()
        while(!paused){
            delay(1000)
            pos=withContext(Dispatchers.IO){store.nextOffset(m)}
            val now=android.os.SystemClock.elapsedRealtime()
            if(now-time>=3000){speed=(pos-last).coerceAtLeast(0)*1000/(now-time);last=pos;time=now}
        }
    }
    val ratio=(pos.toFloat()/m.size.coerceAtLeast(1)).coerceIn(0f,1f)
    LinearProgressIndicator(progress={ratio},modifier=Modifier.fillMaxWidth())
    Text("${(ratio*100).toInt()}% · "+if(paused)"Пауза" else android.text.format.Formatter.formatShortFileSize(ctx,speed)+"/с",color=androidx.compose.ui.graphics.Color.White,fontSize=12.sp)
    TextButton(onClick={
        if(paused)runCatching{store.requestDownload(m)}.onSuccess{paused=false}
        else {store.markDownloadUnavailable(m);paused=true}
    }){Text(if(paused)"Продолжить" else "Пауза")}
}
