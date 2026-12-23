package com.routinetracker
import android.app.*
import android.content.*
import android.os.Build
import androidx.work.*
import java.time.*
import java.util.concurrent.TimeUnit

class Reminder(context: Context, params: WorkerParameters): Worker(context, params) {
 override fun doWork(): Result {
  val prefs = applicationContext.getSharedPreferences("settings", 0)
  if (!prefs.getBoolean("reminder", false)) return Result.success()
  val manager = applicationContext.getSystemService(NotificationManager::class.java)
  manager.createNotificationChannel(NotificationChannel("routine", "Daily routine", NotificationManager.IMPORTANCE_DEFAULT))
  val intent = PendingIntent.getActivity(applicationContext, 0, Intent(applicationContext, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
  if (Build.VERSION.SDK_INT < 33 || applicationContext.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
   manager.notify(1, Notification.Builder(applicationContext, "routine").setSmallIcon(android.R.drawable.ic_menu_today).setContentTitle("Daily routine").setContentText("Check off your routines for today.").setContentIntent(intent).setAutoCancel(true).build())
  }
  return Result.success()
 }
 companion object {
  fun schedule(context: Context, enabled: Boolean, hour: Int) {
   val wm = WorkManager.getInstance(context)
   if (!enabled) { wm.cancelUniqueWork("daily-reminder"); return }
   val now = ZonedDateTime.now(); var next = now.withHour(hour).withMinute(0).withSecond(0).withNano(0)
   if (!next.isAfter(now)) next = next.plusDays(1)
   val request = PeriodicWorkRequestBuilder<Reminder>(24, TimeUnit.HOURS).setInitialDelay(Duration.between(now,next).toMillis(), TimeUnit.MILLISECONDS).build()
   wm.enqueueUniquePeriodicWork("daily-reminder", ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, request)
  }
 }
}
