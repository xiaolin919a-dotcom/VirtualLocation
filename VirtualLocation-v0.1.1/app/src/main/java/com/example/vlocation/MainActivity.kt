package com.example.vlocation

import android.Manifest
import android.app.Activity
import android.app.DownloadManager
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.view.WindowInsets
import android.widget.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var logView: TextView
    private lateinit var updateButton: Button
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
        updateButton = button("检查软件更新") { checkForUpdate() }
        text("使用方法：开发者选项 → 选择模拟位置信息应用 → 虚拟定位助手。\n恢复定位：点“停止”，再开关一次系统定位；仍异常则取消模拟位置应用并重启手机。\n其他应用可以识别出这是模拟位置。")
        text("运行日志",18f); logView=text("")
        setContentView(ScrollView(this).apply { addView(box); setOnApplyWindowInsetsListener { v,insets -> val b=insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime()); v.setPadding(b.left,b.top,b.right,b.bottom); insets } })
    }

    private fun checkForUpdate() {
        updateButton.isEnabled = false
        updateButton.text = "正在检查..."
        Thread {
            var message = ""
            var downloadUrl: String? = null
            try {
                val connection = (URL("https://api.github.com/repos/xiaolin919a-dotcom/VirtualLocation/releases/latest").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 12000
                    readTimeout = 12000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "VirtualLocation-Android")
                }
                try {
                    if (connection.responseCode != 200) throw IllegalStateException("暂时没有可用的正式更新版本")
                    val release = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                    val latestVersion = release.optString("tag_name").removePrefix("v")
                    val assets = release.optJSONArray("assets") ?: throw IllegalStateException("更新包尚未上传")
                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        if (asset.optString("name") == "VirtualLocation.apk") {
                            downloadUrl = asset.optString("browser_download_url")
                            break
                        }
                    }
                    if (downloadUrl.isNullOrBlank()) throw IllegalStateException("发布版本中没有 VirtualLocation.apk")
                    val current = packageManager.getPackageInfo(packageName, 0).versionName ?: "0"
                    if (latestVersion == current) {
                        message = "当前已是最新版本（$current）"
                        downloadUrl = null
                    } else {
                        message = "发现新版本 $latestVersion，准备下载"
                    }
                } finally { connection.disconnect() }
            } catch (e: Exception) {
                message = e.message ?: "检查更新失败，请稍后重试"
            }
            runOnUiThread {
                updateButton.isEnabled = true
                updateButton.text = "检查软件更新"
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                val link = downloadUrl
                if (link != null) downloadAndInstall(link)
            }
        }.start()
    }

    private fun downloadAndInstall(url: String) {
        if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
            Toast.makeText(this, "请允许本应用安装未知来源应用，返回后再次点击更新", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return
        }
        try {
            val request = DownloadManager.Request(Uri.parse(url))
                .setTitle("虚拟定位助手更新")
                .setDescription("正在下载新版本安装包")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, "VirtualLocation-update.apk")
            val manager = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
            val id = manager.enqueue(request)
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) != id) return
                    unregisterReceiver(this)
                    val uri = manager.getUriForDownloadedFile(id)
                    if (uri == null) {
                        Toast.makeText(this@MainActivity, "更新包下载失败，请重试", Toast.LENGTH_LONG).show()
                        return
                    }
                    val install = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(install)
                }
            }
            registerReceiver(receiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), Context.RECEIVER_NOT_EXPORTED)
            Toast.makeText(this, "已开始下载，完成后会打开系统安装界面", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "无法启动更新：\${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume(){ super.onResume(); refresh.run() }
    override fun onPause(){ handler.removeCallbacks(refresh); super.onPause() }
}