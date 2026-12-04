package com.shafin.networkspeedmeter

import android.Manifest
import android.content.*
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class MainActivity : AppCompatActivity() {
    private lateinit var dl: TextView; private lateinit var ul: TextView
    private lateinit var today: TextView; private lateinit var week: TextView
    private lateinit var status: TextView; private lateinit var btn: Button
    private lateinit var hist: LinearLayout
    private var night = false; private var cnt = 0; private var running = false
    private val DOWN = "https://speed.cloudflare.com/__down?bytes=25000000"
    private val UP = "https://speed.cloudflare.com/__up"

    private val rx = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            dl.text = SpeedService.speed(i.getDoubleExtra("d", 0.0))
            ul.text = SpeedService.speed(i.getDoubleExtra("u", 0.0))
            if (cnt++ % 5 == 0) usage()
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(b: Bundle?) {
        val sp = getSharedPreferences("nsm", 0)
        AppCompatDelegate.setDefaultNightMode(sp.getInt("mode", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM))
        super.onCreate(b)
        night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val bg = if (night) 0xFF0D1117.toInt() else 0xFFF2F5F9.toInt()
        val cardC = if (night) 0xFF161B22.toInt() else 0xFFFFFFFF.toInt()
        val fg = if (night) 0xFFE8EDF3.toInt() else 0xFF141A22.toInt()
        val mute = if (night) 0xFF8B96A5.toInt() else 0xFF5D6877.toInt()
        val cDl = if (night) 0xFF34D3C2.toInt() else 0xFF0A9E90.toInt()
        val cUl = if (night) 0xFFFFB340.toInt() else 0xFFC97800.toInt()

        fun tv(t: String, sz: Float, c: Int = fg, bold: Boolean = false) = TextView(this).apply {
            text = t; textSize = sz; setTextColor(c); if (bold) setTypeface(null, Typeface.BOLD)
        }
        fun card() = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(16))
            background = GradientDrawable().apply { setColor(cardC); cornerRadius = dp(16).toFloat() }
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(12) }
        }
        fun btnOf(t: String) = Button(this).apply { text = t; isAllCaps = false }

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(16)) }

        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(tv("Network SpeedMeter", 22f, bold = true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        head.addView(btnOf(if (night) "Light mode" else "Dark mode").apply {
            setOnClickListener {
                sp.edit().putInt("mode", if (night) AppCompatDelegate.MODE_NIGHT_NO else AppCompatDelegate.MODE_NIGHT_YES).apply()
                AppCompatDelegate.setDefaultNightMode(if (night) AppCompatDelegate.MODE_NIGHT_NO else AppCompatDelegate.MODE_NIGHT_YES)
            }
        })
        col.addView(head)

        val live = card()
        val row = LinearLayout(this)
        fun half(label: String, c: Int, v: TextView): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            addView(tv(label, 13f, mute)); addView(v)
        }
        dl = tv("0 B/s", 24f, cDl, true); ul = tv("0 B/s", 24f, cUl, true)
        row.addView(half("Download", cDl, dl), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row.addView(half("Upload", cUl, ul), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        live.addView(tv("Live speed", 16f, bold = true)); live.addView(row)
        col.addView(live)

        val test = card()
        btn = btnOf("Start speed test").apply { setOnClickListener { runTest() } }
        status = tv("Uses about 20-150 MB per test.", 13f, mute)
        test.addView(tv("Speed test", 16f, bold = true)); test.addView(btn); test.addView(status)
        col.addView(test)

        val use = card()
        today = tv("", 14f); week = tv("", 14f)
        use.addView(tv("Data usage", 16f, bold = true)); use.addView(today); use.addView(tv("Weekly", 14f, mute, true)); use.addView(week)
        col.addView(use)

        val hc = card()
        val hh = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        hh.addView(tv("Test history (30 days)", 16f, bold = true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        hh.addView(btnOf("Export CSV").apply { setOnClickListener { exportCsv() } })
        hist = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        hc.addView(hh); hc.addView(hist); col.addView(hc)

        val frame = FrameLayout(this)
        frame.addView(col, FrameLayout.LayoutParams(minOf(resources.displayMetrics.widthPixels, dp(640)), WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
        setContentView(ScrollView(this).apply { setBackgroundColor(bg); fitsSystemWindows = true; addView(frame) })

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        ContextCompat.startForegroundService(this, Intent(this, SpeedService::class.java))
    }

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(this, rx, IntentFilter(SpeedService.ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
        usage(); history()
    }
    override fun onStop() { super.onStop(); unregisterReceiver(rx) }

    private fun usage() {
        val t = Store.usage(this, Store.day())
        today.text = "Today   Mobile ${Store.size(t[1])}   Wi-Fi ${Store.size(t[0])}"
        val sb = StringBuilder()
        for (w in 0 until 5) {
            var wf = 0L; var mo = 0L
            for (d in 0 until 7) {
                val c = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -(w * 7 + d)) }
                val u = Store.usage(this, Store.day(c.timeInMillis)); wf += u[0]; mo += u[1]
            }
            sb.append(if (w == 0) "This week" else "$w week${if (w > 1) "s" else ""} ago")
                .append(":  Wi-Fi ${Store.size(wf)}  |  Mobile ${Store.size(mo)}\n")
        }
        week.text = sb.toString().trim()
    }

    private fun history() {
        hist.removeAllViews()
        val l = Store.tests(this).sortedByDescending { it.getLong("ts") }
        if (l.isEmpty()) hist.addView(TextView(this).apply { text = "No tests yet."; setTextColor(if (night) 0xFF8B96A5.toInt() else 0xFF5D6877.toInt()) })
        l.forEach {
            hist.addView(TextView(this).apply {
                setPadding(0, dp(8), 0, dp(8)); textSize = 14f
                setTextColor(if (night) 0xFFE8EDF3.toInt() else 0xFF141A22.toInt())
                text = String.format(Locale.US, "%s  %s\nDown %.1f  Up %.1f Mbps  Ping %d ms",
                    Store.stamp(it.getLong("ts")), it.getString("type"), it.getDouble("dl"), it.getDouble("ul"), it.getInt("ping"))
            })
        }
    }

    private fun exportCsv() {
        val l = Store.tests(this).sortedBy { it.getLong("ts") }
        if (l.isEmpty()) { Toast.makeText(this, "No tests to export yet", Toast.LENGTH_SHORT).show(); return }
        val sb = StringBuilder("Date,Time,Connection,Download_Mbps,Upload_Mbps,Ping_ms,Data_Used_MB\n")
        l.forEach {
            val s = Store.stamp(it.getLong("ts")).split(" ")
            sb.append(String.format(Locale.US, "%s,%s,%s,%.2f,%.2f,%d,%.1f\n", s[0], s[1], it.getString("type"),
                it.getDouble("dl"), it.getDouble("ul"), it.getInt("ping"), it.getLong("bytes") / 1e6))
        }
        val v = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "network-speedmeter-${Store.day()}.csv")
            put(MediaStore.Downloads.MIME_TYPE, "text/csv")
            put(MediaStore.Downloads.RELATIVE_PATH, "Download")
        }
        try {
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)!!
            contentResolver.openOutputStream(uri)!!.use { it.write(sb.toString().toByteArray()) }
            Toast.makeText(this, "Saved to Downloads", Toast.LENGTH_LONG).show()
        } catch (e: Exception) { Toast.makeText(this, "Export failed", Toast.LENGTH_LONG).show() }
    }

    private fun connType(): String {
        val cm = getSystemService(ConnectivityManager::class.java)
        val cap = cm.getNetworkCapabilities(cm.activeNetwork)
        return if (cap?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true) "Cellular" else "Wi-Fi"
    }

    /** Runs workers on [n] threads for [ms]; returns Mbps and bytes. */
    private fun measure(n: Int, ms: Long, label: String, work: (AtomicBoolean, (Long) -> Unit) -> Unit): Pair<Double, Long> {
        val stop = AtomicBoolean(false); val bytes = AtomicLong()
        repeat(n) { Thread { try { work(stop) { bytes.addAndGet(it) } } catch (e: Exception) {} }.apply { isDaemon = true }.start() }
        val t0 = System.nanoTime(); var last = 0L
        while ((System.nanoTime() - t0) / 1e6 < ms) {
            Thread.sleep(250); val cur = bytes.get()
            val mbps = (cur - last) * 8 / 1e6 / 0.25; last = cur
            runOnUiThread { status.text = String.format(Locale.US, "%s: %.1f Mbps", label, mbps) }
        }
        stop.set(true)
        return Pair(bytes.get() * 8 / 1e6 / ((System.nanoTime() - t0) / 1e9), bytes.get())
    }

    private fun runTest() {
        if (running) return
        running = true; btn.isEnabled = false
        val type = connType()
        Thread {
            try {
                runOnUiThread { status.text = "Measuring ping..." }
                val pings = (1..5).map {
                    val t = System.nanoTime()
                    val c = URL("https://speed.cloudflare.com/__down?bytes=0").openConnection() as HttpURLConnection
                    c.inputStream.use { s -> s.readBytes() }; c.disconnect()
                    (System.nanoTime() - t) / 1e6
                }.sorted()
                val d = measure(4, 8000, "Download") { stop, add ->
                    val buf = ByteArray(65536)
                    while (!stop.get()) {
                        val c = URL(DOWN + "&r=" + System.nanoTime()).openConnection() as HttpURLConnection
                        c.connectTimeout = 5000; c.readTimeout = 5000
                        c.inputStream.use { s -> while (!stop.get()) { val r = s.read(buf); if (r < 0) break; add(r.toLong()) } }
                        c.disconnect()
                    }
                }
                val u = measure(3, 6000, "Upload") { stop, add ->
                    val buf = ByteArray(32768)
                    while (!stop.get()) {
                        val c = URL(UP).openConnection() as HttpURLConnection
                        c.doOutput = true; c.requestMethod = "POST"; c.setFixedLengthStreamingMode(2_000_000)
                        c.connectTimeout = 5000; c.readTimeout = 5000
                        try {
                            c.outputStream.use { o -> var sent = 0; while (sent + buf.size <= 2_000_000 && !stop.get()) { o.write(buf); sent += buf.size; add(buf.size.toLong()) } }
                            c.responseCode
                        } catch (e: Exception) {} finally { c.disconnect() }
                    }
                }
                val o = JSONObject().put("ts", System.currentTimeMillis()).put("type", type).put("dl", d.first).put("ul", u.first)
                    .put("ping", pings[2].toInt()).put("bytes", d.second + u.second)
                Store.addTest(this, o)
                runOnUiThread {
                    status.text = String.format(Locale.US, "Done: Down %.1f / Up %.1f Mbps, ping %d ms", d.first, u.first, pings[2].toInt())
                    history()
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Test failed. Check your internet connection." }
            }
            runOnUiThread { btn.isEnabled = true; running = false }
        }.start()
    }
}
