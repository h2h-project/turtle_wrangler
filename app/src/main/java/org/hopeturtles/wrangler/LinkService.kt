package org.hopeturtles.wrangler

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Keeps Wrangler in the foreground while a turtle link is wanted, so
 * Android doesn't throttle or end the Bluetooth link, or the background
 * reconnect that waits for the turtle's beacon, once the screen is off or
 * the app is behind another one. It holds nothing itself: the link lives
 * in [WranglerViewModel], which starts this on connect and stops it on
 * disconnect. The notification names the turtle and opens the app.
 */
class LinkService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val name = intent?.getStringExtra(EXTRA_NAME) ?: "a turtle"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Turtle link", NotificationManager.IMPORTANCE_LOW)
            .apply { description = "Shown while Wrangler keeps a turtle's Bluetooth link open." })
        val open = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Linked to $name")
            .setContentText("Wrangler keeps the Bluetooth link open and reconnects if it drops.")
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .build()
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } catch (e: Exception) {
            // Android refused (e.g. started from the background): the link
            // still works, it just isn't protected while the app is hidden.
            Log.w(TAG, "foreground refused: $e")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val TAG = "LinkService"
        private const val CHANNEL = "turtle_link"
        private const val NOTIFICATION_ID = 1
        private const val EXTRA_NAME = "name"

        fun start(ctx: Context, turtleName: String) {
            try {
                ContextCompat.startForegroundService(ctx,
                    Intent(ctx, LinkService::class.java).putExtra(EXTRA_NAME, turtleName))
            } catch (e: Exception) {
                Log.w(TAG, "couldn't start: $e")
            }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, LinkService::class.java))
        }
    }
}
