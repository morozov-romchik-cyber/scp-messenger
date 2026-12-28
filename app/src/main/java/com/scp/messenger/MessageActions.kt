package com.scp.messenger

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import androidx.compose.runtime.*
import androidx.compose.foundation.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import android.content.Intent
import android.content.Context
import android.widget.Toast

internal fun copyMessage(context:Context,text:String){
    val clip=android.content.ClipData.newPlainText("SCP",text)
    if(android.os.Build.VERSION.SDK_INT>=33)clip.description.extras=android.os.PersistableBundle().apply{putBoolean("android.content.extra.IS_SENSITIVE",true)}
    context.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(clip)
    if(android.os.Build.VERSION.SDK_INT<33)Toast.makeText(context,"Скопировано",0).show()
}
internal suspend fun saveGallery(ctx:Context,name:String,write:(java.io.OutputStream)->Unit){
    val ok=withContext(Dispatchers.IO){runCatching{
        val mime=android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.').lowercase())?:error("mime")
        val video=mime.startsWith("video/")
        val resolver=ctx.contentResolver
        val values=android.content.ContentValues().apply{
            put("_display_name",name.substringAfterLast('/'))
            put("mime_type",mime)
            if(android.os.Build.VERSION.SDK_INT>=29){put("is_pending",1);put("relative_path",if(video)"Movies/SCP" else "Pictures/SCP")}
        }
        val uri=checkNotNull(resolver.insert(if(video)android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI else android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values))
        try{
            checkNotNull(resolver.openOutputStream(uri)).use(write)
            if(android.os.Build.VERSION.SDK_INT>=29){values.clear();values.put("is_pending",0);check(resolver.update(uri,values,null,null)>0)}
        }catch(e:Exception){resolver.delete(uri,null,null);throw e}
    }.isSuccess}
    Toast.makeText(ctx,if(ok)"Сохранено в галерею" else "Не удалось сохранить в галерею",0).show()
}

@Composable internal fun MessageActionsDialog(item:LocalMessage,store:LocalStore,uid:String,deck:ChatDeck,onHistory:()->Unit,onFavorite:()->Unit,onSave:()->Unit,onClose:()->Unit,onReply:()->Unit,
    onEdit:()->Unit,onForward:()->Unit,onSelect:()->Unit,onDelete:(Boolean)->Unit,onReact:(String)->Unit){
    var speech by remember(item.id){mutableStateOf(false)}
    if(speech){SpeechNote(store,item){speech=false};return}
    val note=item.style6()
    val art=isArt(note.text)||note.sticker
    val body=if(art)"" else styledBody(note.text).text.ifBlank{if(item.kind=="file")item.body else ""}
    CompactActions(uid,body,null,if(item.outgoing)null else item.peer,if(item.visual())onSave else null,onReply,
        if(item.peer!="local-favorites")onFavorite else null,onForward,onClose,if(active246(access(LocalContext.current,uid)))reactions246+LocalStore.REACTIONS else LocalStore.REACTIONS,item.reaction,onReact){
         if(item.kind=="file" && !item.linked && item.body.matches(Regex("voice-[0-9]+[.]m4a")) && item.state in setOf("saved","pending","delivered"))ActionRow(Icons.Default.Mic,tr("Расшифровать")){speech=true}
        ActionRow(if(item.id in deck.pins)Icons.Default.Close else Icons.Default.PushPin,if(item.id in deck.pins)"Открепить" else "Закрепить"){deck.toggle(item.id);onClose()}
        if(item.revision>0)ActionRow(Icons.Default.History,"История изменений",onHistory)
        if(item.outgoing&&!art)ActionRow(Icons.Default.Edit,"Редактировать",onEdit)
        ActionRow(Icons.Default.CheckBox,"Выбрать несколько",onSelect)
        ActionRow(Icons.Default.DeleteOutline,"Удалить у себя"){onDelete(false)}
        if(item.outgoing && item.peer!="local-favorites")ActionRow(Icons.Default.DeleteForever,"Удалить у всех"){onDelete(true)}
    }
}
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable internal fun CompactActions(uid:String,body:String,link:String?,peer:String?,save:(()->Unit)?,reply:()->Unit,favorite:(()->Unit)?,forward:()->Unit,close:()->Unit,emojis:List<String>,selected:String?,react:(String)->Unit,more:@Composable ()->Unit={}){
    val ctx=LocalContext.current
    var page by remember{mutableStateOf("")}
    val url=link?:Regex("""(?:https?://|scp://|www\.)[^\s<>]+""").find(body)?.value?.trimEnd('.',',',')')
    if(page=="translate"){Translate994(body){page=""};return}
    if(page=="part"){
        ModalBottomSheet(onDismissRequest=close,containerColor=Color(0xff101010)){
            Column(Modifier.fillMaxWidth().padding(16.dp).navigationBarsPadding()){
                Text(tr("Копировать часть текста"),fontWeight=FontWeight.Bold,fontSize=19.sp)
                Text(tr("Удерживайте текст и выделите фрагмент"),fontSize=12.sp,color=Color.LightGray)
                Box(Modifier.weight(1f,false).verticalScroll(rememberScrollState()).padding(vertical=16.dp)){
                    androidx.compose.foundation.text.selection.SelectionContainer{Text(body)}
                }
                Button(onClick=close,modifier=Modifier.fillMaxWidth()){Text(tr("Закрыть"))}
            }
        }
        return
    }
    if(page=="report"){
        AlertDialog(onDismissRequest=close,title={Text(tr("Пожаловаться"))},text={Column(Modifier.verticalScroll(rememberScrollState())){DispatchForm(uid,"report",peer,if(link==null)"" else "$link ",body)}},confirmButton={TextButton(onClick=close){Text(tr("Закрыть"))}})
        return
    }
    androidx.compose.ui.window.Dialog(onDismissRequest=close){
        Column(Modifier.widthIn(max=305.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(5.dp)){
            Row(Modifier.fillMaxWidth().background(Color(0xff161616),RoundedCornerShape(30.dp)).horizontalScroll(rememberScrollState()).padding(4.dp)){
                emojis.forEach{e->Text(e,Modifier.background(if(selected==e)Color.DarkGray else Color.Transparent,RoundedCornerShape(22.dp)).clickable{react(e);close()}.padding(7.dp),fontSize=23.sp)}
            }
            Column(Modifier.fillMaxWidth().background(Color(0xff101010),RoundedCornerShape(16.dp)).padding(vertical=5.dp)){
                ActionRow(Icons.Default.Reply,"Ответить",reply)
                if(body.isNotBlank()){
                    ActionRow(Icons.Default.Translate,tr("Перевести")){page="translate"}
                    ActionRow(Icons.Default.ContentCopy,"Копировать"){copyMessage(ctx,body);close()}
                    ActionRow(Icons.Default.SelectAll,"Копировать часть текста"){page="part"}
                }
                if(url!=null)ActionRow(Icons.Default.Link,"Копировать ссылку"){copyMessage(ctx,url);close()}
                if(save!=null)ActionRow(Icons.Default.Download,"Сохранить в галерею",save)
                ActionRow(Icons.Default.Forward,"Переслать",forward)
                if(favorite!=null)ActionRow(Icons.Default.Bookmark,"В Избранное",favorite)
                if(body.isNotBlank())ActionRow(Icons.Default.Translate,"Перевести…"){
                    val intent=Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain").putExtra(Intent.EXTRA_PROCESS_TEXT,body).putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY,true)
                    runCatching{ctx.startActivity(Intent.createChooser(intent,"Выберите переводчик"))}.onFailure{Toast.makeText(ctx,"Нет переводчика",0).show()}
                    close()
                }
                if(peer!=null||link!=null)ActionRow(Icons.Default.Report,"Пожаловаться"){page="report"}
                more()
            }
        }
    }
}
@Composable private fun ActionRow(icon:ImageVector,label:String,run:()->Unit){
    Row(Modifier.fillMaxWidth().clickable(onClick=run).heightIn(min=42.dp).padding(horizontal=14.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
        Icon(icon,null,Modifier.size(20.dp),tint=Color.LightGray)
        Spacer(Modifier.width(14.dp))
        Text(tr(label),color=Color.White,fontSize=15.sp)
    }
}

@Composable internal fun PostActions220(uid:String,feed:String,row:org.json.JSONObject,close:()->Unit,submit:(String)->Unit,manage:Boolean=false,forwardNow:Boolean=false){
    val store=PostStore.current?:return
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    val link="scp://channel/$feed?post="+row.optLong("pid")
    val post=ChannelPost.read(row.optString("body"))
    val body=styledBody(post.text).text
    var forward by remember{mutableStateOf(forwardNow)}
    var busy by remember{mutableStateOf(false)}
    fun deliver(peer:String){
        busy=true
        scope.launch{
            val ok=withContext(Dispatchers.IO){runCatching{store.enqueue(peer,post.text+"\n"+link,forwarded=true)}.isSuccess}
            if(ok)RelaySession.current()?.wake?.trySend(Unit)
            Toast.makeText(ctx,if(!ok)"Не удалось сохранить" else if(peer=="local-favorites")"В Избранном" else "В очереди отправки",0).show()
            close()
        }
    }
    fun saveCover(){
        busy=true
        scope.launch{
            try{
                val bytes=withContext(Dispatchers.IO){
                    val image=personnel(uid,null,"cover:"+row.getString("cover")).getString("image")
                    android.util.Base64.decode(image,android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP)
                }
                saveGallery(ctx,"SCP-"+row.optLong("pid")+".jpg"){it.write(bytes)}
            }catch(_:Exception){Toast.makeText(ctx,"Не удалось загрузить обложку",0).show()}
            close()
        }
    }
    val icons=listOf("❤️","🔥","👍")
    val mine=icons.getOrNull(row.optInt("mineReaction")-1)
    if(busy){androidx.compose.ui.window.Dialog(onDismissRequest={}){CircularProgressIndicator()};return}
    if(forward){
        val peers=remember(uid){TrustedPeers(ctx,uid).list()}
        AlertDialog(onDismissRequest=close,title={Text(tr("Переслать текст и ссылку"))},text={
            Column(Modifier.verticalScroll(rememberScrollState())){
                Text(tr("Для открытия ссылки нужна подписка на канал."))
                peers.forEach{peer->TextButton(onClick={deliver(peer.id)}){Text("@"+peer.username)}}
            }
        },confirmButton={TextButton(onClick=close){Text(tr("Закрыть"))}})
    }else CompactActions(uid,body,link,null,if(row.isNull("cover"))null else ::saveCover,
        {submit("thread");close()},{deliver("local-favorites")},{forward=true},close,icons,mine,
        {emoji->submit("react"+if(mine==emoji)0 else icons.indexOf(emoji)+1)}){
            if(manage){
                val pinned=row.optInt("pinned")==1
                ActionRow(if(pinned)Icons.Default.Close else Icons.Default.PushPin,if(pinned)"Открепить" else "Закрепить"){
                    submit(if(pinned)"unpin" else "pin");close()
                }
            }
        }
}
