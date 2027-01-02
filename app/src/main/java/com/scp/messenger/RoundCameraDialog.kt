package com.scp.messenger

import android.annotation.SuppressLint
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.camera.view.PreviewView
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.delay
import java.io.File

@SuppressLint("MissingPermission","UnsafeOptInUsageError")
@androidx.annotation.OptIn(ExperimentalPersistentRecording::class)
@Composable
internal fun RoundCameraDialog(onCancel:()->Unit,onVideo:(File)->Unit){
    val context=LocalContext.current
    val owner=context as LifecycleOwner
    val executor=remember(context){ContextCompat.getMainExecutor(context)}
    val view=remember(context){PreviewView(context).apply{
        implementationMode=PreviewView.ImplementationMode.COMPATIBLE
        scaleType=PreviewView.ScaleType.FILL_CENTER
    }}
    val preview=remember{Preview.Builder().build().also{it.setSurfaceProvider(view.surfaceProvider)}}
    val capture=remember{VideoCapture.withOutput(Recorder.Builder().setTargetVideoEncodingBitRate(800_000).setQualitySelector(
        QualitySelector.from(Quality.SD,FallbackStrategy.higherQualityOrLowerThan(Quality.SD))).build())}
    var provider by remember{mutableStateOf<ProcessCameraProvider?>(null)}
    var camera by remember{mutableStateOf<androidx.camera.core.Camera?>(null)}
    var front by remember{mutableStateOf(true)}
    var ratio by remember{mutableFloatStateOf(1f)}
    var recording by remember{mutableStateOf<Recording?>(null)}
    var seconds by remember{mutableIntStateOf(0)}
    var error by remember{mutableStateOf("")}
    var accept by remember{mutableStateOf(false)}
    var finishing by remember{mutableStateOf(false)}
    var alive by remember{mutableStateOf(true)}
    val latestVideo by rememberUpdatedState(onVideo)
    val latestCancel by rememberUpdatedState(onCancel)
    fun bind(wantFront:Boolean){
        val p=provider?:return
        val selector=if(wantFront)CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        val previous=front
        try{
            check(p.hasCamera(selector))
            p.unbind(preview,capture)
            camera=null
            camera=p.bindToLifecycle(owner,selector,preview,capture)
            front=wantFront
            ratio=1f
            error=""
        }catch(e:Exception){
            if(camera==null)camera=runCatching{
                p.bindToLifecycle(owner,if(previous)CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA,preview,capture)
            }.getOrNull()
            error=if(camera==null)"Камера недоступна" else "Вторая камера недоступна"
        }
    }
    fun stop(send:Boolean){
        if(finishing)return
        if(recording==null){latestCancel();return}
        accept=send
        finishing=true
        recording?.stop()
    }
    DisposableEffect(owner){
        val future=ProcessCameraProvider.getInstance(context)
        future.addListener({
            if(alive)runCatching{
                val p=future.get()
                provider=p
                bind(p.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA))
            }.onFailure{error="Камера недоступна"}
        },executor)
        val observer=androidx.lifecycle.LifecycleEventObserver{_,event->
            if(event==androidx.lifecycle.Lifecycle.Event.ON_STOP && recording!=null)stop(false)
        }
        owner.lifecycle.addObserver(observer)
        onDispose{
            alive=false
            owner.lifecycle.removeObserver(observer)
            recording?.stop()
            provider?.unbind(preview,capture)
        }
    }
    LaunchedEffect(recording){
        if(recording!=null){
            while(seconds<60 && !finishing){delay(1000);seconds++}
            if(!finishing)stop(true)
        }
    }
    ChatWindow({stop(false)}){
        Column(Modifier.fillMaxSize().pointerInput(Unit){
            awaitPointerEventScope { while(true){
                val event=awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                if(event.changes.count{it.pressed}<2)continue
                val factor=event.calculateZoom()
                event.changes.forEach{it.consume()}
                if(!factor.isFinite() || factor==1f)continue
                val cam=camera?:continue
                val limits=cam.cameraInfo.zoomState.value?:continue
                ratio=(ratio*factor).coerceIn(limits.minZoomRatio,limits.maxZoomRatio)
                cam.cameraControl.setZoomRatio(ratio)
            }
            }
        }.padding(horizontal=12.dp),horizontalAlignment=Alignment.CenterHorizontally){
            Text(tr("Видеосообщение"),Modifier.padding(10.dp),style=MaterialTheme.typography.titleLarge)
            Row(verticalAlignment=Alignment.CenterVertically){if(recording!=null)Pulse119()
            Text("%02d:%02d / 01:00   ·   %.1f×".format(seconds/60,seconds%60,ratio))}
            Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){
                AndroidView(factory={view},modifier=Modifier.sizeIn(maxWidth=420.dp,maxHeight=420.dp).aspectRatio(1f).clip(CircleShape))
                if(recording!=null)CircularProgressIndicator(progress={seconds/60f},modifier=Modifier.sizeIn(maxWidth=420.dp,maxHeight=420.dp).aspectRatio(1f),color=androidx.compose.ui.graphics.Color(0xff6ce8bd),strokeWidth=4.dp)
            }
            Text(error.ifBlank{"Масштаб — двумя пальцами по экрану"})
            TextButton(enabled=camera!=null && !finishing,onClick={bind(!front)}){Text(tr("Сменить камеру"))}
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                TextButton(onClick={stop(false)},enabled=!finishing){Text(tr("Отмена"))}
                Button(enabled=(camera!=null || recording!=null) && !finishing,onClick={
                    if(recording!=null)stop(true)
                    else runCatching{
                        val file=File.createTempFile("round-",".mp4",context.cacheDir)
                        seconds=0
                        try{
                            recording=capture.output.prepareRecording(context,FileOutputOptions.Builder(file)
                                .setFileSizeLimit(32_000_000L).build()).withAudioEnabled().asPersistentRecording().start(executor){event->
                                if(event is VideoRecordEvent.Finalize){
                                    recording=null
                                    val limit=event.error==VideoRecordEvent.Finalize.ERROR_FILE_SIZE_LIMIT_REACHED
                                    if(alive && (accept || limit && !finishing) && (!event.hasError() || limit) && file.length() in 1..32000000L)latestVideo(file)
                                    else{
                                        file.delete()
                                        if(alive && finishing && !accept)latestCancel()
                                        else{finishing=false;accept=false;error="Запись не сохранена. Попробуйте снова."}
                                    }
                                }
                            }
                        }catch(e:Exception){file.delete();throw e}
                    }.onFailure{error="Не удалось начать запись"}
                }){Text(if(recording==null)"Записать" else "Отправить")}
            }
        }
    }
}
