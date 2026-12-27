package com.scp.messenger

import android.media.MediaRecorder
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import org.webrtc.*

private class MovieSink(val fd:ParcelFileDescriptor,val track:VideoTrack){
    private val recorder=MediaRecorder()
    private val renderer=EglRenderer("ScreenArchive")
    private var started=false
    private var attached=false
    private var surface:android.view.Surface?=null
    fun start(context:EglBase.Context){
        val ratio=Ink993.ratios[0]
        require(ratio>0)
        val w=if(ratio>=1f)1280 else 720
        val h=if(ratio>=1f)720 else 1280
        recorder.apply{
            setVideoSource(MediaRecorder.VideoSource.SURFACE)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            setVideoSize(w,h)
            setVideoEncodingBitRate(4000000)
            setVideoFrameRate(30)
            setOutputFile(fd.fileDescriptor)
            prepare()
        }
        renderer.init(context,EglBase.CONFIG_RECORDABLE,GlRectDrawer())
        surface=recorder.surface
        renderer.createEglSurface(requireNotNull(surface))
        renderer.setFpsReduction(30f)
        recorder.start()
        started=true
        track.addSink(renderer)
        attached=true
    }
    fun finish():Boolean{
        if(attached)runCatching{track.removeSink(renderer)}
        runCatching{renderer.release()}
        val ok=started && runCatching{recorder.stop()}.isSuccess
        runCatching{recorder.release()}
        runCatching{surface?.release()}
        runCatching{fd.close()}
        return ok
    }
}

internal object SaveScreen {
    const val BASE=1L shl 59
    const val STEP=1000000000L
    private var movie:MovieSink?=null
    private var output:ParcelFileDescriptor?=null
    private var key by mutableLongStateOf(0L)
    private var state by mutableStateOf("")
    private var visible=false
    private var deadline=0L
    private var cooldown=0L
    private fun now()=android.os.SystemClock.elapsedRealtime()
    private fun emit(action:Int)=LiveCall.draw993(BASE+action*STEP+key)
    fun stop(notify:Boolean=true){
        if(state.isEmpty())return
        if(notify)runCatching{emit(2)}
        state=""
        key=0
        runCatching{output?.close()}
        output=null
        val sink=movie
        movie=null
        if(sink!=null && !sink.finish())warn()
    }
    private fun warn(){
        LiveCall.recordContext()?.let{android.widget.Toast.makeText(it,tr("Не удалось сохранить запись"),android.widget.Toast.LENGTH_LONG).show()}
    }
    fun accept(x:Long){
        val id=x%STEP
        if(id<=0L || !visible || LiveCall.room999!=null)return
        when((x/STEP).toInt()){
            0->if(state.isEmpty() && LiveCall.sharing && now()>=cooldown){
                key=id;state="ask";cooldown=now()+15000
            }
            1->if(state=="wait" && key==id && LiveCall.watching){
                runCatching{
                    val sink=MovieSink(requireNotNull(output),requireNotNull(LiveCall.stream(2)))
                    output=null
                    movie=sink
                    sink.start(LiveCall.recordEgl())
                    state="save";deadline=now()+6000;emit(3)
                }.onFailure{if(movie==null)warn();stop()}
            }
            2->if(key==id)stop(false)
            3->if(key==id && state=="allow"){deadline=now()+6000;emit(4)}
            4->if(key==id && state=="save")deadline=now()+6000
        }
    }
    @Composable fun Control(){
        val context=LocalContext.current
        val lifecycle=(context as? androidx.lifecycle.LifecycleOwner)?.lifecycle?:return
        DisposableEffect(lifecycle){
            visible=true
            val observer=androidx.lifecycle.LifecycleEventObserver{_,event->
                if(event==androidx.lifecycle.Lifecycle.Event.ON_STOP){visible=false;stop()}
                if(event==androidx.lifecycle.Lifecycle.Event.ON_START)visible=true
            }
            lifecycle.addObserver(observer)
            onDispose{visible=false;lifecycle.removeObserver(observer);stop()}
        }
        val select=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")){uri->
            if(uri!=null && state.isEmpty() && LiveCall.watching){
                output=runCatching{context.contentResolver.openFileDescriptor(uri,"rw")}.getOrNull()
                if(output!=null){
                    key=kotlin.random.Random.nextLong(1,STEP)
                    state="wait";emit(0)
                }else warn()
            }
        }
        LaunchedEffect(state,key){
            when(state){
                "ask","wait"->{delay(30000);stop()}
                "allow","save"->while(true){
                    delay(1500)
                    if(now()>deadline){stop();break}
                    if(state=="save")emit(3)
                }
            }
        }
        if(state=="ask")AlertDialog(onDismissRequest={stop()},title={Text(tr("Запись экрана"))},
            text={Text(tr("Разрешить собеседнику сохранить вашу демонстрацию без звука?"))},
            confirmButton={TextButton(onClick={state="allow";deadline=now()+6000;emit(1)}){Text(tr("Разрешить"))}},
            dismissButton={TextButton(onClick={stop()}){Text(tr("Отказать"))}})
        if(state.isNotEmpty()){
            Button(onClick={stop()},colors=ButtonDefaults.buttonColors(containerColor=Color(0xffaf2233))){
                Text(tr(if(state=="wait" || state=="ask")"Отменить запрос" else "Остановить запись"))
            }
        }else if(LiveCall.focus==2 && LiveCall.watching && Ink993.ratios[0]>0f){
            FilledTonalButton(onClick={select.launch("SCP-"+System.currentTimeMillis()+".mp4")}){Text(tr("Запросить запись"))}
        }
    }
}
