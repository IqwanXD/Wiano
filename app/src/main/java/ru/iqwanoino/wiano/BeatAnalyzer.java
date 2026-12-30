package ru.iqwanoino.wiano;

import android.content.Context;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.Arrays;

/** Decode audio ke mono yang di-decimate lalu analisis lewat ChartBuilder. */
public class BeatAnalyzer {

    /** Kemajuan pemuatan 0..100. */
    interface Progress { void at(int percent); }

    static ChartBuilder.Analysis analyze(Context ctx, Uri uri, Progress progress) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec codec = null;
        float[] mono;
        int rate;
        int nOut = 0;
        try {
            ex.setDataSource(ctx, uri, null);
            int track = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String m = f.getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("audio/")) {
                    track = i;
                    fmt = f;
                    break;
                }
            }
            if (track < 0) throw new Exception("File ini bukan audio");
            ex.selectTrack(track);
            String mime = fmt.getString(MediaFormat.KEY_MIME);
            int sr = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            long durUs = fmt.containsKey(MediaFormat.KEY_DURATION) ? fmt.getLong(MediaFormat.KEY_DURATION) : 0;

            // decimasi: 44,1/48 kHz -> 11-12 kHz. Cukup untuk bass dan vokal, dan menghemat memori.
            int dec = sr >= 32000 ? 4 : 2;
            rate = sr / dec;
            mono = new float[durUs > 0 ? (int) (durUs / 1000000L * rate) + 1024 : 1 << 20];
            double acc = 0;
            int cnt = 0;

            codec = startDecoder(mime, fmt);

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inEOS = false, outEOS = false, floatPcm = false;
            short[] sbuf = new short[0];
            float[] fbuf = new float[0];
            int shown = -1;
            while (!outEOS) {
                // isi semua buffer input yang kosong tanpa menunggu
                while (!inEOS) {
                    int ii = codec.dequeueInputBuffer(0);
                    if (ii < 0) break;
                    ByteBuffer ib = codec.getInputBuffer(ii);
                    int size = ex.readSampleData(ib, 0);
                    if (size < 0) {
                        codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        inEOS = true;
                    } else {
                        codec.queueInputBuffer(ii, 0, size, ex.getSampleTime(), 0);
                        ex.advance();
                    }
                }
                // lalu kuras semua output yang sudah siap
                int oi = codec.dequeueOutputBuffer(info, 2000);
                while (oi >= 0 || oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        MediaFormat of = codec.getOutputFormat();
                        floatPcm = of.containsKey(MediaFormat.KEY_PCM_ENCODING)
                                && of.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT;
                        if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT))
                            ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    } else {
                        ByteBuffer ob = codec.getOutputBuffer(oi);
                        ob.position(info.offset);
                        ob.limit(info.offset + info.size);
                        ob = ob.slice().order(ByteOrder.LITTLE_ENDIAN);
                        // salin satu blok sekaligus (jauh lebih cepat daripada get() per sampel)
                        int avail;
                        if (floatPcm) {
                            FloatBuffer fb = ob.asFloatBuffer();
                            avail = fb.remaining();
                            if (fbuf.length < avail) fbuf = new float[avail];
                            fb.get(fbuf, 0, avail);
                        } else {
                            ShortBuffer sb = ob.asShortBuffer();
                            avail = sb.remaining();
                            if (sbuf.length < avail) sbuf = new short[avail];
                            sb.get(sbuf, 0, avail);
                        }
                        codec.releaseOutputBuffer(oi, false);
                        int frames = avail / ch;
                        for (int f = 0, p = 0; f < frames; f++) {
                            double s = 0;
                            for (int c = 0; c < ch; c++, p++) {
                                s += floatPcm ? fbuf[p] : sbuf[p] / 32768.0;
                            }
                            acc += s / ch;
                            if (++cnt == dec) {
                                if (nOut == mono.length) mono = Arrays.copyOf(mono, nOut * 2);
                                mono[nOut++] = (float) (acc / dec);
                                acc = 0;
                                cnt = 0;
                            }
                        }
                        if (durUs > 0) {
                            int pct = (int) Math.min(70, info.presentationTimeUs * 70 / durUs);
                            if (pct != shown) progress.at(shown = pct);
                        }
                        if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outEOS = true;
                            break;
                        }
                    }
                    oi = codec.dequeueOutputBuffer(info, 0);
                }
            }
            codec.stop();
        } finally {
            if (codec != null) codec.release();
            ex.release();
        }

        if (nOut < rate) throw new Exception("Lagu terlalu pendek");
        mono = Arrays.copyOf(mono, nOut);
        progress.at(75);
        return ChartBuilder.analyze(mono, rate);
    }

    /** Minta decoder bekerja secepatnya; kalau perangkat menolak, pakai pengaturan biasa. */
    private static MediaCodec startDecoder(String mime, MediaFormat fmt) throws Exception {
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            MediaCodec fast = MediaCodec.createDecoderByType(mime);
            try {
                fmt.setInteger(MediaFormat.KEY_PRIORITY, 1);
                fmt.setInteger(MediaFormat.KEY_OPERATING_RATE, Short.MAX_VALUE);
                fast.configure(fmt, null, null, 0);
                fast.start();
                return fast;
            } catch (Exception e) {
                fast.release();
                fmt.setInteger(MediaFormat.KEY_OPERATING_RATE, 0);
            }
        }
        MediaCodec codec = MediaCodec.createDecoderByType(mime);
        codec.configure(fmt, null, null, 0);
        codec.start();
        return codec;
    }
}
