package com.anonenglish.app.ui

import android.Manifest
import android.app.*
import android.content.*
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.anonenglish.app.MainActivity
import java.time.*

internal fun nextStudy(now: ZonedDateTime, minute: Int): ZonedDateTime {
    fun at(date: LocalDate) = date.atStartOfDay().plusMinutes(minute.toLong()).atZone(now.zone)
    return at(now.toLocalDate()).takeIf { it > now } ?: at(now.toLocalDate().plusDays(1))
}

internal fun Context.launchApp(): PendingIntent = PendingIntent.getActivity(this, 0,
    Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
    PendingIntent.FLAG_IMMUTABLE)

private const val channel = "study_daily"
private const val fire = "anon.study"
private val Context.prefs get() = getSharedPreferences(channel, Context.MODE_PRIVATE)
internal fun Context.scheduleStudy() {
    val alarm = getSystemService(AlarmManager::class.java)!!
    val pi = PendingIntent.getBroadcast(this, 0, Intent(this, StudyAlarm::class.java).setAction(fire), PendingIntent.FLAG_IMMUTABLE)
    if (!prefs.getBoolean("on", false)) {
        alarm.cancel(pi)
        getSystemService(NotificationManager::class.java)!!.cancel(81)
        return
    }
    val next = nextStudy(ZonedDateTime.now(), prefs.getInt("time", 1200))
    alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), pi)
}

private fun Context.allowed(): Boolean {
    val nm = getSystemService(NotificationManager::class.java)!!
    nm.createNotificationChannel(NotificationChannel(channel,"每日学习提醒",NotificationManager.IMPORTANCE_DEFAULT))
    return nm.areNotificationsEnabled() && nm.getNotificationChannel(channel).importance != NotificationManager.IMPORTANCE_NONE
}

class StudyAlarm : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        if (!c.prefs.getBoolean("on", false)) return
        c.scheduleStudy()
        if (intent.action != fire || !c.allowed()) return
        val day = LocalDate.now().toEpochDay()
        if (day == c.prefs.getLong("last", -1)) return
        val note = Notification.Builder(c,channel).setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("Anon English · 今天也来练一组吧")
            .setContentText("跟爱音一起复习几个单词，慢慢积累就好。")
            .setContentIntent(c.launchApp()).setAutoCancel(true).build()
        c.getSystemService(NotificationManager::class.java)!!.notify(81,note)
        c.prefs.edit().putLong("last",day).apply()
    }
}

@Composable
internal fun ReminderControl() {
    val c = LocalContext.current
    var time by remember { mutableIntStateOf(c.prefs.getInt("time",1200)) }
    var enabled by remember { mutableStateOf(c.prefs.getBoolean("on",false)) }
    var blocked by remember { mutableStateOf(false) }
    fun save(on: Boolean) {
        enabled = on
        c.prefs.edit().putBoolean("on",on).putInt("time",time).apply()
        c.scheduleStudy()
        blocked = on && !c.allowed()
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { blocked = !c.allowed() }
    LifecycleResumeEffect(enabled) {
        blocked = enabled && !c.allowed()
        onPauseOrDispose {}
    }
    Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
        Text("学习提醒", Modifier.weight(1f))
        TextButton(onClick = {
            TimePickerDialog(c,{ _,h,m -> time = h*60+m; save(enabled) },time/60,time%60,true).show()
        }) { Text("每天 %02d:%02d".format(time/60,time%60)) }
        Switch(enabled, { on ->
            save(on)
            if (on && Build.VERSION.SDK_INT >= 33 && blocked) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        })
    }
    if (blocked) TextButton(onClick = {
        c.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,c.packageName))
    }) { Text("提醒被系统拦截，前往开启通知") }
    else if (enabled) Text("点击时间修改，省电模式下可能延迟。")
}
