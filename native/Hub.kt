package com.netshare.netshare

import android.net.wifi.WifiManager
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

object Hub {
    const val PORT = 8080
    @Volatile var reservation: WifiManager.LocalOnlyHotspotReservation? = null
    @Volatile var ssid: String = ""
    @Volatile var password: String = ""
    @Volatile var proxyRunning: Boolean = false
    @Volatile var error: String = ""
    val bytes = AtomicLong(0)
    val active = AtomicInteger(0)
}
