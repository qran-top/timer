package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.AddressSortMode
import com.example.model.TimerAlertPrefs
import com.example.model.TimerSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class TripPreferences(context: Context) {

    companion object {
        private const val PREFS_NAME = "mishwar_prefs"
        private const val KEY_TIMER_SESSION_JSON = "timer_session_json"
        private const val KEY_SORT_MODE = "address_sort_mode"
        private const val KEY_ALERT_30 = "alert_30_min"
        private const val KEY_ALERT_10 = "alert_10_min"
        private const val KEY_ALERT_5 = "alert_5_min"

        @Volatile
        private var sharedState: MutableStateFlow<TimerSession>? = null

        private fun getPrefs(context: Context): SharedPreferences =
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        private fun getOrInitFlow(context: Context): MutableStateFlow<TimerSession> {
            return sharedState ?: synchronized(this) {
                sharedState ?: run {
                    val json = getPrefs(context).getString(KEY_TIMER_SESSION_JSON, "") ?: ""
                    val initial = TimerSession.fromJsonString(json) ?: TimerSession(isActive = false)
                    MutableStateFlow(initial).also { sharedState = it }
                }
            }
        }
    }

    private val prefs = getPrefs(context)
    private val _timerSessionFlow = getOrInitFlow(context)

    val timerSessionFlow: Flow<TimerSession> = _timerSessionFlow.asStateFlow()

    fun saveTimerSession(session: TimerSession) {
        prefs.edit().putString(KEY_TIMER_SESSION_JSON, session.toJsonString()).apply()
        _timerSessionFlow.value = session
    }

    fun clearTimerSession() {
        prefs.edit().remove(KEY_TIMER_SESSION_JSON).apply()
        _timerSessionFlow.value = TimerSession(isActive = false)
    }

    fun getSortMode(): AddressSortMode {
        val raw = prefs.getString(KEY_SORT_MODE, AddressSortMode.RECENT.name)
        return try {
            AddressSortMode.valueOf(raw ?: AddressSortMode.RECENT.name)
        } catch (_: Exception) {
            AddressSortMode.RECENT
        }
    }

    fun saveSortMode(mode: AddressSortMode) {
        prefs.edit().putString(KEY_SORT_MODE, mode.name).apply()
    }

    fun getAlertPrefs(): TimerAlertPrefs {
        return TimerAlertPrefs(
            alert30Min = prefs.getBoolean(KEY_ALERT_30, true),
            alert10Min = prefs.getBoolean(KEY_ALERT_10, true),
            alert5Min = prefs.getBoolean(KEY_ALERT_5, true)
        )
    }

    fun saveAlertPrefs(alertPrefs: TimerAlertPrefs) {
        prefs.edit()
            .putBoolean(KEY_ALERT_30, alertPrefs.alert30Min)
            .putBoolean(KEY_ALERT_10, alertPrefs.alert10Min)
            .putBoolean(KEY_ALERT_5, alertPrefs.alert5Min)
            .apply()
    }
}
