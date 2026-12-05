package com.shafin.networkspeedmeter

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class SpeedWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = push(c, m, ids, 0.0, 0.0)

    companion object {
        fun push(c: Context, m: AppWidgetManager, ids: IntArray, d: Double, u: Double) {
            val t = Store.usage(c, Store.day())
            val rv = RemoteViews(c.packageName, R.layout.widget_speed)
            rv.setTextViewText(R.id.w_lbl_down, c.getString(R.string.down_short))
            rv.setTextViewText(R.id.w_lbl_up, c.getString(R.string.up_short))
            rv.setTextViewText(R.id.w_down, Cfg.speedText(c, d))
            rv.setTextViewText(R.id.w_up, Cfg.speedText(c, u))
            rv.setTextViewText(R.id.w_usage, "${c.getString(R.string.today)}: ${c.getString(R.string.mobile)} ${Store.size(t[1])} · ${c.getString(R.string.wifi)} ${Store.size(t[0])}")
            rv.setOnClickPendingIntent(R.id.w_root,
                PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            m.updateAppWidget(ids, rv)
        }

        /** Called by the service every second; does nothing if no widget is placed. */
        fun update(c: Context, d: Double, u: Double) {
            val m = AppWidgetManager.getInstance(c)
            val ids = m.getAppWidgetIds(ComponentName(c, SpeedWidget::class.java))
            if (ids.isNotEmpty()) push(c, m, ids, d, u)
        }
    }
}
