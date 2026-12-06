package com.shafin.networkspeedmeter

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.TypedValue
import android.view.Gravity
import android.view.Menu
import android.view.View
import android.view.MenuItem
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class MainActivity : AppCompatActivity() {
    private lateinit var dl: TextView
    private lateinit var ul: TextView
    private lateinit var summary: LinearLayout
    private lateinit var table: LinearLayout
    private lateinit var weekBox: LinearLayout
    private lateinit var status: TextView
    private lateinit var btn: Button
    private lateinit var hist: LinearLayout
    private var accent = 0; private var cnt = 0; private var tab = 0
    private lateinit var scroll: ScrollView
    private lateinit var pageLive: LinearLayout
    private lateinit var pageUsage: LinearLayout
    private val tabIcons = ArrayList<ImageView>()
    private lateinit var pingTv: TextView
    private val ui = Handler(Looper.getMainLooper())
    private var running = false; private var toSettings = false
    private val DOWN = "https://speed.cloudflare.com/__down?bytes=25000000"
    private val UP = "https://speed.cloudflare.com/__up"

    private val rx = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            dl.text = Cfg.speedText(this@MainActivity, i.getDoubleExtra("d", 0.0))
            ul.text = Cfg.speedText(this@MainActivity, i.getDoubleExtra("u", 0.0))
            if (cnt++ % 10 == 0) usage()
        }
    }

    private val fs: Float get() = when (Cfg.p(this).getString("font_size", "normal")) { "small" -> 0.88f; "large" -> 1.18f; else -> 1f }
    private fun c(id: Int) = ContextCompat.getColor(this, id)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun tv(t: CharSequence, sz: Float, color: Int = c(R.color.text), bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = sz * fs; setTextColor(color); if (bold) setTypeface(null, Typeface.BOLD)
    }
    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(16))
        background = GradientDrawable().apply { setColor(c(R.color.card)); cornerRadius = dp(16).toFloat() }
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(12) }
    }
    private fun btnOf(t: String) = Button(this).apply { text = t; isAllCaps = false }
    private fun row(cells: List<String>, bg: Int, fg: Int, bold: Boolean = false): LinearLayout {
        val r = LinearLayout(this); r.setBackgroundColor(bg)
        cells.forEachIndexed { i, t ->
            r.addView(TextView(this).apply {
                text = t; setTextColor(fg); textSize = 13f * fs
                gravity = if (i == 0) Gravity.START else Gravity.CENTER
                setPadding(dp(8), dp(8), dp(8), dp(8)); if (bold) setTypeface(null, Typeface.BOLD)
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, if (i == 0) 1.3f else 1f))
        }
        return r
    }

    override fun onCreate(b: Bundle?) {
        Cfg.applyNight(this); setTheme(Cfg.accentStyle(this)); super.onCreate(b)
        val tvv = TypedValue(); theme.resolveAttribute(androidx.appcompat.R.attr.colorAccent, tvv, true); accent = tvv.data

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(c(R.color.bg)) }
        val tb = Toolbar(this).apply { setBackgroundColor(c(R.color.card)); setTitleTextColor(c(R.color.text)); elevation = dp(4).toFloat() }
        root.addView(tb, LinearLayout.LayoutParams(MATCH_PARENT, dp(56)))
        setSupportActionBar(tb)

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(12), dp(12), dp(12)) }
        val colUsage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(12), dp(12), dp(12)) }

        val live = card()
        dl = tv("0 B/s", 24f, accent, true); ul = tv("0 B/s", 24f, c(R.color.ul), true)
        fun half(label: String, v: TextView) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            addView(tv(label, 13f, c(R.color.mute))); addView(v)
        }
        val lr = LinearLayout(this)
        lr.addView(half("↓ " + getString(R.string.download), dl), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        lr.addView(half("↑ " + getString(R.string.upload), ul), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        live.addView(tv(getString(R.string.live_speed), 16f, bold = true)); live.addView(lr)
        pingTv = tv("", 13f, c(R.color.mute)).apply { gravity = Gravity.CENTER; setPadding(0, dp(10), 0, 0) }
        live.addView(pingTv)
        col.addView(live)

        summary = card(); col.addView(summary)

        val tc = card(); table = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tc.addView(tv(getString(R.string.daily_usage), 16f, bold = true)); tc.addView(table); colUsage.addView(tc)

        val wc = card(); weekBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        wc.addView(tv(getString(R.string.weekly_usage), 16f, bold = true)); wc.addView(weekBox); colUsage.addView(wc)

        val test = card()
        btn = btnOf(getString(R.string.start_test)).apply { setOnClickListener { runTest() } }
        status = tv(getString(R.string.test_hint), 13f, c(R.color.mute))
        test.addView(tv(getString(R.string.speed_test), 16f, bold = true)); test.addView(btn); test.addView(status)
        col.addView(test)

        val hc = card()
        hist = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        hc.addView(tv(getString(R.string.history), 16f, bold = true)); hc.addView(hist); col.addView(hc)

        pageLive = col; pageUsage = colUsage
        val pages = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        pages.addView(col, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        pages.addView(colUsage, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val frame = FrameLayout(this)
        frame.addView(pages, FrameLayout.LayoutParams(minOf(resources.displayMetrics.widthPixels, dp(640)), WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
        scroll = ScrollView(this).apply { addView(frame) }
        root.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        val bar = LinearLayout(this).apply { setBackgroundColor(c(R.color.card)); elevation = dp(8).toFloat() }
        listOf(Pair(R.drawable.ic_tab_live, R.string.tab_live), Pair(R.drawable.ic_tab_usage, R.string.tab_usage)).forEachIndexed { i, pr ->
            val icon = ImageView(this).apply { setImageResource(pr.first); contentDescription = getString(pr.second) }
            tabIcons.add(icon)
            val item = LinearLayout(this).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(14), 0, dp(14))
                addView(icon, LinearLayout.LayoutParams(dp(26), dp(26)))
                setOnClickListener { selectTab(i) }
            }
            bar.addView(item, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
        root.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        setContentView(root)
        selectTab(b?.getInt("tab") ?: 0)

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        ContextCompat.startForegroundService(this, Intent(this, SpeedService::class.java))
    }

    private fun selectTab(i: Int) {
        tab = i
        pageLive.visibility = if (i == 0) View.VISIBLE else View.GONE
        pageUsage.visibility = if (i == 1) View.VISIBLE else View.GONE
        for (k in 0..1) {
            val colr = if (k == i) accent else c(R.color.mute)
            tabIcons[k].imageTintList = ColorStateList.valueOf(colr)
        }
        scroll.scrollTo(0, 0)
    }

    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putInt("tab", tab) }

    override fun onCreateOptionsMenu(m: Menu): Boolean {
        m.add(0, 1, 0, R.string.settings); m.add(0, 2, 1, R.string.export_csv); m.add(0, 3, 2, R.string.about)
        return true
    }
    override fun onOptionsItemSelected(i: MenuItem): Boolean {
        when (i.itemId) {
            1 -> { toSettings = true; startActivity(Intent(this, SettingsActivity::class.java)) }
            2 -> exportCsv()
            3 -> AlertDialog.Builder(this).setTitle(R.string.app_name).setMessage(getString(R.string.about_msg) + "\n\nVersion " + packageManager.getPackageInfo(packageName, 0).versionName)
                .setPositiveButton(android.R.string.ok, null).show()
        }
        return true
    }

    override fun onRestart() { super.onRestart(); if (toSettings) { toSettings = false; recreate() } }
    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(this, rx, IntentFilter(SpeedService.ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
        usage(); history()
        ui.post(pingLoop)
    }
    override fun onStop() { super.onStop(); unregisterReceiver(rx); ui.removeCallbacks(pingLoop) }

    /** Ping = TCP connect time to 1.1.1.1:443 (tiny, no real data used). Runs every 5 s while the app is open. */
    private val pingLoop = object : Runnable {
        override fun run() {
            if (!Cfg.p(this@MainActivity).getBoolean("show_ping", true)) { pingTv.visibility = View.GONE }
            else {
                pingTv.visibility = View.VISIBLE
                Thread {
                    var ms = -1L
                    try {
                        val t = System.nanoTime(); val sk = Socket()
                        sk.connect(InetSocketAddress("1.1.1.1", 443), 2000); sk.close()
                        ms = (System.nanoTime() - t) / 1_000_000
                    } catch (e: Exception) {}
                    runOnUiThread { pingTv.text = getString(R.string.ping) + ": " + (if (ms >= 0) "$ms ms" else "–") }
                }.start()
            }
            ui.postDelayed(this, 5000)
        }
    }

    private fun usage() {
        val sp = Cfg.p(this)
        val t = Store.usage(this, Store.day()); val cyc = Cfg.cycleUsage(this)

        summary.removeAllViews()
        fun block(title: Int, w: Long, m: Long) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(tv(getString(title), 13f, c(R.color.mute)))
            addView(tv(Store.size(w + m), 22f, bold = true))
            addView(tv("${getString(R.string.mobile)} ${Store.size(m)}", 12f, c(R.color.mute)))
            addView(tv("${getString(R.string.wifi)} ${Store.size(w)}", 12f, c(R.color.mute)))
        }
        val r = LinearLayout(this)
        r.addView(block(R.string.today, t[0], t[1]), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        r.addView(block(R.string.this_month, cyc[0], cyc[1]), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        summary.addView(r)
        val lim = Cfg.limitBytes(this)
        if (sp.getBoolean("limit_on", false) && lim > 0) {
            val used = Cfg.limitUsed(this)
            val pb = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 1000; progress = minOf(1000L, used * 1000 / lim).toInt()
                progressTintList = ColorStateList.valueOf(if (used >= lim) Color.RED else accent)
            }
            summary.addView(pb, LinearLayout.LayoutParams(MATCH_PARENT, dp(12)).apply { topMargin = dp(12) })
            summary.addView(tv(getString(R.string.limit_used_fmt, Store.size(used), Store.size(lim)), 13f, c(R.color.mute)))
        } else {
            summary.addView(tv(getString(R.string.no_limit), 12f, c(R.color.mute)).apply { setPadding(0, dp(10), 0, 0) })
        }

        table.removeAllViews()
        val fmt = SimpleDateFormat("dd-MMM-yyyy", Locale.getDefault())
        table.addView(row(listOf(R.string.date, R.string.mobile, R.string.wifi, R.string.total).map { getString(it) }, accent, Color.WHITE, true))
        for (i in 0 until 30) {
            val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -i) }
            val u = Store.usage(this, Store.day(cal.timeInMillis))
            table.addView(row(
                listOf(if (i == 0) getString(R.string.today) else fmt.format(cal.time), Store.size(u[1]), Store.size(u[0]), Store.size(u[0] + u[1])),
                if (i % 2 == 0) c(R.color.card) else c(R.color.row_alt), c(R.color.text)))
        }
        table.addView(row(listOf(getString(R.string.this_month), Store.size(cyc[1]), Store.size(cyc[0]), Store.size(cyc[0] + cyc[1])), accent, Color.WHITE, true))

        weekBox.removeAllViews()
        weekBox.addView(row(listOf("", getString(R.string.wifi), getString(R.string.mobile), getString(R.string.total)), accent, Color.WHITE, true))
        for (w in 0 until 5) {
            var wf = 0L; var mo = 0L
            for (d in 0 until 7) {
                val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -(w * 7 + d)) }
                val u = Store.usage(this, Store.day(cal.timeInMillis)); wf += u[0]; mo += u[1]
            }
            weekBox.addView(row(
                listOf(if (w == 0) getString(R.string.this_week) else getString(R.string.weeks_ago, w), Store.size(wf), Store.size(mo), Store.size(wf + mo)),
                if (w % 2 == 0) c(R.color.card) else c(R.color.row_alt), c(R.color.text)))
        }
    }

    private fun history() {
        hist.removeAllViews()
        hist.addView(btnOf(getString(R.string.export_csv)).apply { setOnClickListener { exportCsv() } })
        val l = Store.tests(this).sortedByDescending { it.getLong("ts") }
        if (l.isEmpty()) hist.addView(tv(getString(R.string.no_tests), 14f, c(R.color.mute)))
        l.forEach {
            hist.addView(tv(String.format(Locale.US, "%s  %s\n↓ %.1f  ↑ %.1f Mbps  Ping %d ms",
                Store.stamp(it.getLong("ts")), it.getString("type"), it.getDouble("dl"), it.getDouble("ul"), it.getInt("ping")), 14f)
                .apply { setPadding(0, dp(8), 0, dp(8)) })
        }
    }

    private fun exportCsv() {
        val l = Store.tests(this).sortedBy { it.getLong("ts") }
        if (l.isEmpty()) { Toast.makeText(this, R.string.no_export, Toast.LENGTH_SHORT).show(); return }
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
            Toast.makeText(this, R.string.saved_dl, Toast.LENGTH_LONG).show()
        } catch (e: Exception) { Toast.makeText(this, R.string.export_fail, Toast.LENGTH_LONG).show() }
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
                runOnUiThread { status.text = getString(R.string.measuring) }
                val pings = (1..5).map {
                    val t = System.nanoTime()
                    val c = URL("https://speed.cloudflare.com/__down?bytes=0").openConnection() as HttpURLConnection
                    c.inputStream.use { s -> s.readBytes() }; c.disconnect()
                    (System.nanoTime() - t) / 1e6
                }.sorted()
                val d = measure(4, 8000, getString(R.string.download)) { stop, add ->
                    val buf = ByteArray(65536)
                    while (!stop.get()) {
                        val c = URL(DOWN + "&r=" + System.nanoTime()).openConnection() as HttpURLConnection
                        c.connectTimeout = 5000; c.readTimeout = 5000
                        c.inputStream.use { s -> while (!stop.get()) { val r = s.read(buf); if (r < 0) break; add(r.toLong()) } }
                        c.disconnect()
                    }
                }
                val u = measure(3, 6000, getString(R.string.upload)) { stop, add ->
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
                runOnUiThread { status.text = getString(R.string.test_done, d.first, u.first, pings[2].toInt()); history() }
            } catch (e: Exception) {
                runOnUiThread { status.text = getString(R.string.test_fail) }
            }
            runOnUiThread { btn.isEnabled = true; running = false }
        }.start()
    }
}
