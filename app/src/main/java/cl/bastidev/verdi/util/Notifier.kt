package cl.bastidev.verdi.util

import android.Manifest
import android.annotation.SuppressLint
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
import cl.bastidev.verdi.R
import cl.bastidev.verdi.SplashActivity

object Notifier {
    private const val CHANNEL = "verdi_alertas"

    const val ID_RIEGO = 1
    const val ID_DESCONEXION = 2

    fun createChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL,
            "Alertas de riego",
            NotificationManager.IMPORTANCE_HIGH
        ).apply { description = "Avisos de riego y de conexión con el ESP32" }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    @SuppressLint("MissingPermission")
    fun show(context: Context, id: Int, title: String, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return

        val intent = PendingIntent.getActivity(
            context, 0, Intent(context, SplashActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_drop)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(intent)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }
}
