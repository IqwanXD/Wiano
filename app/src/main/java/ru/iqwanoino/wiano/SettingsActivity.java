package ru.iqwanoino.wiano;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Pengaturan: judul besar yang mengecil saat di-scroll dengan tombol kembali (ic_back),
 * kartu berisi MaterialSwitch (tema gelap/terang, warna dinamis), baris pemilih warna,
 * lalu tautan Discord, GitHub, Telegram, dan footer di paling bawah.
 */
public class SettingsActivity extends Activity {

    static final String URL_DISCORD = "https://discord.gg/u7QPpQD7QC";
    static final String URL_GITHUB = "https://github.com/IqwanXD/";
    static final String URL_TELEGRAM = "https://t.me/IqwanoINO/";

    private static final float END_SCALE = 18f / 34f;   // judul 34sp mengecil jadi 18sp
    private static final String KEY_SCROLL = "scrollY";
    private static final long REBUILD_DELAY_MS = 140;   // beri waktu saklar selesai bergeser

    private interface Toggle { void onToggle(boolean on); }

    private SharedPreferences p;
    private Typeface font;
    private float density;

    // warna tema (dihitung dari prefs)
    private boolean dark;
    private int bg, surface, on, onVar, outline, primary, onPrimary, ripple;

    private int expandedH, collapsedH, maxScroll, lastY, topInset, bottomInset;
    private FrameLayout rootFrame, header;
    private ImageView backBtn;
    private TextView title;
    private LinearLayout col;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable rebuildRunnable = new Runnable() {
        public void run() {
            if (!isFinishing()) recreate();
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        p = getSharedPreferences("pianotiles", MODE_PRIVATE);
        density = getResources().getDisplayMetrics().density;
        try { font = Typeface.createFromAsset(getAssets(), "me.ttf"); }
        catch (Exception e) { font = null; }
        loadColors();
        PianoTilesActivity.edgeToEdge(getWindow());
        PianoTilesActivity.applyBars(getWindow(), !dark);
        getWindow().setBackgroundDrawable(new ColorDrawable(bg));
        int restoreY = state == null ? 0 : state.getInt(KEY_SCROLL, 0);
        buildScreen(restoreY);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(KEY_SCROLL, lastY);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(rebuildRunnable);
        super.onDestroy();
    }

    /** Ambil warna dari prefs: tema gelap/terang, warna dinamis atau pilihan sendiri. */
    private void loadColors() {
        dark = p.getBoolean("dark", true);
        bg = dark ? PianoView.DARK_BG : PianoView.LIGHT_BG;
        surface = dark ? PianoView.DARK_CARD : PianoView.LIGHT_CARD;
        on = dark ? PianoView.DARK_TXT : PianoView.LIGHT_TXT;
        onVar = dark ? PianoView.DARK_TXT_VAR : PianoView.LIGHT_TXT_VAR;
        outline = dark ? 0xFF938F99 : 0xFF79747E;
        primary = PianoTilesActivity.accentColor(this, p);
        onPrimary = luminance(primary) > 0.55f ? 0xFF1D1B20 : 0xFFFFFFFF;
        ripple = 0x1F000000 | (on & 0xFFFFFF);
    }

    /** Dibangun ulang setelah tema/warna berubah (activity di-recreate, scroll dipulihkan). */
    private void buildScreen(final int restoreY) {
        computeHeights(0);

        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), expandedH, dp(16), dp(24));

        addBlock(section("Tampilan"));
        addBlock(card(
                switchRow("Tema gelap", "Palet gelap aktif", "Palet terang aktif", dark, on -> {
                    p.edit().putBoolean("dark", on).apply();
                    rebuildLater();
                }),
                switchRow("Warna dinamis", "Mengikuti warna sistem", "Pilihan warna sendiri",
                        p.getBoolean("dynamic", false), on -> {
                            if (on && Build.VERSION.SDK_INT < 31) {
                                Toast.makeText(this, "Butuh Android 12 ke atas", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            p.edit().putBoolean("dynamic", on).apply();
                            rebuildLater();
                        }),
                colorRow()));

        addBlock(section("Permainan"));
        addBlock(card(
                switchRow("Main otomatis (AI)", "AI lokal yang memainkan, skor tidak disimpan",
                        "Kamu yang bermain", p.getBoolean("ai", false),
                        on -> p.edit().putBoolean("ai", on).apply()),
                switchRow("Long not", "Ada not yang harus ditahan", "Semua not cukup diketuk",
                        p.getBoolean("longNote", false),
                        on -> p.edit().putBoolean("longNote", on).apply()),
                columnRow()));

        addBlock(section("Tautan terkait"));
        addBlock(card(
                linkRow(R.drawable.ic_discord, "Discord", URL_DISCORD),
                linkRow(R.drawable.ic_github, "GitHub", URL_GITHUB),
                linkRow(R.drawable.ic_telegram, "Telegram", URL_TELEGRAM)));

        TextView footer = text("by IqwanoINO", 13, onVar, false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(32), 0, 0);
        addBlock(footer);

        final ScrollView sv = new ScrollView(this) {
            @Override
            protected void onScrollChanged(int l, int t, int oldl, int oldt) {
                super.onScrollChanged(l, t, oldl, oldt);
                collapse(t);
            }
        };
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.addView(col);

        header = buildHeader();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(bg);
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        root.addView(header, new FrameLayout.LayoutParams(-1, expandedH, Gravity.TOP));
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            int[] sys = systemInsets(ins);
            topInset = sys[0];
            bottomInset = sys[1];
            applyInsets();
            return ins;
        });

        rootFrame = root;
        setContentView(root);
        collapse(restoreY);

        if (restoreY > 0) {
            sv.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                public boolean onPreDraw() {
                    sv.getViewTreeObserver().removeOnPreDrawListener(this);
                    sv.scrollTo(0, restoreY);
                    collapse(restoreY);
                    return true;
                }
            });
        }
    }

    private void rebuildLater() {
        handler.removeCallbacks(rebuildRunnable);
        handler.postDelayed(rebuildRunnable, REBUILD_DELAY_MS);
    }

    private static int[] systemInsets(WindowInsets ins) {
        if (Build.VERSION.SDK_INT >= 30) {
            Insets i = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            return new int[]{i.top, i.bottom};
        }
        return new int[]{ins.getSystemWindowInsetTop(), ins.getSystemWindowInsetBottom()};
    }

    private void computeHeights(int unused) {
        expandedH = topInset + dp(176);
        collapsedH = topInset + dp(56);
        maxScroll = expandedH - collapsedH;
    }

    private void applyInsets() {
        computeHeights(0);
        if (col != null) col.setPadding(dp(16), expandedH, dp(16), bottomInset + dp(24));
        if (backBtn != null) {
            FrameLayout.LayoutParams bl = (FrameLayout.LayoutParams) backBtn.getLayoutParams();
            bl.topMargin = topInset + (dp(56) - dp(48)) / 2;
            backBtn.setLayoutParams(bl);
        }
        if (header != null) collapse(lastY);
    }

    /** Header: tombol kembali (ic_back) dan judul yang dianimasikan saat scroll. */
    private FrameLayout buildHeader() {
        FrameLayout h = new FrameLayout(this);
        h.setBackgroundColor(bg);

        ImageView back = new ImageView(this);
        back.setScaleType(ImageView.ScaleType.CENTER);
        Drawable icon = getDrawable(R.drawable.ic_back).mutate();
        icon.setTint(on);
        back.setImageDrawable(icon);
        RippleDrawable br = new RippleDrawable(ColorStateList.valueOf(ripple), null,
                new ColorDrawable(Color.WHITE));
        br.setRadius(dp(20));
        back.setBackground(br);
        back.setClickable(true);
        back.setOnClickListener(v -> finish());
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(dp(48), dp(48),
                Gravity.TOP | Gravity.START);
        bl.topMargin = (collapsedH - dp(48)) / 2;
        bl.leftMargin = dp(4);
        h.addView(back, bl);
        backBtn = back;

        title = text("Pengaturan", 34, on, true);
        title.setLetterSpacing(-0.02f);
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        tl.leftMargin = dp(16);
        h.addView(title, tl);

        h.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> collapse(lastY));
        return h;
    }

    /** Dipanggil setiap scroll. scrollY = jarak konten yang sudah di-scroll. */
    private void collapse(int scrollY) {
        if (header == null || title == null) return;
        lastY = scrollY;
        float prog = Math.max(0f, Math.min(1f, scrollY / (float) maxScroll));

        int h = Math.max(collapsedH, expandedH - scrollY);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) header.getLayoutParams();
        if (lp.height != h) {
            lp.height = h;
            header.setLayoutParams(lp);
        }

        float th = title.getHeight();
        if (th == 0) {
            title.measure(0, 0);
            th = title.getMeasuredHeight();
        }
        float s = 1f + (END_SCALE - 1f) * prog;
        float topExpanded = expandedH - dp(16) - th;
        float topCollapsed = topInset + (dp(56) - th * END_SCALE) / 2f;

        title.setPivotX(0f);
        title.setPivotY(0f);
        title.setScaleX(s);
        title.setScaleY(s);
        title.setTranslationX(dp(48) * prog);
        title.setTranslationY(topExpanded + (topCollapsed - topExpanded) * prog);
    }

    // ------------------------------------------------------------ bagian & kartu

    private TextView section(String label) {
        TextView t = text(label, 14, primary, true);
        t.setPadding(dp(8), dp(20), dp(8), dp(4));
        return t;
    }

    private void addBlock(View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        col.addView(v, lp);
    }

    /** Kartu berisi baris. Di-clip ke outline-nya sendiri supaya ripple ikut melengkung. */
    private LinearLayout card(View... rows) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bgShape = new GradientDrawable();
        bgShape.setColor(surface);
        bgShape.setCornerRadius(dp(24));
        c.setBackground(bgShape);
        c.setClipToOutline(true);
        for (int i = 0; i < rows.length; i++) {
            c.addView(rows[i], new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (i < rows.length - 1) c.addView(divider(), dividerParams());
        }
        return c;
    }

    /** Baris dengan MaterialSwitch. Saklar hanya tampilan; baris yang menangani ketukan. */
    private LinearLayout switchRow(String label, final String onText, final String offText, boolean checked,
                                   final Toggle toggle) {
        final LinearLayout row = baseRow();
        final TextView sub = text(checked ? onText : offText, 13, onVar, false);
        final MaterialSwitch sw = new MaterialSwitch(this);
        sw.setEnabled(false);
        sw.setFocusable(false);
        sw.setActiveColor(primary);
        sw.setInactiveColor(Color.TRANSPARENT);
        sw.setStrokeActiveColor(primary);
        sw.setStrokeInactiveColor(outline);
        sw.setThumbActiveColor(onPrimary);
        sw.setThumbInactiveColor(outline);
        sw.setCheckedImmediate(checked);

        row.addView(textColumn(text(label, 16, on, false), sub),
                new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(sw, new LinearLayout.LayoutParams(dp(54), dp(42)));

        row.setOnClickListener(v -> {
            boolean next = !sw.isChecked();
            sw.setChecked(next);
            sub.setText(next ? onText : offText);
            toggle.onToggle(next);
        });
        return row;
    }

    /** Baris "Warna aksen": ketuk untuk membuka pemilih warna. */
    private LinearLayout colorRow() {
        final LinearLayout row = baseRow();
        boolean dyn = p.getBoolean("dynamic", false);
        TextView sub = text(dyn && Build.VERSION.SDK_INT >= 31 ? "Mengikuti warna sistem" : ColorPicker.hex(primary),
                13, onVar, false);
        row.addView(textColumn(text("Warna aksen", 16, on, false), sub),
                new LinearLayout.LayoutParams(0, -2, 1f));

        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(primary);
        View dotView = new View(this);
        dotView.setBackground(dot);
        row.addView(dotView, new LinearLayout.LayoutParams(dp(28), dp(28)));

        row.setOnClickListener(v -> ColorPicker.show(this, primary, dark, color -> {
            p.edit().putBoolean("dynamic", false).putInt("color", color).apply();
            rebuildLater();
        }));
        return row;
    }

    /** Seekbar jumlah kolom 2..6 (SeekBar mulai dari 0, jadi digeser). */
    private LinearLayout columnRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        int cols = Math.max(PianoView.MIN_COLS, Math.min(PianoView.MAX_COLS,
                p.getInt("cols", PianoView.DEFAULT_COLS)));
        final TextView sub = text(cols + " kolom", 13, onVar, false);
        row.addView(textColumn(text("Lebar kolom", 16, on, false), sub));

        SeekBar bar = new SeekBar(this);
        bar.setMax(PianoView.MAX_COLS - PianoView.MIN_COLS);
        bar.setProgress(cols - PianoView.MIN_COLS);
        bar.setProgressTintList(ColorStateList.valueOf(primary));
        bar.setThumbTintList(ColorStateList.valueOf(primary));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(outline));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int value, boolean fromUser) {
                int n = value + PianoView.MIN_COLS;
                sub.setText(n + " kolom");
                p.edit().putInt("cols", n).apply();
            }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { }
        });
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, dp(36));
        bl.topMargin = dp(8);
        row.addView(bar, bl);
        return row;
    }

    /** Tautan ke situs terkait: ikon, nama, dan membuka browser. */
    private LinearLayout linkRow(int icon, String label, final String url) {
        LinearLayout row = baseRow();
        ImageView iv = new ImageView(this);
        Drawable d = getDrawable(icon).mutate();
        d.setTint(onVar);
        iv.setImageDrawable(d);
        row.addView(iv, new LinearLayout.LayoutParams(dp(26), dp(26)));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
        tl.leftMargin = dp(20);
        row.addView(text(label, 16, on, false), tl);
        row.setOnClickListener(v -> openUrl(url));
        return row;
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, "Tidak ada aplikasi untuk membuka tautan", Toast.LENGTH_SHORT).show();
        }
    }

    /** Dasar baris yang bisa diketuk: ripple memenuhi lebar dan tinggi baris. */
    private LinearLayout baseRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple), null,
                new ColorDrawable(Color.WHITE)));
        row.setClickable(true);
        return row;
    }

    private LinearLayout textColumn(TextView top, TextView bottom) {
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(top);
        texts.addView(bottom);
        return texts;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor((0x40 << 24) | (outline & 0xFFFFFF));
        return v;
    }

    private LinearLayout.LayoutParams dividerParams() {
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
        dl.leftMargin = dp(16);
        dl.rightMargin = dp(16);
        return dl;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(font != null ? font : Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL);
        return t;
    }

    private int dp(int v) {
        return Math.round(v * density);
    }

    private static float luminance(int c) {
        return (0.2126f * Color.red(c) + 0.7152f * Color.green(c) + 0.0722f * Color.blue(c)) / 255f;
    }
}
