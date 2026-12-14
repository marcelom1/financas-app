package br.marcelo.financas;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/**
 * Roda as telas do app escondidas (sem mostrar nada) para lançar automaticamente as compras
 * de estabelecimentos com categoria fixa, mesmo com o app fechado. Usa exatamente as mesmas
 * regras e o mesmo salvamento no GitHub da tela normal. Fecha sozinho ao terminar (ou após 90s).
 */
public class BgRunner {
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static WebView wv;
    private static boolean again;
    private static Context app;

    static void start(Context c) {
        app = c.getApplicationContext();
        H.post(() -> {
            if (MainActivity.active != null) { MainActivity.active.js("window.onNewNotif && onNewNotif()"); return; }
            if (wv != null) { again = true; return; }
            try {
                wv = new WebView(app);
                WebSettings s = wv.getSettings();
                s.setJavaScriptEnabled(true);
                s.setDomStorageEnabled(true);
                s.setDatabaseEnabled(true);
                wv.setWebViewClient(new WebViewClient());
                wv.addJavascriptInterface(new BgBridge(), "Android");
                wv.loadUrl(MainActivity.BASE + "?bg=1");
                H.postDelayed(BgRunner::finish, 90_000);
            } catch (Exception e) { wv = null; }
        });
    }

    static void finish() {
        H.post(() -> {
            H.removeCallbacksAndMessages(null);
            if (wv != null) { try { wv.destroy(); } catch (Exception ignored) { } wv = null; }
            if (again) { again = false; start(app); }
        });
    }

    /** Funções disponíveis para a página quando ela roda escondida. */
    static class BgBridge {
        @JavascriptInterface public String getPending() { return Store.list(app).toString(); }
        @JavascriptInterface public boolean claimPending(String id) { return Store.remove(app, id); }
        @JavascriptInterface public void removePending(String id) { Store.remove(app, id); }
        @JavascriptInterface public void clearPending() { }
        @JavascriptInterface public boolean hasNotifAccess() { return true; }
        @JavascriptInterface public boolean isIgnoringBattery() { return true; }
        @JavascriptInterface public boolean canAuth() { return false; }
        @JavascriptInterface public String getClipboard() { return ""; }
        @JavascriptInterface public String version() {
            try { return app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionName; } catch (Exception e) { return "?"; }
        }
        @JavascriptInterface public void setReminders(String json) { Reminders.set(app, json); }
        @JavascriptInterface public void bgDone() { finish(); }
        @JavascriptInterface public void notifyAuto(String title, String text) {
            BankListener.ensureChannel(app);
            Intent open = new Intent(app, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi = PendingIntent.getActivity(app, 9, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(app, BankListener.CHANNEL) : new Notification.Builder(app);
            b.setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text)
                    .setContentIntent(pi).setAutoCancel(true).setColor(0xFF0F766E);
            ((NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE)).notify((title + text).hashCode(), b.build());
        }
    }
}
