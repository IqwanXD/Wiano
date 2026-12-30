package ru.iqwanoino.wiano;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;

/**
 * Membuat chart dari sinyal mono yang sudah di-decimate (mis. 12000 Hz).
 * Setiap jenis bunyi punya zona jalur sendiri supaya pola terasa masuk akal:
 *   kick (sub bass, < 100 Hz)   -> jalur 0 (kiri)
 *   bass (100-220 Hz)           -> jalur 1
 *   snare/clap (1.5-3 kHz)      -> jalur 2
 *   hi-hat (3-5.5 kHz)          -> jalur 3 (kanan)
 *   vokal (YIN)                 -> jalur dari tinggi nada, rendah di kiri, tinggi di kanan
 * (contoh di atas untuk 4 kolom; 2..6 kolom disebar proporsional)
 * Semua tile punya panjang visual yang sama (TILE_DUR), jadi tinggi tile seragam.
 * Tanpa dependensi Android supaya bisa diuji di PC.
 */
final class ChartBuilder {

    static final class Chart {
        float[] t = new float[0];     // waktu mulai not (detik)
        int[] lane = new int[0];      // jalur 0..kolom-1
        float[] dur = new float[0];   // panjang tile (detik), selalu TILE_DUR
        float[] hold = new float[0];  // lama tahan not panjang (detik), 0 = ketuk biasa
    }

    static final float HOLD_MIN = 0.4f, HOLD_MAX = 1.5f, HOLD_EVERY = 2.5f;
    static final float GLOBAL_SPACING = 0.25f; // jarak minimal antar not di SEMUA jalur: tile berurutan, tidak sejajar
    static final float LANE_GAP = 0.10f;      // jarak kosong antar tile di satu jalur (detik)
    static final float TILE_DUR = 0.22f;      // tinggi tile seragam (detik) untuk semua jenis
    static final int FFT_N = 512, HOP = 64;
    static double THR_MUL = 2.5;      // ambang = rata-rata fluks x 2,5 (uji: nol false positive)
    static double VOC_HPF = 160;      // high-pass untuk vokal (Hz); uji: 160 Hz lebih bersih dari kick
    static final double ONSET_OFFSET = 0.014;  // koreksi kelambatan jendela FFT (uji: -14 ms)

    static final int KIND_BASS = 0, KIND_VOC = 1, KIND_DRUM = 2;

    private ChartBuilder() { }

    static final class Note {
        final float t;
        final float val;
        final int kind;
        final float dur;
        Note(float t, float val, int kind, float dur) {
            this.t = t; this.val = val; this.kind = kind; this.dur = dur;
        }
    }

    /** Hasil analisis audio. Tidak bergantung jumlah kolom, jadi bisa disimpan dan dipakai ulang. */
    static final class Analysis {
        float[] t;        // waktu (detik), sudah terurut
        int[] kind;       // KIND_*
        float[] val;      // bass/drum: jalur dasar 0..3; vokal: nada MIDI
        float[] dur;      // lama nada vokal (detik), 0 untuk bass/drum
    }

    /** Bagian berat: cukup sekali per lagu. Bass+drum dan vokal dikerjakan bersamaan. */
    static Analysis analyze(final float[] x, final int rate) {
        final ArrayList<ArrayList<float[]>> vocOut = new ArrayList<ArrayList<float[]>>();
        final Throwable[] err = new Throwable[1];
        Thread vt = new Thread() {
            public void run() {
                try { vocOut.add(vocalNotes(x, rate)); }
                catch (Throwable e) { err[0] = e; }
            }
        };
        vt.start();
        ArrayList<ArrayList<float[]>> flux = fluxOnsets(x, rate, new double[][]{
                {30, 100, 220},           // bass: {waktu, rasio sub}
                {1500, 3000, 5500}});     // drum
        join(vt);
        if (err[0] != null || vocOut.isEmpty()) throw new RuntimeException("Analisis gagal", err[0]);

        ArrayList<Note> all = new ArrayList<Note>();
        for (float[] b : flux.get(0)) all.add(new Note(b[0], b[1] >= 0.5f ? 0 : 1, KIND_BASS, 0));
        for (float[] d : flux.get(1)) all.add(new Note(d[0], d[1] >= 0.5f ? 2 : 3, KIND_DRUM, 0));
        for (float[] n : vocOut.get(0)) all.add(new Note(n[0], n[1], KIND_VOC, n[2]));
        // urut waktu; bila bersamaan, bass didahulukan, lalu vokal, lalu drum
        Collections.sort(all, new Comparator<Note>() {
            public int compare(Note a, Note b) {
                int c = Float.compare(a.t, b.t);
                return c != 0 ? c : Integer.compare(prio(a.kind), prio(b.kind));
            }
        });
        Analysis r = new Analysis();
        int n = all.size();
        r.t = new float[n];
        r.kind = new int[n];
        r.val = new float[n];
        r.dur = new float[n];
        for (int i = 0; i < n; i++) {
            Note o = all.get(i);
            r.t[i] = o.t;
            r.kind[i] = o.kind;
            r.val[i] = o.val;
            r.dur[i] = o.dur;
        }
        return r;
    }

    /** Bagian ringan (milidetik): sebar not ke 2..6 kolom, dan opsional buat not panjang. */
    static Chart arrange(Analysis a, int lanes, boolean longNotes) {
        int n = a.t.length;
        // kuantil tinggi nada vokal menentukan jalur
        int nv = 0;
        for (int i = 0; i < n; i++) if (a.kind[i] == KIND_VOC) nv++;
        float[] sorted = new float[nv];
        for (int i = 0, j = 0; i < n; i++) if (a.kind[i] == KIND_VOC) sorted[j++] = a.val[i];
        Arrays.sort(sorted);

        // Tiap jalur: not baru hanya boleh mulai setelah tile sebelumnya selesai + jarak.
        // Kalau jalur preferensi dan tetangganya penuh, not dibuang daripada ditumpuk.
        float[] laneEnd = new float[lanes];
        Arrays.fill(laneEnd, -99f);
        int[] turn = new int[4];
        float lastT = -99f, blockUntil = -99f, lastHoldEnd = 0f;
        float[] ot = new float[n], oh = new float[n];
        int[] ol = new int[n];
        int m = 0;
        for (int i = 0; i < n; i++) {
            float t = a.t[i];
            // satu baris waktu = satu tile: not yang terlalu dekat dengan not sebelumnya dibuang
            if (t < blockUntil || t - lastT < GLOBAL_SPACING) continue;
            lastT = t;

            int pref;
            if (a.kind[i] == KIND_VOC) {
                pref = 0;
                for (int q = 1; q < lanes; q++) if (a.val[i] >= sorted[q * nv / lanes]) pref = q;
            } else {
                int base = (int) a.val[i];
                float pos = base * (lanes - 1) / 3f;
                // lebih dari 4 kolom: bergantian kiri/kanan supaya semua kolom terpakai
                pref = lanes > 4 ? (turn[base]++ % 2 == 0 ? (int) Math.floor(pos) : (int) Math.ceil(pos))
                        : Math.round(pos);
            }
            int lane = pickFree(pref, t, laneEnd);
            if (lane < 0) continue;

            float hold = 0f;
            float since = t - lastHoldEnd;
            if (longNotes && since > HOLD_EVERY) {
                // nada vokal yang ditahan di sekitar not ini
                float sus = 0f;
                for (int k = i; k < n && a.t[k] - t < GLOBAL_SPACING; k++) sus = Math.max(sus, a.dur[k]);
                // utamakan nada panjang; kalau lama tidak ada, syaratnya dilonggarkan
                if (sus >= HOLD_MIN || (since > 6f && sus >= 0.2f) || (since > 9f && a.kind[i] == KIND_BASS)) {
                    hold = Math.max(0.6f, Math.min(sus, HOLD_MAX));
                    lastHoldEnd = t + hold;
                    blockUntil = t + hold + GLOBAL_SPACING;   // selama ditahan tidak ada not lain
                }
            }
            laneEnd[lane] = t + Math.max(TILE_DUR, hold) + LANE_GAP;
            ot[m] = t;
            ol[m] = lane;
            oh[m] = hold;
            m++;
        }

        Chart c = new Chart();
        c.t = Arrays.copyOf(ot, m);
        c.lane = Arrays.copyOf(ol, m);
        c.hold = Arrays.copyOf(oh, m);
        c.dur = new float[m];
        Arrays.fill(c.dur, TILE_DUR);
        return c;
    }

    static Chart build(float[] x, int rate) {
        return arrange(analyze(x, rate), 4, false);
    }

    static void join(Thread t) {
        boolean interrupted = false;
        while (true) {
            try { t.join(); break; }
            catch (InterruptedException e) { interrupted = true; }
        }
        if (interrupted) Thread.currentThread().interrupt();
    }

    static int threads() {
        return Math.max(1, Math.min(8, Runtime.getRuntime().availableProcessors()));
    }

    interface Range { void run(int from, int to); }

    /** Bagi indeks 0..n ke beberapa core. Tiap potongan menulis ke indeksnya sendiri. */
    static void parallel(int n, final Range job) {
        int k = threads();
        Thread[] ts = new Thread[k];
        final Throwable[] err = new Throwable[1];
        for (int i = 0; i < k; i++) {
            final int from = (int) ((long) n * i / k), to = (int) ((long) n * (i + 1) / k);
            ts[i] = new Thread() {
                public void run() {
                    try { job.run(from, to); }
                    catch (Throwable e) { err[0] = e; }
                }
            };
            ts[i].start();
        }
        for (Thread t : ts) join(t);
        if (err[0] != null) throw new RuntimeException("Analisis gagal", err[0]);
    }

    static int prio(int kind) {
        return kind == KIND_BASS ? 0 : (kind == KIND_VOC ? 1 : 2);
    }

    /** Jalur preferensi kalau sudah bebas; jika tidak, jalur terdekat yang bebas; jika tidak ada, -1. */
    static int pickFree(int pref, float t, float[] laneEnd) {
        if (t >= laneEnd[pref]) return pref;
        for (int d = 1; d < laneEnd.length; d++) {
            if (pref - d >= 0 && t >= laneEnd[pref - d]) return pref - d;
            if (pref + d < laneEnd.length && t >= laneEnd[pref + d]) return pref + d;
        }
        return -1;
    }

    // ================= ONSET (spectral flux) =================
    /**
     * Onset dari fluks spektrum untuk beberapa pita {loHz, midHz, hiHz} sekaligus (FFT cukup sekali).
     * Tiap onset membawa rasio energi di bawah midHz (0..1), dipakai untuk membedakan dua bunyi
     * dalam pita yang sama (kick vs bass, snare vs hi-hat). Hasil per pita: {waktu detik, rasio bawah}.
     */
    static ArrayList<ArrayList<float[]>> fluxOnsets(final float[] x, int rate, double[][] bands) {
        final int frames = (x.length - FFT_N) / HOP + 1;
        final int nb = bands.length;
        ArrayList<ArrayList<float[]>> result = new ArrayList<ArrayList<float[]>>();
        if (frames < 20) {
            for (int b = 0; b < nb; b++) result.add(new ArrayList<float[]>());
            return result;
        }
        final double[] win = new double[FFT_N];
        for (int n = 0; n < FFT_N; n++) win[n] = 0.5 - 0.5 * Math.cos(2 * Math.PI * n / (FFT_N - 1));
        final int[] kLo = new int[nb], kMid = new int[nb], kHi = new int[nb];
        int max = 0;
        for (int b = 0; b < nb; b++) {
            double hi = Math.min(bands[b][2], 0.45 * rate);   // di bawah Nyquist
            kLo[b] = (int) Math.ceil(bands[b][0] * FFT_N / rate);
            kMid[b] = (int) Math.floor(bands[b][1] * FFT_N / rate);
            kHi[b] = (int) Math.floor(hi * FFT_N / rate);
            max = Math.max(max, kHi[b]);
        }
        final int kMax = max;
        final double[][] flux = new double[nb][frames], low = new double[nb][frames];

        parallel(frames, new Range() {
            public void run(int from, int to) {
                double[] re = new double[FFT_N], im = new double[FFT_N];
                double[] prev = new double[kMax + 1], cur = new double[kMax + 1];
                // potongan selain pertama butuh spektrum frame sebelumnya
                for (int f = Math.max(0, from - 1); f < to; f++) {
                    int s = f * HOP;
                    for (int n = 0; n < FFT_N; n++) {
                        re[n] = x[s + n] * win[n];
                        im[n] = 0;
                    }
                    fft(re, im);
                    // magnitudo linear (bukan log): bin kebocoran kecil tidak ikut memicu onset palsu
                    for (int k = 0; k <= kMax; k++) cur[k] = Math.sqrt(re[k] * re[k] + im[k] * im[k]) / FFT_N;
                    if (f >= from) {
                        for (int b = 0; b < nb; b++) {
                            double fl = 0, fLow = 0;
                            for (int k = kLo[b]; k <= kHi[b]; k++) {
                                double d = cur[k] - prev[k];
                                if (d > 0) {
                                    fl += d;
                                    if (k <= kMid[b]) fLow += d;
                                }
                            }
                            flux[b][f] = fl;
                            low[b][f] = fl > 0 ? fLow / fl : 0;
                        }
                    }
                    double[] tmp = prev; prev = cur; cur = tmp;
                }
            }
        });

        for (int b = 0; b < nb; b++) result.add(pickPeaks(flux[b], low[b], rate));
        return result;
    }

    static ArrayList<float[]> pickPeaks(double[] flux, double[] low, int rate) {
        ArrayList<float[]> out = new ArrayList<float[]>();
        int frames = flux.length;
        double[] pre = new double[frames + 1];
        for (int f = 0; f < frames; f++) pre[f + 1] = pre[f] + flux[f];
        int minGap = Math.max(1, (int) (0.12 * rate / HOP));
        int lastF = -100000;
        for (int f = 3; f < frames - 3; f++) {
            int a = Math.max(0, f - 40), b = Math.min(frames, f + 40);
            double mean = (pre[b] - pre[a]) / (b - a);
            double thr = mean * THR_MUL + 1e-6;
            double v = flux[f];
            if (v < thr) continue;
            boolean peak = true;
            for (int k = -3; k <= 3 && peak; k++) {
                if (k == 0) continue;
                if (flux[f + k] > v || (k > 0 && flux[f + k] == v)) peak = false;
            }
            if (!peak) continue;
            if (f - lastF < minGap) continue;
            lastF = f;
            float t = (float) ((f * HOP + FFT_N / 4.0) / rate + ONSET_OFFSET);
            out.add(new float[]{t, (float) low[f]});
        }
        return out;
    }

    private static final double[] COS = new double[FFT_N / 2], SIN = new double[FFT_N / 2];
    static {
        for (int i = 0; i < FFT_N / 2; i++) {
            COS[i] = Math.cos(-2 * Math.PI * i / FFT_N);
            SIN[i] = Math.sin(-2 * Math.PI * i / FFT_N);
        }
    }

    static void fft(double[] re, double[] im) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) {
                double t = re[i]; re[i] = re[j]; re[j] = t;
                t = im[i]; im[i] = im[j]; im[j] = t;
            }
        }
        for (int len = 2; len <= n; len <<= 1) {
            int half = len / 2, step = n / len;
            for (int i = 0; i < n; i += len) {
                for (int j = 0; j < half; j++) {
                    int a = i + j, b = a + half;
                    double cr = COS[j * step], ci = SIN[j * step];
                    double xr = re[b] * cr - im[b] * ci;
                    double xi = re[b] * ci + im[b] * cr;
                    re[b] = re[a] - xr; im[b] = im[a] - xi;
                    re[a] += xr; im[a] += xi;
                }
            }
        }
    }

    // ================= VOKAL (YIN) =================
    /** Daftar {waktu mulai detik, nada MIDI, durasi detik} untuk setiap nada vokal yang stabil. */
    static ArrayList<float[]> vocalNotes(float[] x, int rate) {
        ArrayList<float[]> notes = new ArrayList<float[]>();
        final int W = 512, tMin = Math.max(2, rate / 1000), tMax = rate / 100;
        if (x.length < W + tMax + 2) return notes;

        // high-pass 120 Hz: buang bass supaya YIN tidak mengunci ke bass
        double rc = 1.0 / (2 * Math.PI * VOC_HPF), dt = 1.0 / rate, al = rc / (rc + dt);
        final float[] y = new float[x.length];
        double px = 0, py = 0;
        for (int n = 0; n < x.length; n++) {
            double yy = al * (py + x[n] - px);
            y[n] = (float) yy;
            px = x[n];
            py = yy;
        }

        final int hop = Math.max(1, Math.round(0.02f * rate));
        float minSeg = 0.12f;

        int room = y.length - W - tMax;
        final int count = room > 0 ? (room + hop - 1) / hop : 0;
        final float[] pitch = new float[count];
        final int rt = rate, lo = tMin, hi = tMax;
        parallel(count, new Range() {
            public void run(int from, int to) {
                double[] cm = new double[hi + 1];
                for (int i = from; i < to; i++) pitch[i] = yin(y, i * hop, W, lo, hi, rt, cm);
            }
        });

        boolean open = false;
        float segStart = 0, segMean = 0, segSum = 0;
        ArrayList<Float> segVals = new ArrayList<Float>();

        for (int i = 0; i < count; i++) {
            int s = i * hop;
            float midi = pitch[i];
            // awal jendela YIN, dikurangi 20 ms (uji: deteksi vokal terlambat ~40 ms dari pusat jendela)
            float ts = s / (float) rate - 0.02f;
            if (!Float.isNaN(midi)) {
                if (open && Math.abs(midi - segMean) <= 0.6f) {
                    segVals.add(midi);
                    segSum += midi;
                    segMean = segSum / segVals.size();
                } else {
                    if (open) closeSeg(notes, segStart, segVals, hop, rate, minSeg);
                    open = true;
                    segStart = ts;
                    segVals.clear();
                    segVals.add(midi);
                    segSum = midi;
                    segMean = midi;
                }
            } else if (open) {
                closeSeg(notes, segStart, segVals, hop, rate, minSeg);
                open = false;
                segVals.clear();
            }
        }
        if (open) closeSeg(notes, segStart, segVals, hop, rate, minSeg);
        return notes;
    }

    /** Nada (MIDI) satu jendela, atau NaN. Berhenti menghitung begitu lembah pertama ditemukan. */
    static float yin(float[] y, int s, int W, int tMin, int tMax, int rate, double[] cm) {
        double en = 0;
        for (int j = 0; j < W; j++) en += (double) y[s + j] * y[s + j];
        if (!(Math.sqrt(en / W) > 0.004)) return Float.NaN;

        cm[0] = 1;
        double run = 0;
        int tau = -1;
        for (int t = 1; t <= tMax; t++) {
            double sum = 0;
            for (int j = 0; j < W; j++) {
                double df = y[s + j] - y[s + j + t];
                sum += df * df;
            }
            run += sum;
            cm[t] = run > 0 ? sum * t / run : 1;
            if (tau < 0) {
                if (t >= tMin && t < tMax && cm[t] < 0.15) tau = t;
            } else if (t < tMax && cm[t] < cm[tau]) {
                tau = t;
            } else {
                break;
            }
        }
        if (tau < 0) {
            double best = 1e9;
            for (int t = tMin; t < tMax; t++) {
                if (cm[t] < best) { best = cm[t]; tau = t; }
            }
            if (best > 0.3) tau = -1;
        }
        if (tau > tMin && tau < tMax) {
            double a0 = cm[tau - 1], b0 = cm[tau], c0 = cm[tau + 1];
            double den = 2 * (2 * b0 - a0 - c0);
            double shift = den != 0 ? (a0 - c0) / den : 0;
            double f0 = rate / (tau + shift);
            return (float) (69 + 12 * Math.log(f0 / 440.0) / Math.log(2));
        } else if (tau > 0) {
            return (float) (69 + 12 * Math.log(rate / (double) tau / 440.0) / Math.log(2));
        }
        return Float.NaN;
    }

    private static void closeSeg(ArrayList<float[]> notes, float start, ArrayList<Float> vals,
                                 int hop, int rate, float minSeg) {
        float dur = vals.size() * (float) hop / rate;
        if (dur < minSeg || vals.isEmpty()) return;
        float[] arr = new float[vals.size()];
        for (int i = 0; i < arr.length; i++) arr[i] = vals.get(i);
        Arrays.sort(arr);
        notes.add(new float[]{start, arr[arr.length / 2], dur});
    }
}
