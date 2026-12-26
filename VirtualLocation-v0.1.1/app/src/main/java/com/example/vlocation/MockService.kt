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
    @Volatile var running = false
    val logs = mutableListOf<String>()
    @Synchronized fun log(msg: String) {
        logs.add(0, SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(Date()) + "  " + msg)
        if (logs.size > 50) logs.removeAt(logs.lastIndex)
    }
}

// Only use Android's documented GPS/network test-provider interfaces.
// The fused provider is owned/managed by location services and is not
// a reliable app-controlled test provider on many Android builds.
val PROVIDERS = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)

fun removeMocks(context: Context): Int {
    val lm = context.getSystemService(LocationManager::class.java)
    return PROVIDERS.count { name ->
        runCatching { lm.removeTestProvider(name) }.isSuccess
    }
}

class MockService : Service() {
    companion object { const val ACTION_UPDATE_POSITION = "com.example.vlocation.UPDATE_POSITION" }
    private val handler = Handler(Looper.getMainLooper())
    private val active = mutableListOf<String>()
    private var lat = 0.0
    private var lng = 0.0
    private var pushCount = 0
    private var lastFailure: String? = null

    private fun makeLocation(provider: String): Location =
        Location(provider).apply {
            latitude = lat
            longitude = lng
            accuracy = 5f
            altitude = 0.0
            speed = 0f
            bearing = 0f
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        }

    private val push = object : Runnable {
        override fun run() {
            val lm = getSystemService(LocationManager::class.java)
            var successes = 0
            active.toList().forEach { name ->
                val result = runCatching {
                    lm.setTestProviderLocation(name, makeLocation(name))
                    val echoed = lm.getLastKnownLocation(name)
                    if (echoed == null ||
                        kotlin.math.abs(echoed.latitude - lat) > 0.00001 ||
                        kotlin.math.abs(echoed.longitude - lng) > 0.00001
                    ) {
                        throw IllegalStateException("系统回读坐标与目标坐标不一致")
                    }
                }
                if (result.isSuccess) {
                    successes++
                } else {
                    val reason = result.exceptionOrNull()?.let {
                        "${it.javaClass.simpleName}: ${it.message ?: "无详细信息"}"
                    } ?: "未知错误"
                    if (lastFailure != "$name $reason") {
                        State.log("$name 推送/回读失败：$reason")
                        lastFailure = "$name $reason"
                    }
                }
            }

            if (successes == 0) {
                State.log("所有测试定位源均不可用，已停止服务；请查看上方错误")
                stopSelf()
                return
            }

            pushCount++
            if (pushCount == 1 || pushCount % 10 == 0) {
                State.log("系统回读正常：$successes 个定位源，目标 $lat, $lng（第 $pushCount 次）")
            }
            handler.postDelayed(this, 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        // Update an active test session without tearing down and re-registering providers.
        if (intent.action == ACTION_UPDATE_POSITION) {
            val nextLat = (intent.extras?.get("lat") as? Number)?.toDouble()
            val nextLng = (intent.extras?.get("lng") as? Number)?.toDouble()
            if (State.running && nextLat != null && nextLng != null &&
                nextLat in -90.0..90.0 && nextLng in -180.0..180.0) {
                lat = nextLat
                lng = nextLng
                val notification = Notification.Builder(this, "mock")
                    .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                    .setContentTitle("测试定位运行中")
                    .setContentText("$lat, $lng")
                    .build()
                getSystemService(NotificationManager::class.java).notify(1, notification)
            }
            return START_NOT_STICKY
        }

        // Accept both Double extras from the app UI and Float extras from adb shell am.
        lat = (intent.extras?.get("lat") as? Number)?.toDouble() ?: 0.0
        lng = (intent.extras?.get("lng") as? Number)?.toDouble() ?: 0.0
        if (lat !in -90.0..90.0 || lng !in -180.0..180.0) {
            State.log("坐标超出有效范围")
            stopSelf()
            return START_NOT_STICKY
        }

        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("mock", "测试定位", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        try {
            startForeground(
                1,
                Notification.Builder(this, "mock")
                    .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                    .setContentTitle("测试定位运行中")
                    .setContentText("$lat, $lng")
                    .setContentIntent(open)
                    .build()
            )
        } catch (e: Exception) {
            State.log("前台服务启动失败：${e.javaClass.simpleName}: ${e.message}")
            stopSelf()
            return START_NOT_STICKY
        }

        handler.removeCallbacks(push)
        removeMocks(this)
        active.clear()
        pushCount = 0
        lastFailure = null
        val lm = getSystemService(LocationManager::class.java)

        PROVIDERS.forEach { name ->
            runCatching {
                lm.addTestProvider(
                    name,
                    false, false, false, false,
                    true, true, true,
                    android.location.Criteria.POWER_LOW,
                    android.location.Criteria.ACCURACY_FINE
                )
                lm.setTestProviderEnabled(name, true)
                active.add(name)
                State.log("$name 测试定位源注册成功")
            }.onFailure { error ->
                State.log("$name 注册失败：${error.javaClass.simpleName}: ${error.message}")
            }
        }

        if (active.isEmpty()) {
            State.running = false
            State.log("启动失败：没有可用的 GPS/网络测试定位源；请确认本应用已被选为模拟位置信息应用")
            stopSelf()
        } else {
            State.running = true
            State.log("测试定位已启动：${active.joinToString()}；开始每秒推送并回读验证")
            push.run()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(push)
        removeMocks(this)
        active.clear()
        if (State.running) State.log("测试定位已停止并清理测试源")
        State.running = false
        super.onDestroy()
    }
}
