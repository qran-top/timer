package com.example

import android.app.AlarmManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.TimerSession
import com.example.service.MishwarAlarmScheduler
import com.example.ui.components.parseCoordinatesFromText
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("مشوار", appName)
    }

    @Test
    fun `timer session serialization and parsing`() {
        val now = System.currentTimeMillis()
        val session = TimerSession(
            isActive = true,
            durationHours = 3,
            startTimeMillis = now,
            targetEndTimeMillis = now + 3 * 3600_000L
        )
        val json = session.toJsonString()
        val parsed = TimerSession.fromJsonString(json)
        assertNotNull(parsed)
        assertEquals(true, parsed?.isActive)
        assertEquals(3, parsed?.durationHours)
        assertEquals(now + 3 * 3600_000L, parsed?.targetEndTimeMillis)
    }

    @Test
    fun `scheduler sets 30m 10m 5m and expired alarms`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarmManager = Shadows.shadowOf(alarmManager)

        val now = System.currentTimeMillis()
        val session = TimerSession(
            isActive = true,
            durationHours = 2,
            startTimeMillis = now,
            targetEndTimeMillis = now + 2 * 3600_000L
        )
        MishwarAlarmScheduler.scheduleAlarms(context, session)

        val scheduled = shadowAlarmManager.scheduledAlarms
        assertEquals(4, scheduled.size)
    }

    @Test
    fun `parse coordinates from maps link or plain text`() {
        val plain = parseCoordinatesFromText("24.7136, 46.6753")
        assertNotNull(plain)
        assertEquals(24.7136, plain!!.first, 0.0001)
        assertEquals(46.6753, plain.second, 0.0001)

        val mapsUrl = parseCoordinatesFromText("https://www.google.com/maps?q=21.4225,39.8262")
        assertNotNull(mapsUrl)
        assertEquals(21.4225, mapsUrl!!.first, 0.0001)
        assertEquals(39.8262, mapsUrl.second, 0.0001)

        assertNull(parseCoordinatesFromText("invalid text"))
    }

    @Test
    fun `backup json format remains compatible`() {
        val arr = JSONArray()
        val obj = JSONObject().apply {
            put("name", "البيت")
            put("latitude", 24.7136)
            put("longitude", 46.6753)
            put("timestamp", 1700000000000L)
            put("imageUri", "https://example.com/home.png")
        }
        arr.put(obj)

        val parsedArr = JSONArray(arr.toString())
        val first = parsedArr.getJSONObject(0)
        assertEquals("البيت", first.optString("name"))
        assertEquals(24.7136, first.optDouble("latitude"), 0.0001)
        assertEquals("https://example.com/home.png", first.optString("imageUri"))
    }
}
