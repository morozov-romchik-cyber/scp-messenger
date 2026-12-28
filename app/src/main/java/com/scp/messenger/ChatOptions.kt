package com.scp.messenger

import android.content.SharedPreferences
import android.media.AudioManager
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlin.math.roundToInt

internal val inkChoices=listOf(Color.White,Color(0xffb8dafe),Color(0xffb2eed7),Color(0xffffc6da),Color(0xffdcc9ff),Color(0xffffdc96))
internal data class ChatLook(val font:Int=14,val corners:Int=12,val bubble:Int=0,val name:Int=0,val light:Boolean=false,val motion:Boolean=true,val stickers:Boolean=true,val edges:Boolean=true,val adult:Boolean=false)
internal val LocalChatLook=staticCompositionLocalOf{ChatLook()}
@Composable internal fun lookupLook(revision:Int,p:SharedPreferences):ChatLook{
    val day=when(p.getInt("day",0)){1->true;2->!isSystemInDarkTheme();else->false}
    return ChatLook(p.getInt("font",14),p.getInt("corners",12),p.getInt("bubble",0),p.getInt("name",0),day,p.getBoolean("motion",true),p.getBoolean("stickers",true),p.getBoolean("edges",true),p.getBoolean("adult",false))
}
@Composable internal fun ChatOptions(uid:String,revision:Int,page:Int,p:SharedPreferences,look:ChatLook,edit:(SharedPreferences.Editor)->Unit,wall:()->Unit,close:()->Unit){
    val accent=MaterialTheme.colorScheme.primary
    val context=LocalContext.current
    ChatWindow(close){
        Column(Modifier.fillMaxSize().background(Color.Black).padding(horizontal=18.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                TextButton(onClick=close){Text("←",color=Color.White,fontSize=26.sp)}
                Text(tr(if(page==4)"Конфиденциальность" else "Настройки чатов"),fontSize=20.sp,color=Color.White)
            }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom=40.dp)){
                @Composable fun section(s:String){Text(s,Modifier.padding(top=22.dp,bottom=8.dp),color=accent,fontSize=15.sp)}
                @Composable fun hint(s:String){Text(s,color=Color.LightGray,fontSize=13.sp)}
                @Composable fun line(title:String,value:String,click:()->Unit){
                    Row(Modifier.fillMaxWidth().clickable(onClick=click).heightIn(min=52.dp),verticalAlignment=Alignment.CenterVertically){
                        Text(title,Modifier.weight(1f),color=Color.White)
                        Text(value,color=accent,modifier=Modifier.widthIn(max=145.dp))
                    }
                }
                @Composable fun toggle(key:String,label:String,default:Boolean=true){
                    val v=p.getBoolean(key,default)
                    Row(Modifier.fillMaxWidth().clickable{edit(p.edit().putBoolean(key,!v))}.heightIn(min=52.dp),verticalAlignment=Alignment.CenterVertically){
                        Text(label,Modifier.weight(1f),color=Color.White)
                        Switch(v,{edit(p.edit().putBoolean(key,it))})
                    }
                }
                @Composable fun select(key:String,label:String,values:List<String>,initial:Int=0){
                    var open by remember{mutableStateOf(false)}
                    val v=p.getInt(key,initial)
                    line(label,values[v]){open=true}
                    if(open)AlertDialog(onDismissRequest={open=false},title={Text(label)},text={
                        Column{values.forEachIndexed{i,s->Row(Modifier.fillMaxWidth().clickable{edit(p.edit().putInt(key,i));open=false},verticalAlignment=Alignment.CenterVertically){RadioButton(v==i,null,Modifier.padding(12.dp));Text(s)}}}
                    },confirmButton={TextButton(onClick={open=false}){Text(tr("Закрыть"))}})
                }
                @Composable fun range(key:String,title:String,v:Int,start:Int,end:Int){
                    section(title+" · "+v)
                    Slider(v.toFloat(),{edit(p.edit().putInt(key,it.roundToInt()))},valueRange=start.toFloat()..end.toFloat(),steps=end-start-1)
                }
                @Composable fun colors(key:String,title:String,v:Int){
                    section(title)
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                        inkChoices.forEachIndexed{i,c->Box(Modifier.size(40.dp).background(c,RoundedCornerShape(16.dp)).clickable{edit(p.edit().putInt(key,i))},contentAlignment=Alignment.Center){if(i==v)Text("✓",color=Color.Black)}}
                    }
                }
                if(page==4){
                    section("Это устройство")
                    Text(android.os.Build.MODEL+" · Android "+android.os.Build.VERSION.RELEASE,color=Color.White)
                    DeviceSettings(uid,p,edit)
                    toggle("economy","Экономия запросов Cloudflare")
                    hint("В простое проверка сообщений выполняется реже. Возможна задержка фоновых уведомлений.")
                    section(tr("Конфиденциальность"))

                    var canHide by remember(uid){mutableStateOf(p.getBoolean("canHidePresence",false))}
                    DisposableEffect(p){
                        val listener=SharedPreferences.OnSharedPreferenceChangeListener{_,k->
                            if(k=="canHidePresence")canHide=p.getBoolean("canHidePresence",false)
                        }
                        p.registerOnSharedPreferenceChangeListener(listener)
                        onDispose{p.unregisterOnSharedPreferenceChangeListener(listener)}
                    }
                    if(canHide)toggle("hidePresence",tr("Скрывать мой статус в сети"),false)
                    else hint(tr("Ваш статус в сети виден другим пользователям."))
                    val contacts=listOf("Контакты","Никто")
                    val all=listOf("Все","Контакты","Никто")
                    select("photos","Фото и обложка",contacts)
                    select("bio","О себе",contacts)
                    val birth=p.getString("birth","").orEmpty()
                    line("День рождения",birth.ifBlank{"Указать"}) {
                        android.app.DatePickerDialog(context,{_,_,m,d->edit(p.edit().putString("birth","%02d.%02d".format(java.util.Locale.ROOT,d,m+1)))},2000,0,1).show()
                    }
                    if(birth.isNotBlank()){
                        select("birthVisible","Кто видит дату",contacts,1)
                        TextButton(onClick={edit(p.edit().remove("birth").remove("birthVisible"))}){Text(tr("Удалить дату"))}
                    }
                    select("calls","Звонки",contacts)
                    select("messages","Личные сообщения",all)
                    select("audio","Голосовые сообщения",all)
                    select("gifts","Подарки",all)
                    select("invites","Приглашения в каналы",all)
                    hint("Настройки приёма действуют на новые сообщения. Уже сохранённые копии у собеседников останутся. Пересылка не содержит ссылки на автора.")
                }else{
                    StylePicker(p,revision,edit)
                    range("font","Размер текста сообщений",look.font,12,26)
                    Box(Modifier.fillMaxWidth().background(if(look.light)Color.LightGray else MaterialTheme.colorScheme.surface)){
                    SignalWall(Modifier.matchParentSize())
                    Column(Modifier.fillMaxWidth().padding(12.dp)){
                        val shape=RoundedCornerShape(look.corners.dp)
                        Column(Modifier.background(Color.Black,shape).padding(10.dp)){
                            Text("dex",color=inkChoices[look.name])
                            Text(tr("Когда встречаемся?"),fontSize=look.font.sp,color=Color.White)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(tr("В 19:00 у входа"),Modifier.align(Alignment.End).background(inkChoices[look.bubble],shape).padding(10.dp),color=Color.Black,fontSize=look.font.sp)
                    }
                    }
                    line("Изменить обои","Выбрать ›",wall)
                    colors("name","Цвет имени в списке чатов",look.name)
                    colors("bubble","Цвет моих сообщений",look.bubble)
                    select("day","Фон переписки",listOf("Ночной","Дневной","Как в системе"))
                    range("corners","Скругление сообщений",look.corners,0,28)
                    select("lines","Список чатов",listOf("Две строки","Три строки"))
                    select("swipe","Смахивание влево",listOf("Сменить папку","Закрепить","Удалить чат"))
                    IconPicker()
                    toggle("browser","Встроенный браузер")
                    toggle("motion","Анимации переходов")
                    toggle("stickers","Анимация стикеров")
                    section("Медиафайлы и звук")
                    toggle("edges","Листать медиа нажатием у края")
                    toggle("ear","Поднести и слушать",false)
                    toggle("speak","Поднести и говорить",false)
                    hint("Нужен датчик приближения. В открытом диалоге запись начнётся через 0,8 с, если микрофон уже разрешён. Отправка вручную.")
                    toggle("recordFocus","Пауза музыки при записи")
                    toggle("playFocus","Пауза музыки при прослушивании",false)
                    val manager=context.getSystemService(android.content.Context.AUDIO_SERVICE) as AudioManager
                    val devices=manager.getDevices(AudioManager.GET_DEVICES_INPUTS).filter{it.type in listOf(15,3,7,11,22)}
                    val names=listOf("Системный")+devices.map{it.productName.toString()+" · "+it.id}
                    var show by remember{mutableStateOf(false)}
                    line("Микрофон для голосовых",names[1+devices.indexOfFirst{it.id==p.getInt("mic",-1)}]){show=true}
                    if(show)AlertDialog(onDismissRequest={show=false},title={Text(tr("Микрофон"))},text={Column{names.forEachIndexed{i,n->TextButton(onClick={edit(p.edit().putInt("mic",devices.getOrNull(i-1)?.id?:-1));show=false}){Text(n)}}}},confirmButton={})
                    toggle("adult","Показывать медиа 18+",false)
                    hint("В переписке учитывается отметка #18+ в подписи к фото или видео. Без отметки содержимое не проверяется.")
                    section("Клавиатура")
                    if(android.os.Build.VERSION.SDK_INT>=29){
                        toggle("share","Direct Share",false)
                        hint("Показывать до четырёх недавних собеседников в меню «Поделиться» для текста.")
                    }
                    toggle("enter","Отправка по Enter",false)
                }
            }
        }
    }
}
