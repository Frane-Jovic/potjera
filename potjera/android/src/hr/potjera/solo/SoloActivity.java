package hr.potjera.solo;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * POTJERA SOLO — samostalna Android igra: jedan igrač na mobitelu protiv AI Lovca.
 * Cijelo sučelje je nativno (Android pogledi), pitanja su u assets/kviz_podaci.json,
 * a čitanje naglas ide preko Androidovog TextToSpeech (hrvatski glas).
 */
public class SoloActivity extends Activity implements SoloIgra.Pozornica, SoloIgra.Sat {
    static final String TAG = "PotjeraSolo";
    static final int BG = 0xFF101522, PANEL = 0xFF1B2435, BTN = 0xFF26334A, BORDER = 0xFF465875,
            GOLD = 0xFFF2C14E, GREEN = 0xFF2CA66F, GREEN_T = 0xFF7DF0BD, RED = 0xFFE74C3C, RED_T = 0xFFFF8F8F,
            MUTED = 0xFFAAB6CA, TEXT = 0xFFF4F6FB, SEL = 0xFF3D3316, OKBG = 0xFF17452F, FAILBG = 0xFF4A1F22,
            CHASEBG = 0xFF3A2026;
    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT, MATCH = ViewGroup.LayoutParams.MATCH_PARENT;

    Handler glavni;
    SoloIgra igra;
    Pitanja.Bazen bazen;
    final Random rnd = new Random();
    boolean ucitano = false, unistena = false;

    // početni ekran
    View stranaPocetak, stranaIgra, stranaKraj;
    Button[] tezGumbi;
    Button[] tempoGumbi;
    int odabranaTez = 1;
    boolean odabranBrzi = false;
    CheckBox citanje;
    Button gumbIgraj;

    // zaglavlje + ekran igre
    TextView timerTv;
    TextView naziv, plPod, pPod, pTekst, statusTv;
    LinearLayout plocaBox, plPolja, lovTrakaBox, opcijeBox, ponudaBox;
    Button[] opcije;
    Button preskociBtn;
    ProgressBar lovTraka;
    TextView lovCilj;
    TextView ponPod;
    Button[] ponGumb;

    // ekran kraja
    TextView krajIkona, krajNaslov, krajPod, krajIznos, krajStat;
    Button gumbOpet, gumbPostavke;

    // TTS
    TextToSpeech tts;
    boolean ttsSpreman = false;
    String ttsCekanje = null;

    // prikaz sata
    long prikTimerKraj = 0;
    boolean prikTimerSakrij = false;
    boolean osvjezivacRadi = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        try { getWindow().setStatusBarColor(BG); } catch (Exception e) { }
        glavni = new Handler(Looper.getMainLooper());
        napraviUi();
        pokreniTts();
        ucitajPitanja();
    }

    // ============================================================
    //  POMOĆNO ZA UI
    // ============================================================
    int dp(float v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }

    GradientDrawable okvir(int fill, int stroke, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radius));
        g.setStroke(dp(1.5f), stroke);
        return g;
    }

    TextView tv(String tekst, float sp, int boja, boolean bold) {
        TextView t = new TextView(this);
        t.setText(tekst);
        t.setTextSize(sp);
        t.setTextColor(boja);
        t.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        return t;
    }

    View razmak(int visinaDp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(visinaDp)));
        return v;
    }

    Button stilGumb(final Button b, String tekst, float sp, int fill, int stroke, int boja, int padV, int padH) {
        b.setText(tekst);
        b.setAllCaps(false);
        b.setTextSize(sp);
        b.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        b.setTextColor(boja);
        b.setBackground(okvir(fill, stroke, 14));
        b.setPadding(dp(padH), dp(padV), dp(padH), dp(padV));
        b.setMinimumHeight(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinWidth(0);
        b.setStateListAnimator(null);
        // TV / daljinski: jasno vidljiv fokus (zlatni obrub preko bilo koje boje gumba)
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            try {
                b.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                    public void onFocusChange(View v, boolean fokus) {
                        try { b.setForeground(fokus ? okvirFokusa() : null); } catch (Exception e) { }
                    }
                });
            } catch (Exception e) { }
        }
        return b;
    }

    /** Zlatni obrub fokusa (foreground) — vidi se na TV-u kad gumb ima fokus s daljinskog. */
    GradientDrawable okvirFokusa() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x00000000);
        g.setCornerRadius(dp(14));
        g.setStroke(dp(3.5f), GOLD);
        return g;
    }

    /** Postavi fokus na gumb kad uređaj nije u touch modu (TV + daljinski). */
    void fokus(View v) {
        if (v == null) return;
        try { if (!v.isInTouchMode() && v.isEnabled()) v.requestFocus(); } catch (Exception e) { }
    }

    Button velikiGumb(String tekst) {
        Button b = new Button(this);
        stilGumb(b, tekst, 20, GOLD, GOLD, 0xFF1A1A1A, 14, 16);
        b.setBackground(okvir(GOLD, GOLD, 16));
        return b;
    }

    Button sekundarniGumb(String tekst) {
        Button b = new Button(this);
        stilGumb(b, tekst, 16, 0xFF34445E, BORDER, TEXT, 11, 14);
        return b;
    }

    Button maliGumb(String tekst) {
        Button b = new Button(this);
        stilGumb(b, tekst, 13, BTN, BORDER, TEXT, 10, 6);
        b.setBackground(okvir(BTN, BORDER, 12));
        return b;
    }

    Button optGumb() {
        Button b = new Button(this);
        stilGumb(b, "", 18, BTN, BORDER, TEXT, 14, 14);
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setBackground(okvir(BTN, BORDER, 14));
        return b;
    }

    void stilIzbor(Button b, boolean aktivan) {
        b.setBackground(okvir(aktivan ? SEL : BTN, aktivan ? GOLD : BORDER, 12));
        b.setTextColor(aktivan ? GOLD : TEXT);
    }

    void prikaziStranu(int i) {
        stranaPocetak.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
        stranaIgra.setVisibility(i == 1 ? View.VISIBLE : View.GONE);
        stranaKraj.setVisibility(i == 2 ? View.VISIBLE : View.GONE);
    }

    // ============================================================
    //  GRADNJA UI
    // ============================================================
    void napraviUi() {
        LinearLayout koren = new LinearLayout(this);
        koren.setOrientation(LinearLayout.VERTICAL);
        koren.setBackgroundColor(BG);
        koren.setPadding(dp(14), dp(8), dp(14), dp(10));

        // zaglavlje
        LinearLayout zag = new LinearLayout(this);
        zag.setOrientation(LinearLayout.HORIZONTAL);
        zag.setGravity(Gravity.CENTER_VERTICAL);
        TextView naslov = tv("🔥 POTJERA", 22, GOLD, true);
        zag.addView(naslov);
        View praznina = new View(this);
        zag.addView(praznina, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView badge = tv("SOLO", 12, MUTED, true);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(WRAP, WRAP);
        blp.rightMargin = dp(10);
        zag.addView(badge, blp);
        timerTv = tv("–", 24, MUTED, true);
        timerTv.setGravity(Gravity.END);
        timerTv.setMinWidth(dp(70));
        zag.addView(timerTv);
        koren.addView(zag);

        FrameLayout sadrzaj = new FrameLayout(this);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, 0, 1f);
        slp.topMargin = dp(6);
        koren.addView(sadrzaj, slp);

        stranaPocetak = napraviPocetak();
        stranaIgra = napraviIgru();
        stranaKraj = napraviKraj();
        sadrzaj.addView(stranaPocetak);
        sadrzaj.addView(stranaIgra);
        sadrzaj.addView(stranaKraj);
        setContentView(koren);
        prikaziStranu(0);
    }

    View napraviPocetak() {
        ScrollView sv = new ScrollView(this);
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(2), dp(2), dp(2), dp(12));
        sv.addView(p);

        p.addView(tv("🎯 Sam protiv Lovca", 26, GOLD, true));
        p.addView(razmak(4));
        TextView opis = tv("Ti i AI Lovac — cijela Potjera na tvom mobitelu. Bez interneta i bez drugih igrača.", 15, MUTED, false);
        opis.setLineSpacing(0, 1.15f);
        p.addView(opis);
        p.addView(razmak(14));

        p.addView(tv("LOVAC (AI) — TEŽINA", 12, MUTED, true));
        LinearLayout red = new LinearLayout(this);
        tezGumbi = new Button[4];
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            Button b = maliGumb(SoloIgra.TEZ_NAZIV[i]);
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { odaberiTezinu(idx); } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP, 1f);
            lp.setMargins(dp(2), dp(6), dp(2), dp(6));
            red.addView(b, lp);
            tezGumbi[i] = b;
        }
        p.addView(red);

        p.addView(tv("TEMPO", 12, MUTED, true));
        LinearLayout redT = new LinearLayout(this);
        tempoGumbi = new Button[2];
        for (int i = 0; i < 2; i++) {
            final int idx = i;
            Button b = maliGumb(idx == 0 ? "Službeni 60 / 120 s" : "Brzi 30 / 60 s");
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { odaberiTempo(idx == 1); } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP, 1f);
            lp.setMargins(dp(2), dp(6), dp(2), dp(6));
            redT.addView(b, lp);
            tempoGumbi[i] = b;
        }
        p.addView(redT);
        odaberiTezinu(odabranaTez);
        odaberiTempo(odabranBrzi);

        citanje = new CheckBox(this);
        citanje.setText("🔊 Čitaj pitanja naglas (hrvatski glas)");
        citanje.setTextColor(TEXT);
        citanje.setTextSize(15);
        citanje.setChecked(true);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(MATCH, WRAP);
        clp.topMargin = dp(8);
        p.addView(citanje, clp);

        gumbIgraj = velikiGumb("Učitavanje pitanja…");
        gumbIgraj.setEnabled(false);
        gumbIgraj.setAlpha(0.6f);
        gumbIgraj.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pokreniIgru(); } });
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(MATCH, WRAP);
        glp.topMargin = dp(12);
        p.addView(gumbIgraj, glp);

        p.addView(razmak(14));
        TextView pravila = tv(
                "1️⃣ Pojedinačno (60 s): svaki točan odgovor = 500 €.\n"
              + "2️⃣ Ponuda Lovca: niža ponuda = 4 koraka prednosti, osvojeni iznos = 3, viša ponuda = 2.\n"
              + "3️⃣ Ploča: ti i Lovac odgovarate na isto pitanje — tko prvi odgovori, drugi ima 5 s. Točan = +1 polje; izlaz je polje 7. Ako te Lovac stigne — ispadaš.\n"
              + "4️⃣ Završna potjera: ti 120 s (koraci = 1 + točni), zatim Lovac 120 s juri do tvog broja koraka. Na svaki njegov promašaj imaš 5 s i Lovac gubi 1 korak.", 13, MUTED, false);
        pravila.setLineSpacing(0, 1.2f);
        p.addView(pravila);

        Button gumbNatrag = sekundarniGumb("🏠 Glavna stranica");
        gumbNatrag.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { finish(); } });
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        nlp.topMargin = dp(16);
        p.addView(gumbNatrag, nlp);
        return sv;
    }

    View napraviIgru() {
        ScrollView sv = new ScrollView(this);
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(2), dp(2), dp(2), dp(10));
        sv.addView(p);

        naziv = tv("", 15, GOLD, true);
        p.addView(naziv);
        p.addView(razmak(6));

        // ploča
        plocaBox = new LinearLayout(this);
        plocaBox.setOrientation(LinearLayout.VERTICAL);
        plPod = tv("", 14, MUTED, true);
        plPod.setGravity(Gravity.CENTER);
        plocaBox.addView(plPod);
        plPolja = new LinearLayout(this);
        plPolja.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(MATCH, WRAP);
        plp.topMargin = dp(6); plp.bottomMargin = dp(4);
        plocaBox.addView(plPolja, plp);
        lovTrakaBox = new LinearLayout(this);
        lovTrakaBox.setOrientation(LinearLayout.VERTICAL);
        lovTraka = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        lovTraka.setMax(1);
        lovTraka.setProgress(0);
        try {
            lovTraka.setProgressTintList(ColorStateList.valueOf(RED));
            lovTraka.setProgressBackgroundTintList(ColorStateList.valueOf(BTN));
        } catch (Exception e) { }
        LinearLayout.LayoutParams ltp = new LinearLayout.LayoutParams(MATCH, dp(14));
        ltp.topMargin = dp(8);
        lovTrakaBox.addView(lovTraka, ltp);
        lovCilj = tv("", 13, MUTED, true);
        lovCilj.setGravity(Gravity.CENTER);
        lovTrakaBox.addView(lovCilj);
        plocaBox.addView(lovTrakaBox);
        plocaBox.setVisibility(View.GONE);
        p.addView(plocaBox);

        pPod = tv("", 15, MUTED, true);
        pPod.setPadding(0, dp(6), 0, dp(2));
        p.addView(pPod);
        pTekst = tv("", 21, TEXT, true);
        pTekst.setLineSpacing(0, 1.15f);
        pTekst.setPadding(0, dp(2), 0, dp(8));
        p.addView(pTekst);

        opcijeBox = new LinearLayout(this);
        opcijeBox.setOrientation(LinearLayout.VERTICAL);
        opcije = new Button[3];
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            Button b = optGumb();
            b.setEnabled(false);
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (igra != null) igra.odgovor(idx); } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
            lp.setMargins(0, dp(4), 0, dp(4));
            opcijeBox.addView(b, lp);
            opcije[i] = b;
        }
        p.addView(opcijeBox);

        preskociBtn = sekundarniGumb("⏭ Preskoči pitanje");
        preskociBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (igra != null) igra.preskoci(); } });
        LinearLayout.LayoutParams prlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        prlp.topMargin = dp(10);
        preskociBtn.setVisibility(View.GONE);
        p.addView(preskociBtn, prlp);

        statusTv = tv("", 17, GREEN_T, true);
        statusTv.setLineSpacing(0, 1.12f);
        statusTv.setPadding(0, dp(10), 0, dp(6));
        p.addView(statusTv);

        // ponuda
        ponudaBox = new LinearLayout(this);
        ponudaBox.setOrientation(LinearLayout.VERTICAL);
        ponudaBox.setVisibility(View.GONE);
        ponPod = tv("", 15, MUTED, true);
        ponudaBox.addView(ponPod);
        ponGumb = new Button[3];
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            Button b = new Button(this);
            b.setAllCaps(false);
            b.setTextSize(17);
            b.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            b.setTextColor(TEXT);
            b.setBackground(okvir(BTN, i == 1 ? GOLD : BORDER, 16));
            b.setPadding(dp(14), dp(14), dp(14), dp(14));
            b.setLineSpacing(0, 1.2f);
            b.setGravity(Gravity.CENTER);
            b.setStateListAnimator(null);
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (igra != null) igra.ponudaIzbor(idx); } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
            lp.setMargins(0, dp(6), 0, dp(6));
            ponudaBox.addView(b, lp);
            ponGumb[i] = b;
        }
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(MATCH, WRAP);
        pblp.topMargin = dp(6);
        p.addView(ponudaBox, pblp);
        return sv;
    }

    View napraviKraj() {
        ScrollView sv = new ScrollView(this);
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setGravity(Gravity.CENTER_HORIZONTAL);
        p.setPadding(dp(4), dp(10), dp(4), dp(12));
        sv.addView(p);

        krajIkona = tv("🏆", 56, GOLD, false);
        krajIkona.setGravity(Gravity.CENTER);
        p.addView(krajIkona);
        krajNaslov = tv("", 28, GOLD, true);
        krajNaslov.setGravity(Gravity.CENTER);
        p.addView(krajNaslov);
        krajPod = tv("", 16, MUTED, false);
        krajPod.setGravity(Gravity.CENTER);
        krajPod.setLineSpacing(0, 1.15f);
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(MATCH, WRAP);
        klp.topMargin = dp(8);
        p.addView(krajPod, klp);
        krajIznos = tv("", 22, GOLD, true);
        krajIznos.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(MATCH, WRAP);
        ilp.topMargin = dp(12); ilp.bottomMargin = dp(10);
        p.addView(krajIznos, ilp);
        krajStat = tv("", 13, MUTED, false);
        krajStat.setGravity(Gravity.CENTER);
        krajStat.setLineSpacing(0, 1.2f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, WRAP);
        slp.topMargin = dp(4); slp.bottomMargin = dp(16);
        p.addView(krajStat, slp);

        gumbOpet = velikiGumb("🔁 IGRAJ PONOVNO");
        gumbOpet.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pokreniIgru(); } });
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(MATCH, WRAP);
        olp.bottomMargin = dp(10);
        p.addView(gumbOpet, olp);

        gumbPostavke = sekundarniGumb("⚙️ Promijeni težinu / tempo");
        gumbPostavke.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (igra != null) igra.zaustavi();
                prikTimerKraj = 0;
                prikaziStranu(0);
                fokus(gumbIgraj);
            }
        });
        p.addView(gumbPostavke);
        return sv;
    }

    // ============================================================
    //  POSTAVKE / POKRETANJE
    // ============================================================
    void odaberiTezinu(int idx) {
        odabranaTez = idx;
        for (int i = 0; i < tezGumbi.length; i++) stilIzbor(tezGumbi[i], i == idx);
        if (igra != null) igra.postaviTezinu(idx);
    }

    void odaberiTempo(boolean brzi) {
        odabranBrzi = brzi;
        stilIzbor(tempoGumbi[0], !brzi);
        stilIzbor(tempoGumbi[1], brzi);
        if (igra != null) igra.postaviTempo(brzi);
    }

    void pokreniIgru() {
        if (!ucitano || igra == null) return;
        int f = igra.getFaza();
        if (f != SoloIgra.POCETAK && f != SoloIgra.KRAJ) return;
        igra.postaviTezinu(odabranaTez);
        igra.postaviTempo(odabranBrzi);
        prikTimerKraj = 0;
        igra.pokreni();
    }

    void ucitajPitanja() {
        Thread t = new Thread(new Runnable() {
            public void run() {
                try {
                    InputStream in = getAssets().open("kviz_podaci.json");
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    byte[] buf = new byte[32768];
                    int n;
                    while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                    in.close();
                    final List<Pitanja.Pitanje> sva = Pitanja.ucitaj(new String(bo.toByteArray(), "UTF-8"));
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (unistena || isFinishing()) return;
                            if (sva == null || sva.size() < 10) { gumbIgraj.setText("Greška: nema pitanja"); return; }
                            bazen = new Pitanja.Bazen(sva, rnd);
                            igra = new SoloIgra(bazen, SoloActivity.this, SoloActivity.this, rnd);
                            igra.postaviTezinu(odabranaTez);
                            igra.postaviTempo(odabranBrzi);
                            ucitano = true;
                            gumbIgraj.setEnabled(true);
                            gumbIgraj.setAlpha(1f);
                            gumbIgraj.setText("▶ IGRAJ");
                            fokus(gumbIgraj);
                        }
                    });
                } catch (final Exception e) {
                    Log.e(TAG, "Greška pri učitavanju pitanja", e);
                    runOnUiThread(new Runnable() {
                        public void run() { if (!unistena) gumbIgraj.setText("Greška pri učitavanju pitanja"); }
                    });
                }
            }
        }, "potjera-pitanja");
        t.setDaemon(true);
        t.start();
    }

    // ============================================================
    //  TTS — čitanje pitanja naglas
    // ============================================================
    void pokreniTts() {
        try {
            tts = new TextToSpeech(getApplicationContext(), new TextToSpeech.OnInitListener() {
                public void onInit(int status) {
                    if (status != TextToSpeech.SUCCESS) { Log.d(TAG, "TTS init: " + status); return; }
                    int r = TextToSpeech.LANG_NOT_SUPPORTED;
                    try {
                        r = tts.setLanguage(new Locale("hr", "HR"));
                        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) r = tts.setLanguage(Locale.getDefault());
                        tts.setSpeechRate(0.97f);
                    } catch (Exception e) { Log.d(TAG, "TTS jezik: " + e); }
                    ttsSpreman = !(r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED);
                    Log.d(TAG, "TTS spreman: " + ttsSpreman);
                    if (ttsCekanje != null) { String c = ttsCekanje; ttsCekanje = null; izgovori(c); }
                }
            });
        } catch (Exception e) { Log.d(TAG, "TTS: " + e); }
    }

    void izgovori(String tekst) {
        if (tekst == null || tekst.trim().length() == 0) return;
        TextToSpeech t = tts;
        if (t == null) return;
        if (!ttsSpreman) { ttsCekanje = tekst; return; }
        try { t.speak(tekst, TextToSpeech.QUEUE_FLUSH, null, "potjera"); } catch (Exception e) { }
    }

    void govoriPitanje(Pitanja.Pit pit) {
        if (citanje == null || !citanje.isChecked() || pit == null) return;
        StringBuilder sb = new StringBuilder(pit.q);
        for (int i = 0; i < pit.opts.length && i < 3; i++) sb.append("  ").append(SoloIgra.L[i]).append(". ").append(pit.opts[i]);
        izgovori(sb.toString());
    }

    // ============================================================
    //  SoloIgra.Sat
    // ============================================================
    public long sada() { return SystemClock.uptimeMillis(); }
    public void odgodi(Runnable r, long ms) { glavni.postDelayed(r, ms); }

    // ============================================================
    //  SoloIgra.Pozornica
    // ============================================================
    public void prikaziPitanje(Pitanja.Pit pit, String pod) {
        prikaziStranu(1);
        ponudaBox.setVisibility(View.GONE);
        opcijeBox.setVisibility(View.VISIBLE);
        pPod.setVisibility(View.VISIBLE);
        pTekst.setVisibility(View.VISIBLE);
        statusTv.setVisibility(View.VISIBLE);
        int f = igra != null ? igra.getFaza() : SoloIgra.POJED;
        if (f == SoloIgra.POJED) naziv.setText("1️⃣ POJEDINAČNA IGRA");
        else if (f == SoloIgra.PLOCA_PITANJA) naziv.setText("3️⃣ PLOČA POTJERE");
        else if (f == SoloIgra.EKIPA) naziv.setText("4️⃣ ZAVRŠNA POTJERA — EKIPA");
        else if (f == SoloIgra.LOVAC_PITANJE) naziv.setText("4️⃣ ZAVRŠNA POTJERA — LOVAC");
        if (f == SoloIgra.POJED) {
            plocaBox.setVisibility(View.GONE);
            preskociBtn.setVisibility(View.VISIBLE);
        } else if (f == SoloIgra.PLOCA_PITANJA) {
            plocaBox.setVisibility(View.VISIBLE);
            plPolja.setVisibility(View.VISIBLE);
            lovTrakaBox.setVisibility(View.GONE);
            preskociBtn.setVisibility(View.GONE);
        } else if (f == SoloIgra.LOVAC_PITANJE) {
            plocaBox.setVisibility(View.VISIBLE);
            plPolja.setVisibility(View.GONE);
            lovTrakaBox.setVisibility(View.VISIBLE);
            preskociBtn.setVisibility(View.GONE);
        } else {
            plocaBox.setVisibility(View.GONE);
            preskociBtn.setVisibility(View.GONE);
        }
        pPod.setText(pod == null ? "" : pod);
        pTekst.setText(pit.q);
        for (int i = 0; i < 3; i++) {
            Button b = opcije[i];
            b.setText(SoloIgra.L[i] + "   " + pit.opts[i]);
            b.setEnabled(true);
            b.setBackground(okvir(BTN, BORDER, 14));
            b.setTextColor(TEXT);
        }
        statusTv.setText("");
        statusTv.setTextColor(GREEN_T);
        fokus(opcije[0]);
        govoriPitanje(pit);
    }

    public void oznaciOdabrano(int i) {
        for (int j = 0; j < 3; j++) {
            opcije[j].setEnabled(false);
            if (j == i) {
                opcije[j].setBackground(okvir(SEL, GOLD, 14));
                opcije[j].setTextColor(GOLD);
            }
        }
    }

    public void oznaciOpcije(Pitanja.Pit pit, int igOdg, int tocan, int lovOdg) {
        for (int j = 0; j < 3; j++) {
            Button b = opcije[j];
            b.setEnabled(false);
            boolean jeTocan = (tocan >= 0 && j == tocan);
            boolean jeIg = (igOdg >= 0 && j == igOdg && !jeTocan);
            boolean jeLov = (lovOdg >= 0 && j == lovOdg);
            b.setText(SoloIgra.L[j] + "   " + pit.opts[j] + (jeLov ? "   😈" : ""));
            if (jeTocan) { b.setBackground(okvir(OKBG, GREEN, 14)); b.setTextColor(GREEN_T); }
            else if (jeIg || jeLov) { b.setBackground(okvir(FAILBG, RED, 14)); b.setTextColor(RED_T); }
            else { b.setBackground(okvir(BTN, BORDER, 14)); b.setTextColor(MUTED); }
        }
    }

    public void opcijeZaPushback(Pitanja.Pit pit, int lovOdg) {
        for (int j = 0; j < 3; j++) {
            Button b = opcije[j];
            b.setEnabled(true);
            if (j == lovOdg) {
                b.setText(SoloIgra.L[j] + "   " + pit.opts[j] + "   😈");
                b.setBackground(okvir(CHASEBG, RED, 14));
                b.setTextColor(RED_T);
            } else {
                b.setText(SoloIgra.L[j] + "   " + pit.opts[j]);
                b.setBackground(okvir(BTN, BORDER, 14));
                b.setTextColor(TEXT);
            }
        }
        fokus(opcije[0]);
    }

    public void opcijeZakljucaj() {
        for (int j = 0; j < 3; j++) {
            Button b = opcije[j];
            b.setEnabled(false);
            b.setBackground(okvir(BTN, BORDER, 14));
            b.setTextColor(MUTED);
        }
    }

    public void status(String tekst, boolean dobro) {
        statusTv.setText(tekst == null ? "" : tekst);
        int boja = MUTED;
        if (dobro) boja = GREEN_T;
        else if (tekst != null && (tekst.startsWith("❌") || tekst.startsWith("⌛") || tekst.startsWith("😈 Lovac te"))) boja = RED_T;
        statusTv.setTextColor(boja);
    }

    public void timer(long krajMs, boolean sakrijNaNulu) {
        prikTimerKraj = krajMs;
        prikTimerSakrij = sakrijNaNulu;
        if (krajMs <= 0) { timerTv.setText("–"); timerTv.setTextColor(MUTED); }
        else osvjeziTimer();
    }

    public void ploca(int igPoz, int lovPoz) { nacrtajPlocu(igPoz, lovPoz); }

    public void lovac(int lovPoz, int koraci) { nacrtajLovca(lovPoz, koraci); }

    public void ponuda(int zarada, int niza, int srednja, int visa, int tocnih) {
        prikaziStranu(1);
        naziv.setText("2️⃣ PONUDA LOVCA");
        plocaBox.setVisibility(View.GONE);
        opcijeBox.setVisibility(View.GONE);
        pPod.setVisibility(View.GONE);
        pTekst.setVisibility(View.GONE);
        statusTv.setVisibility(View.GONE);
        preskociBtn.setVisibility(View.GONE);
        ponudaBox.setVisibility(View.VISIBLE);
        ponPod.setText("Osvojio/la si " + SoloIgra.novac(zarada) + " (" + tocnih + " točnih). Što biraš?");
        ponGumb[0].setText("NIŽA PONUDA · 4 koraka prednosti\n" + SoloIgra.novac(niza));
        ponGumb[1].setText("OSVOJENI IZNOS · 3 koraka prednosti\n" + SoloIgra.novac(srednja));
        ponGumb[2].setText("VIŠA PONUDA · 2 koraka prednosti\n" + SoloIgra.novac(visa));
        for (int i = 0; i < 3; i++) {
            ponGumb[i].setEnabled(true);
            ponGumb[i].setBackground(okvir(BTN, i == 1 ? GOLD : BORDER, 16));
            ponGumb[i].setTextColor(TEXT);
        }
        fokus(ponGumb[1]);
    }

    public void ponudaOdabrana(int izbor, int ulog, int prednost) {
        for (int i = 0; i < 3; i++) {
            ponGumb[i].setEnabled(false);
            if (i == izbor) {
                ponGumb[i].setBackground(okvir(SEL, GOLD, 16));
                ponGumb[i].setTextColor(GOLD);
            }
        }
        ponPod.setText("Odabrano: " + SoloIgra.IZBOR_NAZIV[izbor] + " → " + SoloIgra.novac(ulog) + " · " + prednost + " koraka prednosti");
    }

    public void gotovo(boolean pobjeda, int iznos, String pod, String statistika) {
        prikaziStranu(2);
        krajIkona.setText(pobjeda ? "🏆" : "😈");
        krajNaslov.setText(pobjeda ? "POBJEDA!" : "Lovac je pobijedio");
        krajNaslov.setTextColor(pobjeda ? GREEN_T : RED_T);
        krajPod.setText(pod);
        krajIznos.setText(pobjeda ? "Osvojio/la si " + SoloIgra.novac(iznos) : "Nema nagrade ovaj put.");
        krajStat.setText(statistika);
        fokus(gumbOpet);
    }

    public void govori(String tekst) {
        if (citanje == null || !citanje.isChecked()) return;
        izgovori(tekst);
    }

    public void zaustaviGovor() {
        ttsCekanje = null;
        TextToSpeech t = tts;
        if (t != null) { try { t.stop(); } catch (Exception e) { } }
    }

    // ============================================================
    //  CRTANJE PLOČE / LOVCA
    // ============================================================
    void nacrtajPlocu(int igPoz, int lovPoz) {
        plocaBox.setVisibility(View.VISIBLE);
        plPolja.setVisibility(View.VISIBLE);
        lovTrakaBox.setVisibility(View.GONE);
        plPod.setText("Ti: " + igPoz + "  ·  Lovac: " + lovPoz + "  ·  Izlaz: " + SoloIgra.CILJ);
        plPolja.removeAllViews();
        ViewGroup.LayoutParams lp = plPolja.getLayoutParams();
        for (int i = 0; i <= SoloIgra.CILJ; i++) {
            LinearLayout kol = new LinearLayout(this);
            kol.setOrientation(LinearLayout.VERTICAL);
            kol.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(0, WRAP, 1f);
            klp.setMargins(dp(2), 0, dp(2), 0);
            kol.setLayoutParams(klp);
            boolean izlaz = (i == SoloIgra.CILJ);
            kol.setBackground(okvir(BTN, izlaz ? GOLD : BORDER, 10));
            kol.setPadding(dp(1), dp(5), dp(1), dp(5));
            TextView br = tv(izlaz ? "🏁" : String.valueOf(i), 11, izlaz ? GOLD : MUTED, true);
            br.setGravity(Gravity.CENTER);
            kol.addView(br);
            TextView mi = tv(i == igPoz ? "🙂" : " ", 18, TEXT, false);
            mi.setGravity(Gravity.CENTER);
            kol.addView(mi);
            TextView ml = tv(i == lovPoz ? "😈" : " ", 18, TEXT, false);
            ml.setGravity(Gravity.CENTER);
            kol.addView(ml);
            plPolja.addView(kol);
        }
    }

    void nacrtajLovca(int lovPoz, int koraci) {
        plocaBox.setVisibility(View.VISIBLE);
        plPolja.setVisibility(View.GONE);
        lovTrakaBox.setVisibility(View.VISIBLE);
        plPod.setText("LOVAC " + lovPoz + " / " + koraci + "  —  tvoji koraci: " + koraci);
        lovTraka.setMax(Math.max(1, koraci));
        lovTraka.setProgress(Math.min(koraci, lovPoz));
        lovCilj.setText("Lovac " + lovPoz + "  ·  cilj 🏁 " + koraci);
    }

    // ============================================================
    //  SAT (prikaz odbrojavanja)
    // ============================================================
    final Runnable osvjezivac = new Runnable() {
        public void run() {
            if (unistena) { osvjezivacRadi = false; return; }
            osvjeziTimer();
            glavni.postDelayed(this, 100);
        }
    };

    void osvjeziTimer() {
        long kraj = prikTimerKraj;
        if (kraj <= 0) {
            if (!"–".equals(String.valueOf(timerTv.getText()))) timerTv.setText("–");
            timerTv.setTextColor(MUTED);
            return;
        }
        long lijevo = kraj - SystemClock.uptimeMillis();
        if (lijevo <= 0) {
            timerTv.setText("0s");
            timerTv.setTextColor(RED);
            if (prikTimerSakrij) { prikTimerKraj = 0; timerTv.setText("–"); timerTv.setTextColor(MUTED); }
            return;
        }
        timerTv.setText(((lijevo + 999) / 1000) + "s");
        timerTv.setTextColor(lijevo <= 5000 ? RED : GOLD);
    }

    // ============================================================
    //  ŽIVOTNI CIKLUS
    // ============================================================
    @Override
    protected void onResume() {
        super.onResume();
        if (!osvjezivacRadi) { osvjezivacRadi = true; glavni.postDelayed(osvjezivac, 100); }
    }

    @Override
    protected void onPause() {
        super.onPause();
        osvjezivacRadi = false;
        glavni.removeCallbacks(osvjezivac);
    }

    @Override
    protected void onDestroy() {
        unistena = true;
        try { if (igra != null) igra.zaustavi(); } catch (Exception e) { }
        try { if (tts != null) { tts.stop(); tts.shutdown(); tts = null; } } catch (Exception e) { }
        super.onDestroy();
    }
}
