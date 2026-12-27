package com.scp.messenger

import android.content.*
import android.content.pm.PackageManager
import android.hardware.*
import android.media.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private fun components(c:Context)=(0..4).map{ComponentName(c,c.packageName+".SCP"+it)}
@Composable internal fun IconPicker(){
    val c=LocalContext.current
    val pm=c.packageManager
    val aliases=components(c)
    val names=listOf("Белый","Голубой","Чёрный","Оранжевый","Розовый")
    var pick by remember{mutableIntStateOf(aliases.indexOfFirst{pm.getComponentEnabledSetting(it)==1}.coerceAtLeast(0))}
    var show by remember{mutableStateOf(false)}
    TextButton(onClick={show=true}){Text("Значок SCP  ·  "+names[pick],color=Color.White)}
    if(show)AlertDialog(onDismissRequest={show=false},title={Text(tr("Значок приложения"))},text={
        Column{
            names.forEachIndexed{i,label->
                TextButton(onClick={
                    runCatching{
                        pm.setComponentEnabledSetting(aliases[i],1,PackageManager.DONT_KILL_APP)
                        aliases.filterIndexed{n,_->n!=i}.forEach{pm.setComponentEnabledSetting(it,2,PackageManager.DONT_KILL_APP)}
                        pick=i
                    }.onFailure{android.widget.Toast.makeText(c,"Не удалось сменить значок",0).show()}
                    show=false
                }){Text(if(i==pick)"✓  "+label else label)}
            }
            Text(tr("Рабочий стол может обновиться с задержкой."))
        }
    },confirmButton={TextButton(onClick={show=false}){Text(tr("Закрыть"))}})
}

@Composable internal fun EarControl(player:VoicePlayer,listen:Boolean,talk:Boolean,playing:String?,start:()->Unit,cancel:()->Unit){
    val c=LocalContext.current
    val view=androidx.compose.ui.platform.LocalView.current
    val begin by rememberUpdatedState(start)
    val stop by rememberUpdatedState(cancel)
    var near by remember{mutableStateOf(false)}
    DisposableEffect(listen,talk){
        val sensors=c.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val proximity=sensors.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        var ready=false
        val observer=object:SensorEventListener{
            override fun onAccuracyChanged(s:Sensor?,accuracy:Int){}
            override fun onSensorChanged(e:SensorEvent){
                val close=e.values[0]<minOf(5f,e.sensor.maximumRange)
                if(!close)ready=true
                near=ready && close && view.hasWindowFocus()
            }
        }
        if((listen||talk)&&proximity!=null)sensors.registerListener(observer,proximity,SensorManager.SENSOR_DELAY_NORMAL)
        val focus=android.view.ViewTreeObserver.OnWindowFocusChangeListener{if(!it){near=false;stop()}}
        view.viewTreeObserver.addOnWindowFocusChangeListener(focus)
        onDispose{
            if(view.viewTreeObserver.isAlive)view.viewTreeObserver.removeOnWindowFocusChangeListener(focus)
            sensors.unregisterListener(observer)
            near=false
            stop()
        }
    }
    DisposableEffect(near,playing,listen){
        if(listen && near && playing!=null){
            val audio=c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            player.route(audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).find{it.type==AudioDeviceInfo.TYPE_BUILTIN_EARPIECE})
        }
        onDispose{player.route(null)}
    }
    LaunchedEffect(near,talk){
        if(near && talk && playing==null){
            kotlinx.coroutines.delay(800)
            if(view.hasWindowFocus() && MessageAlerts.resumed && c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)begin()
        }
    }
}

internal object ShareText {
    var incoming by mutableStateOf<Pair<String,String>?>(null)
    fun read(intent:Intent){
        if(intent.action==Intent.ACTION_SEND && intent.type=="text/plain"){
            val text=intent.getStringExtra(Intent.EXTRA_TEXT)?:return
            if(text.isNotBlank())incoming=intent.getStringExtra("android.intent.extra.shortcut.ID").orEmpty() to text
        }
    }
    fun publish(c:Context,peers:List<Pair<String,String>>){
        if(android.os.Build.VERSION.SDK_INT<29)return
        runCatching{
            val manager=requireNotNull(c.getSystemService(android.content.pm.ShortcutManager::class.java))
            if(peers.isEmpty()){manager.removeAllDynamicShortcuts();return}
            val entries=peers.take(minOf(4,manager.maxShortcutCountPerActivity)).mapIndexed{i,(id,name)->
                android.content.pm.ShortcutInfo.Builder(c,id)
                    .setShortLabel("@"+name)
                    .setRank(i)
                    .setCategories(setOf("com.scp.messenger.SHARE"))
                    .setIcon(android.graphics.drawable.Icon.createWithResource(c,R.drawable.scp_launcher))
                    .setIntent(Intent(c,MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra("peer",id))
                    .build()
            }
            manager.setDynamicShortcuts(entries)
        }
    }
}
