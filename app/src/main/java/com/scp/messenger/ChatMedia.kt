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

// Unlink before writing any plaintext. Only the open descriptor remains.
private fun <T> readMedia(dir:File,store:LocalStore,item:LocalMessage,block:(FileDescriptor)->T):T {
    val tmp=File.createTempFile("view-", ".tmp",dir)
    try{
        return RandomAccessFile(tmp,"rw").use { file->
            check(tmp.delete())
            store.writeAttachment(item,object:OutputStream(){
                override fun write(b:Int)=file.write(b)
                override fun write(b:ByteArray,off:Int,len:Int)=file.write(b,off,len)
            })
            file.seek(0)
            block(file.fd)
        }
    }finally{tmp.delete()}
}
private fun picture(fd:FileDescriptor,edge:Int,video:Boolean):Bitmap?{
    if(video){
        val r=MediaMetadataRetriever()
        try{
            r.setDataSource(fd)
            val w=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()?:1
            val h=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()?:1
            val scale=edge.toFloat()/maxOf(w,h,1)
            if(android.os.Build.VERSION.SDK_INT>=27)return r.getScaledFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,(w*scale).toInt().coerceAtLeast(1),(h*scale).toInt().coerceAtLeast(1))
            return r.frameAtTime
        }finally{r.release()}
    }
    val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
    BitmapFactory.decodeFileDescriptor(fd,null,opts)
    while(maxOf(opts.outWidth,opts.outHeight)/opts.inSampleSize>edge)opts.inSampleSize*=2
    opts.inJustDecodeBounds=false
    val bmp=BitmapFactory.decodeFileDescriptor(fd,null,opts)?:return null
    val degrees=runCatching{when(android.media.ExifInterface(fd).getAttributeInt("Orientation",1)){6->90;3->180;8->270;else->0}}.getOrDefault(0)
    return if(degrees==0)bmp else Bitmap.createBitmap(bmp,0,0,bmp.width,bmp.height,android.graphics.Matrix().apply{postRotate(degrees.toFloat())},true)
}

@Composable internal fun ChatMedia(store:LocalStore,item:LocalMessage,download:()->Unit){
    val ctx=LocalContext.current
    val video=item.body.substringAfterLast('.').lowercase() in setOf("mp4","webm","mkv","mov","3gp","m4v")
    val title=if(video)"Видео" else "Фото"
    val scope=rememberCoroutineScope()
    var full by remember(item.id){mutableStateOf(false)}
    val ready=item.state !in setOf("offered","download_unavailable","download_requested")
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){uri->
        if(uri!=null)scope.launch{
            val ok=withContext(Dispatchers.IO){runCatching{requireNotNull(ctx.contentResolver.openOutputStream(uri,"wt")).use{store.writeAttachment(item,it)}}.isSuccess}
            android.widget.Toast.makeText(ctx,if(ok)"Сохранено" else "Ошибка сохранения",android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    if(!ready){
        if(item.state=="offered" && item.size in 1L..2_097_152L){
            LaunchedEffect(item.id){delay(350);download()}
        }
        if(item.state=="download_requested")Text("$title • Загрузка…",color=if(item.outgoing)androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color.White)
        else Button(onClick=download){Text("Скачать • $title · "+android.text.format.Formatter.formatFileSize(ctx,item.size))}
        return
    }
    var thumb by remember(item.id){mutableStateOf<Bitmap?>(null)}
    LaunchedEffect(item.id){
        thumb=withContext(Dispatchers.IO){runCatching{readMedia(ctx.cacheDir,store,item){picture(it,512,video)}}.getOrNull()}
    }
    Box(Modifier.width(242.dp).heightIn(min=100.dp,max=260.dp).background(androidx.compose.ui.graphics.Color.Black).clickable{full=true},contentAlignment=Alignment.Center){
        thumb?.let{Image(it.asImageBitmap(),title,Modifier.fillMaxWidth())}
        if(video || thumb==null)Text(if(video)"▶  Видео" else "Фото • Открыть",Modifier.background(androidx.compose.ui.graphics.Color(0x99000000)).padding(8.dp),color=androidx.compose.ui.graphics.Color.White)
    }
    if(full)ChatWindow({full=false}){
        var zoom by remember{mutableFloatStateOf(1f)}
        var pos by remember{mutableStateOf(Offset.Zero)}
        Column(Modifier.fillMaxSize()){
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                TextButton(onClick={full=false}){Text("Закрыть")}
                TextButton(onClick={zoom=1f;pos=Offset.Zero}){Text("Сброс")}
                TextButton(onClick={save.launch(item.body)}){Text("Сохранить")}
            }
            Box(Modifier.fillMaxWidth().weight(1f).clipToBounds().pointerInput(Unit){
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
                    LaunchedEffect(item.id){
                        image=withContext(Dispatchers.IO){runCatching{readMedia(ctx.cacheDir,store,item){picture(it,3072,false)}}.getOrNull()}?:thumb
                        loading=false
                    }
                    val bitmap=image
                    if(bitmap!=null)Image(bitmap.asImageBitmap(),title,layer.fillMaxSize())
                    else if(loading)CircularProgressIndicator() else Text("Не удалось открыть фото")
                }
            }
            Text("Разведите пальцы для увеличения",Modifier.padding(12.dp))
        }
    }
}

@Composable private fun Movie(store:LocalStore,item:LocalMessage,layer:Modifier){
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
        player.setOnCompletionListener{playing=false;position=0f}
        onDispose{player.setOnPreparedListener(null);player.release();surface?.release()}
    }
    LaunchedEffect(player){
        var fd:android.os.ParcelFileDescriptor?=null
        try{
            withContext(Dispatchers.IO){readMedia(ctx.cacheDir,store,item){fd=android.os.ParcelFileDescriptor.dup(it)}}
            player.setDataSource(requireNotNull(fd).fileDescriptor)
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
            if(error)Text("Видео недоступно. Можно сохранить оригинал.") else if(!ready)CircularProgressIndicator()
        }
        if(ready && !error)Row(verticalAlignment=Alignment.CenterVertically){
            TextButton(onClick={if(playing)player.pause() else player.start();playing=!playing}){Text(if(playing)"Пауза" else "Пуск")}
            Slider(position,{position=it;player.seekTo(it.toInt())},Modifier.weight(1f),valueRange=0f..player.duration.coerceAtLeast(1).toFloat())
        }
    }
}
