package com.scp.messenger
import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

internal object WatchTogether {
    const val BASE=1L shl 58
    const val STEP=1000000000L
    var receive:((Long)->Unit)?=null
    fun send(cmd:Int,t:Int=0)=LiveCall.draw993(BASE+cmd*STEP+t.coerceIn(0,999999999))
}
@Composable internal fun WatchDialog(close:()->Unit){
    val ctx=LocalContext.current
    var uri by remember{mutableStateOf<Uri?>(null)}
    val pick=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){if(it!=null)uri=it}
    val v=remember{VideoView(ctx).apply{setAudioFocusRequest(0)}}
    var duration by remember{mutableIntStateOf(0)}
    var peer by remember{mutableIntStateOf(0)}
    var playing by remember{mutableStateOf(false)}
    var pos by remember{mutableIntStateOf(0)}
    var error by remember{mutableStateOf(false)}
    val matched=duration>0 && peer==duration
    fun applyState(play:Boolean,ms:Int){
        if(duration<=0)return
        pos=ms.coerceIn(0,duration)
        v.seekTo(pos)
        if(play)v.start() else v.pause()
        playing=play
    }
    fun set(play:Boolean,ms:Int){
        applyState(play,ms)
        WatchTogether.send(if(play)2 else 3,pos)
    }
    var leading by remember{mutableStateOf(false)}
    DisposableEffect(v){
        WatchTogether.receive={n->
            val t=(n%WatchTogether.STEP).toInt()
            when((n/WatchTogether.STEP).toInt()){
                0,1->{peer=t
                    if(t!=duration && playing)applyState(false,v.currentPosition)
                    if(n<WatchTogether.STEP)WatchTogether.send(1,duration)
                }
                2,3->if(peer==duration && t<=duration){leading=false;applyState(n<3*WatchTogether.STEP,t)}
                4->if(peer==duration && playing && kotlin.math.abs(v.currentPosition-t)>900 && t<=duration)v.seekTo(t)
            }
        }
        WatchTogether.send(0)
        onDispose{WatchTogether.receive=null;WatchTogether.send(1);v.stopPlayback()}
    }
    LaunchedEffect(playing,leading){
        while(playing){
            delay(1000)
            pos=v.currentPosition.coerceAtLeast(0)
            if(leading && playing)WatchTogether.send(4,pos)
        }
    }
    LaunchedEffect(uri){
        val selected=uri?:return@LaunchedEffect
        duration=0;playing=false;error=false;pos=0
        WatchTogether.send(1)
        v.stopPlayback()
        v.setOnErrorListener{_,_,_->error=true;duration=0;playing=false;WatchTogether.send(1);true}
        v.setOnPreparedListener{mp->
            duration=mp.duration.takeIf{it in 1..999999999}?:0
            error=duration==0
            mp.setVolume(.35f,.35f)
            WatchTogether.send(0,duration)
        }
        v.setOnCompletionListener{playing=false;pos=duration}
        v.setVideoURI(selected)
    }
    AlertDialog(onDismissRequest=close,title={Text(tr("Совместный просмотр"))},text={
        Column{
            Text(tr(when{error->"Ошибка видео";matched->"Готово";else->"Оба участника должны выбрать одинаковое видео. Сверяем длительность."}))
            AndroidView(factory={v},modifier=Modifier.fillMaxWidth().heightIn(max=190.dp).aspectRatio(1.78f))
            if(matched){
                Slider(value=pos.toFloat(),valueRange=0f..duration.toFloat(),onValueChange={pos=it.toInt()},onValueChangeFinished={leading=true;set(playing,pos)})
                Button(onClick={leading=true;set(!playing,if(pos>=duration)0 else pos)}){Text(if(playing)"Ⅱ" else "▶")}
            }
        }
    },confirmButton={TextButton(onClick={if(playing)set(false,pos);pick.launch("video/*")}){Text(tr("Выбрать видео"))}},
    dismissButton={TextButton(onClick=close){Text(tr("Закрыть"))}})
}
