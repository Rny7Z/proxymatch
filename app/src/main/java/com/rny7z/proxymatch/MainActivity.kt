package com.rny7z.proxymatch

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var log: TextView
    private lateinit var ipInput: EditText
    private lateinit var resultBox: LinearLayout
    private var mode = "AUTO"
    private var bestIp = ""; private var bestPort = 0
    private var connected = false

    fun bg(c: String, r: Float = 24f) = android.graphics.drawable.GradientDrawable().apply {
        setColor(Color.parseColor(c)); cornerRadius = r
    }
    fun tv(s: String, size: Float, color: String = "#FFFFFF", bold: Boolean = false) =
        TextView(this).apply { text = s; textSize = size; setTextColor(Color.parseColor(color))
            if (bold) typeface = Typeface.DEFAULT_BOLD }
    fun btn(s: String, color: String = "#1E293B") = Button(this).apply {
        text = s; setTextColor(Color.WHITE); background = bg(color, 18f); textSize = 13f
        layoutParams = LinearLayout.LayoutParams(-1, 120).apply { topMargin = 16 }
    }
    fun card() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
        background = bg("#0F172A"); setPadding(36, 32, 36, 32)
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 28 } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 7)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#020617")); setPadding(36, 48, 36, 48) }
        root.addView(tv("TL PROXY", 30f, "#FFFFFF", true))
        root.addView(tv("NODE HUNTER • SOCKS5", 12f, "#38BDF8", true))
        status = tv("● STANDBY", 14f, "#FACC15", true).apply { setPadding(0, 24, 0, 0) }
        root.addView(status)

        val c = card()
        c.addView(tv("🎯 HUNTER NODE PRESISI", 18f, "#FFFFFF", true))
        c.addView(tv("Cari node dengan Geo + ASN + subnet paling mirip IP target.", 13f, "#94A3B8"))
        ipInput = EditText(this).apply { hint = "IP target, contoh 36.68.1.1"
            setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#64748B"))
            background = bg("#1E293B", 18f); setPadding(28, 28, 28, 28)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 24 } }
        c.addView(ipInput)
        val myIp = btn("◎  Gunakan IP Saya")
        myIp.setOnClickListener { Thread {
            try { val j = JSONObject(get("http://ip-api.com/json/?fields=query"))
                runOnUiThread { ipInput.setText(j.optString("query")) } }
            catch (e: Exception) { showLog("Gagal ambil IP: ${e.message}") }
        }.start() }
        c.addView(myIp)
        val modes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 16 } }
        for (m in listOf("AUTO", "SUBNET", "ASN")) {
            val mb = Button(this).apply { text = m; setTextColor(Color.WHITE); textSize = 12f
                background = bg(if (m == "AUTO") "#0369A1" else "#1E293B", 16f)
                layoutParams = LinearLayout.LayoutParams(0, 100, 1f).apply { rightMargin = 10 } }
            mb.setOnClickListener { mode = m; showLog("Mode: $m") }
            modes.addView(mb)
        }
        c.addView(modes)
        val hunt = btn("🔍  Cari Node Presisi", "#0284C7")
        hunt.setOnClickListener { hunt() }
        c.addView(hunt)
        root.addView(c)

        resultBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(resultBox)
        log = tv("Siap. Masukin IP target lalu cari node.", 13f, "#94A3B8").apply { setPadding(0, 28, 0, 0) }
        root.addView(log)
        setContentView(ScrollView(this).apply { addView(root)
            setBackgroundColor(Color.parseColor("#020617")) })
    }

    fun showLog(s: String) = runOnUiThread { log.text = s }
    fun get(u: String): String {
        val cn = URL(u).openConnection() as HttpURLConnection
        cn.connectTimeout = 10000; cn.readTimeout = 15000
        return cn.inputStream.bufferedReader().readText()
    }

    fun hunt() {
        val target = ipInput.text.toString().trim()
        if (target.isEmpty()) { showLog("Isi IP target dulu, atau pencet Gunakan IP Saya."); return }
        status.text = "● MENCARI NODE..."; resultBox.removeAllViews()
        Thread {
            try {
                showLog("Cek Geo + ASN IP target...")
                val t = JSONObject(get("http://ip-api.com/json/$target?fields=status,countryCode,as,query"))
                if (t.optString("status") != "success") throw Exception("IP target tidak valid")
                val tCountry = t.optString("countryCode")
                val tAsn = t.optString("as").substringBefore(" ")
                showLog("Target: $target • $tCountry • $tAsn\nAmbil daftar node...")
                val lines = get("https://raw.githubusercontent.com/TheSpeedX/PROXY-List/master/socks5.txt")
                    .lines().map { it.trim() }.filter { it.contains(":") }
                val first = target.substringBefore(".")
                val cand = (lines.filter { it.startsWith("$first.") } + lines).distinct().take(100)
                showLog("Cek ${cand.size} kandidat (negara/ASN/subnet)...")
                val body = JSONArray()
                for (x in cand) body.put(JSONObject().put("query", x.substringBefore(":"))
                    .put("fields", "status,countryCode,as,query"))
                val cn = URL("http://ip-api.com/batch").openConnection() as HttpURLConnection
                cn.requestMethod = "POST"; cn.doOutput = true
                cn.connectTimeout = 10000; cn.readTimeout = 20000
                OutputStreamWriter(cn.outputStream).use { it.write(body.toString()) }
                val arr = JSONArray(cn.inputStream.bufferedReader().readText())
                data class Node(val ip: String, val port: Int, val cc: String, val asn: String, val score: Int)
                val nodes = mutableListOf<Node>()
                val tParts = target.split(".")
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    if (o.optString("status") != "success") continue
                    val ip = o.optString("query")
                    val port = cand.firstOrNull { it.startsWith("$ip:") }
                        ?.substringAfter(":")?.toIntOrNull() ?: continue
                    val asn = o.optString("as").substringBefore(" ")
                    val p = ip.split(".")
                    var s = 0
                    if (o.optString("countryCode") == tCountry) s += 40
                    if (asn == tAsn) s += 40
                    if (p.size == 4 && tParts.size == 4) {
                        if (p[0] == tParts[0]) s += 5
                        if (p[1] == tParts[1]) s += 5
                        if (p[2] == tParts[2]) s += 10
                    }
                    if (mode == "ASN" && asn != tAsn) continue
                    if (mode == "SUBNET" && (p.size < 3 || p[2] != tParts.getOrElse(2) { "" })) continue
                    nodes.add(Node(ip, port, o.optString("countryCode"), asn, s))
                }
                nodes.sortByDescending { it.score }
                showLog("Tes node terbaik yang hidup...")
                var shown = 0
                for (n in nodes.take(25)) {
                    val t0 = System.currentTimeMillis()
                    val alive = try { Socket().use { it.connect(InetSocketAddress(n.ip, n.port), 1800) }; true }
                        catch (e: Exception) { false }
                    if (!alive) continue
                    val ping = System.currentTimeMillis() - t0
                    if (shown == 0) { bestIp = n.ip; bestPort = n.port }
                    runOnUiThread { addNode(n.ip, n.port, n.cc, n.asn, n.score, ping) }
                    if (++shown >= 5) break
                }
                runOnUiThread {
                    status.text = if (shown > 0) "● NODE KETEMU" else "● STANDBY"
                    log.text = if (shown > 0) "Ketemu $shown node hidup. Pencet CONNECT di node pilihan."
                        else "Tidak ada node hidup yang cocok. Coba mode AUTO / cari lagi."
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "● STANDBY"; log.text = "Gagal cari: ${e.message}" }
            }
        }.start()
    }

    fun addNode(ip: String, port: Int, cc: String, asn: String, score: Int, ping: Long) {
        val c = card()
        c.addView(tv("$ip:$port", 17f, "#FFFFFF", true))
        c.addView(tv("$cc • $asn • Skor $score • ${ping}ms", 13f, "#38BDF8"))
        val b = btn("▶  CONNECT", "#16A34A")
        b.setOnClickListener { bestIp = ip; bestPort = port; connect() }
        c.addView(b)
        resultBox.addView(c)
    }

    fun connect() {
        if (connected) {
            startService(Intent(this, ProxyVpnService::class.java).setAction("STOP"))
            connected = false; status.text = "● STANDBY"; showLog("Disconnect."); return
        }
        val prep = VpnService.prepare(this)
        if (prep != null) { startActivityForResult(prep, 1); return }
        startVpn()
    }

    fun startVpn() {
        try {
            val i = Intent(this, ProxyVpnService::class.java)
                .putExtra("ip", bestIp).putExtra("port", bestPort)
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
            connected = true; status.text = "● CONNECTED • $bestIp:$bestPort"
            showLog("Connect ke $bestIp:$bestPort. Cek IP lu di browser, harusnya berubah.")
        } catch (e: Exception) { showLog("Gagal connect: ${e.message}") }
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 1 && res == RESULT_OK) startVpn()
        else if (req == 1) showLog("Izin VPN ditolak, connect dibatalkan.")
    }
}
