package cz.marek.appforge;

import android.content.ContentValues;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.net.ConnectivityManager;
import android.os.Build;
import android.util.JsonReader;
import android.util.JsonToken;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/** Repozitáře F-Droidu. Ve výchozím stavu vypnuté: dokud je člověk nezapne, nic se nestahuje ani neukazuje. */
final class FDroid extends SQLiteOpenHelper {
    static final class Repo {
        final String id, name, fp, page;
        String url;
        volatile String status = "", err = "";
        Repo(String id, String name, String url, String fp, String page) { this.id = id; this.name = name; this.url = url; this.fp = fp; this.page = page; }
        boolean on() { return Store.on("fd_" + id, false); }
    }

    /** Pořadí je i přednost, když je aplikace ve dvou repozitářích. Otisk je klíč, kterým je podepsaný seznam. */
    static final Repo[] REPOS = {
            new Repo("fdroid", "F-Droid", "https://f-droid.org/repo", "43238d512c1e5eb2d6569f4a3afbf5523418b82e0a3ed1552770abb9a9c9ccab", "https://f-droid.org/packages/"),
            new Repo("izzy", "IzzyOnDroid", "https://apt.izzysoft.de/fdroid/repo", "3bf0d6abfeae2f401707b6d966be743bf0eee49c2561b9ba39073711f628937a", "https://apt.izzysoft.de/fdroid/index/apk/"),
    };
    private static FDroid me;
    private static Context ctx;
    private static final AtomicBoolean busy = new AtomicBoolean();
    private static volatile boolean again;
    private static final Map<String, Set<String>> signers = new HashMap<>();

    private FDroid(Context c) { super(c, "fdroid.db", null, 1); setWriteAheadLoggingEnabled(true); }

    static void init(Context c) { ctx = c.getApplicationContext(); me = new FDroid(ctx); }

    @Override public void onCreate(SQLiteDatabase d) {
        d.execSQL("CREATE TABLE a(repo TEXT, ord INT, pkg TEXT, name TEXT, norm TEXT, cats TEXT, game INT, updated INT, data TEXT, PRIMARY KEY(pkg, repo))");
        d.execSQL("CREATE INDEX a_new ON a(updated)");
        d.execSQL("CREATE TABLE m(repo TEXT PRIMARY KEY, sha TEXT, ts INT, checked INT, cats TEXT, n INT)");
    }

    @Override public void onUpgrade(SQLiteDatabase d, int a, int b) { d.execSQL("DROP TABLE IF EXISTS a"); d.execSQL("DROP TABLE IF EXISTS m"); onCreate(d); }

    static boolean any() { for (Repo r : REPOS) if (r.on()) return true; return false; }
    private static Repo repo(String id) { for (Repo r : REPOS) if (r.id.equals(id)) return r; return REPOS[0]; }

    // ---------- stažení seznamu ----------
    /** Zapnutí nebo vypnutí repozitáře v nastavení. */
    static void toggled() {
        again = true;
        new Thread(() -> sync(true), "fdroid").start();
    }

    /** user = člověk si o to řekl, smí i přes mobilní data. Jinak nejvýš dvakrát denně a jen přes Wi-Fi. */
    static void sync(boolean user) {
        if (!busy.compareAndSet(false, true)) return;
        try {
            do {
                boolean u = user || again;
                again = false;
                for (Repo r : REPOS) {
                    if (!r.on()) { if (meta(r.id, "n") > 0) drop(r); continue; }
                    try { one(r, u); r.err = ""; }
                    catch (SecurityException e) { r.err = "Seznam nemá správný podpis, nepoužil jsem ho."; Log.w(Store.TAG, "fdroid " + r.id, e); }
                    catch (Exception e) { r.err = "Seznam se nepovedlo stáhnout, zkusím to příště."; Log.w(Store.TAG, "fdroid " + r.id + ": " + e); }
                    r.status = "";
                    if (!r.on()) drop(r);
                    Store.changed();
                }
            } while (again);
        } finally { busy.set(false); Store.changed(); }
    }

    private static void drop(Repo r) {
        SQLiteDatabase d = me.getWritableDatabase();
        d.delete("a", "repo=?", new String[]{r.id});
        d.delete("m", "repo=?", new String[]{r.id});
        r.err = "";
        Store.changed();
    }

    private static long meta(String id, String col) {
        try (Cursor c = me.getReadableDatabase().rawQuery("SELECT " + col + " FROM m WHERE repo=?", new String[]{id})) { return c.moveToFirst() ? c.getLong(0) : 0; }
    }

    private static void one(Repo r, boolean user) throws Exception {
        long now = System.currentTimeMillis(), had = meta(r.id, "n");
        if (now - meta(r.id, "checked") < (user ? Core.MIN : 12 * Core.HOUR) && had > 0) return;
        if (!user && ctx.getSystemService(ConnectivityManager.class).isActiveNetworkMetered()) return;
        r.status = "Zjišťuji změny…";
        Store.changed();
        File jar = new File(ctx.getCacheDir(), r.id + "-entry.jar"), idx = new File(ctx.getCacheDir(), r.id + "-index.json");
        try {
            fetch(r.url + "/entry.jar", jar, 0, null);
            JSONObject e = new JSONObject(signed(jar, r.fp)), i = e.getJSONObject("index");
            String sha = i.getString("sha256").toLowerCase(java.util.Locale.ROOT), old = "";
            try (Cursor c = me.getReadableDatabase().rawQuery("SELECT sha FROM m WHERE repo=?", new String[]{r.id})) { if (c.moveToFirst()) old = c.getString(0); }
            if (e.optLong("timestamp") < meta(r.id, "ts")) throw new IOException("starší seznam, než už mám");
            if (!sha.equals(old) || had == 0) {
                fetch(r.url + i.getString("name"), idx, i.optLong("size"), r);
                if (!Store.sha(idx).equals(sha)) throw new SecurityException("otisk seznamu nesedí");
                r.status = "Zpracovávám seznam…";
                Store.changed();
                read(r, idx, sha, e.optLong("timestamp"));
            } else {
                ContentValues v = new ContentValues();
                v.put("checked", now);
                me.getWritableDatabase().update("m", v, "repo=?", new String[]{r.id});
            }
        } finally { jar.delete(); idx.delete(); }
    }

    /** Obsah entry.json, jen když je podepsaný klíčem repozitáře. */
    static String signed(File f, String fp) throws Exception {
        try (JarFile j = new JarFile(f, true)) {
            JarEntry e = j.getJarEntry("entry.json");
            if (e == null) throw new SecurityException("chybí entry.json");
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            try (InputStream in = j.getInputStream(e)) { byte[] b = new byte[8192]; for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n); }
            Certificate[] c = e.getCertificates();      // platí až po přečtení celého souboru
            if (c == null || c.length == 0 || !hex(c[0].getEncoded()).equals(fp)) throw new SecurityException("cizí podpis");
            return new String(o.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static String hex(byte[] data) throws Exception {
        StringBuilder s = new StringBuilder();
        for (byte x : MessageDigest.getInstance("SHA-256").digest(data)) s.append(String.format("%02x", x));
        return s.toString();
    }

    private static void fetch(String url, File to, long size, Repo r) throws IOException {
        HttpURLConnection h = Net.open(url, "GET");
        try {
            if (h.getResponseCode() != 200) throw new Net.Status(h.getResponseCode(), url);
            long got = 0, told = 0;
            try (InputStream in = h.getInputStream(); FileOutputStream o = new FileOutputStream(to)) {
                byte[] b = new byte[1 << 16];
                for (int n; (n = in.read(b)) > 0; ) {
                    o.write(b, 0, n);
                    got += n;
                    if (got > 300_000_000L) throw new IOException("příliš velký soubor");
                    if (r != null && System.currentTimeMillis() - told > 700) {
                        if (!r.on()) throw new IOException("vypnuto");
                        told = System.currentTimeMillis();
                        r.status = "Stahuji seznam" + (size > 0 ? " " + Math.min(99, got * 100 / size) + " %" : "…");
                        Store.changed();
                    }
                }
            }
        } finally { h.disconnect(); }
    }

    /** Projde seznam proudem, do paměti se bere vždycky jen jedna aplikace. */
    private static void read(Repo r, File f, String sha, long ts) throws Exception {
        long t = System.currentTimeMillis();
        SQLiteDatabase d = me.getWritableDatabase();
        int n = 0, ord = java.util.Arrays.asList(REPOS).indexOf(r);
        JSONObject cats = new JSONObject();
        d.beginTransactionNonExclusive();
        try (JsonReader j = new JsonReader(new InputStreamReader(new BufferedInputStream(new FileInputStream(f), 1 << 16), StandardCharsets.UTF_8))) {
            d.delete("a", "repo=?", new String[]{r.id});
            j.beginObject();
            while (j.hasNext()) switch (j.nextName()) {
                case "repo":
                    JSONObject c = ((JSONObject) value(j)).optJSONObject("categories");
                    if (c != null) for (java.util.Iterator<String> k = c.keys(); k.hasNext(); ) { String id = k.next(), s = Fd.text(c.getJSONObject(id).optJSONObject("name")); cats.put(id, s.isEmpty() ? id : s); }
                    break;
                case "packages":
                    j.beginObject();
                    while (j.hasNext()) {
                        String p = j.nextName();
                        JSONObject o = Fd.row(p, (JSONObject) value(j), Build.SUPPORTED_ABIS, Build.VERSION.SDK_INT);
                        if (o == null) continue;
                        ContentValues v = new ContentValues();
                        String cs = "|";
                        for (int i = 0; i < o.getJSONArray("cats").length(); i++) cs += o.getJSONArray("cats").getString(i) + "|";
                        v.put("repo", r.id); v.put("ord", ord); v.put("pkg", p); v.put("name", o.getString("name"));
                        v.put("norm", Fd.norm(o.getString("name") + " " + o.getString("summary") + " " + p + " " + o.getString("author")));
                        v.put("cats", cs); v.put("game", cs.contains("|Games|") ? 1 : 0); v.put("updated", o.getLong("updated")); v.put("data", o.toString());
                        d.insertWithOnConflict("a", null, v, SQLiteDatabase.CONFLICT_REPLACE);
                        n++;
                    }
                    j.endObject();
                    break;
                default: j.skipValue();
            }
            j.endObject();
            if (n == 0) throw new IOException("prázdný seznam");
            ContentValues v = new ContentValues();
            v.put("repo", r.id); v.put("sha", sha); v.put("ts", ts); v.put("checked", System.currentTimeMillis()); v.put("cats", cats.toString()); v.put("n", n);
            d.insertWithOnConflict("m", null, v, SQLiteDatabase.CONFLICT_REPLACE);
            d.setTransactionSuccessful();
        } finally { d.endTransaction(); }
        synchronized (names) { names.clear(); }
        Log.i(Store.TAG, "fdroid " + r.id + ": " + n + " aplikací, " + f.length() / 1000000 + " MB, " + (System.currentTimeMillis() - t) + " ms");
    }

    private static Object value(JsonReader j) throws IOException, JSONException {
        JsonToken t = j.peek();
        switch (t) {
            case BEGIN_OBJECT:
                JSONObject o = new JSONObject();
                j.beginObject();
                while (j.hasNext()) { String k = j.nextName(); o.put(k, value(j)); }
                j.endObject();
                return o;
            case BEGIN_ARRAY:
                JSONArray a = new JSONArray();
                j.beginArray();
                while (j.hasNext()) a.put(value(j));
                j.endArray();
                return a;
            case NUMBER:
                String s = j.nextString();
                try { return Long.parseLong(s); } catch (NumberFormatException e) { return Double.parseDouble(s); }
            case BOOLEAN: return j.nextBoolean();
            case NULL: j.nextNull(); return JSONObject.NULL;
            default: return j.nextString();
        }
    }

    // ---------- pohled pro obrazovku ----------
    /** Otisky podpisů aplikace v telefonu. */
    @SuppressWarnings("deprecation")
    private static Set<String> signers(PackageInfo i) {
        String k = i.packageName + i.lastUpdateTime;
        synchronized (signers) { if (signers.containsKey(k)) return signers.get(k); }
        Set<String> s = new HashSet<>();
        try {
            int f = PackageManager.GET_SIGNATURES | (Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : 0);
            for (Signature x : Jobs.sign(ctx.getPackageManager().getPackageInfo(i.packageName, f))) s.add(hex(x.toByteArray()));
        } catch (Exception e) { Log.w(Store.TAG, "podpis " + i.packageName, e); }
        synchronized (signers) { signers.put(k, s); }
        return s;
    }

    private static JSONObject item(String repo, String data, boolean full) throws JSONException {
        JSONObject d = new JSONObject(data), b = d.getJSONObject("best");
        Repo r = repo(repo);
        String pkg = d.getString("pkg"), id = "fd:" + pkg;
        JSONObject o = new JSONObject().put("id", id).put("key", id).put("fd", true).put("owner", r.name).put("repo", pkg).put("pkg", pkg).put("name", d.getString("name")).put("self", false)
                .put("tagline", d.optString("summary")).put("kids", false).put("color", "").put("dl", 0).put("isNew", false).put("found", 0).put("first", 0)
                .put("features", new JSONArray()).put("history", new JSONArray()).put("manual", "").put("log", "").put("icon", d.optString("icon").isEmpty() ? "" : r.url + enc(d.optString("icon")));
        JSONArray cs = d.optJSONArray("cats"), shots = new JSONArray();
        o.put("cat", cs != null && cs.toString().contains("\"Games\"") ? "games" : "").put("catName", cs == null || cs.length() == 0 ? "" : catName(cs.optString(0)));
        PackageInfo i = Store.pkg(pkg);
        int st = Core.NONE;
        if (i != null) {
            JSONObject mine = null, alts = d.getJSONObject("alts");
            for (String s : signers(i)) if (alts.has(s)) mine = alts.getJSONObject(s);
            String by = Store.installer(pkg);
            long vc = Build.VERSION.SDK_INT >= 28 ? i.getLongVersionCode() : i.versionCode;
            if (mine != null) b = mine;
            // jiný podpis nebo instalace z Google Play: obchod se do ní neplete
            boolean care = mine != null && !by.equals("com.android.vending");
            st = !care || vc == b.optLong("vc") ? Core.OK : vc < b.optLong("vc") ? Core.UPDATE : Core.NEWER;
            o.put("have", i.versionName == null ? "" : i.versionName).put("ours", by.equals(ctx.getPackageName())).put("care", care);
        }
        o.put("status", st).put("latest", new JSONObject().put("tag", b.optString("ver")).put("ver", b.optString("ver")).put("date", iso(b.optLong("added") > 0 ? b.optLong("added") : d.optLong("updated")))
                .put("body", full ? b.optString("news") : "").put("size", b.optLong("size")).put("file", b.optString("file").substring(1)).put("url", r.url + enc(b.optString("file"))).put("sha", b.optString("sha")).put("pre", false));
        if (full) {
            JSONArray s = d.optJSONArray("shots");
            for (int k = 0; s != null && k < s.length(); k++) shots.put(new JSONObject().put("src", r.url + enc(s.getString(k))).put("caption", ""));
            o.put("desc", d.optString("desc")).put("license", d.optString("license")).put("author", d.optString("author")).put("src", d.optString("src")).put("page", r.page + pkg).put("anti", b.optJSONArray("anti"));
        }
        return Store.rated(o.put("shots", shots), id);
    }

    private static String enc(String path) { return android.net.Uri.encode(path, "/"); }
    private static String iso(long ms) { return ms <= 0 ? "" : Instant.ofEpochMilli(ms).toString(); }

    private static final Map<String, String> names = new HashMap<>();

    private static String catName(String id) {
        synchronized (names) {
            if (!names.containsKey(id)) {
                names.put(id, id);
                for (Repo r : REPOS) try (Cursor c = me.getReadableDatabase().rawQuery("SELECT cats FROM m WHERE repo=?", new String[]{r.id})) {
                    if (c.moveToFirst()) { String s = new JSONObject(c.getString(0)).optString(id); if (!s.isEmpty()) { names.put(id, s); break; } }
                } catch (JSONException ignored) { }
            }
            return names.get(id);
        }
    }

    /** Stejná aplikace se ukáže jednou: z GitHubu, jinak z repozitáře, který je první v pořadí. */
    private static final String ONCE = "NOT EXISTS(SELECT 1 FROM a b WHERE b.pkg=a.pkg AND b.ord<a.ord)";

    /** {q, cat, sort, repo, game: 0|1|-1, from, n} */
    static JSONArray list(JSONObject w, Set<String> git) {
        JSONArray out = new JSONArray();
        if (!any()) return out;
        List<String> arg = new ArrayList<>();
        StringBuilder s = new StringBuilder("SELECT repo, data FROM a WHERE ");
        String only = "";
        for (Repo r : REPOS) if (r.name.equals(w.optString("repo"))) only = r.id;
        if (only.isEmpty()) s.append(ONCE); else { s.append("repo=?"); arg.add(only); }
        if (w.optInt("game", -1) >= 0) s.append(" AND game=").append(w.optInt("game"));
        if (!w.optString("cat").isEmpty()) { s.append(" AND instr(cats, ?)>0"); arg.add("|" + w.optString("cat") + "|"); }
        String q = Fd.norm(w.optString("q")).trim();
        for (String x : q.split("\\s+")) if (!x.isEmpty()) { s.append(" AND instr(norm, ?)>0"); arg.add(x); }
        for (String p : git) { s.append(" AND pkg<>?"); arg.add(p); }
        s.append(" ORDER BY ");
        if (!q.isEmpty()) { s.append("CASE instr(norm, ?) WHEN 1 THEN 0 ELSE 1 END, "); arg.add(q); }
        s.append(w.optString("sort").equals("az") ? "name COLLATE LOCALIZED" : "updated DESC, pkg").append(" LIMIT ").append(Math.min(400, w.optInt("n", 40))).append(" OFFSET ").append(Math.max(0, w.optInt("from")));
        try (Cursor c = me.getReadableDatabase().rawQuery(s.toString(), arg.toArray(new String[0]))) {
            while (c.moveToNext()) out.put(item(c.getString(0), c.getString(1), false));
        } catch (Exception e) { Log.w(Store.TAG, "fdroid seznam", e); }
        return out;
    }

    static JSONObject app(String id) {
        try (Cursor c = me.getReadableDatabase().rawQuery("SELECT repo, data FROM a WHERE pkg=? ORDER BY ord LIMIT 1", new String[]{id.substring(3)})) { return c.moveToFirst() ? item(c.getString(0), c.getString(1), true) : null; }
        catch (Exception e) { Log.w(Store.TAG, "fdroid " + id, e); return null; }
    }

    /** Co je z F-Droidu v telefonu, bez aplikací, které hlídá GitHub. */
    static void installed(JSONArray out, Set<String> git) {
        if (!any()) return;
        List<String> p = new ArrayList<>();
        for (ApplicationInfo a : ctx.getPackageManager().getInstalledApplications(0)) if ((a.flags & ApplicationInfo.FLAG_SYSTEM) == 0 && !git.contains(a.packageName)) p.add(a.packageName);
        for (int i = 0; i < p.size(); i += 400) {
            List<String> l = p.subList(i, Math.min(p.size(), i + 400));
            StringBuilder s = new StringBuilder("SELECT repo, data FROM a WHERE " + ONCE + " AND pkg IN (");
            for (int k = 0; k < l.size(); k++) s.append(k == 0 ? "?" : ",?");
            try (Cursor c = me.getReadableDatabase().rawQuery(s.append(") ORDER BY name COLLATE LOCALIZED").toString(), l.toArray(new String[0]))) {
                while (c.moveToNext()) { JSONObject o = item(c.getString(0), c.getString(1), false); if (o.optBoolean("care")) out.put(o); }
            } catch (Exception e) { Log.w(Store.TAG, "fdroid telefon", e); }
        }
    }

    static JSONArray cats(String repo) {
        Map<String, Integer> n = new java.util.TreeMap<>();
        JSONArray out = new JSONArray();
        String only = "";
        for (Repo r : REPOS) if (r.name.equals(repo)) only = " WHERE repo='" + r.id + "'";
        try (Cursor c = me.getReadableDatabase().rawQuery("SELECT cats, count(*) FROM a" + only + " GROUP BY cats", null)) {
            while (c.moveToNext()) for (String x : c.getString(0).split("\\|")) if (!x.isEmpty()) n.merge(x, c.getInt(1), Integer::sum);
        }
        List<String> l = new ArrayList<>(n.keySet());
        l.sort((a, b) -> n.get(b) - n.get(a));
        for (String x : l) if (!x.equals("Games")) out.put(new JSONArray().put(x).put(catName(x)));
        return out;
    }

    static JSONArray view() {
        JSONArray out = new JSONArray();
        for (Repo r : REPOS) {
            JSONObject o = new JSONObject();
            Store.put(o, "id", r.id); Store.put(o, "name", r.name); Store.put(o, "on", r.on()); Store.put(o, "status", r.status); Store.put(o, "err", r.err);
            Store.put(o, "n", r.on() ? meta(r.id, "n") : 0); Store.put(o, "ts", r.on() ? meta(r.id, "ts") : 0);
            out.put(o);
        }
        return out;
    }
}
