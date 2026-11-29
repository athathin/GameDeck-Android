package com.athathin.gamedeck.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.athathin.gamedeck.MainActivity
import com.athathin.gamedeck.R

/**
 * GameDeck's notices, the phone's version of the PC's corner notices: "Game on!", the break reminder, the weekly recap and
 * a controller's low battery. Each kind has its own Android channel, so the phone's settings can quiet one and keep the others.
 */
object Notices {
    enum class Kind(val channel: String, val title: String, val description: String, val importance: Int) {
        GameOn("game_on", "Game on!", "When a game is started from GameDeck", NotificationManager.IMPORTANCE_DEFAULT),
        Break("break", "Break reminders", "A friendly reminder that you have been playing for quite a while", NotificationManager.IMPORTANCE_HIGH),
        Recap("recap", "Weekly recap", "Once a week, the week before", NotificationManager.IMPORTANCE_DEFAULT),
        Battery("battery", "Controller battery", "When a controller's battery runs low", NotificationManager.IMPORTANCE_HIGH),
    }

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        for (kind in Kind.entries) {
            manager.createNotificationChannel(NotificationChannel(kind.channel, kind.title, kind.importance).apply {
                description = kind.description
            })
        }
    }

    /** True when Android lets GameDeck show notices (Android 13 and later ask the user once). */
    fun allowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /**
     * Shows a notice (replacing the one with the same [id]). [timeoutMs] closes it on its own, like the PC's corner notices.
     * Nothing happens when notices aren't allowed.
     */
    fun show(context: Context, kind: Kind, id: Int, title: String, text: String, timeoutMs: Long? = null) {
        if (!allowed(context)) return

        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notice = NotificationCompat.Builder(context, kind.channel)
            .setSmallIcon(R.drawable.ic_notice)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .apply { if (timeoutMs != null) setTimeoutAfter(timeoutMs) }
            .build()

        try {
            NotificationManagerCompat.from(context).notify(id, notice)
        } catch (e: SecurityException) {
            // (the permission was taken back meanwhile)
        }
    }

    const val ID_GAME_ON = 1
    const val ID_BREAK = 2
    const val ID_RECAP = 3
    const val ID_BATTERY = 4
}
