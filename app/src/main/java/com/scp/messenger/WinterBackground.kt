package com.scp.messenger

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random
import kotlin.math.*

internal data class FallSettings(val speed: Float, val angle: Float)
internal object WeatherSettings {
    var snow by mutableStateOf(FallSettings(1f, 0f))
        private set
    var rain by mutableStateOf(FallSettings(1f, -12f))
        private set
    fun load(context: Context) {
        val p=context.getSharedPreferences("scp_appearance",Context.MODE_PRIVATE)
        snow=FallSettings(p.getFloat("snow_speed",1f).coerceIn(.25f,3f),p.getFloat("snow_angle",0f).coerceIn(-60f,60f))
        rain=FallSettings(p.getFloat("rain_speed",1f).coerceIn(.25f,3f),p.getFloat("rain_angle",-12f).coerceIn(-60f,60f))
    }
    fun set(context: Context,mode: String,value: FallSettings) {
        val safe=FallSettings(value.speed.coerceIn(.25f,3f),value.angle.coerceIn(-60f,60f))
        if(mode=="snow") snow=safe else rain=safe
        context.getSharedPreferences("scp_appearance",Context.MODE_PRIVATE).edit()
            .putFloat(mode+"_speed",safe.speed).putFloat(mode+"_angle",safe.angle).apply()
    }
}

/** Drawing only: no gesture handlers; controls below remain interactive. */
@Composable
fun WeatherLayer(modifier: Modifier = Modifier, weather: String, opacity: Float = 1f) {
    if (weather == "off") return
    val settings=if(weather=="rain") WeatherSettings.rain else WeatherSettings.snow
    val latest by rememberUpdatedState(settings)
    val particles = remember(weather) { List(if(weather=="rain") 84 else 100) { Random(it+71).let { r -> FloatArray(4) { r.nextFloat() } } } }
    var travel by remember(weather) { mutableFloatStateOf(0f) }
    var wind by remember(weather) { mutableFloatStateOf(0f) }
    LaunchedEffect(weather) {
        var previous=0L
        while(true) withFrameNanos { now ->
            if(previous!=0L) {
                val dt=((now-previous)/1_000_000_000f).coerceIn(0f,.05f)
                val step=dt*latest.speed
                travel=(travel+step)%10000f
                wind=(wind+step*tan(latest.angle*PI.toFloat()/180f))%10000f
            }
            previous=now
        }
    }
    Canvas(modifier) {
        val w=size.width; val h=size.height
        if(w<=0f || h<=0f) return@Canvas
        fun wrap(v:Float)=((v%1f)+1f)%1f
        val angle=settings.angle*PI.toFloat()/180f
        particles.forEach { f ->
            val rate=if(weather=="rain") .48f+f[2]*.55f else .05f+f[2]*.09f
            val y=wrap(f[1]+travel*rate)*h
            val drift=if(weather=="snow") sin(travel*.6f+f[0]*12f)*.012f else 0f
            val x=wrap(f[0]+wind*rate*h/w+drift)*w
            if(weather=="rain") {
                val length=(12f+f[2]*18f)*density
                drawLine(Color.White.copy(alpha=(.28f+f[3]*.45f)*opacity),Offset(x,y),Offset(x-sin(angle)*length,y-cos(angle)*length),strokeWidth=(.8f+f[2]*.6f)*density)
            } else {
                val radius=(1.1f+f[2]*2.1f)*density
                drawCircle(Color.White.copy(alpha=(.35f+f[3]*.5f)*opacity),radius,Offset(x,y))
            }
        }
    }
}

@Composable
internal fun WeatherControls() {
    val context=LocalContext.current
    for(mode in listOf("snow","rain")) {
        val value=if(mode=="snow") WeatherSettings.snow else WeatherSettings.rain
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color=Color(0xFF444444))
        Text(tr(if(mode=="snow") "Снег" else "Дождь"),fontWeight=FontWeight.Bold,color=Color.White,fontSize=15.sp)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
            Text(tr("Скорость падения"),fontSize=12.sp)
            Text(String.format(java.util.Locale.US,"%.2f×",value.speed),fontSize=12.sp)
        }
        Slider(value=value.speed,onValueChange={WeatherSettings.set(context,mode,value.copy(speed=it))},valueRange=.25f..3f,steps=10)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
            Text(tr("Наклон"),fontSize=12.sp)
            Text(value.angle.roundToInt().toString()+"°",fontSize=12.sp)
        }
        Slider(value=value.angle,onValueChange={WeatherSettings.set(context,mode,value.copy(angle=it))},valueRange=-60f..60f,steps=23)
    }
    TextButton(onClick={
        WeatherSettings.set(context,"snow",FallSettings(1f,0f))
        WeatherSettings.set(context,"rain",FallSettings(1f,-12f))
    }){Text(tr("Сбросить параметры"))}
}
