package com.anonenglish.app

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import com.anonenglish.app.ui.StudyAlarm
import com.anonenglish.app.ui.scheduleStudy
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class AlarmTest {
    @Test fun toggleAndRestoreDailyAlarm() {
        val c=RuntimeEnvironment.getApplication()
        val alarms=shadowOf(c.getSystemService(Context.ALARM_SERVICE) as AlarmManager)
        val prefs=c.getSharedPreferences("study_daily",0)
        prefs.edit().putBoolean("on",true).putInt("time",630).apply()
        c.scheduleStudy()
        assertEquals(1,alarms.scheduledAlarms.size)
        StudyAlarm().onReceive(c,Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(1,alarms.scheduledAlarms.size)
        prefs.edit().putBoolean("on",false).apply()
        c.scheduleStudy()
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }
}
