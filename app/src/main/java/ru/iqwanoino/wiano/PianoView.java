package ru.iqwanoino.wiano;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import java.util.ArrayList;

public class PianoView extends SurfaceView implements SurfaceHolder.Callback, Runnable {

    static final int ST_MENU = 0, ST_SONGS = 1, ST_LOADING = 3,
            ST_PLAY = 4, ST_PAUSE = 5, ST_OVER = 6, ST_DONE = 7, ST_COUNT = 8;
    static final long COUNT_MS = 3000;                        // hitung mundur 3-2-1 sebelum musik
    static final int MIN_COLS = 2, MAX_COLS = 6, DEFAULT_COLS = 4;
    static final int NONE = -2, AI = -1;                      // pemegang not panjang (>= 0 = id jari)
    static final int BOLT_EVERY = 7;                          // petir tiap 7x PERFECT beruntun
    static final int BOLT_FRAMES = 26, SPARKS = 160;
    static final String[] SPEED_NAMES = {"EASY", "MEDIUM", "HARD"};
    static final float[] SPEED_LOOK = {1.9f, 1.5f, 1.2f};    // detik yang terlihat (kecil = cepat)
    static final float HIT_WIN = 0.4f;                       // toleransi tap (detik), sama semua mode

    // Palet tema gelap (default) dan terang. Dihitung ulang di refreshPalette().
    static final int DARK_BG = 0xFF0F0D13, DARK_CARD = 0xFF2B2930, DARK_CHIP = 0xFF1D1B20;
    static final int DARK_TXT = 0xFFE6E0E9, DARK_TXT_VAR = 0xFFCAC4D0;
    static final int DARK_FIELD = 0xFF0F0D13, DARK_LANE = 0xFF17151C, DARK_TILE = 0xFFE6E0E9, DARK_TRACK = 0xFF2B2930;
    static final int LIGHT_BG = 0xFFFEF7FF, LIGHT_CARD = 0xFFF3EDF7, LIGHT_CHIP = 0xFFE6E0E9;
    static final int LIGHT_TXT = 0xFF1D1B20, LIGHT_TXT_VAR = 0xFF49454F;
    static final int LIGHT_FIELD = 0xFFF7F2FA, LIGHT_LANE = 0xFFF0EAF4, LIGHT_TILE = 0xFF1D1B20, LIGHT_TRACK = 0xFFE6E0E9;
    static final int ERR_DARK = 0xFFFFB4AB, ERR_LIGHT = 0xFFB3261E;

    final PianoTilesActivity owner;
    final Object lock = new Object();
    final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Path clip = new Path();
    final RectF rowR = new RectF();
    Typeface fontN, fontB;
    float density = 1f;

    // area sentuh (RectF yang sama dipakai untuk menggambar dan menentukan aksi)
    final RectF menuR[] = {new RectF(), new RectF(), new RectF()};
    final RectF settingsR = new RectF(), songCardR = new RectF(), songPickR = new RectF(), songBackR = new RectF();
    final RectF[] speedR = {new RectF(), new RectF(), new RectF()};
    final RectF pauseR = new RectF(), ovA = new RectF(), ovB = new RectF(), cardR = new RectF(), chipR = new RectF();

    // efek klik: ripple halus di tombol, kedip tile, dan cincin kecil di titik sentuh
    RectF pressRect;
    RectF effR;
    float effX, effY, effAmt;
    boolean effHeld;
    int ringFrame = -1000;
    float ringX, ringY;
    int frameN = 0;

    volatile int state = ST_MENU;
    int gen = 0;
    int speed = 1;
    boolean dark = true;          // tema gelap (default) atau terang
    String msg = "";
    Uri songUri;
    String songName = "";
    ChartBuilder.Analysis analysis;

    // pengaturan (dari SettingsActivity) dan nilai yang dipakai permainan berjalan
    boolean optAi, optLong;
    int optCols = DEFAULT_COLS;
    boolean gameAi;
    int cols = DEFAULT_COLS;

    float[] holds = new float[0];    // lama tahan (detik), 0 = not biasa
    int[] holdBy = new int[0];
    int holdCount;
    int streak;                      // PERFECT beruntun

    // efek: tombol 3D di bawah, percikan, petir
    final int[] ptrLane = new int[32];
    final float[] padAmt = new float[MAX_COLS];
    final int[] aiPad = new int[MAX_COLS];
    final float[] sx = new float[SPARKS], sy = new float[SPARKS], svx = new float[SPARKS], svy = new float[SPARKS];
    final int[] slife = new int[SPARKS], scolor = new int[SPARKS];
    int sparkAt;
    final java.util.Random rnd = new java.util.Random();
    final Path bolt = new Path();
    int boltFrame = -1000, boltBuilt = -1000;
    float boltX, boltY;
    final RectF block = new RectF(), face = new RectF();
    Shader fieldShader;
    int pressPtr = -1;

    float[] times = new float[0];
    int[] lanes = new int[0];
    float[] durs = new float[0];     // panjang tile (detik), seragam dari chart
    boolean[] hit = new boolean[0];
    int[] hitFrame = new int[0];
    float look = SPEED_LOOK[1];
    long countStartMs;        // jam sistem saat hitung mundur dimulai
    long lastPosSys;          // jam sistem saat posisi pemutar terakhir berubah
    int lastPosMs;            // posisi pemutar terakhir (ms)
    boolean started;          // musik sudah mulai (setelah hitung mundur)
    MediaPlayer mp;
    int durationMs = 0;
    int score;
    float lastNow = 0f;
    int fbLeft = 0;
    String fbText = "";
    int fbColor;

    int W, H, topY, bottomInset;
    float hitY, laneW;

    // warna yang dihitung ulang saat tema, aksen, atau ukuran layar berubah
    int accentC, onAccentC, tonalC;
    int BG, CARD, CHIP, TXT, TXT_VAR, FIELD_C, LANE_TINT, TILE_C, TRACK_C, ERROR_C;
    int FB_PERFECT, FB_NICE, FB_GOOD;
    Shader menuShader, glowShader;

    Thread thread;
    volatile boolean running;

    public PianoView(PianoTilesActivity owner) {
        super(owner);
        this.owner = owner;
        density = getResources().getDisplayMetrics().density;
        try {
            fontN = Typeface.createFromAsset(owner.getAssets(), "me.ttf");
        } catch (Exception e) {
            fontN = Typeface.create("sans-serif", Typeface.NORMAL);
        }
        fontB = Typeface.create(fontN, Typeface.BOLD);
        accentC = PianoTilesActivity.DEFAULT_COLOR;
        java.util.Arrays.fill(ptrLane, -1);
        refreshPalette();
        getHolder().addCallback(this);
        setFocusable(true);
    }

    // ================= PENGATURAN DARI ACTIVITY =================
    public void setSong(Uri u, String name) {
        synchronized (lock) {
            songUri = u;
            songName = name == null ? "Lagu" : name;
        }
        if (u != null) SongLoader.prefetch(owner, u);   // siapkan chart sebelum MAIN ditekan
    }

    public void setOptions(boolean ai, boolean longNotes, int columns) {
        synchronized (lock) {
            optAi = ai;
            optLong = longNotes;
            optCols = Math.max(MIN_COLS, Math.min(MAX_COLS, columns));
        }
    }

    /** Tema dan warna aksen yang sudah dihitung activity (termasuk warna dinamis). */
    public void setPalette(boolean isDark, int accent) {
        synchronized (lock) {
            dark = isDark;
            accentC = accent;
            refreshPalette();
        }
    }

    public void setSpeed(int i) {
        synchronized (lock) { applySpeed(i); }
    }

    void applySpeed(int i) {
        speed = i;
        look = SPEED_LOOK[i];
    }

    public void setInsets(int top, int bottom) {
        synchronized (lock) {
            topY = top;
            bottomInset = bottom;
            if (W > 0) layout(W, H);
        }
    }

    float dp(float v) { return v * density; }

    // ================= ALUR MAIN =================
    // Dipanggil dari menu "MAIN" atau ULANG
    public void startGame() {
        synchronized (lock) {
            if (songUri == null) {
                owner.pickSong(true);
                return;
            }
            gen++;
            msg = "";
            setState(ST_LOADING);
            final int g = gen;
            final Uri u = songUri;
            new Thread(new Runnable() {
                public void run() { loadAndPlay(u, g); }
            }).start();
        }
    }

    void loadAndPlay(Uri u, int g) {
        try {
            ChartBuilder.Analysis a = SongLoader.get(owner, u);
            synchronized (lock) {
                if (g != gen) return;
                analysis = a;
            }
            playFrom(u, g);
        } catch (Exception e) {
            synchronized (lock) {
                if (g == gen) {
                    msg = "Gagal: " + (e.getMessage() == null ? e.toString() : e.getMessage());
                    setState(ST_MENU);
                }
            }
        }
    }

    void playFrom(Uri u, int g) {
        try {
            MediaPlayer p = new MediaPlayer();
            p.setDataSource(owner, u);
            p.prepare();
            p.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                public void onCompletion(MediaPlayer m) {
                    synchronized (lock) {
                        if (state == ST_PLAY) {
                            setState(ST_DONE);
                            reportScore();
                        }
                    }
                }
            });
            synchronized (lock) {
                if (g != gen) {
                    p.release();
                    return;
                }
                releasePlayer();
                buildNotes();
                mp = p;
                durationMs = p.getDuration();
                fbLeft = 0;
                lastNow = 0f;          // jangan bawa waktu dari permainan sebelumnya
                lastPosMs = 0;
                started = false;
                countStartMs = SystemClock.uptimeMillis();
                setState(ST_COUNT);    // musik baru mulai setelah 3-2-1
            }
        } catch (Exception e) {
            synchronized (lock) {
                if (g == gen) {
                    msg = "Gagal memutar lagu";
                    setState(ST_MENU);
                }
            }
        }
    }

    /** Not dari chart (kick, bass, drum, vokal). Mode hanya mengubah kecepatan scroll. */
    void buildNotes() {
        applySpeed(speed);
        gameAi = optAi;
        cols = optCols;
        laneW = W / (float) cols;
        ChartBuilder.Chart chart = ChartBuilder.arrange(analysis, cols, optLong);
        times = chart.t;
        lanes = chart.lane;
        durs = chart.dur;
        holds = chart.hold;
        hit = new boolean[times.length];
        hitFrame = new int[times.length];
        holdBy = new int[times.length];
        java.util.Arrays.fill(holdBy, NONE);
        holdCount = 0;
        for (float h : holds) if (h > 0f) holdCount++;
        score = 0;
        streak = 0;
        boltFrame = -1000;
        ringFrame = -1000;
        java.util.Arrays.fill(slife, 0);
        clearTouches();
    }

    void clearTouches() {
        java.util.Arrays.fill(ptrLane, -1);
        java.util.Arrays.fill(aiPad, 0);
        java.util.Arrays.fill(padAmt, 0f);
    }

    void releasePlayer() {
        if (mp != null) {
            try { mp.release(); } catch (Exception e) { }
            mp = null;
        }
    }

    /**
     * Waktu lagu untuk gameplay. getCurrentPosition() jarang berubah,
     * jadi di antaranya diinterpolasi.
     */
    float nowSec() {
        MediaPlayer p = mp;
        if (p == null) return lastNow;
        if (state == ST_PLAY) {
            try {
                int pos = p.getCurrentPosition();
                if (pos != lastPosMs) {
                    lastPosMs = pos;
                    lastPosSys = SystemClock.uptimeMillis();
                }
            } catch (IllegalStateException e) { }
            long elapsed = Math.min(150, SystemClock.uptimeMillis() - lastPosSys);
            float est = (lastPosMs + elapsed) / 1000f;
            if (est > lastNow) lastNow = est;
        }
        return lastNow;
    }

    /** Catat posisi pemutar sekarang sebagai titik acuan interpolasi (saat mulai / lanjut). */
    void syncClock() {
        MediaPlayer p = mp;
        if (p == null) return;
        try { lastPosMs = p.getCurrentPosition(); } catch (IllegalStateException e) { }
        lastPosSys = SystemClock.uptimeMillis();
    }

    void setState(int s) {
        state = s;
    }

    void stopToMenu() {
        gen++;
        releasePlayer();
        setState(ST_MENU);
    }

    void pauseGame() {
        // jari yang sedang menahan tidak terlacak lagi setelah jeda
        for (int i = 0; i < holdBy.length; i++) if (holdBy[i] >= 0) holdBy[i] = gameAi ? AI : NONE;
        clearTouches();
        if (mp != null) {
            try { mp.pause(); } catch (Exception e) { }
        }
        setState(ST_PAUSE);
    }

    void resumeGame() {
        if (mp != null) {
            try { mp.start(); } catch (Exception e) { }
        }
        setState(ST_PLAY);
        syncClock();
    }

    public void hostPause() {
        synchronized (lock) {
            if (state == ST_PLAY && mp != null) pauseGame();
            else if (state == ST_COUNT) stopToMenu();
        }
    }

    public boolean onBack() {
        synchronized (lock) {
            switch (state) {
                case ST_SONGS:
                    setState(ST_MENU);
                    return true;
                case ST_LOADING:
                case ST_COUNT:
                case ST_PLAY:
                case ST_PAUSE:
                case ST_OVER:
                case ST_DONE:
                    stopToMenu();
                    return true;
                default:
                    return false;
            }
        }
    }

    public void release() {
        synchronized (lock) {
            gen++;
            releasePlayer();
        }
    }

    // ================= LOGIKA =================
    void update() {
        synchronized (lock) {
            frameN++;
            if (effHeld) {
                effAmt = Math.min(1f, effAmt + 0.2f);
            } else if (effAmt > 0f) {
                effAmt = Math.max(0f, effAmt - 0.12f);
                if (effAmt == 0f) effR = null;
            }
            if (fbLeft > 0) fbLeft--;
            if (state == ST_COUNT) {
                if (SystemClock.uptimeMillis() - countStartMs >= COUNT_MS) startPlayback();
            }
            updateEffects();
            if (state == ST_PLAY) {
                float now = nowSec();
                if (gameAi) playAi(now);
                updateHolds(now);
                for (int i = 0; i < times.length; i++) {
                    if (!hit[i] && times[i] < now - HIT_WIN) {
                        gameOver();
                        break;
                    }
                }
            }
        }
    }

    /** Dipanggil saat hitung mundur selesai: musik mulai dan waktu dihitung dari nol. */
    void startPlayback() {
        MediaPlayer p = mp;
        if (p == null) return;
        try {
            lastNow = 0f;
            lastPosMs = 0;
            started = true;
            p.start();
            syncClock();
            setState(ST_PLAY);
        } catch (IllegalStateException e) {
            msg = "Gagal memutar lagu";
            setState(ST_MENU);
        }
    }

    void gameOver() {
        setState(ST_OVER);
        if (mp != null) {
            try { mp.pause(); } catch (Exception e) { }
        }
        reportScore();
    }

    float laneCenter(int lane) { return (lane + 0.5f) * laneW; }

    /** AI lokal: memukul tiap not tepat pada waktunya. Semua dihitung di perangkat. */
    void playAi(float now) {
        for (int i = 0; i < times.length && times[i] <= now + 0.008f; i++) {
            if (hit[i]) continue;
            aiPad[lanes[i]] = 6;
            hitNote(i, 0f, now, AI);
        }
    }

    void updateHolds(float now) {
        for (int i = 0; i < times.length && times[i] <= now + HIT_WIN; i++) {
            if (holdBy[i] == NONE) continue;
            if (now >= times[i] + holds[i]) {
                holdBy[i] = NONE;
                score += 300;                       // bonus tahan sampai habis
                fbText = "HOLD!";
                fbColor = FB_PERFECT;
                fbLeft = 25;
                spark(laneCenter(lanes[i]), hitY, 18, accentC);
            } else {
                if (holdBy[i] == AI) aiPad[lanes[i]] = 3;
                if (frameN % 3 == 0) spark(laneCenter(lanes[i]), hitY, 2, FB_GOOD);
            }
        }
    }

    void hitNote(int i, float diff, float now, int by) {
        hit[i] = true;
        hitFrame[i] = frameN;
        if (holds[i] > 0f) holdBy[i] = by;

        int pts;
        if (diff < 0.07f) { fbText = "PERFECT"; fbColor = FB_PERFECT; pts = 300; streak++; }
        else if (diff < 0.15f) { fbText = "NICE"; fbColor = FB_NICE; pts = 200; streak = 0; }
        else { fbText = "GOOD"; fbColor = FB_GOOD; pts = 100; streak = 0; }
        score += pts;
        fbLeft = 25;

        float x = laneCenter(lanes[i]);
        float y = yOf(times[i] - now);
        spark(x, y, streak > 0 ? 10 : 5, fbColor);
        if (streak > 0 && streak % BOLT_EVERY == 0) {
            boltFrame = frameN;
            boltBuilt = -1000;
            boltX = x;
            boltY = y - dp(10);
            spark(x, y, 36, 0xFFFFF3A0);
        }
    }

    void tapLane(float x, float y, int pointer) {
        if (x < 0 || x > W) return;
        int lane = Math.max(0, Math.min(cols - 1, (int) (x / laneW)));
        ptrLane[pointer] = lane;            // tombol 3D di jalur ini mendelep selama jari menempel
        float now = nowSec();
        ringX = x;
        ringY = y;
        ringFrame = frameN;
        int best = -1;
        float bestD = 9f;
        for (int i = 0; i < times.length; i++) {
            if (lanes[i] != lane) continue;
            if (holdBy[i] == AI) holdBy[i] = pointer;       // ambil alih not panjang dari AI
            if (hit[i]) continue;
            float d = Math.abs(times[i] - now);
            if (d < bestD) { bestD = d; best = i; }
        }
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        if (best < 0 || bestD > HIT_WIN) {     // ketuk jalur kosong: diabaikan, tidak langsung kalah
            return;
        }
        hitNote(best, bestD, now, pointer);
    }

    /** Jari diangkat: not panjang yang dilepas terlalu cepat kehilangan bonus (tidak game over). */
    void releasePointer(int pointer) {
        ptrLane[pointer] = -1;
        if (state != ST_PLAY) return;
        float now = nowSec();
        for (int i = 0; i < holdBy.length; i++) {
            if (holdBy[i] != pointer) continue;
            if (gameAi) {
                holdBy[i] = AI;
            } else if (now < times[i] + holds[i] - 0.2f) {
                holdBy[i] = NONE;
                streak = 0;
                fbText = "LEPAS";
                fbColor = ERROR_C;
                fbLeft = 25;
            } else {
                holdBy[i] = NONE;
                score += 300;
            }
        }
    }

    // ================= EFEK =================
    void updateEffects() {
        for (int l = 0; l < MAX_COLS; l++) {
            boolean down = aiPad[l] > 0;
            if (aiPad[l] > 0) aiPad[l]--;
            for (int p : ptrLane) down |= p == l;
            padAmt[l] = down ? Math.min(1f, padAmt[l] + 0.5f) : Math.max(0f, padAmt[l] - 0.2f);
        }
        for (int i = 0; i < SPARKS; i++) {
            if (slife[i] <= 0) continue;
            slife[i]--;
            sx[i] += svx[i];
            sy[i] += svy[i];
            svy[i] += dp(0.45f);
        }
    }

    void spark(float x, float y, int n, int color) {
        for (int k = 0; k < n; k++) {
            int i = sparkAt++ % SPARKS;
            sx[i] = x;
            sy[i] = y;
            svx[i] = dp((rnd.nextFloat() - 0.5f) * 9f);
            svy[i] = -dp(2f + rnd.nextFloat() * 7f);
            slife[i] = 14 + rnd.nextInt(12);
            scolor[i] = color;
        }
    }

    /** Garis petir bergerigi dari atas layar ke not, plus dua cabang. */
    void buildBolt() {
        bolt.reset();
        int seg = 11;
        float startX = boltX + (rnd.nextFloat() - 0.5f) * W * 0.5f;
        float px = startX, py = topY;
        bolt.moveTo(px, py);
        for (int i = 1; i <= seg; i++) {
            float f = i / (float) seg;
            float x = startX + (boltX - startX) * f + (i < seg ? dp((rnd.nextFloat() - 0.5f) * 54f) : 0);
            float y = topY + (boltY - topY) * f;
            bolt.lineTo(x, y);
            if (i == 4 || i == 7) {
                float dir = rnd.nextBoolean() ? 1f : -1f;
                bolt.lineTo(x + dir * dp(34), y + dp(26));
                bolt.lineTo(x + dir * dp(42), y + dp(62));
                bolt.moveTo(x, y);
            }
        }
        boltBuilt = frameN;
    }

    void drawBolt(Canvas c) {
        int age = frameN - boltFrame;
        if (age < 0 || age >= BOLT_FRAMES) return;
        if (frameN - boltBuilt >= 3) buildBolt();
        float fade = 1f - age / (float) BOLT_FRAMES;
        paint.setStyle(Paint.Style.FILL);
        if (age < 4) {                                  // kilat layar tipis
            paint.setColor(0x22BFD8FF);
            c.drawRect(0, 0, W, H, paint);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeCap(Paint.Cap.ROUND);
        float[] width = {18f, 8f, 2.5f};
        int[] rgb = {0x4D7CFF, 0x8FD0FF, 0xFFFFFF};
        int[] alpha = {80, 170, 255};
        for (int k = 0; k < 3; k++) {
            paint.setStrokeWidth(dp(width[k]));
            paint.setColor(((int) (alpha[k] * fade) << 24) | rgb[k]);
            c.drawPath(bolt, paint);
        }
        paint.setStrokeWidth(dp(3));
        paint.setColor(((int) (220 * fade) << 24) | 0x8FD0FF);
        c.drawCircle(boltX, boltY, dp(16) + dp(60) * (1f - fade), paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeCap(Paint.Cap.BUTT);
    }

    /** Akhir permainan: simpan riwayat, lalu kirim skor ke leaderboard (dijalankan di UI thread oleh activity). */
    void reportScore() {
        if (gameAi) return;                 // skor AI tidak masuk riwayat maupun leaderboard
        final int sc = score;
        final String song = songName;
        final String sp = SPEED_NAMES[speed];
        final String uri = songUri == null ? "" : songUri.toString();
        final int total = times.length + holdCount;
        final int spIdx = speed;
        post(new Runnable() {
            public void run() {
                owner.saveHistory(uri, song, spIdx, sc, total);
                if (sc > 0) owner.submitScore(sc, song, sp);
            }
        });
    }

    // ================= PALET & SHADER =================
    void refreshPalette() {
        if (dark) {
            BG = DARK_BG; CARD = DARK_CARD; CHIP = DARK_CHIP;
            TXT = DARK_TXT; TXT_VAR = DARK_TXT_VAR;
            FIELD_C = DARK_FIELD; LANE_TINT = DARK_LANE; TILE_C = DARK_TILE; TRACK_C = DARK_TRACK;
            ERROR_C = ERR_DARK;
            FB_PERFECT = 0xFF8AB4FF; FB_NICE = 0xFF8FD9A0; FB_GOOD = 0xFFFFC978;
        } else {
            BG = LIGHT_BG; CARD = LIGHT_CARD; CHIP = LIGHT_CHIP;
            TXT = LIGHT_TXT; TXT_VAR = LIGHT_TXT_VAR;
            FIELD_C = LIGHT_FIELD; LANE_TINT = LIGHT_LANE; TILE_C = LIGHT_TILE; TRACK_C = LIGHT_TRACK;
            ERROR_C = ERR_LIGHT;
            FB_PERFECT = 0xFF1E63C9; FB_NICE = 0xFF2E7D32; FB_GOOD = 0xFFB7791F;
        }
        onAccentC = luminance(accentC) > 0.55f ? 0xFF1D1B20 : 0xFFFFFFFF;
        tonalC = mix(CARD, accentC, 0.18f);
        buildShaders();
    }

    void buildShaders() {
        if (W <= 0 || H <= 0) return;
        int top = mix(BG, accentC, 0.34f);
        int mid = mix(BG, accentC, 0.12f);
        menuShader = new LinearGradient(0, 0, 0, H,
                new int[]{top, mid, BG}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        int glow = accentC & 0xFFFFFF;
        fieldShader = new LinearGradient(0, 0, 0, H, FIELD_C, mix(FIELD_C, accentC, 0.22f),
                Shader.TileMode.CLAMP);
        glowShader = new RadialGradient(W / 2f, H * 0.2f, W * 0.8f,
                0x55000000 | glow, 0x00000000 | glow, Shader.TileMode.CLAMP);
    }

    static int mix(int a, int b, float t) {
        int r = Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t);
        int g = Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t);
        int bl = Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    static float luminance(int c) {
        return (0.2126f * Color.red(c) + 0.7152f * Color.green(c) + 0.0722f * Color.blue(c)) / 255f;
    }

    // ================= PROYEKSI (linear, tanpa perspektif) =================
    // Semua tile sama tinggi dan bergerak lurus ke bawah dengan kecepatan konstan.
    // dt = detik sebelum tile mencapai garis bawah
    float yOf(float dt) {
        float f = dt / look;
        if (f < 0f) f = 0f;
        if (f > 1.15f) f = 1.15f;
        return hitY - (hitY - topY) * f;
    }

    // ================= GAMBAR =================
    void renderFrame(Canvas c) {
        synchronized (lock) {
            int st = state;
            if (st == ST_MENU) { drawMenu(c); return; }
            if (st == ST_SONGS) { drawSongs(c); return; }
            if (st == ST_LOADING) { drawLoading(c); return; }

            drawField(c);
            if (st == ST_COUNT) { drawCountdown(c); return; }
            if (st == ST_PAUSE) {
                drawPanel(c, "Jeda", null);
                btn(c, ovA, "LANJUT", true);
                btn(c, ovB, "MENU", false);
            } else if (st == ST_OVER) {
                drawPanel(c, "Game Over", scoreText());
                btn(c, ovA, "ULANG", true);
                btn(c, ovB, "MENU", false);
            } else if (st == ST_DONE) {
                drawPanel(c, "Selesai", scoreText());
                btn(c, ovA, "MAIN LAGI", true);
                btn(c, ovB, "MENU", false);
            }
        }
    }

    /** Kartu dengan sisi bawah tebal, supaya senada dengan tombol 3D. */
    void slab(Canvas c, RectF r, float radius, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        block.set(r);
        block.offset(0, dp(7));
        paint.setColor(mix(color, 0xFF000000, 0.4f));
        c.drawRoundRect(block, radius, radius, paint);
        paint.setColor(color);
        c.drawRoundRect(r, radius, radius, paint);
    }

    String scoreText() {
        return "Skor " + score + (gameAi ? " (AI)" : "");
    }

    static int alpha(int color, int a) {
        return (a << 24) | (color & 0xFFFFFF);
    }

    /** Balok 3D: alas gelap di posisi asli, muka atas terangkat dan turun (mendelep) saat press -> 1. */
    void block3d(Canvas c, float l, float t, float r, float b, float radius, float depth,
                 float press, int color, int a) {
        float lift = depth * (1f - 0.85f * press);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        block.set(l, t, r, b);
        paint.setColor(alpha(mix(color, 0xFF000000, 0.45f), a));
        c.drawRoundRect(block, radius, radius, paint);
        block.offset(0, -lift);
        paint.setColor(alpha(mix(color, 0xFF000000, 0.12f * press), a));
        c.drawRoundRect(block, radius, radius, paint);
        // kilau di bagian atas muka
        float inset = Math.min(dp(3), block.width() * 0.08f);
        float shine = Math.min(block.height() * 0.4f, dp(22));
        if (shine > inset * 2) {
            paint.setColor(alpha(0xFFFFFF, (int) (a * 0.22f * (1f - 0.6f * press))));
            c.drawRoundRect(block.left + inset, block.top + inset, block.right - inset,
                    block.top + shine, radius * 0.8f, radius * 0.8f, paint);
        }
    }

    void drawField(Canvas c) {
        c.drawColor(FIELD_C);
        if (fieldShader != null) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF000000);
            paint.setShader(fieldShader);
            c.drawRect(0, 0, W, H, paint);
            paint.setShader(null);
        }
        float now = nowSec();
        float gap = Math.min(dp(6), laneW * 0.07f);      // jarak antar jalur
        float tr = Math.min(dp(12), laneW * 0.16f);      // sudut tile
        float depth = dp(7);

        // jalur selang-seling, garis pemisah, dan sorot saat ditekan
        paint.setStyle(Paint.Style.FILL);
        for (int l = 0; l < cols; l++) {
            if (l % 2 == 0) {
                paint.setColor(alpha(LANE_TINT, 150));
                c.drawRect(l * laneW, topY, (l + 1) * laneW, hitY, paint);
            }
            if (l > 0) {
                paint.setColor(alpha(TXT, 26));
                c.drawRect(l * laneW - dp(0.5f), topY, l * laneW + dp(0.5f), hitY, paint);
            }
            if (padAmt[l] > 0f) {                        // sorot lampu ala Guitar Hero
                for (int k = 1; k <= 4; k++) {
                    paint.setColor(alpha(accentC, (int) (18 * padAmt[l])));
                    c.drawRect(l * laneW, hitY - dp(55) * k, (l + 1) * laneW, hitY, paint);
                }
            }
        }

        // garis ketuk
        paint.setColor(alpha(accentC, 70));
        c.drawRect(0, hitY - dp(10), W, hitY, paint);
        paint.setColor(accentC);
        c.drawRect(0, hitY - dp(3), W, hitY, paint);

        // tile (yang paling jauh digambar dulu). Semua kepala tile punya tinggi yang sama.
        for (int i = times.length - 1; i >= 0; i--) {
            float dtB = times[i] - now;
            float dtT = dtB + Math.max(durs[i], holds[i]);
            if (dtT < -HIT_WIN || dtB > look) continue;
            float yB = yOf(dtB);
            float yT = Math.max(yOf(dtB + durs[i]), topY);
            float x0 = lanes[i] * laneW + gap, x1 = (lanes[i] + 1) * laneW - gap;
            boolean holding = holdBy[i] != NONE;
            float press = 0f;
            int color = TILE_C, a = 255;
            if (hit[i]) {
                int age = frameN - hitFrame[i];
                press = holding ? 1f : Math.min(1f, age / 3f);
                color = accentC;
                if (!holding) a = (int) (255f * Math.max(0.3f, 1f - age / 40f));
            }
            if (holds[i] > 0f) {
                float tail = Math.max(yOf(dtB + holds[i]), topY);
                float in = (x1 - x0) * 0.24f;
                if (yB - tail > 1f) {
                    int tailA = hit[i] && !holding ? 70 : 255;
                    block3d(c, x0 + in, tail, x1 - in, yB, tr, dp(5), holding ? 1f : 0f,
                            holding ? mix(accentC, 0xFFFFFFFF, 0.3f) : mix(TILE_C, accentC, 0.65f), tailA);
                }
            }
            if (yB - yT < 1f) continue;
            block3d(c, x0, yT, x1, yB, tr, depth, press, color, a);
            if (holds[i] > 0f && !hit[i] && laneW >= dp(54)) {
                drawText(c, "TAHAN", (x0 + x1) / 2f, (yT + yB) / 2f - depth, dp(11),
                        accentC, Paint.Align.CENTER, true);
            }
        }

        // deretan tombol 3D di bawah garis ketuk
        float padTop = hitY + dp(12), padBottom = H - bottomInset - dp(4);
        for (int l = 0; l < cols; l++) {
            block3d(c, l * laneW + gap, padTop, (l + 1) * laneW - gap, padBottom, tr, dp(8),
                    padAmt[l], mix(TRACK_C, accentC, 0.25f + 0.6f * padAmt[l]), 255);
        }

        // cincin kecil di titik sentuh (klik yang ringan)
        int ringAge = frameN - ringFrame;
        if (ringAge >= 0 && ringAge < 16) {
            float t = ringAge / 16f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(3));
            paint.setColor(alpha(accentC, (int) ((1f - t) * 200f)));
            c.drawCircle(ringX, ringY, dp(12) + dp(40) * t, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < SPARKS; i++) {
            if (slife[i] <= 0) continue;
            paint.setColor(alpha(scolor[i], Math.min(255, slife[i] * 18)));
            c.drawCircle(sx[i], sy[i], dp(1.5f) + dp(0.1f) * slife[i], paint);
        }
        drawBolt(c);

        // feedback
        if (fbLeft > 0) {
            int a = 255 * fbLeft / 25;
            float pop = 1f + Math.max(0, fbLeft - 20) * 0.06f;
            drawText(c, fbText, W / 2f, hitY - H * 0.14f, dp(30) * pop,
                    alpha(fbColor, a), Paint.Align.CENTER, true);
        }

        // skor, hitungan beruntun, dan meteran menuju petir
        drawText(c, String.valueOf(score), W / 2f, topY + dp(110), dp(56), TXT,
                Paint.Align.CENTER, true);
        if (streak >= 2) {
            drawText(c, "PERFECT x" + streak, W / 2f, topY + dp(152), dp(15), FB_PERFECT,
                    Paint.Align.CENTER, true);
        }
        int lit = streak % BOLT_EVERY;
        if (lit == 0 && streak > 0) lit = BOLT_EVERY;
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < BOLT_EVERY; i++) {
            paint.setColor(i < lit ? FB_PERFECT : alpha(TXT, 45));
            c.drawCircle(W / 2f + (i - (BOLT_EVERY - 1) / 2f) * dp(13), topY + dp(172), dp(4), paint);
        }
        if (gameAi) {
            drawText(c, "AI AKTIF", dp(20), topY + dp(48), dp(14), accentC, Paint.Align.LEFT, true);
        }

        // progres lagu (track tipis dengan isi accent)
        float ratio = durationMs > 0 ? Math.min(1f, lastNow * 1000f / durationMs) : 0f;
        float pl = dp(16), pr = W - dp(16), py = topY + dp(10), ph = dp(4);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(TRACK_C);
        c.drawRoundRect(pl, py, pr, py + ph, ph / 2f, ph / 2f, paint);
        paint.setColor(accentC);
        c.drawRoundRect(pl, py, pl + (pr - pl) * ratio, py + ph, ph / 2f, ph / 2f, paint);

        // tombol jeda (bulat 3D)
        button3d(c, pauseR, accentC, onAccentC & 0xFFFFFF);
        paint.setColor(onAccentC);
        float pw = face.width(), ph2 = face.height();
        c.drawRoundRect(face.left + pw * 0.35f, face.top + ph2 * 0.3f,
                face.left + pw * 0.46f, face.bottom - ph2 * 0.3f, dp(3), dp(3), paint);
        c.drawRoundRect(face.left + pw * 0.54f, face.top + ph2 * 0.3f,
                face.left + pw * 0.65f, face.bottom - ph2 * 0.3f, dp(3), dp(3), paint);
    }

    void drawPanel(Canvas c, String title, String sub) {
        float cr = dp(28);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        slab(c, cardR, cr, CARD);
        drawText(c, title, W / 2f, cardR.top + dp(56), dp(30), TXT, Paint.Align.CENTER, true);
        if (sub != null) {
            drawText(c, sub, W / 2f, cardR.top + dp(100), dp(16), TXT_VAR, Paint.Align.CENTER, false);
        }
    }

    /** Overlay 3-2-1 di tengah layar di atas permainan yang masih diam. */
    void drawCountdown(Canvas c) {
        long elapsed = SystemClock.uptimeMillis() - countStartMs;
        long remain = Math.max(0, COUNT_MS - elapsed);
        int digit = (int) Math.ceil(remain / 1000.0);
        if (digit < 1) digit = 1;
        float within = (remain % 1000) / 1000f;           // 1 -> 0 di tiap angka
        float fade = Math.min(1f, (1f - within) * 4f);    // muncul cepat, lalu tetap
        int a = (int) (fade * 255f);

        float cx = W / 2f, cy = H * 0.42f, r = dp(60);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        paint.setColor((a << 24) | (accentC & 0xFFFFFF));
        c.drawCircle(cx, cy, r, paint);
        drawText(c, String.valueOf(digit), cx, cy, dp(64),
                (a << 24) | (onAccentC & 0xFFFFFF), Paint.Align.CENTER, true);
        drawText(c, "Bersiap...", cx, cy + r + dp(40), dp(16),
                (a << 24) | (TXT_VAR & 0xFFFFFF), Paint.Align.CENTER, false);
    }

    void drawLoading(Canvas c) {
        c.drawColor(BG);
        int bars = 5;
        float bw = dp(10), gap = dp(10);
        float total = bars * bw + (bars - 1) * gap;
        float x0 = (W - total) / 2f;
        float base = H * 0.5f;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        paint.setColor(accentC);
        for (int i = 0; i < bars; i++) {
            float hgt = dp(40) + dp(56) * (0.5f + 0.5f * (float) Math.sin(frameN * 0.12 - i * 0.9));
            float x = x0 + i * (bw + gap);
            c.drawRoundRect(x, base - hgt, x + bw, base, bw / 2f, bw / 2f, paint);
        }
        drawText(c, "Memuat lagu... " + SongLoader.percent() + "%", W / 2f, base + dp(56), dp(16), TXT_VAR, Paint.Align.CENTER, false);
    }

    void drawBackground(Canvas c) {
        if (menuShader == null) {
            c.drawColor(BG);
            return;
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(menuShader);
        c.drawRect(0, 0, W, H, paint);
        paint.setShader(glowShader);
        c.drawRect(0, 0, W, H, paint);
        paint.setShader(null);
    }

    void drawMenu(Canvas c) {
        drawBackground(c);
        float cy1 = topY + H * 0.14f;
        int shade = mix(BG, accentC, 0.55f);
        for (int k = 5; k >= 1; k--) {
            drawText(c, "PIANO", W / 2f, cy1 + dp(k), dp(64), shade, Paint.Align.CENTER, true);
            drawText(c, "TILES", W / 2f, cy1 + dp(60) + dp(k), dp(64), shade, Paint.Align.CENTER, true);
        }
        drawText(c, "PIANO", W / 2f, cy1, dp(64), TXT, Paint.Align.CENTER, true);
        drawText(c, "TILES", W / 2f, cy1 + dp(60), dp(64), accentC, Paint.Align.CENTER, true);
        drawText(c, "Ketuk jalur sesuai irama", W / 2f, cy1 + dp(104), dp(14), TXT_VAR,
                Paint.Align.CENTER, false);
        btn(c, menuR[0], "MAIN", true);
        btn(c, menuR[1], "ATUR LAGU", false);
        btn(c, menuR[2], "HISTORY", false);
        drawSettingsIcon(c);

        String info = songUri == null ? "Belum ada lagu" : "Lagu: " + shorten(songName, 28);
        float cyChip = H - bottomInset - dp(44);
        float chH = dp(36);
        float chW = textWidth(info, dp(14)) + dp(32);
        chipR.set(W / 2f - chW / 2f, cyChip - chH / 2f, W / 2f + chW / 2f, cyChip + chH / 2f);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        paint.setColor(CHIP);
        c.drawRoundRect(chipR, chH / 2f, chH / 2f, paint);
        drawText(c, info, W / 2f, cyChip, dp(14), TXT_VAR, Paint.Align.CENTER, false);
        if (msg.length() > 0) {
            drawText(c, msg, W / 2f, chipR.top - dp(24), dp(14), ERROR_C, Paint.Align.CENTER, false);
        }
    }

    /** Ikon pengaturan (tiga slider) di pojok kanan atas, dalam lingkaran tonal. Membuka SettingsActivity. */
    void drawSettingsIcon(Canvas c) {
        button3d(c, settingsR, tonalC, TXT & 0xFFFFFF);
        float cx = face.centerX(), cy = face.centerY(), w = face.width();
        float[] ys = {-0.2f, 0f, 0.2f};
        float[] kx = {0.12f, -0.12f, 0.04f};
        paint.setColor(TXT);
        for (int i = 0; i < 3; i++) {
            float y = cy + ys[i] * w;
            c.drawRoundRect(cx - w * 0.28f, y - dp(1.5f), cx + w * 0.28f, y + dp(1.5f), dp(1.5f), dp(1.5f), paint);
            c.drawCircle(cx + kx[i] * w, y, dp(3.5f), paint);
        }
    }

    void drawSongs(Canvas c) {
        drawBackground(c);
        drawText(c, "Atur Lagu", W / 2f, topY + dp(72), dp(32), TXT, Paint.Align.CENTER, true);

        float cr = dp(28);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        slab(c, songCardR, cr, CHIP);
        drawText(c, "Lagu terpilih", songCardR.left + dp(24), songCardR.top + dp(34), dp(14),
                TXT_VAR, Paint.Align.LEFT, false);
        drawText(c, songUri == null ? "Belum ada lagu" : shorten(songName, 26),
                songCardR.left + dp(24), songCardR.top + dp(68), dp(20), TXT, Paint.Align.LEFT, true);

        btn(c, songPickR, "PILIH LAGU", true);
        drawText(c, "Kecepatan scroll", W / 2f, songPickR.bottom + dp(44), dp(16), TXT, Paint.Align.CENTER, true);
        for (int i = 0; i < 3; i++) btn(c, speedR[i], SPEED_NAMES[i], speed == i, dp(15));
        btn(c, songBackR, "KEMBALI", false);
    }

    void btn(Canvas c, RectF r, String label, boolean filled) {
        btn(c, r, label, filled, dp(17));
    }

    void btn(Canvas c, RectF r, String label, boolean filled, float textSize) {
        int fg = filled ? onAccentC : TXT;
        button3d(c, r, filled ? accentC : tonalC, fg & 0xFFFFFF);
        drawText(c, label, face.centerX(), face.centerY(), textSize, fg, Paint.Align.CENTER, true);
    }

    /** Badan tombol 3D. Muka tombol (tersimpan di `face`) turun saat ditekan, bentuknya tetap. */
    void button3d(Canvas c, RectF r, int color, int rippleRgb) {
        float depth = dp(5);
        float press = r == effR ? effAmt : 0f;
        float cr = Math.min(r.width(), r.height() - depth) / 2f;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        block.set(r.left, r.top + depth, r.right, r.bottom);
        paint.setColor(mix(color, 0xFF000000, 0.42f));
        c.drawRoundRect(block, cr, cr, paint);
        face.set(r.left, r.top + depth * press, r.right, r.bottom - depth + depth * press);
        paint.setColor(color);
        c.drawRoundRect(face, cr, cr, paint);
        ripple(c, r, face, rippleRgb);
    }

    /** Ripple ringan dari titik sentuh, dipotong mengikuti bentuk tombol. Hanya aktif saat ditekan. */
    void ripple(Canvas c, RectF key, RectF r, int rgb) {
        if (key != effR || effAmt <= 0f) return;
        float cr = Math.min(r.width(), r.height()) / 2f;
        clip.reset();
        clip.addRoundRect(r, cr, cr, Path.Direction.CW);
        float rad = Math.max(r.width(), r.height()) * (0.3f + 0.7f * effAmt);
        int a = (int) (effAmt * 0.18f * 255f);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        paint.setColor((a << 24) | (rgb & 0xFFFFFF));
        c.save();
        c.clipPath(clip);
        c.drawCircle(effX, effY, rad, paint);
        c.restore();
    }

    void drawText(Canvas c, String s, float x, float cy, float size, int color, Paint.Align al, boolean bold) {
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        paint.setTypeface(bold ? fontB : fontN);
        paint.setTextSize(size);
        paint.setTextAlign(al);
        paint.setColor(color);
        Paint.FontMetrics fm = paint.getFontMetrics();
        c.drawText(s, x, cy - (fm.ascent + fm.descent) / 2f, paint);
    }

    float textWidth(String s, float size) {
        paint.setTypeface(fontN);
        paint.setTextSize(size);
        return paint.measureText(s);
    }

    static String shorten(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max - 1) + "…" : s;
    }

    // ================= LAYOUT =================
    void layout(int w, int h) {
        W = w;
        H = h;
        hitY = h - bottomInset - dp(64);       // sisa bawah untuk tombol 3D
        laneW = w / (float) cols;
        float m = dp(24);

        for (int i = 0; i < 3; i++) {
            float top = H * 0.46f + i * (dp(64) + dp(14));
            menuR[i].set(m, top, W - m, top + dp(64));
        }
        settingsR.set(W - dp(16) - dp(48), topY + dp(16), W - dp(16), topY + dp(64));

        songCardR.set(m, topY + dp(120), W - m, topY + dp(220));
        songPickR.set(m, songCardR.bottom + dp(16), W - m, songCardR.bottom + dp(80));
        float gap = dp(8);
        float sw = (W - 2 * m - 2 * gap) / 3f;
        for (int i = 0; i < 3; i++) {
            float x = m + i * (sw + gap);
            speedR[i].set(x, songPickR.bottom + dp(72), x + sw, songPickR.bottom + dp(128));
        }
        songBackR.set(m, H - bottomInset - dp(28) - dp(64), W - m, H - bottomInset - dp(28));

        pauseR.set(W - dp(20) - dp(56), topY + dp(20), W - dp(20), topY + dp(76));
        cardR.set(W * 0.08f, H * 0.3f, W * 0.92f, H * 0.3f + dp(284));
        ovA.set(cardR.left + dp(24), cardR.top + dp(128), cardR.right - dp(24), cardR.top + dp(184));
        ovB.set(cardR.left + dp(24), cardR.top + dp(200), cardR.right - dp(24), cardR.top + dp(256));
        buildShaders();
    }

    // ================= INPUT =================
    /** Area sentuh yang aktif di layar saat ini, atau null. */
    RectF hitAt(float x, float y) {
        switch (state) {
            case ST_MENU:
                if (settingsR.contains(x, y)) return settingsR;
                for (RectF r : menuR) if (r.contains(x, y)) return r;
                return null;
            case ST_SONGS:
                if (songPickR.contains(x, y)) return songPickR;
                for (RectF r : speedR) if (r.contains(x, y)) return r;
                return songBackR.contains(x, y) ? songBackR : null;
            case ST_PLAY:
                return pauseR.contains(x, y) ? pauseR : null;
            case ST_PAUSE:
            case ST_OVER:
            case ST_DONE:
                if (ovA.contains(x, y)) return ovA;
                return ovB.contains(x, y) ? ovB : null;
            default:
                return null;
        }
    }

    /** Jalankan aksi tombol setelah jari diangkat (klik sungguhan, bukan saat menyentuh). */
    void activate(RectF r) {
        if (r == menuR[0]) {
            if (songUri == null) owner.pickSong(true);
            else startGame();
        } else if (r == menuR[1]) {
            setState(ST_SONGS);
        } else if (r == menuR[2]) {
            owner.openHistory();
        } else if (r == settingsR) {
            owner.openSettings();
        } else if (r == songPickR) {
            owner.pickSong(false);
        } else if (r == songBackR) {
            setState(ST_MENU);
        } else if (r == pauseR) {
            pauseGame();
        } else if (r == ovA) {
            if (state == ST_PAUSE) resumeGame();
            else startGame();
        } else if (r == ovB) {
            stopToMenu();
        } else {
            for (int i = 0; i < 3; i++) {
                if (r == speedR[i]) {
                    applySpeed(i);
                    owner.saveSpeed(i);
                    return;
                }
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int act = e.getActionMasked();
        int index = e.getActionIndex();
        int id = e.getPointerId(index) & 31;
        float x = e.getX(index), y = e.getY(index);
        synchronized (lock) {
            if (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_POINTER_DOWN) {
                RectF r = hitAt(x, y);
                if (state == ST_PLAY && r == null) {
                    tapLane(x, y, id);           // multi-jari: bisa tahan satu not sambil ketuk yang lain
                } else if (r != null && pressRect == null) {
                    pressRect = r;
                    pressPtr = id;
                    effR = r;
                    effX = x;
                    effY = y;
                    effAmt = 0.6f;
                    effHeld = true;
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                }
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_POINTER_UP) {
                releasePointer(id);
                if (pressRect != null && pressPtr == id) {
                    effHeld = false;
                    RectF r = pressRect;
                    pressRect = null;
                    if (hitAt(x, y) == r) activate(r);
                }
            } else if (act == MotionEvent.ACTION_CANCEL) {
                for (int p = 0; p < ptrLane.length; p++) releasePointer(p);
                effHeld = false;
                pressRect = null;
            }
        }
        return true;
    }

    // ================= LOOP =================
    @Override
    public void run() {
        while (running) {
            long t0 = System.currentTimeMillis();
            if (W == 0) {
                try { Thread.sleep(16); } catch (InterruptedException e) { }
                continue;
            }
            synchronized (lock) {
                update();
            }
            Canvas c = null;
            try {
                // kanvas GPU (Android 8+) supaya efek 3D dan petir tetap mulus
                c = android.os.Build.VERSION.SDK_INT >= 26
                        ? getHolder().lockHardwareCanvas() : getHolder().lockCanvas();
                if (c != null) renderFrame(c);
            } finally {
                if (c != null) getHolder().unlockCanvasAndPost(c);
            }
            long dt = System.currentTimeMillis() - t0;
            if (dt < 16) {
                try { Thread.sleep(16 - dt); } catch (InterruptedException e) { }
            }
        }
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        running = true;
        thread = new Thread(this);
        thread.start();
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) {
        synchronized (lock) {
            layout(w, h);
        }
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        running = false;
        try {
            if (thread != null) thread.join();
        } catch (InterruptedException e) { }
    }
}
