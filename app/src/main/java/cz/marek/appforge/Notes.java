package cz.marek.appforge;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Oznámení: aktualizace, úplně nové aplikace, průběh stahování. */
final class Notes {
    static final int PROGRESS = 1, UPDATES = 2, CONFIRM = 3;

    private Notes() {}

    static NotificationManager nm(Context c) { return c.getSystemService(NotificationManager.class); }

    static void channels(Context c) {
        nm(c).createNotificationChannel(new NotificationChannel("aktualizace", "Aktualizace", NotificationManager.IMPORTANCE_DEFAULT));
        nm(c).createNotificationChannel(new NotificationChannel("nove", "Nové aplikace", NotificationManager.IMPORTANCE_DEFAULT));
        nm(c).createNotificationChannel(new NotificationChannel("prubeh", "Průběh stahování", NotificationManager.IMPORTANCE_LOW));
    }

    static PendingIntent open(Context c, String go) {
        Intent i = new Intent(c, MainActivity.class).putExtra("go", go).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c, go.hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static Notification.Builder base(Context c, String ch, String title, String text, PendingIntent p) {
        return new Notification.Builder(c, ch).setSmallIcon(R.drawable.ic_oznameni).setColor(0xFF14B8A6).setContentTitle(title).setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text)).setContentIntent(p).setAutoCancel(true);
    }

    /** Po kontrole na pozadí. */
    static void report(Context c) {
        List<JSONObject> up = Store.updates();
        boolean news = false;
        List<String> n = new ArrayList<>();
        for (JSONObject a : up) {
            n.add(a.optString("name") + " " + a.optJSONObject("latest").optString("ver"));
            news |= Store.fresh(a.optString("id") + "@" + a.optJSONObject("latest").optString("tag"));
        }
        if (up.isEmpty()) nm(c).cancel(UPDATES);
        else if (news && Store.on("notifyUpdates", true))
            nm(c).notify(UPDATES, base(c, "aktualizace", up.size() == 1 ? "Aktualizace: " + n.get(0) : "Aktualizace k dispozici: " + up.size(), up.size() == 1 ? "Klepnutím otevřete obchod." : String.join(", ", n), open(c, "moje")).build());

        JSONArray all = Store.apps();
        for (int i = 0; i < all.length(); i++) {
            JSONObject a = all.optJSONObject(i);
            if (a.optLong("found") == 0 || a.optBoolean("self") || a.optInt("status") != Core.NONE || System.currentTimeMillis() - a.optLong("found") > 14 * Core.DAY) continue;
            if (Store.fresh("nova:" + a.optString("repo")) && Store.on("notifyNew", true))
                nm(c).notify(100 + (a.optString("repo").hashCode() & 0xffff), base(c, "nove", "Nová aplikace: " + a.optString("name"), a.optString("tagline"), open(c, "app/" + a.optString("id"))).build());
        }
    }
}
