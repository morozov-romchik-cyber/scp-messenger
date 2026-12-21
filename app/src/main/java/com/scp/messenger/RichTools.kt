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
