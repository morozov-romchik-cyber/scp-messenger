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
internal val rankTitles=listOf("Класс-D","Научный сотрудник","Старший исследователь","Руководитель Зоны","Совет О5")
internal val fileLimits=listOf("10 МБ","50 МБ","200 МБ","1 ГБ","10 ГБ")
internal val fileCaps=longArrayOf(10,50,200,1024,10240).map{it*1048576L}
internal fun rewards(level:Int):String {
    val wait=if(level==5)"без паузы" else "пауза "+(5-level)+" с"
    return "Файлы до "+fileLimits[level-1]+" • "+wait+if(level>=4)"\nСоздание групп и каналов¹" else ""
}
@Composable internal fun LevelInfo(level:Int,xp:Long){
    var open by remember {mutableStateOf(false)}
    IconButton(onClick={open=true}){Icon(Icons.Default.Info,"Награды уровней")}
    if(open)AlertDialog(onDismissRequest={open=false},title={Text("Звания Фонда")},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
            TerminalCode("L$level   //   $xp XP")
            Text("Ваше звание — "+rankTitles[level-1]+". Учитывается больший из двух уровней, по опыту или по допуску.")
            rankTitles.forEachIndexed { i,title ->
                HorizontalDivider()
                Text("L"+(i+1)+"  •  "+title,style=MaterialTheme.typography.titleMedium)
                TerminalCode(milestones[i].toString()+" XP  //  "+when{level==i+1->"ВАШ УРОВЕНЬ";level>i+1->"ОТКРЫТО";else->"ЕЩЁ "+(milestones[i]-xp)+" XP"})
                Text(rewards(i+1))
            }
            HorizontalDivider()
            Text("Пауза действует между текстовыми сообщениями в личных чатах и группах. ¹ Для канала сервер отдельно проверяет допуск L4. Звание не даёт прав администратора.")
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
