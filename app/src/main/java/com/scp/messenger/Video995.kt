package com.scp.messenger

import android.content.Context
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val mint995=Color(0xff70efbb)
private val panel995=Color(0xff16191f)
private fun name995(n:Int)=when(n){
    0->"@"+LiveCall.label
    1->tr("Вы")
    2->tr("Экран")+" · @"+LiveCall.label
    3->tr("Ваш экран")
    else->(if(n%2==1)tr("Экран")+" · " else "")+LiveCall.room999?.at(n)?.name.orEmpty()
}

@Composable internal fun Video995(n:Int,modifier:Modifier,big:Boolean=false){
    val track=LiveCall.stream(n)
    Box(modifier.background(panel995),contentAlignment=Alignment.Center){
        if(track==null)Text(name995(n),color=Color.White,maxLines=1)
        else key(n,track,big){
            AndroidView(factory={LiveCall.render(it,track,big)},modifier=Modifier.fillMaxSize(),
                onRelease={LiveCall.release(it)},update={it.setMirror(n==1 && LiveCall.front)})
        }
    }
}

@Composable internal fun Mini995(modifier:Modifier){
    Column(modifier.width(156.dp).clip(RoundedCornerShape(15.dp)).background(panel995)
        .border(1.dp,mint995,RoundedCornerShape(15.dp)).clickable{LiveCall.minimized=false}){
        Video995(LiveCall.focus,Modifier.fillMaxWidth().height(100.dp))
        Text("↗  "+if(LiveCall.sharing)tr("Вы показываете экран") else name995(LiveCall.focus),
            Modifier.padding(9.dp),color=mint995,fontSize=11.sp,maxLines=2)
    }
}

@Composable private fun Tool995(icon:ImageVector,title:String,color:Color=Color(0xff32363e),click:()->Unit){
    IconButton(onClick=click,modifier=Modifier.size(46.dp).background(color,RoundedCornerShape(16.dp))){
        Icon(icon,tr(title),tint=Color.White)
    }
}

@Composable internal fun Panel995(context:Context){
    val c=LiveCall
    val room=c.room999
    var configuring by remember(c.token995){mutableStateOf(false)}
    var watch by remember(c.token995){mutableStateOf(false)}
    var audio by remember(c.token995){mutableStateOf(false)}
    var full by remember(c.token995,c.focus){mutableStateOf(false)}
    Dialog(onDismissRequest={if(full)full=false else c.minimized=true},
        properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)){
        val view=androidx.compose.ui.platform.LocalView.current
        if(watch)WatchDialog{watch=false}
        DisposableEffect(full,view){
            val window=(view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            val bars=androidx.core.view.WindowInsetsCompat.Type.systemBars()
            val system=window?.let{androidx.core.view.WindowCompat.getInsetsController(it,view)}
            if(full){
                system?.systemBarsBehavior=androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                system?.hide(bars)
            }
            onDispose{if(full)system?.show(bars)}
        }
        Column(Modifier.fillMaxSize().background(Color.Black).then(if(full)Modifier else Modifier.safeDrawingPadding().padding(8.dp)),
            verticalArrangement=Arrangement.spacedBy(6.dp)){
            if(!full)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Tool995(Icons.Default.KeyboardArrowDown,"Свернуть в меню"){c.minimized=true}
                Column(Modifier.weight(1f).padding(horizontal=10.dp)){
                    Text((room?.let{it.count.toString()+"/10  "}?:"")+name995(c.focus),color=Color.White,maxLines=1)
                    Text(if(c.focus==2 && c.receivedSize998.isNotBlank())c.receivedSize998 else if(c.sharing)tr("Вы показываете экран") else tr(c.stage),fontSize=12.sp,color=mint995,maxLines=1)
                }
                if(room==null && c.pipe!=null)Tool995(Icons.Default.Movie,"Совместный просмотр"){watch=true}
                Tool995(Icons.Default.Tune,"Звук и статистика"){audio=true}
                if(c.sharing)Tool995(Icons.Default.Settings,"Разрешение"){configuring=true}
                Tool995(Icons.Default.ZoomIn,"Масштаб"){c.resize(if(c.zoom>=3f)1f else c.zoom+0.5f)}
            }
            Box(Modifier.fillMaxWidth().weight(1f)){
                Video995(c.focus,Modifier.fillMaxSize().clip(RoundedCornerShape(if(full)0.dp else 18.dp))
                    .pointerInput(c.focus){detectTransformGestures{_,_,zoom,_->c.resize(c.zoom*zoom)}}
                    .clickable{full=!full},true)
                if(room==null && c.focus in 2..3 && c.zoom==1f && c.pipe!=null)Ink993.overlay(c.focus-2)
                if(room==null && c.pipe!=null)Box(Modifier.align(Alignment.BottomCenter).padding(5.dp)){SaveScreen.Control()}
                Box(Modifier.align(Alignment.TopEnd).displayCutoutPadding().padding(8.dp)){
                    Tool995(if(full)Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        if(full)"Вернуться к звонку" else "На весь экран",Color(0xaa171a20)){full=!full}
                }
            }
            if(!full){
            Row(Modifier.fillMaxWidth().heightIn(max=96.dp).weight(0.26f,false)
                .then(if(room==null)Modifier else Modifier.horizontalScroll(rememberScrollState())),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                val items=if(room==null)listOf(0,1,2,3).filter{it<2 || it==2 && c.watching || it==3 && c.sharing}
                    else listOf(1)+listOfNotNull(3.takeIf{c.sharing})+room.windows()
                for(n in items)key(n){
                    val shape=RoundedCornerShape(12.dp)
                    val talking=if(room==null)n==0 && c.talking999 else n>=4 && room.at(n)?.speaking==true
                    Box((if(room==null)Modifier.weight(1f) else Modifier.width(118.dp)).fillMaxHeight().clip(shape)
                        .border(2.dp,if(talking)mint995 else if(n==c.focus)Color.White else panel995,shape).clickable{c.choose(n)}){
                        Video995(n,Modifier.fillMaxSize().padding(2.dp))
                        Text(name995(n),Modifier.align(Alignment.BottomStart).background(Color(0xb0000000)).padding(4.dp),
                            color=Color.White,fontSize=10.sp,maxLines=1)
                    }
                }
            }
            if(audio)AlertDialog(onDismissRequest={audio=false},title={Text(tr("Звук и статистика"))},
                text={Column(Modifier.verticalScroll(rememberScrollState())){AudioPanel999()}},
                confirmButton={TextButton(onClick={audio=false}){Text(tr("Закрыть"))}})
            if(configuring)QualityPicker996({configuring=false}){ quality->
                configuring=false
                if(c.sharing)c.change999(quality) else {
                    c.quality996=quality
                    request995(context)
                }
            }
            Button(enabled=c.sharing || !c.requesting,modifier=Modifier.fillMaxWidth(),
                colors=ButtonDefaults.buttonColors(containerColor=if(c.sharing)Color(0xff942432) else Color(0xff17664d)),
                onClick={if(c.sharing)c.stopShare() else configuring=true}){
                Icon(if(c.sharing)Icons.Default.StopScreenShare else Icons.Default.ScreenShare,null)
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment=Alignment.CenterHorizontally){
                    Text(tr(if(c.sharing)"Остановить показ" else "Демонстрировать экран"))
                    if(c.sharing)Text(c.sent996.ifBlank{"≤ "+c.quality996.label},fontSize=11.sp)
                }
            }
            Row(Modifier.fillMaxWidth().background(panel995,RoundedCornerShape(24.dp)).padding(vertical=6.dp),
                horizontalArrangement=Arrangement.SpaceEvenly){
                if(c.withCamera999)Tool995(if(c.cameraOn)Icons.Default.Videocam else Icons.Default.VideocamOff,"Камера"){c.toggleCamera()}
                Tool995(if(c.muted)Icons.Default.MicOff else Icons.Default.Mic,"Микрофон"){c.mute()}
                if(c.withCamera999)Tool995(Icons.Default.FlipCameraAndroid,"Сменить"){if(c.cameraOn)c.flip()}
                Tool995(if(c.loud)Icons.Default.VolumeUp else Icons.Default.Phone,"Динамик"){c.speaker()}
                Tool995(Icons.Default.CallEnd,"Завершить",Color(0xffcf283e)){c.end()}
            }
            }
        }
    }
}

private fun request995(context:Context){
    val host=context as? MainActivity?:return
    host.ask995()
}
