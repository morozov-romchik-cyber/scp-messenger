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

private val types=listOf("Фото","Кнопки","Опрос","Розыгрыш","Таймер","Второй канал","Цена в SC")
private val paint=listOf(0xff93cbff,0xff99e6db,0xffb6a5ff,0xffffc778,0xff8edbc2,0xffffa7c3,0xffffda85).map{Color(it)}
private val symbols=listOf(Icons.Default.Image,Icons.Default.Link,Icons.Default.Poll,Icons.Default.CardGiftcard,Icons.Default.Schedule,Icons.Default.Forum,Icons.Default.Lock)

@Composable internal fun PostTools(active:Set<Int>,close:()->Unit,select:(Int)->Unit){
    AlertDialog(onDismissRequest=close,containerColor=Color(0xff171b23),title={Text(tr("Добавить к посту"),fontSize=19.sp)},text={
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
    },confirmButton={TextButton(onClick=close){Text(tr("Закрыть"))}})
}

@Composable internal fun ConfigurePost(kind:Int,original:String,close:()->Unit,save:(String)->Unit){
    var input by remember(kind){mutableStateOf(if(kind==3 && original.isBlank())"1" else original)}
    var answers by remember(kind){mutableStateOf(if(original.isBlank())listOf("","") else original.lines())}
    val clean=answers.map{it.trim()}
    val valid=when(kind){
        3->(input.toIntOrNull()?:0) in 1..10
        6->(input.toIntOrNull()?:0) in 1..999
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
                    Text(tr("Вопросом станет текст публикации. Добавьте от 2 до 6 разных вариантов."),fontSize=14.sp)
                    answers.forEachIndexed{i,v->
                        OutlinedTextField(v,{s->answers=answers.toMutableList().apply{set(i,s.replace("\n"," ").replace("\r"," ").take(40))}},singleLine=true,label={Text("Вариант "+(i+1))},trailingIcon={
                            if(answers.size>2)IconButton(onClick={answers=answers.filterIndexed{j,_->j!=i}}){Icon(Icons.Default.Close,"Удалить вариант")}
                        })
                    }
                    if(answers.size<6)TextButton(onClick={answers=answers+""}){Text(tr("+ Добавить вариант"),color=accent)}
                    if(clean.filter{it.isNotBlank()}.groupingBy{it}.eachCount().values.any{it>1})Text(tr("Ответы должны отличаться"),color=accent)
                }
                3->{
                    Text(tr("Опишите приз и условия в тексте публикации. Под постом появится кнопка участия."))
                    Text(tr("Владелец завершает розыгрыш. Сервер выбирает разных подписчиков."),fontSize=14.sp,color=accent)
                    OutlinedTextField(input,{input=it.filter{c->c in '0'..'9'}.take(2)},label={Text(tr("Победителей · 1–10"))})
                }
                6->{
                    Text(tr("Только для владельца. Текст и кнопки без фото, опроса, розыгрыша и второго канала. После покупки читатель сможет скопировать пост."))
                    OutlinedTextField(input,{input=it.filter{c->c in '0'..'9'}.take(3)},label={Text(tr("Цена · 1–999 SCP Credits"))})
                }
                4->{
                    Text(tr("Отложить публикацию после отправки"))
                    val ctx=androidx.compose.ui.platform.LocalContext.current
                    TextButton(onClick={
                        val c=java.util.Calendar.getInstance()
                        android.app.DatePickerDialog(ctx,{_,y,m,d->
                            android.app.TimePickerDialog(ctx,{_,hh,mm->
                                c.set(y,m,d,hh,mm,0)
                                input=((c.timeInMillis-System.currentTimeMillis()+59999)/60000).coerceAtLeast(0).toString()
                            },c.get(11),c.get(12),true).show()
                        },c.get(1),c.get(2),c.get(5)).show()
                    }){Text(tr("Выбрать дату и время"))}
                    Text(tr("Задержка отсчитывается при отправке. Проверьте время перед публикацией."),fontSize=12.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        listOf(15 to "15 мин",60 to "1 ч",180 to "3 ч",1440 to "Завтра").forEach{(m,t)->FilterChip(input==m.toString(),{input=m.toString()},{Text(t)})}
                    }
                    OutlinedTextField(input,{input=it.filter{c->c in '0'..'9'}.take(5)},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),label={Text(tr("Минуты · до 43 200"))})
                    if(valid)Text("Примерно "+java.text.SimpleDateFormat("dd MMMM, HH:mm",java.util.Locale.getDefault()).format(java.util.Date(System.currentTimeMillis()+input.toLong()*60000L)),color=accent)
                }
                5->{
                    Text(tr("Опубликовать сразу в двух каналах. Нужны права на публикацию в обоих."))
                    OutlinedTextField(input,{input=it.trim().removePrefix("@").lowercase().take(32)},label={Text(tr("@адрес канала"))},singleLine=true)
                    Text(tr("Голоса и розыгрыши учитываются отдельно."),fontSize=13.sp)
                }
            }
            if(original.isNotBlank())TextButton(onClick={save("")}){Text(tr("Убрать из поста"),color=Color(0xffffacac))}
        }},confirmButton={Button(enabled=valid,onClick={save(when(kind){2->clean.joinToString("\n");else->input})}){Text(if(kind==3)"Добавить" else "Готово")}},
        dismissButton={TextButton(onClick=close){Text(tr("Отмена"))}})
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

@Composable internal fun Dashboard243(id:String,p:org.json.JSONObject,entries:List<org.json.JSONObject>,stats:org.json.JSONObject?,busy:Boolean,request:(String)->Unit){
    var tab by remember(id){mutableStateOf("")}
    val modern=p.optBoolean("channels243")
    val date=remember{java.text.SimpleDateFormat("dd.MM HH:mm",java.util.Locale.getDefault())}
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
        listOf("Просмотры","Календарь","Чёрный список").forEach{label->
            FilterChip(tab==label,{tab=if(tab==label)"" else label},{Text(label)})
        }
    }
    if(tab=="Просмотры"){
        val arr=stats?.optJSONArray("chart")
        val posts=if(arr!=null)List(arr.length()){arr.getJSONObject(it)} else entries.sortedByDescending{it.optLong("stamp")}.take(14)
        val max=posts.maxOfOrNull{it.optInt("views")}?.coerceAtLeast(1)?:1
        Text("Просмотры по публикациям · "+posts.size,fontWeight=FontWeight.Bold)
        if(stats?.has("income")==true)Text("Покупки · "+stats.optInt("sold")+"    Доход · "+stats.optLong("income")+" SC")
        posts.forEach{post->
            val views=post.optInt("views")
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Text(date.format(java.util.Date(post.optLong("stamp"))),fontSize=12.sp)
                LinearProgressIndicator(progress={views.toFloat()/max},modifier=Modifier.weight(1f),color=Color(0xff88beff))
                Text(views.toString(),fontSize=13.sp)
            }
            val reactions=post.optInt("reactions",post.optInt("r1")+post.optInt("r2")+post.optInt("r3"))
            Text("Реакции · $reactions    Комментарии · "+post.optInt("replies"),fontSize=12.sp)
        }
    }else if(tab.isNotEmpty() && !modern)Text(tr("Обновите сервер каналов до версии 0.2.4.3"))
    else if(tab=="Календарь"){
        val agenda=p.optJSONArray("agenda")?:org.json.JSONArray()
        Text(if(agenda.length()==0)"Нет запланированных постов" else "Ближайшие публикации · "+agenda.length())
        var day=""
        for(i in 0 until agenda.length()){
            val row=agenda.getJSONObject(i)
            val stamp=date.format(java.util.Date(row.optLong("stamp")))
            if(day!=stamp.take(5)){day=stamp.take(5);HorizontalDivider();Text(day,fontWeight=FontWeight.Bold)}
            Text(stamp.takeLast(5)+"   "+row.optString("preview"),maxLines=3)
        }
    }else if(tab=="Чёрный список"){
        var user by remember(id){mutableStateOf("")}
        var confirm by remember(id){mutableStateOf(false)}
        OutlinedTextField(user,{user=it.trim().removePrefix("@").lowercase().take(32)},label={Text(tr("@ник подписчика"))},singleLine=true)
        Button(enabled=!busy && user.matches(Regex("[a-z0-9_]{3,32}")),onClick={confirm=true}){Text(tr("Заблокировать"))}
        if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text("Исключить @$user?")},text={Text(tr("Подписка и права помощника будут удалены. Повторный вход будет закрыт до разблокировки."))},
            confirmButton={TextButton(onClick={request("exclude:$id:$user");confirm=false;user=""}){Text(tr("Исключить"))}},
            dismissButton={TextButton(onClick={confirm=false}){Text(tr("Отмена"))}})
        val blocked=p.optJSONArray("excluded")?:org.json.JSONArray()
        for(i in 0 until blocked.length()){
            val name=blocked.getJSONObject(i).getString("username")
            TextButton(enabled=!busy,onClick={request("restore243:$id:$name")}){Text("Разблокировать @$name")}
        }
        if(blocked.length()==100)TextButton(enabled=!busy && user.matches(Regex("[a-z0-9_]{3,32}")),onClick={request("restore243:$id:$user")}){Text(tr("Разблокировать по нику"))}
    }
}
