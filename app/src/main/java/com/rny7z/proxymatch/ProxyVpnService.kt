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
import hev.sockstun.TProxyService
import java.io.File
import kotlin.concurrent.thread

class ProxyVpnService : VpnService() {
    private var tun: ParcelFileDescriptor? = null
    private var running = false

    private fun show(msg: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        }
    }

    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel("vpn", "ProxyMatch", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notif = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, "vpn")
        } else {
            Notification.Builder(this)
        }
            .setContentTitle("ProxyMatch")
            .setContentText("VPN aktif")
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .build()
        startForeground(1, notif)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") { stopVpn(); return START_NOT_STICKY }
        val ip = intent?.getStringExtra("ip") ?: return START_NOT_STICKY
        val port = intent.getIntExtra("port", 1080)
        goForeground()
        stopVpn()
        tun = Builder()
            .setSession("ProxyMatch $ip:$port")
            .setMtu(8500)
            .addAddress("198.18.0.1", 32)
            .addRoute("0.0.0.0", 0)
            .addDnsServer("8.8.8.8")
            .addDisallowedApplication(packageName)
            .establish()
        val fd = tun?.detachFd() ?: return START_NOT_STICKY
        val conf = File(filesDir, "hev.yml")
        conf.writeText(
            "tunnel:\n" +
            "  name: tun0\n" +
            "  mtu: 8500\n" +
            "  ipv4: 198.18.0.1\n" +
            "socks5:\n" +
            "  port: $port\n" +
            "  address: $ip\n" +
            "  udp: 'udp'\n" +
            "misc:\n" +
            "  connect-timeout: 8000\n" +
            "  log-level: debug\n" +
            "  log-file: ${filesDir.absolutePath}/hev.log\n"
        )
        running = true
        show("starting $ip:$port")
        thread {
            try {
                val ok = TProxyService.TProxyStartService(conf.absolutePath, fd)
                val log = try { File(filesDir, "hev.log").readText().takeLast(500) } catch (e: Throwable) { "no log" }
                show("start returned: $ok\n$log")
            } catch (e: Throwable) {
                show("ERROR: $e")
            }
        }
        return START_STICKY
    }

    private fun stopVpn() {
        if (running) {
            try { TProxyService.TProxyStopService() } catch (e: Throwable) {}
            running = false
        }
        try { tun?.close() } catch (e: Throwable) {}
        tun = null
    }

    override fun onRevoke() { stopVpn(); stopSelf() }
    override fun onDestroy() { stopVpn(); super.onDestroy() }
}
