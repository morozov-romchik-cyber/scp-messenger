package com.scp.messenger

import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import android.graphics.SurfaceTexture
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.*
import kotlin.math.*

@Composable internal fun QuickReply(id:String,enabled:Boolean,reply:()->Unit,content:@Composable ()->Unit){
    var offset by remember(id){mutableFloatStateOf(0f)}
    val ready=abs(offset)>=with(LocalDensity.current){60.dp.toPx()}
    val latest by rememberUpdatedState(reply)
    val haptic=LocalHapticFeedback.current
    Box(Modifier.fillMaxWidth().pointerInput(id,enabled){
        if(enabled){
            val threshold=60.dp.toPx()
            detectHorizontalDragGestures(onDragEnd={
                val fire=abs(offset)>=threshold
                offset=0f
                if(fire){haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress);latest()}
            },onDragCancel={offset=0f}){change,dx->
                change.consume()
                offset=(offset+dx).coerceIn(-threshold*1.4f,threshold*1.4f)
            }
        }
    }){
        if(offset!=0f)Icon(Icons.Default.Reply,"Ответить",Modifier.align(if(offset>0)Alignment.CenterStart else Alignment.CenterEnd).padding(6.dp).background(if(ready)MaterialTheme.colorScheme.primary else Color.Black.copy(alpha=.55f),CircleShape).padding(7.dp),tint=if(ready)Color.Black else Color.White)
        Box(Modifier.fillMaxWidth().offset{IntOffset(offset.roundToInt(),0)}){content()}
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun RoundTile(store:LocalStore,item:LocalMessage,accepted:Boolean,active:Boolean,selected:Boolean,
    anchor:(Rect?)->Unit,tap:()->Unit,hold:()->Unit){
    val ctx=LocalContext.current
    val deleted=item.state in setOf("file_deleted","file_delete_pending","revoked")
    val download=item.state in setOf("offered","download_requested","download_unavailable")
    val poster by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null,item.id,deleted,download){
        value=if(deleted||download)null else withContext(Dispatchers.IO){
            runCatching{preview(ctx,store,item,360,true)?.asImageBitmap()}.getOrNull()
        }
    }
    val side by animateDpAsState(if(active)286.dp else 184.dp,label="round-size")
    DisposableEffect(active,item.id){onDispose{if(active)anchor(null)}}
    Column(Modifier.fillMaxWidth().padding(vertical=6.dp),horizontalAlignment=if(item.outgoing)Alignment.End else Alignment.Start){
        Box(Modifier.width(side).aspectRatio(1f).onGloballyPositioned{node->
            if(active){
                val rect=node.boundsInRoot()
                anchor(rect.takeIf{it.height>=node.size.height-2 && it.width>=node.size.width-2})
            }
        }.clip(CircleShape).background(Color(0xff242424)).border(if(selected)4.dp else 1.dp,if(selected)Color.White else Color.Gray,CircleShape)
            .combinedClickable(onClick=tap,onLongClick=hold),contentAlignment=Alignment.Center){
            poster?.let{Image(it,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)}
            Icon(when{deleted->Icons.Default.Block;download->Icons.Default.Download;else->Icons.Default.PlayArrow},
                "Кружок",Modifier.size(48.dp).background(Color.Black.copy(alpha=.52f),CircleShape).padding(8.dp),tint=Color.White)
        }
        if(item.state=="download_requested")Box(Modifier.width(side)){Download994(store,item)}
        if(item.outgoing)CacheLabel998(store,item)
        Row(Modifier.padding(top=3.dp).background(Color.Black.copy(alpha=.7f),CircleShape).padding(horizontal=10.dp,vertical=3.dp)){
            Text(java.text.SimpleDateFormat("HH:mm",java.util.Locale.getDefault()).format(java.util.Date(item.createdAt)),color=Color.White,fontSize=11.sp)
            if(item.outgoing && item.state in setOf("pending","delivered","read")){
                Spacer(Modifier.width(4.dp))
                Icon(when{item.state!="pending"->Icons.Default.DoneAll;accepted->Icons.Default.Done;else->Icons.Default.Schedule},
                    tr(when{item.state=="read"->"Прочитано";item.state=="delivered"->"Доставлено";accepted->"Принято сервером";else->"В очереди"}),
                    Modifier.size(16.dp),tint=if(item.state=="read")Color(0xff54adff) else Color.White)
            }
            listOfNotNull(item.reaction,item.peerReaction).forEach{Text(" "+it,fontSize=11.sp)}
        }
    }
}

@Composable internal fun RoundPlayback(source:android.media.MediaDataSource,anchor:Rect?,scroll:androidx.compose.foundation.lazy.LazyListState?,onClose:()->Unit){
    val player=remember{MediaPlayer()}
    var ready by remember{mutableStateOf(false)}
    var playing by remember{mutableStateOf(false)}
    var progress by remember{mutableFloatStateOf(0f)}
    val close by rememberUpdatedState(onClose)
    val ctx=LocalContext.current
    var alive by remember{mutableStateOf(true)}
    val texture=remember{TextureView(ctx)}
    var effect by remember{mutableIntStateOf(0)}
    LaunchedEffect(effect){
        val m=android.graphics.ColorMatrix()
        if(effect==1)m.setSaturation(0f)
        if(effect==2)m.setScale(.45f,1.35f,.55f,1f)
        texture.setLayerPaint(android.graphics.Paint().apply{colorFilter=android.graphics.ColorMatrixColorFilter(m)})
    }
    fun crop(){
        if(!ready || player.videoHeight<=0 || player.videoWidth<=0)return
        val ratio=player.videoWidth.toFloat()/player.videoHeight
        texture.setTransform(android.graphics.Matrix().apply{
            setScale(max(1f,ratio),max(1f,1f/ratio),texture.width/2f,texture.height/2f)
        })
    }
    fun failed(){
        if(alive){
            android.widget.Toast.makeText(ctx,"Не удалось воспроизвести кружок",android.widget.Toast.LENGTH_SHORT).show()
            close()
        }
    }
    DisposableEffect(player){
        texture.surfaceTextureListener=object:TextureView.SurfaceTextureListener{
            override fun onSurfaceTextureAvailable(t:SurfaceTexture,w:Int,h:Int){
                if(alive)runCatching{
                    val s=Surface(t)
                    try{player.setSurface(s)}finally{s.release()}
                    crop()
                }.onFailure{failed()}
            }
            override fun onSurfaceTextureDestroyed(t:SurfaceTexture):Boolean{if(alive)runCatching{player.setSurface(null)};return true}
            override fun onSurfaceTextureSizeChanged(t:SurfaceTexture,w:Int,h:Int){if(alive)crop()}
            override fun onSurfaceTextureUpdated(t:SurfaceTexture){}
        }
        runCatching{
            player.setOnPreparedListener{if(alive){ready=true;crop();it.start();playing=true}}
            player.setOnCompletionListener{if(alive)close()}
            player.setOnErrorListener{_,_,_->failed();true}
            player.setDataSource(source)
            player.prepareAsync()
        }.onFailure{failed()}
        val lifecycle=(ctx as? androidx.lifecycle.LifecycleOwner)?.lifecycle
        val observer=androidx.lifecycle.LifecycleEventObserver{_,event->if(event==androidx.lifecycle.Lifecycle.Event.ON_STOP)close()}
        lifecycle?.addObserver(observer)
        onDispose{
            alive=false
            lifecycle?.removeObserver(observer)
            texture.surfaceTextureListener=null
            player.release()
            source.close()
        }
    }
    LaunchedEffect(playing){
        while(playing){progress=player.currentPosition.toFloat()/player.duration.coerceAtLeast(1);delay(120)}
    }
    val density=LocalDensity.current
    val side=with(density){anchor?.width?.toDp()?:112.dp}
    val inset=WindowInsets.safeDrawing
    Box(Modifier.fillMaxSize()){
        val pos=if(anchor!=null)Modifier.offset{IntOffset(anchor.left.roundToInt(),anchor.top.roundToInt())}
            else Modifier.align(Alignment.TopEnd).windowInsetsPadding(inset).padding(10.dp)
        Box(pos.size(side).clip(CircleShape).background(Color.Black).then(if(anchor!=null && scroll!=null)Modifier.scrollable(scroll,Orientation.Vertical,reverseDirection=true) else Modifier).clickable{
            if(ready){
                if(playing)player.pause() else player.start()
                playing=!playing
            }
        },contentAlignment=Alignment.Center){
            AndroidView(factory={texture},modifier=Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize()){
                drawArc(Color.White,-90f,360f*progress,false,style=androidx.compose.ui.graphics.drawscope.Stroke(5.dp.toPx()))
            }
            IconButton(onClick={effect=(effect+1)%3},modifier=Modifier.align(Alignment.BottomCenter).padding(bottom=4.dp).size(34.dp).background(Color.Black.copy(alpha=.55f),CircleShape)){
                Icon(Icons.Default.Filter,tr("Фильтр видео"),tint=Color.White)
            }
            if(!playing)Icon(Icons.Default.PlayArrow,"Продолжить",tint=Color.White)
            IconButton(onClick=onClose,modifier=Modifier.align(Alignment.TopCenter).padding(top=4.dp).size(36.dp).background(Color.Black.copy(alpha=.5f),CircleShape)){
                Icon(Icons.Default.Close,"Закрыть кружок",tint=Color.White)
            }
        }
    }
}
