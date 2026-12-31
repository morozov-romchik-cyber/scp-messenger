package com.scp.messenger

import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable internal fun AudioPanel999(){
    val c=LiveCall
    val room=c.room999
    val context=LocalContext.current
    if(room==null){
        if(c.network999.isNotBlank())Text(c.network999,style=MaterialTheme.typography.bodySmall)
        Text("@"+c.label+" · "+(c.volume999*100).toInt()+"%")
        Slider(c.volume999,{c.level999(it)})
    }else{
        Text(room.room.display+" · "+room.count+"/10")
        for(i in room.windows().filter{it%2==0}){
            val user=room.at(i)?:continue
            Text(user.name+" · "+(user.volume*100).toInt()+"%")
            Slider(user.volume,{user.level(it)})
        }
    }
    Text(tr("Выход звука"),style=MaterialTheme.typography.titleMedium)
    if(Build.VERSION.SDK_INT<31)TextButton(onClick={c.speaker()}){Text(tr(if(c.loud)"Телефон" else "Динамик"))}
    if(Build.VERSION.SDK_INT>=31){
        val am=context.getSystemService(AudioManager::class.java)?:return
        var chosen by remember{mutableStateOf(am.communicationDevice?.id)}
        for(device in am.availableCommunicationDevices){
            val name=when(device.type){
                AudioDeviceInfo.TYPE_BUILTIN_EARPIECE->tr("Телефон")
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER->tr("Динамик")
                else->device.productName.toString()
            }
            TextButton(modifier=Modifier.fillMaxWidth(),onClick={
                if(runCatching{am.setCommunicationDevice(device)}.getOrDefault(false)){
                    chosen=device.id
                    c.loud=device.type==AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    c.routed999=true
                }
            }){Text((if(chosen==device.id)"✓  " else "")+name)}
        }
    }
    Spacer(Modifier.height(4.dp))
}
