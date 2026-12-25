package hr.potjera;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * POTJERA — glavni izbornik (jedina ulazna točka aplikacije):
 *   1) 🎯 Igraj sam protiv Lovca  -> SoloActivity (native, jedan igrač na uređaju)
 *   2) 📺 Igraj s ekipom (TV + mobiteli) -> MainActivity (poslužitelj + TV ekran; mobiteli se pridružuju preko weba)
 */
public class MenuActivity extends Activity {
    static final int BG = 0xFF101522, PANEL = 0xFF1B2435, BORDER = 0xFF465875, GOLD = 0xFFF2C14E,
            MUTED = 0xFFAAB6CA, TEXT = 0xFFF4F6FB, SEL = 0xFF3D3316;
    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT, MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    /** Na TV-u (Android TV / Google TV) je faktor 1.35 — veći tekst i razmaci za gledanje s kauča. */
    float faktor = 1f;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        try { getWindow().setStatusBarColor(BG); } catch (Exception e) { }
        try {
            android.content.res.Configuration c = getResources().getConfiguration();
            int ui = c.uiMode & android.content.res.Configuration.UI_MODE_TYPE_MASK;
            boolean tv = ui == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
                    || getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
                    || (c.screenWidthDp >= 900 && c.screenHeightDp <= 600 && c.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE);
            if (tv) faktor = 1.35f;
        } catch (Exception e) { }

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        LinearLayout koren = new LinearLayout(this);
        koren.setOrientation(LinearLayout.VERTICAL);
        koren.setPadding(dp(20), dp(28), dp(20), dp(24));
        koren.setGravity(Gravity.CENTER_HORIZONTAL);
        sv.addView(koren);

        TextView naslov = tv("🔥 POTJERA", 36, GOLD, true);
        naslov.setGravity(Gravity.CENTER);
        koren.addView(naslov);
        TextView pod = tv("Kviz u stilu showa — odaberi način igre", 16, MUTED, false);
        pod.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(MATCH, WRAP);
        plp.topMargin = dp(6);
        plp.bottomMargin = dp(22);
        koren.addView(pod, plp);

        final boolean tvL = faktor > 1f;
        View karta1 = kartica("🎯 Igraj sam protiv Lovca",
                tvL ? "1 igrač na uređaju protiv AI Lovca — pojedinačno, ploča i završna potjera."
                    : "1 igrač na uređaju protiv AI Lovca — pojedinačno, ploča i završna potjera. Ne treba internet ni drugi uređaj.",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        startActivity(new Intent(MenuActivity.this, hr.potjera.solo.SoloActivity.class));
                    }
                });
        View karta2 = kartica("📺 Igraj s ekipom (TV + mobiteli)",
                tvL ? "TV ekran: 1–4 natjecatelja + Lovac (ili AI) pridružuju se sa svojih mobitela."
                    : "Ovaj uređaj je TV ekran. 1–4 natjecatelja i Lovac (ili AI) pridružuju se sa svojih mobitela preko web preglednika — na istom Wi-Fi-ju. Poveznica i kod sobe pišu na ekranu.",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        startActivity(new Intent(MenuActivity.this, MainActivity.class));
                    }
                });
        View karta3 = kartica("🙋 Pridruži se igri (kao igrač)",
                tvL ? "Mobitel kao igrač u tuđoj ekipnoj igri — sama nađe igru na Wi-Fi mreži."
                    : "Već netko vodi ekipnu igru na TV ekranu ili računalu? Pridruži se s ovog mobitela — igra se sama nađe na Wi-Fi mreži ili upiši adresu i kod sobe s TV ekrana.",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        startActivity(new Intent(MenuActivity.this, JoinActivity.class));
                    }
                });
        if (faktor > 1f) {
            // TV (16:9): tri kartice jedna pored druge — sve stane na ekran
            LinearLayout redK = new LinearLayout(this);
            redK.setOrientation(LinearLayout.HORIZONTAL);
            redK.setGravity(Gravity.TOP);
            LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, WRAP, 1f);
            p1.rightMargin = dp(10);
            LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, WRAP, 1f);
            p2.rightMargin = dp(10);
            LinearLayout.LayoutParams p3 = new LinearLayout.LayoutParams(0, WRAP, 1f);
            redK.addView(karta1, p1);
            redK.addView(karta2, p2);
            redK.addView(karta3, p3);
            koren.addView(redK);
        } else {
            // Mobitel (portret): kartice jedna ispod druge
            koren.addView(karta1);
            LinearLayout.LayoutParams k2lp = new LinearLayout.LayoutParams(MATCH, WRAP);
            k2lp.topMargin = dp(14);
            koren.addView(karta2, k2lp);
            LinearLayout.LayoutParams k3lp = new LinearLayout.LayoutParams(MATCH, WRAP);
            k3lp.topMargin = dp(14);
            koren.addView(karta3, k3lp);
        }

        TextView napomena = tv(tvL ? "Računalo ne mora biti upaljeno — aplikacija sama vodi igru."
                : "Aplikacija sama vodi igru — računalo ne mora biti upaljeno.\nU ekipnom načinu mobiteli se spajaju preko poveznice s TV ekrana (npr. http://192.168.1.50:8080/igrac).", tvL ? 11 : 13, MUTED, false);
        napomena.setGravity(Gravity.CENTER);
        napomena.setLineSpacing(0, 1.2f);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        nlp.topMargin = dp(24);
        koren.addView(napomena, nlp);

        setContentView(sv);
        // TV / daljinski: odmah vidljiv fokus na prvoj kartici
        try { if (!karta1.isInTouchMode()) karta1.requestFocus(); } catch (Exception e) { }
    }

    int dp(float v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v * faktor, getResources().getDisplayMetrics()); }

    TextView tv(String tekst, float sp, int boja, boolean bold) {
        TextView t = new TextView(this);
        t.setText(tekst);
        t.setTextSize(sp * faktor);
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

    /** Velika kartica-gumb (radi i s daljinskog upravljača: fokus mijenja boju okvira). */
    View kartica(String naslov, String opis, View.OnClickListener klik) {
        final LinearLayout k = new LinearLayout(this);
        k.setOrientation(LinearLayout.VERTICAL);
        k.setPadding(dp(20), dp(18), dp(20), dp(18));
        k.setBackground(okvir(PANEL, BORDER, 20));
        k.setFocusable(true);
        k.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        k.setLayoutParams(lp);

        TextView t = tv(naslov, 22, TEXT, true);
        k.addView(t);
        TextView o = tv(opis, 15, MUTED, false);
        o.setLineSpacing(0, 1.15f);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(MATCH, WRAP);
        olp.topMargin = dp(6);
        k.addView(o, olp);

        k.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            public void onFocusChange(View v, boolean imaFokus) {
                k.setBackground(okvir(imaFokus ? SEL : PANEL, imaFokus ? GOLD : BORDER, 20));
            }
        });
        k.setOnClickListener(klik);
        return k;
    }
}
