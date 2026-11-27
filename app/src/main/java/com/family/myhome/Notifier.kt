package com.family.myhome

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

// 매일 정한 시각에 유통기한이 임박하거나 지난 물품을 알려 줘요 (폰 안에서만 동작해요).
object Notifier {
    private const val CH = "expiry"
    private const val ID = 1001

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CH) == null) {
            nm.createNotificationChannel(NotificationChannel(CH, "유통기한 알림", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "유통기한이 임박하거나 지난 물품을 알려 줘요" })
        }
    }

    fun canNotify(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED

    private fun openApp(ctx: Context): PendingIntent =
        PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    // 알림을 띄워요. 보낼 게 없으면 test 일 때만 "괜찮아요" 안내를 띄워요. 띄웠으면 true.
    fun show(ctx: Context, test: Boolean): Boolean {
        if (!canNotify(ctx)) return false
        ensureChannel(ctx)
        val repo = Repo.get(ctx)
        val list = repo.notifyUrgent()
        val title: String; val text: String; val lines: List<String>
        if (list.isEmpty()) {
            if (!test) return false
            title = "알림이 잘 와요 🎉"; text = "지금은 확인할 물품이 없어요."; lines = emptyList()
        } else {
            val expired = list.count { it.days < 0 }; val soon = list.size - expired
            title = "유통기한 확인이 필요해요"
            text = listOfNotNull(if (expired > 0) "지남 ${expired}개" else null, if (soon > 0) "임박 ${soon}개" else null).joinToString(" · ")
            lines = Logic.alertLines(list, { repo.cat(it).label })
        }
        val b = Notification.Builder(ctx, CH).setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text).setContentIntent(openApp(ctx)).setAutoCancel(true)
        if (lines.isNotEmpty()) b.setStyle(Notification.InboxStyle().also { st -> lines.forEach { st.addLine(it) }; st.setSummaryText(text) })
        ctx.getSystemService(NotificationManager::class.java).notify(ID, b.build())
        return true
    }

    private fun alarmIntent(ctx: Context): PendingIntent =
        PendingIntent.getBroadcast(ctx, 7, Intent(ctx, AlarmReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    // 다음 알림 시각을 예약해요. 알림이 꺼져 있으면 예약을 지워요.
    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = alarmIntent(ctx)
        val repo = Repo.get(ctx)
        if (!repo.alertOn) { am.cancel(pi); return }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, Logic.nextAlertMillis(System.currentTimeMillis(), repo.alertHour, repo.alertMinute), pi)
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val pending = goAsync()
        val repo = Repo.get(c)
        val h = android.os.Handler(android.os.Looper.getMainLooper())
        var done = false
        val finish = {
            if (!done) {
                done = true
                try { if (repo.alertOn) Notifier.show(c, false) } finally { Notifier.schedule(c); pending.finish() }
            }
        }
        // 최신 물품을 서버에서 받아 온 뒤 알려요. 인터넷이 안 되면 마지막으로 받아 둔 목록으로 알려요.
        if (repo.alertOn && repo.connected) { repo.refresh { finish() }; h.postDelayed({ finish() }, 25000) } else finish()
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { Notifier.schedule(c) }
}
