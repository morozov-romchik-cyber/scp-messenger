package com.scp.messenger

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build

class CallService995:Service(){
    companion object { internal var active:CallService995?=null }
    override fun onBind(intent:Intent?)=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        if(!LiveCall.media998 || LiveCall.token995.isEmpty()){
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if(intent?.getStringExtra("token")==LiveCall.token995){
            when(intent?.action){
                "end" -> LiveCall.end()
                "stop" -> LiveCall.stopShare()
                else -> runCatching {
                    show(false)
                    active=this
                    RelaySession.current()?.holdVideo(true)
                }.onFailure { stopSelf();LiveCall.end() }
            }
        }
        return START_NOT_STICKY
    }
    fun show(screen:Boolean){
        requireNotNull(getSystemService(NotificationManager::class.java)).createNotificationChannel(
            NotificationChannel("video995",tr("Видеозвонок"),NotificationManager.IMPORTANCE_LOW))
        fun action(name:String,title:String):Notification.Action{
            val i=Intent(this,CallService995::class.java).setAction(name).putExtra("token",LiveCall.token995)
            return Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,tr(title),
                PendingIntent.getService(this,LiveCall.token995.hashCode(),i,PendingIntent.FLAG_IMMUTABLE)).build()
        }
        val builder=Notification.Builder(this,"video995").setOngoing(true)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle(if(screen)tr("Вы показываете экран") else tr(if(LiveCall.video && (!LiveCall.voice115 || LiveCall.cameraOn))"Видеозвонок" else "Голосовой звонок"))
            .setContentIntent(PendingIntent.getActivity(this,995,Intent(this,MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE))
        if(screen)builder.addAction(action("stop","Остановить показ"))
        builder.addAction(action("end","Завершить"))
        if(Build.VERSION.SDK_INT>=29){
            var mask=if(Build.VERSION.SDK_INT>=30)ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
            if(Build.VERSION.SDK_INT>=30 && LiveCall.video && LiveCall.withCamera999)mask=mask or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            if(screen)mask=mask or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            startForeground(995,builder.build(),mask)
        }else startForeground(995,builder.build())
    }
    override fun onTaskRemoved(rootIntent:Intent?){ LiveCall.end();stopSelf() }
    override fun onDestroy(){
        if(active===this){
            active=null
            RelaySession.current()?.holdVideo(false)
            if(LiveCall.media998)LiveCall.end()
        }
        super.onDestroy()
    }
}
