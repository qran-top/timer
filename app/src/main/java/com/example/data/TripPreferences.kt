package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.TimerSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class TripPreferences(context: Context) {

    companion object {
        private const val PREFS_NAME = "mishwar_prefs"
        private const val KEY_TIMER_SESSION_JSON = "timer_session_json"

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
}
