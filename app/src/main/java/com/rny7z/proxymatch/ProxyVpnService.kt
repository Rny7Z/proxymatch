package com.rny7z.proxymatch

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.ParcelFileDescriptor
import android.widget.Toast
import hev.sockstun.TProxyService

class ProxyVpnService : VpnService() {
    private var tun: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") { stopVpn(); return START_NOT_STICKY }
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("vpn", "TL PROXY", NotificationManager.IMPORTANCE_LOW))
            val n = Notification.Builder(this, "vpn")
                .setContentTitle("TL PROXY TEST 2").setContentText("Cek native")
                .setSmallIcon(android.R.drawable.stat_sys_upload_done).build()
            if (Build.VERSION.SDK_INT >= 34)
                startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(1, n)
            tun = Builder().setSession("TL PROXY").setMtu(1500)
                .addAddress("10.0.0.2", 32).addRoute("0.0.0.0", 0)
                .addDnsServer("8.8.8.8")
                .addDisallowedApplication(packageName)
                .establish()
            Toast.makeText(this, "TEST 2: manggil native...", Toast.LENGTH_LONG).show()
            Thread {
                try {
                    val r = TProxyService.TProxyIsRunning()
                    Handler(mainLooper).post {
                        Toast.makeText(this, "TEST 2 OK: native hidup, running=$r", Toast.LENGTH_LONG).show()
                    }
                } catch (e: Throwable) {
                    Handler(mainLooper).post {
                        Toast.makeText(this, "TEST 2 ERROR: ${e.javaClass.simpleName} ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }.start()
        } catch (e: Throwable) {
            Toast.makeText(this, "TEST 2 GAGAL: ${e.javaClass.simpleName} ${e.message}", Toast.LENGTH_LONG).show()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun stopVpn() {
        try { tun?.close() } catch (_: Throwable) {}
        tun = null
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
    }
    override fun onRevoke() { stopVpn(); super.onRevoke() }
    override fun onDestroy() { stopVpn(); super.onDestroy() }
}
