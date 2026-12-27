package com.scp.messenger
import androidx.compose.runtime.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

internal object Ink993 {
    const val BASE=1L shl 56
    private val lines=List(2){mutableStateListOf<Long>()}
    val ratios=mutableStateListOf(0f,0f)
    fun reset(i:Int){lines[i].clear();ratios[i]=0f}
    fun accept(i:Int,value:Long){
        val list=lines[i]
        if(value==0L)list.clear()
        else if(value in 1..10000000000000000L){
            if(list.size>=480)list.removeAt(0)
            list.add(value)
        }
    }
    private fun emit(i:Int,value:Long){
        accept(i,value)
        LiveCall.draw993(BASE+i*10000000000000001L+value)
    }
    @Composable fun overlay(i:Int){
        var pen by remember(i){mutableStateOf(false)}
        val ratio=ratios[i]
        if(ratio<=0f)return
        Box(Modifier.fillMaxSize(),contentAlignment=androidx.compose.ui.Alignment.Center){
            Canvas(Modifier.aspectRatio(ratio).then(if(!pen)Modifier else Modifier.pointerInput(i,ratio){
                fun encode(o:Offset)= (o.x/size.width*9999).toLong().coerceIn(0,9999)*10000L+
                    (o.y/size.height*9999).toLong().coerceIn(0,9999)
                var last=0L
                detectDragGestures(onDragStart={last=encode(it)}){change,_->
                    change.consume()
                    val point=encode(change.position)
                    if(last!=point)emit(i,1L+last*100000000L+point)
                    last=point
                }
            })){
                fun pos(n:Long)=Offset((n/10000)*size.width/9999f,(n%10000)*size.height/9999f)
                for(v in lines[i])drawLine(Color(0xffffb524),pos((v-1)/100000000),pos((v-1)%100000000),3.dp.toPx(),androidx.compose.ui.graphics.StrokeCap.Round)
            }
            Row(Modifier.align(androidx.compose.ui.Alignment.TopStart).padding(6.dp)){
                Button(onClick={pen=!pen}){Text(tr(if(pen)"Готово" else "Рисовать"))}
                if(pen)Button(onClick={emit(i,0)}){Text(tr("Стереть"))}
            }
        }
    }
}
