package com.scp.messenger
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable internal fun CacheLabel998(store:LocalStore,item:LocalMessage){
    val p=store.cache998
    val id=item.id
    if(!p.contains("since:"+id))return
    var state by remember(id){mutableStateOf("")}
    LaunchedEffect(id,UiLanguage.current){
        while(true){
            val age=System.currentTimeMillis()-p.getLong("since:"+id,0)
            val sent=p.getLong("offset:"+id,0)
            state=when{
                age !in 0L..86400000L -> ""
                p.getBoolean("failed:"+id,false)->tr("Копия недоступна")
                sent>=item.size->tr("Офлайн-копия готова")
                else->tr("Офлайн-копия")+" · "+(sent*100/item.size.coerceAtLeast(1))+"%"
            }
            if(state.isEmpty() || p.getBoolean("failed:"+id,false))break
            delay(if(sent>=item.size)60000L else 1200L)
        }
    }
    if(state.isNotEmpty())Text(state,color=if(item.isRoundClip())androidx.compose.ui.graphics.Color.White else androidx.compose.ui.graphics.Color.DarkGray,fontSize=11.sp)
}
