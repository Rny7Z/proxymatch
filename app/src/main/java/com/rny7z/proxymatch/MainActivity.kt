package com.proxymatch.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

data class Node(val ip: String, val port: Int, var ping: Long = -1)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { ProxyMatchApp() } }
    }
}

@Composable
fun ProxyMatchApp() {
    var status by remember { mutableStateOf("Idle. Tap Start Hunt.") }
    var results by remember { mutableStateOf(listOf<Node>()) }
    var hunting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("ProxyMatch", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("SOCKS5 hunter • handshake verified", fontSize = 13.sp)
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                if (!hunting) scope.launch {
                    hunting = true
                    results = hunt { status = it }
                    hunting = false
                }
            },
            enabled = !hunting,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (hunting) "Hunting..." else "Start Hunt") }
        Spacer(Modifier.height(12.dp))
        Text(status, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(results) { n ->
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("${n.ip}:${n.port}", fontWeight = FontWeight.Bold)
                            Text("SOCKS5 • ${n.ping} ms", fontSize = 12.sp)
                        }
                        TextButton(onClick = {
                            clipboard.setText(AnnotatedString("${n.ip}:${n.port}"))
                        }) { Text("Copy") }
                    }
                }
            }
        }
    }
}

suspend fun hunt(onStatus: (String) -> Unit): List<Node> = withContext(Dispatchers.IO) {
    try {
        onStatus("Fetching proxy list...")
        val raw = URL("https://raw.githubusercontent.com/TheSpeedX/PROXY-List/master/socks5.txt")
            .readText()
        val nodes = raw.lines().mapNotNull { line ->
            val p = line.trim().split(":")
            if (p.size == 2) p[1].toIntOrNull()?.let { Node(p[0], it) } else null
        }.shuffled().sortedByDescending { it.port == 1080 }.take(60)

        onStatus("Handshake check ${nodes.size} candidates...")
        val alive = nodes.map { n ->
            async {
                val start = System.currentTimeMillis()
                val ok = try {
                    Socket().use { s ->
                        s.connect(InetSocketAddress(n.ip, n.port), 1800)
                        s.soTimeout = 1800
                        s.getOutputStream().write(byteArrayOf(5, 1, 0))
                        val r = ByteArray(2)
                        var got = 0
                        while (got < 2) {
                            val x = s.getInputStream().read(r, got, 2 - got)
                            if (x < 0) break
                            got += x
                        }
                        got == 2 && r[0].toInt() == 5 && r[1].toInt() == 0
                    }
                } catch (e: Exception) { false }
                if (ok) n.apply { ping = System.currentTimeMillis() - start } else null
            }
        }.awaitAll().filterNotNull().sortedBy { it.ping }

        onStatus("Done. ${alive.size} real SOCKS5 found.")
        alive
    } catch (e: Exception) {
        onStatus("Error: ${e.message}")
        emptyList()
    }
}
