package com.scp.messenger

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable internal fun Shift248(uid:String,choose:()->Unit){
    var state by remember(uid){mutableStateOf<JSONObject?>(null)}
    var error by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    fun fetch(answer:String=""){
        if(busy)return
        busy=true
        scope.launch{
            try{
                state=withContext(Dispatchers.IO){personnel(uid,null,"ledger:shift"+answer)}
                error=""
            }catch(e:Exception){error="Обновите смену. Проверьте соединение и выбранный отдел."}
            finally{busy=false}
        }
    }
    LaunchedEffect(uid){fetch()}
    Row{
        TextButton(onClick={fetch()},enabled=!busy){Text(tr("Обновить смену"))}
        TextButton(onClick=choose){Text(tr("Выбрать отдел"))}
    }
    if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
    if(error.isNotBlank())Text(error,color=Color(0xffffb783))
    val r=state?:return
    val unit=r.optInt("division")
    val count=r.optInt("count")
    val done=r.optInt("submitted")
    val points=r.optInt("points")
    val day=r.optLong("day")
    Text("СМЕНА  /  "+listOf("Чёрный ящик","Ночная эвакуация","Сбой шлюза")[r.optInt("event")],fontWeight=FontWeight.Bold,fontSize=20.sp)
    Text(listOf("Восстановите архив наблюдений.","Соберите группу эвакуации.","Верните питание на пост охраны.")[r.optInt("event")])
    Text(tr("Два сотрудника должны пройти проверку до 03:00 МСК. Каждый участник получит одно очко рейтинга за смену."))
    LinearProgressIndicator(progress=(count/2f).coerceAtMost(1f),modifier=Modifier.fillMaxWidth())
    Text(if(count>=2)"✓ Цель достигнута · участников $count" else "Подтверждения   $count / 2")
    if(done>0)Text("✓ Ваш ответ принят · "+divisions[done])
    else if(unit==0)Text(tr("Для участия выберите отдел."))
    else{
        val quiz=listOf(
            listOf("Сектор 4, пост 3. Код — номер сектора × 10 плюс пост.","34","43","7"),
            listOf("Какой пропуск откроет дверь L4?","L1","L3","L5"),
            listOf("Какой сигнал повторяется в журнале 17 / 23 / 17?","17","23","31"),
            listOf("На посту 12 датчиков, 5 отключены. Сколько работают?","5","7","17")
        )[r.optInt("challenge")]
        Text(quiz.first(),fontWeight=FontWeight.Bold)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            quiz.drop(1).forEachIndexed{i,v->OutlinedButton(enabled=!busy,onClick={fetch(":$day:$unit:$i")}){Text(v)}}
        }
        if(r.optString("feedback").isNotEmpty())Text(r.optString("feedback"))
    }
    Text(tr("ОТДЕЛЫ   //   состав · ответы"),fontWeight=FontWeight.Bold)
    r.optJSONArray("teams")?.let{list->for(i in 0 until list.length()){
        val t=list.getJSONObject(i)
        Text(divisions[t.getInt("division")]+"   /   "+t.getInt("n")+" · "+t.getInt("done"))
    }}
    Text("ЗНАКИ ОТЛИЧИЯ   //   $points очк.",fontWeight=FontWeight.Bold)
    listOf("Ветеран · 7 успешных смен" to (points>=7),"Хранитель · 30 успешных смен" to (points>=30),"Связной · победы в 4 отделах" to (r.optInt("units")>=4)).forEach{(label,won)->
        Text((if(won)"★  " else "☆  ")+label,color=if(won)Color(0xffffcf75) else Color.LightGray)
    }
    Text(tr("РЕЙТИНГ   //   ТОП 20"),fontWeight=FontWeight.Bold)
    r.optJSONArray("top")?.let{list->
        if(list.length()==0)Text(tr("Завершите первую совместную смену."))
        for(i in 0 until list.length()){
            val t=list.getJSONObject(i)
            Text((i+1).toString()+"   @"+t.getString("username")+"   /   "+t.getInt("points"))
        }
    }
}
