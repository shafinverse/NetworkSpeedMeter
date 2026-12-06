package com.shafin.networkspeedmeter

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import androidx.preference.PreferenceManager
import java.util.*

object Cfg {
    /** Change this to your GitHub repo / release page if the app is not on Google Play. */
    const val RATE_URL = "https://play.google.com/store/apps/details?id=com.shafin.networkspeedmeter"

    fun p(c: Context): SharedPreferences = PreferenceManager.getDefaultSharedPreferences(c)

    fun accentStyle(c: Context): Int = when (p(c).getString("accent", "teal")) {
        "blue" -> R.style.Theme_App_Blue
        "purple" -> R.style.Theme_App_Purple
        "orange" -> R.style.Theme_App_Orange
        "pink" -> R.style.Theme_App_Pink
        else -> R.style.Theme_App
    }

    fun applyNight(c: Context) = AppCompatDelegate.setDefaultNightMode(
        when (p(c).getString("theme", "system")) {
            "light" -> AppCompatDelegate.MODE_NIGHT_NO
            "dark" -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        })

    /** number + unit for a speed given in bytes per second */
    fun speedParts(c: Context, bps: Double): Pair<String, String> {
        val bits = p(c).getString("units", "bytes") == "bits"
        val v = if (bits) bps * 8 else bps
        val x: Double; val u: String
        when {
            v >= 1e6 -> { x = v / 1e6; u = if (bits) "Mbps" else "MB/s" }
            v >= 1e3 -> { x = v / 1e3; u = if (bits) "Kbps" else "KB/s" }
            else -> { x = v; u = if (bits) "bps" else "B/s" }
        }
        return Pair(String.format(Locale.US, if (x < 10) "%.1f" else "%.0f", x), u)
    }
    fun speedText(c: Context, bps: Double): String = speedParts(c, bps).let { "${it.first} ${it.second}" }

    fun limitBytes(c: Context): Long = ((p(c).getString("limit_gb", "10")?.toDoubleOrNull() ?: 0.0) * 1e9).toLong()

    fun cycleStart(c: Context): Calendar {
        val d = (p(c).getString("cycle_day", "1")?.toIntOrNull() ?: 1).coerceIn(1, 28)
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        if (cal.get(Calendar.DAY_OF_MONTH) < d) cal.add(Calendar.MONTH, -1)
        cal.set(Calendar.DAY_OF_MONTH, d)
        return cal
    }

    /** [wifi, mobile] bytes used since the billing cycle started */
    fun cycleUsage(c: Context): LongArray {
        var w = 0L; var m = 0L
        val cal = cycleStart(c); val end = System.currentTimeMillis()
        while (cal.timeInMillis <= end) {
            val u = Store.usage(c, Store.day(cal.timeInMillis)); w += u[0]; m += u[1]
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return longArrayOf(w, m)
    }

    fun limitUsed(c: Context): Long {
        val u = cycleUsage(c)
        return if (p(c).getString("limit_scope", "mobile") == "total") u[0] + u[1] else u[1]
    }
}
