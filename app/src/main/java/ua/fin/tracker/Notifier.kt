package ua.fin.tracker

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

object Notifier {
    private const val CHANNEL = "tx"

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Нові операції", NotificationManager.IMPORTANCE_DEFAULT))
    }

    fun show(ctx: Context, list: List<Tx>) {
        if (list.isEmpty()) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val pi = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        for (t in list) {
            val icon = if (t.amount < 0) "💸" else "💰"
            val cat = if (t.category.isEmpty()) "Обери категорію у застосунку" else "Категорія: " + Fmt.disp(t.category)
            val n = Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(icon + " " + Fmt.signed(t.amount) + " · " + t.descr)
                .setContentText(cat)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            nm.notify(t.n.toInt(), n)
        }
    }
}
