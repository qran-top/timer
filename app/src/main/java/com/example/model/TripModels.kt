package com.example.model

import androidx.compose.runtime.Immutable
import com.example.data.LocationHistoryEntity
import org.json.JSONObject
import java.util.Calendar

enum class AddressSortMode {
    RECENT,
    NAME,
    DAY
}

@Immutable
data class AddressUiItem(
    val entity: LocationHistoryEntity,
    val dayOfWeek: Int,
    val dayHeaderLabel: String,
    val usageSubtitle: String,
    val hasBeenUsed: Boolean
)

@Immutable
data class DayAddressGroup(
    val dayOfWeek: Int,
    val headerTitle: String,
    val isToday: Boolean,
    val items: List<AddressUiItem>
)

@Immutable
data class LocationPoint(
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float = 0f,
    val timestamp: Long = System.currentTimeMillis(),
    val addressName: String = ""
)

@Immutable
data class TimerAlertPrefs(
    val alert30Min: Boolean = true,
    val alert10Min: Boolean = true,
    val alert5Min: Boolean = true
)

@Immutable
data class TimerSession(
    val isActive: Boolean = false,
    val durationHours: Int = 1,
    val startTimeMillis: Long = 0L,
    val targetEndTimeMillis: Long = 0L,
    val alert30Min: Boolean = true,
    val alert10Min: Boolean = true,
    val alert5Min: Boolean = true
) {
    fun toJsonString(): String {
        return JSONObject().apply {
            put("isActive", isActive)
            put("durationHours", durationHours)
            put("startTimeMillis", startTimeMillis)
            put("targetEndTimeMillis", targetEndTimeMillis)
            put("alert30Min", alert30Min)
            put("alert10Min", alert10Min)
            put("alert5Min", alert5Min)
        }.toString()
    }

    companion object {
        fun fromJsonString(jsonString: String): TimerSession? {
            return try {
                if (jsonString.isBlank()) return null
                val json = JSONObject(jsonString)
                TimerSession(
                    isActive = json.optBoolean("isActive", false),
                    durationHours = json.optInt("durationHours", 1),
                    startTimeMillis = json.optLong("startTimeMillis", 0L),
                    targetEndTimeMillis = json.optLong("targetEndTimeMillis", 0L),
                    alert30Min = json.optBoolean("alert30Min", true),
                    alert10Min = json.optBoolean("alert10Min", true),
                    alert5Min = json.optBoolean("alert5Min", true)
                )
            } catch (e: Exception) {
                null
            }
        }
    }
}

/**
 * Computes a target end time by adding [durationHours] to [nowMillis] and snapping
 * to the nearest quarter-hour (:00, :15, :30, :45) with zero seconds/millis.
 * Example: 10:05 + 1h -> 11:00 (not 11:05); 10:23 + 1h -> 11:30; 10:11 + 1h -> 11:15.
 */
fun computeSnappedTargetMillis(nowMillis: Long, durationHours: Int): Long {
    val cal = Calendar.getInstance().apply {
        timeInMillis = nowMillis + (durationHours * 3600_000L)
    }
    val totalSecondsInHour = cal.get(Calendar.MINUTE) * 60 + cal.get(Calendar.SECOND)
    // Half of 15 minutes (900s) is 450s -> round to nearest 15-minute mark
    val nearestQuarterMinutes = ((totalSecondsInHour + 450) / 900) * 15

    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    cal.add(Calendar.MINUTE, nearestQuarterMinutes)

    // Safety guard: never snap to the past
    if (cal.timeInMillis <= nowMillis + 60_000L) {
        cal.add(Calendar.MINUTE, 15)
    }
    return cal.timeInMillis
}
