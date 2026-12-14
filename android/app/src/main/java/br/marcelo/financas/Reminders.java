package br.marcelo.financas;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Lembretes de contas a vencer. A página calcula a lista (fixas e faturas) e manda para cá;
 * aqui agendamos no Android para tocar mesmo com o app fechado (e reagendamos depois de reiniciar o celular).
 */
public class Reminders extends BroadcastReceiver {
    static final String CHANNEL = "lembretes", ACTION = "br.marcelo.financas.LEMBRETE", PREFS = "financas", KEY = "reminders";

    /** json: [{"id":"r1","at":1765300000000,"title":"...","text":"..."}] */
    static synchronized void set(Context c, String json) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            JSONArray old = new JSONArray(c.getSharedPreferences(PREFS, 0).getString(KEY, "[]"));
            for (int i = 0; i < old.length(); i++) am.cancel(pending(c, old.getJSONObject(i)));
            c.getSharedPreferences(PREFS, 0).edit().putString(KEY, json).apply();
            scheduleAll(c);
        } catch (Exception ignored) { }
    }

    static void scheduleAll(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            JSONArray a = new JSONArray(c.getSharedPreferences(PREFS, 0).getString(KEY, "[]"));
            long now = System.currentTimeMillis();
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                long at = o.optLong("at");
                if (at <= now) continue;
                PendingIntent pi = pending(c, o);
                if (Build.VERSION.SDK_INT >= 23) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
                else am.set(AlarmManager.RTC_WAKEUP, at, pi);
            }
        } catch (Exception ignored) { }
    }

    private static PendingIntent pending(Context c, JSONObject o) {
        Intent i = new Intent(c, Reminders.class).setAction(ACTION)
                .putExtra("id", o.optString("id")).putExtra("title", o.optString("title")).putExtra("text", o.optString("text"));
        return PendingIntent.getBroadcast(c, o.optString("id").hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (ACTION.equals(a)) show(c, i.getStringExtra("id"), i.getStringExtra("title"), i.getStringExtra("text"));
        else scheduleAll(c);   // celular reiniciou ou o app foi atualizado
    }

    private static void show(Context c, String id, String title, String text) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Contas a vencer", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("Lembretes de despesas fixas e faturas perto do vencimento");
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 7, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CHANNEL) : new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi).setAutoCancel(true).setColor(0xFF0F766E);
        nm.notify(("rem" + id).hashCode(), b.build());
    }
}
