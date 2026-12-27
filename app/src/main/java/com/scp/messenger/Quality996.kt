package com.scp.messenger

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val heights996=listOf(720,1080,1440,2160)
private val rates996=listOf(32,60,90,120,144,240)
private fun resolution996(n:Int)=if(n==2160)"4K" else "${n}p"

internal data class Quality996(val lines:Int=1080,val fps:Int=120,val sound:Boolean=false,val fast:Boolean=false){
    init {require(lines in heights996 && fps in rates996)}
    val captureFps get()=if(fast)120 else fps
    val label get()=if(fast)"1080p · 120 FPS" else resolution996(lines)+" · $fps FPS"
    fun size(width:Int,height:Int):Pair<Int,Int>{
        require(width>=2 && height>=2)
        val target=if(fast)1080 else lines
        val scale=minOf(1.0,target*16.0/9/maxOf(width,height),target.toDouble()/minOf(width,height))
        fun even(v:Int)=((v*scale).toInt()/2*2).coerceAtLeast(2)
        return even(width) to even(height)
    }
}

@Composable private fun Options996(values:List<Int>,columns:Int,current:Int,label:(Int)->String,select:(Int)->Unit){
    values.chunked(columns).forEach { row->
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            row.forEach { n->
                FilterChip(selected=n==current,onClick={select(n)},modifier=Modifier.weight(1f),
                    colors=FilterChipDefaults.filterChipColors(labelColor=Color.White,
                        selectedContainerColor=Color(0xff70efbb),selectedLabelColor=Color.Black),
                    label={Text(label(n),maxLines=1,fontSize=13.sp)})
            }
        }
    }
}

@Composable internal fun QualityPicker996(close:()->Unit,start:(Quality996)->Unit){
    val c=LiveCall
    val connected=c.stage=="Соединено"
    val ready=connected && c.capable && !c.requesting
    var target by remember {mutableStateOf(c.quality996)}
    AlertDialog(onDismissRequest=close,containerColor=Color(0xff16191f),
        titleContentColor=Color.White,textContentColor=Color.White,
        title={Text(tr("Демонстрировать экран"),fontSize=20.sp)},
        text={
            Column(Modifier.verticalScroll(rememberScrollState())){
                Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                    Checkbox(target.fast,{target=target.copy(fast=it)})
                    Text(tr("Минимальная задержка")+" · 1080p / 120 FPS")
                }
                if(!c.sharing)OutlinedButton(enabled=ready,modifier=Modifier.fillMaxWidth(),
                    onClick={start(target.copy(fast=true))}){
                    Text(tr("Быстрый старт")+" · 1080p / 120 FPS",color=Color(0xff70efbb))
                }
                if(!target.fast){
                Text(tr("Разрешение"),color=Color.LightGray)
                Options996(heights996,2,target.lines,::resolution996){target=target.copy(lines=it)}
                Spacer(Modifier.height(8.dp))
                Text("FPS",color=Color.LightGray)
                Options996(rates996,3,target.fps,{it.toString()}){target=target.copy(fps=it)}
                }
                if(c.room999==null && android.os.Build.VERSION.SDK_INT>=29 && c.soundCap999){
                    Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                        Checkbox(target.sound,{target=target.copy(sound=it)},enabled=!c.sharing)
                        Text(tr("Звук приложений и игр"))
                    }
                    if(target.sound)Text(tr("Звук устройства передаётся независимо от микрофона."),fontSize=12.sp)
                }
                Spacer(Modifier.height(10.dp))
                Text("≤ "+target.label,color=Color(0xff70efbb))
                Text(tr("Качество зависит от экрана, кодека и сети."),fontSize=13.sp)
                if(!ready)Text(tr(if(!connected)"Показ можно начать после соединения." else "Обновите приложение на обоих устройствах."),
                    color=Color(0xffffd477),fontSize=13.sp,modifier=Modifier.padding(top=8.dp))
            }
        },
        dismissButton={TextButton(onClick=close){Text(tr("Закрыть"),color=Color.White)}},
        confirmButton={Button(enabled=ready,onClick={if(ready)start(target)},
            colors=ButtonDefaults.buttonColors(containerColor=Color(0xff17664d),contentColor=Color.White,
            disabledContainerColor=Color(0xff34383e),disabledContentColor=Color.LightGray)){
            Text(tr(if(c.sharing)"Применить" else "Начать показ"))
        }})
}
