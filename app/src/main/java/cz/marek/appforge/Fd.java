package cz.marek.appforge;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.Iterator;
import java.util.Locale;

/** Čtení seznamu F-Droidu (index-v2) bez Androidu, zkouší se na počítači (CoreTest). */
final class Fd {
    private Fd() {}

    /** Text v češtině, jinak anglicky, jinak cokoli. */
    static Object loc(JSONObject m) {
        if (m == null || m.length() == 0) return null;
        for (String k : new String[]{"cs", "cs-CZ", "en-US", "en", "en-GB"}) if (m.has(k)) return m.opt(k);
        return m.opt(m.keys().next());
    }

    static String text(JSONObject m) { Object o = loc(m); return o instanceof String ? ((String) o).trim() : ""; }
    private static String file(JSONObject m) { Object o = loc(m); return o instanceof JSONObject ? ((JSONObject) o).optString("name") : ""; }

    private static boolean fits(JSONObject man, String[] abis, int sdk) {
        JSONArray nc = man.optJSONArray("nativecode");
        if (nc != null && nc.length() > 0) {
            boolean ok = false;
            for (int i = 0; i < nc.length(); i++) ok |= Arrays.asList(abis).contains(nc.optString(i));
            if (!ok) return false;
        }
        JSONObject u = man.optJSONObject("usesSdk");
        int min = u == null ? 1 : u.optInt("minSdkVersion", 1), target = u == null ? 1 : u.optInt("targetSdkVersion", min);
        if (min > sdk || man.optInt("maxSdkVersion", Integer.MAX_VALUE) < sdk) return false;
        return sdk < 34 || target >= (sdk > 34 ? 24 : 23);      // starší aplikace Android 14 a novější odmítne nainstalovat
    }

    /** Aplikace ze seznamu zkrácená na to, co obchod ukazuje. Null, když pro tenhle telefon není. */
    static JSONObject row(String pkg, JSONObject p, String[] abis, int sdk) throws JSONException {
        JSONObject m = p.optJSONObject("metadata"), vs = p.optJSONObject("versions");
        if (m == null || vs == null) return null;
        JSONObject alts = new JSONObject(), best = null, any = null;
        for (int beta = 0; beta < 2 && best == null; beta++) for (Iterator<String> it = vs.keys(); it.hasNext(); ) {
            JSONObject v = vs.getJSONObject(it.next()), man = v.optJSONObject("manifest"), f = v.optJSONObject("file");
            if (man == null || f == null || !f.optString("name").toLowerCase(Locale.ROOT).endsWith(".apk") || f.optString("sha256").isEmpty() || !fits(man, abis, sdk)) continue;
            JSONArray ch = v.optJSONArray("releaseChannels");
            if (beta == 0 && ch != null && ch.length() > 0) continue;
            JSONObject sg = man.optJSONObject("signer");
            JSONArray ss = sg == null ? null : sg.optJSONArray("sha256");
            String s = ss == null ? "" : ss.optString(0).toLowerCase(Locale.ROOT);
            JSONObject x = new JSONObject().put("ver", man.optString("versionName")).put("vc", man.optLong("versionCode")).put("file", f.optString("name")).put("size", f.optLong("size"))
                    .put("sha", f.optString("sha256").toLowerCase(Locale.ROOT)).put("signer", s).put("news", Core.cut(text(v.optJSONObject("whatsNew")), 3000)).put("added", v.optLong("added"));
            JSONObject af = v.optJSONObject("antiFeatures");
            JSONArray an = new JSONArray();
            if (af != null) for (Iterator<String> k = af.keys(); k.hasNext(); ) an.put(k.next());
            x.put("anti", an);
            JSONObject o = alts.optJSONObject(s);
            if (o == null || o.optLong("vc") < x.optLong("vc")) alts.put(s, x);
            if (any == null || any.optLong("vc") < x.optLong("vc")) any = x;
            best = any;
        }
        if (best == null) return null;
        JSONObject pref = alts.optJSONObject(m.optString("preferredSigner").toLowerCase(Locale.ROOT));
        if (pref != null) best = pref;
        JSONArray shots = new JSONArray(), cats = m.optJSONArray("categories");
        Object ph = loc(m.optJSONObject("screenshots") == null ? null : m.optJSONObject("screenshots").optJSONObject("phone"));
        if (ph instanceof JSONArray) for (int i = 0; i < Math.min(8, ((JSONArray) ph).length()); i++) shots.put(((JSONArray) ph).getJSONObject(i).optString("name"));
        String name = text(m.optJSONObject("name"));
        return new JSONObject().put("pkg", pkg).put("name", name.isEmpty() ? pkg : name).put("summary", text(m.optJSONObject("summary"))).put("desc", Core.cut(text(m.optJSONObject("description")), 8000))
                .put("icon", file(m.optJSONObject("icon"))).put("shots", shots).put("cats", cats == null ? new JSONArray() : cats).put("added", m.optLong("added")).put("updated", m.optLong("lastUpdated"))
                .put("license", m.optString("license")).put("author", m.optString("authorName")).put("src", m.optString("sourceCode")).put("best", best).put("alts", alts);
    }

    static String norm(String s) { return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT); }
}
