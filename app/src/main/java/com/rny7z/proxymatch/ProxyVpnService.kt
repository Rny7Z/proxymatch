package com.rny7z.proxymatch

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.widget.Toast
import hev.htproxy.TProxyService
import java.io.File

class ProxyVpnService : VpnService() {
    private var tun: ParcelFileDescriptor? = null
    private var worker: Thread? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") {
            stopAll()
            return START_NOT_STICKY
        }
        val ip = intent?.getStringExtra("ip") ?: return START_NOT_STICKY
        val port = intent.getIntExtra("port", 1080)
        startForeground(1, notif("Connected $ip:$port"))
        Thread { startTunnel(ip, port) }.start()
        return START_NOT_STICKY
    }

    private fun startTunnel(ip: String, port: Int) {
        try {
            val config = """
                tunnel:
                  mtu: 8500
                  ipv4: 198.18.0.1
                socks5:
                  port: $port
                  address: $ip
                  udp: 'udp'
                mapdns:
                  address: 198.18.0.2
                  port: 53
                  network: 240.0.0.0
                  netmask: 240.0.0.0
                  cache-size: 10000
                misc:
                  task-stack-size: 20480
                  tcp-buffer-size: 65536
                  connect-timeout: 10000
                  tcp-read-write-timeout: 300000
                  udp-read-write-timeout: 60000
                  log-level: warn
            """.trimIndent()
            val f = File(filesDir, "hev.yml")
            f.writeText(config)

            val builder = Builder()
                .setSession("TL Proxy")
                .setMtu(8500)
                .addAddress("198.18.0.1", 32)
                .addRoute("0.0.0.0", 0)
                .addDnsServer("198.18.0.2")
                .addDisallowedApplication(packageName)
            tun = builder.establish() ?: throw Exception("TUN gagal dibuat")
            toast("Engine jalan: $ip:$port")
            worker = Thread {
                try {
                    TProxyService.TProxyStartService(f.absolutePath, tun!!.fd)
                } catch (e: Throwable) {
                    toast("Engine berhenti: ${e.message}")
                }
            }
            worker!!.start()
        } catch (e: Throwable) {
            toast("Gagal: ${e.message}")
            stopAll()
        }
    }

    private fun stopAll() {
        try { TProxyService.TProxyStopService() } catch (e: Throwable) {}
        try { tun?.close() } catch (e: Throwable) {}
        tun = null
        stopForeground(true)
        stopSelf()
    }

    override fun onDestroy() {
        stopAll()
        super.onDestroy()
    }

    private fun toast(msg: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        }
    }

    private fun notif(text: String): Notification {
        val id = "vpn"
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(id, "VPN", NotificationManager.IMPORTANCE_LOW)
            )
            return Notification.Builder(this, id)
                .setContentTitle("TL Proxy")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_lock_lock)
                .build()
        }
        return Notification.Builder(this)
            .setContentTitle("TL Proxy")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .build()
    }
}
