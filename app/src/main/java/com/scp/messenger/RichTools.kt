package com.scp.messenger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp

internal data class StyledBody(val text:String,val spans:List<AnnotatedString.Range<SpanStyle>>)
internal fun styledBody(s:String):StyledBody{
    val spans=mutableListOf<AnnotatedString.Range<SpanStyle>>()
    val pattern=Regex("""⟪([biusm])⟫([\s\S]*?)⟪/⟫""")
    val rendered=StringBuilder()
    var pos=0
    for(m in pattern.findAll(s)){
        rendered.append(s,pos,m.range.first)
        val start=rendered.length
        rendered.append(m.groupValues[2])
        val style=when(m.groupValues[1]){
            "b"->SpanStyle(fontWeight=FontWeight.Bold)
            "i"->SpanStyle(fontStyle=FontStyle.Italic)
            "u"->SpanStyle(textDecoration=TextDecoration.Underline)
            "s"->SpanStyle(textDecoration=TextDecoration.LineThrough)
            else->SpanStyle(fontFamily=FontFamily.Monospace)
        }
        spans.add(AnnotatedString.Range(style,start,rendered.length))
        pos=m.range.last+1
    }
    return StyledBody(rendered.append(s.substring(pos)).toString(),spans)
}
@Composable internal fun FormatButton(text:String,direct:Boolean=false,exit:()->Unit={},change:(String)->Unit){
    var editing by remember{mutableStateOf(direct)}
    if(!direct)OutlinedButton(onClick={editing=true},modifier=Modifier.fillMaxWidth()){Text("Редактор текста")}
    if(!editing)return
    val context=LocalContext.current
    var v by remember{mutableStateOf(TextFieldValue(text,TextRange(0,text.length)))}
    val clipboard=context.getSystemService(android.content.ClipboardManager::class.java)
    fun replace(value:String){
        val a=v.selection.min
        val b=v.selection.max
        v=TextFieldValue(v.text.replaceRange(a,b,value),TextRange(a+value.length))
    }
    val dictation=androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()){result->
        result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let{replace(it)}
    }
    AlertDialog(onDismissRequest={editing=false;exit()},title={Text("Красивый писатель")},text={Column(Modifier.verticalScroll(rememberScrollState())){
        Text("Выделите фрагмент или оформите весь текст",style=MaterialTheme.typography.bodySmall)
        Row(Modifier.horizontalScroll(rememberScrollState())){
            listOf("b" to "𝐁","i" to "𝐼","u" to "U̲","s" to "S̶","m" to "< >","x" to "Сброс").forEach{(code,label)->
                TextButton(contentPadding=PaddingValues(4.dp),modifier=Modifier.widthIn(max=50.dp),onClick={
                    if(v.selection.collapsed)v=v.copy(selection=TextRange(0,v.text.length))
                    val part=styledBody(v.text.substring(v.selection.min,v.selection.max)).text
                    replace(if(code=="x")part else "⟪$code⟫$part⟪/⟫")
                }){Text(label)}
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())){
            TextButton(onClick={copyMessage(context,styledBody(v.text.substring(v.selection.min,v.selection.max).ifBlank{v.text}).text)}){Text("Копия")}
            TextButton(onClick={clipboard?.primaryClip?.getItemAt(0)?.text?.let{replace(it.toString())}}){Text("Вставка")}
            TextButton(onClick={replace("https://")}){Text("Ссылка")}
            TextButton(onClick={runCatching{dictation.launch(android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM))}.onFailure{android.widget.Toast.makeText(context,"Диктовка недоступна",0).show()}}){Text("Микрофон")}
        }
        OutlinedTextField(v,{v=it},maxLines=5)
        Text("Предпросмотр",style=MaterialTheme.typography.labelSmall)
        MessageText(v.text)
    }},confirmButton={TextButton(enabled=v.text.toByteArray().size<=LanTransport.MAX_BYTES-40,onClick={change(v.text);editing=false;exit()}){Text("Готово")}},dismissButton={TextButton(onClick={editing=false;exit()}){Text("Отмена")}})
}
