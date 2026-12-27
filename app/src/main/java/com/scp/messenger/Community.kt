package com.scp.messenger

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream

internal fun thumbnail(ctx:android.content.Context,uri:android.net.Uri,cover:Boolean=false):String{
    val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
    fun decode()=ctx.contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,opts)}
    decode()
    require(opts.outWidth>0 && opts.outHeight>0)
    opts.inJustDecodeBounds=false
    opts.inSampleSize=1
    while(maxOf(opts.outWidth,opts.outHeight)/opts.inSampleSize>768)opts.inSampleSize*=2
    val src=checkNotNull(decode())
    val side=minOf(src.width,src.height)
    val w=if(cover)minOf(src.width,src.height*3) else side
    val h=if(cover)maxOf(1,w/3) else side
    val square=Bitmap.createBitmap(src,(src.width-w)/2,(src.height-h)/2,w,h)
    for(size in (if(cover)listOf(384,288,192,128) else listOf(128,96,64))){
        val img=Bitmap.createScaledBitmap(square,size,if(cover)size/3 else size,true)
        for(quality in listOf(82,60,40)){
            val out=ByteArrayOutputStream()
            check(img.compress(Bitmap.CompressFormat.JPEG,quality,out))
            if(out.size()<=6000)return Base64.encodeToString(out.toByteArray(),Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        }
    }
    error("Размер")
}

@Composable internal fun CommunityAvatar(data:String,size:Int=44,cover:Boolean=false){
    val picture=remember(data){
        runCatching{
            require(data.length in 1..8000)
            val bytes=Base64.decode(data,Base64.URL_SAFE or Base64.NO_WRAP)
            val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
            require(bounds.outWidth in 1..(if(cover)384 else 128) && bounds.outHeight in 1..128)
            BitmapFactory.decodeByteArray(bytes,0,bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
    if(cover){
        if(picture!=null)androidx.compose.foundation.Image(picture,"Обложка",Modifier.fillMaxWidth().aspectRatio(3f),contentScale=androidx.compose.ui.layout.ContentScale.Crop)
    }else ProfileAvatar(picture,Modifier.size(size.dp))
}

@Composable internal fun CommunityEditor(avatar:String,title:String?,enabled:Boolean,save:(String,String)->Unit){
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var image by remember(avatar){mutableStateOf(avatar)}
    var name by remember(title){mutableStateOf(title.orEmpty())}
    var processing by remember{mutableStateOf(false)}
    var failed by remember{mutableStateOf(false)}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){uri->
        if(uri!=null)scope.launch{
            processing=true
            failed=false
            runCatching{withContext(Dispatchers.IO){thumbnail(ctx,uri)}}.onSuccess{image=it}.onFailure{failed=true}
            processing=false
        }
    }
    CommunityAvatar(image,84)
    OutlinedButton(enabled=enabled && !processing,onClick={picker.launch("image/*")}){Text(tr("Изменить аватар"))}
    if(image.isNotEmpty())TextButton(enabled=enabled && !processing,onClick={image=""}){Text(tr("Убрать аватар"))}
    if(failed)Text(tr("Не удалось открыть изображение"))
    if(title!=null)OutlinedTextField(name,{name=it.filterNot{c->c.isISOControl()}.take(48)},singleLine=true,label={Text(tr("Название группы"))},enabled=enabled)
    if(image!=avatar || name.trim()!=title.orEmpty())Button(enabled=enabled && !processing && (title==null || name.isNotBlank()),onClick={save(name.trim(),image)}){Text(tr("Сохранить изменения"))}
}

internal fun postImage(ctx:android.content.Context,uri:android.net.Uri):String{
    val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
    fun decode()=ctx.contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,opts)}
    decode()
    require(opts.outWidth>0 && opts.outHeight>0)
    opts.inJustDecodeBounds=false
    opts.inSampleSize=1
    while(maxOf(opts.outWidth,opts.outHeight)/opts.inSampleSize>1536)opts.inSampleSize*=2
    val original=checkNotNull(decode())
    for(edge in listOf(960,720,512,320)){
        val ratio=minOf(1f,edge.toFloat()/maxOf(original.width,original.height))
        val image=Bitmap.createScaledBitmap(original,maxOf(1,(original.width*ratio).toInt()),maxOf(1,(original.height*ratio).toInt()),true)
        for(quality in listOf(86,68,48)){
            val buffer=ByteArrayOutputStream()
            check(image.compress(Bitmap.CompressFormat.JPEG,quality,buffer))
            if(buffer.size()<=45000)return Base64.encodeToString(buffer.toByteArray(),Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        }
    }
    error("Не удалось сжать фото")
}

@Composable internal fun PostCover(uid:String,id:String,draft:String="",modifier:Modifier=Modifier){
    var retry by remember(id){mutableIntStateOf(0)}
    var error by remember(id,retry,draft){mutableStateOf(false)}
    val image by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null,id,draft,retry){
        value=null
        val decoded=withContext(Dispatchers.IO){
            runCatching{
                val data=draft.ifEmpty{personnel(uid,null,"cover:$id").getString("image")}
                val bytes=Base64.decode(data,Base64.URL_SAFE or Base64.NO_WRAP)
                val options=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                BitmapFactory.decodeByteArray(bytes,0,bytes.size,options)
                require(options.outWidth in 1..960 && options.outHeight in 1..960)
                checkNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size)).asImageBitmap()
            }.getOrNull()
        }
        error=decoded==null
        value=decoded
    }
    val photo=image
    if(photo!=null)androidx.compose.foundation.Image(photo,"Фото публикации",
        modifier.fillMaxWidth().aspectRatio((photo.width.toFloat()/photo.height).coerceIn(0.65f,3.5f)),
        contentScale=androidx.compose.ui.layout.ContentScale.Fit)
    else if(error)TextButton(onClick={retry++}){Text(tr("Загрузить фото повторно"))}
    else LinearProgressIndicator(Modifier.fillMaxWidth())
}
