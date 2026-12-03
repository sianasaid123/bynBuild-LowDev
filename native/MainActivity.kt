package com.netshare.netshare

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections

class MainActivity : FlutterActivity() {
    private var pending: MethodChannel.Result? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "netshare").setMethodCallHandler { call, result ->
            when (call.method) {
                "start" -> start(result)
                "stop" -> { stopAll(); result.success(true) }
                "status" -> result.success(status())
                "openTether" -> result.success(openTether())
                else -> result.notImplemented()
            }
        }
    }

    private fun missing(): List<String> {
        val l = ArrayList<String>()
        if (Build.VERSION.SDK_INT >= 33) {
            l.add(Manifest.permission.NEARBY_WIFI_DEVICES)
            l.add(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            l.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        return l.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
    }

    private fun start(result: MethodChannel.Result) {
        if (pending != null) { result.error("busy", "جارٍ طلب الصلاحيات", null); return }
        val m = missing()
        if (m.isNotEmpty()) {
            pending = result
            requestPermissions(m.toTypedArray(), 77)
            return
        }
        begin(result)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != 77) return
        val r = pending ?: return
        pending = null
        if (missing().any { it != Manifest.permission.POST_NOTIFICATIONS }) {
            r.error("perm", "الصلاحية مطلوبة لتشغيل نقطة الاتصال", null)
        } else {
            begin(r)
        }
    }

    private fun begin(result: MethodChannel.Result) {
        if (Hub.reservation != null) { startProxy(); result.success(status()); return }
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        try {
            wm.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
                override fun onStarted(reservation: WifiManager.LocalOnlyHotspotReservation) {
                    Hub.reservation = reservation
                    if (Build.VERSION.SDK_INT >= 30) {
                        val c = reservation.softApConfiguration
                        Hub.ssid = c.ssid ?: ""
                        Hub.password = c.passphrase ?: ""
                    } else {
                        @Suppress("DEPRECATION")
                        val c = reservation.wifiConfiguration
                        Hub.ssid = c?.SSID ?: ""
                        Hub.password = c?.preSharedKey ?: ""
                    }
                    startProxy()
                    result.success(status())
                }

                override fun onStopped() {
                    Hub.reservation = null
                    Hub.ssid = ""
                    Hub.password = ""
                    stopService(Intent(this@MainActivity, ProxyService::class.java))
                }

                override fun onFailed(reason: Int) {
                    val msg = when (reason) {
                        3 -> "أوقف نقطة الاتصال العادية أو وضع الطيران ثم أعد المحاولة"
                        4 -> "المشاركة غير مسموحة على هذا الجهاز"
                        1 -> "لا توجد قناة واي فاي متاحة الآن"
                        else -> "تعذر التشغيل. فعّل الموقع (GPS) ثم أعد المحاولة"
                    }
                    result.error("fail", msg, null)
                }
            }, Handler(Looper.getMainLooper()))
        } catch (e: Exception) {
            result.error("fail", e.message ?: "تعذر تشغيل نقطة الاتصال", null)
        }
    }

    private fun startProxy() {
        startForegroundService(Intent(this, ProxyService::class.java))
    }

    private fun stopAll() {
        try { Hub.reservation?.close() } catch (_: Exception) {}
        Hub.reservation = null
        Hub.ssid = ""
        Hub.password = ""
        stopService(Intent(this, ProxyService::class.java))
    }

    private fun openTether(): Boolean {
        return try {
            startActivity(Intent("android.settings.TETHER_SETTINGS"))
            true
        } catch (e: Exception) {
            try { startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)); true } catch (e2: Exception) { false }
        }
    }

    private fun ips(): List<String> {
        val out = ArrayList<String>()
        try {
            for (ni in Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp || ni.isLoopback) continue
                val n = ni.name.lowercase()
                if (n.startsWith("rmnet") || n.startsWith("ccmni") || n.startsWith("v4-") ||
                    n.startsWith("dummy") || n.startsWith("tun")) continue
                for (a in Collections.list(ni.inetAddresses)) {
                    if (a is Inet4Address && !a.isLoopbackAddress) {
                        val h = a.hostAddress
                        if (h != null) out.add(h)
                    }
                }
            }
        } catch (_: Exception) {}
        return out
    }

    private fun status(): Map<String, Any> = mapOf(
        "running" to (Hub.reservation != null),
        "proxy" to Hub.proxyRunning,
        "ssid" to Hub.ssid,
        "password" to Hub.password,
        "port" to Hub.PORT,
        "ips" to ips(),
        "bytes" to Hub.bytes.get(),
        "active" to Hub.active.get(),
        "error" to Hub.error
    )
}
