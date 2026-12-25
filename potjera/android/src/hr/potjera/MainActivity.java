package hr.potjera;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.media.AudioAttributes;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.ServerSocket;
import java.util.List;
import java.util.Locale;

/**
 * POTJERA — standalone Android aplikacija.
 * Unutar same aplikacije radi cijeli poslužitelj igre (HTTP + WebSocket) i WebView koji prikazuje
 * TV ekran (http://127.0.0.1:PORT/tv). Mobiteli se spajaju na http://<IP-uređaja>:PORT/igrac.
 */
public class MainActivity extends Activity {
    static final String TAG = "Potjera";
    static final int PORT_OD = 8080;
    static final int PORT_DO = 8089;

    WebView webView;
    volatile PotjeraServer server;
    volatile PotjeraIgra igra;
    volatile String urlIgrac = "";
    WifiManager.WifiLock wifiLock;
    boolean ucitava = false;
    volatile java.net.DatagramSocket otkrivanjeSoket;
    volatile boolean otkrivanjeRadi = false;

    // Čitanje pitanja naglas pravim Androidovim glasom (TextToSpeech) preko JS mosta "PotjeraTTS"
    volatile TextToSpeech tts = null;
    volatile boolean ttsSpreman = false;
    String ttsCekanje = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        sakrijSustav();

        webView = new WebView(this);
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        s.setAllowFileAccess(false);
        webView.setBackgroundColor(Color.rgb(16, 21, 34));
        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(ConsoleMessage cm) {
                Log.d(TAG, "JS: " + cm.message() + " (" + cm.lineNumber() + ")");
                return true;
            }
        });
        webView.setLongClickable(false);
        webView.setHapticFeedbackEnabled(false);
        try { webView.addJavascriptInterface(new TtsMost(), "PotjeraTTS"); } catch (Exception e) { Log.d(TAG, "JS most: " + e); }
        setContentView(webView);
        // TV / daljinski: WebView mora imati fokus da bi primao tipke s daljinskog
        webView.setFocusable(true);
        webView.setFocusableInTouchMode(true);
        webView.requestFocus();

        pokreniTts();
        ukljuciWifiLock();
        prikaziPoruku("Pokretanje igre…", "Pokrećem poslužitelj unutar uređaja, samo trenutak.");
        pokreni();
    }

    // ---------------- TTS (čitanje pitanja ljudskim glasom) ----------------
    void pokreniTts() {
        try {
            tts = new TextToSpeech(getApplicationContext(), new TextToSpeech.OnInitListener() {
                public void onInit(int status) {
                    if (status != TextToSpeech.SUCCESS) { Log.d(TAG, "TTS init nije uspio: " + status); return; }
                    int rez = TextToSpeech.LANG_NOT_SUPPORTED;
                    try {
                        rez = tts.setLanguage(new Locale("hr", "HR"));
                        if (rez == TextToSpeech.LANG_MISSING_DATA || rez == TextToSpeech.LANG_NOT_SUPPORTED) {
                            rez = tts.setLanguage(Locale.getDefault());
                        }
                        if (rez == TextToSpeech.LANG_MISSING_DATA || rez == TextToSpeech.LANG_NOT_SUPPORTED) {
                            rez = tts.setLanguage(Locale.ENGLISH);
                        }
                        tts.setSpeechRate(0.97f);
                        try {
                            tts.setAudioAttributes(new AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_MEDIA)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                    .build());
                        } catch (Exception e) { }
                    } catch (Exception e) { Log.d(TAG, "TTS jezik: " + e); }
                    ttsSpreman = (rez != TextToSpeech.LANG_MISSING_DATA && rez != TextToSpeech.LANG_NOT_SUPPORTED);
                    Log.d(TAG, "TTS spreman: " + ttsSpreman + " (rez=" + rez + ")");
                    final String cek = ttsCekanje;
                    ttsCekanje = null;
                    if (cek != null) izgovori(cek);
                }
            });
        } catch (Exception e) { Log.d(TAG, "TTS: " + e); }
    }

    void izgovori(final String tekst) {
        runOnUiThread(new Runnable() {
            public void run() {
                TextToSpeech t = tts;
                if (t == null || tekst == null || tekst.trim().length() == 0) return;
                if (!ttsSpreman) { ttsCekanje = tekst; return; }
                try { t.speak(tekst, TextToSpeech.QUEUE_FLUSH, null, "potjera"); }
                catch (Exception e) { Log.d(TAG, "TTS speak: " + e); }
            }
        });
    }

    void zaustaviTts() {
        ttsCekanje = null;
        runOnUiThread(new Runnable() {
            public void run() {
                TextToSpeech t = tts;
                if (t != null) { try { t.stop(); } catch (Exception e) { } }
            }
        });
    }

    /** JS most: window.PotjeraTTS.govori(tekst) / .zaustavi() / .dostupno() */
    public class TtsMost {
        @JavascriptInterface
        public boolean dostupno() { return true; }

        @JavascriptInterface
        public void govori(String tekst) { izgovori(tekst); }

        @JavascriptInterface
        public void zaustavi() { zaustaviTts(); }
    }

    void sakrijSustav() {
        try {
            View d = getWindow().getDecorView();
            d.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        } catch (Exception e) { }
    }

    @Override
    public void onWindowFocusChanged(boolean imaFokus) {
        super.onWindowFocusChanged(imaFokus);
        if (imaFokus) sakrijSustav();
    }

    void ukljuciWifiLock() {
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            if (wm != null) {
                wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "potjera");
                wifiLock.setReferenceCounted(false);
                wifiLock.acquire();
            }
        } catch (Exception e) { Log.d(TAG, "wifiLock: " + e); }
    }

    void prikaziPoruku(String naslov, String tekst) {
        String html = "<!DOCTYPE html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<style>html,body{margin:0;height:100%;background:#101522;color:#f2f4f8;"
                + "font-family:Arial,Helvetica,sans-serif;display:flex;align-items:center;justify-content:center;text-align:center}"
                + "h1{color:#f2c14e;font-size:44px;margin:0 0 18px;letter-spacing:3px}p{font-size:24px;margin:0;opacity:.85}"
                + "</style></head><body><div><h1>" + naslov + "</h1><p>" + tekst + "</p></div></body></html>";
        webView.loadDataWithBaseURL(null, html, "text/html", "utf-8", null);
    }

    PotjeraIgra.Resursi resursiIzAsseta() {
        final android.content.res.AssetManager am = getAssets();
        return new PotjeraIgra.Resursi() {
            public byte[] citaj(String ime) throws Exception {
                InputStream in = am.open(ime);
                try {
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                    return bo.toByteArray();
                } finally { try { in.close(); } catch (Exception e) { } }
            }
        };
    }

    static int slobodanPort() {
        for (int p = PORT_OD; p <= PORT_DO; p++) {
            ServerSocket ss = null;
            try {
                ss = new ServerSocket();
                ss.setReuseAddress(true);
                ss.bind(new java.net.InetSocketAddress("0.0.0.0", p));
                return p;
            } catch (IOException e) {
                // zauzet, probaj sljedeći
            } finally {
                if (ss != null) try { ss.close(); } catch (Exception e) { }
            }
        }
        return -1;
    }

    void pokreni() {
        if (ucitava) return;
        ucitava = true;
        Thread t = new Thread(new Runnable() {
            public void run() {
                try {
                    final PotjeraIgra.Resursi res = resursiIzAsseta();
                    final List<PotjeraIgra.Pitanje> pitanja = PotjeraIgra.ucitajPitanja(res);
                    if (pitanja.size() < 10) throw new Exception("Baza pitanja je prazna ili oštećena.");
                    final String ip = PotjeraServer.lanIp();
                    int port = -1;
                    PotjeraIgra g = null;
                    PotjeraServer srv = null;
                    for (int p = PORT_OD; p <= PORT_DO && srv == null; p++) {
                        String url = "http://" + ip + ":" + p + "/igrac";
                        PotjeraIgra kandidat = new PotjeraIgra(pitanja, url);
                        PotjeraServer kandidatSrv = new PotjeraServer(res, kandidat, p);
                        try {
                            kandidatSrv.start();
                            g = kandidat;
                            srv = kandidatSrv;
                            port = p;
                            urlIgrac = url;
                        } catch (IOException e) {
                            kandidatSrv.stop();
                        }
                    }
                    if (srv == null) throw new Exception("Nijedan port 8080–8089 nije slobodan.");
                    server = srv;
                    igra = g;
                    final int fport = port;
                    pokreniOtkrivanje(fport);
                    Log.d(TAG, "Poslužitelj radi na portu " + fport + ", pitanja: " + pitanja.size());
                    runOnUiThread(new Runnable() {
                        public void run() {
                            ucitava = false;
                            if (!"127.0.0.1".equals(ip)) {
                                // samo info u logu; adresa se prikazuje u lobiju TV ekrana
                                Log.d(TAG, "URL za mobitele: " + urlIgrac);
                            }
                            webView.loadUrl("http://127.0.0.1:" + fport + "/tv");
                        }
                    });
                } catch (final Exception e) {
                    Log.e(TAG, "Greška pri pokretanju", e);
                    runOnUiThread(new Runnable() {
                        public void run() {
                            ucitava = false;
                            prikaziPoruku("Greška", "Poslužitelj se nije mogao pokrenuti: " + e.getMessage());
                            prikaziInfo(true);
                        }
                    });
                }
            }
        }, "potjera-start");
        t.setDaemon(true);
        t.start();
    }

    /** UDP odgovarač: mobiteli u aplikaciji („Pridruži se igri") šalju POTJERA_PRONADI na port 8095 i dobiju port + kod sobe. */
    void pokreniOtkrivanje(final int port) {
        if (otkrivanjeRadi) return;
        otkrivanjeRadi = true;
        Thread t = new Thread(new Runnable() {
            public void run() {
                java.net.DatagramSocket s = null;
                try {
                    s = new java.net.DatagramSocket(null);
                    s.setReuseAddress(true);
                    s.bind(new java.net.InetSocketAddress("0.0.0.0", JoinActivity.UDP_PORT));
                    otkrivanjeSoket = s;
                    byte[] buf = new byte[256];
                    while (!s.isClosed()) {
                        java.net.DatagramPacket p = new java.net.DatagramPacket(buf, buf.length);
                        try { s.receive(p); } catch (IOException e) { break; }
                        String tekst = new String(p.getData(), 0, p.getLength(), "UTF-8").trim();
                        if (!tekst.startsWith(JoinActivity.POKLIC)) continue;
                        PotjeraIgra ig = igra;
                        String kod = ig != null ? ig.getKod() : "";
                        byte[] odg = ("POTJERA|" + port + "|" + kod).getBytes("UTF-8");
                        try { s.send(new java.net.DatagramPacket(odg, odg.length, p.getAddress(), p.getPort())); } catch (Exception e) { }
                    }
                } catch (Exception e) {
                    Log.d(TAG, "Otkrivanje (UDP 8095): " + e);
                } finally {
                    otkrivanjeRadi = false;
                    if (s != null) try { s.close(); } catch (Exception e) { }
                }
            }
        }, "potjera-otkrivanje");
        t.setDaemon(true);
        t.start();
    }

    void zaustaviOtkrivanje() {
        try { if (otkrivanjeSoket != null) otkrivanjeSoket.close(); } catch (Exception e) { }
        otkrivanjeSoket = null;
    }

    void prikaziInfo(boolean greska) {
        String url = urlIgrac;
        StringBuilder sb = new StringBuilder();
        if (greska) sb.append("Došlo je do greške.\n\n");
        sb.append("Ova aplikacija SAMA vodi igru — računalo nije potrebno.\n\n");
        if (url != null && url.length() > 0 && !url.contains("127.0.0.1")) {
            sb.append("Mobiteli se spajaju na adresu:\n").append(url).append("\n\n");
        } else {
            sb.append("Uređaj nije spojen na Wi-Fi mrežu. Spoji ga na istu Wi-Fi mrežu kao mobiteli pa pokreni ponovno.\n\n");
        }
        if (igra != null) sb.append("Kod sobe: ").append(igra.getKod()).append("\n\n");
        sb.append("Adresa je prikazana i na TV ekranu (lobi).");
        TextView tv = new TextView(this);
        tv.setText(sb.toString());
        tv.setTextSize(18);
        tv.setTextColor(Color.WHITE);
        tv.setPadding(48, 32, 48, 16);

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle("Potjera")
                .setView(tv)
                .setPositiveButton("Zatvori", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { }
                })
                .setNegativeButton("Izlaz", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { finish(); }
                });
        if (greska) {
            b.setNeutralButton("Pokušaj ponovno", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    prikaziPoruku("Pokretanje igre…", "Pokušavam ponovno…");
                    pokreni();
                }
            });
        }
        b.show();
    }

    @Override
    public void onBackPressed() {
        prikaziInfo(false);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_INFO) {
            prikaziInfo(false);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onPause() { super.onPause(); if (webView != null) webView.onPause(); }

    @Override
    protected void onResume() { super.onResume(); if (webView != null) webView.onResume(); sakrijSustav(); }

    @Override
    protected void onDestroy() {
        try { if (server != null) server.stop(); } catch (Exception e) { }
        zaustaviOtkrivanje();
        try { if (tts != null) { tts.stop(); tts.shutdown(); tts = null; } } catch (Exception e) { }
        try { if (wifiLock != null && wifiLock.isHeld()) wifiLock.release(); } catch (Exception e) { }
        if (webView != null) {
            try { webView.loadUrl("about:blank"); webView.destroy(); } catch (Exception e) { }
        }
        super.onDestroy();
    }
}
