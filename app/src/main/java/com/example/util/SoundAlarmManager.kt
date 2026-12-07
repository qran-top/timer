package com.example.util

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.WasalatApp

object SoundAlarmManager {

    private const val TAG = "SoundAlarmManager"
    private const val NOTIF_ID_30MIN = 3001
    private const val NOTIF_ID_10MIN = 3002
    private const val NOTIF_ID_5MIN = 3003
    private const val NOTIF_ID_EXPIRED = 3007

    private var currentRingtone: Ringtone? = null

    fun stopAlerts() {
        try {
            currentRingtone?.stop()
            currentRingtone = null
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping alerts: ${e.message}")
        }
    }

    fun triggerTimerReminder(context: Context, minutesLeft: Int) {
        val (notifId, msg, pattern) = when (minutesLeft) {
            30 -> Triple(
                NOTIF_ID_30MIN,
                "باقي 30 دقيقة (نصف ساعة) على انتهاء المؤقت",
                longArrayOf(0, 250, 120, 250)
            )
            10 -> Triple(
                NOTIF_ID_10MIN,
                "باقي 10 دقائق على انتهاء المؤقت",
                longArrayOf(0, 350, 150, 350)
            )
            else -> Triple(
                NOTIF_ID_5MIN,
                "باقي $minutesLeft دقائق فقط على انتهاء المؤقت",
                longArrayOf(0, 450, 150, 450)
            )
        }
        vibratePattern(context, pattern)
        playNotificationSound(context)
        showNotification(
            context = context,
            title = "تنبيه المؤقت ($minutesLeft د)",
            message = msg,
            notificationId = notifId
        )
    }

    fun triggerTimerExpiredAlert(context: Context) {
        vibratePattern(context, longArrayOf(0, 500, 200, 500, 200, 600))
        playNotificationSound(context)
        showNotification(
            context = context,
            title = "انتهى المؤقت",
            message = "انتهى الوقت الذي قمت بتحديده",
            notificationId = NOTIF_ID_EXPIRED
        )
    }

    fun triggerQuickFeedbackVibration(context: Context) {
        vibratePattern(context, longArrayOf(0, 60))
    }

    private fun vibratePattern(context: Context, pattern: LongArray) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(pattern, -1)
            }
        } catch (_: Exception) {
        }
    }

    private fun playNotificationSound(context: Context) {
        try {
            currentRingtone?.stop()
            val uri: Uri? = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            if (uri != null) {
                val ringtone = RingtoneManager.getRingtone(context, uri)
                ringtone?.let {
                    it.audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    currentRingtone = it
                    it.play()
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Sound play error: ${e.message}")
        }
    }

    private fun showNotification(
        context: Context,
        title: String,
        message: String,
        notificationId: Int
    ) {
        try {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                notificationId,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val notification = NotificationCompat.Builder(context, WasalatApp.CHANNEL_ALERT_ID)
                .setContentTitle(title)
                .setContentText(message)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .build()

            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.notify(notificationId, notification)
        } catch (e: Exception) {
            Log.e(TAG, "Notification show error: ${e.message}")
        }
    }
}
