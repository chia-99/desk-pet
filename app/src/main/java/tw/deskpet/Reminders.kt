package tw.deskpet

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.app.Notification

/** 用 AlarmManager 排提醒，螢幕關著、寵物沒放出來也會跳通知 */
object Reminders {
    private const val CHANNEL = "remind"

    private fun pending(ctx: Context, r: Reminder) = PendingIntent.getBroadcast(
        ctx, r.id.toInt(),
        Intent(ctx, ReminderReceiver::class.java).putExtra("id", r.id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun schedule(ctx: Context, r: Reminder) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = pending(ctx, r)
        // 有「精確鬧鐘」權限就準時響，沒有的話系統可能晚幾分鐘
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, pi)
    }

    fun cancel(ctx: Context, r: Reminder) = ctx.getSystemService(AlarmManager::class.java).cancel(pending(ctx, r))

    fun rescheduleAll(ctx: Context) {
        PetData.load(ctx)
        val now = System.currentTimeMillis()
        PetData.reminders.toList().forEach { r ->
            if (r.at > now) schedule(ctx, r)
            else fire(ctx, r)   // 關機期間錯過的
        }
    }

    /** 寵物收起來時（沒有寵物可以說話）：改發一則通知 */
    fun notifyText(ctx: Context, text: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "提醒", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val lines = text.lines()
        nm.notify(9000 + (text.hashCode() and 0xFFF), Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_pet)
            .setContentTitle(lines.first())
            .setContentText(lines.drop(1).joinToString("、").ifEmpty { null })
            .setStyle(Notification.BigTextStyle().bigText(lines.drop(1).joinToString("\n")))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build())
    }

    fun fire(ctx: Context, r: Reminder) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "提醒", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(r.id.toInt(), Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_pet)
            .setContentTitle("⏰ ${r.text}")
            .setContentText("提醒時間到囉")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build())
        PetService.instance?.announce("⏰ ${r.text}", notifyIfNoPet = false)   // 上面已經發了通知

        val next = DateMath.nextFire(r, System.currentTimeMillis())
        val i = PetData.reminders.indexOfFirst { it.id == r.id }
        if (next == null) { if (i >= 0) PetData.reminders.removeAt(i) }
        else {
            val nr = r.copy(at = next)
            if (i >= 0) PetData.reminders[i] = nr
            schedule(ctx, nr)
        }
        PetData.save(ctx)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        PetData.load(ctx)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            Reminders.rescheduleAll(ctx)
            // 開機自動放出寵物
            val cfg = PetConfig.load(PetConfig.prefs(ctx))
            if (cfg.bootStart && android.provider.Settings.canDrawOverlays(ctx)) runCatching { PetService.start(ctx) }
            return
        }
        val id = intent.getLongExtra("id", -1L)
        PetData.reminders.find { it.id == id }?.let { Reminders.fire(ctx, it) }
    }
}
