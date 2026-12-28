package com.example.vlocation

import android.Manifest
import android.app.Activity
import android.app.DownloadManager
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.events.MapEventsReceiver
import org.xmlpull.v1.XmlPullParserFactory
import java.net.HttpURLConnection
import java.net.URL

private data class SavedPlace(val name: String, val lat: Double, val lng: Double)

class MainActivity : Activity() {
    private lateinit var map: MapView
    private lateinit var status: TextView
    private lateinit var coords: TextView
    private lateinit var lat: EditText
    private lateinit var lng: EditText
    private lateinit var updateButton: Button
    private lateinit var logs: TextView
    private val prefs by lazy { getSharedPreferences("virtual_location", MODE_PRIVATE) }
    private val handler = Handler(Looper.getMainLooper())
    private var selected = GeoPoint(39.9042, 116.4074)
    private val route = mutableListOf<GeoPoint>()
    private var routeLine: Polyline? = null
    private var routeIndex = 0
    private var routeProgress = 0.0
    private var routeRunning = false
    private var routeLastTick = 0L
    private var routeSpeed = 4.0
    private val importRouteRequest = 4101
    private val exportRouteRequest = 4102
    private val refresh = object : Runnable {
        override fun run() {
            status.text = if (State.running) "● 测试定位运行中" else "○ 测试定位已停止"
            logs.text = State.logs.take(8).joinToString("\n")
            handler.postDelayed(this, 1000)
        }
    }

    private val routeTick = object : Runnable {
        override fun run() {
            if (!routeRunning || route.size < 2) return
            val now = SystemClock.elapsedRealtime()
            val dt = ((now - routeLastTick).coerceAtLeast(0L) / 1000.0).coerceAtMost(2.0)
            routeLastTick = now
            val from = route[routeIndex]
            val to = route[routeIndex + 1]
            val meters = distanceMeters(from, to).coerceAtLeast(1.0)
            routeProgress += routeSpeed * dt / meters
            if (routeProgress >= 1.0) {
                routeIndex++
                routeProgress = 0.0
                if (routeIndex >= route.size - 1) {
                    routeRunning = false
                    State.log("路线测试完成")
                    return
                }
            }
            val a = route[routeIndex]
            val b = route[routeIndex + 1]
            val p = GeoPoint(a.latitude + (b.latitude-a.latitude)*routeProgress,
                a.longitude + (b.longitude-a.longitude)*routeProgress)
            select(p, false)
            startService(Intent(this@MainActivity, MockService::class.java)
                .setAction(MockService.ACTION_UPDATE_POSITION)
                .putExtra("lat", p.latitude).putExtra("lng", p.longitude))
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().load(this, prefs)
        Configuration.getInstance().userAgentValue = packageName
        buildUi()
        restoreRoute()
        select(selected, false)
        map.controller.setZoom(13.0)
        map.controller.setCenter(selected)
        refresh.run()
    }

    private fun buildUi() {
        val d = resources.displayMetrics.density
        fun dp(n: Int) = (n * d).toInt()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.rgb(246,248,251)) }
        val header = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18),dp(12),dp(18),dp(10)); setBackgroundColor(Color.WHITE) }
        header.addView(TextView(this).apply { text = "VIRTUAL LOCATION  /  TEST LAB"; textSize = 10f; setTextColor(Color.rgb(37,99,235)); typeface = Typeface.DEFAULT_BOLD })
        header.addView(TextView(this).apply { text = "虚拟定位助手"; textSize = 23f; setTextColor(Color.rgb(17,24,39)); typeface = Typeface.DEFAULT_BOLD })
        status = TextView(this).apply { textSize = 12f; setTextColor(Color.rgb(22,130,86)); setPadding(0,dp(4),0,0) }
        header.addView(status)
        root.addView(header)

        map = MapView(this).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            isTilesScaledToDpi = true
            setBuiltInZoomControls(true)
        }
        root.addView(map, LinearLayout.LayoutParams(-1,0,1.15f))
        root.addView(TextView(this).apply {
            text = "© OpenStreetMap contributors"
            textSize = 10f
            gravity = Gravity.END
            setTextColor(Color.DKGRAY)
            setBackgroundColor(Color.WHITE)
            setPadding(dp(8),dp(3),dp(12),dp(3))
        })

        val scroll = ScrollView(this)
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16),dp(10),dp(16),dp(16)); setBackgroundColor(Color.WHITE) }
        scroll.addView(panel)
        root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        panel.addView(TextView(this).apply { text="目标位置"; textSize=16f; typeface=Typeface.DEFAULT_BOLD; setTextColor(Color.rgb(17,24,39)) })
        coords = TextView(this).apply { textSize=12f; setTextColor(Color.GRAY); setPadding(0,dp(3),0,dp(7)) }
        panel.addView(coords)
        val fields = LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        lat = coordinateField("纬度",prefs.getString("lat","39.9042")!!)
        lng = coordinateField("经度",prefs.getString("lng","116.4074")!!)
        fields.addView(lat,LinearLayout.LayoutParams(0,dp(46),1f).apply{marginEnd=dp(5)})
        fields.addView(lng,LinearLayout.LayoutParams(0,dp(46),1f).apply{marginStart=dp(5)})
        panel.addView(fields)
        panel.addView(row(
            button("应用坐标",true){applyCoordinates()},
            button("收藏地点",false){savePlace()},
            button("地点收藏",false){showPlaces()}
        ),LinearLayout.LayoutParams(-1,dp(46)).apply{topMargin=dp(7)})
        panel.addView(section("路线测试"))
        val speedLabel = TextView(this).apply {
            text = "路线速度：4.0 米/秒"
            textSize = 12f
            setTextColor(Color.rgb(71,85,105))
            setPadding(0,dp(6),0,dp(2))
        }
        panel.addView(speedLabel)
        panel.addView(SeekBar(this).apply {
            max = 190
            progress = 30
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    routeSpeed = 1.0 + value / 10.0
                    speedLabel.text = "路线速度：%.1f 米/秒".format(java.util.Locale.US, routeSpeed)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        })
        panel.addView(row(
            button("添加路线点",false) {
                route.add(GeoPoint(selected.latitude, selected.longitude))
                drawRoute()
                State.log("路线节点数：" + route.size)
            },
            button("撤销节点",false) {
                if (route.isNotEmpty()) route.removeAt(route.lastIndex)
                drawRoute()
            },
            button("保存路线",false) { saveRoute() }
        ), LinearLayout.LayoutParams(-1, dp(44)))
        panel.addView(row(
            button("开始路线",true) { startRoute() },
            button("停止路线",false) { stopRoute() }
        ), LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(5) })
        panel.addView(row(
            button("导入 GPX",false) { importRoute() },
            button("导出 GPX",false) { exportRoute() },
            button("清空路线",false) {
                stopRoute()
                route.clear()
                prefs.edit().remove("saved_route").apply()
                drawRoute()
                toast("路线已清空")
            }
        ), LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(5) })
        panel.addView(section("测试控制"))
        panel.addView(row(
            button("启动单点测试",true){startMock()},
            button("停止并清理",false){stopMock()}
        ),LinearLayout.LayoutParams(-1,dp(46)))
        updateButton = button("检查软件更新",false){checkUpdate()}
        panel.addView(row(
            button("开发者设置",false){openDev()},
            updateButton
        ),LinearLayout.LayoutParams(-1,dp(44)).apply{topMargin=dp(6)})
        panel.addView(section("运行记录"))
        logs = TextView(this).apply { textSize=11f; setTextColor(Color.rgb(100,116,139)); setPadding(dp(10),dp(8),dp(10),dp(8)); background=rounded(Color.rgb(246,248,251),10) }
        panel.addView(logs)
        panel.addView(TextView(this).apply {
            text="仅用于自有应用开发、地图与定位流程测试。Android 会将模拟位置标记为测试位置。"
            textSize=10f; setTextColor(Color.GRAY); setPadding(0,dp(8),0,0)
        })
        setContentView(root)
        val mapEvents = object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(point: GeoPoint): Boolean {
                select(point, false)
                return true
            }
            override fun longPressHelper(point: GeoPoint): Boolean {
                route.add(GeoPoint(point.latitude, point.longitude))
                select(point, false)
                drawRoute()
                State.log("已添加路线节点：" + route.size)
                return true
            }
        }
        map.overlays.add(0, MapEventsOverlay(mapEvents))
    }

    private fun coordinateField(label:String,value:String)=EditText(this).apply {
        hint=label; setText(value); setSingleLine(true); textSize=14f
        inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        setPadding(12,0,12,0); background=rounded(Color.rgb(246,248,251),10)
    }
    private fun rounded(color:Int,radius:Int)=GradientDrawable().apply{setColor(color);cornerRadius=radius*resources.displayMetrics.density}
    private fun button(label:String,primary:Boolean,action:()->Unit)=Button(this).apply {
        text=label; textSize=11f; isAllCaps=false
        setTextColor(if(primary)Color.WHITE else Color.rgb(55,65,81))
        background=rounded(if(primary)Color.rgb(37,99,235) else Color.rgb(241,245,249),11)
        setPadding(2,0,2,0); setOnClickListener{action()}
    }
    private fun row(vararg views:View)=LinearLayout(this).apply {
        orientation=LinearLayout.HORIZONTAL
        views.forEachIndexed{i,v->addView(v,LinearLayout.LayoutParams(0,-1,1f).apply{if(i>0)marginStart=5;if(i<views.lastIndex)marginEnd=5})}
    }
    private fun section(label:String)=TextView(this).apply {
        text=label; textSize=15f; typeface=Typeface.DEFAULT_BOLD
        setTextColor(Color.rgb(17,24,39)); setPadding(0,14,0,6)
    }
    private fun select(point:GeoPoint,move:Boolean) {
        selected=point
        lat.setText("%.6f".format(java.util.Locale.US,point.latitude))
        lng.setText("%.6f".format(java.util.Locale.US,point.longitude))
        coords.text="WGS-84  ·  %.6f, %.6f".format(point.latitude,point.longitude)
        map.overlays.removeAll{it is Marker && it.title=="当前选点"}
        map.overlays.add(Marker(map).apply{position=point;title="当前选点";setAnchor(Marker.ANCHOR_CENTER,Marker.ANCHOR_BOTTOM)})
        if(move)map.controller.animateTo(point)
        map.invalidate()
    }
    private fun applyCoordinates() {
        val a=lat.text.toString().toDoubleOrNull()
        val b=lng.text.toString().toDoubleOrNull()
        if(a==null||b==null||a !in -90.0..90.0||b !in -180.0..180.0){toast("请输入有效经纬度");return}
        select(GeoPoint(a,b),true)
        prefs.edit().putString("lat","$a").putString("lng","$b").apply()
    }
    private fun requestLocationPermissions() {
        val permissions = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        requestPermissions(permissions.toTypedArray(), 1)
    }
    private fun startMock() {
        if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){
            requestLocationPermissions()
            toast("请授权后再次启动");return
        }
        val intent=Intent(this,MockService::class.java).putExtra("lat",selected.latitude).putExtra("lng",selected.longitude)
        if(Build.VERSION.SDK_INT>=26)startForegroundService(intent) else startService(intent)
    }
    private fun stopMock(){stopRoute();stopService(Intent(this,MockService::class.java));removeMocks(this);State.log("已停止并清理测试定位源")}
    private fun savePlace() {
        val input=EditText(this).apply{hint="地点名称"}
        android.app.AlertDialog.Builder(this).setTitle("收藏地点").setView(input)
            .setNegativeButton("取消",null).setPositiveButton("保存"){_,_->
                val items=readPlaces().toMutableList()
                items.add(0,SavedPlace(input.text.toString().ifBlank{"我的地点"},selected.latitude,selected.longitude))
                writePlaces(items.take(50));toast("地点已收藏")
            }.show()
    }
    private fun showPlaces() {
        val items=readPlaces()
        if(items.isEmpty()){toast("暂无收藏地点");return}
        android.app.AlertDialog.Builder(this).setTitle("收藏地点")
            .setItems(items.map{it.name+"  ("+it.lat+", "+it.lng+")"}.toTypedArray()){_,index->
                select(GeoPoint(items[index].lat,items[index].lng),true)
            }.setNegativeButton("关闭",null).show()
    }
    private fun readPlaces():List<SavedPlace> = runCatching {
        val arr=JSONArray(prefs.getString("favorites","[]"))
        (0 until arr.length()).map{val item=arr.getJSONObject(it);SavedPlace(item.optString("name"),item.getDouble("lat"),item.getDouble("lng"))}
    }.getOrDefault(emptyList())
    private fun writePlaces(items:List<SavedPlace>) {
        val arr=JSONArray()
        items.forEach{arr.put(JSONObject().put("name",it.name).put("lat",it.lat).put("lng",it.lng))}
        prefs.edit().putString("favorites",arr.toString()).apply()
    }
    private fun drawRoute() {
        routeLine?.let { map.overlays.remove(it) }
        map.overlays.removeAll { it is Marker && (it.title?.startsWith("路线节点") == true) }
        route.forEachIndexed { index, point ->
            map.overlays.add(Marker(map).apply {
                position = point
                title = "路线节点 " + (index + 1)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            })
        }
        if (route.size >= 2) {
            routeLine = Polyline().apply {
                setPoints(route)
                outlinePaint.color = Color.rgb(37, 99, 235)
                outlinePaint.strokeWidth = 7f
            }
            map.overlays.add(routeLine)
        }
        map.invalidate()
    }
    private fun distanceMeters(a: GeoPoint, b: GeoPoint): Double {
        val result = FloatArray(1)
        android.location.Location.distanceBetween(a.latitude, a.longitude, b.latitude, b.longitude, result)
        return result[0].toDouble()
    }
    private fun importRoute() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, importRouteRequest)
    }
    private fun exportRoute() {
        if (route.size < 2) { toast("至少需要两个路线节点"); return }
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/gpx+xml"
            putExtra(Intent.EXTRA_TITLE, "VirtualLocation-route.gpx")
        }
        startActivityForResult(intent, exportRouteRequest)
    }
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            importRouteRequest -> runCatching {
                val points = mutableListOf<GeoPoint>()
                contentResolver.openInputStream(uri).use { stream ->
                    requireNotNull(stream) { "无法读取 GPX 文件" }
                    val parser = XmlPullParserFactory.newInstance().newPullParser()
                    parser.setInput(stream, "UTF-8")
                    var event = parser.eventType
                    while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                        if (event == org.xmlpull.v1.XmlPullParser.START_TAG &&
                            (parser.name.equals("trkpt", true) || parser.name.equals("rtept", true) || parser.name.equals("wpt", true))) {
                            val a = parser.getAttributeValue(null, "lat")?.toDoubleOrNull()
                            val b = parser.getAttributeValue(null, "lon")?.toDoubleOrNull()
                            if (points.size < 5000 && a != null && b != null && a in -90.0..90.0 && b in -180.0..180.0) points.add(GeoPoint(a,b))
                        }
                        event = parser.next()
                    }
                }
                require(points.size >= 2) { "GPX 中有效路线点不足两个" }
                stopRoute()
                route.clear()
                route.addAll(points.take(5000))
                saveRoute()
                drawRoute()
                select(route.first(), true)
                toast("已导入 ${route.size} 个路线点")
            }.onFailure { toast("GPX 导入失败：" + (it.message ?: "文件格式错误")) }
            exportRouteRequest -> runCatching {
                val body = buildString {
                    append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
                    append("<gpx version=\"1.1\" creator=\"VirtualLocation\" xmlns=\"http://www.topografix.com/GPX/1/1\"><trk><name>VirtualLocation route</name><trkseg>")
                    route.forEach { append("<trkpt lat=\"").append(it.latitude).append("\" lon=\"").append(it.longitude).append("\"></trkpt>") }
                    append("</trkseg></trk></gpx>")
                }
                contentResolver.openOutputStream(uri).use { output ->
                    requireNotNull(output) { "无法写入文件" }
                    output.write(body.toByteArray(Charsets.UTF_8))
                }
                toast("GPX 路线已导出")
            }.onFailure { toast("GPX 导出失败：" + (it.message ?: "写入错误")) }
        }
    }
    private fun saveRoute() {
        if (route.size < 2) { toast("至少添加两个路线节点"); return }
        val array = JSONArray()
        route.forEach { array.put(JSONObject().put("lat", it.latitude).put("lng", it.longitude)) }
        prefs.edit().putString("saved_route", array.toString()).apply()
        toast("路线已保存")
    }
    private fun restoreRoute() {
        runCatching {
            val array = JSONArray(prefs.getString("saved_route", "[]"))
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                route.add(GeoPoint(item.getDouble("lat"), item.getDouble("lng")))
            }
            drawRoute()
        }
    }
    private fun startRoute() {
        if (route.size < 2) { toast("请先添加至少两个路线节点"); return }
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestLocationPermissions()
            toast("授权后请再次启动路线测试")
            return
        }
        routeIndex = 0
        routeProgress = 0.0
        routeRunning = true
        routeLastTick = SystemClock.elapsedRealtime()
        select(route.first(), true)
        if (!State.running) {
            val intent = Intent(this, MockService::class.java)
                .putExtra("lat", route.first().latitude).putExtra("lng", route.first().longitude)
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
        }
        State.log("路线测试开始，节点数：" + route.size + "，速度约 " + routeSpeed + " 米/秒")
        handler.removeCallbacks(routeTick)
        handler.postDelayed(routeTick, 1000)
    }
    private fun stopRoute() {
        routeRunning = false
        handler.removeCallbacks(routeTick)
    }
    private fun openDev(){runCatching{startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))}.onFailure{toast("请在系统设置中打开开发者选项")}}
    private fun checkUpdate() {
        updateButton.isEnabled=false;updateButton.text="正在检查..."
        Thread {
            var message="";var asset:String?=null
            try {
                val c=URL("https://api.github.com/repos/xiaolin919a-dotcom/VirtualLocation/releases/latest").openConnection() as HttpURLConnection
                c.connectTimeout=12000;c.readTimeout=12000;c.setRequestProperty("User-Agent","VirtualLocation-Android")
                try {
                    if(c.responseCode!=200)throw IllegalStateException("暂无正式发布版本")
                    val release=JSONObject(c.inputStream.bufferedReader().use{it.readText()})
                    val latest=release.optString("tag_name").removePrefix("v")
                    val assets=release.optJSONArray("assets")?:JSONArray()
                    for(i in 0 until assets.length()){val item=assets.getJSONObject(i);if(item.optString("name")=="VirtualLocation.apk")asset=item.optString("browser_download_url")}
                    if(asset.isNullOrBlank())throw IllegalStateException("发布版本缺少 VirtualLocation.apk")
                    val current=packageManager.getPackageInfo(packageName,0).versionName?:"0"
                    if(compareVersions(latest,current)<=0){message="当前已是最新版本 "+current;asset=null}else message="发现新版本 "+latest
                } finally {c.disconnect()}
            } catch(e:Exception){message=e.message?:"检查更新失败"}
            runOnUiThread{updateButton.isEnabled=true;updateButton.text="检查软件更新";toast(message);asset?.let{downloadUpdate(it)}}
        }.start()
    }
    private fun compareVersions(a:String,b:String):Int {
        val left=a.removePrefix("v").split(".").map{it.toIntOrNull()?:0}
        val right=b.removePrefix("v").split(".").map{it.toIntOrNull()?:0}
        for(i in 0 until maxOf(left.size,right.size)) {
            val x=left.getOrElse(i){0}; val y=right.getOrElse(i){0}
            if(x!=y)return x.compareTo(y)
        }
        return 0
    }
    private fun downloadUpdate(url:String) {
        if(Build.VERSION.SDK_INT>=26&&!packageManager.canRequestPackageInstalls()){
            toast("请允许本应用安装未知来源应用后再更新")
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+packageName)));return
        }
        try {
            val manager=getSystemService(DOWNLOAD_SERVICE) as DownloadManager
            val id=manager.enqueue(DownloadManager.Request(Uri.parse(url)).setTitle("虚拟定位助手更新")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(this,Environment.DIRECTORY_DOWNLOADS,"VirtualLocation-update.apk"))
            val receiver=object:BroadcastReceiver(){
                override fun onReceive(context:Context,intent:Intent){
                    if(intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID,-1L)!=id)return
                    unregisterReceiver(this)
                    val uri=manager.getUriForDownloadedFile(id)?:return
                    startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                }
            }
            registerDownloadReceiver(receiver,IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE))
            toast("正在下载更新包")
        } catch(e:Exception){toast("更新启动失败："+e.message)}
    }
    @Suppress("DEPRECATION")
    private fun registerDownloadReceiver(receiver:BroadcastReceiver,filter:IntentFilter) {
        if(Build.VERSION.SDK_INT>=33) registerReceiver(receiver,filter,Context.RECEIVER_NOT_EXPORTED) else registerReceiver(receiver,filter)
    }
    private fun toast(message:String)=Toast.makeText(this,message,Toast.LENGTH_LONG).show()
    override fun onResume(){super.onResume();map.onResume();if(::status.isInitialized){handler.removeCallbacks(refresh);refresh.run()};if(routeRunning){routeLastTick=SystemClock.elapsedRealtime();handler.removeCallbacks(routeTick);handler.postDelayed(routeTick,1000)}}
    override fun onPause(){handler.removeCallbacks(refresh);handler.removeCallbacks(routeTick);map.onPause();super.onPause()}
    override fun onDestroy(){stopRoute();map.onDetach();super.onDestroy()}
}
