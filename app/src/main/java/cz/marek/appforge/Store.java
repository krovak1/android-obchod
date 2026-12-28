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
    private static volatile boolean again;
    static volatile String error = "";
    static volatile Runnable listener;
    private static final Map<String, String> sums = new HashMap<>();

    private Store() {}

    static synchronized void init(Context c) {
        if (ctx != null) return;
        ctx = c.getApplicationContext();
        try { db = new JSONObject(read(new FileInputStream(file()))); } catch (Exception e) { db = new JSONObject(); }
        for (String k : new String[]{"repos", "installs", "mine", "set", "pkgs"}) if (db.optJSONObject(k) == null) put(db, k, new JSONObject());
        if (db.optJSONArray("sources") == null) put(db, "sources", new JSONArray());
        parse();
        FDroid.init(ctx);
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

    // ---------- zdroje: další GitHub účty ----------
    private static List<JSONObject> sources() {
        List<JSONObject> l = new ArrayList<>();
        JSONArray a = db.optJSONArray("sources");
        for (int i = 0; i < a.length(); i++) l.add(a.optJSONObject(i));
        return l;
    }

    private static String skey(JSONObject s) { return s.optString("owner") + (s.optString("repo").isEmpty() ? "" : "/" + s.optString("repo")); }

    static String addSource(String text) {
        String[] p = Core.source(text);
        if (p == null) return "Tohle nevypadá jako GitHub. Zadejte jméno účtu nebo odkaz.";
        if (p[0].equalsIgnoreCase(Core.OWNER)) return "Aplikace od " + Core.OWNER + " už v obchodě jsou.";
        synchronized (Store.class) {
            JSONArray keep = new JSONArray();
            for (JSONObject s : sources()) {
                boolean same = s.optString("owner").equalsIgnoreCase(p[0]);
                if (same && (s.optString("repo").isEmpty() || s.optString("repo").equalsIgnoreCase(p[1]))) return "Tenhle zdroj už máte přidaný.";
                if (!same || !p[1].isEmpty()) keep.put(s);      // celý účet nahradí jeho jednotlivé repozitáře
            }
            if (keep.length() >= 20) return "Zdrojů může být nejvýš dvacet.";
            JSONObject n = new JSONObject();
            put(n, "owner", p[0]); put(n, "repo", p[1]);
            keep.put(n);
            put(db, "sources", keep);
            save();
        }
        again();
        return "";
    }

    static void removeSource(String key) {
        synchronized (Store.class) {
            JSONArray keep = new JSONArray();
            for (JSONObject s : sources()) if (!skey(s).equalsIgnoreCase(key)) keep.put(s);
            put(db, "sources", keep);
            JSONObject repos = db.optJSONObject("repos");
            for (String k : keys(repos)) if (!covered(k)) repos.remove(k);
            save();
        }
        changed();
    }

    /** Patří repozitář k některému zdroji? */
    private static boolean covered(String key) {
        if (key.indexOf('/') < 0) return true;
        for (JSONObject s : sources()) if (s.optString("owner").equalsIgnoreCase(Core.ownerOf(key)) && (s.optString("repo").isEmpty() || s.optString("repo").equalsIgnoreCase(Core.repoOf(key)))) return true;
        return false;
    }

    private static List<String> keys(JSONObject o) {
        List<String> l = new ArrayList<>();
        for (Iterator<String> i = o.keys(); i.hasNext(); ) l.add(i.next());
        return l;
    }

    // ---------- obnova ----------
    /** Změnily se zdroje: obnovit, i když už jedna obnova běží. */
    static void again() { again = true; refreshAsync(false); }

    static void refreshAsync(boolean force) { new Thread(() -> refresh(force), "obnova").start(); }

    /** Projde všechny repozitáře autora. Vrátí false, když už obnova běží. */
    static boolean refresh(boolean force) {
        if (!busy.compareAndSet(false, true)) return false;
        changed();
        try {
            do {
                again = false;
                try { work(force); } catch (Exception e) { Log.w(TAG, "obnova", e); error = "Obnova se nepovedla: " + e.getMessage(); }
            } while (again);        // během obnovy přibyl zdroj
        } finally { busy.set(false); changed(); }
        FDroid.sync(false);
        return true;
    }

    private static void work(boolean force) throws Exception {
        long now = System.currentTimeMillis();
        String me = Core.OWNER + "/" + Core.SELF;
        ExecutorService side = Executors.newFixedThreadPool(2);
        side.execute(() -> keep("site", Net.site + "data/apps.js", "window.APPS"));
        side.execute(() -> keep("extra", Net.raw + "/" + me + "/HEAD/katalog.json", "\"aplikace\""));
        side.shutdown();
        side.awaitTermination(40, TimeUnit.SECONDS);
        parse();
        changed();

        ExecutorService pool = Executors.newFixedThreadPool(4);
        AtomicBoolean ok = new AtomicBoolean(true), any = new AtomicBoolean(false);
        // krovak1 první, ať na něj zbude limit API; vypnutý zdroj hlídá jen samotný obchod
        IOException why = null;
        boolean main = on("main", true), listed = false;
        if (main) {
            Map<String, JSONObject> list = null;
            try { list = list(Core.OWNER, ""); listed = true; any.set(true); } catch (IOException e) { why = e; }
            Set<String> names = new LinkedHashSet<>(site.keySet());
            if (list != null) { names.retainAll(list.keySet()); names.addAll(list.keySet()); prune(Core.OWNER, list.keySet()); }
            else synchronized (Store.class) {
                names.addAll(keys(extra.optJSONObject("aplikace")));
                for (String k : keys(db.optJSONObject("repos"))) if (k.indexOf('/') < 0) names.add(k);
            }
            submit(pool, Core.OWNER, names, list, db.optBoolean("baseline"), force, now, ok, any);
        } else submit(pool, Core.OWNER, java.util.Collections.singleton(Core.SELF), null, true, force, now, ok, any);

        List<JSONObject> others;
        synchronized (Store.class) { others = sources(); }
        List<JSONObject> done = new ArrayList<>();
        for (JSONObject src : others) {
            String owner = src.optString("owner"), only = src.optString("repo"), err = "";
            Map<String, JSONObject> list = null;
            Set<String> names = new LinkedHashSet<>();
            try {
                list = list(owner, only);
                any.set(true);
                // GitHub vrací jména ve správné velikosti písmen, i když je člověk napsal jinak
                for (JSONObject x : list.values()) if (x.optJSONObject("owner") != null) { owner = x.optJSONObject("owner").optString("login", owner); break; }
                if (!only.isEmpty() && !list.isEmpty()) only = list.keySet().iterator().next();
                names.addAll(list.keySet());
                if (only.isEmpty()) prune(owner, list.keySet());
            } catch (Net.Status e) {
                if (e.code == 404) err = only.isEmpty() ? "Tenhle účet na GitHubu není." : "Tenhle repozitář na GitHubu není.";
                else if (e.code != 403 && e.code != 429) err = "GitHub teď neodpovídá.";
            } catch (IOException e) { if (why == null) why = e; }
            if (list == null && err.isEmpty()) try {        // vyčerpaný limit API nebo výpadek
                if (!only.isEmpty()) names.add(only);
                else {
                    synchronized (Store.class) { for (String k : keys(db.optJSONObject("repos"))) if (k.indexOf('/') > 0 && Core.ownerOf(k).equalsIgnoreCase(owner)) names.add(Core.repoOf(k)); }
                    if (Net.limited()) names.addAll(Core.webRepos(Net.text(Net.web + "/" + owner + "?tab=repositories&type=source"), owner));
                }
            } catch (Net.Status e) { if (e.code == 404) err = "Tenhle účet na GitHubu není."; }
            catch (IOException e) { if (names.isEmpty()) err = "Nepovedlo se načíst, zkusím to příště."; }
            synchronized (Store.class) {
                put(src, "owner", owner); put(src, "repo", only); put(src, "err", err);
                if (!covered(owner + "/" + (only.isEmpty() ? "x" : only))) continue;       // mezitím odebraný
            }
            submit(pool, owner, names, list, src.optBoolean("baseline"), force, now, ok, any);
            if (list != null) done.add(src);
        }
        changed();
        pool.shutdown();
        if (!pool.awaitTermination(4, TimeUnit.MINUTES)) { pool.shutdownNow(); ok.set(false); }
        synchronized (Store.class) { for (JSONObject src : others) { put(src, "checked", true); if (ok.get() && done.contains(src)) put(src, "baseline", true); } }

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
            if (listed && ok.get()) db.put("baseline", true);
        }
        error = any.get() || Net.limited() || !main && others.isEmpty() ? "" : why instanceof Net.Status ? "GitHub teď neodpovídá, zkuste to za chvíli." : "Bez připojení k internetu. Ukazuji poslední uložený stav.";
        save();
    }

    /** Kolik naposledy měněných repozitářů cizího účtu se prochází, ať velký účet nevyčerpá limit. */
    private static final int MAX = 60;

    /** Veřejné repozitáře účtu, nebo jeden zadaný. */
    private static Map<String, JSONObject> list(String owner, String only) throws IOException, JSONException {
        if (Net.limited()) throw new IOException("limit");
        Map<String, JSONObject> l = new java.util.LinkedHashMap<>();
        if (!only.isEmpty()) {
            JSONObject r = new JSONObject(Net.text(Net.api + "/repos/" + owner + "/" + only));
            l.put(r.getString("name"), r);
            return l;
        }
        boolean me = owner.equals(Core.OWNER);
        for (int p = 1; p <= (me ? 5 : 1); p++) {
            JSONArray a = new JSONArray(Net.text(Net.api + "/users/" + owner + "/repos?per_page=100&sort=pushed&page=" + p));
            for (int i = 0; i < a.length() && (me || l.size() < MAX); i++) {
                JSONObject r = a.getJSONObject(i);
                if (!r.optBoolean("fork") && !r.optBoolean("disabled") && !r.optBoolean("private")) l.put(r.getString("name"), r);
            }
            if (a.length() < 100) break;
        }
        return l;
    }

    /** Smazané a schované repozitáře zmizí i z obchodu. */
    private static synchronized void prune(String owner, Set<String> have) {
        JSONObject repos = db.optJSONObject("repos");
        for (String k : keys(repos)) if (Core.ownerOf(k).equalsIgnoreCase(owner) && !have.contains(Core.repoOf(k))) repos.remove(k);
    }

    private static void submit(ExecutorService pool, String owner, Set<String> names, Map<String, JSONObject> list, boolean baseline, boolean force, long now, AtomicBoolean ok, AtomicBoolean any) {
        for (String n : names) {
            String key = Core.key(owner, n);
            JSONObject r = list == null ? null : list.get(n), old;
            synchronized (Store.class) { old = db.optJSONObject("repos").optJSONObject(key); }
            String pushed = Core.str(r, "pushed_at");
            if (!Core.due(old, pushed, ms(pushed), now, force)) continue;
            pool.execute(() -> {
                try { one(owner, n, r, old, pushed, baseline); any.set(true); changed(); }
                catch (Exception e) { Log.w(TAG, "vydání " + key + ": " + e); ok.set(false); }
            });
        }
    }

    private static void keep(String key, String url, String must) {
        try {
            String t = Net.text(url);
            if (t.contains(must)) synchronized (Store.class) { put(db, key, t); }
        } catch (IOException e) { Log.w(TAG, key + ": " + e); }
    }

    private static long ms(String iso) { try { return Instant.parse(iso).toEpochMilli(); } catch (Exception e) { return 0; } }

    /** Vydání jednoho repozitáře: API, při vyčerpaném limitu webové stránky. */
    private static void one(String owner, String n, JSONObject r, JSONObject old, String pushed, boolean baseline) throws Exception {
        String rp = owner + "/" + n, key = Core.key(owner, n);
        boolean me = key.equals(n);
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
        JSONArray tp = r == null ? null : r.optJSONArray("topics");
        o.put("cat", tp != null ? tp.toString().matches(".*\"(android-)?(game|games|hra|hry)\".*") ? "games" : "" : old == null ? "" : old.optString("cat"));
        boolean had = old != null && old.optJSONArray("rel") != null && old.optJSONArray("rel").length() > 0;
        o.put("first", had ? old.optLong("first") : rel.length() > 0 && baseline ? now : 0);
        JSONObject meta = old == null ? null : old.optJSONObject("meta");
        if (rel.length() > 0 && !(me && site.containsKey(n)) && (meta == null || !pushed.equals(old.optString("pushed")))) meta = meta(rp);
        if (meta != null) o.put("meta", meta);
        synchronized (Store.class) { if (covered(key)) db.getJSONObject("repos").put(key, o); }
        Log.i(TAG, "repozitář " + key + ": " + rel.length() + " vydání s APK");
    }

    /** Aplikace, která na webu ještě není: název, popis, obrázky a ikona rovnou z repozitáře. */
    private static JSONObject meta(String rp) throws JSONException {
        String base = Net.raw + "/" + rp + "/HEAD/";
        JSONObject m = new JSONObject();
        try { m = Core.readme(Net.text(base + "README.md"), base); } catch (IOException ignored) { }
        String[] icons = {"fastlane/metadata/android/cs-CZ/images/icon.png", "fastlane/metadata/android/en-US/images/icon.png", "app/src/main/res/mipmap-xxxhdpi/ic_launcher.png", "app/src/main/res/mipmap-xxxhdpi/ic_launcher.webp",
                "android/app/src/main/res/mipmap-xxxhdpi/ic_launcher.png", "icon.png", "ikona.png", "assets/icon.png", "assets/ikona.png", "docs/icon.png", "docs/ikona.png", "icon.svg", "docs/icon.svg"};
        for (String i : icons) if (Net.exists(base + i)) { m.put("icon", base + i); break; }
        // snímky pro F-Droid a Google Play mívají stálé jméno, jsou lepší než obrázky z README
        for (String dir : new String[]{"cs-CZ", "cs", "en-US"}) for (String ext : new String[]{"png", "jpg"}) for (String z : new String[]{"", "0"}) {
            String p = base + "fastlane/metadata/android/" + dir + "/images/phoneScreenshots/" + z;
            JSONArray sh = new JSONArray();
            for (int i = 1; i <= 8 && Net.exists(p + i + "." + ext); i++) sh.put(new JSONObject().put("src", p + i + "." + ext).put("caption", ""));
            if (sh.length() > 0) return m.put("shots", sh);
        }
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

    private static JSONObject ex(String repo) { if (repo.indexOf('/') > 0) return null; JSONObject a = extra.optJSONObject("aplikace"); return a == null ? null : a.optJSONObject(repo); }

    static synchronized void learned(String repo, String p) { put(db.optJSONObject("pkgs"), repo, p); save(); }

    /** Obchod zná přesnou značku vydání, i když aplikace uvnitř hlásí jiné číslo verze. */
    static synchronized void installed(String p, String tag, String key) {
        PackageInfo i = pkg(p);
        if (i == null) return;
        JSONObject o = new JSONObject();
        put(o, "tag", tag); put(o, "time", i.lastUpdateTime); put(o, "key", key);
        put(db.optJSONObject("installs"), p, o);
        save();
    }

    private static String known(PackageInfo i, String key) {
        JSONObject o = db.optJSONObject("installs").optJSONObject(i.packageName);
        return o != null && o.optLong("time") == i.lastUpdateTime && o.optString("key", key).equals(key) ? o.optString("tag") : "";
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
            boolean beta = on("beta", false), main = on("main", true);
            long now = System.currentTimeMillis();
            for (Iterator<String> it = repos.keys(); it.hasNext(); ) {
                String n = it.next(), owner = Core.ownerOf(n), repo = Core.repoOf(n);
                boolean me = n.equals(repo);
                JSONObject r = repos.getJSONObject(n), s = me ? site.get(n) : null, x = ex(n), meta = r.optJSONObject("meta");
                JSONArray rel = r.optJSONArray("rel");
                JSONObject last = Core.latest(rel, beta);
                if (last == null || me && !main && !n.equals(Core.SELF) || me && hide != null && hide.toString().contains("\"" + n + "\"")) continue;
                boolean self = n.equals(Core.SELF);
                String name = self ? "AppForge" : s != null ? s.optString("name") : meta != null && !meta.optString("name").isEmpty() ? meta.optString("name") : repo;
                if (ex(n) == null && db.optJSONObject("pkgs").optString(n).isEmpty() && labels == null) {
                    labels = new HashMap<>();
                    PackageManager m = ctx.getPackageManager();
                    for (ApplicationInfo a : m.getInstalledApplications(0)) if ((a.flags & ApplicationInfo.FLAG_SYSTEM) == 0) labels.put(Core.key(String.valueOf(a.loadLabel(m))), a.packageName);
                }
                String id = s != null ? s.optString("id") : n, p = pkgOf(n, name, labels == null ? new HashMap<>() : labels);
                PackageInfo i = pkg(p);
                JSONObject o = new JSONObject().put("id", id).put("key", n).put("owner", owner).put("repo", repo).put("name", name).put("self", self).put("pkg", p);
                String desc = r.optString("desc"), tl = s != null ? s.optString("tagline") : desc.isEmpty() && meta != null ? meta.optString("tagline") : desc;
                o.put("tagline", self ? "Obchod s aplikacemi z GitHubu. Hlídá aktualizace a nové aplikace." : tl);
                o.put("cat", s != null ? s.optString("category") : r.optString("cat")).put("kids", x != null && x.optBoolean("deti")).put("onWeb", s != null);
                o.put("color", s != null ? s.optString("color") : "");
                String ic = s != null ? s.optString("iconPath") : "";
                o.put("icon", !ic.isEmpty() ? Net.site + ic : meta != null ? meta.optString("icon") : "");
                JSONArray shots = new JSONArray();
                if (x != null && x.optJSONArray("obrazky") != null) for (int k = 0; k < x.getJSONArray("obrazky").length(); k++) {
                    JSONArray q = x.getJSONArray("obrazky").getJSONArray(k);
                    shots.put(new JSONObject().put("src", Net.raw + "/" + owner + "/" + repo + "/HEAD/" + q.getString(0)).put("caption", q.optString(1)));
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
                o.put("log", Net.raw + "/" + owner + "/" + repo + "/HEAD/" + (x != null && !x.optString("zmeny").isEmpty() ? x.optString("zmeny") : "CHANGELOG.md"));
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
                    String v = i.versionName == null ? "" : i.versionName, kn = known(i, n);
                    st = Core.status(v, kn, last.optString("tag"));
                    if (st == Core.UPDATE && kn.isEmpty() && same(i, last)) { installed(p, last.optString("tag"), n); st = Core.OK; }
                    o.put("have", kn.isEmpty() ? v : Core.version(kn)).put("ours", installer(p).equals(ctx.getPackageName()));
                }
                o.put("status", st);
                out.put(rated(o, id));
            }
            FDroid.installed(out, pkgs(out));
        } catch (JSONException e) { Log.w(TAG, "seznam", e); }
        return out;
    }

    static synchronized JSONObject rated(JSONObject o, String id) { put(o, "rating", ratings.get(id)); put(o, "mine", db.optJSONObject("mine").optJSONObject(id)); return o; }

    /** Balíčky, o které se stará GitHub; F-Droid je znovu nenabízí. */
    static Set<String> pkgs(JSONArray a) {
        Set<String> s = new LinkedHashSet<>();
        for (int i = 0; i < a.length(); i++) if (!a.optJSONObject(i).optBoolean("fd") && !a.optJSONObject(i).optString("pkg").isEmpty()) s.add(a.optJSONObject(i).optString("pkg"));
        return s;
    }

    static JSONObject app(String id) {
        if (id.startsWith("fd:")) return FDroid.app(id);
        JSONArray a = apps();
        for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optString("id").equals(id)) return a.optJSONObject(i);
        return null;
    }

    static List<JSONObject> updates() {
        List<JSONObject> l = new ArrayList<>();
        JSONArray a = apps();
        for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optInt("status") == Core.UPDATE) l.add(a.optJSONObject(i));
        l.sort((p, q) -> Integer.compare(rank(p), rank(q)));
        return l;
    }

    /** GitHub první, pak F-Droid, sebe až nakonec: aktualizace obchod ukončí. */
    private static int rank(JSONObject a) { return a.optBoolean("self") ? 2 : a.optBoolean("fd") ? 1 : 0; }

    static String state() {
        JSONObject o = new JSONObject();
        JSONArray a = apps();
        synchronized (Store.class) {
            put(o, "apps", a);
            put(o, "busy", busy());
            put(o, "error", error);
            put(o, "last", db.optLong("last"));
            put(o, "set", db.optJSONObject("set"));
            put(o, "fd", FDroid.view());
            put(o, "sources", db.optJSONArray("sources"));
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
