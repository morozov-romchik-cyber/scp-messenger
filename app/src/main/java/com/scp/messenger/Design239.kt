package com.scp.messenger

import android.content.SharedPreferences
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.*
import kotlin.math.*

private data class Palette(val title:String,val ink:Color,val panel:Color,val bubble:Int)
private val palettes=listOf(
    Palette("Фонд",Color.White,Color(0xff111111),0),
    Palette("Арктика",Color(0xff98d6ff),Color(0xff102236),1),
    Palette("Тайга",Color(0xff82ebcb),Color(0xff0c2826),2),
    Palette("Спектр",Color(0xffc6acff),Color(0xff221a36),4),
    Palette("Янтарь",Color(0xffffcd80),Color(0xff302317),5),
    Palette("✦ Затмение",Color(0xffff92b4),Color(0xff301529),3),
    Palette("✦ Аврора",Color(0xff91efff),Color(0xff112238),6)
)
private val faces=listOf("Стандарт","Системный","Книжный","Терминал")
private val families=listOf(null,FontFamily.SansSerif,FontFamily.Serif,FontFamily.Monospace)
internal val LocalLite500=staticCompositionLocalOf{false}
internal val LocalEffects=staticCompositionLocalOf{true}
private val LocalPattern=staticCompositionLocalOf{0}

@Composable internal fun Design239(uid:String,content:@Composable ()->Unit){
    val ctx=LocalContext.current
    val prefs=remember(uid){ctx.getSharedPreferences("scp_presence_"+uid,0)}
    var revision by remember(prefs){mutableIntStateOf(0)}
    DisposableEffect(prefs){
        val observer=SharedPreferences.OnSharedPreferenceChangeListener{_,k->
            if(k==null||k in listOf("palette","face","pattern","motion","premiumEnd","lite500"))revision++
        }
        prefs.registerOnSharedPreferenceChangeListener(observer)
        onDispose{prefs.unregisterOnSharedPreferenceChangeListener(observer)}
    }
    val until=remember(prefs,revision){prefs.getLong("premiumEnd",0)}
    var premium by remember(until){mutableStateOf(active246(prefs))}
    LaunchedEffect(until){kotlinx.coroutines.delay((until-System.currentTimeMillis()).coerceAtLeast(0));premium=active246(prefs)}
    val style=palettes[prefs.getInt("palette",0).takeIf{it in 0..4 || (premium && it in 5..6)}?:0]
    val face=families[prefs.getInt("face",0).coerceIn(0,3)]
    val lite=prefs.getBoolean("lite500",ctx.getSystemService(android.app.ActivityManager::class.java)?.isLowRamDevice==true)
    val motion=!lite && prefs.getBoolean("motion",true)
    val accent by animateColorAsState(style.ink,tween(if(motion)220 else 0),label="accent")
    val base=MaterialTheme.typography
    val typography=remember(base,face){
        if(face==null)base else base.copy(
            bodyLarge=base.bodyLarge.copy(fontFamily=face),bodyMedium=base.bodyMedium.copy(fontFamily=face),
            bodySmall=base.bodySmall.copy(fontFamily=face),labelLarge=base.labelLarge.copy(fontFamily=face),
            labelMedium=base.labelMedium.copy(fontFamily=face),labelSmall=base.labelSmall.copy(fontFamily=face),
            titleLarge=base.titleLarge.copy(fontFamily=face),titleMedium=base.titleMedium.copy(fontFamily=face),
            titleSmall=base.titleSmall.copy(fontFamily=face),headlineSmall=base.headlineSmall.copy(fontFamily=face))
    }
    val scheme=MaterialTheme.colorScheme.copy(primary=accent,secondary=accent,surface=style.panel,
        surfaceVariant=style.panel,secondaryContainer=accent.copy(alpha=.18f).compositeOver(style.panel),
        onSecondaryContainer=accent,outline=accent.copy(alpha=.52f),surfaceTint=accent)
    CompositionLocalProvider(LocalLite500 provides lite,LocalEffects provides motion,LocalPattern provides (if(lite)0 else prefs.getInt("pattern",0))){
        MaterialTheme(colorScheme=scheme,typography=typography,shapes=MaterialTheme.shapes.copy(
            medium=RoundedCornerShape(16.dp),large=RoundedCornerShape(20.dp),extraLarge=RoundedCornerShape(24.dp)),content=content)
    }
}

@Composable internal fun Modifier.press239():Modifier{
    if(!LocalEffects.current)return this
    var down by remember{mutableStateOf(false)}
    val zoom by animateFloatAsState(if(down).93f else 1f,tween(if(down)65 else 150),label="press")
    return this.graphicsLayer{scaleX=zoom;scaleY=zoom}.pointerInput(Unit){
        awaitEachGesture{
            awaitFirstDown(requireUnconsumed=false)
            down=true
            try{waitForUpOrCancellation()}finally{down=false}
        }
    }
}

@Composable internal fun SignalWall(modifier:Modifier){
    val mode=LocalPattern.current
    if(mode==0)return
    val color=MaterialTheme.colorScheme.primary
    val phase=if(LocalEffects.current){
        rememberInfiniteTransition(label="wall").animateFloat(0f,1f,infiniteRepeatable(tween(16000,easing=LinearEasing)),label="phase")
    }else remember{mutableFloatStateOf(.12f)}
    Canvas(modifier){
        val t=phase.value*2f*PI.toFloat()
        val w=size.width
        val h=size.height
        if(mode==1){
            repeat(3){i->
                val a=t+i*2.0944f
                val center=Offset(w*(.5f+.48f*cos(a)),h*(.5f+.44f*sin(a)))
                drawRect(Brush.radialGradient(listOf(color.copy(alpha=.24f),Color.Transparent),center,max(w,h)*.65f))
            }
        }else{
            val origin=Offset(w*.72f,h*.32f)
            val radius=max(w,h)*.81f
            repeat(6){i->drawCircle(color.copy(alpha=.12f),radius*(i+1)/6,origin,style=androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))}
            repeat(12){i->
                val a=t-i*.045f
                drawLine(color.copy(alpha=.28f-i*.02f),origin,origin+Offset(cos(a),sin(a))*radius,1.4.dp.toPx())
            }
            repeat(18){i->drawCircle(color.copy(alpha=.4f),2.dp.toPx(),Offset(w*(i*37%101)/101f,h*(i*71%103)/103f))}
        }
    }
}

@Composable internal fun StylePicker(p:SharedPreferences,revision:Int,edit:(SharedPreferences.Editor)->Unit){
    val current=remember(revision){p.getInt("palette",0)}
    var guide by remember{mutableStateOf(false)}
    Row(verticalAlignment=Alignment.CenterVertically){
        Text(tr("Оформление"),Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
        TextButton(onClick={guide=true}){Text(tr("Как настроить"))}
    }
    if(guide)AlertDialog(onDismissRequest={guide=false},title={Text(tr("Темы и эффекты"))},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
            Text(tr("Выберите палитру. Цвета меню, кнопок, имени и исходящих сообщений обновятся сразу. Цвет имени и сообщений можно поменять отдельно ниже."))
            Text(tr("Выберите шрифт и посмотрите пример переписки. Для фона выберите «Сияние» или «Радар». Эффект работает поверх фото в личных чатах и группах."))
            Text(tr("«Без эффекта» оставляет выбранное фото. Выключите «Анимации переходов», чтобы остановить движение узора и эффекты нажатий."))
            Text(tr("«Сбросить стиль» возвращает базовые цвета, шрифт и узор. Размер текста, фото и настройки приватности сохраняются."))
        }
    },confirmButton={TextButton(onClick={guide=false}){Text(tr("Понятно"))}})
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        palettes.forEachIndexed{i,s->
            if(i>=5 && !active246(p))return@forEachIndexed
            val shape=RoundedCornerShape(16.dp)
            Column(Modifier.width(102.dp).press239().background(s.panel,shape).border(2.dp,if(i==current)s.ink else Color.Transparent,shape)
                .clickable{edit(p.edit().putInt("palette",i).putInt("name",s.bubble).putInt("bubble",s.bubble))}.padding(12.dp)){
                Box(Modifier.width(44.dp).height(13.dp).background(Color.White.copy(alpha=.28f),CircleShape))
                Spacer(Modifier.height(6.dp))
                Box(Modifier.align(Alignment.End).width(54.dp).height(13.dp).background(s.ink,CircleShape))
                Spacer(Modifier.height(10.dp))
                Text(s.title,color=s.ink,fontSize=13.sp)
            }
        }
    }
    Text(tr("Шрифт интерфейса"),Modifier.padding(top=16.dp),color=MaterialTheme.colorScheme.primary)
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
        faces.forEachIndexed{i,name->FilterChip(p.getInt("face",0)==i,{edit(p.edit().putInt("face",i))},{Text(name,fontFamily=families[i])})}
    }
    Text(tr("Эффект обоев"),Modifier.padding(top=8.dp),color=MaterialTheme.colorScheme.primary)
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
        listOf("Без эффекта","Сияние","Радар").forEachIndexed{i,name->FilterChip(p.getInt("pattern",0)==i,{edit(p.edit().putInt("pattern",i))},{Text(name)})}
    }
    TextButton(onClick={edit(p.edit().remove("face").remove("palette").remove("pattern").remove("bubble").remove("name"))}){Text(tr("Сбросить стиль"))}
}
