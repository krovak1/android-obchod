package cz.marek.appforge;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Data obchodu: katalog, vydání, hodnocení a co je v telefonu. Drží se v jednom souboru, takže obchod funguje i bez sítě. */
final class Store {
    static final String TAG = "AppForge";
    private static Context ctx;
    private static JSONObject db = new JSONObject();
    private static Map<String, JSONObject> site = new HashMap<>(), ratings = new HashMap<>();
    private static JSONObject extra = new JSONObject();
    private static final AtomicBoolean busy = new AtomicBoolean();
    static volatile String error = "";
    static volatile Runnable listener;
    private static final Map<String, String> sums = new HashMap<>();

    private Store() {}

    static synchronized void init(Context c) {
        if (ctx != null) return;
        ctx = c.getApplicationContext();
        try { db = new JSONObject(read(new FileInputStream(file()))); } catch (Exception e) { db = new JSONObject(); }
        for (String k : new String[]{"repos", "installs", "mine", "set", "pkgs"}) if (db.optJSONObject(k) == null) put(db, k, new JSONObject());
        parse();
    }

    private static File file() { return new File(ctx.getFilesDir(), "obchod.json"); }

    private static String read(InputStream in) throws IOException {
        try (InputStream i = in) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[16384];
            for (int n; (n = i.read(b)) > 0; ) o.write(b, 0, n);
            return new String(o.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    static void put(JSONObject o, String k, Object v) { try { o.put(k, v); } catch (JSONException e) { throw new IllegalStateException(e); } }

    private static synchronized void save() {
        File f = file(), t = new File(f.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(t)) {
            o.write(db.toString().getBytes(StandardCharsets.UTF_8));
            o.getFD().sync();
        } catch (IOException e) { Log.w(TAG, "uložení", e); return; }
        if (!t.renameTo(f)) Log.w(TAG, "uložení: přejmenování");
    }

    /** Uložené texty katalogu a hodnocení do paměti; rozbitá odpověď nesmí shodit obchod. */
    private static synchronized void parse() {
        try { site = Core.site(db.optString("site")); } catch (Exception e) { Log.w(TAG, "katalog webu", e); }
        try {
            String s = db.optString("extra");
            extra = new JSONObject(s.isEmpty() ? read(ctx.getAssets().open("katalog.json")) : s);
        } catch (Exception e) { Log.w(TAG, "katalog.json", e); }
        try { ratings = Core.ratings(new JSONArray(db.optString("issues", "[]"))); } catch (Exception e) { Log.w(TAG, "hodnocení", e); }
    }

    static void changed() { Runnable r = listener; if (r != null) r.run(); }
    static boolean busy() { return busy.get(); }

    // ---------- nastavení ----------
    static synchronized String set(String k, String def) { return db.optJSONObject("set").optString(k, def); }
    static boolean on(String k, boolean def) { return "1".equals(set(k, def ? "1" : "0")); }
    static synchronized void set(String k, Object v) { put(db.optJSONObject("set"), k, String.valueOf(v)); save(); }

    static void rate(String id, int stars, String text) {
        synchronized (Store.class) {
            if (stars < 1) db.optJSONObject("mine").remove(id);
            else { JSONObject o = new JSONObject(); put(o, "stars", Math.min(stars, 5)); put(o, "text", Core.cut(text, 1500)); put(db.optJSONObject("mine"), id, o); }
            save();
        }
        changed();
    }

    // ---------- obnova ----------
    static void refreshAsync(boolean force) { new Thread(() -> refresh(force), "obnova").start(); }

    /** Projde všechny repozitáře autora. Vrátí false, když už obnova běží. */
    static boolean refresh(boolean force) {
        if (!busy.compareAndSet(false, true)) return false;
        changed();
        try { work(force); } catch (Exception e) { Log.w(TAG, "obnova", e); error = "Obnova se nepovedla: " + e.getMessage(); }
        finally { busy.set(false); changed(); }
        return true;
    }

    private static void work(boolean force) throws Exception {
        long now = System.currentTimeMillis();
        boolean net = false, all = true;
        String me = Core.OWNER + "/" + Core.SELF;
        ExecutorService side = Executors.newFixedThreadPool(2);
        side.execute(() -> keep("site", Net.site + "data/apps.js", "window.APPS"));
        side.execute(() -> keep("extra", Net.raw + "/" + me + "/HEAD/katalog.json", "\"aplikace\""));
        side.shutdown();
        side.awaitTermination(40, TimeUnit.SECONDS);
        parse();
        changed();

        // seznam repozitářů: tady se objeví i úplně nová aplikace
        Map<String, JSONObject> list = new HashMap<>();
        IOException why = null;
        try {
            if (Net.limited()) throw new IOException("limit");
            for (int p = 1; p <= 5; p++) {
                JSONArray a = new JSONArray(Net.text(Net.api + "/users/" + Core.OWNER + "/repos?per_page=100&sort=pushed&page=" + p));
                for (int i = 0; i < a.length(); i++) {
                    JSONObject r = a.getJSONObject(i);
                    if (!r.optBoolean("fork") && !r.optBoolean("disabled") && !r.optBoolean("private")) list.put(r.getString("name"), r);
                }
                if (a.length() < 100) break;
            }
            net = true;
        } catch (IOException e) { why = e; all = false; }
        final boolean listed = net;
        Set<String> names = new LinkedHashSet<>(site.keySet());
        if (listed) { names.retainAll(list.keySet()); names.addAll(list.keySet()); }
        else synchronized (Store.class) {
            for (Iterator<String> i = extra.optJSONObject("aplikace").keys(); i.hasNext(); ) names.add(i.next());
            for (Iterator<String> i = db.optJSONObject("repos").keys(); i.hasNext(); ) names.add(i.next());
        }
        if (listed) synchronized (Store.class) {       // smazané a schované repozitáře zmizí i z obchodu
            JSONObject repos = db.optJSONObject("repos");
            List<String> gone = new ArrayList<>();
            for (Iterator<String> i = repos.keys(); i.hasNext(); ) { String n = i.next(); if (!list.containsKey(n)) gone.add(n); }
            for (String n : gone) repos.remove(n);
        }

        ExecutorService pool = Executors.newFixedThreadPool(4);
        AtomicBoolean ok = new AtomicBoolean(true), any = new AtomicBoolean(net);
        boolean baseline = db.optBoolean("baseline");
        for (String n : names) {
            JSONObject r = list.get(n), old;
            synchronized (Store.class) { old = db.optJSONObject("repos").optJSONObject(n); }
            String pushed = Core.str(r, "pushed_at");
            if (!Core.due(old, pushed, ms(pushed), now, force)) continue;
            pool.execute(() -> {
                try { one(n, r, old, pushed, baseline); any.set(true); changed(); }
                catch (Exception e) { Log.w(TAG, "vydání " + n + ": " + e); ok.set(false); }
            });
        }
        pool.shutdown();
        if (!pool.awaitTermination(4, TimeUnit.MINUTES)) { pool.shutdownNow(); ok.set(false); }

        if (!Net.limited()) try {
            StringBuilder s = new StringBuilder();
            JSONArray sum = new JSONArray();
            for (int p = 1; p <= 3; p++) {
                JSONArray a = new JSONArray(Net.text(Net.api + "/repos/" + me + "/issues?state=open&per_page=100&page=" + p));
                for (int i = 0; i < a.length(); i++) {
                    JSONObject q = a.getJSONObject(i), c = new JSONObject();
                    if (q.has("pull_request")) continue;
                    c.put("body", Core.str(q, "body")).put("created_at", Core.str(q, "created_at")).put("html_url", Core.str(q, "html_url"))
                            .put("user", new JSONObject().put("login", q.optJSONObject("user") == null ? "?" : q.optJSONObject("user").optString("login")));
                    sum.put(c);
                }
                if (a.length() < 100) break;
            }
            synchronized (Store.class) { db.put("issues", s.append(sum).toString()); }
            parse();
        } catch (IOException e) { Log.w(TAG, "hodnocení: " + e); }

        synchronized (Store.class) {
            if (any.get()) db.put("last", System.currentTimeMillis());
            if (listed && ok.get() && all) db.put("baseline", true);
        }
        error = any.get() ? "" : why instanceof Net.Status ? "GitHub teď neodpovídá, zkuste to za chvíli." : "Bez připojení k internetu. Ukazuji poslední uložený stav.";
        save();
    }

    private static void keep(String key, String url, String must) {
        try {
            String t = Net.text(url);
            if (t.contains(must)) synchronized (Store.class) { put(db, key, t); }
        } catch (IOException e) { Log.w(TAG, key + ": " + e); }
    }

    private static long ms(String iso) { try { return Instant.parse(iso).toEpochMilli(); } catch (Exception e) { return 0; } }

    /** Vydání jednoho repozitáře: API, při vyčerpaném limitu webové stránky. */
    private static void one(String n, JSONObject r, JSONObject old, String pushed, boolean baseline) throws Exception {
        String rp = Core.OWNER + "/" + n;
        JSONArray rel = null;
        boolean part = false;       // z webu je známých jen pár posledních vydání
        if (!Net.limited()) try {
            rel = Core.releases(new JSONArray(Net.text(Net.api + "/repos/" + rp + "/releases?per_page=20")), Build.SUPPORTED_ABIS);
        } catch (Net.Status e) {
            if (e.code == 404) rel = new JSONArray(); else if (e.code != 403 && e.code != 429) throw e;
        }
        if (rel == null) {
            part = true;
            JSONArray l = new JSONArray();
            int k = 0;
            String x;
            try { x = Net.text(Net.web + "/" + rp + "/releases.atom"); } catch (Net.Status e) { if (e.code != 404) throw e; x = ""; }
            for (JSONObject e : Core.atom(x)) {
                if (k++ == 4) break;
                e.put("assets", Core.webAssets(Net.text(Net.web + "/" + rp + "/releases/expanded_assets/" + android.net.Uri.encode(e.getString("tag_name"))), Net.web));
                l.put(e);
                if (Core.pickApk(e.getJSONArray("assets"), Build.SUPPORTED_ABIS) != null && !e.getBoolean("prerelease")) break;
            }
            rel = Core.releases(l, Build.SUPPORTED_ABIS);
            // z webu nejsou počty stažení ani velikosti: co už se jednou zjistilo, zůstane
            JSONArray was = old == null ? null : old.optJSONArray("rel");
            if (was != null) {
                for (int i = 0; i < rel.length(); i++) for (int j = 0; j < was.length(); j++)
                    if (rel.getJSONObject(i).getString("tag").equals(was.getJSONObject(j).optString("tag"))) rel.put(i, was.getJSONObject(j));
                Set<String> have = new LinkedHashSet<>();
                for (int i = 0; i < rel.length(); i++) have.add(rel.getJSONObject(i).getString("tag"));
                for (int j = 0; j < was.length(); j++) if (have.add(was.getJSONObject(j).optString("tag"))) rel.put(was.getJSONObject(j));
            }
        }
        long now = System.currentTimeMillis();
        JSONObject o = new JSONObject().put("pushed", pushed.isEmpty() && old != null ? old.optString("pushed") : pushed).put("at", now).put("rel", rel).put("part", part);
        o.put("desc", r != null ? Core.str(r, "description") : old == null ? "" : old.optString("desc"));
        o.put("git", r != null ? r.optInt("stargazers_count") : old == null ? 0 : old.optInt("git"));
        boolean had = old != null && old.optJSONArray("rel") != null && old.optJSONArray("rel").length() > 0;
        o.put("first", had ? old.optLong("first") : rel.length() > 0 && baseline ? now : 0);
        JSONObject meta = old == null ? null : old.optJSONObject("meta");
        if (rel.length() > 0 && !site.containsKey(n) && (meta == null || !pushed.equals(old.optString("pushed")))) meta = meta(n, rp);
        if (meta != null) o.put("meta", meta);
        synchronized (Store.class) { db.getJSONObject("repos").put(n, o); }
        Log.i(TAG, "repozitář " + n + ": " + rel.length() + " vydání s APK");
    }

    /** Aplikace, která na webu ještě není: název, popis, obrázky a ikona rovnou z repozitáře. */
    private static JSONObject meta(String n, String rp) throws JSONException {
        String base = Net.raw + "/" + rp + "/HEAD/";
        JSONObject m = new JSONObject();
        try { m = Core.readme(Net.text(base + "README.md"), base); } catch (IOException ignored) { }
        String[] icons = {"fastlane/metadata/android/cs-CZ/images/icon.png", "fastlane/metadata/android/en-US/images/icon.png", "app/src/main/res/mipmap-xxxhdpi/ic_launcher.png",
                "android/app/src/main/res/mipmap-xxxhdpi/ic_launcher.png", "icon.png", "ikona.png", "assets/icon.png", "assets/ikona.png", "docs/icon.png", "docs/ikona.png", "icon.svg", "docs/icon.svg"};
        for (String i : icons) if (Net.exists(base + i)) { m.put("icon", base + i); break; }
        return m;
    }

    // ---------- telefon ----------
    static PackageInfo pkg(String p) {
        if (p == null || p.isEmpty()) return null;
        try { return ctx.getPackageManager().getPackageInfo(p, 0); } catch (PackageManager.NameNotFoundException e) { return null; }
    }

    static String installer(String p) {
        try {
            PackageManager m = ctx.getPackageManager();
            String s = Build.VERSION.SDK_INT >= 30 ? m.getInstallSourceInfo(p).getInstallingPackageName() : m.getInstallerPackageName(p);
            return s == null ? "" : s;
        } catch (Exception e) { return ""; }
    }

    /** Balíček repozitáře: z katalogu, z už stažené instalace, jinak podle názvu aplikace v telefonu. */
    private static String pkgOf(String repo, String name, Map<String, String> labels) {
        JSONObject x = ex(repo);
        if (x != null && !x.optString("balicek").isEmpty()) return x.optString("balicek");
        String p = db.optJSONObject("pkgs").optString(repo);
        if (!p.isEmpty()) return p;
        String l = labels.get(Core.key(name));
        return l == null ? "" : l;
    }

    private static JSONObject ex(String repo) { JSONObject a = extra.optJSONObject("aplikace"); return a == null ? null : a.optJSONObject(repo); }

    static synchronized void learned(String repo, String p) { put(db.optJSONObject("pkgs"), repo, p); save(); }

    /** Obchod zná přesnou značku vydání, i když aplikace uvnitř hlásí jiné číslo verze. */
    static synchronized void installed(String p, String tag) {
        PackageInfo i = pkg(p);
        if (i == null) return;
        JSONObject o = new JSONObject();
        put(o, "tag", tag); put(o, "time", i.lastUpdateTime);
        put(db.optJSONObject("installs"), p, o);
        save();
    }

    private static String known(PackageInfo i) {
        JSONObject o = db.optJSONObject("installs").optJSONObject(i.packageName);
        return o != null && o.optLong("time") == i.lastUpdateTime ? o.optString("tag") : "";
    }

    /** Je v telefonu přesně tenhle soubor? Otisk se počítá, jen když sedí velikost. */
    private static boolean same(PackageInfo i, JSONObject rel) {
        String sha = rel.optString("sha");
        ApplicationInfo a = i.applicationInfo;
        if (sha.isEmpty() || a == null || a.sourceDir == null) return false;
        File f = new File(a.sourceDir);
        if (f.length() != rel.optLong("size")) return false;
        String k = f.getPath() + i.lastUpdateTime, s = sums.get(k);
        if (s == null) { s = sha(f); sums.put(k, s); }
        return s.equals(sha);
    }

    static String sha(File f) {
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            byte[] b = new byte[1 << 16];
            for (int n; (n = in.read(b)) > 0; ) d.update(b, 0, n);
            StringBuilder s = new StringBuilder();
            for (byte x : d.digest()) s.append(String.format("%02x", x));
            return s.toString();
        } catch (Exception e) { return ""; }
    }

    // ---------- pohled pro obrazovku ----------
    static synchronized JSONArray apps() {
        JSONArray out = new JSONArray();
        try {
            Map<String, String> labels = null;
            JSONObject repos = db.getJSONObject("repos");
            JSONArray hide = extra.optJSONArray("skryte");
            boolean beta = on("beta", false);
            long now = System.currentTimeMillis();
            for (Iterator<String> it = repos.keys(); it.hasNext(); ) {
                String n = it.next();
                JSONObject r = repos.getJSONObject(n), s = site.get(n), x = ex(n), meta = r.optJSONObject("meta");
                JSONArray rel = r.optJSONArray("rel");
                JSONObject last = Core.latest(rel, beta);
                if (last == null || hide != null && hide.toString().contains("\"" + n + "\"")) continue;
                boolean self = n.equals(Core.SELF);
                String name = self ? "AppForge" : s != null ? s.optString("name") : meta != null && !meta.optString("name").isEmpty() ? meta.optString("name") : n;
                if (ex(n) == null && db.optJSONObject("pkgs").optString(n).isEmpty() && labels == null) {
                    labels = new HashMap<>();
                    PackageManager m = ctx.getPackageManager();
                    for (ApplicationInfo a : m.getInstalledApplications(0)) if ((a.flags & ApplicationInfo.FLAG_SYSTEM) == 0) labels.put(Core.key(String.valueOf(a.loadLabel(m))), a.packageName);
                }
                String id = s != null ? s.optString("id") : n, p = pkgOf(n, name, labels == null ? new HashMap<>() : labels);
                PackageInfo i = pkg(p);
                JSONObject o = new JSONObject().put("id", id).put("repo", n).put("name", name).put("self", self).put("pkg", p);
                String desc = r.optString("desc"), tl = s != null ? s.optString("tagline") : desc.isEmpty() && meta != null ? meta.optString("tagline") : desc;
                o.put("tagline", self ? "Obchod s aplikacemi z GitHubu krovak1. Hlídá aktualizace a nové aplikace." : tl);
                o.put("cat", s != null ? s.optString("category") : "").put("kids", x != null && x.optBoolean("deti")).put("onWeb", s != null);
                o.put("color", s != null ? s.optString("color") : "");
                String ic = s != null ? s.optString("iconPath") : "";
                o.put("icon", !ic.isEmpty() ? Net.site + ic : meta != null ? meta.optString("icon") : "");
                JSONArray shots = new JSONArray();
                if (x != null && x.optJSONArray("obrazky") != null) for (int k = 0; k < x.getJSONArray("obrazky").length(); k++) {
                    JSONArray q = x.getJSONArray("obrazky").getJSONArray(k);
                    shots.put(new JSONObject().put("src", Net.raw + "/" + Core.OWNER + "/" + n + "/HEAD/" + q.getString(0)).put("caption", q.optString(1)));
                }
                JSONArray from = s != null ? s.optJSONArray("shots") : meta != null ? meta.optJSONArray("shots") : null;
                for (int k = 0; from != null && k < from.length(); k++) {
                    String u = from.getJSONObject(k).optString("src");
                    shots.put(new JSONObject().put("src", u.startsWith("http") ? u : Net.site + u).put("caption", from.getJSONObject(k).optString("caption")));
                }
                o.put("shots", shots);
                JSONArray f = s != null ? s.optJSONArray("features") : meta != null ? meta.optJSONArray("features") : null;
                o.put("features", f == null ? new JSONArray() : f);
                o.put("manual", s != null && !s.optString("manual").isEmpty() ? Net.site + s.optString("manual") : "");
                o.put("log", Net.raw + "/" + Core.OWNER + "/" + n + "/HEAD/" + (x != null && !x.optString("zmeny").isEmpty() ? x.optString("zmeny") : "CHANGELOG.md"));
                int dl = 0;
                JSONArray hist = new JSONArray();
                for (int k = 0; k < rel.length(); k++) {
                    JSONObject q = rel.getJSONObject(k);
                    dl += q.optInt("dl");
                    hist.put(new JSONObject().put("ver", q.optString("ver")).put("date", q.optString("date")).put("pre", q.optBoolean("pre")).put("dl", q.optInt("dl")).put("page", q.optString("page")));
                }
                o.put("dl", dl).put("history", hist).put("latest", last).put("git", r.optInt("git"));
                long born = rel.length() < 20 && !r.optBoolean("part") ? ms(rel.getJSONObject(rel.length() - 1).optString("date")) : 0, first = Math.max(r.optLong("first"), born);
                o.put("isNew", now - first < 14 * Core.DAY).put("first", first).put("found", r.optLong("first"));
                int st = Core.NONE;
                if (i != null) {
                    String v = i.versionName == null ? "" : i.versionName, kn = known(i);
                    st = Core.status(v, kn, last.optString("tag"));
                    if (st == Core.UPDATE && kn.isEmpty() && same(i, last)) { installed(p, last.optString("tag")); st = Core.OK; }
                    o.put("have", kn.isEmpty() ? v : Core.version(kn)).put("ours", installer(p).equals(ctx.getPackageName()));
                }
                o.put("status", st);
                o.put("rating", ratings.get(id)).put("mine", db.optJSONObject("mine").optJSONObject(id));
                out.put(o);
            }
        } catch (JSONException e) { Log.w(TAG, "seznam", e); }
        return out;
    }

    static JSONObject app(String id) {
        JSONArray a = apps();
        for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optString("id").equals(id)) return a.optJSONObject(i);
        return null;
    }

    static List<JSONObject> updates() {
        List<JSONObject> l = new ArrayList<>();
        JSONArray a = apps();
        for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optInt("status") == Core.UPDATE) l.add(a.optJSONObject(i));
        l.sort((p, q) -> Boolean.compare(p.optBoolean("self"), q.optBoolean("self")));     // sebe až nakonec, aktualizace obchod ukončí
        return l;
    }

    static String state() {
        JSONObject o = new JSONObject();
        JSONArray a = apps();
        synchronized (Store.class) {
            put(o, "apps", a);
            put(o, "busy", busy());
            put(o, "error", error);
            put(o, "last", db.optLong("last"));
            put(o, "set", db.optJSONObject("set"));
            put(o, "ver", BuildConfig.VERSION_NAME);
            put(o, "sdk", Build.VERSION.SDK_INT);
            put(o, "jobs", Jobs.view());
            put(o, "limited", Net.limited());
            return o.toString();
        }
    }

    /** Co ještě nebylo v oznámení. Klíč se zapamatuje, stejná věc se podruhé nehlásí. */
    static synchronized boolean fresh(String key) {
        JSONObject n = db.optJSONObject("noted");
        if (n == null) { n = new JSONObject(); put(db, "noted", n); }
        if (n.has(key)) return false;
        put(n, key, 1);
        save();
        return true;
    }
}
