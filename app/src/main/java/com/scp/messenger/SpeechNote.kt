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
import androidx.compose.foundation.layout.Column
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream

private suspend fun decodeNote(store:LocalStore,item:LocalMessage):Pair<Int,ByteArray>{
    require(item.size in 1..2000000L)
    val raw=ByteArrayOutputStream()
    store.writeAttachment(item,raw)
    val media=MediaExtractor()
    try{
        media.setDataSource(MemoryClip(raw.toByteArray()))
        val f=media.getTrackFormat(0)
        require(f.getString(MediaFormat.KEY_MIME)=="audio/mp4a-latm" && f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)==1)
        require(f.getLong(MediaFormat.KEY_DURATION) in 1L..60000000L)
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
                        out.write(b)
                    }
                    codec.releaseOutputBuffer(o,false)
                    if(info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0)break
                }
            }
            require(out.size()>0)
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
