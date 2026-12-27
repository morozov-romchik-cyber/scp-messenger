package com.scp.messenger

import android.content.SharedPreferences
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import org.json.JSONObject

internal val divisions=listOf("Без подразделения","Научный отдел","Служба безопасности","Медицинская служба","Мобильная опергруппа")
internal val uniforms=listOf(Color.White,Color(0xff5ceadd),Color(0xffd29aff),Color(0xffffc153))
private val finishes=listOf("Стандарт","Криокамера","Аметист","Совет O5")
private val prices=listOf(0,50,100,150)

@Composable internal fun ComplexAlert(){
    val pulse=rememberInfiniteTransition(label="alarm")
    val opacity by pulse.animateFloat(.32f,1f,infiniteRepeatable(tween(1150),RepeatMode.Reverse),label="signal")
    Column(Modifier.fillMaxWidth().background(Color(0xff360d14),RoundedCornerShape(12.dp)).padding(14.dp)){
        Text(tr("SCP   //   ТРЕВОГА КОМПЛЕКСА"),fontFamily=FontFamily.Monospace,fontWeight=FontWeight.Bold,color=Color(0xffffb3b3),fontSize=16.sp)
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(4.dp).background(Color.Red.copy(alpha=opacity)))
    }
}

@Composable internal fun FoundationHub(uid:String,name:String,store:LocalStore,prefs:SharedPreferences,revision:Int,changed:()->Unit,close:()->Unit){
    val scope=rememberCoroutineScope()
    var record by remember{mutableStateOf<JSONObject?>(null)}
    var busy by remember{mutableStateOf(false)}
    var status by remember{mutableStateOf("")}
    var flipped by remember{mutableStateOf(false)}
    var tab by remember{mutableIntStateOf(0)}
    var draft by remember{mutableStateOf("")}
    var pending by remember{mutableStateOf("")}
    var question by remember{mutableStateOf("")}
    var customer by remember{mutableStateOf("")}
    var receipt by remember{mutableStateOf("")}
    var pack by remember{mutableIntStateOf(50)}
    var stats by remember{mutableStateOf<List<Long>?>(null)}
    var xp by remember{mutableLongStateOf(0L)}
    val session260=remember(uid){RelaySession.current()?.takeIf{it.uid==uid}}
    val grants260=session260?.xp260?.collectAsState()?.value
    val currentSC=session260?.credits260?.collectAsState()?.value
    LaunchedEffect(revision,grants260){
        while(isActive){
            val result=withContext(Dispatchers.IO){runCatching{store.missionStats() to store.experience()}}
            result.onSuccess{stats=it.first;xp=it.second}
            delay(30000)
        }
    }
    fun send(action:String){
        if(busy)return
        busy=true
        status=""
        if(action.startsWith("vault:")||action.startsWith("dispatch:"))record=record?.let{JSONObject(it.toString()).apply{remove("posts");remove("level")}}
        scope.launch{
            val result=withContext(Dispatchers.IO){runCatching{personnel(uid,null,action)}}
            result.onSuccess{r->
                session260?.rewards260(r)
                record=r
                prefs.edit().putLong("premiumEnd",r.optLong("premiumEnd")).putLong("serial",r.getLong("serial")).putInt("uniform",r.getInt("skin")).putInt("division",r.getInt("division")).apply()
                changed()
                if(action.startsWith("dispatch:"))draft=""
                if(action.startsWith("paid:")){status="Покупка зачислена";receipt="";customer=""}
                if(action.startsWith("skin:"))status="Оформление применено"
            }.onFailure{status=it.message?.take(140).orEmpty()+" · Проверьте соединение и версию Worker."}
            busy=false
        }
    }
    LaunchedEffect(uid){send("foundation")}
    val skin=prefs.getInt("uniform",0).coerceIn(0,3)
    val accent=uniforms[skin]
    val serial=prefs.getLong("serial",0)
    val root=record?.optBoolean("root")==true
    val level=record?.optInt("clearance")?:0
    val balance=currentSC?:record?.optLong("credits")
    val tabs=listOf("Задания","Отделы","Каналы","Магазин","Коллекция")+if(root)listOf("Оплаты","Выдача SC")else emptyList()
    ChatWindow(close){
        Column(Modifier.fillMaxSize().background(Color(0xff08090b)).padding(horizontal=16.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                TextButton(onClick=close){Text("←",color=Color.White,fontSize=24.sp)}
                Text(tr("Фонд SCP"),Modifier.weight(1f),fontWeight=FontWeight.Bold,fontSize=21.sp)
                TextButton(enabled=!busy,onClick={send("foundation")}){Text(tr("Обновить"))}
            }
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                tabs.forEachIndexed{i,label->FilterChip(tab==i,{tab=i;status=""},{Text(tr(label))})}
            }
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                FilterChip(tab==11,{tab=11},{Text(tr("Операции"))})
                FilterChip(tab==10,{tab=10},{Text("Vault")})
                FilterChip(tab==9,{tab=9},{Text(tr("Смена"))})
                FilterChip(tab==7,{tab=7},{Text(tr("Кошелёк · SC"))})
                FilterChip(tab==8,{tab=8},{Text("✦ Premium")})
            }
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(status.isNotEmpty())Text(status,color=Color(0xffffcb92),fontSize=13.sp)
            key(tab){
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical=12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                    if(tab!=2&&tab!=10){
                        Column(Modifier.fillMaxWidth().background(Color(0xff15181d),RoundedCornerShape(16.dp)).border(1.dp,accent.copy(alpha=.5f),RoundedCornerShape(16.dp)).clickable{flipped=!flipped}.padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                            Text(if(serial>0)"SCP-"+serial.toString().padStart(6,'0') else "Ожидание номера",fontFamily=FontFamily.Monospace,color=accent)
                            if(flipped){
                                Text("ОБОРОТ   //   "+divisions[prefs.getInt("division",0).coerceIn(0,4)],color=accent)
                                Text(listOf("Подразделение не выбрано","Анализ объектов","Охрана периметра","Поддержка персонала","Локализация угроз")[prefs.getInt("division",0).coerceIn(0,4)])
                                TextButton(onClick={tab=9;flipped=false}){Text(tr("К совместному заданию →"))}
                            }else{
                            val address=record?.optString("address").orEmpty()
                            Text(if(address.isBlank())"Сетевой адрес уточняется" else "@"+address,fontWeight=FontWeight.Bold,fontSize=22.sp)
                            if(!address.equals(name,true))Text("Локальное имя · @$name",color=Color.LightGray,fontSize=13.sp)
                            Text(divisions[prefs.getInt("division",0).coerceIn(0,4)])
                            Text((if(level>0)"L$level" else "L—")+"   /   $xp XP   /   "+(balance?.toString()?:"—")+" SC",color=accent) 
                            Text(tr("Нажмите, чтобы перевернуть"),fontSize=12.sp,color=Color.LightGray)
                            }
                        }
                    }
                    val s=stats
                    when(tab){
                        11->Museum995(uid)
                        10->Vault249(uid)
                        9->Shift248(uid){tab=1}
                        8->Premium246(uid,record){send("foundation")}
                        7->Wallet245(uid,record){send("foundation")}
                        0->{
                            Text(tr("Ежедневные задания"),fontSize=20.sp,fontWeight=FontWeight.Bold)
                            Text(tr("Доставьте сообщения или файлы. Отправка в группу считается один раз. Избранное не учитывается."))
                            listOf(3,10,20).forEachIndexed{i,n->
                                val progress=s?.firstOrNull()?.coerceAtMost(n.toLong())?:0L
                                Text("$progress / $n   ·   +"+listOf(10,20,30)[i]+" XP"+if(progress==n.toLong())"   ✓ Начислено" else "")
                                LinearProgressIndicator(progress=progress.toFloat()/n,modifier=Modifier.fillMaxWidth(),color=accent)
                            }
                            Text(tr("Бонусы начисляются автоматически в пределах 300 XP за сутки. Сброс в 03:00 по Москве. Прогресс хранится на устройстве."),color=Color.LightGray)
                        }
                        1->{
                            Text(tr("Выберите подразделение для карточки и профиля. Оно не меняет права и допуск."))
                            divisions.forEachIndexed{i,label->
                                OutlinedButton(enabled=!busy && record!=null,onClick={send("unit:$i")},modifier=Modifier.fillMaxWidth()){Text(if(record?.optInt("division")==i)"✓  "+label else label)}
                            }
                        }
                        2->{
                            Text(tr("Секретные каналы"),fontWeight=FontWeight.Bold,fontSize=21.sp)
                            Text(tr("Доступ проверяется по серверному допуску, независимо от XP. Публикуют администраторы. На сервере хранятся последние 40 записей каждого канала."))
                            listOf("Архив","Лаборатория","Командование","Совет O5").forEachIndexed{i,label->
                                val n=i+2
                                OutlinedButton(onClick={draft="";send("vault:$n")},enabled=level>=n && !busy,modifier=Modifier.fillMaxWidth()){Text("L$n  ·  $label"+if(level<n)"  /  Закрыт" else "")}
                            }
                            record?.takeIf{it.has("posts")}?.let{r->
                                val n=r.getInt("level")
                                Text("ЛЕНТА   //   L$n",color=accent)
                                if(r.optBoolean("publish")){
                                    OutlinedTextField(draft,{draft=it.take(200)},singleLine=true,label={Text(tr("Сводка до 200 символов"))})
                                    Button(onClick={send("dispatch:$n:"+staffText(draft))},enabled=!busy && draft.isNotBlank()){Text("Опубликовать в L$n")}
                                }
                                val posts=r.getJSONArray("posts")
                                if(posts.length()==0)Text(tr("Пока нет публикаций"))
                                repeat(posts.length()){i->
                                    val post=posts.getJSONObject(i)
                                    HorizontalDivider()
                                    Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(post.getLong("stamp"))),fontSize=12.sp,color=Color.LightGray)
                                    Text(post.getString("body"))
                                }
                            }
                        }
                        3->{
                            Text(tr("Рамки профиля"),fontSize=20.sp)
                            Text(tr("SCP Credits (SC) можно купить или получить от SYSADMIN. Сообщите SYSADMIN свой @ник и пакет 50, 100 или 250 SC. Стоимость и оплату согласуйте отдельно. После подтверждения нажмите «Обновить». Не передавайте пароли и данные карт."))
                            finishes.forEachIndexed{i,label->
                                val owned=record?.optJSONArray("owned")
                                val has=i==0 || (0 until (owned?.length()?:0)).any{owned?.optInt(it)==i}
                                OutlinedButton(enabled=!busy && record!=null && i!=skin,onClick={
                                    if(has)send("skin:$i")else{question="Купить «$label» за "+prices[i]+" SC?";pending="skin:$i"}
                                },modifier=Modifier.fillMaxWidth()){Text(label+" · "+when{skin==i->"Выбрано";has->"Применить";else->prices[i].toString()+" SC"},color=uniforms[i])}
                            }
                        }
                        4->{
                            Text(tr("Редкие достижения"),fontSize=20.sp)
                            Text(tr("Открываются автоматически по истории доставок на этом устройстве. Кредиты за них не начисляются."))
                            listOf("Хранитель архива" to "1000 доставок","Ветеран Фонда" to "30 дней с доставками","Неусыпный страж" to "7 дней по 20 и более доставок").forEachIndexed{i,pair->
                                val value=s?.get(listOf(2,1,3)[i])?:0L
                                val target=listOf(1000,30,7)[i]
                                Text((if(value>=target)"★  " else "☆  ")+pair.first,fontSize=18.sp,color=accent)
                                Text(pair.second+" · "+value.coerceAtMost(target.toLong())+" / $target")
                                HorizontalDivider()
                            }
                        }
                        6->if(root){CreditGrant(uid,record?.optString("address").orEmpty(),true){record=it}}
                        5->if(root){
                            Text(tr("Подтверждение внешней оплаты"),fontWeight=FontWeight.Bold)
                            Text(tr("Сначала проверьте поступление средств у платёжного оператора. Используйте уникальный номер операции без персональных данных."))
                            OutlinedTextField(customer,{customer=it.trim().removePrefix("@")},label={Text(tr("@ник"))},singleLine=true)
                            OutlinedTextField(receipt,{receipt=it.trim()},label={Text(tr("ID операции · 6–64 символа"))},singleLine=true)
                            Row{listOf(50,100,250).forEach{n->FilterChip(pack==n,{pack=n},{Text("$n SC")})}}
                            Button(enabled=!busy && customer.matches(Regex("[a-zA-Z0-9_]{3,32}")) && receipt.matches(Regex("[a-zA-Z0-9_-]{6,64}")),onClick={
                                question="Оплата $receipt получена? Зачислить $pack SC пользователю @$customer?"
                                pending="paid:$customer:$pack:$receipt"
                            }){Text(tr("Подтвердить оплату"))}
                        }
                    }
                }
            }
        }
        if(pending.isNotBlank())AlertDialog(onDismissRequest={pending=""},title={Text(question)},confirmButton={TextButton(onClick={send(pending);pending=""}){Text(tr("Подтвердить"))}},dismissButton={TextButton(onClick={pending=""}){Text(tr("Отмена"))}})
    }
}

@Composable internal fun CreditGrant(uid:String,initial:String,self:Boolean=false,expectedPeer:String?=null,updated:(JSONObject)->Unit={}){
    var recipient by remember(initial){mutableStateOf(initial)}
    var value by remember(initial){mutableStateOf("")}
    var token by remember(initial){mutableStateOf("")}
    var confirm by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var status by remember{mutableStateOf("")}
    val scope=rememberCoroutineScope()
    Text(tr("Выдача SCP Credits"),fontWeight=FontWeight.Bold)
    if(self){
        OutlinedTextField(recipient,{recipient=it.trim().removePrefix("@");token="";status=""},enabled=!busy,label={Text(tr("@ник получателя"))},singleLine=true)
        TextButton(enabled=!busy,onClick={recipient=initial;token="";status=""}){Text("Себе · @$initial")}
    }
    OutlinedTextField(value,{value=it.filter{it in '0'..'9'}.take(6);token="";status=""},enabled=!busy,label={Text(tr("От 1 до 999 999 SC"))},singleLine=true)
    Button(enabled=!busy && (value.toIntOrNull()?:0)>0 && recipient.matches(Regex("[a-zA-Z0-9_]{3,32}")),onClick={confirm=true}){
        Text(if(token.isBlank())"Выдать кредиты" else "Повторить запрос")
    }
    if(status.isNotBlank())Text(status)
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text("Выдать "+value.toInt()+" SC пользователю @$recipient?")},text={Text(tr("Начисление от SYSADMIN без покупки. Действие попадёт в журнал."))},
        confirmButton={TextButton(onClick={
            confirm=false;busy=true
            if(token.isEmpty())token=java.util.UUID.randomUUID().toString().replace("-","")
            val action="credit:"+recipient+":"+value.toInt()+":"+token
            scope.launch{
                val r=withContext(Dispatchers.IO){runCatching{
                    val own=PeerIdentity(uid).fingerprint
                    val expected=expectedPeer ?: if(self && initial.equals(recipient,true))own else null
                    if(expected!=null){
                        val actual=if(expected==own)personnel(uid,null,"foundation").getString("address")
                            else personnel(uid,expected,"inspect").getString("username")
                        check(actual.equals(recipient,true)){"Сетевой адрес изменился. Обновите карточку получателя."}
                    }
                    personnel(uid,null,action)
                }}
                r.onSuccess{
                    RelaySession.current()?.takeIf{s->s.uid==uid}?.rewards260(it)
                    if(it.optString("creditRef")==token && it.optString("creditedTo").equals(recipient,true) && it.has("recipientCredits")){
                        status="Начислено "+value.toInt()+" SC · @$recipient · баланс "+it.getLong("recipientCredits")+" SC"
                        token="";value=""
                    }else status="Сервер не подтвердил баланс. Повторите с тем же номером операции."
                    updated(it)
                }
                    .onFailure{status=it.message?:"Ошибка выдачи"}
                busy=false
            }
        }){Text(tr("Выдать"))}},dismissButton={TextButton(onClick={confirm=false}){Text(tr("Отмена"))}})
}
