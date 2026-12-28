package cz.marek.appforge;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pravidla obchodu bez Androidu, zkouší se na počítači (CoreTest). */
final class Core {
    static final String OWNER = "krovak1", SELF = "android-obchod";
    private static final Pattern NUM = Pattern.compile("\\d+(?:\\.\\d+)*");
    private static final Pattern PRE = Pattern.compile("(?i)(?:^|[-_. \\d])(alpha|beta|rc|dev|rtm|pre|preview|test|nahled)[-_. ]?(\\d*)");
    private static final Pattern MARK = Pattern.compile("appforge:([A-Za-z0-9._/:-]+):([1-5])");

    private Core() {}

    /** v4.0 a 4.0.0 je totéž; 4.0-rc1 je starší než 4.0. */
    static int compare(String a, String b) {
        int[] x = nums(a), y = nums(b);
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int c = Integer.compare(i < x.length ? x[i] : 0, i < y.length ? y[i] : 0);
            if (c != 0) return c;
        }
        return Integer.compare(pre(a), pre(b));
    }

    static boolean hasNumber(String v) { return v != null && NUM.matcher(v).find(); }

    private static int[] nums(String v) {
        Matcher m = NUM.matcher(v == null ? "" : v);
        if (!m.find()) return new int[0];
        String[] p = m.group().split("\\.");
        int[] r = new int[p.length];
        for (int i = 0; i < p.length; i++) try { r[i] = Integer.parseInt(p[i]); } catch (NumberFormatException e) { r[i] = Integer.MAX_VALUE; }
        return r;
    }

    private static int pre(String v) {
        Matcher m = PRE.matcher(v == null ? "" : v);
        if (!m.find()) return Integer.MAX_VALUE;
        String[] order = {"dev", "test", "nahled", "alpha", "pre", "preview", "beta", "rc", "rtm"};
        int k = 0;
        for (int i = 0; i < order.length; i++) if (order[i].equalsIgnoreCase(m.group(1))) k = i;
        int n = 0;
        try { n = m.group(2).isEmpty() ? 0 : Integer.parseInt(m.group(2)); } catch (NumberFormatException ignored) { }
        return k * 10000 + Math.min(n, 9999);
    }

    static boolean isPre(String tag) { return PRE.matcher(tag == null ? "" : tag).find(); }

    static String version(String tag) {
        return tag == null ? "" : tag.replaceFirst("^[vV](?=\\d)", "");
    }

    /** Nejvhodnější APK pro procesor telefonu; ladicí a zkušební sestavení jen když nic jiného není. */
    static JSONObject pickApk(JSONArray assets, String[] abis) {
        JSONObject best = null;
        int top = Integer.MIN_VALUE;
        for (int i = 0; assets != null && i < assets.length(); i++) {
            JSONObject a = assets.optJSONObject(i);
            if (a == null) continue;
            String n = a.optString("name").toLowerCase(Locale.ROOT);
            if (!n.endsWith(".apk")) continue;
            int s = 50;
            String abi = n.matches(".*(arm64|aarch64|v8a).*") ? "arm64-v8a" : n.matches(".*(armeabi|armv7|v7a).*") ? "armeabi-v7a"
                    : n.matches(".*(x86_64|x64).*") ? "x86_64" : n.matches(".*(x86|i686).*") ? "x86" : "";
            if (!abi.isEmpty()) {
                int k = -1;
                for (int j = 0; j < abis.length; j++) if (abis[j].equals(abi)) k = j;
                if (k < 0) continue;
                s = 60 - k;
            }
            if (n.matches(".*(debug|unsigned|test|nahled|preview|benchmark).*")) s -= 100;
            if (s > top) { top = s; best = a; }
        }
        return best;
    }

    /** Vydání GitHubu zkrácená na to, co obchod potřebuje; jen ta s APK, od nejnovějšího. */
    static JSONArray releases(JSONArray in, String[] abis) throws JSONException {
        List<JSONObject> l = new ArrayList<>();
        for (int i = 0; i < in.length(); i++) {
            JSONObject r = in.getJSONObject(i);
            if (r.optBoolean("draft")) continue;
            JSONArray as = r.optJSONArray("assets");
            JSONObject a = pickApk(as, abis);
            if (a == null) continue;
            int n = 0;
            for (int j = 0; j < as.length(); j++) if (as.getJSONObject(j).optString("name").toLowerCase(Locale.ROOT).endsWith(".apk")) n += as.getJSONObject(j).optInt("download_count");
            String url = a.optString("browser_download_url"), dig = str(a, "digest"), tag = r.optString("tag_name");
            l.add(new JSONObject().put("tag", tag).put("ver", version(tag)).put("name", str(r, "name")).put("date", str(r, "published_at"))
                    .put("body", cut(str(r, "body"), 6000)).put("page", str(r, "html_url")).put("pre", r.optBoolean("prerelease") || isPre(tag))
                    .put("dl", n).put("file", a.optString("name")).put("url", url).put("size", a.optLong("size"))
                    .put("sha", dig.startsWith("sha256:") ? dig.substring(7).toLowerCase(Locale.ROOT) : ""));
        }
        // podle data, ne podle čísla: číslování se mohlo změnit
        l.sort((p, q) -> q.optString("date").compareTo(p.optString("date")));
        JSONArray out = new JSONArray();
        for (JSONObject o : l) out.put(o);
        return out;
    }

    /** Nejnovější stabilní vydání; zkušební jen na přání, nebo když jiné není. */
    static JSONObject latest(JSONArray rel, boolean beta) {
        if (rel == null) return null;
        for (int i = 0; i < rel.length(); i++) if (beta || !rel.optJSONObject(i).optBoolean("pre")) return rel.optJSONObject(i);
        return rel.optJSONObject(0);
    }

    /** Náhradní cesta bez limitu API: seznam vydání z releases.atom. */
    static List<JSONObject> atom(String xml) throws JSONException {
        List<JSONObject> out = new ArrayList<>();
        Matcher e = Pattern.compile("<entry>(.*?)</entry>", Pattern.DOTALL).matcher(xml);
        while (e.find()) {
            String s = e.group(1);
            Matcher t = Pattern.compile("/releases/tag/([^\"<]+)\"").matcher(s);
            if (!t.find()) continue;
            String tag;
            try { tag = java.net.URLDecoder.decode(t.group(1).replace("+", "%2B"), "UTF-8"); } catch (Exception x) { tag = t.group(1); }
            String body = unescape(unescape(one(s, "<content[^>]*>(.*?)</content>")).replaceAll("(?i)<li[^>]*>", "\n- ").replaceAll("(?i)</(p|h\\d|ul)>|<br ?/?>", "\n").replaceAll("<[^>]+>", ""));
            out.add(new JSONObject().put("tag_name", tag).put("name", unescape(one(s, "<title[^>]*>(.*?)</title>"))).put("published_at", one(s, "<updated>(.*?)</updated>"))
                    .put("body", body.trim()).put("html_url", "https://github.com/" + one(s, "https://github\\.com/([^\"<]+/releases/tag/[^\"<]+)\"")).put("prerelease", isPre(tag)));
        }
        return out;
    }

    /** Soubory vydání ze stránky releases/expanded_assets/TAG. */
    static JSONArray webAssets(String html, String web) throws JSONException {
        JSONArray out = new JSONArray();
        Map<String, Boolean> seen = new HashMap<>();
        Matcher m = Pattern.compile("href=\"(/[^\"]+/releases/download/[^\"]+)\"").matcher(html);
        while (m.find()) {
            String p = unescape(m.group(1));
            if (seen.put(p, true) != null) continue;
            out.put(new JSONObject().put("name", p.substring(p.lastIndexOf('/') + 1)).put("browser_download_url", web + p));
        }
        return out;
    }

    private static String one(String s, String re) { Matcher m = Pattern.compile(re, Pattern.DOTALL).matcher(s); return m.find() ? m.group(1).trim() : ""; }

    static String unescape(String s) {
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ").replace("&amp;", "&");
    }

    static String str(JSONObject o, String k) { return o == null || o.isNull(k) ? "" : o.optString(k); }
    static String cut(String s, int n) { return s.length() <= n ? s : s.substring(0, n) + "…"; }

    /** Katalog webu krovak1.github.io (data/apps.js): repozitář → popis aplikace. */
    static Map<String, JSONObject> site(String js) throws JSONException {
        Map<String, JSONObject> out = new LinkedHashMap<>();
        int i = js.indexOf("window.APPS");
        if (i < 0) return out;
        JSONArray apps = new JSONArray(js.substring(js.indexOf('[', i), js.lastIndexOf(']') + 1));
        for (int k = 0; k < apps.length(); k++) {
            JSONObject a = apps.getJSONObject(k);
            JSONArray repos = a.optJSONArray("repos");
            if (repos == null || !a.optJSONArray("platforms").toString().contains("\"android\"")) continue;
            String pick = "";
            int top = -1;
            for (int j = 0; j < repos.length(); j++) {
                String n = repos.getJSONObject(j).optString("repo"), lab = repos.getJSONObject(j).optString("label").toLowerCase(Locale.ROOT);
                int s = lab.startsWith("android") || n.endsWith("-android") ? 2 : lab.contains("android") ? 1 : 0;
                if (s > top) { top = s; pick = n; }
            }
            if (!pick.isEmpty()) out.put(pick, a);
        }
        return out;
    }

    /** Zadaný GitHub: jméno, @jméno, jméno/repozitář nebo odkaz. Vrátí {účet, repozitář nebo ""}, jinak null. */
    static String[] source(String s) {
        String t = s == null ? "" : s.trim().replaceFirst("(?i)^(https?://)?(www\\.)?github\\.com/", "").replaceFirst("^@", "").replaceFirst("[?#].*$", "").replaceFirst("/+$", "");
        String[] p = t.split("/");
        if (!p[0].matches("(?i)[a-z0-9](?:[a-z0-9]|-(?=[a-z0-9])){0,38}")) return null;
        if (p.length == 1) return new String[]{p[0], ""};
        String r = p[1].replaceFirst("\\.git$", "");
        return r.matches("[A-Za-z0-9._-]{1,100}") && !r.matches("\\.+") ? new String[]{p[0], r} : null;
    }

    /** Klíč aplikace v obchodě. Aplikace krovak1 mají jen jméno repozitáře, cizí i účet, aby se nepletly. */
    static String key(String owner, String repo) { return owner.equalsIgnoreCase(OWNER) ? repo : owner + "/" + repo; }
    static String ownerOf(String key) { int i = key.indexOf('/'); return i < 0 ? OWNER : key.substring(0, i); }
    static String repoOf(String key) { return key.substring(key.indexOf('/') + 1); }

    /** Repozitáře ze stránky účtu, když je limit API vyčerpaný. */
    static List<String> webRepos(String html, String owner) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("(?i)href=\"/" + Pattern.quote(owner) + "/([A-Za-z0-9._-]+)\"[^>]*itemprop=\"name codeRepository\"").matcher(html);
        while (m.find()) if (!out.contains(m.group(1))) out.add(m.group(1));
        return out;
    }

    /** Popis úplně nové aplikace z jejího README: název, první odstavec, body a obrázky. */
    static JSONObject readme(String md, String rawBase) throws JSONException {
        JSONObject o = new JSONObject();
        JSONArray shots = new JSONArray(), feats = new JSONArray();
        String name = "", tag = "";
        boolean code = false;
        for (String line : md.split("\r?\n")) {
            String s = line.trim();
            if (s.startsWith("```")) { code = !code; continue; }
            if (code || s.isEmpty()) continue;
            Matcher im = Pattern.compile("!\\[([^\\]]*)\\]\\(([^)\\s]+)[^)]*\\)|<img[^>]+src=\"([^\"]+)\"").matcher(s);
            boolean img = false;
            while (im.find()) {
                img = true;
                String u = im.group(2) != null ? im.group(2) : im.group(3);
                if (u.matches("(?i).*(shields\\.io|badge|get-it-on|weblate|opencollective|\\.svg).*") || u.startsWith("data:")) continue;
                if (!u.startsWith("http")) u = rawBase + u.replaceFirst("^\\.?/", "");
                if (u.startsWith("https://github.com/")) u = u.replaceFirst("/blob/", "/raw/");
                if (u.startsWith("https://") && shots.length() < 8) shots.put(new JSONObject().put("src", u).put("caption", im.group(1) == null ? "" : im.group(1)));
            }
            if (img) continue;
            if (s.startsWith("# ") && name.isEmpty()) name = plain(s.substring(2));
            else if (s.matches("[-*] .+")) { if (feats.length() < 8) feats.put(cut(plain(s.substring(2)), 200)); }
            else if (tag.isEmpty() && !s.matches("[#|<>\\[].*")) tag = cut(plain(s), 260);
        }
        name = name.split(" [–—|:-] |[–—:(]")[0].trim();
        return o.put("name", name.length() > 40 ? "" : name).put("tagline", tag).put("shots", shots).put("features", feats);
    }

    static String plain(String s) {
        return s.replaceAll("\\[([^\\]]*)\\]\\([^)]*\\)", "$1").replaceAll("[*_`]{1,3}|<[^>]+>", "").trim();
    }

    /** Hodnocení z GitHubu: otevřená issue se značkou appforge:id:hvězdičky. Platí poslední od každého autora. */
    static Map<String, JSONObject> ratings(JSONArray issues) throws JSONException {
        Map<String, Map<String, JSONObject>> by = new HashMap<>();
        for (int i = 0; i < issues.length(); i++) {
            JSONObject q = issues.getJSONObject(i);
            if (q.has("pull_request") || !"open".equals(q.optString("state", "open"))) continue;
            String body = str(q, "body");
            Matcher m = MARK.matcher(body);
            if (!m.find()) continue;
            JSONObject u = q.optJSONObject("user");
            String who = u == null ? "?" : u.optString("login"), date = str(q, "created_at");
            Map<String, JSONObject> a = by.computeIfAbsent(m.group(1), k -> new LinkedHashMap<>());
            if (a.containsKey(who) && a.get(who).optString("date").compareTo(date) >= 0) continue;
            String text = body.replaceAll("(?m)^.*appforge:.*$", "").replaceAll("(?s)<!--.*?-->", "").trim();
            a.put(who, new JSONObject().put("who", who).put("stars", Integer.parseInt(m.group(2))).put("text", cut(text, 1500)).put("date", date).put("url", str(q, "html_url")));
        }
        Map<String, JSONObject> out = new HashMap<>();
        for (Map.Entry<String, Map<String, JSONObject>> e : by.entrySet()) {
            int[] h = new int[5];
            int sum = 0;
            List<JSONObject> l = new ArrayList<>(e.getValue().values());
            l.sort((p, q) -> q.optString("date").compareTo(p.optString("date")));
            JSONArray rev = new JSONArray(), hist = new JSONArray();
            for (JSONObject r : l) { h[r.optInt("stars") - 1]++; sum += r.optInt("stars"); if (rev.length() < 30) rev.put(r); }
            for (int x : h) hist.put(x);
            out.put(e.getKey(), new JSONObject().put("avg", Math.round(sum * 10.0 / l.size()) / 10.0).put("count", l.size()).put("hist", hist).put("reviews", rev));
        }
        return out;
    }

    static final long MIN = 60_000L, HOUR = 60 * MIN, DAY = 24 * HOUR;

    /** Má se repozitář znovu ptát na vydání? Šetří limit 60 dotazů za hodinu bez přihlášení. */
    static boolean due(JSONObject old, String pushed, long pushedMs, long now, boolean force) {
        if (old == null) return true;
        long age = now - old.optLong("at");
        if (!pushed.isEmpty() && !pushed.equals(old.optString("pushed"))) return true;
        boolean apk = old.optJSONArray("rel") != null && old.optJSONArray("rel").length() > 0;
        if (force && apk) return age > 2 * MIN;
        if (now - pushedMs < 2 * DAY) return age > 10 * MIN;        // APK se k vydání často přidá až po sestavení
        return age > (apk ? DAY : 7 * DAY);
    }

    static final int NONE = 0, OK = 1, UPDATE = 2, NEWER = 3;

    /** Stav aplikace v telefonu. known = značka vydání, kterou obchod nainstaloval (nebo poznal podle otisku). */
    static int status(String installed, String known, String tag) {
        if (installed == null) return NONE;
        if (known != null && !known.isEmpty()) {
            if (known.equals(tag)) return OK;
            return compare(known, tag) <= 0 ? UPDATE : NEWER;
        }
        if (!hasNumber(installed) || !hasNumber(tag)) return OK;
        int c = compare(installed, tag);
        return c < 0 ? UPDATE : c > 0 ? NEWER : OK;
    }

    static String key(String s) {
        return java.text.Normalizer.normalize(s == null ? "" : s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
