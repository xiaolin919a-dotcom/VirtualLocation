package com.example.vlocation

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.*
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.view.WindowInsets
import android.widget.*

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var logView: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            status.text = if (State.running) "● 测试定位运行中" else "○ 未启动"
            logView.text = State.logs.joinToString("\n")
            handler.postDelayed(this, 500)
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("app", MODE_PRIVATE)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad,pad,pad,pad) }
        fun <T : View> add(v:T)=v.also { box.addView(it) }
        fun text(s:String,size:Float=14f)=add(TextView(this).apply { text=s; textSize=size })
        fun input(hint:String,key:String)=add(EditText(this).apply { this.hint=hint; inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED; setText(prefs.getString(key,"")) })
        fun button(s:String,action:()->Unit)=add(Button(this).apply { text=s; setOnClickListener { action() } })
        text("虚拟定位助手",24f); status=text("",18f)
        val lat=input("纬度（-90 到 90），WGS-84","lat"); val lng=input("经度（-180 到 180），WGS-84","lng")
        button("启动测试定位") {
            val a=lat.text.toString().toDoubleOrNull(); val o=lng.text.toString().toDoubleOrNull()
            if(a==null || o==null || a !in -90.0..90.0 || o !in -180.0..180.0) State.log("经纬度无效")
            else if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED) { State.log("请授予精确位置权限后再次点击启动"); requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION,"android.permission.POST_NOTIFICATIONS"),1) }
            else { prefs.edit().putString("lat","$a").putString("lng","$o").apply(); startForegroundService(Intent(this,MockService::class.java).putExtra("lat",a).putExtra("lng",o)) }
        }
        button("停止并恢复真实定位") { stopService(Intent(this,MockService::class.java)); removeMocks(this); State.log("已请求移除测试定位源") }
        button("打开开发者选项") { runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }.onFailure { State.log("无法打开，请在系统设置中手动进入") } }
        text("使用方法：开发者选项 → 选择模拟位置信息应用 → 虚拟定位助手。\n恢复定位：点“停止”，再开关一次系统定位；仍异常则取消模拟位置应用并重启手机。\n其他应用可以识别出这是模拟位置。")
        text("运行日志",18f); logView=text("")
        setContentView(ScrollView(this).apply { addView(box); setOnApplyWindowInsetsListener { v,insets -> val b=insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime()); v.setPadding(b.left,b.top,b.right,b.bottom); insets } })
    }
    override fun onResume(){ super.onResume(); refresh.run() }
    override fun onPause(){ handler.removeCallbacks(refresh); super.onPause() }
}
