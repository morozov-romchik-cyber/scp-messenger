package com.scp.messenger

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.Alignment

internal fun hasLocalPost(user:org.json.JSONObject)=user.optString("role").lowercase() in setOf("sysadmin","system_admin","admin","moderator","mod")
internal val rankTitles=listOf("СОТРУДНИК КЛАССА D","ПОЛЕВОЙ АГЕНТ","ОПЕРАТИВНИК МОГ","ДИРЕКТОР ЗОНЫ","ЧЛЕН СОВЕТА O5")
@Composable internal fun LevelInfo(){
    var open by remember {mutableStateOf(false)}
    IconButton(onClick={open=true}){Icon(Icons.Default.Info,"Награды уровней")}
    if(open)AlertDialog(onDismissRequest={open=false},title={Text("Звания Фонда")},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("Уровень определяется по опыту или по локальному допуску, если он выше.")
            rankTitles.forEachIndexed { i,title -> Text("L"+(i+1)+"  •  "+milestones[i]+" XP  /  "+title) }
            Text("До 300 XP за сутки UTC. По 5 XP за доставку и 10 XP за первую доставку дня. Звания не дают прав управления.")
        }
    },confirmButton={TextButton(onClick={open=false}){Text("Закрыть")}})
}
@Composable internal fun CallPicker(peer:String,name:String){
    var open by remember(peer){mutableStateOf(false)}
    var replace by remember(peer){mutableStateOf<Boolean?>(null)}
    replace?.let{video->
        AlertDialog(onDismissRequest={replace=null},title={Text("Перейти к звонку?")},
            text={Text("Сеанс передачи данных P2P завершится. Собеседник получит вызов после подтверждения.")},
            confirmButton={Button(onClick={replace=null;LiveCall.dial(peer,name,video)}){Text("Продолжить")}},
            dismissButton={TextButton(onClick={replace=null}){Text("Отмена")}})
    }
    val angle by animateFloatAsState(if(open)135f else 0f,label="dial")
    val view=LocalView.current
    Box {
        IconButton(onClick={open=!open;view.performHapticFeedback(1)}){Icon(Icons.Default.Call,"Звонки",Modifier.graphicsLayer{rotationZ=angle})}
        DropdownMenu(expanded=open,onDismissRequest={open=false}){
            listOf(false,true).forEach { video ->
                DropdownMenuItem(text={Text(if(video)"Видеозвонок" else "Голосовой звонок")},
                    leadingIcon={Icon(if(video)Icons.Default.Videocam else Icons.Default.Call,null)},
                    onClick={open=false;if(LiveCall.direct && LiveCall.stage=="Соединено")replace=video else LiveCall.dial(peer,name,video)})
            }
        }
    }
}
@Composable internal fun RecordSymbol(mode:Int){
    val view=LocalView.current
    val spin=remember{Animatable(0f)}
    var previous by remember{mutableIntStateOf(mode)}
    LaunchedEffect(mode){
        if(previous!=mode){
            previous=mode
            view.performHapticFeedback(1)
            spin.snapTo(-160f)
            spin.animateTo(0f,spring(dampingRatio=0.56f))
        }
    }
    Crossfade(mode,label="record"){m->
        Icon(if(m==2)Icons.Default.Videocam else Icons.Default.Mic,"Нажать для смены режима, удерживать для записи",Modifier.graphicsLayer{
            rotationZ=spin.value
            scaleX=1f-kotlin.math.abs(spin.value)/420f
            scaleY=scaleX
        })
    }
}
