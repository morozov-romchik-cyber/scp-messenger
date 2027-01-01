package com.scp.messenger

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.Color
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable internal fun AudioPanel999(routes:Routes117=rememberRoutes117()){
    val c=LiveCall
    val room=c.room999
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
    for(device in routes.options){
        TextButton(modifier=Modifier.fillMaxWidth(),onClick={routes.select(device)}){
            Text((if(routes.current==device.id)"✓  " else "")+device.label())
        }
    }
    Spacer(Modifier.height(4.dp))
}

private const val EAR117=AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
private const val SPEAKER117=AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
private const val SCO117=AudioDeviceInfo.TYPE_BLUETOOTH_SCO

internal data class Route117(val id:Int,val type:Int,val name:String){
    fun label()=when(type){
        EAR117->tr("Телефон")
        SPEAKER117->tr("Динамик")
        SCO117,AudioDeviceInfo.TYPE_BLE_HEADSET,AudioDeviceInfo.TYPE_HEARING_AID->"Bluetooth"+if(name.isBlank())"" else " · "+name
        else->name.ifBlank{tr("Гарнитура")}
    }
    fun icon()=when(type){
        EAR117->Icons.Default.PhoneAndroid
        SPEAKER117->Icons.Default.VolumeUp
        SCO117,AudioDeviceInfo.TYPE_BLE_HEADSET,AudioDeviceInfo.TYPE_HEARING_AID->Icons.Default.Bluetooth
        else->Icons.Default.Headset
    }
}

@Suppress("DEPRECATION")
internal class Routes117(private val app:android.content.Context){
    val am=app.getSystemService(AudioManager::class.java)!!
    var options by mutableStateOf(emptyList<Route117>())
    var current by mutableIntStateOf(-1)
    fun refresh(){
        runCatching{
            if(Build.VERSION.SDK_INT>=31){
                options=am.availableCommunicationDevices.map{Route117(it.id,it.type,it.productName.toString())}
                current=am.communicationDevice?.id ?: -1
            }else{
                val outputs=am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                options=outputs.filter{it.type in listOf(EAR117,SPEAKER117,SCO117)}.distinctBy{it.type}.map{Route117(it.type,it.type,"")}
                if(options.none{it.type==SCO117} && LiveCall.sco117){
                    LiveCall.sco117=false
                    am.stopBluetoothSco()
                    am.isBluetoothScoOn=false
                }
                current=when{am.isBluetoothScoOn->SCO117;am.isSpeakerphoneOn->SPEAKER117;am.isWiredHeadsetOn->-1;else->EAR117}
            }
        }.onFailure{options=emptyList();current=-1}
    }
    fun select(route:Route117){
        val ok=runCatching{
            if(Build.VERSION.SDK_INT>=31){
                val device=am.availableCommunicationDevices.firstOrNull{it.id==route.id && it.type==route.type}
                if(device!=null && am.setCommunicationDevice(device)){
                    LiveCall.routed999=true
                    true
                }else false
            }else{
                if(route.type==SCO117){
                    if(!LiveCall.sco117){
                        am.isSpeakerphoneOn=false
                        am.startBluetoothSco()
                        LiveCall.sco117=true
                        am.isBluetoothScoOn=true
                    }
                }else{
                    if(LiveCall.sco117 || am.isBluetoothScoOn){
                        am.stopBluetoothSco()
                        am.isBluetoothScoOn=false
                        LiveCall.sco117=false
                    }
                    am.isSpeakerphoneOn=route.type==SPEAKER117
                }
                true
            }
        }.getOrDefault(false)
        if(ok)LiveCall.loud=route.type==SPEAKER117
        else android.widget.Toast.makeText(app,tr("Не удалось переключить звук"),android.widget.Toast.LENGTH_SHORT).show()
        refresh()
    }
}

@Composable internal fun rememberRoutes117():Routes117{
    val app=LocalContext.current.applicationContext
    val routes=remember(LiveCall.token995){Routes117(app)}
    DisposableEffect(routes){
        val callback=object:AudioDeviceCallback(){
            override fun onAudioDevicesAdded(addedDevices:Array<out AudioDeviceInfo>){routes.refresh()}
            override fun onAudioDevicesRemoved(removedDevices:Array<out AudioDeviceInfo>){routes.refresh()}
        }
        routes.am.registerAudioDeviceCallback(callback,android.os.Handler(android.os.Looper.getMainLooper()))
        routes.refresh()
        onDispose{routes.am.unregisterAudioDeviceCallback(callback)}
    }
    if(Build.VERSION.SDK_INT>=31){
        DisposableEffect(routes){
            val listener=AudioManager.OnCommunicationDeviceChangedListener{routes.refresh()}
            routes.am.addOnCommunicationDeviceChangedListener(app.mainExecutor,listener)
            onDispose{routes.am.removeOnCommunicationDeviceChangedListener(listener)}
        }
    }else LaunchedEffect(routes,LiveCall.loud,LiveCall.stage){routes.refresh()}
    return routes
}

@Composable internal fun Output117(routes:Routes117){
    var open by remember{mutableStateOf(false)}
    val chosen=routes.options.firstOrNull{it.id==routes.current}
    Box{
        Compact116(chosen?.icon()?:Icons.Default.Headset,"Выход звука",Color.White){routes.refresh();open=true}
        DropdownMenu(expanded=open,onDismissRequest={open=false},containerColor=Color(0xff0d0e10)){
            if(routes.options.isEmpty())Text(tr("Нет доступных устройств"),Modifier.padding(16.dp),color=Color.White)
            for(route in routes.options){
                DropdownMenuItem(text={Text(route.label(),color=Color.White)},
                    leadingIcon={Icon(route.icon(),null,tint=Color.White)},
                    trailingIcon={if(routes.current==route.id)Icon(Icons.Default.Check,null,tint=Color(0xff70efbb))},
                    onClick={open=false;routes.select(route)})
            }
        }
    }
}
