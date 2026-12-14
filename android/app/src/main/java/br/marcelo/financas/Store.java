package br.marcelo.financas;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;

/** Fila de compras detectadas nas notificações, guardada no aparelho até serem lançadas ou ignoradas. */
public class Store {
    private static final String PREFS = "financas", KEY = "pending";
    private static final int MAX = 60;

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    public static synchronized JSONArray list(Context c) {
        try { return new JSONArray(prefs(c).getString(KEY, "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    private static void save(Context c, JSONArray a) { prefs(c).edit().putString(KEY, a.toString()).apply(); }

    /** Retorna o id criado, ou null se for repetida (mesmo texto há menos de 3 minutos). */
    public static synchronized String add(Context c, String pkg, String appName, String text, long time) {
        try {
            JSONArray a = list(c);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                if (o.optString("text").equals(text) && Math.abs(o.optLong("time") - time) < 180_000) return null;
            }
            String id = Long.toString(time, 36) + Integer.toString((int) (Math.random() * 1296), 36);
            JSONObject o = new JSONObject();
            o.put("id", id); o.put("pkg", pkg); o.put("app", appName); o.put("text", text); o.put("time", time);
            JSONArray out = new JSONArray();
            out.put(o);
            for (int i = 0; i < a.length() && out.length() < MAX; i++) out.put(a.get(i));
            save(c, out);
            return id;
        } catch (Exception e) { return null; }
    }

    /** Remove da fila; retorna true se estava lá (usado para "reivindicar" a compra uma única vez). */
    public static synchronized boolean remove(Context c, String id) {
        JSONArray a = list(c), out = new JSONArray();
        boolean found = false;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            if (o.optString("id").equals(id)) found = true; else out.put(o);
        }
        save(c, out);
        if (found) ((android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(id.hashCode());
        return found;
    }

    public static synchronized void clear(Context c) { save(c, new JSONArray()); }
}
