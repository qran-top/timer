package com.example.model

import org.json.JSONObject

data class LocationPoint(
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float = 0f,
    val timestamp: Long = System.currentTimeMillis(),
    val addressName: String = ""
)

data class TimerSession(
    val isActive: Boolean = false,
    val durationHours: Int = 1,
    val startTimeMillis: Long = 0L,
    val targetEndTimeMillis: Long = 0L
) {
    fun toJsonString(): String {
        return JSONObject().apply {
            put("isActive", isActive)
            put("durationHours", durationHours)
            put("startTimeMillis", startTimeMillis)
            put("targetEndTimeMillis", targetEndTimeMillis)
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
                    targetEndTimeMillis = json.optLong("targetEndTimeMillis", 0L)
                )
            } catch (e: Exception) {
                null
            }
        }
    }
}
