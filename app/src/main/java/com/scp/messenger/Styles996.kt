package com.scp.messenger
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.*
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.json.JSONObject

@Composable internal fun gradient108(card:Showcase?,fallback:Color):androidx.compose.ui.text.TextStyle{
    val rgb=card?.rgb996?:-1
    val start=name996(rgb,fallback)
    return if(card?.gradient108==true && rgb in 0..0xffffff)
        LocalTextStyle.current.copy(brush=androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(start,name996(rgb xor 0xffffff,fallback))))
    else LocalTextStyle.current.copy(color=start)
}
internal fun name996(rgb:Int,fallback:Color):Color{
    if(rgb !in 0..0xffffff)return fallback
    val c=Color(rgb or 0xff000000.toInt())
    return if(c.red*.2126+c.green*.7152+c.blue*.0722<.45)androidx.compose.ui.graphics.lerp(c,Color.White,.52f) else c
}
@Composable internal fun Styles996(uid:String,store:ProfileAppearance,data:JSONObject,update:(JSONObject)->Unit){
    val context=androidx.compose.ui.platform.LocalContext.current
    val prefs=access(context,uid)
    val premium=active246(prefs)
    val slots=if(premium)20 else 2
    var index by remember(uid,slots){mutableIntStateOf(1)}
    val key="look996-"+index
    var saved by remember(key){mutableStateOf(prefs.getString(key,null))}
    var overwrite by remember(key){mutableStateOf(false)}
    val fields=listOf("rim","rgb996","gradient108","banner","portraitLoop","coverLoop","second","emoji","status")
    fun apply(j:JSONObject){store.saveExtras(j);update(j)}
    fun save(){
        val snapshot=JSONObject()
        fields.forEach{if(data.has(it))snapshot.put(it,data.get(it))}
        saved=snapshot.toString()
        prefs.edit().putString(key,saved).apply()
        overwrite=false
    }
    Text(tr("Слоты оформления")+" · $index / $slots")
    Row(Modifier.horizontalScroll(rememberScrollState())){
        (1..slots).forEach{n->FilterChip(index==n,{index=n},{Text(n.toString())})}
    }
    Row{
        TextButton(onClick={if(saved==null)save() else overwrite=true}){Text(tr("Сохранить"))}
        TextButton(enabled=saved!=null,onClick={
            val old=JSONObject(saved!!)
            val fresh=store.extras()
            fields.forEach{field->fresh.remove(field);if(old.has(field))fresh.put(field,old.get(field))}
            apply(fresh)
        }){Text(tr("Применить"))}
    }
    if(overwrite)AlertDialog(onDismissRequest={overwrite=false},title={Text(tr("Заменить оформление?"))},confirmButton={TextButton(onClick={save()}){Text(tr("Подтвердить"))}},dismissButton={TextButton(onClick={overwrite=false}){Text(tr("Отмена"))}})
    if(premium){
        var rgb by remember(data){mutableIntStateOf(data.optInt("rgb996",0x80eedd).coerceIn(0,0xffffff))}
        var gradient by remember(data){mutableStateOf(data.optBoolean("gradient108"))}
        Row{
            Checkbox(gradient,{gradient=it})
            Text(tr("Градиент имени")+" · #%06X".format(rgb),style=gradient108(Showcase(rgb996=rgb,gradient108=gradient),Color.White))
        }
        for(shift in listOf(16,8,0)){
            Slider(((rgb shr shift) and 255).toFloat(),{rgb=(rgb and (255 shl shift).inv()) or (it.toInt() shl shift)},valueRange=0f..255f)
        }
        Row{
            TextButton(onClick={apply(store.extras().put("rgb996",rgb).put("gradient108",gradient))}){Text(tr("Применить"))}
            TextButton(onClick={apply(store.extras().put("rgb996",-1).put("gradient108",false))}){Text(tr("Сбросить"))}
        }
    }
}
