package com.astra.schedule.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Срабатывает на границах пар и в полночь — обновляем виджет. */
class AlarmReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_TICK = "com.astra.schedule.ACTION_TICK"
    }

    override fun onReceive(context: Context, intent: Intent) {
        WidgetUpdater.refreshAll(context)
    }
}
