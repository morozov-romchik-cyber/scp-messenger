package com.scp.messenger
import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.material3.*
import androidx.compose.ui.platform.LocalContext
import com.google.mlkit.nl.translate.*
import kotlinx.coroutines.*
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private suspend fun <T> com.google.android.gms.tasks.Task<T>.awaitLabel():T=suspendCancellableCoroutine { continuation->
    addOnCompleteListener{ result->
        if(continuation.isActive){
            if(result.isSuccessful)continuation.resume(result.result)
            else continuation.resumeWithException(result.exception?:IllegalStateException())
        }
    }
}

internal object StaticLabels{
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var job:Job?=null
    private var active by mutableStateOf(false)
    private var progress by mutableStateOf("")
    fun cached(ctx:Context,lang:String):Map<String,String>{
        if(lang=="ru")return emptyMap()
        return ctx.getSharedPreferences("ui_labels_1_"+lang,0).all.mapValues{it.value.toString()}
    }
    private suspend fun fill(ctx:Context,lang:String){
        val client=Translation.getClient(TranslatorOptions.Builder().setSourceLanguage("ru").setTargetLanguage(lang).build())
        try{
            val labels=withContext(Dispatchers.IO){
                val json=org.json.JSONArray(ctx.assets.open("lang/labels.json").bufferedReader().use{it.readText()})
                List(json.length()){json.getString(it)}
            }.filter{it==tr(it)}
            if(labels.isNotEmpty()){
                progress=tr("Перевод…")
                client.downloadModelIfNeeded().awaitLabel()
                val prefs=ctx.getSharedPreferences("ui_labels_1_"+lang,0)
                for((n,batch) in labels.chunked(20).withIndex()){
                    currentCoroutineContext().ensureActive()
                    if(lang!=UiLanguage.current)return
                    val edit=prefs.edit()
                    batch.forEach{key->
                        val translated=client.translate(key.trim()).awaitLabel()
                        if(translated.isNotBlank() && translated!=key.trim())
                            edit.putString(key,key.takeWhile{it.isWhitespace()}+translated+key.takeLastWhile{it.isWhitespace()})
                    }
                    edit.apply()
                    progress=minOf((n+1)*20,labels.size).toString()+" / "+labels.size
                }
            }
            progress=tr("Готово")
        }finally{
            client.close()
            UiLanguage.load(ctx)
        }
    }
    @Composable fun ButtonForLabels(){
        val lang=UiLanguage.current
        if(lang=="ru")return
        val ctx=LocalContext.current.applicationContext
        TextButton(onClick={
            if(job?.isActive==true){job?.cancel();progress=""}
            else job=scope.launch{
                active=true
                try{fill(ctx,lang)}
                catch(e:CancellationException){throw e}
                catch(e:Exception){progress=tr("Повторить перевод")}
                finally{active=false}
            }
        }){Text(if(active)tr("Отмена")+"  "+progress else tr("Загрузить машинный перевод меню")+"  "+progress)}
    }
}
