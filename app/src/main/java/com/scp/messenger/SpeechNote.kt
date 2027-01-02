package com.scp.messenger
import android.content.Intent
import android.os.*
import android.media.*
import android.speech.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream

private suspend fun decodeNote(store:LocalStore,item:LocalMessage,levels:FloatArray?=null):Pair<Int,ByteArray>{
    require(item.size in 1L..(if(levels==null)2000000L else 8000000L))
    val raw=ByteArrayOutputStream()
    store.writeAttachment(item,raw)
    val media=MediaExtractor()
    try{
        media.setDataSource(MemoryClip(raw.toByteArray()))
        val f=media.getTrackFormat(0)
        require(f.getString(MediaFormat.KEY_MIME)=="audio/mp4a-latm" && f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)==1)
        val duration=f.getLong(MediaFormat.KEY_DURATION)
        require(duration in 1L..(if(levels==null)60000000L else 305000000L))
        media.selectTrack(0)
        val codec=MediaCodec.createDecoderByType("audio/mp4a-latm")
        try{
            codec.configure(f,null,null,0)
            codec.start()
            var end=false
            val info=MediaCodec.BufferInfo()
            val out=ByteArrayOutputStream()
            var rate=f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            while(true){
                currentCoroutineContext().ensureActive()
                val i=if(end)-1 else codec.dequeueInputBuffer(5000)
                if(i>=0){
                    val n=media.readSampleData(requireNotNull(codec.getInputBuffer(i)),0)
                    end=n<0
                    codec.queueInputBuffer(i,0,n.coerceAtLeast(0),if(end)0L else media.sampleTime,if(end)MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    if(!end)media.advance()
                }
                val o=codec.dequeueOutputBuffer(info,5000)
                if(o==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                    val format=codec.outputFormat
                    rate=format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    require(format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)==1 && rate in 8000..48000)
                    require(!format.containsKey(MediaFormat.KEY_PCM_ENCODING)||format.getInteger(MediaFormat.KEY_PCM_ENCODING)==AudioFormat.ENCODING_PCM_16BIT)
                }
                if(o>=0){
                    require(info.size in 0..6000000-out.size())
                    if(info.size>0){
                        val b=ByteArray(info.size)
                        requireNotNull(codec.getOutputBuffer(o)).get(b)
                        if(levels==null)out.write(b) else {
                            val samples=java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            for(j in 0 until samples.limit()){
                                val time=info.presentationTimeUs+j*1000000L/rate
                                val bin=(time.coerceIn(0L,duration)*levels.size/duration).toInt().coerceAtMost(levels.lastIndex)
                                levels[bin]=maxOf(levels[bin],kotlin.math.abs(samples.get(j).toInt())/32768f)
                            }
                        }
                    }
                    codec.releaseOutputBuffer(o,false)
                    if(info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0)break
                }
            }
            require(levels!=null || out.size()>0)
            return rate to out.toByteArray()
        }finally{codec.release()}
    }finally{media.release()}
}
@Composable internal fun SpeechNote(store:LocalStore,item:LocalMessage,close:()->Unit){
    val ctx=LocalContext.current
    val available=remember{Build.VERSION.SDK_INT>=33 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)}
    var running by remember{mutableStateOf(false)}
    val fail=tr("Не удалось распознать речь. Проверьте языковой пакет и разрешения.")
    var result by remember{mutableStateOf("")}
    val ask=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){if(it)running=true else result=fail}
    if(running && Build.VERSION.SDK_INT>=33)LaunchedEffect(item.id){
        var engine:SpeechRecognizer?=null
        var pipe:Array<ParcelFileDescriptor>?=null
        try{
            withTimeout(12000){withContext(Dispatchers.IO){decodeNote(store,item)}}.let{(rate,data)->
                val done=CompletableDeferred<String>()
                val fd=ParcelFileDescriptor.createPipe()
                pipe=fd
                val recognizer=SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
                engine=recognizer
                recognizer.setRecognitionListener(object:RecognitionListener{
                    override fun onReadyForSpeech(params:Bundle?){}
                    override fun onBeginningOfSpeech(){}
                    override fun onRmsChanged(rmsdB:Float){}
                    override fun onBufferReceived(buffer:ByteArray?){}
                    override fun onEndOfSpeech(){}
                    override fun onError(error:Int){done.complete(fail)}
                    override fun onPartialResults(partialResults:Bundle?){}
                    override fun onEvent(eventType:Int,params:Bundle?){}
                    override fun onResults(results:Bundle?){done.complete(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?:fail)}
                })
                recognizer.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE,UiLanguage.current)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE,fd[0])
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT,1)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING,AudioFormat.ENCODING_PCM_16BIT)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE,rate))
                launch(Dispatchers.IO){runCatching{ParcelFileDescriptor.AutoCloseOutputStream(fd[1]).use{it.write(data)}}}
                result=withTimeout(75000){done.await()}
            }
        }catch(e:Exception){result=fail}
        finally{
            runCatching{engine?.destroy()}
            pipe?.forEach{runCatching{it.close()}}
            running=false
        }
    }
    AlertDialog(onDismissRequest=close,title={Text(tr("Расшифровать"))},text={
        Column(androidx.compose.ui.Modifier.verticalScroll(rememberScrollState())){
            Text(tr("До 60 секунд. Нужен локальный распознаватель Android 13+ и доступ к микрофону. Некоторые устройства могут использовать микрофон вместо файла."))
            if(running)LinearProgressIndicator()
            if(result.isNotBlank())SelectionContainer{Text(result)}
        }
    },confirmButton={TextButton(enabled=available && !running,onClick={result="";ask.launch(android.Manifest.permission.RECORD_AUDIO)}){Text(tr("Расшифровать"))}},
        dismissButton={TextButton(onClick=close){Text(tr("Закрыть"))}})
}

@Composable internal fun Pulse119(){
    val t=remember{androidx.compose.animation.core.Animatable(1f)}
    if(LocalChatLook.current.motion && !LocalLite500.current)LaunchedEffect(Unit){
        while(isActive){
            t.animateTo(.35f,androidx.compose.animation.core.tween(480))
            t.animateTo(1f,androidx.compose.animation.core.tween(480))
        }
    }
    Canvas(Modifier.size(18.dp)){
        drawCircle(Color(0xfffa5568).copy(alpha=.24f*t.value),size.width*.5f*t.value)
        drawCircle(Color(0xfffa5568),size.width*.26f)
    }
}

@Composable internal fun Arm119(){
    val t=remember{androidx.compose.animation.core.Animatable(0f)}
    LaunchedEffect(Unit){t.animateTo(1f,androidx.compose.animation.core.tween(500,easing=androidx.compose.animation.core.LinearEasing))}
    CircularProgressIndicator(progress={t.value},modifier=Modifier.size(42.dp),color=Color(0xff73ebc3),strokeWidth=3.dp)
}

private val decodeGate119=kotlinx.coroutines.sync.Semaphore(2)
private val peaks119=android.util.LruCache<String,FloatArray>(96)
@Composable internal fun Wave119(store:LocalStore,item:LocalMessage,ink:Color,playing:Boolean,pos:Int,duration:Int,seek:(Int)->Unit){
    val key=store.databaseName+"/"+item.id
    val levels by produceState<FloatArray?>(peaks119.get(key),key){
        if(value==null)withContext(Dispatchers.IO){
            decodeGate119.acquire()
            try{
                val bins=FloatArray(44)
                if(withTimeoutOrNull(12000L){runCatching{decodeNote(store,item,bins);true}.getOrDefault(false)}==true){
                    val max=(bins.maxOrNull()?:1f).coerceAtLeast(.02f)
                    for(i in bins.indices)bins[i]=kotlin.math.sqrt(bins[i]/max)
                    peaks119.put(key,bins)
                    value=bins
                }
            }finally{decodeGate119.release()}
        }
    }
    val currentSeek by rememberUpdatedState(seek)
    val interaction=if(playing && duration>0)Modifier.pointerInput(duration){detectTapGestures{currentSeek((duration*(it.x/size.width).coerceIn(0f,1f)).toInt())}}
        .pointerInput(duration){detectHorizontalDragGestures{change,_->change.consume();currentSeek((duration*(change.position.x/size.width).coerceIn(0f,1f)).toInt())}} else Modifier
    val played=if(playing && duration>0)pos.toFloat()/duration else 0f
    Canvas(Modifier.fillMaxWidth().height(36.dp).then(interaction)){
        val step=size.width/44
        for(i in 0 until 44){
            val x=step*(i+.5f)
            val h=2.dp.toPx()+(levels?.get(i)?:0f)*size.height*.76f
            drawLine(ink.copy(alpha=if(x<=played*size.width)1f else .45f),androidx.compose.ui.geometry.Offset(x,(size.height-h)/2),androidx.compose.ui.geometry.Offset(x,(size.height+h)/2),step*.59f,androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}
