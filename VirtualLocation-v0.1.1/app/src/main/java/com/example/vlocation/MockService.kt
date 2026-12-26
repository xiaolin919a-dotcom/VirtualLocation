package com.example.vlocation

import android.app.*
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.os.*
import java.text.SimpleDateFormat
import java.util.*

object State {
    var running=false
    val logs=mutableListOf<String>()
    fun log(msg:String){ logs.add(0,SimpleDateFormat("HH:mm:ss",Locale.CHINA).format(Date())+"  "+msg); if(logs.size>50) logs.removeAt(logs.lastIndex) }
}
val PROVIDERS=listOf(LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER,LocationManager.FUSED_PROVIDER)
fun removeMocks(context:Context):Int { val lm=context.getSystemService(LocationManager::class.java); return PROVIDERS.count { runCatching { lm.removeTestProvider(it) }.isSuccess } }
class MockService:Service(){
    private val handler=Handler(Looper.getMainLooper()); private var active=emptyList<String>(); private var lat=0.0; private var lng=0.0
    private val push=object:Runnable { override fun run(){ val lm=getSystemService(LocationManager::class.java); val ok=active.count { name -> runCatching { lm.setTestProviderLocation(name,Location(name).also { it.latitude=lat; it.longitude=lng; it.accuracy=5f; it.time=System.currentTimeMillis(); it.elapsedRealtimeNanos=SystemClock.elapsedRealtimeNanos() }) }.isSuccess }; if(ok==0){ State.log("推送失败，测试已停止（请检查开发者选项）"); stopSelf() } else handler.postDelayed(this,1000) } }
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        if(intent==null){stopSelf();return START_NOT_STICKY}
        lat=intent.getDoubleExtra("lat",0.0); lng=intent.getDoubleExtra("lng",0.0)
        val nm=getSystemService(NotificationManager::class.java); nm.createNotificationChannel(NotificationChannel("mock","测试定位",NotificationManager.IMPORTANCE_LOW))
        val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
        try { startForeground(1,Notification.Builder(this,"mock").setSmallIcon(android.R.drawable.ic_menu_mylocation).setContentTitle("测试定位运行中").setContentText("$lat, $lng").setContentIntent(open).build()) } catch(e:Exception){ State.log("后台服务启动失败：${e.message}"); stopSelf(); return START_NOT_STICKY }
        handler.removeCallbacks(push); removeMocks(this); val lm=getSystemService(LocationManager::class.java)
        active=PROVIDERS.filter { name -> runCatching { lm.addTestProvider(name,false,false,false,false,true,true,true,1,1); lm.setTestProviderEnabled(name,true) }.onFailure { State.log("$name 不可用：${it.javaClass.simpleName}") }.isSuccess }
        if(active.isEmpty()){ State.log("启动失败：请把本应用设为“模拟位置信息应用”"); stopSelf() } else { State.running=true; State.log("已启动 ${active.joinToString()} → $lat, $lng"); push.run() }
        return START_NOT_STICKY
    }
    override fun onDestroy(){ handler.removeCallbacks(push); removeMocks(this); if(State.running) State.log("测试定位已停止"); State.running=false; super.onDestroy() }
}
