package hr.potjera;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;

/**
 * POTJERA — "🙋 Pridruži se igri": mobitel kao IGRAČ u ekipnoj igri koju vodi TV ekran / drugo računalo.
 * Automatski traži igru na Wi-Fi mreži (UDP broadcast na port 8095) i omogućuje ručni upis adrese i koda sobe.
 * Kad nađe/upiše sobu, otvara IgracActivity (WebView s /igrac?kod=XXXX).
 */
public class JoinActivity extends Activity {
    public static final int UDP_PORT = 8095;
    public static final String POKLIC = "POTJERA_PRONADI";
    static final String PREFS = "potjera_join";

    static final int BG = 0xFF101522, PANEL = 0xFF1B2435, BORDER = 0xFF465875, GOLD = 0xFFF2C14E,
            MUTED = 0xFFAAB6CA, TEXT = 0xFFF4F6FB, SEL = 0xFF3D3316;
    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT, MATCH = ViewGroup.LayoutParams.MATCH_PARENT;

    final Handler glavni = new Handler(Looper.getMainLooper());
    final List<Soba> sobe = new ArrayList<Soba>();
    LinearLayout listaSoba;
    TextView status;
    EditText poljeAdresa, poljeKod;
    volatile boolean trazim = false;

    static class Soba {
        String host; int port; String kod;
        Soba(String h, int p, String k) { host = h; port = p; kod = k == null ? "" : k; }
        boolean ista(Soba d) { return host.equals(d.host) && port == d.port; }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        try { getWindow().setStatusBarColor(BG); } catch (Exception e) { }

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        LinearLayout koren = new LinearLayout(this);
        koren.setOrientation(LinearLayout.VERTICAL);
        koren.setPadding(dp(18), dp(20), dp(18), dp(24));
        koren.setGravity(Gravity.CENTER_HORIZONTAL);
        sv.addView(koren);

        // Naslov + natrag
        LinearLayout red = new LinearLayout(this);
        red.setOrientation(LinearLayout.HORIZONTAL);
        red.setGravity(Gravity.CENTER_VERTICAL);
        red.setLayoutParams(new LinearLayout.LayoutParams(MATCH, WRAP));
        TextView natrag = tv("←", 26, GOLD, true);
        natrag.setPadding(dp(4), dp(2), dp(18), dp(2));
        natrag.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        red.addView(natrag);
        TextView naslov = tv("🙋 Pridruži se igri", 26, GOLD, true);
        red.addView(naslov);
        koren.addView(red);

        TextView pod = tv("Mobitel kao igrač u ekipnoj igri — igru vodi TV ekran ili računalo na istoj Wi-Fi mreži.", 14, MUTED, false);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(MATCH, WRAP);
        plp.topMargin = dp(4);
        plp.bottomMargin = dp(16);
        koren.addView(pod, plp);

        // --- Nađene igre na mreži ---
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(14), dp(16), dp(14));
        panel.setBackground(okvir(PANEL, BORDER, 18));
        panel.setLayoutParams(new LinearLayout.LayoutParams(MATCH, WRAP));

        LinearLayout red2 = new LinearLayout(this);
        red2.setOrientation(LinearLayout.HORIZONTAL);
        red2.setGravity(Gravity.CENTER_VERTICAL);
        status = tv("🔎 Tražim igre na Wi-Fi mreži…", 16, TEXT, true);
        red2.addView(status, new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView osvjezi = tv("🔄 Osvježi", 15, GOLD, true);
        osvjezi.setPadding(dp(10), dp(6), dp(4), dp(6));
        osvjezi.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { trazi(); }
        });
        red2.addView(osvjezi);
        panel.addView(red2);

        listaSoba = new LinearLayout(this);
        listaSoba.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(MATCH, WRAP);
        llp.topMargin = dp(10);
        panel.addView(listaSoba, llp);

        koren.addView(panel);

        // --- Ručni upis ---
        TextView ili = tv("ili upiši adresu s TV ekrana:", 14, MUTED, true);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(MATCH, WRAP);
        ilp.topMargin = dp(18);
        ilp.bottomMargin = dp(6);
        koren.addView(ili, ilp);

        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);

        poljeAdresa = new EditText(this);
        poljeAdresa.setHint("npr. 192.168.1.74 ili 192.168.1.74:8080");
        poljeAdresa.setHintTextColor(0xFF7A879C);
        poljeAdresa.setTextColor(TEXT);
        poljeAdresa.setTextSize(18);
        poljeAdresa.setSingleLine(true);
        poljeAdresa.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        poljeAdresa.setText(sp.getString("adresa", ""));
        poljeAdresa.setBackground(okvir(0xFF0C111B, BORDER, 12));
        poljeAdresa.setPadding(dp(14), dp(12), dp(14), dp(12));
        poljeAdresa.setLayoutParams(new LinearLayout.LayoutParams(MATCH, WRAP));
        koren.addView(poljeAdresa);

        poljeKod = new EditText(this);
        poljeKod.setHint("Kod sobe (4 slova, npr. FGAK) — može i prazno");
        poljeKod.setHintTextColor(0xFF7A879C);
        poljeKod.setTextColor(TEXT);
        poljeKod.setTextSize(18);
        poljeKod.setSingleLine(true);
        poljeKod.setFilters(new InputFilter[]{ new InputFilter.LengthFilter(4), new InputFilter.AllCaps() });
        poljeKod.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        poljeKod.setText(sp.getString("kod", ""));
        poljeKod.setGravity(Gravity.CENTER);
        poljeKod.setBackground(okvir(0xFF0C111B, BORDER, 12));
        poljeKod.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(MATCH, WRAP);
        klp.topMargin = dp(10);
        koren.addView(poljeKod, klp);
        poljeKod.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO) { pridruziSe(); return true; }
                return false;
            }
        });

        TextView gumb = tv("▶ PRIDRUŽI SE", 20, 0xFF101522, true);
        gumb.setGravity(Gravity.CENTER);
        gumb.setPadding(dp(18), dp(16), dp(18), dp(16));
        gumb.setBackground(okvir(GOLD, GOLD, 16));
        gumb.setClickable(true);
        gumb.setFocusable(true);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(MATCH, WRAP);
        glp.topMargin = dp(14);
        koren.addView(gumb, glp);
        gumb.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pridruziSe(); }
        });

        TextView nap = tv("Kod sobe i adresa pišu na TV ekranu (lobi). U aplikaciji Potjera na mobitelu možeš i ovdje odabrati nađenu igru — kod se upiše sam.", 12, MUTED, false);
        nap.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        nlp.topMargin = dp(14);
        koren.addView(nap, nlp);

        setContentView(sv);
        trazi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!trazim && sobe.isEmpty()) trazi();
    }

    // ---------------- Traženje igre na Wi-Fi mreži (UDP broadcast) ----------------
    void trazi() {
        if (trazim) return;
        trazim = true;
        sobe.clear();
        listaSoba.removeAllViews();
        status.setText("🔎 Tražim igre na Wi-Fi mreži…");
        new Thread(new Runnable() {
            public void run() {
                DatagramSocket soket = null;
                try {
                    soket = new DatagramSocket();
                    soket.setBroadcast(true);
                    soket.setSoTimeout(700);
                    byte[] poklic = POKLIC.getBytes("UTF-8");
                    List<InetAddress> odredista = new ArrayList<InetAddress>();
                    try { odredista.add(InetAddress.getByName("255.255.255.255")); } catch (Exception e) { }
                    try {
                        Enumeration<NetworkInterface> nis = NetworkInterface.getNetworkInterfaces();
                        while (nis != null && nis.hasMoreElements()) {
                            NetworkInterface ni = nis.nextElement();
                            if (!ni.isUp() || ni.isLoopback()) continue;
                            for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                                if (ia == null || ia.getBroadcast() == null) continue;
                                if (!odredista.contains(ia.getBroadcast())) odredista.add(ia.getBroadcast());
                            }
                        }
                    } catch (Exception e) { }
                    long kraj = System.currentTimeMillis() + 2200;
                    long zadnjiPoziv = 0;
                    while (System.currentTimeMillis() < kraj) {
                        if (System.currentTimeMillis() - zadnjiPoziv > 500) {
                            zadnjiPoziv = System.currentTimeMillis();
                            for (InetAddress adr : odredista) {
                                try { soket.send(new DatagramPacket(poklic, poklic.length, adr, UDP_PORT)); } catch (Exception e) { }
                            }
                        }
                        byte[] buf = new byte[512];
                        DatagramPacket p = new DatagramPacket(buf, buf.length);
                        try { soket.receive(p); } catch (SocketTimeoutException te) { continue; }
                        String odg = new String(p.getData(), 0, p.getLength(), "UTF-8").trim();
                        if (!odg.startsWith("POTJERA|")) continue;
                        String[] d = odg.split("\\|");
                        int port = 8080;
                        try { if (d.length > 1) port = Integer.parseInt(d[1].trim()); } catch (Exception e) { }
                        String kod = d.length > 2 ? d[2].trim().toUpperCase() : "";
                        final Soba nova = new Soba(p.getAddress().getHostAddress(), port, kod);
                        glavni.post(new Runnable() {
                            public void run() { dodajSobu(nova); }
                        });
                    }
                } catch (Exception e) {
                    // tiho — prikaži poruku ispod
                } finally {
                    if (soket != null) try { soket.close(); } catch (Exception e) { }
                    trazim = false;
                    glavni.post(new Runnable() {
                        public void run() { osvjeziStatus(); }
                    });
                }
            }
        }, "potjera-trazenje").start();
    }

    void dodajSobu(Soba nova) {
        for (Soba s : sobe) if (s.ista(nova)) { s.kod = nova.kod; return; }
        sobe.add(nova);
        osvjeziListu();
        osvjeziStatus();
    }

    void osvjeziStatus() {
        if (sobe.isEmpty()) {
            status.setText(trazim ? "🔎 Tražim igre na Wi-Fi mreži…" : "Nema nađenih igara — upiši adresu s TV ekrana");
        } else {
            status.setText("✅ Nađeno igara: " + sobe.size());
        }
    }

    void osvjeziListu() {
        listaSoba.removeAllViews();
        for (final Soba s : sobe) {
            TextView g = tv("📺 " + s.host + ":" + s.port + (s.kod.length() == 4 ? "  ·  kod " + s.kod : "  ·  Pridruži se"), 17, TEXT, true);
            g.setPadding(dp(14), dp(13), dp(14), dp(13));
            g.setBackground(okvir(SEL, GOLD, 12));
            g.setClickable(true);
            g.setFocusable(true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
            lp.topMargin = dp(8);
            g.setLayoutParams(lp);
            g.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { otvoriIgru(s.host, s.port, s.kod); }
            });
            listaSoba.addView(g);
        }
    }

    // ---------------- Ručni upis → pridruživanje ----------------
    void pridruziSe() {
        String adr = poljeAdresa.getText() == null ? "" : poljeAdresa.getText().toString().trim();
        String kod = poljeKod.getText() == null ? "" : poljeKod.getText().toString().trim().toUpperCase();
        if (adr.length() == 0) {
            status.setText("⚠️ Upiši adresu s TV ekrana (npr. 192.168.1.74) ili odaberi nađenu igru.");
            return;
        }
        String[] d = razdvojiAdresu(adr);
        String host = d[0];
        int port = 8080;
        try { port = Integer.parseInt(d[1]); } catch (Exception e) { }
        if (d[2].length() == 4) kod = d[2];
        if (host.length() == 0) {
            status.setText("⚠️ Neispravna adresa. Primjer: 192.168.1.74 ili 192.168.1.74:8080");
            return;
        }
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        sp.edit().putString("adresa", d[0] + ":" + d[1]).putString("kod", kod).apply();
        otvoriIgru(host, port, kod);
    }

    /** Vraća {host, port, kod} iz unosa: "192.168.1.74", "192.168.1.74:8080", "http://192.168.1.74:8080/igrac?kod=FGAK". */
    static String[] razdvojiAdresu(String unos) {
        String s = unos == null ? "" : unos.trim();
        String kod = "";
        int q = s.indexOf('?');
        if (q >= 0) {
            String upit = s.substring(q + 1);
            s = s.substring(0, q);
            for (String par : upit.split("&")) {
                int e = par.indexOf('=');
                if (e > 0 && par.substring(0, e).equalsIgnoreCase("kod")) {
                    kod = par.substring(e + 1).trim().toUpperCase();
                }
            }
        }
        if (s.regionMatches(true, 0, "http://", 0, 7)) s = s.substring(7);
        else if (s.regionMatches(true, 0, "https://", 0, 8)) s = s.substring(8);
        int kosa = s.indexOf('/');
        if (kosa >= 0) s = s.substring(0, kosa);
        String host = s, port = "8080";
        int dv = s.lastIndexOf(':');
        if (dv > 0) {
            host = s.substring(0, dv);
            String p = s.substring(dv + 1);
            if (p.matches("[0-9]{2,5}")) port = p;
        }
        return new String[]{host, port, kod.length() == 4 ? kod : ""};
    }

    void otvoriIgru(String host, int port, String kod) {
        Intent i = new Intent(JoinActivity.this, IgracActivity.class);
        i.putExtra("host", host);
        i.putExtra("port", port);
        i.putExtra("kod", kod == null ? "" : kod);
        startActivity(i);
    }

    @Override
    public void onBackPressed() { finish(); }

    // ---------------- Pomoćne UI metode ----------------
    int dp(float v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }

    TextView tv(String tekst, float sp, int boja, boolean bold) {
        TextView t = new TextView(this);
        t.setText(tekst);
        t.setTextSize(sp);
        t.setTextColor(boja);
        t.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        return t;
    }

    GradientDrawable okvir(int fill, int stroke, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radius));
        g.setStroke(dp(2f), stroke);
        return g;
    }
}
