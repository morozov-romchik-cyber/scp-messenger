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
    fun extras()=org.json.JSONObject(prefs.getString("extras","{}")?:"{}")
    fun saveExtras(j:org.json.JSONObject){prefs.edit().putString("extras",j.toString()).apply()}
    fun registered(time:Long){
        if(time>0 && !extras().has("joined"))saveExtras(extras().put("joined",time))
    }
    fun publicProfile(username:String,points:Long=0): org.json.JSONObject {
        val extra=extras()
        extra.remove("earned")
        extra.remove("track");extra.remove("sample")
        if(extra.optBoolean("display",true))extra.put("earned",awards.count{it.first<=points})
        extra.remove("display");extra.remove("music")
        val privacy=context.getSharedPreferences("scp_presence_"+id,0)
        if(!active246(privacy)){extra.remove("rgb996");extra.remove("gradient108")}
        if(privacy.getInt("birthVisible",1)==0)extra.put("birthday",privacy.getString("birth",""))
        else extra.remove("birthday")
        extra.put("division",privacy.getInt("division",0))
        extra.put("uniform",privacy.getInt("uniform",0))
        extra.put("serial",privacy.getLong("serial",0L))
        val hide=privacy.getInt("photos",0)==1
        if(hide){extra.remove("banner");extra.remove("second");extra.remove("portraitLoop");extra.remove("coverLoop")}
        val image=(if(hide)null else loadAvatar())?.let { bmp ->
            val scaled=Bitmap.createScaledBitmap(bmp,192,192,true)
            ByteArrayOutputStream().use { out -> check(scaled.compress(Bitmap.CompressFormat.JPEG,60,out)); android.util.Base64.encodeToString(out.toByteArray(),android.util.Base64.NO_WRAP) }
        }.orEmpty()
        return org.json.JSONObject().put("username",username).put("name",name(username)).put("description",if(privacy.getInt("bio",0)==1)"" else description()).put("avatar",image).put("showcase",extra)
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


// Display only. Never use these cached fields to authorize actions.
internal data class MemberCard(val role:String,val badge:String,val clearance:Int,val online:Boolean?,val at:Long,val review:Boolean=false,val premiumEnd:Long=0,val premiumMark:Int=0,val concealed:Boolean=false)
private val premiumFrames=mutableStateMapOf<String,Long>()
private val cards=android.util.LruCache<String,MemberCard>(128)

@Composable internal fun ChatAvatar(store:LocalStore,session:RelaySession,peer:TrustedPeer,live:PublicProfile?,size:Int,fetch:Boolean=true){
    val cached by produceState<PublicProfile?>(null,session.uid,peer.id){
        value=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){store.cachedProfile(peer)}
        if(fetch && live==null)session.avatar(peer.id)
    }
    val photo=(live?:cached)?.bitmap
    val member246=premiumFrames[peer.id]
    val portrait:@Composable ()->Unit={
    if(photo!=null || (live?:cached)?.showcase?.second!=null || (live?:cached)?.showcase?.portraitLoop!=null)Portrait(photo,(live?:cached)?.showcase,size)
    else Box(Modifier.size(size.dp).clip(CircleShape).background(Color(0xff282828)),contentAlignment=Alignment.Center){
        Text(peer.username.take(2).uppercase(),fontWeight=FontWeight.Bold,color=Color.White,fontSize=(size/3).sp)
    }
    }
    if((member246?:0L)>System.currentTimeMillis())Frame246(size,portrait) else portrait()
}

@Composable internal fun rememberMemberCard(uid:String,username:String,peerId:String,initial:DirectoryEntry?=null):MemberCard?{
    val key="$uid/$peerId/$badgeRefresh"
    var card by remember(key){mutableStateOf(cards.get(key)?.takeIf{android.os.SystemClock.elapsedRealtime()-it.at<45000})}
    LaunchedEffect(key,badgeRefresh){
        while(true){
            val cached=cards.get(key)
            val age=android.os.SystemClock.elapsedRealtime()-(cached?.at?:0L)
            if(cached==null || age>=45000){
                if(!MessageAlerts.resumed){kotlinx.coroutines.delay(1000);continue}
                if(MessageAlerts.resumed){
                    val value=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){
                        runCatching{
                            val r=personnel(uid,peerId,"member")
                            MemberCard(r.getString("role"),r.optString("badge").take(24),r.getInt("clearance").coerceIn(1,5),if(r.has("online"))r.getBoolean("online") else null,android.os.SystemClock.elapsedRealtime(),r.optBoolean("review"),r.optLong("premiumEnd"),r.optInt("premiumMark"),r.optBoolean("presenceHidden"))
                        }.getOrNull() ?: runCatching {
                            val entry=initial?:DirectoryClient().lookup(username)
                            entry?.takeIf{it.fingerprint==peerId && (it.role!=null || it.badge.isNotBlank())}?.let{
                                MemberCard(it.role.orEmpty(),it.badge,it.clearance,null,android.os.SystemClock.elapsedRealtime())
                            }
                        }.getOrNull()
                    }
                    if(value!=null){
                        cards.put(key,value);card=value
                        if(value.premiumEnd>System.currentTimeMillis())premiumFrames[peerId]=value.premiumEnd else premiumFrames.remove(peerId)
                    }
                    else card=card?.copy(online=null)
                }
                kotlinx.coroutines.delay(45000)
            }else{
                card=cached
                kotlinx.coroutines.delay(45000-age)
            }
        }
    }
    return card
}

@Composable internal fun MemberStatus(uid:String,username:String,peerId:String,near:Boolean=false,
    note:String?=null,compact:Boolean=false,initial:DirectoryEntry?=null,header:Boolean=false,profileView:Boolean=false) {
    val member=rememberMemberCard(uid,username,peerId,initial)
    val role=member?.role?:initial?.role.orEmpty()
    val title=member?.badge?:initial?.badge.orEmpty()
    val level=member?.clearance?:initial?.clearance
    if(role.isNotBlank() || title.isNotBlank()){
        if(compact){
            RolePlate(role,title)
        }else{
            RolePlate(role,title)
            if(!header)Text(tr("ДОПУСК")+" L"+level,color=Color.LightGray,fontSize=11.sp,fontFamily=FontFamily.Monospace)
        }
    }
    PremiumBadge994(member?.premiumEnd?:0L,member?.premiumMark?:0)
    if(member?.concealed==true)return
    if(profileView && member?.review==true)ProfileReview(uid,peerId)
    val online=near || member?.online==true
    Text(note?:when{online->tr("В сети");member?.online==false->tr("Не в сети");else->tr("Статус неизвестен")},
        color=if(online)Color.White else Color.LightGray,fontSize=12.sp)
}
