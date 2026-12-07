package com.example.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.model.TimerSession

object MishwarAlarmScheduler {
    private const val TAG = "MishwarAlarmScheduler"

    const val ACTION_ALARM_30MIN = "com.example.mishwar.ACTION_ALARM_30MIN"
    const val ACTION_ALARM_10MIN = "com.example.mishwar.ACTION_ALARM_10MIN"
    const val ACTION_ALARM_5MIN = "com.example.mishwar.ACTION_ALARM_5MIN"
    const val ACTION_ALARM_EXPIRED = "com.example.mishwar.ACTION_ALARM_EXPIRED"

    private const val REQUEST_CODE_30MIN = 5001
    private const val REQUEST_CODE_10MIN = 5002
    private const val REQUEST_CODE_5MIN = 5003
    private const val REQUEST_CODE_EXPIRED = 5004

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return alarmManager.canScheduleExactAlarms()
    }

    fun scheduleAlarms(context: Context, session: TimerSession) {
        cancelAlarms(context)
        if (!session.isActive || session.targetEndTimeMillis <= 0L) return

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val now = System.currentTimeMillis()
        val target = session.targetEndTimeMillis

        // 30 min before end
        if (session.alert30Min) {
            val time30Min = target - (30 * 60 * 1000L)
            if (time30Min > now) {
                setExactAlarm(context, alarmManager, REQUEST_CODE_30MIN, ACTION_ALARM_30MIN, time30Min)
            }
        }

        // 10 min before end
        if (session.alert10Min) {
            val time10Min = target - (10 * 60 * 1000L)
            if (time10Min > now) {
                setExactAlarm(context, alarmManager, REQUEST_CODE_10MIN, ACTION_ALARM_10MIN, time10Min)
            }
        }

        // 5 min before end
        if (session.alert5Min) {
            val time5Min = target - (5 * 60 * 1000L)
            if (time5Min > now) {
                setExactAlarm(context, alarmManager, REQUEST_CODE_5MIN, ACTION_ALARM_5MIN, time5Min)
            }
        }

        // Exact end time
        if (target > now) {
            setExactAlarm(context, alarmManager, REQUEST_CODE_EXPIRED, ACTION_ALARM_EXPIRED, target)
        }
    }

    fun cancelAlarms(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        listOf(
            REQUEST_CODE_30MIN to ACTION_ALARM_30MIN,
            REQUEST_CODE_10MIN to ACTION_ALARM_10MIN,
            REQUEST_CODE_5MIN to ACTION_ALARM_5MIN,
            REQUEST_CODE_EXPIRED to ACTION_ALARM_EXPIRED
        ).forEach { (code, action) ->
            val intent = Intent(context, MishwarAlarmReceiver::class.java).apply {
                this.action = action
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                code,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE
            )
            if (pendingIntent != null) {
                alarmManager.cancel(pendingIntent)
                pendingIntent.cancel()
            }
        }
    }

    private fun setExactAlarm(
        context: Context,
        alarmManager: AlarmManager,
        requestCode: Int,
        action: String,
        triggerAtMillis: Long
    ) {
        val intent = Intent(context, MishwarAlarmReceiver::class.java).apply {
            this.action = action
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            } else {
                alarmManager.setExact(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Exact alarm fallback: ${e.message}")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            } else {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error setting alarm: ${e.message}")
        }
    }
}
