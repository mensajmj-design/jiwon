package kr.evmap;

import android.content.Context;
import android.content.SharedPreferences;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** All that the app keeps, in its private storage on this phone. */
final class Store {
    private final SharedPreferences p;

    Store(Context c) { p = c.getApplicationContext().getSharedPreferences("evmap", Context.MODE_PRIVATE); }

    String apiKey() { return p.getString("key", ""); }
    void apiKey(String s) { p.edit().putString("key", s.trim()).apply(); }

    Plan plan() {
        try { return Plan.fromJson(p.getString("plan", "{\"items\":[]}")); } catch (JSONException e) { return new Plan(); }
    }
    void plan(Plan plan) { p.edit().putString("plan", plan.toJson()).apply(); }

    List<Station> stations() {
        List<Station> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString("stations", "[]"));
            for (int n = 0; n < a.length(); n++) out.add(Station.fromJson(a.getJSONObject(n)));
        } catch (JSONException e) { out.clear(); }
        return out;
    }
    void stations(List<Station> list) {
        JSONArray a = new JSONArray();
        for (Station s : list) a.put(s.toJson());
        p.edit().putString("stations", a.toString()).apply();
    }

    List<Charger> chargers() {
        List<Charger> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString("chargers", "[]"));
            for (int n = 0; n < a.length(); n++) out.add(Charger.fromApi(a.getJSONObject(n)));
        } catch (JSONException e) { out.clear(); }
        return out;
    }
    void loaded(List<Charger> list, long now) {
        JSONArray a = new JSONArray();
        try { for (Charger c : list) a.put(c.toJson()); } catch (JSONException e) { throw new IllegalStateException(e); }
        p.edit().putString("chargers", a.toString()).putLong("at", now).putString("error", "").apply();
    }
    void failed(String why) { p.edit().putString("error", why).apply(); }

    long loadedAt() { return p.getLong("at", 0); }
    String error() { return p.getString("error", ""); }

    String loadedWords() {
        long at = loadedAt();
        if (at == 0) return "";
        SimpleDateFormat day = new SimpleDateFormat("yyyyMMdd", Locale.KOREA);
        boolean today = day.format(new Date(at)).equals(day.format(new Date()));
        return new SimpleDateFormat(today ? "HH:mm" : "M/d HH:mm", Locale.KOREA).format(new Date(at)) + " 기준";
    }
}
