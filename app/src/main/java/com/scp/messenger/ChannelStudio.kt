package com.scp.messenger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val types=listOf("Фото","Кнопки","Опрос","Розыгрыш","Таймер","Второй канал")
private val paint=listOf(0xff93cbff,0xff99e6db,0xffb6a5ff,0xffffc778,0xff8edbc2,0xffffa7c3).map{Color(it)}
private val symbols=listOf(Icons.Default.Image,Icons.Default.Link,Icons.Default.Poll,Icons.Default.CardGiftcard,Icons.Default.Schedule,Icons.Default.Forum)

@Composable internal fun PostTools(active:Set<Int>,close:()->Unit,select:(Int)->Unit){
    AlertDialog(onDismissRequest=close,containerColor=Color(0xff171b23),title={Text("Добавить к посту",fontSize=19.sp)},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            types.indices.chunked(2).forEach{pair->
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    pair.forEach{i->
                        val shape=RoundedCornerShape(14.dp)
                        Column(Modifier.weight(1f).clip(shape).background(paint[i].copy(alpha=.09f)).clickable{select(i)}.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                                Icon(symbols[i],null,Modifier.size(21.dp),tint=paint[i])
                                if(i in active)Icon(Icons.Default.Check,null,Modifier.size(18.dp),tint=paint[i])
                            }
                            Text(types[i],color=Color.White,fontSize=13.sp,fontWeight=FontWeight.Medium)
                        }
                    }
                }
            }
        }
    },confirmButton={TextButton(onClick=close){Text("Закрыть")}})
}

@Composable internal fun ConfigurePost(kind:Int,original:String,close:()->Unit,save:(String)->Unit){
    var input by remember(kind){mutableStateOf(original)}
    var answers by remember(kind){mutableStateOf(if(original.isBlank())listOf("","") else original.lines())}
    val clean=answers.map{it.trim()}
    val valid=when(kind){
        2->clean.all{it.isNotBlank()} && clean.distinct().size==clean.size
        4->(input.toIntOrNull()?:0) in 1..43200
        5->input.matches(Regex("[a-z][a-z0-9_-]{2,31}"))
        else->true
    }
    val accent=paint[kind]
    AlertDialog(onDismissRequest=close,containerColor=Color(0xff161b22),icon={Icon(symbols[kind],null,tint=accent)},title={Text(types[kind])},
        text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(9.dp)){
            when(kind){
                2->{
                    Text("Вопросом станет текст публикации. Добавьте от 2 до 6 разных вариантов.",fontSize=14.sp)
                    answers.forEachIndexed{i,v->
                        OutlinedTextField(v,{s->answers=answers.toMutableList().apply{set(i,s.replace("\n"," ").replace("\r"," ").take(40))}},singleLine=true,label={Text("Вариант "+(i+1))},trailingIcon={
                            if(answers.size>2)IconButton(onClick={answers=answers.filterIndexed{j,_->j!=i}}){Icon(Icons.Default.Close,"Удалить вариант")}
                        })
                    }
                    if(answers.size<6)TextButton(onClick={answers=answers+""}){Text("+ Добавить вариант",color=accent)}
                    if(clean.filter{it.isNotBlank()}.groupingBy{it}.eachCount().values.any{it>1})Text("Ответы должны отличаться",color=accent)
                }
                3->{
                    Text("Опишите приз и условия в тексте публикации. Под постом появится кнопка участия.")
                    Text("Создатель завершает розыгрыш. Сервер случайно выбирает одного победителя из участников.",fontSize=14.sp,color=accent)
                }
                4->{
                    Text("Отложить публикацию после отправки")
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        listOf(15 to "15 мин",60 to "1 ч",180 to "3 ч",1440 to "Завтра").forEach{(m,t)->FilterChip(input==m.toString(),{input=m.toString()},{Text(t)})}
                    }
                    OutlinedTextField(input,{input=it.filter{c->c in '0'..'9'}.take(5)},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),label={Text("Минуты · до 43 200")})
                    if(valid)Text("Примерно "+java.text.SimpleDateFormat("dd MMMM, HH:mm",java.util.Locale.getDefault()).format(java.util.Date(System.currentTimeMillis()+input.toLong()*60000L)),color=accent)
                }
                5->{
                    Text("Опубликовать сразу в двух каналах. Нужны права на публикацию в обоих.")
                    OutlinedTextField(input,{input=it.trim().removePrefix("@").lowercase().take(32)},label={Text("@адрес канала")},singleLine=true)
                    Text("Голоса и розыгрыши учитываются отдельно.",fontSize=13.sp)
                }
            }
            if(original.isNotBlank())TextButton(onClick={save("")}){Text("Убрать из поста",color=Color(0xffffacac))}
        }},confirmButton={Button(enabled=valid,onClick={save(when(kind){2->clean.joinToString("\n");3->"yes";else->input})}){Text(if(kind==3)"Добавить" else "Готово")}},
        dismissButton={TextButton(onClick=close){Text("Отмена")}})
}

@Composable internal fun ActiveTools(items:Map<Int,String>,pick:(Int)->Unit){
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=10.dp,vertical=4.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
        items.forEach{(i,label)->
            Row(Modifier.clip(RoundedCornerShape(12.dp)).background(paint[i].copy(alpha=.12f)).clickable{pick(i)}.padding(horizontal=10.dp,vertical=7.dp),verticalAlignment=Alignment.CenterVertically){
                Icon(symbols[i],null,Modifier.size(15.dp),tint=paint[i])
                Spacer(Modifier.width(5.dp))
                Text(label,fontSize=12.sp,color=paint[i])
            }
        }
    }
}
