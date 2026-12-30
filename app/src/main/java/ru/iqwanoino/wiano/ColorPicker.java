package ru.iqwanoino.wiano;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Pemilih warna aksen: roda hue + bar saturasi/nilai (InoHuePicker, InoSaturationValuePicker),
 * kolom kode hex, dan tombol Batal/Terapkan. Tampil di tengah dengan latar redup.
 */
final class ColorPicker {

    interface Callback {
        /** Dipanggil hanya saat Terapkan ditekan. */
        void onApply(int argb);
    }

    private ColorPicker() { }

    static void show(final Activity act, int initial, final boolean dark, final Callback cb) {
        final float density = act.getResources().getDisplayMetrics().density;
        final int txt = dark ? PianoView.DARK_TXT : PianoView.LIGHT_TXT;
        final int txtVar = dark ? PianoView.DARK_TXT_VAR : PianoView.LIGHT_TXT_VAR;
        final int cardColor = dark ? PianoView.DARK_CARD : PianoView.LIGHT_CARD;
        final float[] hsv = new float[3];
        Color.colorToHSV(initial, hsv);

        final Dialog d = new Dialog(act, android.R.style.Theme_Translucent_NoTitleBar);
        Window w = d.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setDimAmount(0.32f);

        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        int side = dp(density, 24);
        col.setPadding(side, side, side, dp(density, 20));

        TextView title = text(act, "Warna aksen", 22, txt, true, density);
        col.addView(title);
        TextView sub = text(act, "Warna ini dipakai sebagai aksen aplikasi.", 14, txtVar, false, density);
        sub.setPadding(0, dp(density, 4), 0, 0);
        col.addView(sub);

        // pratinjau + kode hex
        final View dot = new View(act);
        final LinearLayout preview = new LinearLayout(act);
        preview.setGravity(Gravity.CENTER_VERTICAL);
        preview.addView(dot, new LinearLayout.LayoutParams(dp(density, 40), dp(density, 40)));
        final EditText hex = new EditText(act);
        hex.setSingleLine(true);
        hex.setTextColor(txt);
        hex.setHintTextColor(txtVar);
        hex.setText(hex(initial));
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(0, -2, 1f);
        hl.leftMargin = dp(density, 16);
        preview.addView(hex, hl);
        col.addView(preview, lp(-1, -2, dp(density, 20)));

        final InoSaturationValuePicker value = new InoSaturationValuePicker(act);
        final InoHuePicker hue = new InoHuePicker(act);
        final boolean[] syncing = {false};

        final GradientDrawable applyShape = new GradientDrawable();
        applyShape.setCornerRadius(dp(density, 24));
        final TextView apply = new TextView(act);
        apply.setText("Terapkan");
        apply.setTextSize(15);
        apply.setTypeface(apply.getTypeface(), android.graphics.Typeface.BOLD);
        apply.setGravity(Gravity.CENTER);
        apply.setPadding(dp(density, 24), 0, dp(density, 24), 0);
        apply.setClickable(true);
        apply.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33000000), applyShape, null));

        Runnable refresh = new Runnable() {
            public void run() {
                int c = Color.HSVToColor(hsv);
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(c);
                dot.setBackground(g);
                applyShape.setColor(c);
                apply.setTextColor(luminance(c) > 0.55f ? 0xFF1D1B20 : 0xFFFFFFFF);
                syncing[0] = true;
                hex.setText(hex(c));
                hex.setSelection(hex.getText().length());
                syncing[0] = false;
            }
        };

        hue.setOnColorChangedListener(new InoHuePicker.OnColorChangedListener() {
            public void onColorChanged(float h, float s) {
                hsv[0] = h;
                hsv[1] = s;
                value.updateHueAndSaturation(h, s);
                refresh.run();
            }
        });
        value.setOnValueModifierListener(new InoSaturationValuePicker.OnValueModifierListener() {
            public void onValueChanged(float v) {
                hsv[2] = v;
                refresh.run();
            }
        });
        hex.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                if (syncing[0]) return;
                Integer parsed = parseHex(s.toString());
                if (parsed == null) return;
                Color.colorToHSV(parsed, hsv);
                hue.setHueAndSaturation(hsv[0], hsv[1]);
                value.updateHueAndSaturation(hsv[0], hsv[1]);
                value.setValue(hsv[2]);
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(parsed);
                dot.setBackground(g);
                applyShape.setColor(parsed);
                apply.setTextColor(luminance(parsed) > 0.55f ? 0xFF1D1B20 : 0xFFFFFFFF);
            }
        });

        hue.setHueAndSaturation(hsv[0], hsv[1]);
        value.updateHueAndSaturation(hsv[0], hsv[1]);
        value.setValue(hsv[2]);
        refresh.run();

        col.addView(hue, lp(-1, dp(density, 240), dp(density, 20)));
        col.addView(value, lp(-1, dp(density, 56), dp(density, 12)));

        LinearLayout row = new LinearLayout(act);
        row.setGravity(Gravity.END);
        TextView cancel = button(act, "Batal", txt, 0, density);
        cancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); }
        });
        row.addView(cancel, new LinearLayout.LayoutParams(-2, dp(density, 48)));
        apply.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                cb.onApply(Color.HSVToColor(hsv));
                d.dismiss();
            }
        });
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-2, dp(density, 48));
        al.leftMargin = dp(density, 8);
        row.addView(apply, al);
        col.addView(row, lp(-1, -2, dp(density, 24)));

        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(cardColor);
        cardBg.setCornerRadius(dp(density, 28));
        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(cardBg);
        card.setClickable(true);   // sentuhan di kartu tidak menutup dialog
        card.addView(col);

        int screen = act.getResources().getDisplayMetrics().widthPixels;
        int cardW = Math.min(dp(density, 360), screen - dp(density, 48));
        FrameLayout frame = new FrameLayout(act);
        frame.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); }   // ketuk latar redup = batal
        });
        frame.addView(card, new FrameLayout.LayoutParams(cardW, -2, Gravity.CENTER));

        d.setContentView(frame);
        d.setCancelable(true);
        d.show();
    }

    static float luminance(int c) {
        return (0.2126f * Color.red(c) + 0.7152f * Color.green(c) + 0.0722f * Color.blue(c)) / 255f;
    }

    /** #RRGGBB atau RRGGBB (huruf besar/kecil). Null bila tidak valid. */
    static Integer parseHex(String s) {
        String t = s.trim();
        if (t.startsWith("#")) t = t.substring(1);
        if (!t.matches("[0-9a-fA-F]{6}")) return null;
        return 0xFF000000 | Integer.parseInt(t, 16);
    }

    static String hex(int argb) {
        return String.format("#%06X", 0xFFFFFF & argb);
    }

    private static TextView text(Activity act, String s, float sp, int color, boolean bold, float density) {
        TextView t = new TextView(act);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        return t;
    }

    /** Tombol pil. fill 0 = tanpa latar (Batal), selain itu terisi (Terapkan). */
    private static TextView button(Activity act, String label, int textColor, int fill, float density) {
        TextView t = new TextView(act);
        t.setText(label);
        t.setTextSize(15);
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        t.setTextColor(textColor);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(density, 24), 0, dp(density, 24), 0);
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(density, 24));
        shape.setColor(fill == 0 ? Color.TRANSPARENT : fill);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33000000 | (textColor & 0xFFFFFF)), shape, null));
        t.setClickable(true);
        return t;
    }

    private static LinearLayout.LayoutParams lp(int w, int h, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = top;
        return p;
    }

    private static int dp(float density, int v) {
        return Math.round(v * density);
    }
}
