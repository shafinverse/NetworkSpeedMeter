package com.shafin.networkspeedmeter

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.TrafficStats
import android.os.*
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import java.util.Locale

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
            if (++n % 5 == 0) flush()
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(1, build(d, u))
            h.postDelayed(this, 1000)
        }
    }

    private fun flush() { if (pw > 0 || pm > 0) { Store.addUsage(this, pw, pm); pw = 0; pm = 0 } }

    private fun build(d: Double, u: Double): Notification {
        val t = Store.usage(this, Store.day())
        return NotificationCompat.Builder(this, "speed")
            .setSmallIcon(R.drawable.ic_stat_speed)
            .setContentTitle("Down: ${speed(d)}   Up: ${speed(u)}")
            .setContentText("Mobile: ${Store.size(t[1] + pm)}   WiFi: ${Store.size(t[0] + pw)}")
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .build()
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(NotificationChannel("speed", "Live speed", NotificationManager.IMPORTANCE_LOW))
        ServiceCompat.startForeground(this, 1, build(0.0, 0.0),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        h.removeCallbacks(tick); h.post(tick)
        return START_STICKY
    }
    override fun onDestroy() { h.removeCallbacks(tick); flush() }
    override fun onBind(i: Intent?): IBinder? = null

    companion object {
        const val ACTION = "com.shafin.networkspeedmeter.SPEED"
        fun speed(b: Double): String = when {
            b >= 1e6 -> String.format(Locale.US, "%.2f MB/s", b / 1e6)
            b >= 1e3 -> String.format(Locale.US, "%.1f KB/s", b / 1e3)
            else -> String.format(Locale.US, "%.0f B/s", b)
        }
    }
}

class BootReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED) c.startForegroundService(Intent(c, SpeedService::class.java))
    }
}
