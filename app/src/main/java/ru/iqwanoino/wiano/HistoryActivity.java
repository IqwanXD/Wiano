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
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/**
 * Riwayat permainan: judul besar yang mengecil saat di-scroll dengan tombol kembali,
 * lalu daftar lagu dengan skor dan bintang. Ketuk satu baris untuk main lagi
 * (chart sudah ada di memori, jadi tidak dianalisis ulang).
 */
public class HistoryActivity extends Activity {

    static final String EXTRA_URI = "uri", EXTRA_NAME = "name", EXTRA_SPEED = "speed";
    private static final float END_SCALE = 18f / 34f;
    private static final String KEY_SCROLL = "scrollY";

    private SharedPreferences p;
    private Typeface font;
    private float density;
    private boolean dark;
    private int bg, surface, on, onVar, outline, primary, onPrimary, ripple;

    private int expandedH, collapsedH, maxScroll, lastY, topInset, bottomInset;
    private FrameLayout header;
    private ImageView backBtn;
    private TextView title;
    private LinearLayout col;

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
        buildScreen(state == null ? 0 : state.getInt(KEY_SCROLL, 0));
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(KEY_SCROLL, lastY);
    }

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

    private void buildScreen(final int restoreY) {
        computeHeights();

        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), expandedH, dp(16), dp(24) + bottomInset);

        ArrayList<History.Entry> list = History.list(p);
        if (list.isEmpty()) {
            TextView empty = text("Belum ada permainan. Mainkan lagu untuk melihat riwayat di sini.", 15, onVar, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(16), dp(32), dp(16), 0);
            col.addView(empty);
        } else {
            SimpleDateFormat fmt = new SimpleDateFormat("d MMM yyyy, HH:mm", new Locale("id", "ID"));
            for (History.Entry e : list) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.topMargin = dp(8);
                col.addView(row(e, fmt.format(new Date(e.time))), lp);
            }
        }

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

    /** Satu baris riwayat: nama lagu dan mode di kiri, skor, skill, dan bintang di kanan. */
    private LinearLayout row(final History.Entry e, String when) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(surface);
        shape.setCornerRadius(dp(24));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple), shape, null));
        row.setClickable(true);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(text(e.name, 16, on, true));
        TextView sub = text(e.speed >= 0 && e.speed < 3 ? SPEED[e.speed] + "  •  " + when : when, 13, onVar, false);
        left.addView(sub);
        row.addView(left, new LinearLayout.LayoutParams(0, -2, 1f));

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.END);
        right.addView(text(String.valueOf(e.score), 20, on, true));
        TextView skill = text(e.skill + "% skill", 12, onVar, false);
        skill.setGravity(Gravity.END);
        right.addView(skill);
        StringBuilder stars = new StringBuilder();
        for (int i = 0; i < 3; i++) stars.append(i < e.stars ? "★" : "☆");
        TextView st = text(stars.toString(), 16, primary, false);
        st.setGravity(Gravity.END);
        right.addView(st);
        row.addView(right, new LinearLayout.LayoutParams(-2, -2));

        row.setOnClickListener(v -> {
            Intent data = new Intent();
            data.putExtra(EXTRA_URI, e.uri);
            data.putExtra(EXTRA_NAME, e.name);
            data.putExtra(EXTRA_SPEED, e.speed);
            setResult(RESULT_OK, data);
            finish();
        });
        return row;
    }

    private static final String[] SPEED = {"EASY", "MEDIUM", "HARD"};

    private static int[] systemInsets(WindowInsets ins) {
        if (Build.VERSION.SDK_INT >= 30) {
            Insets i = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            return new int[]{i.top, i.bottom};
        }
        return new int[]{ins.getSystemWindowInsetTop(), ins.getSystemWindowInsetBottom()};
    }

    private void computeHeights() {
        expandedH = topInset + dp(176);
        collapsedH = topInset + dp(56);
        maxScroll = expandedH - collapsedH;
    }

    private void applyInsets() {
        computeHeights();
        if (col != null) col.setPadding(dp(16), expandedH, dp(16), dp(24) + bottomInset);
        if (backBtn != null) {
            FrameLayout.LayoutParams bl = (FrameLayout.LayoutParams) backBtn.getLayoutParams();
            bl.topMargin = topInset + (dp(56) - dp(48)) / 2;
            backBtn.setLayoutParams(bl);
        }
        if (header != null) collapse(lastY);
    }

    /** Header: tombol kembali (ic_back) dan judul "History" yang mengecil saat scroll. */
    private FrameLayout buildHeader() {
        FrameLayout h = new FrameLayout(this);
        h.setBackgroundColor(bg);

        ImageView back = new ImageView(this);
        back.setScaleType(ImageView.ScaleType.CENTER);
        Drawable icon = getDrawable(R.drawable.ic_back).mutate();
        icon.setTint(on);
        back.setImageDrawable(icon);
        RippleDrawable br = new RippleDrawable(ColorStateList.valueOf(ripple), null, new ColorDrawable(Color.WHITE));
        br.setRadius(dp(20));
        back.setBackground(br);
        back.setClickable(true);
        back.setOnClickListener(v -> finish());
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP | Gravity.START);
        bl.topMargin = (collapsedH - dp(48)) / 2;
        bl.leftMargin = dp(4);
        h.addView(back, bl);
        backBtn = back;

        title = text("History", 34, on, true);
        title.setLetterSpacing(-0.02f);
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        tl.leftMargin = dp(16);
        h.addView(title, tl);

        h.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> collapse(lastY));
        return h;
    }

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
