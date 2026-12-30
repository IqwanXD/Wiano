package ru.iqwanoino.wiano;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.net.Uri;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.security.MessageDigest;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

/**
 * Memuat lagu secepat mungkin:
 *  1. analisis langsung dimulai di latar belakang begitu lagu dipilih,
 *  2. hasilnya disimpan di cache, jadi lagu yang sama berikutnya langsung siap.
 */
final class SongLoader {

    private static final int MAGIC = 0x57490002;   // naikkan bila cara analisis berubah

    private static String currentUri;
    private static FutureTask<ChartBuilder.Analysis> task;
    private static volatile int percent;

    private SongLoader() { }

    static int percent() { return percent; }

    static synchronized FutureTask<ChartBuilder.Analysis> prefetch(Context context, final Uri uri) {
        final String key = uri.toString();
        if (task != null && key.equals(currentUri)) return task;
        final Context ctx = context.getApplicationContext();
        currentUri = key;
        percent = 0;
        task = new FutureTask<ChartBuilder.Analysis>(new Callable<ChartBuilder.Analysis>() {
            public ChartBuilder.Analysis call() throws Exception {
                return load(ctx, uri);
            }
        });
        new Thread(task).start();
        return task;
    }

    /** Tunggu hasil analisis. Dipanggil dari thread latar, bukan UI thread. */
    static ChartBuilder.Analysis get(Context ctx, Uri uri) throws Exception {
        FutureTask<ChartBuilder.Analysis> t = prefetch(ctx, uri);
        try {
            return t.get();
        } catch (ExecutionException e) {
            synchronized (SongLoader.class) {
                if (task == t) task = null;   // boleh dicoba lagi
            }
            Throwable c = e.getCause();
            if (c instanceof Exception) throw (Exception) c;
            throw new Exception("Lagu gagal dimuat (memori tidak cukup?)");
        }
    }

    private static ChartBuilder.Analysis load(Context ctx, final Uri uri) throws Exception {
        File file = cacheFile(ctx, uri);
        ChartBuilder.Analysis a = read(file);
        if (a != null) return a;
        final String key = uri.toString();
        a = BeatAnalyzer.analyze(ctx, uri, new BeatAnalyzer.Progress() {
            public void at(int p) {
                synchronized (SongLoader.class) {
                    if (key.equals(currentUri)) percent = p;
                }
            }
        });
        if (ChartBuilder.arrange(a, 4, false).t.length < 8)
            throw new Exception("Beat tidak terdeteksi, coba lagu lain");
        write(file, a);
        return a;
    }

    private static File cacheFile(Context ctx, Uri uri) throws Exception {
        long size = -1;
        try {
            AssetFileDescriptor fd = ctx.getContentResolver().openAssetFileDescriptor(uri, "r");
            if (fd != null) {
                size = fd.getLength();
                fd.close();
            }
        } catch (Exception e) { }
        byte[] d = MessageDigest.getInstance("MD5").digest((uri.toString() + "|" + size).getBytes("UTF-8"));
        StringBuilder name = new StringBuilder("chart_");
        for (byte b : d) name.append(String.format("%02x", b & 0xFF));
        return new File(ctx.getCacheDir(), name.toString());
    }

    private static ChartBuilder.Analysis read(File f) {
        if (!f.exists()) return null;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f)))) {
            if (in.readInt() != MAGIC) return null;
            int n = in.readInt();
            if (n < 0 || n > 200000) return null;
            ChartBuilder.Analysis a = new ChartBuilder.Analysis();
            a.t = new float[n];
            a.kind = new int[n];
            a.val = new float[n];
            a.dur = new float[n];
            for (int i = 0; i < n; i++) {
                a.t[i] = in.readFloat();
                a.kind[i] = in.readByte();
                a.val[i] = in.readFloat();
                a.dur[i] = in.readFloat();
            }
            return a;
        } catch (Exception e) {
            return null;
        }
    }

    private static void write(File f, ChartBuilder.Analysis a) {
        File tmp = new File(f.getPath() + ".tmp");
        try {
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))) {
                out.writeInt(MAGIC);
                out.writeInt(a.t.length);
                for (int i = 0; i < a.t.length; i++) {
                    out.writeFloat(a.t[i]);
                    out.writeByte(a.kind[i]);
                    out.writeFloat(a.val[i]);
                    out.writeFloat(a.dur[i]);
                }
            }
            if (!tmp.renameTo(f)) tmp.delete();
        } catch (Exception e) {
            tmp.delete();
        }
    }
}
