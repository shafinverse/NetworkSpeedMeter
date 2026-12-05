package com.shafin.networkspeedmeter

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.TrafficStats
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.graphics.drawable.IconCompat

class SpeedService : Service() {
    private val h = Handler(Looper.getMainLooper())
    private var prx = -1L; private var ptx = 0L; private var pmob = 0L
    private var pw = 0L; private var pm = 0L; private var n = 0

    private val tick = object : Runnable {
        override fun run() {
            val rx = TrafficStats.getTotalRxBytes(); val tx = TrafficStats.getTotalTxBytes()
            val mob = TrafficStats.getMobileRxBytes() + TrafficStats.getMobileTxBytes()
            var d = 0.0; var u = 0.0
            if (prx >= 0 && rx >= prx && tx >= ptx && mob >= pmob) {
                val dr = rx - prx; val dt = tx - ptx; val dm = mob - pmob
                d = dr.toDouble(); u = dt.toDouble(); pm += dm; pw += maxOf(0L, dr + dt - dm)
                sendBroadcast(Intent(ACTION).setPackage(packageName).putExtra("d", d).putExtra("u", u))
            }
            prx = rx; ptx = tx; pmob = mob
            if (++n % 5 == 0) { flush(); checkLimit() }
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(1, build(d, u))
            h.postDelayed(this, 1000)
        }
    }

    private fun flush() { if (pw > 0 || pm > 0) { Store.addUsage(this, pw, pm); pw = 0; pm = 0 } }

    private fun openApp() = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

    /** Status bar icons can only be images, so the live speed is drawn into a bitmap icon every second. */
    private fun speedIcon(num: String, unit: String): IconCompat {
        val s = 96
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val pt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
        pt.textSize = 64f
        while (pt.measureText(num) > s && pt.textSize > 20f) pt.textSize -= 2f
        cv.drawText(num, s / 2f, 52f, pt)
        pt.textSize = 36f
        while (pt.measureText(unit) > s && pt.textSize > 16f) pt.textSize -= 2f
        cv.drawText(unit, s / 2f, 90f, pt)
        return IconCompat.createWithBitmap(bmp)
    }

    private fun build(d: Double, u: Double): Notification {
        val t = Store.usage(this, Store.day())
        val v = when (Cfg.p(this).getString("status_value", "down")) { "up" -> u; "both" -> d + u; else -> d }
        val parts = Cfg.speedParts(this, v)
        return NotificationCompat.Builder(this, "speed")
            .setSmallIcon(speedIcon(parts.first, parts.second))
            .setContentTitle("↓ ${Cfg.speedText(this, d)}    ↑ ${Cfg.speedText(this, u)}")
            .setContentText("${getString(R.string.mobile)}: ${Store.size(t[1] + pm)}    ${getString(R.string.wifi)}: ${Store.size(t[0] + pw)}")
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true).setShowWhen(false)
            .setContentIntent(openApp())
            .build()
    }

    private fun checkLimit() {
        val sp = Cfg.p(this)
        if (!sp.getBoolean("limit_on", false)) return
        val lim = Cfg.limitBytes(this); if (lim <= 0) return
        val used = Cfg.limitUsed(this)
        val lvl = if (used >= lim) 100 else if (used * 10 >= lim * 8) 80 else 0
        if (lvl == 0) return
        val key = "alert_${Store.day(Cfg.cycleStart(this).timeInMillis)}_$lvl"
        if (sp.getBoolean(key, false)) return
        sp.edit().putBoolean(key, true).apply()
        val nt = NotificationCompat.Builder(this, "alerts").setSmallIcon(R.drawable.ic_stat_speed)
            .setContentTitle(getString(if (lvl == 100) R.string.limit_reached else R.string.limit_warning))
            .setContentText(getString(R.string.limit_used_fmt, Store.size(used), Store.size(lim)))
            .setAutoCancel(true).setContentIntent(openApp()).build()
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(2, nt)
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("speed", "Live speed", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel("alerts", "Data limit alerts", NotificationManager.IMPORTANCE_DEFAULT))
        ServiceCompat.startForeground(this, 1, build(0.0, 0.0),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        h.removeCallbacks(tick); h.post(tick)
        return START_STICKY
    }
    override fun onDestroy() { h.removeCallbacks(tick); flush() }
    override fun onBind(i: Intent?): IBinder? = null

    companion object { const val ACTION = "com.shafin.networkspeedmeter.SPEED" }
}

class BootReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED && Cfg.p(c).getBoolean("start_boot", true))
            c.startForegroundService(Intent(c, SpeedService::class.java))
    }
}
