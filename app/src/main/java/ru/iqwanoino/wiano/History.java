package ru.iqwanoino.wiano;

import android.content.SharedPreferences;
import java.util.ArrayList;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Riwayat permainan (disimpan di SharedPreferences sebagai JSON, terbaru di depan).
 * Skill = skor / (jumlah not x 300), karena setiap not PERFECT bernilai 300.
 * Bintang: 3 = 100%, 2 = minimal 66%, 1 = minimal 33%.
 */
final class History {

    static final int MAX_ENTRIES = 50;
    static final int MAX_PER_NOTE = 300;
    private static final String KEY = "history";

    static final class Entry {
        String uri, name;
        int speed, score, skill, stars;
        long time;
    }

    private History() { }

    static int skillPercent(int score, int totalNotes) {
        if (totalNotes <= 0) return 0;
        return Math.min(100, (int) ((long) score * 100 / ((long) totalNotes * MAX_PER_NOTE)));
    }

    static int stars(int skill) {
        if (skill >= 100) return 3;
        if (skill >= 66) return 2;
        if (skill >= 33) return 1;
        return 0;
    }

    static synchronized void add(SharedPreferences p, String uri, String name, int speed, int score, int totalNotes) {
        Entry e = new Entry();
        e.uri = uri;
        e.name = name;
        e.speed = speed;
        e.score = score;
        e.skill = skillPercent(score, totalNotes);
        e.stars = stars(e.skill);
        e.time = System.currentTimeMillis();
        ArrayList<Entry> list = list(p);
        list.add(0, e);
        while (list.size() > MAX_ENTRIES) list.remove(list.size() - 1);
        JSONArray arr = new JSONArray();
        try {
            for (Entry x : list) {
                JSONObject o = new JSONObject();
                o.put("uri", x.uri);
                o.put("name", x.name);
                o.put("speed", x.speed);
                o.put("score", x.score);
                o.put("skill", x.skill);
                o.put("stars", x.stars);
                o.put("time", x.time);
                arr.put(o);
            }
            p.edit().putString(KEY, arr.toString()).apply();
        } catch (Exception ex) {
            // riwayat gagal disimpan: permainan tetap berjalan
        }
    }

    static ArrayList<Entry> list(SharedPreferences p) {
        ArrayList<Entry> out = new ArrayList<Entry>();
        try {
            JSONArray arr = new JSONArray(p.getString(KEY, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Entry e = new Entry();
                e.uri = o.optString("uri", "");
                e.name = o.optString("name", "Lagu");
                e.speed = o.optInt("speed", 1);
                e.score = o.optInt("score", 0);
                e.skill = o.optInt("skill", 0);
                e.stars = o.optInt("stars", 0);
                e.time = o.optLong("time", 0);
                if (e.uri.length() > 0) out.add(e);
            }
        } catch (Exception ex) {
            // data rusak: dianggap kosong
        }
        return out;
    }
}
