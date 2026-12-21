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

private fun thumbnail(ctx:android.content.Context,uri:android.net.Uri):String{
    val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
    fun decode()=ctx.contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,opts)}
    decode()
    require(opts.outWidth>0 && opts.outHeight>0)
    opts.inJustDecodeBounds=false
    opts.inSampleSize=1
    while(maxOf(opts.outWidth,opts.outHeight)/opts.inSampleSize>768)opts.inSampleSize*=2
    val src=checkNotNull(decode())
    val side=minOf(src.width,src.height)
    val square=Bitmap.createBitmap(src,(src.width-side)/2,(src.height-side)/2,side,side)
    for(size in listOf(128,96,64)){
        val img=Bitmap.createScaledBitmap(square,size,size,true)
        for(quality in listOf(82,60,40)){
            val out=ByteArrayOutputStream()
            check(img.compress(Bitmap.CompressFormat.JPEG,quality,out))
            if(out.size()<=6000)return Base64.encodeToString(out.toByteArray(),Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        }
    }
    error("Размер")
}

@Composable internal fun CommunityAvatar(data:String,size:Int=44){
    val picture=remember(data){
        runCatching{
            require(data.length in 1..8000)
            val bytes=Base64.decode(data,Base64.URL_SAFE or Base64.NO_WRAP)
            val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
            require(bounds.outWidth in 1..128 && bounds.outHeight in 1..128)
            BitmapFactory.decodeByteArray(bytes,0,bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
    ProfileAvatar(picture,Modifier.size(size.dp))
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
    OutlinedButton(enabled=enabled && !processing,onClick={picker.launch("image/*")}){Text("Изменить аватар")}
    if(image.isNotEmpty())TextButton(enabled=enabled && !processing,onClick={image=""}){Text("Убрать аватар")}
    if(failed)Text("Не удалось открыть изображение")
    if(title!=null)OutlinedTextField(name,{name=it.filterNot{c->c.isISOControl()}.take(48)},singleLine=true,label={Text("Название группы")},enabled=enabled)
    if(image!=avatar || name.trim()!=title.orEmpty())Button(enabled=enabled && !processing && (title==null || name.isNotBlank()),onClick={save(name.trim(),image)}){Text("Сохранить изменения")}
}
