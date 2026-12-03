package com.netshare.netshare

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

class ProxyService : Service() {
    private var proxy: ProxyServer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") {
            closeHotspot()
            stopSelf()
            return START_NOT_STICKY
        }
        startFg()
        if (proxy == null) {
            try {
                val p = ProxyServer(Hub.PORT)
                p.start()
                proxy = p
                Hub.proxyRunning = true
                Hub.error = ""
            } catch (e: Exception) {
                Hub.error = "تعذر تشغيل الوسيط: " + (e.message ?: "")
                closeHotspot()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun closeHotspot() {
        try { Hub.reservation?.close() } catch (_: Exception) {}
        Hub.reservation = null
        Hub.ssid = ""
        Hub.password = ""
    }

    private fun startFg() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("ns", "مشاركة النت", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            this, 0, packageManager.getLaunchIntentForPackage(packageName), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 1, Intent(this, ProxyService::class.java).setAction("STOP"), PendingIntent.FLAG_IMMUTABLE)
        @Suppress("DEPRECATION")
        val n = Notification.Builder(this, "ns")
            .setContentTitle("مشاركة النت تعمل")
            .setContentText("المنفذ " + Hub.PORT)
            .setSmallIcon(android.R.drawable.ic_menu_share)
            .setContentIntent(open)
            .addAction(android.R.drawable.ic_delete, "إيقاف", stop)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(1, n)
        }
    }

    override fun onDestroy() {
        proxy?.stop()
        proxy = null
        Hub.proxyRunning = false
        closeHotspot()
        super.onDestroy()
    }
}
