package com.scp.messenger

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.view.TextureView
import android.view.Surface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.*
import java.io.*

internal fun LocalMessage.visual():Boolean = kind=="file" && !isRoundClip() &&
    body.substringAfterLast('.',"").lowercase() in setOf("jpg","jpeg","png","webp","bmp","heif","heic","gif","avif","mp4","webm","mkv","mov","3gp","m4v") &&
    state !in setOf("file_deleted","file_delete_pending","hidden","revoked","source_unavailable")

internal class MemoryClip(private val data:ByteArray):android.media.MediaDataSource(){
    override fun getSize()=data.size.toLong()
    override fun close(){}
    override fun readAt(position:Long,buffer:ByteArray,offset:Int,size:Int):Int{
        if(position<0 || position>=data.size)return -1
        val n=minOf(size,data.size-position.toInt())
        data.copyInto(buffer,offset,position.toInt(),position.toInt()+n)
        return n
    }
}
private fun bytes(store:LocalStore,item:LocalMessage):ByteArray{
    require(item.size in 1..16777216L)
    val out=ByteArrayOutputStream(item.size.toInt())
    store.writeAttachment(item,out)
    return out.toByteArray().also{require(it.size.toLong()==item.size)}
}
private fun <T> largeFile(ctx:android.content.Context,store:LocalStore,item:LocalMessage,block:(FileDescriptor)->T):T{
    if(item.linked){
        val uri=store.originalUri(item)
        ctx.contentResolver.openFileDescriptor(uri,"r")?.use{return block(it.fileDescriptor)}
    }
    val tmp=File.createTempFile("scp-media-", ".tmp",ctx.cacheDir)
    try{
        FileInputStream(tmp).use{input->
            FileOutputStream(tmp).use{out->
                check(tmp.delete())
                store.writeAttachment(item,out)
            }
            return block(input.fd)
        }
    }finally{tmp.delete()}
}
internal fun preview(ctx:android.content.Context,store:LocalStore,item:LocalMessage,edge:Int,video:Boolean):Bitmap?{
    if(video){
        val r=MediaMetadataRetriever()
        try{
            if(item.isRoundClip())r.setDataSource(store.roundSource118(item))
            else if(item.size in 1..16777216L)r.setDataSource(MemoryClip(bytes(store,item)))
            else largeFile(ctx,store,item){r.setDataSource(it)}
            if(android.os.Build.VERSION.SDK_INT>=27)return r.getScaledFrameAtTime(-1,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,edge,edge)
            return r.frameAtTime
        }finally{r.release()}
    }
    if(item.size !in 1..16777216L)return largeFile(ctx,store,item){fd->
        val options=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeFileDescriptor(fd,null,options)
        while(maxOf(options.outWidth,options.outHeight)/options.inSampleSize>edge)options.inSampleSize*=2
        options.inJustDecodeBounds=false
        android.system.Os.lseek(fd,0L,android.system.OsConstants.SEEK_SET)
        BitmapFactory.decodeFileDescriptor(fd,null,options)
    }
    val data=bytes(store,item)
    if(android.os.Build.VERSION.SDK_INT>=28){
        runCatching{
            val src=android.graphics.ImageDecoder.createSource(java.nio.ByteBuffer.wrap(data))
            android.graphics.ImageDecoder.decodeBitmap(src){decoder,info,_->
                decoder.allocator=android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                val max=maxOf(info.size.width,info.size.height)
                if(max>edge)decoder.setTargetSize((info.size.width.toLong()*edge/max).toInt().coerceAtLeast(1),(info.size.height.toLong()*edge/max).toInt().coerceAtLeast(1))
            }
        }.getOrNull()?.let{return it}
    }
    val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
    BitmapFactory.decodeByteArray(data,0,data.size,opts)
    while(maxOf(opts.outWidth,opts.outHeight)/opts.inSampleSize>edge)opts.inSampleSize*=2
    opts.inJustDecodeBounds=false
    val bmp=BitmapFactory.decodeByteArray(data,0,data.size,opts)?:return null
    val rotation=runCatching{when(android.media.ExifInterface(ByteArrayInputStream(data)).getAttributeInt("Orientation",1)){6->90;3->180;8->270;else->0}}.getOrDefault(0)
    return if(rotation==0)bmp else Bitmap.createBitmap(bmp,0,0,bmp.width,bmp.height,android.graphics.Matrix().apply{postRotate(rotation.toFloat())},true)
}

internal fun LocalMessage.markedAdult()=kind=="file" && style6().text.contains("#18+")
@Composable internal fun ChatMedia(store:LocalStore,item:LocalMessage,download:()->Unit){
    val adult=LocalChatLook.current.adult
    if(!adult && item.markedAdult()){
        Text(tr("Медиа 18+ скрыто"),Modifier.background(androidx.compose.ui.graphics.Color.Black).padding(16.dp),color=androidx.compose.ui.graphics.Color.White)
        return
    }
    val initialId=item.id
    val ctx=LocalContext.current
    val video=item.body.substringAfterLast('.').lowercase() in setOf("mp4","webm","mkv","mov","3gp","m4v")
    val title=tr(if(video)"Видео" else "Фото")
    val scope=rememberCoroutineScope()
    var full by remember(item.id){mutableStateOf(false)}
    val ready=item.state !in setOf("offered","download_unavailable","download_requested")
    var current by remember(item.id){mutableStateOf(item)}
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){uri->
        if(uri!=null)scope.launch{
            val ok=withContext(Dispatchers.IO){runCatching{requireNotNull(ctx.contentResolver.openOutputStream(uri,"wt")).use{store.writeAttachment(current,it)}}.isSuccess}
            android.widget.Toast.makeText(ctx,if(ok)"Сохранено" else "Ошибка сохранения",android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    if(!ready){
        val pref=RelaySession.current()?.let{MessageAlerts.prefs(ctx,it.uid)}
        val metered=ctx.getSystemService(android.net.ConnectivityManager::class.java)?.isActiveNetworkMetered!=false
        val ceiling=when{
            pref?.getBoolean("manual111",false)==true -> 0L
            metered && pref?.getBoolean("save111",true)!=false -> 0L
            !metered && pref?.getBoolean("fast111",false)==true -> 12_582_912L
            else -> 2_097_152L
        }
        if(item.state=="offered" && item.size in 1L..ceiling){
            LaunchedEffect(item.id,item.state,ceiling){delay(100);download()}
        }
        if(item.state=="download_requested")Text("$title • "+tr("Загрузка…"),color=if(item.outgoing)androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color.White)
        else Button(onClick=download){Text(tr("Скачать")+" • $title · "+android.text.format.Formatter.formatFileSize(ctx,item.size))}
        return
    }
    var thumb by remember(item.id){mutableStateOf<Bitmap?>(null)}
    LaunchedEffect(item.id){
        thumb=withContext(Dispatchers.IO){runCatching{preview(ctx,store,item,512,video)}.getOrNull()}
    }
    Box(Modifier.width(242.dp).heightIn(min=100.dp,max=260.dp).background(androidx.compose.ui.graphics.Color.Black).clickable{current=item;full=true},contentAlignment=Alignment.Center){
        thumb?.let{Image(it.asImageBitmap(),title,Modifier.fillMaxWidth())}
        if(video || thumb==null)Text(if(video)"▶  Видео" else "Фото • Открыть",Modifier.background(androidx.compose.ui.graphics.Color(0x99000000)).padding(8.dp),color=androidx.compose.ui.graphics.Color.White)
    }
    if(full)ChatWindow({full=false}){
        val edges=LocalChatLook.current.edges
        val gallery by produceState(listOf(item),item.id,edges){
            if(edges)value=withContext(Dispatchers.IO){runCatching{store.history(item.peer).filter{it.visual() && (adult || !it.markedAdult()) && !it.style6().hidden && it.state !in setOf("offered","download_unavailable","download_requested")}}.getOrDefault(listOf(item))}
        }
        key(current.id){
        val item=current
        val video=item.body.substringAfterLast('.').lowercase() in setOf("mp4","webm","mkv","mov","3gp","m4v")
        val thumb=thumb.takeIf{it!=null && current.id==initialId}
        var zoom by remember{mutableFloatStateOf(1f)}
        var pos by remember{mutableStateOf(Offset.Zero)}
        Column(Modifier.fillMaxSize()){
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                TextButton(onClick={full=false}){Text(tr("Закрыть"))}
                TextButton(onClick={zoom=1f;pos=Offset.Zero}){Text(tr("Сброс"))}
                TextButton(onClick={save.launch(item.body)}){Text(tr("Сохранить"))}
            }
            Box(Modifier.fillMaxWidth().weight(1f).clipToBounds().pointerInput(gallery,edges){if(edges)detectTapGestures{point->
                val i=gallery.indexOfFirst{it.id==current.id}
                if(i>=0 && zoom==1f && (point.x<size.width*.2f || point.x>size.width*.8f))gallery.getOrNull(if(point.x<size.width*.2f)i-1 else i+1)?.let{current=it}
            }}.pointerInput(Unit){
                detectTransformGestures{_,pan,factor,_->
                    zoom=(zoom*factor).coerceIn(1f,6f)
                    val x=size.width*(zoom-1)/2;val y=size.height*(zoom-1)/2
                    pos=Offset((pos.x+pan.x).coerceIn(-x,x),(pos.y+pan.y).coerceIn(-y,y))
                }
            },contentAlignment=Alignment.Center){
                val layer=Modifier.graphicsLayer{scaleX=zoom;scaleY=zoom;translationX=pos.x;translationY=pos.y}
                if(video)Movie(store,item,layer)
                else {
                    var image by remember{mutableStateOf(thumb)}
                    var loading by remember{mutableStateOf(true)}
                    var reason by remember{mutableStateOf("Формат не поддерживается")}
                    LaunchedEffect(item.id){
                        image=withContext(Dispatchers.IO){runCatching{preview(ctx,store,item,2560,false)}.onFailure{reason=if(it is LocalStore.SourceUnavailable)"Исходный файл недоступен" else it.javaClass.simpleName}.getOrNull()}?:thumb
                        loading=false
                    }
                    val bitmap=image
                    if(bitmap!=null)Image(bitmap.asImageBitmap(),title,layer.fillMaxSize())
                    else if(loading)CircularProgressIndicator() else Text("Не удалось открыть фото • "+reason,color=androidx.compose.ui.graphics.Color.White)
                }
            }
            Text(if(edges && gallery.size>1)"Листайте нажатием у края" else "Разведите пальцы для увеличения",Modifier.padding(12.dp))
        }
        }
    }
}

@Composable internal fun Movie(store:LocalStore,item:LocalMessage,layer:Modifier,finished:(()->Unit)?=null){
    val complete119 by rememberUpdatedState(finished)
    val ctx=LocalContext.current
    val player=remember{MediaPlayer()}
    var ready by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf(false)}
    var playing by remember{mutableStateOf(false)}
    var ratio by remember{mutableFloatStateOf(1f)}
    var position by remember{mutableFloatStateOf(0f)}
    var surface by remember{mutableStateOf<Surface?>(null)}
    DisposableEffect(player){
        player.setOnErrorListener{_,_,_->error=true;playing=false;true}
        player.setOnPreparedListener{p->
            if(p.videoWidth>0 && p.videoHeight>0)ratio=p.videoWidth.toFloat()/p.videoHeight
            ready=true
            if(surface!=null){p.start();playing=true}
        }
        player.setOnCompletionListener{playing=false;position=0f;complete119?.invoke()}
        onDispose{player.setOnPreparedListener(null);player.release();surface?.release()}
    }
    LaunchedEffect(player){
        var fd:android.os.ParcelFileDescriptor?=null
        try{
            if(item.size in 1..16777216L){
                val clip=withContext(Dispatchers.IO){MemoryClip(bytes(store,item))}
                player.setDataSource(clip)
            }else{
                withContext(Dispatchers.IO){largeFile(ctx,store,item){fd=android.os.ParcelFileDescriptor.dup(it)}}
                player.setDataSource(requireNotNull(fd).fileDescriptor,0L,item.size)
            }
            player.prepareAsync()
        }catch(e:Exception){error=true}finally{fd?.close()}
    }
    LaunchedEffect(playing){while(playing){position=player.currentPosition.toFloat();delay(300)}}
    Column(Modifier.fillMaxSize()){
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds(),contentAlignment=Alignment.Center){
            AndroidView(modifier=layer.aspectRatio(ratio),factory={c->TextureView(c).apply{
                surfaceTextureListener=object:TextureView.SurfaceTextureListener{
                    override fun onSurfaceTextureAvailable(t:android.graphics.SurfaceTexture,w:Int,h:Int){
                        surface=Surface(t);player.setSurface(surface)
                        if(ready && !error){player.start();playing=true}
                    }
                    override fun onSurfaceTextureDestroyed(t:android.graphics.SurfaceTexture):Boolean{
                        runCatching{player.setSurface(null)};surface?.release();surface=null;return true
                    }
                    override fun onSurfaceTextureSizeChanged(t:android.graphics.SurfaceTexture,w:Int,h:Int){}
                    override fun onSurfaceTextureUpdated(t:android.graphics.SurfaceTexture){}
                }
            }})
            if(error)Text(tr("Видео недоступно. Можно сохранить оригинал.")) else if(!ready)CircularProgressIndicator()
        }
        if(ready && !error)Row(verticalAlignment=Alignment.CenterVertically){
            TextButton(onClick={if(playing)player.pause() else player.start();playing=!playing}){Text(if(playing)"Пауза" else "Пуск")}
            Slider(position,{position=it;player.seekTo(it.toInt())},Modifier.weight(1f),valueRange=0f..player.duration.coerceAtLeast(1).toFloat())
        }
    }
}
