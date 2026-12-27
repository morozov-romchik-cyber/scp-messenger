package com.scp.messenger

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import org.json.JSONObject
import kotlin.math.*

internal data class Parcel991(val title:String,val icon:String,val from:String,val stamp:Long,
    val number:String="",val amount:Long=0,val source:String="",val gift:Boolean=false,val premiumUntil:Long=0,val helper:Boolean=false)

internal fun receipt991(row:JSONObject):Parcel991? {
    val stamp=row.optLong("stamp")
    val source=row.optString("source")
    if(row.has("design")){
        val design=row.optInt("design")-1
        val name=relics245.getOrNull(design)?:return null
        val sender=row.optString("username").takeIf{!row.isNull("username") && valid245(it)}
        return Parcel991(name.substringAfter(" "),listOf("💎","🌟","🧬")[design],sender?.let{"@$it"}?:"Фонд SCP",
            stamp,row.optString("serial"),source=source)
    }
    val amount=row.optLong("amount")
    if(amount<=0)return null
    val label=row.optString("label")
    return Parcel991("+$amount SC","",if(label.startsWith("От @"))label.removePrefix("От ") else label,
        stamp,row.optString("operation"),amount,source)
}

internal class Inbox991 {
    private var last=-60000L
    private var rows=emptyList<Parcel991>()
    suspend fun read(uid:String):List<Parcel991>{
        val now=android.os.SystemClock.elapsedRealtime()
        if(now-last<60000)return rows
        val fresh=try { withContext(Dispatchers.IO){
            listOf("history","collection").flatMap { query->
                val items=personnel(uid,null,"ledger:$query:0").getJSONArray("items")
                (0 until items.length()).mapNotNull{receipt991(items.getJSONObject(it))}
            }
        } } catch(e:CancellationException){throw e}
        catch(e:Exception){last=now;return rows}
        last=now
        rows=fresh
        return rows
    }
}

@Composable internal fun chatParcels991(cache:Inbox991,uid:String,peer:String,name:String,active:Boolean):List<Parcel991>{
    var matches by remember(uid,peer){mutableStateOf(emptyList<Parcel991>())}
    LaunchedEffect(uid,peer,active,name){
        if(!active || peer==FAVORITES_ID)return@LaunchedEffect
        while(isActive){
            try {
                matches=cache.read(uid).filter {
                    if(it.source.isNotBlank())it.source==peer
                    else it.from.startsWith("@") && handle245(it.from)==handle245(name)
                }.sortedBy{it.stamp}
            }catch(e:CancellationException){throw e}catch(_:Exception){ /* Wallet remains available on its own screen. */ }
            delay(60000)
        }
    }
    return matches
}

private val gold991=Color(0xffffce57)
@Composable private fun Reveal991(parcel:Parcel991){
    val motion=LocalChatLook.current.motion && !LocalLite500.current
    val progress=remember(parcel,motion){Animatable(if(motion)0f else 1f)}
    LaunchedEffect(progress){if(motion)progress.animateTo(1f,tween(1450,easing=LinearEasing))}
    val cash=parcel.amount>0
    Box(Modifier.size(154.dp),contentAlignment=Alignment.Center){
        Canvas(Modifier.fillMaxSize()){
            val t=progress.value
            val lift=((t-.23f)*2.3f).coerceIn(0f,1f)
            val rise=1f-(1f-lift).pow(3)
            val pulse=sin(PI*lift).toFloat()
            val accent=if(cash)Color(0xffa9ef49) else Color(0xffb7a2ff)
            scale(size.width/160f,size.height/160f,Offset.Zero){
                val focus=Offset(80f,94f-48f*rise-6f*pulse)
                drawCircle(Brush.radialGradient(listOf(gold991.copy(alpha=.35f),Color.Transparent),focus,66f),66f,focus)
                for(i in 0..15){
                    val a=i*2.4f
                    val r=20f+rise*(35+i%4*4)+pulse*12f
                    val c=Offset(80f+cos(a)*r,70f+sin(a)*r)
                    val ink=(if(i%2==0)gold991 else accent).copy(alpha=rise*(.45f+.5f*pulse))
                    val w=1.6f+i%3+pulse*2
                    drawLine(ink,c-Offset(w,0f),c+Offset(w,0f),1.6f)
                    drawLine(ink,c-Offset(0f,w),c+Offset(0f,w),1.6f)
                }
                fun panel(x:Float,y:Float,w:Float,h:Float,top:Color,bottom:Color){
                    drawRoundRect(Brush.verticalGradient(listOf(top,bottom),y,y+h),Offset(x,y),Size(w,h),CornerRadius(5f))
                }
                val amber=Color(0xffe48412)
                val shadow=if(cash)Color(0xff418c19) else Color(0xff5842bf)
                rotate(if(t<.23f)sin(t*56f)*5f else 0f,Offset(80f,128f)){
                    panel(39f,89f,82f,54f,accent,shadow)
                    panel(69f,89f,22f,54f,gold991,amber)
                    drawOval(Color(0xff231f31),Offset(39f,84f),Size(82f,15f))
                    if(cash && rise>0f)scale(rise+pulse*.11f,rise+pulse*.11f,focus){
                        drawCircle(amber,29f,focus+Offset(0f,3f))
                        drawCircle(Brush.linearGradient(listOf(Color(0xfffff6b6),gold991,amber),focus-Offset(19f,25f),focus+Offset(19f,25f)),29f,focus)
                        drawCircle(Color(0xfffff3b0),25f,focus,style=Stroke(2f))
                        drawContext.canvas.nativeCanvas.drawText("SC",focus.x,focus.y+7f,android.graphics.Paint(1).apply{
                            color=0xff763807.toInt();textSize=21f;isFakeBoldText=true;textAlign=android.graphics.Paint.Align.CENTER
                        })
                    }
                    translate(0f,-rise*55f){
                        rotate(-24f*rise,Offset(80f,85f)){
                            val alpha=1f-rise
                            if(alpha>0f){
                                panel(34f,76f,92f,24f,accent.copy(alpha=alpha),shadow.copy(alpha=alpha))
                                panel(69f,76f,22f,24f,gold991.copy(alpha=alpha),amber.copy(alpha=alpha))
                                for(side in listOf(-1,1))rotate(side*26f,Offset(80f,74f)){
                                    drawOval(gold991.copy(alpha=alpha),Offset(65f+side*17f,65f),Size(30f,16f),style=Stroke(6f))
                                }
                            }
                        }
                    }
                    if(rise>0f)for(side in listOf(-1,1))rotate(-side*22f*rise,Offset(80f,92f)){
                        panel(if(side<0)29f else 80f,91f,51f,15f*rise,accent,shadow)
                    }
                }
            }
        }
        if(!cash)Text(parcel.icon,fontSize=49.sp,lineHeight=60.sp,modifier=Modifier.graphicsLayer{
            val f=((progress.value-.23f)*2.3f).coerceIn(0f,1f)
            alpha=f;scaleX=f+.24f*sin(PI*f).toFloat();scaleY=scaleX
            translationY=(16f-50f*f-14f*sin(PI*f).toFloat()).dp.toPx()
            rotationZ=12f*sin(2*PI*f).toFloat()
        })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun ParcelCard991(parcel:Parcel991,enabled:Boolean=true){
    var open by remember(parcel){mutableStateOf(false)}
    val accent=if(parcel.amount>0)Color(0xff98edac) else Color(0xffd0c4ff)
    val sub=if(parcel.premiumUntil>0)"Premium до "+date245(parcel.premiumUntil) else if(parcel.amount>0)"Зачислено на баланс SCP Credits" else if(parcel.gift)"Подарок Фонда" else "В вашей коллекции"
    val ctx=LocalContext.current
    Box(Modifier.fillMaxWidth().padding(vertical=7.dp),contentAlignment=Alignment.Center){
        Column(Modifier.widthIn(max=276.dp).fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xff292b34),Color(0xff191a20))),RoundedCornerShape(24.dp)).padding(14.dp),
            horizontalAlignment=Alignment.CenterHorizontally){
            Text(parcel.from+"  ·  "+date245(parcel.stamp),color=Color.LightGray,fontSize=12.sp,textAlign=TextAlign.Center)
            Reveal991(parcel)
            Text(parcel.title,fontSize=21.sp,fontWeight=FontWeight.Bold,color=accent,textAlign=TextAlign.Center)
            Text(sub,Modifier.padding(vertical=6.dp),fontSize=14.sp,color=Color.White,textAlign=TextAlign.Center)
            if(enabled)TextButton(onClick={open=true},modifier=Modifier.fillMaxWidth().background(accent.copy(alpha=.1f),RoundedCornerShape(24.dp))){
                Text(tr("Посмотреть"),color=accent)
            }
        }
    }
    if(open)ModalBottomSheet(onDismissRequest={open=false},containerColor=Color(0xff101114),contentColor=Color.White,
        sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)){
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=22.dp,vertical=10.dp),horizontalAlignment=Alignment.CenterHorizontally){
            Reveal991(parcel)
            Text(tr("Подарок вам"),fontWeight=FontWeight.Bold,fontSize=24.sp)
            Text(parcel.title,Modifier.padding(10.dp),fontSize=21.sp,color=accent)
            Text(sub,textAlign=TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            Column(Modifier.fillMaxWidth().background(Color(0xff202126),RoundedCornerShape(15.dp)).padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                Text("Отправитель   "+parcel.from)
                Text("Дата   "+date245(parcel.stamp))
                if(parcel.number.isNotBlank()){
                    Text((if(parcel.helper)"ID уведомления" else if(parcel.amount>0)"ID операции" else if(parcel.gift)"ID сообщения" else "Номер подарка")+"   "+parcel.number,fontSize=13.sp)
                    TextButton(onClick={copyMessage(ctx,parcel.number)}){Text(tr("Скопировать номер"),color=accent)}
                }
            }
            Button(onClick={open=false},modifier=Modifier.fillMaxWidth().padding(vertical=18.dp)){Text("OK")}
        }
    }
}
