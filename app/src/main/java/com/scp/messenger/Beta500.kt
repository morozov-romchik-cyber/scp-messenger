package com.scp.messenger

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

@Composable internal fun Beta500(uid:String){
    val p=access(LocalContext.current,uid)
    val lite=LocalLite500.current
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Column(Modifier.weight(1f)){
            Text("Облегчённый режим",fontWeight=FontWeight.Bold)
            Text("Меньше анимаций и фоновых эффектов",style=MaterialTheme.typography.bodySmall)
        }
        Switch(lite,{p.edit().putBoolean("lite500",it).apply()})
    }
    var open by remember(uid){mutableStateOf(false)}
    TextButton(onClick={open=!open}){Text(if(open)"Закрыть панель тестирования" else "Закрытая бета · "+BuildConfig.VERSION_NAME)}
    if(!open)return
    var accessGranted by remember{mutableStateOf(false)}
    var status by remember{mutableStateOf("Проверяем доступ…")}
    LaunchedEffect(uid){
        try{
            accessGranted=withContext(Dispatchers.IO){personnel(uid,null,"beta500").getBoolean("allowed")}
            status=if(accessGranted)"" else "Доступ открывает владелец через карточку пользователя."
        }catch(e:Exception){status="Проверка недоступна. Закройте панель и повторите позже."}
    }
    if(status.isNotBlank())Text(status)
    if(!accessGranted)return
    val tasks=listOf("Вход и профиль","Поиск и первый диалог","Сообщения в обе стороны","Фоновые уведомления","Переход с Wi-Fi на мобильную сеть","Голос и видео","Избранное и копии","Облегчённый режим")
    var topic by remember{mutableIntStateOf(0)}
    var note by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var confirm by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    Text("Выберите проверку. Отметки сохраняются только на телефоне.")
    tasks.forEachIndexed{i,label->
        val k="beta500-pass-$i"
        var ok by remember(k){mutableStateOf(p.getBoolean(k,false))}
        Row(verticalAlignment=Alignment.CenterVertically){
            RadioButton(topic==i,{topic=i},enabled=!busy)
            Text(label,Modifier.weight(1f))
            Checkbox(ok,{ok=it;p.edit().putBoolean(k,it).apply()})
        }
    }
    OutlinedTextField(note,{note=it.replace(Regex("[\\p{Cntrl}]")," ").take(125)},enabled=!busy,
        label={Text("Что произошло и как повторить")},modifier=Modifier.fillMaxWidth(),maxLines=5)
    Text("В Совет O5 уйдут ваш ник, версия, тема и текст. Не указывайте пароли и коды.")
    Button(enabled=!busy && note.isNotBlank(),onClick={confirm=true}){Text("Проверить отзыв")}
    val detail=tasks[topic]+" · "+note.trim()
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text("Отправить в Совет O5?")},
        text={Text(detail)},dismissButton={TextButton(onClick={confirm=false}){Text("Отмена")}},
        confirmButton={Button(onClick={
            confirm=false;busy=true
            scope.launch{
                try{
                    withContext(Dispatchers.IO){check(personnel(uid,null,"feedback500:"+staffText(detail)).getBoolean("ok"))}
                    note="";status="Отзыв отправлен"
                }catch(e:Exception){status="Нет подтверждения. Проверьте доступ и список обращений."}
                finally{busy=false}
            }
        }){Text("Отправить")}})
}
