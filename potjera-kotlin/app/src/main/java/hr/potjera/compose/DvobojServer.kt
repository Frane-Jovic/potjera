package hr.potjera.compose

import android.content.res.AssetManager
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.Locale

/**
 * Mali HTTP poslužitelj (bez biblioteka) za TV domaćina dvoboja.
 *  - /                      -> dvoboj.html (mobilna stranica za igrače)
 *  - /api/pridruzi?ime=...  -> pridruži igrača (samo u lobbyju, najviše 4)
 *  - /api/stanje?token=...  -> trenutno stanje igre za tog igrača (JSON)
 *  - /api/odgovor?token=..&i=0..2 -> odgovor igrača koji je na redu
 *  - /api/pocni?token=...   -> početak igre (bilo koji pridruženi igrač kad ih je ≥ 2)
 */
class DvobojServer(
    private val stanje: DvobojStanje,
    private val assets: AssetManager,
    private val port: Int
) {
    @Volatile private var radi = false
    private var ss: ServerSocket? = null

    fun start(): Boolean {
        return try {
            val s = ServerSocket()
            s.reuseAddress = true
            s.bind(InetSocketAddress("0.0.0.0", port))
            ss = s
            radi = true
            Thread({ acceptPetlja(s) }, "potjera-dvoboj-http").apply { isDaemon = true }.start()
            true
        } catch (_: Exception) {
            try { ss?.close() } catch (_: Exception) { }
            ss = null
            false
        }
    }

    fun stop() {
        radi = false
        try { ss?.close() } catch (_: Exception) { }
        ss = null
    }

    private fun acceptPetlja(s: ServerSocket) {
        while (radi) {
            try {
                val c = s.accept()
                Thread({ obradi(c) }, "potjera-dvoboj-veza").apply { isDaemon = true }.start()
            } catch (_: IOException) {
                if (!radi) break
            } catch (_: Exception) {
            }
        }
    }

    private fun obradi(s: Socket) {
        try {
            s.tcpNoDelay = true
            s.soTimeout = 8000
            val inp = BufferedInputStream(s.getInputStream(), 8192)
            val out = s.getOutputStream()
            val zaglavlje = procitajZaglavlje(inp) ?: return
            val prvaLinija = zaglavlje.lineSequence().firstOrNull()?.trim() ?: return
            val dijelovi = prvaLinija.split(" ")
            val put = dijelovi.getOrNull(1) ?: "/"
            val q = put.indexOf('?')
            val staza = if (q >= 0) put.substring(0, q) else put
            val parametri = if (q >= 0) parsirajParametre(put.substring(q + 1)) else emptyMap()

            when (staza) {
                "/", "/dvoboj", "/dvoboj.html", "/index.html" -> {
                    val pod = try {
                        assets.open("dvoboj.html").use { it.readBytes() }
                    } catch (_: Exception) { null }
                    if (pod != null) {
                        pisaniOdgovor(out, 200, "OK", "text/html; charset=utf-8", pod)
                    } else {
                        pisaniOdgovor(out, 500, "Internal Server Error", "text/plain; charset=utf-8",
                            "Nema dvoboj.html u aplikaciji.".toByteArray(Charsets.UTF_8))
                    }
                }
                "/api/pridruzi" -> json(out, stanje.naGlavnom<String?> { stanje.pridruziJson(parametri["ime"]) })
                "/api/stanje" -> json(out, stanje.naGlavnom<String?> { stanje.stanjeJson(parametri["token"]) })
                "/api/odgovor" -> json(out, stanje.naGlavnom<String?> {
                    stanje.odgovorJson(parametri["token"], parametri["i"]?.trim()?.toIntOrNull() ?: -1)
                })
                "/api/pocni" -> json(out, stanje.naGlavnom<String?> { stanje.pocniJson(parametri["token"]) })
                "/favicon.ico" -> pisaniOdgovor(out, 204, "No Content", "text/plain; charset=utf-8", ByteArray(0))
                else -> pisaniOdgovor(out, 404, "Not Found", "text/plain; charset=utf-8",
                    "Nema te stranice.".toByteArray(Charsets.UTF_8))
            }
        } catch (_: Exception) {
        } finally {
            try { s.close() } catch (_: Exception) { }
        }
    }

    private fun json(out: OutputStream, tekst: String?) {
        val pod = (tekst ?: "{\"ok\":false,\"greska\":\"Poslužitelj nije spreman\"}").toByteArray(Charsets.UTF_8)
        pisaniOdgovor(out, 200, "OK", "application/json; charset=utf-8", pod)
    }

    private fun parsirajParametre(qs: String): Map<String, String> {
        val m = HashMap<String, String>()
        for (dio in qs.split('&')) {
            if (dio.isEmpty()) continue
            val e = dio.indexOf('=')
            val k = if (e >= 0) dio.substring(0, e) else dio
            val v = if (e >= 0) dio.substring(e + 1) else ""
            try {
                m[URLDecoder.decode(k, "UTF-8")] = URLDecoder.decode(v, "UTF-8")
            } catch (_: Exception) {
                m[k] = v
            }
        }
        return m
    }

    private fun procitajZaglavlje(inp: InputStream): String? {
        val b = ByteArrayOutputStream()
        var stanje = 0
        while (b.size() < 32768) {
            val c = inp.read()
            if (c < 0) return null
            b.write(c)
            if (c == '\r'.code && (stanje == 0 || stanje == 2)) stanje++
            else if (c == '\n'.code && (stanje == 1 || stanje == 3)) stanje++
            else stanje = 0
            if (stanje == 4) break
        }
        return String(b.toByteArray(), Charsets.ISO_8859_1)
    }

    private fun pisaniOdgovor(out: OutputStream, kod: Int, opis: String, tip: String, pod: ByteArray) {
        val zag = StringBuilder()
        zag.append("HTTP/1.1 ").append(kod).append(' ').append(opis).append("\r\n")
        zag.append("Content-Type: ").append(tip).append("\r\n")
        zag.append("Content-Length: ").append(pod.size).append("\r\n")
        zag.append("Cache-Control: no-store\r\n")
        zag.append("Connection: close\r\n\r\n")
        try {
            out.write(zag.toString().toByteArray(Charsets.ISO_8859_1))
            out.write(pod)
            out.flush()
        } catch (_: Exception) {
        }
    }
}
