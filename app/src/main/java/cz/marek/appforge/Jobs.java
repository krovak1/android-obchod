package cz.marek.appforge;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Build;
import android.util.Log;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Fronta stahování a instalací, jedna po druhé. */
final class Jobs {
    static class Job {
        final String id;
        final boolean silent;
        volatile String state = "queued", msg = "", code = "";
        volatile long got, total;
        volatile boolean stop;
        volatile int session = -1;
        volatile Integer result;
        final CountDownLatch done = new CountDownLatch(1);
        Job(String id, boolean silent) { this.id = id; this.silent = silent; }
        boolean over() { return state.equals("error") || state.equals("done"); }
    }

    static class Stop extends Exception {
        final String code;
        Stop(String code, String msg) { super(msg); this.code = code; }
    }

    private static final LinkedHashMap<String, Job> jobs = new LinkedHashMap<>();
    private static final Object lock = new Object();
    private static long told;

    private Jobs() {}

    static void add(List<String> ids, boolean silent) {
        synchronized (jobs) {
            for (String id : ids) {
                Job j = jobs.get(id);
                if (j == null || j.over()) { jobs.remove(id); jobs.put(id, new Job(id, silent)); }
            }
        }
        Store.changed();
    }

    static void start(Context c, List<String> ids) {
        add(ids, false);
        c.startForegroundService(new Intent(c, WorkService.class));
    }

    static JSONObject view() {
        JSONObject o = new JSONObject();
        synchronized (jobs) {
            for (Job j : jobs.values()) {
                if (j.state.equals("done")) continue;
                JSONObject x = new JSONObject();
                Store.put(x, "state", j.state); Store.put(x, "got", j.got); Store.put(x, "total", j.total); Store.put(x, "msg", j.msg); Store.put(x, "code", j.code);
                Store.put(o, j.id, x);
            }
        }
        return o;
    }

    private static Job next() {
        synchronized (jobs) { for (Job j : jobs.values()) if (j.state.equals("queued")) return j; }
        return null;
    }

    /** Zpracuje frontu. Druhé volání počká, až první skončí, a dodělá, co přibylo. */
    static void run(Context c) {
        synchronized (lock) {
            for (Job j; (j = next()) != null; ) {
                try {
                    if (j.stop) throw new Stop("cancel", "");
                    one(c, j);
                    j.state = "done";
                } catch (Stop e) { end(j, e.code, e.getMessage()); }
                catch (Exception e) {
                    Log.w(Store.TAG, "instalace " + j.id, e);
                    end(j, j.stop ? "cancel" : "net", e instanceof IOException ? "Stahování se přerušilo. Zkuste to znovu, naváže tam, kde skončilo." : "Nepovedlo se: " + e.getMessage());
                }
                Store.changed();
            }
            Notes.nm(c).cancel(Notes.CONFIRM);
        }
    }

    private static void end(Job j, String code, String msg) {
        synchronized (jobs) {
            if (code.equals("cancel") || j.silent) jobs.remove(j.id, j);
            else { j.code = code; j.msg = msg; j.state = "error"; }
        }
        Log.i(Store.TAG, "konec " + j.id + " " + code + " " + msg);
    }

    static void cancel(Context c, String id) {
        Job j;
        synchronized (jobs) { j = jobs.get(id); if (j == null) return; j.stop = true; if (j.over() || j.state.equals("queued")) jobs.remove(id); }
        if (j.session >= 0) try { c.getPackageManager().getPackageInstaller().abandonSession(j.session); } catch (Exception ignored) { }
        if (j.result == null && j.session >= 0) { j.result = PackageInstaller.STATUS_FAILURE_ABORTED; j.done.countDown(); }
        Store.changed();
    }

    static void cancelAll() { synchronized (jobs) { for (Job j : jobs.values()) j.stop = true; } }
    static void cancelSilent() { synchronized (jobs) { for (Job j : jobs.values()) if (j.silent) j.stop = true; } }

    /** Po odinstalování kvůli jinému podpisu chyba zmizí a jde instalovat. */
    static void recheck() {
        List<String> l = new java.util.ArrayList<>();
        synchronized (jobs) { for (Job j : jobs.values()) if (j.code.equals("sign")) l.add(j.id); }
        for (String id : l) {       // Store se ptát mimo zámek fronty
            JSONObject a = Store.app(id);
            if (a == null || a.optInt("status") == Core.NONE) synchronized (jobs) { jobs.remove(id); }
        }
    }

    private static void one(Context c, Job j) throws Exception {
        JSONObject a = Store.app(j.id);
        if (a == null) throw new Stop("gone", "Aplikace už na GitHubu není.");
        JSONObject r = a.getJSONObject("latest");
        String url = r.getString("url");
        boolean fd = a.optBoolean("fd");
        String from = Net.web + "/" + a.getString("owner") + "/" + a.getString("repo") + "/releases/download/";
        if (fd) for (FDroid.Repo x : FDroid.REPOS) if (x.name.equals(a.getString("owner"))) from = x.url + "/";
        if (!url.regionMatches(true, 0, from, 0, from.length())) throw new Stop("url", "Neznámá adresa ke stažení.");
        File dir = new File(c.getCacheDir(), "apk");
        dir.mkdirs();
        File f = new File(dir, (a.getString("key") + "-" + r.getString("tag") + (fd ? "-" + r.getString("sha").substring(0, 8) : "")).replaceAll("[^A-Za-z0-9._-]", "_") + ".apk");
        File[] old = dir.listFiles();
        if (old != null) for (File x : old) if (!x.getName().startsWith(f.getName()) && System.currentTimeMillis() - x.lastModified() > Core.DAY) x.delete();
        j.total = r.optLong("size");
        if (!f.exists()) {
            j.state = "download";
            download(c, j, url, f, dir);
        }
        j.state = "verify";
        tell(c, true);
        String sha = r.optString("sha");
        if (!sha.isEmpty() && !Store.sha(f).equals(sha)) { f.delete(); throw new Stop("sha", "Stažený soubor je poškozený. Zkuste to znovu."); }

        PackageManager m = c.getPackageManager();
        int flag = PackageManager.GET_SIGNATURES | (Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : 0);
        PackageInfo n = m.getPackageArchiveInfo(f.getPath(), flag);
        if (n == null) { f.delete(); throw new Stop("apk", "Soubor není platná aplikace, nebo potřebuje novější Android."); }
        if (n.applicationInfo != null && n.applicationInfo.minSdkVersion > Build.VERSION.SDK_INT) throw new Stop("sdk", "Aplikace potřebuje novější Android, než je v tomto telefonu.");
        if (!fd) Store.learned(a.getString("key"), n.packageName);
        else if (!n.packageName.equals(a.getString("pkg"))) { f.delete(); throw new Stop("apk", "V souboru je jiná aplikace, než má být."); }
        PackageInfo have = null;
        try { have = m.getPackageInfo(n.packageName, flag); } catch (PackageManager.NameNotFoundException ignored) { }
        if (have != null) {
            Set<Signature> x = sign(n), y = sign(have);
            if (!x.isEmpty() && !y.isEmpty() && java.util.Collections.disjoint(x, y)) throw new Stop("sign", "Verze v telefonu je podepsaná jiným klíčem, Android ji neumí přepsat. Odinstalujte ji a nainstalujte znovu. Data v aplikaci se tím smažou.");
            if (code(n) < code(have)) throw new Stop("old", "V telefonu je novější sestavení než na GitHubu.");
        }
        if (j.stop) throw new Stop("cancel", "");
        install(c, j, f, n.packageName);
        if (!fd) Store.installed(n.packageName, r.getString("tag"), a.getString("key"));
        f.delete();
    }

    private static long code(PackageInfo p) { return Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode; }

    @SuppressWarnings("deprecation")
    static Set<Signature> sign(PackageInfo p) {
        Signature[] s = null;
        SigningInfo i = Build.VERSION.SDK_INT >= 28 ? p.signingInfo : null;
        if (i != null) s = i.hasMultipleSigners() ? i.getApkContentsSigners() : i.getSigningCertificateHistory();
        if (s == null || s.length == 0) s = p.signatures;       // Android 9 a 10 u staženého souboru signingInfo nevyplní
        return s == null ? new HashSet<>() : new HashSet<>(Arrays.asList(s));
    }

    private static void download(Context c, Job j, String url, File f, File dir) throws Exception {
        File part = new File(f.getPath() + ".part");
        long at = part.length();
        if (j.total > 0 && dir.getUsableSpace() < (j.total - at) + j.total + 50_000_000L) throw new Stop("space", "V telefonu není dost místa, uvolněte aspoň " + mb(j.total * 2) + ".");
        HttpURLConnection h = Net.open(url, "GET");
        h.setRequestProperty("Accept-Encoding", "identity");
        if (at > 0) h.setRequestProperty("Range", "bytes=" + at + "-");
        try {
            int code = h.getResponseCode();
            if (code == 416) { part.delete(); throw new IOException("416"); }
            if (code == 404) throw new Stop("gone", "Soubor na GitHubu zmizel. Obnovte seznam aplikací.");
            if (code != 200 && code != 206) throw new IOException("HTTP " + code);
            boolean go = code == 206;
            if (!go) at = 0;
            long len = h.getContentLengthLong();
            if (len > 0) j.total = at + len;
            j.got = at;
            tell(c, true);
            try (InputStream in = h.getInputStream(); OutputStream o = new FileOutputStream(part, go)) {
                byte[] b = new byte[1 << 16];
                for (int n; (n = in.read(b)) > 0; ) {
                    if (j.stop) throw new Stop("cancel", "");
                    o.write(b, 0, n);
                    j.got += n;
                    tell(c, false);
                }
            }
        } finally { h.disconnect(); }
        if (j.total > 0 && part.length() != j.total) throw new IOException("neúplný soubor");
        if (!part.renameTo(f)) throw new IOException("přejmenování");
    }

    /** Průběh na obrazovku a do oznámení, nejvýš čtyřikrát za sekundu. */
    private static void tell(Context c, boolean now) {
        long t = System.currentTimeMillis();
        if (!now && t - told < 250) return;
        told = t;
        Runnable r = MainActivity.onJobs;
        if (r != null) r.run();
        if (now || t % 1000 < 260) Notes.nm(c).notify(Notes.PROGRESS, progress(c));
    }

    static Notification progress(Context c) {
        Job cur = null;
        int left = 0;
        synchronized (jobs) { for (Job j : jobs.values()) if (!j.over()) { if (!j.state.equals("queued") && cur == null) cur = j; left++; } }
        JSONObject a = cur == null ? null : Store.app(cur.id);
        Notification.Builder b = Notes.base(c, "prubeh", a == null ? "Připravuji stahování" : a.optString("name"), cur == null ? "" : cur.state.equals("download") ? mb(cur.got) + (cur.total > 0 ? " z " + mb(cur.total) : "") + (left > 1 ? ", ve frontě " + (left - 1) : "") : "Instaluji", Notes.open(c, "moje"))
                .setOngoing(true).setOnlyAlertOnce(true).setAutoCancel(false);
        boolean known = cur != null && cur.total > 0 && cur.state.equals("download");
        return b.setProgress(1000, known ? (int) (cur.got * 1000 / cur.total) : 0, !known).build();
    }

    static String mb(long b) { return b >= 1_000_000_000L ? String.format(new Locale("cs"), "%.1f GB", b / 1e9) : String.format(new Locale("cs"), "%.0f MB", Math.max(1, b / 1e6)); }

    private static void install(Context c, Job j, File f, String pkg) throws Exception {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(pkg);
        p.setSize(f.length());
        p.setInstallReason(PackageManager.INSTALL_REASON_USER);
        if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        if (Build.VERSION.SDK_INT >= 33) p.setPackageSource(PackageInstaller.PACKAGE_SOURCE_STORE);
        PackageInfo before = Store.pkg(pkg);
        int id = pi.createSession(p);
        j.session = id;
        j.state = "install";
        tell(c, true);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(f); OutputStream o = s.openWrite("base.apk", 0, f.length())) {
                byte[] b = new byte[1 << 16];
                for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
                s.fsync(o);
            }
            if (j.stop) { s.abandon(); throw new Stop("cancel", ""); }
            Intent i = new Intent(c, InstallReceiver.class).putExtra("job", j.id).addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
            s.commit(PendingIntent.getBroadcast(c, id, i, PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0)).getIntentSender());
        }
        // odpověď systému se občas opozdí nebo ztratí, proto se kouká i na to, jestli už je aplikace nová
        PackageInfo was = before;
        boolean ok = false;
        for (int n = 0, max = j.silent ? 180 : 600; n < max && !ok && !(ok = j.done.await(1, TimeUnit.SECONDS)); n++) {
            PackageInfo is = Store.pkg(pkg);
            if (n % 3 == 2 && is != null && (was == null || is.lastUpdateTime != was.lastUpdateTime)) { j.result = PackageInstaller.STATUS_SUCCESS; ok = true; }
        }
        if (!ok) {
            try { pi.abandonSession(id); } catch (Exception ignored) { }
            throw new Stop("wait", "Instalace čekala na potvrzení moc dlouho. Zkuste to znovu.");
        }
        int r = j.result == null ? PackageInstaller.STATUS_FAILURE : j.result;
        if (r == PackageInstaller.STATUS_SUCCESS) return;
        if (r == PackageInstaller.STATUS_FAILURE_ABORTED) throw new Stop("cancel", "");
        throw new Stop(r == PackageInstaller.STATUS_FAILURE_CONFLICT ? "sign" : "install", r == PackageInstaller.STATUS_FAILURE_CONFLICT ? "Verze v telefonu je podepsaná jiným klíčem. Odinstalujte ji a nainstalujte znovu. Data v aplikaci se tím smažou."
                : r == PackageInstaller.STATUS_FAILURE_STORAGE ? "V telefonu není dost místa." : r == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ? "Aplikace není pro tento telefon."
                : r == PackageInstaller.STATUS_FAILURE_BLOCKED ? "Instalaci zablokoval telefon (třeba Play Protect nebo správce zařízení)." : "Instalace se nepovedla. " + j.msg);
    }

    /** Odpověď systému na instalaci. */
    static void answer(Context c, String id, int session, int status, String msg, Intent confirm) {
        Job j;
        synchronized (jobs) { j = jobs.get(id); }
        Log.i(Store.TAG, "instalace " + id + " (" + session + "): " + status + " " + msg);
        if (j == null || j.session != session) return;      // opožděná odpověď na dřívější instalaci
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION && confirm != null) {
            if (j != null && j.silent) {        // na pozadí se neptá, zůstane oznámení o aktualizaci
                try { c.getPackageManager().getPackageInstaller().abandonSession(j.session); } catch (Exception ignored) { }
                j.result = PackageInstaller.STATUS_FAILURE_ABORTED; j.done.countDown();
                return;
            }
            if (j != null) { j.state = "confirm"; Store.changed(); }
            confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (MainActivity.visible) c.startActivity(confirm);
            else {
                JSONObject a = Store.app(id);
                Notes.nm(c).notify(Notes.CONFIRM, Notes.base(c, "aktualizace", "Potvrďte instalaci" + (a == null ? "" : ": " + a.optString("name")), "Soubor je stažený, stačí klepnout.",
                        PendingIntent.getActivity(c, 5, confirm, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build());
            }
            return;
        }
        if (j == null) return;
        j.msg = msg == null ? "" : msg;
        j.result = status;
        j.done.countDown();
    }
}
