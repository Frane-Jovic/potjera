package hr.potjera.compose

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import hr.potjera.PotjeraIgra
import hr.potjera.PotjeraServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException

// ============================================================
//  TTS most za WebView (window.PotjeraTTS) — isti kao u Java aplikaciji
// ============================================================
class TtsMost(private val tts: Tts) {
    @JavascriptInterface
    fun dostupno(): Boolean = true

    @JavascriptInterface
    fun govori(tekst: String?) { tts.izgovori(tekst) }

    @JavascriptInterface
    fun zaustavi() { tts.zaustavi() }
}

/** WebView kao Compose komponenta (JS, DOM storage, TTS most, fokus za daljinski). */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebViewEkran(
    url: String,
    tts: Tts?,
    modifier: Modifier = Modifier,
    webRef: (WebView?) -> Unit = {}
) {
    AndroidView(
        modifier = modifier,
        factory = { c ->
            WebView(c).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.databaseEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                settings.setSupportZoom(false)
                settings.builtInZoomControls = false
                settings.allowFileAccess = false
                setBackgroundColor(android.graphics.Color.rgb(16, 21, 34))
                webViewClient = WebViewClient()
                webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(cm: ConsoleMessage): Boolean {
                        Log.d("Potjera", "JS: ${cm.message()} (${cm.lineNumber()})")
                        return true
                    }
                }
                if (tts != null) addJavascriptInterface(TtsMost(tts), "PotjeraTTS")
                isFocusable = true
                isFocusableInTouchMode = true
                requestFocus()
                loadUrl(url)
                webRef(this)
            }
        },
        update = { },
        onRelease = { wv ->
            webRef(null)
            try { wv.loadUrl("about:blank"); wv.destroy() } catch (_: Exception) { }
        }
    )
}

// ============================================================
//  EKIPNI NAČIN — ovaj uređaj je TV ekran + poslužitelj igre (bez računala)
// ============================================================
data class HostInfo(val url: String, val kod: String, val greska: Boolean)

class HostServer(private val context: Context) {
    @Volatile var server: PotjeraServer? = null
    @Volatile var igra: PotjeraIgra? = null
    @Volatile var port: Int = 0
    @Volatile var urlIgrac: String = ""
    @Volatile private var otkrivanjeSoket: DatagramSocket? = null
    private val glavni = Handler(Looper.getMainLooper())

    fun kod(): String = igra?.kod ?: ""

    fun pokreni(onSpremno: (Int, String) -> Unit, onGreska: (String) -> Unit) {
        Thread({
            try {
                val assets = context.assets
                val res = PotjeraIgra.Resursi { ime -> assets.open(ime).use { it.readBytes() } }
                val pitanja = PotjeraIgra.ucitajPitanja(res)
                if (pitanja.size < 10) throw Exception("Baza pitanja je prazna ili oštećena.")
                val ip = PotjeraServer.lanIp()
                var srv: PotjeraServer? = null
                var g: PotjeraIgra? = null
                var p = 0
                for (kand in 8080..8089) {
                    val url = "http://$ip:$kand/igrac"
                    val kandidat = PotjeraIgra(pitanja, url)
                    val kandidatSrv = PotjeraServer(res, kandidat, kand)
                    try {
                        kandidatSrv.start()
                        srv = kandidatSrv; g = kandidat; p = kand; urlIgrac = url
                        break
                    } catch (e: IOException) {
                        kandidatSrv.stop()
                    }
                }
                if (srv == null) throw Exception("Nijedan port 8080–8089 nije slobodan.")
                server = srv; igra = g; port = p
                pokreniOtkrivanje(p)
                glavni.post { onSpremno(p, urlIgrac) }
            } catch (e: Exception) {
                glavni.post { onGreska(e.message ?: "Greška") }
            }
        }, "potjera-server").start()
    }

    /** UDP odgovarač: mobiteli u aplikaciji („Pridruži se igri") šalju POTJERA_PRONADI na port 8095. */
    private fun pokreniOtkrivanje(port: Int) {
        Thread({
            var s: DatagramSocket? = null
            try {
                s = DatagramSocket(null)
                s.reuseAddress = true
                s.bind(InetSocketAddress("0.0.0.0", UDP_PORT))
                otkrivanjeSoket = s
                val buf = ByteArray(256)
                while (!s.isClosed) {
                    val p = DatagramPacket(buf, buf.size)
                    try { s.receive(p) } catch (e: IOException) { break }
                    val tekst = String(p.data, 0, p.length, Charsets.UTF_8).trim()
                    if (!tekst.startsWith(POKLIC)) continue
                    val kod = igra?.kod ?: ""
                    val odg = "POTJERA|$port|$kod".toByteArray(Charsets.UTF_8)
                    try { s.send(DatagramPacket(odg, odg.size, p.address, p.port)) } catch (_: Exception) { }
                }
            } catch (e: Exception) {
                Log.d("Potjera", "Otkrivanje (UDP $UDP_PORT): $e")
            }
        }, "potjera-otkrivanje").start()
    }

    fun zaustavi() {
        try { otkrivanjeSoket?.close() } catch (_: Exception) { }
        otkrivanjeSoket = null
        try { server?.stop() } catch (_: Exception) { }
        server = null; igra = null
    }

    companion object {
        const val POKLIC = "POTJERA_PRONADI"
        const val UDP_PORT = 8095
    }
}

@Composable
fun HostEkran(tts: Tts, onNazad: () -> Unit) {
    val ctx = LocalContext.current
    val akt = ctx as? Activity
    val server = remember { HostServer(ctx.applicationContext) }
    var ucitajUrl by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf(HostInfo("", "", false)) }
    var dijalog by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        try { akt?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE } catch (_: Exception) { }
        server.pokreni(
            onSpremno = { port, url ->
                info = HostInfo(url, server.kod(), false)
                ucitajUrl = "http://127.0.0.1:$port/tv"
            },
            onGreska = {
                info = HostInfo("", "", true)
                dijalog = true
            }
        )
        onDispose {
            server.zaustavi()
            try { akt?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED } catch (_: Exception) { }
        }
    }

    BackHandler { dijalog = true }

    Box(Modifier.fillMaxSize().background(Pozadina), contentAlignment = Alignment.Center) {
        val u = ucitajUrl
        if (u == null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("📺", fontSize = 46.sp)
                Text("Pokretanje ekipne igre…", color = Zlato, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("Pokrećem poslužitelj unutar uređaja, samo trenutak.", color = Prigusen, fontSize = 15.sp)
            }
        } else {
            key(u) { WebViewEkran(url = u, tts = tts, modifier = Modifier.fillMaxSize()) }
        }
    }

    if (dijalog) {
        AlertDialog(
            onDismissRequest = { dijalog = false },
            containerColor = Panel,
            titleContentColor = Zlato,
            textContentColor = Tekst,
            title = { Text("Potjera", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    if (info.greska) Text("Došlo je do greške.\n", color = CrvenaT)
                    Text("Ova aplikacija SAMA vodi igru — računalo nije potrebno.\n", color = Tekst)
                    if (info.url.isNotEmpty() && !info.url.contains("127.0.0.1")) {
                        Text("Mobiteli se spajaju na adresu:\n${info.url}\n", color = Tekst)
                    } else if (!info.greska) {
                        Text("Uređaj nije spojen na Wi-Fi mrežu. Spoji ga na istu Wi-Fi mrežu kao mobiteli pa pokreni ponovno.\n", color = Tekst)
                    }
                    if (info.kod.isNotEmpty()) Text("Kod sobe: ${info.kod}\n", color = Tekst)
                    Text("Adresa je prikazana i na TV ekranu (lobi).", color = Prigusen, fontSize = 13.sp)
                }
            },
            confirmButton = { TextButton(onClick = { dijalog = false }) { Text("Zatvori", color = Zlato) } },
            dismissButton = { TextButton(onClick = { dijalog = false; onNazad() }) { Text("Izlaz", color = Zlato) } }
        )
    }
}


// ============================================================
//  PRIDRUŽI SE IGRI (mobitel kao igrač) — Wi-Fi pretraga + ručni unos (http/https link)
// ============================================================
data class Soba(val host: String, val port: Int, val kod: String)

data class Adresa(val shema: String, val host: String, val port: Int, val kod: String)

/** Parsira adresu: "192.168.1.74", "192.168.1.74:8080", "https://potjera.onrender.com/igrac?kod=FGAK". */
fun razdvojiAdresu(unos: String): Adresa? {
    var s = unos.trim()
    if (s.isEmpty()) return null
    var kod = ""
    val q = s.indexOf('?')
    if (q >= 0) {
        val upit = s.substring(q + 1)
        s = s.substring(0, q)
        for (par in upit.split("&")) {
            val e = par.indexOf('=')
            if (e > 0 && par.substring(0, e).equals("kod", true)) kod = par.substring(e + 1).trim().uppercase()
        }
    }
    var shema = ""
    if (s.startsWith("http://", true)) { shema = "http"; s = s.substring(7) }
    else if (s.startsWith("https://", true)) { shema = "https"; s = s.substring(8) }
    val kosa = s.indexOf('/')
    if (kosa >= 0) s = s.substring(0, kosa)
    var host = s
    var portStr = ""
    val dv = s.lastIndexOf(':')
    if (dv > 0) { host = s.substring(0, dv); portStr = s.substring(dv + 1) }
    if (host.isEmpty()) return null
    val port = portStr.toIntOrNull() ?: when (shema) { "https" -> 443; else -> 8080 }
    if (shema.isEmpty() && port == 443) shema = "https"
    val konačna = shema.ifEmpty { "http" }
    return Adresa(konačna, host, port, if (kod.length == 4) kod else "")
}

fun urlIgraca(a: Adresa): String {
    val portDeo = if ((a.shema == "http" && a.port == 80) || (a.shema == "https" && a.port == 443)) "" else ":${a.port}"
    return "${a.shema}://${a.host}$portDeo/igrac" + if (a.kod.length == 4) "?kod=${a.kod}" else ""
}

private suspend fun traziSobe(): List<Soba> = withContext(Dispatchers.IO) {
    val sobe = ArrayList<Soba>()
    var soket: DatagramSocket? = null
    try {
        soket = DatagramSocket()
        soket.broadcast = true
        soket.soTimeout = 600
        val poklic = HostServer.POKLIC.toByteArray(Charsets.UTF_8)
        val odredista = ArrayList<InetAddress>()
        try { odredista.add(InetAddress.getByName("255.255.255.255")) } catch (_: Exception) { }
        try {
            val nis = java.net.NetworkInterface.getNetworkInterfaces()
            while (nis.hasMoreElements()) {
                val ni = nis.nextElement()
                if (!ni.isUp || ni.isLoopback) continue
                for (ia in ni.interfaceAddresses) {
                    val bc = ia.broadcast ?: continue
                    if (!odredista.contains(bc)) odredista.add(bc)
                }
            }
        } catch (_: Exception) { }
        val kraj = System.currentTimeMillis() + 2300
        var zadnjiPoziv = 0L
        while (System.currentTimeMillis() < kraj) {
            if (System.currentTimeMillis() - zadnjiPoziv > 500) {
                zadnjiPoziv = System.currentTimeMillis()
                for (a in odredista) try {
                    soket.send(DatagramPacket(poklic, poklic.size, a, HostServer.UDP_PORT))
                } catch (_: Exception) { }
            }
            val buf = ByteArray(512)
            val p = DatagramPacket(buf, buf.size)
            try { soket.receive(p) } catch (e: SocketTimeoutException) { continue }
            val odg = String(p.data, 0, p.length, Charsets.UTF_8).trim()
            if (!odg.startsWith("POTJERA|")) continue
            val d = odg.split("|")
            val port = d.getOrNull(1)?.trim()?.toIntOrNull() ?: 8080
            val kod = d.getOrNull(2)?.trim()?.uppercase() ?: ""
            val s = Soba(p.address?.hostAddress ?: "", port, kod)
            if (sobe.none { it.host == s.host && it.port == s.port }) sobe.add(s)
        }
    } catch (_: Exception) {
    } finally {
        try { soket?.close() } catch (_: Exception) { }
    }
    sobe
}

@Composable
fun JoinEkran(tts: Tts, onNazad: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("potjera_join", Context.MODE_PRIVATE) }
    var adresa by remember { mutableStateOf(prefs.getString("adresa", "") ?: "") }
    var kod by remember { mutableStateOf(prefs.getString("kod", "") ?: "") }
    var sobe by remember { mutableStateOf<List<Soba>>(emptyList()) }
    var trazim by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("🔎 Tražim igre na Wi-Fi mreži…") }
    var webUrl by remember { mutableStateOf<String?>(null) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var osvjezi by remember { mutableStateOf(0) }

    LaunchedEffect(osvjezi) {
        trazim = true
        status = "🔎 Tražim igre na Wi-Fi mreži…"
        sobe = try { traziSobe() } catch (_: Exception) { emptyList() }
        trazim = false
        status = if (sobe.isEmpty()) "Nema nađenih igara — upiši adresu s TV ekrana" else "✅ Nađeno igara: ${sobe.size}"
    }

    val wu = webUrl
    if (wu != null) {
        BackHandler {
            val wv = webView
            if (wv != null && wv.canGoBack()) wv.goBack() else webUrl = null
        }
        key(wu) {
            WebViewEkran(
                url = wu, tts = null,
                modifier = Modifier.fillMaxSize().background(Pozadina),
                webRef = { webView = it }
            )
        }
        return
    }

    BackHandler { onNazad() }

    val pridruzi: () -> Unit = {
        val a = razdvojiAdresu(adresa)
        if (a == null) {
            status = "⚠️ Upiši adresu s TV ekrana (npr. 192.168.1.74) ili odaberi nađenu igru."
        } else {
            val k = if (kod.trim().length == 4) kod.trim().uppercase() else a.kod
            prefs.edit().putString("adresa", adresa.trim()).putString("kod", k).apply()
            webUrl = urlIgraca(a.copy(kod = k))
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Pozadina)
            .verticalScroll(rememberScrollState()).padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Gumb("←", { onNazad() }, paddingV = 6.dp, paddingH = 12.dp, velicina = 22.sp, pozadina = Pozadina, okvir = Pozadina, bojaTeksta = Zlato)
            Spacer(Modifier.padding(horizontal = 4.dp))
            Text("🙋 Pridruži se igri", color = Zlato, fontWeight = FontWeight.Bold, fontSize = 25.sp)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Mobitel kao igrač u ekipnoj igri — igru vodi TV ekran, računalo ili server na internetu.",
            color = Prigusen, fontSize = 14.sp, lineHeight = 18.sp
        )
        Spacer(Modifier.height(12.dp))

        // Nađene igre na Wi-Fi mreži
        Column(
            Modifier.fillMaxWidth().background(Panel, androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(status, color = Tekst, fontWeight = FontWeight.Bold, fontSize = 15.5.sp, modifier = Modifier.weight(1f))
                Gumb("🔄 Osvježi", { osvjezi++ }, paddingV = 6.dp, paddingH = 10.dp, velicina = 14.sp,
                    pozadina = Panel, okvir = Panel, bojaTeksta = Zlato, omogucen = !trazim)
            }
            for (s in sobe) {
                Spacer(Modifier.height(8.dp))
                Gumb(
                    "📺 ${s.host}:${s.port}" + (if (s.kod.length == 4) "  ·  kod ${s.kod}" else "  ·  Pridruži se"),
                    { webUrl = "http://${s.host}:${s.port}/igrac" + if (s.kod.length == 4) "?kod=${s.kod}" else "" },
                    modifier = Modifier.fillMaxWidth(),
                    pozadina = Odabrano, okvir = Zlato, bojaTeksta = Tekst,
                    velicina = 16.sp, paddingV = 13.dp, paddingH = 14.dp, poravnanje = Alignment.CenterStart
                )
            }
        }
        Spacer(Modifier.height(14.dp))

        Text("ili upiši adresu s TV ekrana / link servera:", color = Prigusen, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Spacer(Modifier.height(6.dp))
        val bojePolja = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Zlato, unfocusedBorderColor = Okvir,
            focusedTextColor = Tekst, unfocusedTextColor = Tekst,
            cursorColor = Zlato,
            focusedContainerColor = Color(0xFF0C111B), unfocusedContainerColor = Color(0xFF0C111B),
            focusedPlaceholderColor = Color(0xFF7A879C), unfocusedPlaceholderColor = Color(0xFF7A879C),
            focusedLabelColor = Prigusen, unfocusedLabelColor = Prigusen
        )
        OutlinedTextField(
            value = adresa, onValueChange = { adresa = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("npr. 192.168.1.74  ili  https://potjera.onrender.com") },
            singleLine = true,
            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            colors = bojePolja,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next, autoCorrectEnabled = false)
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = kod, onValueChange = { kod = it.uppercase().filter { c -> c.isLetter() }.take(4) },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Kod sobe (4 slova, npr. FGAK) — može i prazno") },
            singleLine = true,
            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            colors = bojePolja,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done, autoCorrectEnabled = false
            )
        )
        Spacer(Modifier.height(12.dp))
        Gumb(
            "▶ PRIDRUŽI SE", pridruzi,
            modifier = Modifier.fillMaxWidth(),
            pozadina = Zlato, okvir = Zlato, bojaTeksta = Tamno,
            velicina = 19.sp, paddingV = 15.dp
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "Kod sobe i adresa pišu na TV ekranu (lobi). Za igru preko interneta upiši/lijepi cijeli link servera (npr. https://…onrender.com/igrac?kod=FGAK).",
            color = Prigusen, fontSize = 12.sp, textAlign = TextAlign.Center, lineHeight = 16.sp, modifier = Modifier.fillMaxWidth()
        )
    }
}

// ============================================================
//  TV EKRAN S INTERNETA — TV prikazuje igru hostanu na serveru (Render / VPS)
// ============================================================
fun normalizujServer(unos: String): String? {
    var s = unos.trim()
    if (s.isEmpty()) return null
    if (!s.startsWith("http://", true) && !s.startsWith("https://", true)) {
        s = if (Regex("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d{1,5})?.*").containsMatchIn(s)) "http://$s" else "https://$s"
    }
    s = s.substringBefore('?')
    val i = s.indexOf("/igrac")
    if (i >= 0) s = s.substring(0, i)
    if (s.endsWith("/tv")) s = s.dropLast(3)
    s = s.trimEnd('/')
    return if (s.length > 8) s else null
}

@Composable
fun RemoteTvEkran(tts: Tts, tv: Boolean, onNazad: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("potjera_tv_server", Context.MODE_PRIVATE) }
    var unos by remember { mutableStateOf(prefs.getString("server", "") ?: "") }
    var webUrl by remember { mutableStateOf<String?>(null) }
    var greska by remember { mutableStateOf("") }
    val f = if (tv) 1.35f else 1f

    val wu = webUrl
    if (wu != null) {
        BackHandler { webUrl = null }
        key(wu) { WebViewEkran(url = wu, tts = tts, modifier = Modifier.fillMaxSize().background(Pozadina)) }
        return
    }
    BackHandler { onNazad() }

    Column(
        modifier = Modifier.fillMaxSize().background(Pozadina)
            .verticalScroll(rememberScrollState()).padding((16 * f).dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Gumb("←", { onNazad() }, paddingV = 6.dp, paddingH = 12.dp, velicina = 22.sp, pozadina = Pozadina, okvir = Pozadina, bojaTeksta = Zlato)
            Spacer(Modifier.padding(horizontal = 4.dp))
            Text("🌐 TV ekran s interneta", color = Zlato, fontWeight = FontWeight.Bold, fontSize = (24 * f).sp)
        }
        Spacer(Modifier.height((6 * f).dp))
        Text(
            "Aplikacija se spaja na igru koja radi na serveru (npr. Render ili VPS). Upiši adresu servera — ovaj uređaj postaje TV ekran s pitanjima, QR kodom i glasom. Računalo ne treba!",
            color = Prigusen, fontSize = (14 * f).sp, lineHeight = (18 * f).sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height((14 * f).dp))

        val bojePolja = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Zlato, unfocusedBorderColor = Okvir,
            focusedTextColor = Tekst, unfocusedTextColor = Tekst,
            cursorColor = Zlato,
            focusedContainerColor = Color(0xFF0C111B), unfocusedContainerColor = Color(0xFF0C111B),
            focusedPlaceholderColor = Color(0xFF7A879C), unfocusedPlaceholderColor = Color(0xFF7A879C)
        )
        OutlinedTextField(
            value = unos, onValueChange = { unos = it; greska = "" },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("npr. https://potjera.onrender.com") },
            singleLine = true,
            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            colors = bojePolja,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false)
        )
        Spacer(Modifier.height((10 * f).dp))
        Gumb(
            "▶ OTVORI TV EKRAN",
            {
                val u = normalizujServer(unos)
                if (u == null) greska = "⚠️ Upiši adresu servera (npr. https://potjera.onrender.com)"
                else {
                    prefs.edit().putString("server", u).apply()
                    webUrl = "$u/tv"
                }
            },
            modifier = Modifier.fillMaxWidth(),
            pozadina = Zlato, okvir = Zlato, bojaTeksta = Tamno,
            velicina = (19 * f).sp, paddingV = (15 * f).dp
        )
        if (greska.isNotEmpty()) {
            Spacer(Modifier.height((8 * f).dp))
            Text(greska, color = CrvenaT, fontWeight = FontWeight.Bold, fontSize = (14 * f).sp, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height((14 * f).dp))
        Text(
            "Server se postavlja jednom: Render (New → Blueprint → render.yaml) ili VPS + Docker. Nakon toga računalo ne treba — TV i svi mobiteli se spajaju preko interneta.",
            color = Prigusen, fontSize = (12.5f * f).sp, textAlign = TextAlign.Center, lineHeight = (16 * f).sp, modifier = Modifier.fillMaxWidth()
        )
    }
}
