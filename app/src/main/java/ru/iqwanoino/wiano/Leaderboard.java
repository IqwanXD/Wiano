package ru.iqwanoino.wiano;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import org.json.JSONObject;

/**
 * Leaderboard lewat Firebase Realtime Database (REST, tanpa SDK).
 * Aturan database TRUE/TRUE: tidak perlu login.
 */
final class Leaderboard {

    /**
     * GANTI dengan URL Realtime Database Anda, contoh:
     * https://nama-proyek-default-rtdb.firebaseio.com  (tanpa garis miring di akhir)
     */
    static final String DB_URL = "https://GANTI-PROJECT-ID-default-rtdb.firebaseio.com";
    static final String PATH = "/scores.json";

    static final class Entry {
        String name = "Pemain";
        String song = "";
        String speed = "";
        int score;
    }

    private Leaderboard() { }

    static boolean configured() {
        return !DB_URL.contains("GANTI-");
    }

    /** Ambil n skor tertinggi, urut dari yang terbesar. */
    static ArrayList<Entry> fetchTop(int n) throws Exception {
        String q = "?orderBy=" + URLEncoder.encode("\"score\"", "UTF-8") + "&limitToLast=" + n;
        String body = request("GET", DB_URL + PATH + q, null).trim();
        ArrayList<Entry> out = new ArrayList<Entry>();
        if (body.length() == 0 || body.equals("null")) return out;
        JSONObject root = new JSONObject(body);
        Iterator<String> keys = root.keys();
        while (keys.hasNext()) {
            JSONObject o = root.getJSONObject(keys.next());
            Entry e = new Entry();
            e.name = o.optString("name", "Pemain");
            e.song = o.optString("song", "");
            e.speed = o.optString("speed", "");
            e.score = o.optInt("score", 0);
            out.add(e);
        }
        Collections.sort(out, new Comparator<Entry>() {
            public int compare(Entry a, Entry b) { return b.score - a.score; }
        });
        return out;
    }

    /** Kirim satu skor. Dipanggil dari thread latar belakang. */
    static void submit(String name, int score, String song, String speed) throws Exception {
        JSONObject o = new JSONObject();
        o.put("name", name);
        o.put("score", score);
        o.put("song", song);
        o.put("speed", speed);
        o.put("ts", System.currentTimeMillis());
        request("POST", DB_URL + PATH, o.toString());
    }

    static String request(String method, String address, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        try {
            c.setRequestMethod(method);
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                OutputStream os = c.getOutputStream();
                os.write(body.getBytes("UTF-8"));
                os.close();
            }
            int code = c.getResponseCode();
            InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String res = is == null ? "" : read(is);
            if (code >= 400) throw new Exception("HTTP " + code + " " + res);
            return res;
        } finally {
            c.disconnect();
        }
    }

    static String read(InputStream is) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
        is.close();
        return bo.toString("UTF-8");
    }
}
