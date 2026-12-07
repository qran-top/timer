package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.room.Room
import com.example.data.AppDatabase
import com.example.data.LocationHistoryRepository

class WasalatApp : Application() {

    companion object {
        const val CHANNEL_ALERT_ID = "mishwar_channel_alert"

        lateinit var database: AppDatabase
            private set
        lateinit var repository: LocationHistoryRepository
            private set
    }

    override fun onCreate() {
        super.onCreate()

        database = Room.databaseBuilder(
            this,
            AppDatabase::class.java,
            "wasalat_database"
        )
            .addMigrations(AppDatabase.MIGRATION_2_3)
            .fallbackToDestructiveMigration()
            .build()

        repository = LocationHistoryRepository(database.locationHistoryDao())

        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = getSystemService(NotificationManager::class.java)
            val alertChannel = NotificationChannel(
                CHANNEL_ALERT_ID,
                getString(R.string.notif_channel_alert),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "تنبيهات انتهاء المؤقت"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 400, 200, 500)
                setShowBadge(true)
            }
            notificationManager?.createNotificationChannel(alertChannel)
        }
    }
}
