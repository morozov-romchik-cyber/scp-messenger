package com.scp.messenger

import android.content.Context
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.os.Build
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val mint995=Color(0xff70efbb)
private val panel995=Color(0xff16191f)
private fun name995(n:Int)=when(n){
    0->"@"+LiveCall.label
    1->tr("Вы")
    2->tr("Экран")+" · @"+LiveCall.label
    3->tr("Ваш экран")
    else->(if(n%2==1)tr("Экран")+" · " else "")+LiveCall.room999?.at(n)?.name.orEmpty()
}

@Composable internal fun Video995(n:Int,modifier:Modifier,big:Boolean=false){
    val track=LiveCall.stream(n)
    Box(modifier.background(panel995),contentAlignment=Alignment.Center){
        if(track==null)Text(name995(n),color=Color.White,maxLines=1)
        else key(n,track,big){
            AndroidView(factory={LiveCall.render(it,track,big)},modifier=Modifier.fillMaxSize(),
                onRelease={LiveCall.release(it)},update={it.setMirror(n==1 && LiveCall.front)})
        }
    }
}

@Composable internal fun Mini995(modifier:Modifier){
    Column(modifier.width(156.dp).clip(RoundedCornerShape(15.dp)).background(panel995)
        .border(1.dp,mint995,RoundedCornerShape(15.dp)).clickable{LiveCall.minimized=false}){
        Video995(LiveCall.focus,Modifier.fillMaxWidth().height(100.dp))
        Text("↗  "+if(LiveCall.sharing)tr("Вы показываете экран") else name995(LiveCall.focus),
            Modifier.padding(9.dp),color=mint995,fontSize=11.sp,maxLines=2)
    }
}

@Composable private fun Tool995(icon:ImageVector,title:String,color:Color=Color(0xff32363e),click:()->Unit){
    IconButton(onClick=click,modifier=Modifier.size(46.dp).background(color,RoundedCornerShape(16.dp))){
        Icon(icon,tr(title),tint=Color.White)
    }
}

private val slate115=Color(0xff2a2b31)
private val ink115=Color(0xff1b1c22)
private val accent115=Color(0xff5765e8)
private fun screen115(n:Int)=n==2 || n==3 || n>=5 && n%2==1

@Composable private fun Face115(n:Int,size:Int,store:LocalStore,session:RelaySession,profiles:Map<String,PublicProfile>){
    val context=androidx.compose.ui.platform.LocalContext.current
    if(n==1){
        val own by produceState<Pair<androidx.compose.ui.graphics.ImageBitmap?,Showcase>?>(null,session.uid){
            value=withContext(Dispatchers.IO){
                runCatching{val a=ProfileAppearance(context,session.uid);a.loadAvatar()?.asImageBitmap() to Showcase.parse(a.extras())}.getOrNull()
            }
        }
        Portrait(own?.first,own?.second,size)
    }else{
        val id=if(n==0)LiveCall.contact115 else LiveCall.room999?.at(n)?.peer?:return
        val person=remember(id){TrustedPeers(context,session.uid).list().find{it.id==id}}
        if(person!=null)ChatAvatar(store,session,person,profiles[id],size)
        else Text(name995(n).removePrefix("@").take(2).uppercase(),color=Color.White,fontSize=22.sp)
    }
}

@Composable private fun Card115(n:Int,modifier:Modifier,expanded:Boolean,chrome:Boolean,store:LocalStore,session:RelaySession,profiles:Map<String,PublicProfile>,tap:()->Unit,expand:()->Unit){
    val c=LiveCall
    val link=if(n>=4)c.room999?.at(n) else null
    val speaking=if(n==0)c.talking999 else link?.speaking==true
    val quiet=when(n){0->c.remoteMuted115;1->c.muted;else->link?.muted115==true}
    val shape=RoundedCornerShape(if(expanded)0.dp else 16.dp)
    val bg=when(n){0->Color(0xff311832);1->Color(0xff4a5034);else->if(n%4==0)Color(0xff183544) else Color(0xff39305a)}
    BoxWithConstraints(modifier.clip(shape).background(bg).border(if(speaking && !quiet)2.dp else 0.dp,if(speaking && !quiet)mint995 else Color.Transparent,shape)
        .clickable(onClick=tap),contentAlignment=Alignment.Center){
        val size=(minOf(maxWidth.value,maxHeight.value)*0.34f).toInt().coerceIn(34,108)
        if(c.stream(n)!=null)Video995(n,Modifier.fillMaxSize().padding(if(speaking)2.dp else 0.dp)
            .then(if(expanded)Modifier.pointerInput(n){detectTransformGestures{_,_,zoom,_->c.resize(c.zoom*zoom)}} else Modifier),expanded)
        else if(screen115(n))CircularProgressIndicator(color=mint995)
        else Face115(n,size,store,session,profiles)
        if(expanded && n in 2..3 && c.zoom==1f && c.pipe!=null)Ink993.overlay(n-2)
        if(chrome){
            Row(Modifier.align(Alignment.BottomCenter).padding(8.dp).background(Color(0xb0000000),RoundedCornerShape(10.dp)).padding(horizontal=10.dp,vertical=5.dp),
                verticalAlignment=Alignment.CenterVertically){
                if(quiet || screen115(n))Icon(if(screen115(n))Icons.Default.ScreenShare else Icons.Default.MicOff,null,Modifier.size(16.dp),tint=Color.White)
                Text(" "+name995(n),maxLines=1,color=Color.White,fontSize=12.sp)
            }
            Box(Modifier.align(Alignment.TopEnd).padding(5.dp)){
                Tool995(if(expanded)Icons.Default.FullscreenExit else Icons.Default.Fullscreen,if(expanded)"Вернуться к звонку" else "На весь экран",Color(0x66000000),expand)
            }
            if(n==1 && c.cameraOn)Box(Modifier.align(Alignment.TopStart).padding(5.dp)){
                Tool995(Icons.Default.FlipCameraAndroid,"Сменить",Color(0x66000000)){c.flip()}
            }
        }
    }
}

@Composable private fun Toggle115(title:String,checked:Boolean,change:(Boolean)->Unit){
    Row(Modifier.fillMaxWidth().clickable{change(!checked)}.padding(horizontal=14.dp,vertical=5.dp),verticalAlignment=Alignment.CenterVertically){
        Text(tr(title),Modifier.weight(1f).padding(end=8.dp),color=Color.White,fontSize=15.sp)
        Switch(checked,change,colors=SwitchDefaults.colors(checkedTrackColor=accent115,checkedThumbColor=Color.White))
    }
}

@Composable internal fun Panel995(context:Context,store:LocalStore,session:RelaySession,profiles:Map<String,PublicProfile>){
    val c=LiveCall
    val room=c.room999
    val token=c.token995
    val prefs=remember(session.uid){MessageAlerts.prefs(context,session.uid)}
    var configuring by remember(token){mutableStateOf(false)}
    var watch by remember(token){mutableStateOf(false)}
    var sheet by remember(token){mutableStateOf(false)}
    var full by remember(token){mutableStateOf(false)}
    var chrome by remember(token){mutableStateOf(true)}
    var onlyVideo by remember(token){mutableStateOf(prefs.getBoolean("onlyVideo115",false))}
    var own by remember(token){mutableStateOf(prefs.getBoolean("self115",true))}
    var noise by remember(token){mutableStateOf(prefs.getBoolean("noise106",true))}
    var debug by remember(token){mutableStateOf(false)}
    var cameraToken by remember{mutableStateOf("")}
    fun error(){android.widget.Toast.makeText(context,tr("Не удалось включить камеру"),android.widget.Toast.LENGTH_SHORT).show()}
    val camera=androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()){ok->
        if(cameraToken==c.token995 && (!ok || !c.cameraOn && !c.toggleCamera()))error()
    }
    fun chat(){sheet=false;c.minimized=true;MessageAlerts.tapped.value=c.contact115}
    val all=if(room==null)listOfNotNull(0,1,2.takeIf{c.watching},3.takeIf{c.sharing}) else listOfNotNull(1,3.takeIf{c.sharing})+room.windows()
    val items=all.filter{(it!=1 || own) && (!onlyVideo || screen115(it) || c.stream(it)!=null)}.sortedByDescending{screen115(it)}
    LaunchedEffect(items,c.focus){
        if(c.focus !in items){full=false;chrome=true;items.firstOrNull()?.let{c.choose(it)}}
    }
    LaunchedEffect(c.watching,c.sharing){if(c.watching || c.sharing)chrome=true}
    Dialog(onDismissRequest={when{sheet->sheet=false;full-> {full=false;chrome=true;c.resize(1f)};!chrome->chrome=true;else->c.minimized=true}},
        properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)){
        val view=androidx.compose.ui.platform.LocalView.current
        DisposableEffect(full,view){
            val window=(view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            val bars=androidx.core.view.WindowInsetsCompat.Type.systemBars()
            val system=window?.let{androidx.core.view.WindowCompat.getInsetsController(it,view)}
            if(full){
                system?.systemBarsBehavior=androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                system?.hide(bars)
            }
            onDispose{if(full)system?.show(bars)}
        }
        if(watch)WatchDialog{watch=false}
        if(configuring)QualityPicker996({configuring=false}){q->
            configuring=false
            if(c.sharing)c.change999(q) else {c.quality996=q;(context as? MainActivity)?.ask995()}
        }
        MaterialTheme(colorScheme=darkColorScheme(primary=mint995,surface=ink115,background=slate115)){
        Box(Modifier.fillMaxSize().background(if(full)Color.Black else slate115).then(if(full)Modifier else Modifier.safeDrawingPadding().padding(10.dp))){
            Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(9.dp)){
                if(chrome && !full && !sheet)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    Tool995(Icons.Default.KeyboardArrowDown,"Свернуть в меню",ink115){c.minimized=true}
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(ink115).clickable{sheet=true}.padding(horizontal=10.dp,vertical=5.dp)){
                        Text(room?.let{it.room.display+" · "+it.count+"/10"}?:"@"+c.label,maxLines=1,color=Color.White)
                        Text(if(c.sharing)tr("Вы показываете экран") else tr(c.stage),fontSize=11.sp,color=mint995,maxLines=1)
                    }
                    Tool995(if(c.deaf115)Icons.Default.VolumeOff else if(c.loud)Icons.Default.VolumeUp else Icons.Default.Headset,"Выход звука",ink115){sheet=true}
                    Tool995(Icons.Default.ChatBubble,"Показать чат",ink115){chat()}
                }
                if(!sheet)BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)){
                    val land=maxWidth>maxHeight
                    val visible=if(full)listOf(c.focus).filter{it in items} else items
                    if(visible.isEmpty())Box(Modifier.fillMaxSize().clickable{chrome=true;sheet=true},contentAlignment=Alignment.Center){
                        Text(tr("Нет видимых участников"),color=Color.White)
                    }else{
                        val cols=when{visible.size==1->1;land && visible.size>4->3;land || visible.size>2->2;else->1}
                        Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(9.dp)){
                            for(line in visible.chunked(cols)){
                                Row(Modifier.fillMaxWidth().weight(1f),horizontalArrangement=Arrangement.spacedBy(9.dp)){
                                    for(n in line)key(n){
                                        Card115(n,Modifier.weight(1f).fillMaxHeight(),full,chrome,store,session,profiles,
                                            {if(full){full=false;chrome=true;c.resize(1f)}else{c.choose(n);chrome=!chrome}},
                                            {c.choose(n);full=!full;chrome=true})
                                    }
                                }
                            }
                        }
                    }
                    if(room==null && c.pipe!=null)Box(Modifier.align(Alignment.BottomCenter)){SaveScreen.Control()}
                    if(debug || c.reaction115.isNotBlank())Column(Modifier.align(Alignment.TopCenter).padding(top=6.dp).background(Color(0xcc101116),RoundedCornerShape(12.dp)).padding(8.dp)){
                        if(c.reaction115.isNotBlank())Text(c.reaction115,color=Color.White,fontSize=21.sp)
                        if(debug)Text(listOf(c.network999,c.receivedSize998,c.sent996,c.reception).filter{it.isNotBlank()}.joinToString(" · ").ifBlank{tr(c.stage)},color=mint995,fontSize=12.sp)
                    }
                }
                if(chrome && !full){
                    Column(Modifier.fillMaxWidth().background(ink115,RoundedCornerShape(22.dp)).padding(bottom=8.dp)){
                        var dy by remember{mutableFloatStateOf(0f)}
                        Box(Modifier.fillMaxWidth().height(24.dp).clickable{sheet=!sheet}.pointerInput(sheet){
                            detectVerticalDragGestures(onDragStart={dy=0f},onDragEnd={if(kotlin.math.abs(dy)>12.dp.toPx())sheet=dy<0}){change,d->change.consume();dy+=d}
                        },contentAlignment=Alignment.Center){
                            Box(Modifier.size(38.dp,4.dp).background(Color(0xffaeb0bb),RoundedCornerShape(3.dp)))
                        }
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                            if(c.video)Tool995(if(c.cameraOn)Icons.Default.Videocam else Icons.Default.VideocamOff,"Камера",if(c.cameraOn)accent115 else ink115){
                                if(c.cameraOn){if(!c.toggleCamera())error()}else{cameraToken=token;camera.launch(android.Manifest.permission.CAMERA)}
                            }
                            Tool995(if(c.muted)Icons.Default.MicOff else Icons.Default.Mic,"Микрофон",if(c.muted)Color(0xff853746) else ink115){c.mute()}
                            if(c.video)Tool995(if(c.sharing)Icons.Default.StopScreenShare else Icons.Default.ScreenShare,if(c.sharing)"Остановить показ" else "Демонстрировать экран",if(c.sharing)accent115 else ink115){
                                if(c.sharing)c.stopShare() else if(!c.requesting){sheet=false;configuring=true}
                            }
                            Tool995(Icons.Default.Celebration,"Активности",if(sheet)accent115 else ink115){sheet=!sheet}
                            Tool995(Icons.Default.CallEnd,"Завершить",Color(0xffcf283e)){c.end()}
                        }
                    }
                    if(sheet)Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        Text(tr("Активности"),color=Color.LightGray)
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                            for(emoji in c.reactions115)Text(emoji,Modifier.clickable{c.react115(tr("Вы"),emoji,true);sheet=false}.padding(6.dp),fontSize=22.sp)
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState())){
                            TextButton(onClick={chat()}){Text(tr("Показать чат"))}
                            if(room==null && c.pipe!=null)TextButton(onClick={sheet=false;watch=true}){Text(tr("Совместный просмотр"))}
                            if(c.sharing)TextButton(onClick={configuring=true}){Text(tr("Разрешение")+" · "+c.quality996.label)}
                        }
                        Text(tr("Голос и видео"),color=Color.LightGray)
                        Column(Modifier.fillMaxWidth().background(ink115,RoundedCornerShape(18.dp))){
                            Toggle115("Отключить звук и микрофон",c.deaf115){c.silence115(it)}
                            Toggle115("Показывать только видео",onlyVideo){onlyVideo=it;prefs.edit().putBoolean("onlyVideo115",it).apply()}
                            Toggle115("Показывать мою карточку",own){own=it;prefs.edit().putBoolean("self115",it).apply()}
                            Toggle115("Шумоподавление со следующего звонка",noise){noise=it;prefs.edit().putBoolean("noise106",it).apply()}
                            Toggle115("Показывать статистику",debug){debug=it}
                        }
                        Column(Modifier.fillMaxWidth().background(ink115,RoundedCornerShape(18.dp)).padding(14.dp)){
                            AudioPanel999()
                        }
                        TextButton(onClick={sheet=false}){Text(tr("Вернуться к звонку"))}
                    }
                }
            }
        }
        }
    }
}
