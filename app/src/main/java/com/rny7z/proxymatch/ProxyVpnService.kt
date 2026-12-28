package com.rny7z.proxymatch

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.widget.Toast
import hev.sockstun.TProxyService
import java.io.File

class ProxyVpnService : VpnService() {
    private var tun: ParcelFileDescriptor? = null
    @Volatile private var running = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") { stopVpn(); return START_NOT_STICKY }
        val ip = intent?.getStringExtra("ip")?.trim().orEmpty()
        val port = intent?.getIntExtra("port", 1080) ?: 1080
        if (ip.isEmpty() || port !in 1..65535) {
            Toast.makeText(this, "IP/port proxy kosong", Toast.LENGTH_LONG).show()
            stopSelf(); return START_NOT_STICKY
        }
        try {
            goForeground()
            val fd = Builder().setSession("TL PROXY").setMtu(8500)
                .addAddress("198.18.0.1", 32).addRoute("0.0.0.0", 0)
                .addDnsServer("8.8.8.8")
                .addDisallowedApplication(packageName)
                .establish()
            if (fd == null) {
                Toast.makeText(this, "Izin VPN ditolak", Toast.LENGTH_LONG).show()
                stopSelf(); return START_NOT_STICKY
            }
            tun = fd
            val cfg = File(filesDir, "hev.yml")
            cfg.writeText("""
                tunnel:
                  name: tun0
                  mtu: 8500
                  multi-queue: false
                  ipv4: 198.18.0.1
                  ipv6: 'fc00::1'
                  icmp: 'off'
                socks5:
                  port: $port
                  address: $ip
                  udp: 'udp'
                misc:
                  task-stack-size: 24576
                  tcp-buffer-size: 65536
                  connect-timeout: 10000
                  log-file: stderr
                  log-level: warn
            """.trimIndent())
            running = true
            Thread {
                try { TProxyService.TProxyStartService(cfg.absolutePath, fd.fd) }
                catch (e: Throwable) {
                    android.os.Handler(mainLooper).post {
                        Toast.makeText(this, "Gagal connect: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }.start()
        } catch (e: Throwable) {
            Toast.makeText(this, "Gagal start VPN: ${e.message}", Toast.LENGTH_LONG).show()
            stopVpn()
        }
        return START_NOT_STICKY
    }

    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("vpn", "TL PROXY", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "vpn")
            .setContentTitle("TL PROXY").setContentText("VPN aktif")
            .setSmallIcon(android.R.drawable.stat_sys_upload_done).build()
        if (Build.VERSION.SDK_INT >= 34)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
    }

    private fun stopVpn() {
        if (running) { try { TProxyService.TProxyStopService() } catch (_: Throwable) {} }
        running = false
        try { tun?.close() } catch (_: Throwable) {}
        tun = null
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
    }

    override fun onRevoke() { stopVpn(); super.onRevoke() }
    override fun onDestroy() { stopVpn(); super.onDestroy() }
}
