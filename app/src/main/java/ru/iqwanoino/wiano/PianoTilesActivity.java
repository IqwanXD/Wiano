package ru.iqwanoino.wiano;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.Toast;

public class PianoTilesActivity extends Activity {

    static final int REQ_PICK = 701, REQ_HISTORY = 702;
    static final int DEFAULT_COLOR = 0xFF5CFFD0;   // mint, sesuai tampilan awal (tombol MAIN dan TILES)
    PianoView view;
    SharedPreferences prefs;
    boolean pickForPlay;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        edgeToEdge(w);
        applyBars(w, false);   // awal: menu gelap, ikon bar terang

        prefs = getSharedPreferences("pianotiles", MODE_PRIVATE);
        view = new PianoView(this);
        setContentView(view);
        view.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                readInsets(insets);
                return insets;
            }
        });

        view.setSpeed(prefs.getInt("speed", 1));
        applyOptions();
        String s = prefs.getString("song", null);
        if (s != null) view.setSong(Uri.parse(s), prefs.getString("songName", "Lagu"));
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyPrefs();   // tema/warna mungkin baru diubah di SettingsActivity
    }

    /** Terapkan tema (gelap/terang) dan warna (dinamis atau pilihan sendiri) ke view dan bar sistem. */
    void applyPrefs() {
        boolean dark = prefs.getBoolean("dark", true);
        view.setPalette(dark, accentColor(this, prefs));
        applyOptions();
        int bg = dark ? PianoView.DARK_BG : PianoView.LIGHT_BG;
        getWindow().setBackgroundDrawable(new ColorDrawable(bg));
        applyBars(getWindow(), !dark);
    }

    void applyOptions() {
        view.setOptions(prefs.getBoolean("ai", false), prefs.getBoolean("longNote", false),
                prefs.getInt("cols", PianoView.DEFAULT_COLS));
    }

    /** Warna aksen: warna sistem (Android 12+) bila warna dinamis aktif, selain itu pilihan pengguna. */
    static int accentColor(Context ctx, SharedPreferences prefs) {
        boolean dark = prefs.getBoolean("dark", true);
        if (prefs.getBoolean("dynamic", false) && Build.VERSION.SDK_INT >= 31) {
            return ctx.getResources().getColor(dark ? android.R.color.system_accent1_200 : android.R.color.system_accent1_600);
        }
        return prefs.getInt("color", DEFAULT_COLOR);
    }

    void openSettings() {
        startActivity(new Intent(this, SettingsActivity.class));
    }

    /**
     * Gambar sampai ke belakang status bar dan navigation bar, tanpa scrim.
     * Android 10+ (API 29) mematikan lapisan kontras sistem supaya bar benar-benar transparan.
     */
    static void edgeToEdge(Window w) {
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(lp);
        }
        if (Build.VERSION.SDK_INT >= 29) {
            w.setNavigationBarContrastEnforced(false);   // tanpa scrim navigation bar
            w.setStatusBarContrastEnforced(false);       // tanpa scrim status bar
        }
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
        } else {
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    /** lightBg = latar di belakang bar terang, jadi ikon bar dibuat gelap. */
    static void applyBars(Window w, boolean lightBg) {
        View d = w.getDecorView();
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = d.getWindowInsetsController();
            if (c != null) {
                int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                c.setSystemBarsAppearance(lightBg ? light : 0, light);
            }
            return;
        }
        int light = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                | (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
        int f = d.getSystemUiVisibility();
        d.setSystemUiVisibility(lightBg ? (f | light) : (f & ~light));
    }

    /** Ambil tinggi status bar dan navigation bar, lalu kirim ke view untuk tata letak. */
    void readInsets(WindowInsets ins) {
        int top, bottom;
        if (Build.VERSION.SDK_INT >= 30) {
            Insets i = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            top = i.top;
            bottom = i.bottom;
        } else {
            top = ins.getSystemWindowInsetTop();
            bottom = ins.getSystemWindowInsetBottom();
        }
        view.setInsets(top, bottom);
    }

    void pickSong(boolean play) {
        pickForPlay = play;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("audio/*");
        startActivityForResult(i, REQ_PICK);
    }

    void openHistory() {
        startActivityForResult(new Intent(this, HistoryActivity.class), REQ_HISTORY);
    }

    /** Riwayat: putar ulang lagu yang dipilih. Chart masih di memori, jadi tidak dianalisis ulang. */
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_HISTORY) {
            if (resultCode == RESULT_OK && data != null) {
                String u = data.getStringExtra(HistoryActivity.EXTRA_URI);
                if (u != null && u.length() > 0) {
                    int sp = data.getIntExtra(HistoryActivity.EXTRA_SPEED, 1);
                    saveSpeed(sp);
                    view.setSong(Uri.parse(u), data.getStringExtra(HistoryActivity.EXTRA_NAME));
                    view.setSpeed(sp);
                    view.startGame();
                }
            }
            return;
        }
        if (requestCode == REQ_PICK && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri u = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception e) { }
            String name = displayName(u);
            prefs.edit().putString("song", u.toString()).putString("songName", name).apply();
            view.setSong(u, name);
            if (pickForPlay) {
                pickForPlay = false;
                view.startGame();
            }
        } else {
            pickForPlay = false;
        }
    }

    String displayName(Uri u) {
        String name = "Lagu";
        Cursor c = null;
        try {
            c = getContentResolver().query(u, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) name = c.getString(idx);
            }
        } catch (Exception e) {
        } finally {
            if (c != null) c.close();
        }
        return name;
    }

    /** Simpan satu permainan ke riwayat (dipanggil dari PianoView saat permainan berakhir). */
    void saveHistory(String uri, String name, int speed, int score, int totalNotes) {
        if (uri == null || uri.length() == 0) return;
        History.add(prefs, uri, name, speed, score, totalNotes);
    }

    void saveSpeed(int i) {
        prefs.edit().putInt("speed", i).apply();
    }

    /** Dipanggil saat permainan berakhir. Minta nama sekali, lalu kirim skor ke leaderboard. */
    void submitScore(final int score, final String song, final String speed) {
        if (!Leaderboard.configured() || score <= 0) return;
        String name = prefs.getString("name", null);
        if (name != null) {
            sendScore(name, score, song, speed);
            return;
        }
        final EditText et = new EditText(this);
        et.setText("Pemain");
        et.setSingleLine(true);
        new AlertDialog.Builder(this)
                .setTitle("Nama di leaderboard")
                .setView(et)
                .setCancelable(false)
                .setPositiveButton("SIMPAN", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        String n = et.getText().toString().trim();
                        if (n.length() == 0) n = "Pemain";
                        prefs.edit().putString("name", n).apply();
                        sendScore(n, score, song, speed);
                    }
                })
                .show();
    }

    void sendScore(final String name, final int score, final String song, final String speed) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    Leaderboard.submit(name, score, song, speed);
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            Toast.makeText(PianoTilesActivity.this, "Skor gagal dikirim", Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            }
        }).start();
    }

    @Override
    public void onBackPressed() {
        if (!view.onBack()) finish();
    }

    @Override
    protected void onPause() {
        super.onPause();
        view.hostPause();
    }

    @Override
    protected void onDestroy() {
        if (view != null) view.release();
        super.onDestroy();
    }
}
