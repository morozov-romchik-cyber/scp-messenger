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

@Composable
internal fun MessageActionsDialog(item: LocalMessage, onClose: ()->Unit, onReply: ()->Unit,
    onEdit: ()->Unit, onForward: ()->Unit, onSelect: ()->Unit, onDelete: (Boolean)->Unit, onReact: (String)->Unit) {
    val clipboardContext=androidx.compose.ui.platform.LocalContext.current
    AlertDialog(onDismissRequest = onClose, containerColor = Color(0xFF111111),
        title = { Text(tr("Действия с сообщением"), fontWeight = FontWeight.Bold, fontSize = 18.sp) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    LocalStore.REACTIONS.take(4).forEach { emoji -> ReactionButton(emoji,item.reaction==emoji) { onReact(emoji) } }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    LocalStore.REACTIONS.drop(4).forEach { emoji -> ReactionButton(emoji,item.reaction==emoji) { onReact(emoji) } }
                }
                HorizontalDivider(color = Color.DarkGray)
                val copyText=if(item.kind=="file")item.caption.ifBlank{item.body} else item.body
                if(item.state !in setOf("hidden","revoked") && item.kind in setOf("text","file") && copyText.isNotBlank())
                    ActionRow(Icons.Default.ContentCopy,"Копировать"){copyMessage(clipboardContext,copyText);onClose()}
                ActionRow(Icons.Default.Reply,tr("Ответить"),onReply)
                if(item.outgoing && item.state !in setOf("hidden","revoked") && item.kind in setOf("text","file")) ActionRow(Icons.Default.Edit,tr("Редактировать"),onEdit)
                ActionRow(Icons.Default.Forward,tr("Переслать в другой чат"),onForward)
                ActionRow(Icons.Default.CheckBox,tr("Выбрать несколько"),onSelect)
                ActionRow(Icons.Default.DeleteOutline,tr("Удалить у себя")) { onDelete(false) }
                if(item.outgoing && item.peer!="local-favorites") ActionRow(Icons.Default.DeleteForever,tr("Удалить у всех")) { onDelete(true) }
            }
        }, confirmButton = { TextButton(onClick = onClose) { Text(tr("Закрыть")) } })
}

@Composable
private fun ReactionButton(emoji: String, selected: Boolean, onClick: ()->Unit) {
    if(selected) FilledTonalButton(onClick=onClick,contentPadding=PaddingValues(7.dp)) { Text(emoji,fontSize=22.sp) }
    else TextButton(onClick=onClick,contentPadding=PaddingValues(7.dp)) { Text(emoji,fontSize=22.sp) }
}

@Composable
private fun ActionRow(icon: ImageVector, label: String, onClick: ()->Unit) {
    TextButton(onClick=onClick,modifier=Modifier.fillMaxWidth(),contentPadding=PaddingValues(horizontal=4.dp,vertical=8.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Icon(icon,null,tint=Color.White)
            Spacer(Modifier.width(12.dp))
            Text(label,color=Color.White)
        }
    }
}


internal fun copyMessage(context:android.content.Context,text:String){
    val clip=android.content.ClipData.newPlainText("SCP",text)
    if(android.os.Build.VERSION.SDK_INT>=33)clip.description.extras=android.os.PersistableBundle().apply{putBoolean("android.content.extra.IS_SENSITIVE",true)}
    context.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(clip)
    if(android.os.Build.VERSION.SDK_INT<33)android.widget.Toast.makeText(context,"Скопировано",android.widget.Toast.LENGTH_SHORT).show()
}
