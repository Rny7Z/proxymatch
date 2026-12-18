package com.rny7z.proxymatch

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.VpnService
import android.os.Bundle
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : Activity() {
    lateinit var input: EditText
    lateinit var output: TextView
    lateinit var btn: Button
    var bestIp = ""
    var bestPort = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 64, 48, 48)
            setBackgroundColor(Color.parseColor("#0F172A"))
        }
        layout.addView(TextView(this).apply {
            text = "ProxyMatch"; textSize = 30f; setTextColor(Color.WHITE)
        })
        layout.addView(TextView(this).apply {
            text = "Tempel IP, cari SOCKS5 pengganti yang ASN + kotanya sama"
            setTextColor(Color.parseColor("#94A3B8")); setPadding(0, 8, 0, 32)
        })
        input = EditText(this).apply {
            hint = "Contoh: 114.120.1.1"
            setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
        }
        layout.addView(input)
        btn = Button(this).apply { text = "CEK & CARI PENGGANTI" }
        layout.addView(btn)
        val btnConnect = Button(this).apply { text = "CONNECT KE HASIL TERBAIK" }
        layout.addView(btnConnect)
        val btnDisc = Button(this).apply { text = "DISCONNECT" }
        layout.addView(btnDisc)
        output = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 14f; setPadding(0, 32, 0, 0)
            setTextIsSelectable(true)
        }
        val scroll = ScrollView(this); scroll.addView(output)
        layout.addView(scroll)
        setContentView(layout)

        btn.setOnClickListener {
            val ip = input.text.toString().trim()
                .substringBefore(":").substringAfter("@")
            if (ip.isEmpty()) { toast("Isi IP dulu"); return@setOnClickListener }
            btn.isEnabled = false
            output.text = "Ngecek IP $ip ..."
            thread { cari(ip) }
        }
        btnConnect.setOnClickListener {
            if (bestIp.isEmpty()) { toast("Cari pengganti dulu"); return@setOnClickListener }
            val prep = VpnService.prepare(this)
            if (prep != null) startActivityForResult(prep, 1) else startVpn()
        }
        btnDisc.setOnClickListener {
            startService(Intent(this, ProxyVpnService::class.java).setAction("STOP"))
            toast("Disconnect")
        }
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 1 && res == RESULT_OK) startVpn()
        else if (req == 1) toast("Izin VPN ditolak")
    }

    fun startVpn() {
        startService(Intent(this, ProxyVpnService::class.java)
            .putExtra("ip", bestIp).putExtra("port", bestPort))
        output.text = "CONNECT ke $bestIp:$bestPort\n" +
            "Kalo ikon kunci muncul di status bar, VPN jalan.\n" +
            "Tes buka browser, cek IP lu berubah apa enggak."
    }

    fun toast(s: String) = runOnUiThread {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    }

    fun fetch(url: String): String =
        URL(url).openConnection().apply {
            connectTimeout = 15000; readTimeout = 20000
            setRequestProperty("User-Agent", "ProxyMatch/1.0")
        }.getInputStream().bufferedReader().readText()

    fun cari(ip: String) {
        try {
            val info = JSONObject(fetch("https://ipapi.co/$ip/json/"))
            if (info.has("error")) throw Exception("IP gak valid / gak ketemu")
            val city = info.optString("city")
            val country = info.optString("country_code")
            val org = info.optString("org")
            val asn = info.optString("asn").replace("AS", "", true).trim()
                .ifEmpty { Regex("AS(\\d+)").find(org)?.groupValues?.get(1) ?: "" }
            val isp = org.replace(Regex("^AS\\d+\\s*"), "")
            runOnUiThread {
                output.text = "IP: $ip\nKota: $city, $country\nASN: AS$asn\nISP: $isp\n\nNyari pengganti..."
            }
            val raw = fetch("https://cdn.jsdelivr.net/gh/proxyscrape/free-proxy-list@main/proxies/all/data.json")
            val arr: JSONArray = if (raw.trimStart().startsWith("[")) JSONArray(raw)
                else JSONObject(raw).let {
                    it.optJSONArray("proxies") ?: it.optJSONArray("data") ?: JSONArray()
                }
            data class P(val tier: Int, val lat: Int, val ip: String, val port: Int, val text: String)
            val hasil = mutableListOf<P>()
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                if (!p.optString("protocol").contains("socks5", true)) continue
                val pAsn = p.optString("asn").replace("AS", "", true).trim()
                val pCity = p.optString("city")
                val pCountry = p.optString("country_code")
                val sameAsn = asn.isNotEmpty() && pAsn == asn
                val sameCity = city.isNotEmpty() && pCity.equals(city, true)
                val tier = when {
                    sameAsn && sameCity -> 1
                    sameAsn -> 2
                    sameCity -> 3
                    pCountry.equals(country, true) -> 4
                    else -> 0
                }
                if (tier == 0) continue
                val lat = p.optInt("latency_ms", 99999)
                val label = when (tier) {
                    1 -> "SEMPURNA: ASN + kota sama"
                    2 -> "ISP sama, beda kota"
                    3 -> "Kota sama, beda ISP"
                    else -> "Negara sama"
                }
                hasil.add(P(tier, lat, p.optString("ip"), p.optInt("port"),
                    "[$label]\n${p.optString("ip")}:${p.optInt("port")}\n" +
                    "$pCity, $pCountry | AS$pAsn ${p.optString("isp")} | ${lat}ms"))
            }
            hasil.sortWith(compareBy({ it.tier }, { it.lat }))
            if (hasil.isNotEmpty()) { bestIp = hasil[0].ip; bestPort = hasil[0].port }
            runOnUiThread {
                output.text = "IP: $ip\nKota: $city, $country\nASN: AS$asn\nISP: $isp\n" +
                    "\n=== PENGGANTI (${hasil.size} ketemu) ===\n\n" +
                    if (hasil.isEmpty()) "Gak ada yang cocok."
                    else hasil.take(20).joinToString("\n\n") { it.text }
                btn.isEnabled = true
            }
        } catch (e: Exception) {
            runOnUiThread {
                output.text = "Error: ${e.message}"
                btn.isEnabled = true
            }
        }
    }
}
