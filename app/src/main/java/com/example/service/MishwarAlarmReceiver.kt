package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.data.TripPreferences
import com.example.util.SoundAlarmManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MishwarAlarmReceiver : BroadcastReceiver() {
    companion object {
        private const val TAG = "MishwarAlarmReceiver"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val preferences = TripPreferences(context.applicationContext)
                val session = preferences.timerSessionFlow.first()

                if (action == Intent.ACTION_BOOT_COMPLETED) {
                    if (session.isActive && session.targetEndTimeMillis > System.currentTimeMillis()) {
                        MishwarAlarmScheduler.scheduleAlarms(context.applicationContext, session)
                    }
                    return@launch
                }

                if (!session.isActive) return@launch

                when (action) {
                    MishwarAlarmScheduler.ACTION_ALARM_30MIN -> {
                        if (session.alert30Min) {
                            SoundAlarmManager.triggerTimerReminder(context.applicationContext, minutesLeft = 30)
                        }
                    }
                    MishwarAlarmScheduler.ACTION_ALARM_10MIN -> {
                        if (session.alert10Min) {
                            SoundAlarmManager.triggerTimerReminder(context.applicationContext, minutesLeft = 10)
                        }
                    }
                    MishwarAlarmScheduler.ACTION_ALARM_5MIN -> {
                        if (session.alert5Min) {
                            SoundAlarmManager.triggerTimerReminder(context.applicationContext, minutesLeft = 5)
                        }
                    }
                    MishwarAlarmScheduler.ACTION_ALARM_EXPIRED -> {
                        SoundAlarmManager.triggerTimerExpiredAlert(context.applicationContext)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error handling timer alarm: ${e.message}", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
