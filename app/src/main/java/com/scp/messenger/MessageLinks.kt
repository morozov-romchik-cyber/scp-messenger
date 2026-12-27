package com.scp.messenger

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONObject

internal val channelUri=Regex("scp://channel/(?:@[a-z][a-z0-9_-]{2,31}|[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}(?:[?](?:invite=[a-f0-9-]{36}|post=[0-9]{1,15}))?)")
private val botUri=Regex("scp://bot/[a-zA-Z0-9_-]{1,48}")
private val web=Regex("""(?i)(?:https?://|scp://|www\.)[^\s<>"\u2063]+""")
private fun target(raw:String):String? {
    val url=if(!raw.contains("://") && android.util.Patterns.WEB_URL.matcher(raw).matches())"https://$raw" else raw
    if(channelUri.matches(url.lowercase()))return url.lowercase()
    if(botUri.matches(url))return url
    if(url.any{it.isWhitespace()||it.isISOControl()||it=='\\'} )return null
    val uri=Uri.parse(url)
    return url.takeIf{uri.scheme?.lowercase() in listOf("https","http") && !uri.host.isNullOrEmpty() && uri.userInfo==null}
}

internal val PostStore=staticCompositionLocalOf<LocalStore?>{null}
internal val OpenAddress=compositionLocalOf<(String)->Unit>{{}}
@Composable internal fun LinkHost(uid:String,user:JSONObject,store:LocalStore,content:@Composable ()->Unit){
    var stack by remember(uid){mutableStateOf(emptyList<String>())}
    var preview by remember(uid){mutableStateOf<String?>(null)}
    val context=LocalContext.current
    val open:(String)->Unit={ raw->
        val url=target(raw)
        when {
            url==null -> Unit
            url.startsWith("scp://bot/") && url!="scp://bot/scp-helper" ->
                android.widget.Toast.makeText(context,"Пользовательские боты пока недоступны",android.widget.Toast.LENGTH_SHORT).show()
            url.startsWith("scp://") -> if(url !in stack && stack.size<6)stack=stack+url
                else android.widget.Toast.makeText(context,"Вернитесь назад к открытому чату",android.widget.Toast.LENGTH_SHORT).show()
            else -> preview=url
        }
    }
    CompositionLocalProvider(OpenAddress provides open,PostStore provides store){
        content()
        stack.forEachIndexed { index,url->key(index,url){
            val close:()->Unit={stack=stack.take(index)}
            if(channelUri.matches(url))ChannelBrowser(uid,false,url.substringAfterLast('/'),close)
            else {
                val xp by produceState(0L,uid){value=withContext(Dispatchers.IO){runCatching{store.experience()}.getOrDefault(0L)}}
                HelperChat(uid,user,xp,profileLevel(xp,user),close)
            }
        }}
        preview?.let{url->
            AlertDialog(onDismissRequest={preview=null},title={Text(tr("Открыть ссылку?"))},
                text={Text(url,Modifier.verticalScroll(rememberScrollState()))},
                confirmButton={TextButton(onClick={
                    preview=null
                    runCatching{
                        val intent=Intent(Intent.ACTION_VIEW,Uri.parse(url).normalizeScheme()).addCategory(Intent.CATEGORY_BROWSABLE)
                        if(context.getSharedPreferences("scp_presence_"+uid,0).getBoolean("browser",true)){
                            val tab=Intent("android.support.customtabs.action.CustomTabsService")
                            val provider=context.packageManager.queryIntentServices(tab,0).firstOrNull()?.serviceInfo?.packageName
                            if(provider!=null){
                                intent.setPackage(provider)
                                intent.putExtras(android.os.Bundle().apply{putBinder("android.support.customtabs.extra.SESSION",null)})
                            }
                        }
                        context.startActivity(intent)
                    }
                        .onFailure{android.widget.Toast.makeText(context,"Не удалось открыть ссылку",android.widget.Toast.LENGTH_SHORT).show()}
                }){Text(tr("Открыть"))}},dismissButton={TextButton(onClick={preview=null}){Text(tr("Отмена"))}})
        }
    }
}

@Composable internal fun MessageText(value:String,modifier:Modifier=Modifier,color:Color=Color.Unspecified,fontSize:TextUnit=TextUnit.Unspecified){
    val open by rememberUpdatedState(OpenAddress.current)
    val channel=value.trim().lowercase()
    if(channelUri.matches(channel)){
        Text(if("?invite=" in channel)"Приглашение в канал  ↗" else "Открыть канал  ↗",
            modifier.clickable{open(channel)}.padding(vertical=8.dp),color=color,
            fontSize=18.sp,fontWeight=androidx.compose.ui.text.font.FontWeight.Bold)
        return
    }
    val rich=remember(value){
        val styled=styledBody(value)
        val value=styled.text
        buildAnnotatedString {
            append(value)
            styled.spans.forEach{addStyle(it.item,it.start,it.end)}
            val explicit=web.findAll(value).toList()
            val domains=android.util.Patterns.WEB_URL.toRegex().findAll(value).filter { d->
                !d.value.contains("://") && value.getOrNull(d.range.first-1)!='@' &&
                    explicit.none { it.range.first<=d.range.last && d.range.first<=it.range.last }
            }
            for(m in explicit.asSequence()+domains){
                val raw=m.value.trimEnd('.',',','!',':',';','?','»',']','…').let{
                    if(it.endsWith(")") && it.count{c->c==')'}>it.count{c->c=='('})it.dropLast(1) else it
                }
                val url=target(raw)?:continue
                addLink(LinkAnnotation.Clickable(url,TextLinkStyles(style=SpanStyle(textDecoration=TextDecoration.Underline))){open(url)},
                    m.range.first,m.range.first+raw.length)
            }
        }
    }
    Text(rich,modifier,color=color,fontSize=fontSize)
}

internal data class PostButton(val label:String,val url:String)
internal data class ChannelPost(val text:String,val buttons:List<PostButton>){
    // Visible fallback for older readers. Boundary markers protect whitespace from legacy trim().
    fun wire():String {
        if(buttons.isEmpty() && text.trim()==text && !text.startsWith(mark))return text
        return mark+text+mark+buttons.joinToString(""){"\n["+it.label+"]("+it.url+")"}+mark
    }
    companion object {
        private const val mark="\u2063"
        private val row=Regex("""\[([^\]\r\n]{1,32})\]\((.+)\)""")
        fun read(raw:String):ChannelPost{
            val plain=ChannelPost(raw,emptyList())
            if(raw.length<3 || !raw.startsWith(mark)||!raw.endsWith(mark))return plain
            val inner=raw.drop(1).dropLast(1)
            val split=inner.lastIndexOf(mark)
            if(split<0)return plain
            val buttons=inner.substring(split+1).split('\n').drop(1).map{
                val m=row.matchEntire(it)?:return plain
                val url=target(m.groupValues[2])?:return plain
                PostButton(m.groupValues[1],url)
            }
            val post=ChannelPost(inner.take(split),buttons)
            return if(buttons.size<=4 && post.wire()==raw)post else plain
        }
    }
}

@Composable internal fun PostKeyboard(buttons:List<PostButton>,open:((String)->Unit)?=null){
    if(buttons.isEmpty())return
    val rows=if(buttons.size%2==1)listOf(buttons.take(1))+buttons.drop(1).chunked(2) else buttons.chunked(2)
    rows.forEachIndexed{i,row->
        Row(Modifier.fillMaxWidth().padding(top=4.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)){
            row.forEachIndexed{j,button->
                val end=i==rows.lastIndex
                val shape=RoundedCornerShape(4.dp,4.dp,if(end && j==row.lastIndex)14.dp else 4.dp,if(end && j==0)14.dp else 4.dp)
                Box(Modifier.weight(1f).clip(shape).background(Color(0xff242933))
                    .then(if(open!=null)Modifier.clickable{open(button.url)} else Modifier)
                    .heightIn(min=39.dp).padding(horizontal=6.dp,vertical=6.dp),contentAlignment=Alignment.Center){
                    Text(button.label,color=Color(0xffe2ecff),fontSize=14.sp,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}

@Composable internal fun PostEditor(initial:List<PostButton>,body:String,close:()->Unit,save:(List<PostButton>)->Unit){
    var rows by remember{mutableStateOf(initial)}
    var label by remember{mutableStateOf("")}
    var url by remember{mutableStateOf("")}
    val link=target(url.trim())
    val pending=label.isNotBlank()||url.isNotBlank()
    val result=if(pending)rows+PostButton(label.trim(),link.orEmpty()) else rows
    val length=ChannelPost(body,result).wire().length
    AlertDialog(onDismissRequest=close,title={Text(tr("Кнопки под постом"))},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
            PostKeyboard(result)
            rows.forEachIndexed{i,b->
                Row{
                    TextButton(onClick={label=b.label;url=b.url;rows=rows.filterIndexed{n,_->n!=i}},enabled=!pending,modifier=Modifier.weight(1f)){Text(b.label)}
                    TextButton(onClick={rows=rows.filterIndexed{n,_->n!=i}}){Text(tr("Убрать"))}
                }
            }
            if(rows.size<4){
                OutlinedTextField(label,{label=it.replace("]","").take(32)},singleLine=true,label={Text(tr("Название кнопки"))})
                OutlinedTextField(url,{url=it.trim().take(400)},singleLine=true,label={Text(tr("Адрес"))})
                Text(tr("Вставьте https:// или ссылку из профиля канала. Закрытый канал доступен подписчикам."),style=MaterialTheme.typography.bodySmall)
                TextButton(onClick={url="scp://bot/scp-helper"}){Text(tr("Вставить ссылку на SCP-Helper"))}
                if(rows.size<3)OutlinedButton(enabled=label.isNotBlank()&&link!=null&&length<=400,onClick={rows=result;label="";url=""}){Text(tr("Ещё кнопка"))}
            }
            Text("Пост с кнопками · $length / 400")
        }
    },confirmButton={TextButton(enabled=length<=400 && (!pending || (label.isNotBlank()&&link!=null)),onClick={save(result)}){Text(tr("Готово"))}},
        dismissButton={TextButton(onClick=close){Text(tr("Отмена"))}})
}
