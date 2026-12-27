package com.scp.messenger
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight

@Composable
internal fun LanguageSettings() {
    val context=LocalContext.current
    var open by remember{mutableStateOf(false)}
    Column(Modifier.fillMaxWidth().background(Color(0xFF111111),RoundedCornerShape(12.dp)).border(1.dp,Color(0xFF444444),RoundedCornerShape(12.dp)).padding(14.dp)) {
        Text(tr("Язык приложения"),fontWeight=FontWeight.Bold,color=Color.White)
        OutlinedButton(onClick={open=true},modifier=Modifier.fillMaxWidth()){Text((if(UiLanguage.preference=="auto")tr("Как на устройстве")+" · " else "")+UiLanguage.choices[UiLanguage.current].orEmpty())}
        StaticLabels.ButtonForLabels()
    }
    if(open) AlertDialog(onDismissRequest={open=false},title={Text(tr("Язык приложения"))},text={
        Column(Modifier.verticalScroll(rememberScrollState())) {
            (linkedMapOf("auto" to tr("Как на устройстве"))+UiLanguage.choices).forEach{(code,label)->
                Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                    RadioButton(selected=UiLanguage.preference==code,onClick={UiLanguage.select(context.applicationContext,code);open=false})
                    TextButton(onClick={UiLanguage.select(context.applicationContext,code);open=false}){Text(label)}
                }
            }
        }
    },confirmButton={TextButton(onClick={open=false}){Text(tr("Закрыть"))}})
}

