package com.kadir.sartname;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.text.method.LinkMovementMethod;
import android.text.Html;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

public class MainActivity extends Activity {

    private static final int PICK_TARGET = 1, PICK_REF = 2, SAVE_DOC = 3;
    private static final String[] MODELS = {"gemini-3.5-flash", "gemini-2.5-pro", "gemini-2.5-flash", "gemini-3-flash-preview"};
    private static final int NAVY = 0xFF1F3A5F, BLUE = 0xFF1F4E9E, RED = 0xFFC62828, BG = 0xFFF3F5F9, CARD = 0xFFFFFFFF, GREEN = 0xFF2E7D32;

    private Uri targetUri, refUri;
    private String targetName, refName;
    private byte[] result;
    private String resultName;

    private TextView targetLabel, refLabel, status, summary, keyInfo;
    private Button runBtn, downloadBtn;
    private ProgressBar progress;
    private volatile boolean busy;

    // ------------------------------------------------------------------ arayüz

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(NAVY);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        // üst bar
        LinearLayout bar = new LinearLayout(this);
        bar.setBackgroundColor(NAVY);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(18), dp(14), dp(8), dp(14));
        TextView title = new TextView(this);
        title.setText("Şartname Karşılaştır");
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button settings = new Button(this);
        settings.setText("⚙ Ayarlar");
        settings.setAllCaps(false);
        settings.setTextColor(Color.WHITE);
        settings.setBackground(round(0x33FFFFFF, 20));
        settings.setOnClickListener(v -> showSettings());
        bar.addView(settings, new LinearLayout.LayoutParams(-2, dp(40)));
        root.addView(bar);

        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(16), dp(16), dp(24));
        sv.addView(col);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

        targetLabel = pickCard(col, "1", "İçinde düzenleme yapılacak dosya", "Ör. müteahhitten gelen şartname", PICK_TARGET);
        refLabel = pickCard(col, "2", "Örnek alınacak dosya", "Ör. MEKA şartnamesi", PICK_REF);

        TextView legend = new TextView(this);
        legend.setText(Html.fromHtml("Sonuç: ortak ifadeler <b>siyah</b> kalır, örnekte daha iyi olan yerlerde "
                + "<font color='#C62828'><b><strike>eski ifade</strike></b></font> ve yanına "
                + "<font color='#1F4E9E'><b>örnekten gelen</b></font> yazılır; eksik maddeler <font color='#1F4E9E'><b>mavi</b></font> eklenir."));
        legend.setTextSize(13);
        legend.setTextColor(0xFF55606E);
        legend.setPadding(dp(4), dp(6), dp(4), dp(14));
        col.addView(legend);

        keyInfo = new TextView(this);
        keyInfo.setTextSize(13);
        keyInfo.setPadding(dp(4), 0, dp(4), dp(12));
        keyInfo.setOnClickListener(v -> showSettings());
        col.addView(keyInfo);
        refreshKeyInfo();

        runBtn = bigButton("İŞLEMİ YAP", BLUE);
        runBtn.setOnClickListener(v -> start());
        col.addView(runBtn, lp(-1, dp(58), 0, 0));

        progress = new ProgressBar(this);
        progress.setIndeterminate(true);
        progress.setVisibility(View.GONE);
        col.addView(progress, lp(-2, -2, dp(18), 0));
        ((LinearLayout.LayoutParams) progress.getLayoutParams()).gravity = Gravity.CENTER_HORIZONTAL;

        status = new TextView(this);
        status.setTextSize(15);
        status.setTextColor(NAVY);
        status.setGravity(Gravity.CENTER_HORIZONTAL);
        status.setPadding(0, dp(10), 0, dp(4));
        col.addView(status);

        downloadBtn = bigButton("✔ HAZIR — İNDİR", GREEN);
        downloadBtn.setVisibility(View.GONE);
        downloadBtn.setOnClickListener(v -> download());
        col.addView(downloadBtn, lp(-1, dp(58), dp(8), 0));

        summary = new TextView(this);
        summary.setTextSize(13);
        summary.setTextColor(0xFF37414D);
        summary.setPadding(dp(14), dp(12), dp(14), dp(12));
        summary.setBackground(round(CARD, 14));
        summary.setVisibility(View.GONE);
        col.addView(summary, lp(-1, -2, dp(14), 0));

        // Android 15+ içeriği saat/pil çubuğunun altına çizer: üstte ve altta o kadar boşluk bırak
        root.setOnApplyWindowInsetsListener((v, in) -> {
            int l, t, rt, b;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets x = in.getInsets(android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout() | android.view.WindowInsets.Type.ime());
                l = x.left; t = x.top; rt = x.right; b = x.bottom;
            } else {
                l = in.getSystemWindowInsetLeft(); t = in.getSystemWindowInsetTop();
                rt = in.getSystemWindowInsetRight(); b = in.getSystemWindowInsetBottom();
            }
            bar.setPadding(dp(18), dp(14) + t, dp(8), dp(14));
            root.setPadding(l, 0, rt, b);
            return in;
        });
        setContentView(root);
        if (key().isEmpty()) status.setText("Başlamadan önce ⚙ Ayarlar'dan ücretsiz Gemini API anahtarını girin.");
    }

    private TextView pickCard(LinearLayout parent, String num, String head, String hint, int req) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setBackground(round(CARD, 16));
        card.setElevation(dp(2));
        card.setClickable(true);
        card.setOnClickListener(v -> pick(req));

        TextView badge = new TextView(this);
        badge.setText(num);
        badge.setTextColor(Color.WHITE);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setTextSize(18);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(round(req == PICK_TARGET ? NAVY : BLUE, 24));
        card.addView(badge, new LinearLayout.LayoutParams(dp(44), dp(44)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(dp(14), 0, 0, 0);
        TextView h = new TextView(this);
        h.setText(head);
        h.setTextSize(16);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setTextColor(NAVY);
        texts.addView(h);
        TextView sel = new TextView(this);
        sel.setText("📂 Dosya seçmek için dokunun  ·  " + hint);
        sel.setTextSize(13);
        sel.setTextColor(0xFF7A8594);
        sel.setPadding(0, dp(4), 0, 0);
        texts.addView(sel);
        card.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        parent.addView(card, lp(-1, -2, 0, dp(12)));
        return sel;
    }

    private Button bigButton(String text, int color) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(17);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(round(color, 16));
        return b;
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private LinearLayout.LayoutParams lp(int w, int h, int top, int bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = top;
        p.bottomMargin = bottom;
        return p;
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    // ------------------------------------------------------------------ dosya seçimi

    private void pick(int req) {
        if (busy) return;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/msword", "application/octet-stream"});
        try {
            startActivityForResult(i, req);
        } catch (ActivityNotFoundException e) {
            toast("Dosya seçici açılamadı");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri u = data.getData();
        if (req == SAVE_DOC) { writeTo(u); return; }
        String name = displayName(u);
        String low = name.toLowerCase();
        if (!low.endsWith(".docx") && !low.endsWith(".doc")) toast("Uyarı: seçilen dosya Word (.docx/.doc) görünmüyor");
        if (req == PICK_TARGET) { targetUri = u; targetName = name; targetLabel.setText("✅ " + name); targetLabel.setTextColor(GREEN); }
        if (req == PICK_REF) { refUri = u; refName = name; refLabel.setText("✅ " + name); refLabel.setTextColor(GREEN); }
        resetResult();
    }

    private String displayName(Uri u) {
        try (Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) { }
        String s = u.getLastPathSegment();
        return s == null ? "dosya" : s;
    }

    private byte[] readUri(Uri u) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(u)) {
            if (in == null) throw new IllegalStateException("Dosya açılamadı");
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[32768];
            int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            return o.toByteArray();
        }
    }

    // ------------------------------------------------------------------ işlem

    private void resetResult() {
        result = null;
        downloadBtn.setVisibility(View.GONE);
        summary.setVisibility(View.GONE);
        status.setText("");
    }

    private void start() {
        if (busy) return;
        if (targetUri == null) { toast("Önce düzenleme yapılacak dosyayı seçin"); return; }
        if (refUri == null) { toast("Önce örnek alınacak dosyayı seçin"); return; }
        if (key().isEmpty()) { showSettings(); toast("Gemini API anahtarını girin"); return; }
        resetResult();
        busy = true;
        runBtn.setEnabled(false);
        runBtn.setAlpha(0.5f);
        progress.setVisibility(View.VISIBLE);
        final java.util.List<String> apiKeys = keys();
        final String model = model();
        new Thread(() -> {
            try {
                byte[] t = readUri(targetUri);
                byte[] r = readUri(refUri);
                Processor.Output out = Processor.run(t, targetName, r, refName, apiKeys, model,
                        msg -> runOnUiThread(() -> status.setText(msg)));
                runOnUiThread(() -> done(out));
            } catch (Throwable e) {
                String m = e.getMessage() == null ? e.toString() : e.getMessage();
                runOnUiThread(() -> fail(m));
            }
        }).start();
    }

    private void done(Processor.Output out) {
        busy = false;
        result = out.docx;
        resultName = out.fileName;
        progress.setVisibility(View.GONE);
        runBtn.setEnabled(true);
        runBtn.setAlpha(1f);
        status.setText("Hazır: " + out.fileName);
        downloadBtn.setVisibility(View.VISIBLE);
        summary.setText(out.summary);
        summary.setVisibility(View.VISIBLE);
    }

    private void fail(String msg) {
        busy = false;
        progress.setVisibility(View.GONE);
        runBtn.setEnabled(true);
        runBtn.setAlpha(1f);
        status.setText("");
        new AlertDialog.Builder(this).setTitle("İşlem yapılamadı").setMessage(msg).setPositiveButton("Tamam", null).show();
    }

    // ------------------------------------------------------------------ indirme

    private static final String DOCX_MIME = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

    private void download() {
        if (result == null) return;
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Downloads.DISPLAY_NAME, resultName);
                v.put(MediaStore.Downloads.MIME_TYPE, DOCX_MIME);
                v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                Uri u = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (u == null) throw new IllegalStateException("İndirilenler klasörüne yazılamadı");
                writeChecked(u);
                saved(u);
                return;
            } catch (Exception e) {
                toast("İndirilenler'e kaydedilemedi, konum seçin");
            }
        }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(DOCX_MIME);
        i.putExtra(Intent.EXTRA_TITLE, resultName);
        startActivityForResult(i, SAVE_DOC);
    }

    /** "wt": var olan dosyanın üzerine yazılırken eski içerikten artık kalmasın. Yazılan geri okunup karşılaştırılır. */
    private void writeChecked(Uri u) throws Exception {
        try (OutputStream o = getContentResolver().openOutputStream(u, "wt")) {
            if (o == null) throw new IllegalStateException("Dosyaya yazılamadı");
            o.write(result);
        }
        if (!java.util.Arrays.equals(result, readUri(u))) throw new IllegalStateException("Dosya eksik yazıldı");
    }

    private void writeTo(Uri u) {
        if (result == null) { toast("Sonuç artık bellekte değil, işlemi yeniden yapın"); return; }
        try {
            writeChecked(u);
            saved(u);
        } catch (Exception e) {
            toast("Kaydedilemedi: " + e.getMessage());
        }
    }

    private void saved(Uri u) {
        new AlertDialog.Builder(this)
                .setTitle("İndirildi")
                .setMessage(resultName + "\n\nİndirilenler (Download) klasörüne kaydedildi.")
                .setPositiveButton("Aç", (d, w) -> {
                    Intent v = new Intent(Intent.ACTION_VIEW);
                    v.setDataAndType(u, DOCX_MIME);
                    v.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    try { startActivity(v); } catch (ActivityNotFoundException e) { toast("Word açacak uygulama bulunamadı"); }
                })
                .setNeutralButton("Paylaş", (d, w) -> {
                    Intent s = new Intent(Intent.ACTION_SEND);
                    s.setType(DOCX_MIME);
                    s.putExtra(Intent.EXTRA_STREAM, u);
                    s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(s, "Paylaş"));
                })
                .setNegativeButton("Kapat", null)
                .show();
    }

    // ------------------------------------------------------------------ ayarlar

    private SharedPreferences prefs() { return getSharedPreferences("ayarlar", MODE_PRIVATE); }

    private java.util.List<String> keys() {
        String raw = prefs().getString("keys", prefs().getString("key", ""));
        java.util.List<String> l = new java.util.ArrayList<>();
        for (String k : raw.split("[\\s,;]+")) if (k.trim().length() > 10 && !l.contains(k.trim())) l.add(k.trim());
        return l;
    }

    private String key() { return keys().isEmpty() ? "" : keys().get(0); }

    private void refreshKeyInfo() {
        if (keyInfo == null) return;
        int n = keys().size();
        keyInfo.setText(n == 0 ? "🔑 API anahtarı girilmemiş — dokunun" : "🔑 " + n + " API anahtarı kayıtlı  ·  Model: " + model() + "  ·  değiştirmek için dokunun");
        keyInfo.setTextColor(n == 0 ? RED : 0xFF55606E);
    }

    private String model() { return prefs().getString("model", MODELS[0]); }

    private void showSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);

        TextView info = new TextView(this);
        info.setText(Html.fromHtml("Ücretsiz Gemini API anahtarını <a href='https://aistudio.google.com/apikey'>aistudio.google.com/apikey</a> "
                + "adresinden Google hesabınızla alıp buraya yapıştırın.<br><small>Not: Ücretsiz katmanda gönderilen metinler Google tarafından ürün geliştirme için kullanılabilir.</small>"));
        info.setMovementMethod(LinkMovementMethod.getInstance());
        info.setTextSize(14);
        box.addView(info);

        TextView kl = new TextView(this);
        kl.setText("API anahtarları — her satıra bir tane. Birinin kotası dolunca otomatik olarak sıradakine geçilir.");
        kl.setPadding(0, dp(10), 0, 0);
        box.addView(kl);
        EditText k = new EditText(this);
        k.setHint("AIza…\nAIza…");
        k.setSingleLine(false);
        k.setMinLines(3);
        k.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        k.setText(android.text.TextUtils.join("\n", keys()));
        box.addView(k, lp(-1, -2, dp(10), 0));

        TextView ml = new TextView(this);
        ml.setText("Model");
        ml.setPadding(0, dp(12), 0, 0);
        box.addView(ml);
        Spinner sp = new Spinner(this);
        String[] labels = {"Gemini 3.5 Flash (önerilen, hızlı)", "Gemini 2.5 Pro (daha dikkatli, yavaş)", "Gemini 2.5 Flash", "Gemini 3 Flash (önizleme)"};
        sp.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, labels));
        for (int i = 0; i < MODELS.length; i++) if (MODELS[i].equals(model())) sp.setSelection(i);
        box.addView(sp);

        new AlertDialog.Builder(this)
                .setTitle("Ayarlar")
                .setView(box)
                .setPositiveButton("Kaydet", (d, w) -> {
                    prefs().edit().putString("keys", k.getText().toString().trim()).remove("key")
                            .putString("model", MODELS[sp.getSelectedItemPosition()]).apply();
                    if (!key().isEmpty() && !busy) status.setText("");
                    refreshKeyInfo();
                    toast(keys().size() + " anahtar kaydedildi");
                })
                .setNegativeButton("Vazgeç", null)
                .show();
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
}
