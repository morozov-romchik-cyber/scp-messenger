package com.scp.messenger

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.AtomicFile
import java.io.File
import java.util.UUID
import java.io.ByteArrayOutputStream
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Appearance is separate from authentication and role assignment. */
internal class ProfileAppearance(private val context: Context,accountId: String) {
    private val id=UUID.fromString(accountId).toString()
    private val prefs=context.getSharedPreferences("scp_profile_appearance_"+id,Context.MODE_PRIVATE)
    private val avatar=AtomicFile(File(context.filesDir,"scp_avatar_"+id+".png"))

    fun name(fallback: String): String = prefs.getString("display_name",null)?.takeIf{it.isNotBlank()} ?: fallback
    fun saveName(value: String) {
        require(value.isNotBlank() && value.length<=48 && value.none{it.isISOControl()})
        check(prefs.edit().putString("display_name",value.trim()).commit())
    }

    fun description(): String = prefs.getString("description","").orEmpty()
    fun saveDescription(value:String) { require(value.length<=300 && value.none{it.isISOControl() && it!='\n'});check(prefs.edit().putString("description",value).commit()) }
    fun publicProfile(username:String): org.json.JSONObject {
        val image=loadAvatar()?.let { bmp ->
            val scaled=Bitmap.createScaledBitmap(bmp,192,192,true)
            ByteArrayOutputStream().use { out -> check(scaled.compress(Bitmap.CompressFormat.JPEG,75,out)); android.util.Base64.encodeToString(out.toByteArray(),android.util.Base64.NO_WRAP) }
        }.orEmpty()
        return org.json.JSONObject().put("username",username).put("name",name(username)).put("description",description()).put("avatar",image)
    }
    fun loadAvatar(): Bitmap? = if(avatar.baseFile.exists()) avatar.openRead().use{BitmapFactory.decodeStream(it)} else null

    fun saveAvatar(uri: Uri): Bitmap {
        require(uri.scheme=="content")
        val bytes=context.contentResolver.openInputStream(uri)?.use { input ->
            val out=ByteArrayOutputStream()
            val buffer=ByteArray(32768)
            while(true) {
                val n=input.read(buffer)
                if(n<0) break
                require(out.size()+n<=32*1024*1024) { "Изображение слишком большое" }
                out.write(buffer,0,n)
            }
            out.toByteArray()
        } ?: error("Изображение недоступно")
        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
        require(bounds.outWidth>0 && bounds.outHeight>0)
        var sample=1
        while(maxOf(bounds.outWidth,bounds.outHeight)/sample>2048) sample*=2
        val decoded=BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=sample;inPreferredConfig=Bitmap.Config.ARGB_8888}) ?: error("Изображение недоступно")
        val side=minOf(decoded.width,decoded.height)
        val crop=Bitmap.createBitmap(decoded,(decoded.width-side)/2,(decoded.height-side)/2,side,side)
        val size=minOf(side,512)
        val result=Bitmap.createScaledBitmap(crop,size,size,true)
        val output=avatar.startWrite()
        try {
            check(result.compress(Bitmap.CompressFormat.PNG,100,output))
            avatar.finishWrite(output)
        } catch(e: Exception) { avatar.failWrite(output);throw e }
        return result
    }

    fun clearAvatar() { avatar.delete();check(!avatar.baseFile.exists()) }
}

@Composable
internal fun ProfileAvatar(bitmap: ImageBitmap?,modifier: Modifier=Modifier) {
    Box(modifier.clip(CircleShape).background(Color.Black).border(1.dp,Color.White,CircleShape),contentAlignment=Alignment.Center) {
        if(bitmap!=null) Image(bitmap,tr("Аватар пользователя"),modifier=Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
        else Icon(painterResource(R.drawable.scp_logo),"SCP",tint=Color.White,modifier=Modifier.fillMaxSize(.68f))
    }
}

@Composable
internal fun RolePlate(role: String,custom:String="") {
    val label=if(custom.isNotBlank())custom else when(role.lowercase(java.util.Locale.ROOT)) {
        "sysadmin","system_admin" -> "SYSADMIN"
        "admin" -> "ADMIN"
        "moderator","mod" -> "MODERATOR"
        "helper" -> "HELPER"
        "user" -> "USER"
        else -> null
    } ?: return
    val transition=rememberInfiniteTransition(label="role-z")
    // Rotate in the screen plane, gently so the role remains readable.
    val angle by transition.animateFloat(initialValue=-3f,targetValue=3f,
        animationSpec=infiniteRepeatable(tween(1500,easing=FastOutSlowInEasing),RepeatMode.Reverse),label="z-angle")
    Box(Modifier.padding(vertical=4.dp).graphicsLayer{rotationZ=angle}
        .background(Color.Black,RoundedCornerShape(4.dp)).border(1.dp,Color.White,RoundedCornerShape(4.dp))
        .padding(horizontal=10.dp,vertical=5.dp),contentAlignment=Alignment.Center) {
        Text(label,color=Color.White,fontFamily=FontFamily.Monospace,fontWeight=FontWeight.Bold,fontSize=11.sp,letterSpacing=1.sp)
    }
}


// A card's self-reported name or role never grants a directory privilege.
@Composable
internal fun DirectoryPlate(username:String, peerId:String, compact:Boolean=false) {
    var record by remember(username,peerId) { mutableStateOf<DirectoryEntry?>(null) }
    LaunchedEffect(username,peerId) {
        record=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { DirectoryClient().lookup(username) }.getOrNull()?.takeIf { it.fingerprint==peerId }
        }
    }
    val member=record ?: return
    val role=member.role.orEmpty()
    if(member.badge.isBlank() && (role.isBlank() || (compact && role=="user")))return
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        RolePlate(role,member.badge)
        if (!compact) Text("ДОПУСК L"+member.clearance,color=Color.LightGray,fontSize=11.sp,fontFamily=FontFamily.Monospace)
    }
}
