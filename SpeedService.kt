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
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.wifi.WifiManager
import android.telephony.*
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.graphics.drawable.IconCompat

class SpeedService : Service() {
    private val h = Handler(Looper.getMainLooper())
    private var prx = -1L; private var ptx = 0L; private var pmob = 0L
    private var pw = 0L; private var pm = 0L; private var n = 0
    @Volatile private var cellDbm = Int.MAX_VALUE
    @Volatile private var cellPct = -1
    private var signalCb: Any? = null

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
            SpeedWidget.update(this@SpeedService, d, u)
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
        val pt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER }
        // Condensed semi-bold lets the digits get taller while still fitting the square status bar icon.
        val cond = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
        pt.typeface = Typeface.create(cond, 600, false)
        pt.textSize = 74f
        while (pt.measureText(num) > s - 2 && pt.textSize > 20f) pt.textSize -= 1f
        cv.drawText(num, s / 2f, 54f, pt)
        pt.typeface = Typeface.create(Typeface.DEFAULT, 600, false)   // unit: normal width (not condensed), semi-bold
        pt.textSize = 36f
        while (pt.measureText(unit) > s - 2 && pt.textSize > 16f) pt.textSize -= 1f
        cv.drawText(unit, s / 2f, 88f, pt)
        return IconCompat.createWithBitmap(bmp)
    }

    private fun build(d: Double, u: Double): Notification {
        val t = Store.usage(this, Store.day())
        val v = when (Cfg.p(this).getString("status_value", "down")) { "up" -> u; "both" -> d + u; else -> d }
        val parts = Cfg.speedParts(this, v)
        val downText = Cfg.speedText(this, d); val upText = Cfg.speedText(this, u)
        val usageText = "${getString(R.string.mobile)}: ${Store.size(t[1] + pm)}    ${getString(R.string.wifi)}: ${Store.size(t[0] + pw)}"
        val downLbl = getString(R.string.down_short); val upLbl = getString(R.string.up_short)
        val rv = RemoteViews(packageName, R.layout.notif_speed)
        rv.setTextViewText(R.id.lbl_down, downLbl); rv.setTextViewText(R.id.val_down, downText)
        rv.setTextViewText(R.id.lbl_up, upLbl); rv.setTextViewText(R.id.val_up, upText)
        rv.setTextViewText(R.id.usage, usageText)
        rv.setTextViewText(R.id.signal, signalText())
        return NotificationCompat.Builder(this, "speed")
            .setSmallIcon(speedIcon(parts.first, parts.second))
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(rv).setCustomBigContentView(rv)
            .setContentTitle("$downLbl $downText   $upLbl $upText").setContentText(usageText)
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

    /** Mobile signal: exact dBm from the modem, converted to % with practical ranges per technology. */
    private fun readCell(s: SignalStrength) {
        val cs = s.cellSignalStrengths.firstOrNull { it.dbm != Int.MAX_VALUE && it.dbm < 0 }
        if (cs == null) { cellDbm = Int.MAX_VALUE; cellPct = -1; return }
        val range = when (cs) {
            is CellSignalStrengthNr, is CellSignalStrengthLte -> Pair(-120, -70)
            is CellSignalStrengthWcdma -> Pair(-115, -50)
            else -> Pair(-110, -55)
        }
        cellDbm = cs.dbm
        cellPct = ((cs.dbm - range.first) * 100 / (range.second - range.first)).coerceIn(0, 100)
    }

    private fun listenSignal() {
        if (signalCb != null) return
        val tm = getSystemService(TelephonyManager::class.java) ?: return
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                val c = object : TelephonyCallback(), TelephonyCallback.SignalStrengthsListener {
                    override fun onSignalStrengthsChanged(signalStrength: SignalStrength) { readCell(signalStrength) }
                }
                tm.registerTelephonyCallback(mainExecutor, c); signalCb = c
            } else {
                @Suppress("DEPRECATION")
                val l = object : PhoneStateListener() {
                    override fun onSignalStrengthsChanged(signalStrength: SignalStrength) { readCell(signalStrength) }
                }
                @Suppress("DEPRECATION")
                tm.listen(l, PhoneStateListener.LISTEN_SIGNAL_STRENGTHS); signalCb = l
            }
        } catch (e: Exception) {}
    }

    private fun unlistenSignal() {
        val cb = signalCb ?: return
        val tm = getSystemService(TelephonyManager::class.java) ?: return
        try {
            if (Build.VERSION.SDK_INT >= 31) tm.unregisterTelephonyCallback(cb as TelephonyCallback)
            else @Suppress("DEPRECATION") tm.listen(cb as PhoneStateListener, PhoneStateListener.LISTEN_NONE)
        } catch (e: Exception) {}
        signalCb = null
    }

    private fun signalText(): String {
        val cm = getSystemService(ConnectivityManager::class.java)
        val cap = cm.getNetworkCapabilities(cm.activeNetwork)
        return when {
            cap?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> {
                @Suppress("DEPRECATION")
                val rssi = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).connectionInfo.rssi
                val pct = (2 * (rssi + 100)).coerceIn(0, 100)   // -100 dBm = 0%, -50 dBm = 100%
                "${getString(R.string.signal_wifi)}: $pct%  ($rssi dBm)"
            }
            cap?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true ->
                if (cellPct >= 0) "${getString(R.string.signal_mobile)}: $cellPct%  ($cellDbm dBm)"
                else "${getString(R.string.signal_mobile)}: –"
            else -> getString(R.string.signal_none)
        }
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("speed", "Live speed", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel("alerts", "Data limit alerts", NotificationManager.IMPORTANCE_DEFAULT))
        ServiceCompat.startForeground(this, 1, build(0.0, 0.0),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        listenSignal()
        h.removeCallbacks(tick); h.post(tick)
        return START_STICKY
    }
    override fun onDestroy() { h.removeCallbacks(tick); unlistenSignal(); flush() }
    override fun onBind(i: Intent?): IBinder? = null

    companion object { const val ACTION = "com.shafin.networkspeedmeter.SPEED" }
}

class BootReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED && Cfg.p(c).getBoolean("start_boot", true))
            c.startForegroundService(Intent(c, SpeedService::class.java))
    }
}
