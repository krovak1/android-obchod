package cz.marek.appforge;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.List;
import java.util.Map;

public class CoreTest {
    private static final String[] ARM = {"arm64-v8a", "armeabi-v7a"};

    @Test public void versions() throws Exception {
        assertEquals(0, Core.compare("v4.0", "4.0.0"));
        assertTrue(Core.compare("1.10.0", "1.9.9") > 0);
        assertTrue(Core.compare("4.0-rc1", "4.0") < 0);
        assertTrue(Core.compare("3.0.0-dev.3", "3.0.0-rtm.1") < 0);
        assertTrue(Core.compare("3.0.0-dev.2", "3.0.0-dev.3") < 0);
        assertTrue(Core.compare("1.2.2", "v1.2.1") > 0);
        assertFalse(Core.isPre("v1.0.3"));
        assertTrue(Core.isPre("v4.0-rc1"));
        assertEquals("1.2.2", Core.version("1.2.2"));
        assertEquals("4.0", Core.version("v4.0"));
    }

    private static JSONObject asset(String n) throws Exception { return new JSONObject().put("name", n).put("size", 10).put("download_count", 2).put("browser_download_url", "https://github.com/krovak1/x/releases/download/v1/" + n); }

    @Test public void apkByProcessor() throws Exception {
        JSONArray k = new JSONArray().put(asset("Kinosal-2.6.3-armeabi-v7a.apk")).put(asset("Kinosal-2.6.3.apk")).put(asset("Kinosal-2.6.3-arm64-v8a.apk")).put(asset("k.rpm"));
        assertEquals("Kinosal-2.6.3-arm64-v8a.apk", Core.pickApk(k, ARM).getString("name"));
        assertEquals("Kinosal-2.6.3-armeabi-v7a.apk", Core.pickApk(k, new String[]{"armeabi-v7a"}).getString("name"));
        assertEquals("Kinosal-2.6.3.apk", Core.pickApk(k, new String[]{"x86_64"}).getString("name"));
        assertEquals("T-4.0.apk", Core.pickApk(new JSONArray().put(asset("T-TEST-nahled.apk")).put(asset("T-4.0.apk")), ARM).getString("name"));
        assertNull(Core.pickApk(new JSONArray().put(asset("a.exe")), ARM));
        assertNull(Core.pickApk(null, ARM));
    }

    private static JSONObject rel(String tag, String date, boolean pre, String... files) throws Exception {
        JSONArray a = new JSONArray();
        for (String f : files) a.put(asset(f));
        return new JSONObject().put("tag_name", tag).put("name", JSONObject.NULL).put("body", JSONObject.NULL).put("draft", false).put("prerelease", pre).put("published_at", date).put("html_url", "h").put("assets", a);
    }

    @Test public void newestWithApk() throws Exception {
        JSONArray r = Core.releases(new JSONArray().put(rel("v1.9", "2026-12-03", false, "x.exe")).put(rel("v2.0-beta", "2026-12-02", true, "b.apk")).put(rel("v1.8", "2026-12-01", false, "x.exe", "x.apk", "x-arm64.apk")).put(rel("v1.0", "2026-11-01", false, "x.apk")), ARM);
        assertEquals(3, r.length());
        assertEquals("v1.8", Core.latest(r, false).getString("tag"));
        assertEquals(4, Core.latest(r, false).getInt("dl"));
        assertEquals("v2.0-beta", Core.latest(r, true).getString("tag"));
        assertEquals("", r.getJSONObject(0).getString("body"));
        assertEquals("v0.1", Core.latest(Core.releases(new JSONArray().put(rel("v0.1", "2026", true, "x.apk")), ARM), false).getString("tag"));
        assertNull(Core.latest(new JSONArray(), false));
    }

    @Test public void webFallback() throws Exception {
        String atom = "<feed><entry><id>t</id><updated>2026-12-26T09:50:05Z</updated><link rel=\"alternate\" type=\"text/html\" href=\"https://github.com/krovak1/a/releases/tag/v1.6.1\"/><title>A 1.6.1</title><content type=\"html\">&lt;p&gt;Text &amp;amp; víc&lt;/p&gt;&lt;ul&gt;&lt;li&gt;bod&lt;/li&gt;&lt;/ul&gt;</content></entry></feed>";
        List<JSONObject> l = Core.atom(atom);
        assertEquals(1, l.size());
        assertEquals("v1.6.1", l.get(0).getString("tag_name"));
        assertEquals("https://github.com/krovak1/a/releases/tag/v1.6.1", l.get(0).getString("html_url"));
        assertTrue(l.get(0).getString("body").contains("Text & víc") && l.get(0).getString("body").contains("- bod"));
        JSONArray a = Core.webAssets("<a href=\"/krovak1/a/releases/download/v1.6.1/A-1.6.1.apk\" rel><a href=\"/krovak1/a/archive/v1.zip\">", "https://github.com");
        assertEquals(1, a.length());
        assertEquals("https://github.com/krovak1/a/releases/download/v1.6.1/A-1.6.1.apk", a.getJSONObject(0).getString("browser_download_url"));
    }

    @Test public void catalog() throws Exception {
        Map<String, JSONObject> m = Core.site("window.SITE = {\"a\": [1]};\nwindow.APPS = [{\"id\":\"af\",\"platforms\":[\"linux\",\"android\"],\"repos\":[{\"repo\":\"af\",\"label\":\"Linux a Windows\"},{\"repo\":\"af-android\",\"label\":\"Android\"}]},{\"id\":\"pc\",\"platforms\":[\"linux\"],\"repos\":[{\"repo\":\"pc\",\"label\":\"Linux\"}]},{\"id\":\"hra\",\"platforms\":[\"android\"],\"repos\":[{\"repo\":\"hra\",\"label\":\"Windows, Linux a Android\"}]}];\n");
        assertEquals("[af-android, hra]", m.keySet().toString());
    }

    @Test public void readmeOfNewApp() throws Exception {
        JSONObject o = Core.readme("# Moje hra – pro Android\n\n![odznak](https://img.shields.io/x)\nPrvní **odstavec** s [odkazem](http://x).\n\n![Menu](docs/menu.png)\n<img src=\"./docs/hra.jpg\" width=\"200\">\n- Bod jedna\n```\n- kód\n```\n", "https://raw/x/HEAD/");
        assertEquals("Moje hra", o.getString("name"));
        assertEquals("První odstavec s odkazem.", o.getString("tagline"));
        assertEquals("https://raw/x/HEAD/docs/menu.png", o.getJSONArray("shots").getJSONObject(0).getString("src"));
        assertEquals("https://raw/x/HEAD/docs/hra.jpg", o.getJSONArray("shots").getJSONObject(1).getString("src"));
        assertEquals("[\"Bod jedna\"]", o.getJSONArray("features").toString());
    }

    private static JSONObject issue(String who, String date, String body) throws Exception { return new JSONObject().put("user", new JSONObject().put("login", who)).put("created_at", date).put("html_url", "u").put("body", body == null ? JSONObject.NULL : body); }

    @Test public void ratings() throws Exception {
        JSONArray a = new JSONArray().put(issue("a", "2026-01-01", "staré\nappforge:af:1")).put(issue("a", "2026-02-01", "Dobré\n\n<!-- nechte -->\nappforge:af:5"))
                .put(issue("b", "2026-02-02", "appforge:af:4")).put(issue("c", "2026-02-02", "jen dotaz")).put(issue("d", "2026-02-02", null))
                .put(issue("e", "2026", "appforge:af:1").put("pull_request", new JSONObject())).put(issue("f", "2026", "appforge:af:9"));
        JSONObject r = Core.ratings(a).get("af");
        assertEquals(2, r.getInt("count"));
        assertEquals(4.5, r.getDouble("avg"), 0.001);
        assertEquals("[0,0,0,1,1]", r.getJSONArray("hist").toString());
        assertEquals("Dobré", r.getJSONArray("reviews").getJSONObject(1).getString("text"));
    }

    @Test public void installedState() throws Exception {
        assertEquals(Core.NONE, Core.status(null, "", "v1.0"));
        assertEquals(Core.UPDATE, Core.status("1.0", "", "v1.0.3"));
        assertEquals(Core.OK, Core.status("1.0", "v1.0.3", "v1.0.3"));      // Alchymie hlásí uvnitř jen 1.0
        assertEquals(Core.UPDATE, Core.status("1.0", "v1.0.3", "v1.0.4"));
        assertEquals(Core.OK, Core.status("4.0.0", "", "v4.0"));
        assertEquals(Core.NEWER, Core.status("4.1", "", "v4.0"));
        assertEquals(Core.OK, Core.status("vývoj", "", "v4.0"));
    }

    @Test public void askingGithub() throws Exception {
        long now = 100 * Core.DAY;
        JSONObject apk = new JSONObject().put("pushed", "p").put("at", now - Core.HOUR).put("rel", new JSONArray().put(1)), no = new JSONObject().put("pushed", "p").put("at", now - 2 * Core.DAY).put("rel", new JSONArray());
        assertTrue(Core.due(null, "p", 0, now, false));
        assertFalse(Core.due(apk, "p", 0, now, false));
        assertTrue(Core.due(apk, "p", 0, now, true));
        assertTrue(Core.due(apk, "novější", 0, now, false));
        assertTrue(Core.due(apk, "p", now - Core.HOUR, now, false));
        assertFalse(Core.due(no, "p", 0, now, true));
        assertFalse(Core.due(apk, "", 0, now, false));
    }

    private static String src(String s) { String[] p = Core.source(s); return p == null ? null : p[0] + "|" + p[1]; }

    @Test public void sources() throws Exception {
        assertEquals("termux|", src("termux"));
        assertEquals("termux|", src(" https://github.com/termux/ "));
        assertEquals("a-b|", src("@a-b"));
        assertEquals("termux|termux-app", src("github.com/termux/termux-app/releases?x=1#y"));
        assertEquals("a|b.c", src("https://www.github.com/a/b.c.git"));
        for (String s : new String[]{"", null, "a b", "-a", "a--b", "https://gitlab.com/a", "a/..", "../x", "a/b c"}) assertNull(s, src(s));
        assertEquals("alchymie", Core.key("Krovak1", "alchymie"));
        assertEquals("jiny/hra", Core.key("jiny", "hra"));
        assertEquals("jiny", Core.ownerOf("jiny/hra"));
        assertEquals("krovak1", Core.ownerOf("alchymie"));
        assertEquals("hra", Core.repoOf("jiny/hra"));
        assertEquals("[hra, b]", Core.webRepos("<a href=\"/Jiny/hra\" itemprop=\"name codeRepository\" ><a href=\"/jiny/b\"\n itemprop=\"name codeRepository\"><a href=\"/jiny/c/stargazers\">", "jiny").toString());
        assertTrue(Core.ratings(new JSONArray().put(issue("a", "2026", "appforge:jiny/hra:3"))).containsKey("jiny/hra"));
    }

    private static JSONObject ver(String name, int code, int min, int target, String signer, String abi, boolean beta) throws Exception {
        JSONObject man = new JSONObject().put("versionName", name).put("versionCode", code).put("usesSdk", new JSONObject().put("minSdkVersion", min).put("targetSdkVersion", target)).put("signer", new JSONObject().put("sha256", new JSONArray().put(signer)));
        if (!abi.isEmpty()) man.put("nativecode", new JSONArray().put(abi));
        JSONObject v = new JSONObject().put("added", 5).put("file", new JSONObject().put("name", "/a_" + code + ".apk").put("sha256", "AB" + code).put("size", 7)).put("manifest", man);
        return beta ? v.put("releaseChannels", new JSONArray().put("Beta")) : v;
    }

    @Test public void fdroid() throws Exception {
        JSONObject p = new JSONObject().put("metadata", new JSONObject().put("name", new JSONObject().put("de", "D").put("en-US", "Name").put("cs", "Název")).put("summary", new JSONObject().put("en-US", "Text"))
                        .put("icon", new JSONObject().put("en-US", new JSONObject().put("name", "/icons/a.png"))).put("categories", new JSONArray().put("Games")).put("preferredSigner", "aa").put("lastUpdated", 9)
                        .put("screenshots", new JSONObject().put("phone", new JSONObject().put("en-US", new JSONArray().put(new JSONObject().put("name", "/a/1.png"))))))
                .put("versions", new JSONObject().put("1", ver("1.0", 1, 21, 34, "aa", "", false)).put("2", ver("1.1", 2, 21, 34, "AA", "arm64-v8a", false)).put("3", ver("1.1x", 3, 21, 34, "aa", "x86_64", false))
                        .put("4", ver("2.0", 4, 21, 34, "bb", "", false)).put("5", ver("3.0b", 5, 21, 34, "aa", "", true)).put("6", ver("4.0", 6, 99, 99, "aa", "", false)));
        JSONObject r = Fd.row("org.a", p, ARM, 34);
        assertEquals("Název", r.getString("name"));
        assertEquals("/icons/a.png", r.getString("icon"));
        assertEquals("[\"/a/1.png\"]", r.getJSONArray("shots").toString().replace("\\/", "/"));
        assertEquals("1.1", r.getJSONObject("best").getString("ver"));       // ne x86, beta, novější Android ani jiný podpis
        assertEquals("ab2", r.getJSONObject("best").getString("sha"));
        assertEquals("2.0", r.getJSONObject("alts").getJSONObject("bb").getString("ver"));
        assertNull(Fd.row("org.a", p, ARM, 20));
        assertNull(Fd.row("org.a", new JSONObject().put("metadata", new JSONObject()).put("versions", new JSONObject().put("1", ver("1", 1, 5, 19, "aa", "", false))), ARM, 34));
        assertTrue(Core.ratings(new JSONArray().put(issue("a", "2026", "appforge:fd:org.a:3"))).containsKey("fd:org.a"));
    }

    @Test public void names() throws Exception { assertEquals("casovaosa", Core.key("Časová osa")); }
}
