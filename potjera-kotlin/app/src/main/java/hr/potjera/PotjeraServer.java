package hr.potjera;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Mali HTTP + WebSocket poslužitelj (bez ikakvih biblioteka) za standalone Android aplikaciju:
 *   /          -> index.html
 *   /tv        -> tv.html
 *   /igrac     -> igrac.html
 *   /sw.js     -> sw.js
 *   /static/*  -> datoteke iz assets
 *   /ws        -> WebSocket (protokol isti kao u server.py)
 */
public class PotjeraServer {
    static final String WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";

    final PotjeraIgra.Resursi resursi;
    final PotjeraIgra igra;
    final int port;
    volatile boolean radi = true;
    ServerSocket ss;

    public PotjeraServer(PotjeraIgra.Resursi resursi, PotjeraIgra igra, int port) {
        this.resursi = resursi;
        this.igra = igra;
        this.port = port;
    }

    public int getPort() { return port; }

    // ---------------- LAN IP ----------------
    public static String lanIp() {
        try {
            DatagramSocket ds = new DatagramSocket();
            try {
                ds.connect(InetAddress.getByName("8.8.8.8"), 80);
                String ip = ds.getLocalAddress().getHostAddress();
                if (ip != null && !ip.startsWith("127.")) return ip;
            } finally { ds.close(); }
        } catch (Exception e) { }
        try {
            Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces();
            while (en != null && en.hasMoreElements()) {
                NetworkInterface ni = en.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                Enumeration<InetAddress> ad = ni.getInetAddresses();
                while (ad.hasMoreElements()) {
                    InetAddress ia = ad.nextElement();
                    if (ia instanceof Inet4Address && ia.isSiteLocalAddress()) return ia.getHostAddress();
                }
            }
        } catch (Exception e) { }
        return "127.0.0.1";
    }

    // ---------------- pokretanje ----------------
    public void start() throws IOException {
        ss = new ServerSocket();
        ss.setReuseAddress(true);
        ss.bind(new InetSocketAddress("0.0.0.0", port));
        Thread t = new Thread(new Runnable() {
            public void run() { acceptPetlja(); }
        }, "potjera-http");
        t.setDaemon(true);
        t.start();
    }

    public void stop() {
        radi = false;
        try { if (ss != null) ss.close(); } catch (Exception e) {}
    }

    void acceptPetlja() {
        while (radi) {
            try {
                final Socket s = ss.accept();
                Thread th = new Thread(new Runnable() {
                    public void run() { obradi(s); }
                }, "potjera-veza");
                th.setDaemon(true);
                th.start();
            } catch (IOException e) {
                if (!radi) break;
            } catch (Exception e) { }
        }
    }

    // ---------------- HTTP zahtjev ----------------
    void obradi(Socket s) {
        try {
            s.setTcpNoDelay(true);
            InputStream in = new BufferedInputStream(s.getInputStream(), 8192);
            OutputStream out = s.getOutputStream();
            String zaglavlje = procitajZaglavlje(in);
            if (zaglavlje == null) { s.close(); return; }
            String[] linije = zaglavlje.split("\r\n");
            String[] prva = linije[0].split(" ");
            String put = (prva.length > 1) ? prva[1] : "/";
            int q = put.indexOf('?');
            if (q >= 0) put = put.substring(0, q);
            Map<String, String> h = new HashMap<String, String>();
            for (int i = 1; i < linije.length; i++) {
                int d = linije[i].indexOf(':');
                if (d > 0) h.put(linije[i].substring(0, d).trim().toLowerCase(Locale.US),
                        linije[i].substring(d + 1).trim());
            }
            String upgrade = h.get("upgrade");
            if ("/ws".equals(put) && upgrade != null && upgrade.toLowerCase(Locale.US).contains("websocket")) {
                ws(s, in, out, h);
            } else {
                http(put, out);
                try { s.close(); } catch (Exception e) {}
            }
        } catch (Exception e) {
            try { s.close(); } catch (Exception x) {}
        }
    }

    static String procitajZaglavlje(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int stanje = 0;
        while (b.size() < 32768) {
            int c = in.read();
            if (c < 0) return null;
            b.write(c);
            if (c == '\r' && (stanje == 0 || stanje == 2)) stanje++;
            else if (c == '\n' && (stanje == 1 || stanje == 3)) stanje++;
            else stanje = 0;
            if (stanje == 4) break;
        }
        return new String(b.toByteArray(), "ISO-8859-1");
    }

    void http(String put, OutputStream out) throws IOException {
        if ("/debug/pitanje".equals(put)) {
            if (!Boolean.getBoolean("potjera.debug")) {
                pisaniOdgovor(out, 404, "Not Found", "text/plain; charset=utf-8", new byte[0]);
                return;
            }
            pisaniOdgovor(out, 200, "OK", "application/json; charset=utf-8", igra.debugPitanje().getBytes("UTF-8"));
            return;
        }
        String ime = null;
        if ("/".equals(put) || "/index.html".equals(put)) ime = "index.html";
        else if ("/tv".equals(put) || "/tv/".equals(put)) ime = "tv.html";
        else if ("/igrac".equals(put) || "/igrac/".equals(put)) ime = "igrac.html";
        else if ("/sw.js".equals(put)) ime = "sw.js";
        else if (put.startsWith("/static/")) ime = put.substring("/static/".length());
        if (ime != null && (ime.indexOf("..") >= 0 || ime.startsWith("/") || ime.indexOf('\\') >= 0)) ime = null;

        if (ime != null) {
            try {
                byte[] pod = resursi.citaj(ime);
                if (pod != null) {
                    pisaniOdgovor(out, 200, "OK", tipSadrzaja(ime), pod);
                    return;
                }
            } catch (Exception e) { /* nema datoteke */ }
        }
        if ("/qr.png".equals(put) || "/favicon.ico".equals(put)) {
            pisaniOdgovor(out, 404, "Not Found", "text/plain; charset=utf-8", new byte[0]);
            return;
        }
        pisaniOdgovor(out, 404, "Not Found", "text/plain; charset=utf-8", "Nema te stranice.".getBytes("UTF-8"));
    }

    static String tipSadrzaja(String ime) {
        String l = ime.toLowerCase(Locale.US);
        if (l.endsWith(".html")) return "text/html; charset=utf-8";
        if (l.endsWith(".js")) return "application/javascript; charset=utf-8";
        if (l.endsWith(".json")) return "application/json; charset=utf-8";
        if (l.endsWith(".webmanifest")) return "application/manifest+json; charset=utf-8";
        if (l.endsWith(".png")) return "image/png";
        if (l.endsWith(".css")) return "text/css; charset=utf-8";
        return "application/octet-stream";
    }

    static void pisaniOdgovor(OutputStream out, int kod, String opis, String tip, byte[] pod) throws IOException {
        StringBuilder b = new StringBuilder();
        b.append("HTTP/1.1 ").append(kod).append(' ').append(opis).append("\r\n");
        b.append("Content-Type: ").append(tip).append("\r\n");
        b.append("Content-Length: ").append(pod.length).append("\r\n");
        b.append("Cache-Control: no-store\r\n");
        b.append("Connection: close\r\n\r\n");
        synchronized (out) {
            out.write(b.toString().getBytes("ISO-8859-1"));
            out.write(pod);
            out.flush();
        }
    }

    // ---------------- WebSocket ----------------
    void ws(Socket s, InputStream in, OutputStream out, Map<String, String> h) throws Exception {
        String kljuc = h.get("sec-websocket-key");
        if (kljuc == null) { s.close(); return; }
        String accept = base64(sha1((kljuc + WS_GUID).getBytes("ISO-8859-1")));
        String odg = "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: "
                + accept + "\r\n\r\n";
        synchronized (out) { out.write(odg.getBytes("ISO-8859-1")); out.flush(); }

        final PotjeraIgra.Veza v = new PotjeraIgra.Veza();
        final Socket sock = s;
        final OutputStream izlaz = out;

        Thread pisac = new Thread(new Runnable() {
            public void run() {
                try {
                    while (v.otvorena) {
                        String por = v.red.poll(1, TimeUnit.SECONDS);
                        if (por == null) continue;
                        synchronized (izlaz) { posaljiOkvir(izlaz, por); }
                    }
                } catch (Exception e) { }
            }
        }, "potjera-pisac");
        pisac.setDaemon(true);
        pisac.start();

        try {
            while (true) {
                String por = procitajOkvir(in, out);
                if (por == null) break;
                if (por.length() == 0) continue;
                igra.obradi(v, por);
            }
        } catch (Exception e) {
            // veza prekinuta
        } finally {
            v.otvorena = false;
            pisac.interrupt();
            igra.odspoji(v);
            try { sock.close(); } catch (Exception e) {}
        }
    }

    static byte[] sha1(byte[] pod) throws Exception {
        java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-1");
        return md.digest(pod);
    }

    /** Base64 (bez java.util.Base64 — radi i na Androidu 5.0). */
    static String base64(byte[] pod) {
        final String t = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        StringBuilder b = new StringBuilder();
        int i = 0;
        while (i < pod.length) {
            int b0 = pod[i++] & 0xFF;
            boolean ima1 = i < pod.length;
            int b1 = ima1 ? (pod[i++] & 0xFF) : 0;
            boolean ima2 = i < pod.length;
            int b2 = ima2 ? (pod[i++] & 0xFF) : 0;
            b.append(t.charAt(b0 >> 2));
            b.append(t.charAt(((b0 & 3) << 4) | (b1 >> 4)));
            b.append(ima1 ? t.charAt(((b1 & 15) << 2) | (b2 >> 6)) : '=');
            b.append(ima2 ? t.charAt(b2 & 63) : '=');
        }
        return b.toString();
    }

    static void posaljiOkvir(OutputStream out, String tekst) throws IOException {
        byte[] p = tekst.getBytes("UTF-8");
        ByteArrayOutputStream b = new ByteArrayOutputStream(p.length + 10);
        b.write(0x81);
        if (p.length < 126) b.write(p.length);
        else if (p.length < 65536) {
            b.write(126);
            b.write((p.length >> 8) & 0xFF);
            b.write(p.length & 0xFF);
        } else {
            b.write(127);
            long n = p.length;
            for (int i = 7; i >= 0; i--) b.write((int) ((n >> (8 * i)) & 0xFF));
        }
        b.write(p, 0, p.length);
        out.write(b.toByteArray());
        out.flush();
    }

    static void posaljiPong(OutputStream out, byte[] pod) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(0x8A);
        b.write(pod.length & 0x7F);
        b.write(pod, 0, pod.length);
        synchronized (out) { out.write(b.toByteArray()); out.flush(); }
    }

    static void citajPotpuno(InputStream in, byte[] buf) throws IOException {
        int n = 0;
        while (n < buf.length) {
            int r = in.read(buf, n, buf.length - n);
            if (r < 0) throw new IOException("kraj veze");
            n += r;
        }
    }

    /** Pročita jednu (tekstualnu) WebSocket poruku; null = close/EOF. */
    static String procitajOkvir(InputStream in, OutputStream out) throws IOException {
        StringBuilder cijela = new StringBuilder();
        while (true) {
            int b0 = in.read();
            if (b0 < 0) return null;
            int b1 = in.read();
            if (b1 < 0) return null;
            boolean fin = (b0 & 0x80) != 0;
            int op = b0 & 0x0F;
            boolean mask = (b1 & 0x80) != 0;
            long len = b1 & 0x7F;
            if (len == 126) {
                int hi = in.read(), lo = in.read();
                if (lo < 0) return null;
                len = ((hi & 0xFF) << 8) | (lo & 0xFF);
            } else if (len == 127) {
                len = 0;
                for (int i = 0; i < 8; i++) {
                    int x = in.read();
                    if (x < 0) return null;
                    len = (len << 8) | (x & 0xFF);
                }
            }
            if (len > 4_000_000L) return null;
            byte[] maska = new byte[4];
            if (mask) citajPotpuno(in, maska);
            byte[] pod = new byte[(int) len];
            if (len > 0) citajPotpuno(in, pod);
            if (mask) for (int i = 0; i < pod.length; i++) pod[i] ^= maska[i & 3];

            if (op == 0x8) return null;                 // close
            if (op == 0x9) { posaljiPong(out, pod); continue; }   // ping -> pong
            if (op == 0xA) continue;                    // pong
            if (op == 0x1 || op == 0x0) {
                cijela.append(new String(pod, "UTF-8"));
                if (fin) return cijela.toString();
                continue;
            }
            // ostalo ignoriraj
        }
    }
}
