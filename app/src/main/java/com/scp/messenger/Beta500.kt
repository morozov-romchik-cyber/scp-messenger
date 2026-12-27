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
            Text(tr("Облегчённый режим"),fontWeight=FontWeight.Bold)
            Text(tr("Меньше анимаций и фоновых эффектов"),style=MaterialTheme.typography.bodySmall)
        }
        Switch(lite,{p.edit().putBoolean("lite500",it).apply()})
    }
    var open by remember(uid){mutableStateOf(false)}
    TextButton(onClick={open=!open}){Text(if(open)tr("Закрыть панель тестирования") else tr("Открытая бета")+" · "+BuildConfig.VERSION_NAME)}
    if(!open)return
    var status by remember{mutableStateOf("")}
    if(status.isNotBlank())Text(status)
    val tasks=listOf("Вход и профиль","Поиск и первый диалог","Сообщения в обе стороны","Фоновые уведомления","Переход с Wi-Fi на мобильную сеть","Голос и видео","Избранное и копии","Облегчённый режим")
    var topic by remember{mutableIntStateOf(0)}
    var note by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var confirm by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    Text(tr("Выберите проверку. Отметки сохраняются только на телефоне."))
    tasks.forEachIndexed{i,label->
        val k="beta-"+BuildConfig.VERSION_NAME+"-pass-"+i
        var ok by remember(k){mutableStateOf(p.getBoolean(k,false))}
        Row(verticalAlignment=Alignment.CenterVertically){
            RadioButton(topic==i,{topic=i},enabled=!busy)
            Text(label,Modifier.weight(1f))
            Checkbox(ok,{ok=it;p.edit().putBoolean(k,it).apply()})
        }
    }
    OutlinedTextField(note,{note=it.replace(Regex("[\\p{Cntrl}]")," ").take(125)},enabled=!busy,
        label={Text(tr("Что произошло и как повторить"))},modifier=Modifier.fillMaxWidth(),maxLines=5)
    Text(tr("В Совет O5 уйдут ваш ник, версия, тема и текст. Не указывайте пароли и коды."))
    Button(enabled=!busy && note.isNotBlank(),onClick={confirm=true}){Text(tr("Проверить отзыв"))}
    val detail="[BETA "+BuildConfig.VERSION_NAME+"] "+tasks[topic]+" · "+note.trim()
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text(tr("Отправить в Совет O5?"))},
        text={Text(detail)},dismissButton={TextButton(onClick={confirm=false}){Text(tr("Отмена"))}},
        confirmButton={Button(onClick={
            confirm=false;busy=true
            scope.launch{
                try{
                    withContext(Dispatchers.IO){check(personnel(uid,null,"o5:"+staffText(detail)).getBoolean("ok"))}
                    note="";status="Отзыв отправлен"
                }catch(e:Exception){status="Нет подтверждения. Проверьте сеть и лимит открытых обращений."}
                finally{busy=false}
            }
        }){Text(tr("Отправить"))}})
}
