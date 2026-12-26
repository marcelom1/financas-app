package br.marcelo.financas;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Escuta as notificações do celular e separa as que parecem compra/pagamento/Pix (enviado ou recebido;
 * o app decide se é gasto, entrada ou acerto entre o casal)
 * (têm "R$ valor" e palavras como compra, pix, débito, crédito...).
 * Nada sai do aparelho: elas ficam numa fila até vocês lançarem pelo app.
 */
public class BankListener extends NotificationListenerService {
    static final String CHANNEL = "compras";
    private static final Pattern VALUE = Pattern.compile("R\\$\\s?\\d");
    private static final Pattern KEYWORDS = Pattern.compile(
            "(?iu)(compra(?!r)|pix|d[ée]bito|cr[ée]dito|pagamento|pago|aprovad|transa[çc][ãa]o|transfer[êe]ncia|gasto|cart[ãa]o|boleto|fatura)");
    private static final Pattern IGNORE = Pattern.compile(
            "(?iu)(estorno|cashback|limite dispon|oferta|promo|cupom|desconto de|ganhe|empr[ée]stimo pr[ée]|rendeu|rendimento|a partir de R\\$|menor taxa|custos ocultos|aproveite|n[ãa]o perca|cheque especial|novo limite|conquistou|suj\\. an[áa]lise|sujeito a an[áa]lise|para usar se precisar)");
    // dinheiro que entrou (Pix recebido, depósito...): o aviso diz "Dinheiro recebido", não "Compra detectada"
    private static final Pattern RECEIVED = Pattern.compile(
            "(?iu)(voc[êe] recebeu|recebid[oa]s?|recebimento|caiu (na|em) sua conta|creditad[oa]|cr[ée]dito pix|dep[óo]sito (realizado|recebido|confirmado)|transfer[êe]ncia recebida|j[áa] est[áa] (em|na) sua conta)");
    private static final Pattern PURCHASE = Pattern.compile("(?iu)(compra(?!r)|voc[êe] pagou|pix enviado|pagamento (realizado|efetuado|aprovado))");
    static boolean received(String text) { return RECEIVED.matcher(text).find() && !PURCHASE.matcher(text).find(); }

    // apps de conversa/e-mail: ignorados para não confundir mensagens de pessoas com compras
    private static final Set<String> BLOCKED = new HashSet<>(Arrays.asList(
            "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.thoughtcrime.securesms",
            "com.instagram.android", "com.facebook.orca", "com.facebook.katana", "com.google.android.gm",
            "com.microsoft.office.outlook", "com.discord", "com.twitter.android", "com.zhiliaoapp.musically"));

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            String pkg = sbn.getPackageName();
            if (pkg.equals(getPackageName()) || BLOCKED.contains(pkg)) return;
            Notification n = sbn.getNotification();
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
            Bundle ex = n.extras;
            if (ex == null) return;
            String title = str(ex.getCharSequence(Notification.EXTRA_TITLE));
            String body = str(ex.getCharSequence(Notification.EXTRA_BIG_TEXT));
            if (body.isEmpty()) body = str(ex.getCharSequence(Notification.EXTRA_TEXT));
            String all = (title + "\n" + body).trim();
            if (!VALUE.matcher(all).find() || !KEYWORDS.matcher(all).find() || IGNORE.matcher(all).find()) return;

            String id = Store.add(this, pkg, appName(pkg), all, sbn.getPostTime());
            if (id != null) {
                notifyUser(this, id, all);
                // tenta lançar automaticamente (estabelecimentos com categoria fixa):
                // com o app aberto, avisa a tela; com o app fechado, roda a lógica em segundo plano
                MainActivity a = MainActivity.active;
                if (a != null) a.js("window.onNewNotif && onNewNotif()");
                else BgRunner.start(this);
            }
        } catch (Exception ignored) { }
    }

    private String appName(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) { return pkg; }
    }

    private static String str(CharSequence c) { return c == null ? "" : c.toString(); }

    static void ensureChannel(Context c) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (nm.getNotificationChannel(CHANNEL) == null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL, "Compras detectadas", NotificationManager.IMPORTANCE_DEFAULT);
                ch.setDescription("Avisa quando uma compra é detectada para lançar com um toque");
                nm.createNotificationChannel(ch);
            }
        }
    }

    private static void notifyUser(Context c, String id, String text) {
        ensureChannel(c);
        Intent open = new Intent(c, MainActivity.class)
                .setAction(Intent.ACTION_VIEW)
                .setData(Uri.parse("financas://notif/" + id))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, id.hashCode(), open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String oneLine = text.replace('\n', ' ');
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CHANNEL) : new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(received(text) ? "Dinheiro recebido — toque para registrar" : "Compra detectada — toque para lançar")
                .setContentText(oneLine)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setColor(0xFF0F766E);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.notify(id.hashCode(), b.build());
    }
}
