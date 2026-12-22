package com.scp.messenger

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.*
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream

private fun audioExcerpt(ctx:Context,uri:Uri):String{
    val ex=MediaExtractor()
    try{
        ex.setDataSource(ctx,uri,null)
        val i=(0 until ex.trackCount).first{ex.getTrackFormat(it).getString("mime")?.startsWith("audio/")==true}
        ex.selectTrack(i)
        val format=ex.getTrackFormat(i)
        val codec=MediaCodec.createDecoderByType(format.getString("mime")!!)
        try{
            codec.configure(format,null,null,0)
            codec.start()
            val out=ByteArrayOutputStream()
            val info=MediaCodec.BufferInfo()
            var done=false
            var phase=0
            val stop=android.os.SystemClock.elapsedRealtime()+6000
            while(out.size()<24000 && android.os.SystemClock.elapsedRealtime()<stop){
                val input=if(done)-1 else codec.dequeueInputBuffer(5000)
                if(input>=0){
                    val n=ex.readSampleData(codec.getInputBuffer(input)!!,0)
                    done=n<0
                    codec.queueInputBuffer(input,0,n.coerceAtLeast(0),ex.sampleTime.coerceAtLeast(0),if(done)MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    if(!done)ex.advance()
                }
                val index=codec.dequeueOutputBuffer(info,5000)
                if(index<0)continue
                val f=codec.outputFormat
                val rate=f.getInteger("sample-rate")
                val channels=f.getInteger("channel-count")
                require(rate>=8000 && channels in 1..8)
                val b=codec.getOutputBuffer(index)!!.order(java.nio.ByteOrder.nativeOrder())
                while(b.remaining()>=2*channels && out.size()<24000){
                    var sum=0
                    repeat(channels){sum+=b.short.toInt()}
                    phase+=8000
                    if(phase>=rate){phase-=rate;out.write((sum/channels shr 8)+128)}
                }
                codec.releaseOutputBuffer(index,false)
                if((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)break
            }
            require(out.size()>800)
            return Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP)
        }finally{codec.release()}
    }finally{ex.release()}
}

@Composable internal fun MyTrack(sample:String,url:String){
    var play by remember(sample){mutableStateOf(false)}
    if(sample.isNotBlank())OutlinedButton(onClick={play=!play}){Text(if(play)"■  Остановить" else "▶  Музыка профиля")}
    if(url.isNotBlank()){
        val open=OpenAddress.current
        TextButton(onClick={open(url)}){Text("Полный трек ↗")}
    }
    if(play)LaunchedEffect(sample){
        try{
            withContext(Dispatchers.IO){
                val bytes=Base64.decode(sample,Base64.NO_WRAP)
                require(bytes.size in 800..24000)
                val player=AudioTrack.Builder().setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_8BIT).setSampleRate(8000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()).setBufferSizeInBytes(bytes.size).setTransferMode(AudioTrack.MODE_STATIC).build()
                try{
                    check(player.write(bytes,0,bytes.size)==bytes.size)
                    player.play()
                    delay(bytes.size/8L+150)
                }finally{player.release()}
            }
        }catch(e:CancellationException){throw e}catch(_:Exception){}finally{play=false}
    }
}

@Composable internal fun PickTrack(sample:String,url:String,save:(String,String)->Unit){
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var value by remember{mutableStateOf(url)}
    var busy by remember{mutableStateOf(false)}
    val pick=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){uri->
        if(uri!=null)scope.launch{
            busy=true
            try{save("sample",withContext(Dispatchers.IO){audioExcerpt(ctx,uri)})}
            catch(_:Exception){android.widget.Toast.makeText(ctx,"Не удалось прочитать трек",0).show()}
            finally{busy=false}
        }
    }
    Text("Контакты услышат первые 3 секунды по нажатию.",fontSize=12.sp)
    OutlinedButton(enabled=!busy,onClick={pick.launch("audio/*")}){Text(if(busy)"Подготовка…" else "Выбрать свою музыку")}
    if(sample.isNotEmpty())TextButton(onClick={save("sample","")}){Text("Убрать фрагмент")}
    OutlinedTextField(value,{value=it.trim().take(512)},singleLine=true,label={Text("Ссылка на полный трек · HTTPS")})
    if(value!=url)TextButton(enabled=value.isEmpty() || (value.startsWith("https://") && !Uri.parse(value).host.isNullOrBlank()),onClick={save("track",value)}){Text(if(value.isEmpty())"Удалить ссылку" else "Сохранить ссылку")}
}

internal fun isArt(s:String)=s.startsWith("[scp-art:") && s.length<=16384
private fun encodeArt(ctx:Context,uris:List<Uri>,round:Boolean):String{
    val frames=uris.map{uri->
        val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        fun load()=ctx.contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,opts)}
        load()
        require(opts.outWidth>0 && opts.outHeight>0)
        opts.inJustDecodeBounds=false
        while(maxOf(opts.outWidth,opts.outHeight)/opts.inSampleSize.coerceAtLeast(1)>768)opts.inSampleSize=opts.inSampleSize.coerceAtLeast(1)*2
        val bmp=checkNotNull(load())
        val n=minOf(bmp.width,bmp.height)
        val crop=Bitmap.createBitmap(bmp,(bmp.width-n)/2,(bmp.height-n)/2,n,n)
        for(size in listOf(224,160,112,80,56,40)){
            val output=ByteArrayOutputStream()
            Bitmap.createScaledBitmap(crop,size,size,true).compress(Bitmap.CompressFormat.WEBP,76,output)
            if(output.size() in 1..(6030/uris.size))return@map Base64.encodeToString(output.toByteArray(),Base64.NO_WRAP)
        }
        error("Размер")
    }
    return "[scp-art:"+(if(round)"o" else "s")+"]"+frames.joinToString(".")
}

@Composable internal fun StickerArt(raw:String,size:Int){
    val frames by produceState(emptyList<ImageBitmap>(),raw){
        value=withContext(Dispatchers.Default){runCatching{
            val parts=raw.substringAfter("]").split('.',limit=7)
            require(parts.size in 1..6)
            parts.map{
                val b=Base64.decode(it,Base64.NO_WRAP)
                val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                BitmapFactory.decodeByteArray(b,0,b.size,opts)
                require(opts.outWidth in 1..224 && opts.outHeight==opts.outWidth)
                checkNotNull(BitmapFactory.decodeByteArray(b,0,b.size)).asImageBitmap()
            }
        }.getOrDefault(emptyList())}
    }
    var index by remember(raw){mutableIntStateOf(0)}
    val animate=LocalChatLook.current.stickers
    LaunchedEffect(frames,animate){while(animate && frames.size>1){delay(330);index=(index+1)%frames.size}}
    val shape=if(raw.startsWith("[scp-art:o]"))CircleShape else RoundedCornerShape(12.dp)
    Box(Modifier.size(size.dp).clip(shape),contentAlignment=Alignment.Center){
        frames.getOrNull(index)?.let{Image(it,"Стикер",Modifier.fillMaxSize())}?:Text("◇")
    }
}
@Composable internal fun StickerMaker(uid:String,send:(String)->Unit){
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    val prefs=remember(uid){ctx.getSharedPreferences("stickers-$uid",0)}
    var names by remember(uid){mutableStateOf(prefs.getStringSet("sets",emptySet()).orEmpty().sorted())}
    var active by remember(uid){mutableStateOf("Мои")}
    var title by remember(uid){mutableStateOf("")}
    val packKey=if(active=="Мои")"pack" else "set-$active"
    var pack by remember(uid,packKey){mutableStateOf(prefs.getStringSet(packKey,emptySet()).orEmpty().toList())}
    Row(Modifier.horizontalScroll(rememberScrollState())){
        (listOf("Мои")+names).forEach{n->FilterChip(active==n,{active=n},{Text(n)})}
    }
    Row(verticalAlignment=Alignment.CenterVertically){
        OutlinedTextField(title,{title=it.take(24)},Modifier.weight(1f),singleLine=true,label={Text("Новый набор")})
        TextButton(enabled=title.isNotBlank() && title.trim()!="Мои" && title.trim() !in names,onClick={
            active=title.trim();names=names+active;title=""
            prefs.edit().putStringSet("sets",names.toSet()).apply()
        }){Text("Создать")}
    }
    var preview by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var round by remember{mutableStateOf(true)}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()){files->
        if(files.isNotEmpty())scope.launch{
            busy=true
            try{preview=withContext(Dispatchers.IO){encodeArt(ctx,files.take(6),round)}}
            catch(_:Exception){android.widget.Toast.makeText(ctx,"Не удалось создать стикер",0).show()}
            finally{busy=false}
        }
    }
    fun update(list:List<String>){pack=list;prefs.edit().putStringSet(packKey,list.toSet()).apply()}
    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
        for(circle in listOf(true,false))FilterChip(round==circle,{
            round=circle
            if(preview.isNotEmpty())preview="[scp-art:"+(if(circle)"o" else "s")+"]"+preview.substringAfter("]")
        },{Text(if(circle)"Круг" else "Квадрат")})
    }
    Text("Одно фото или до 6 кадров для анимации",fontSize=12.sp)
    OutlinedButton(enabled=!busy,onClick={picker.launch("image/*")}){Text(if(busy)"Подготовка…" else "+ Создать стикер")}
    if(preview.isNotEmpty()){
        StickerArt(preview,128)
        Button(onClick={update((listOf(preview)+pack).distinct());preview=""}){Text("Добавить в «$active»")}
    }
    Row(Modifier.horizontalScroll(rememberScrollState())){
        pack.forEach{raw->key(raw){
            Column{
                Box(Modifier.clickable{send(raw)}){StickerArt(raw,76)}
                TextButton(onClick={update(pack-raw)}){Text("Убрать",fontSize=11.sp)}
            }
        }}
    }
}
