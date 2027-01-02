package com.scp.messenger
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

internal fun speed122(bytes:Long):String=if(bytes<1000000L)"${bytes/1000} kB/s"
    else java.lang.String.format(java.util.Locale.getDefault(),"%.2f MB/s",bytes/1000000.0)

@Composable internal fun CacheLabel998(store:LocalStore,item:LocalMessage){
    val p=store.cache998
    val id=item.id
    if(!p.contains("since:"+id))return
    var state by remember(id){mutableStateOf("")}
    var stalled by remember(id){mutableStateOf(false)}
    LaunchedEffect(id,UiLanguage.current){
        var last=-1L
        var previousTime=0L
        var changedAt=android.os.SystemClock.elapsedRealtime()
        while(true){
            val age=System.currentTimeMillis()-p.getLong("since:"+id,0)
            val sent=p.getLong("offset:"+id,0)
            val now=android.os.SystemClock.elapsedRealtime()
            val speed=if(last<0L)0L else (sent-last).coerceAtLeast(0L)*1000L/(now-previousTime).coerceAtLeast(1L)
            previousTime=now
            if(last!=sent)changedAt=now
            last=sent
            stalled=sent<item.size && now-changedAt>5000L && p.contains("job:"+id)
            state=when{
                age !in 0L..86400000L -> ""
                p.getBoolean("failed:"+id,false)->tr("Копия недоступна")
                sent>=item.size->tr("Офлайн-копия готова")
                else->tr("Офлайн-копия")+" · "+(sent*100/item.size.coerceAtLeast(1))+"% · "+speed122(speed)
            }
            if(state.isEmpty() || p.getBoolean("failed:"+id,false))break
            delay(if(sent>=item.size)60000L else 1200L)
        }
    }
    if(state.isNotEmpty())Text(state,color=if(item.isRoundClip())androidx.compose.ui.graphics.Color.White else androidx.compose.ui.graphics.Color.DarkGray,fontSize=11.sp)
    if(stalled)RetryRange121(item.peer,item.id)
}

@Composable internal fun RetryRange121(peer:String,id:String){
    val session=RelaySession.current()?:return
    val current by session.retrying120.collectAsState()
    TextButton(onClick={session.retryPeer119(peer,id)},enabled=current==null){
        Text(tr(if(current==peer)"Повторяем…" else "Продолжить загрузку"),fontSize=12.sp)
    }
}
