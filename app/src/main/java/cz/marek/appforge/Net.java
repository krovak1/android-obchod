package cz.marek.appforge;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Čtení z GitHubu bez přihlášení. */
final class Net {
    static String api = "https://api.github.com", web = "https://github.com", raw = "https://raw.githubusercontent.com", site = "https://krovak1.github.io/";
    /** Do kdy GitHub API odmítá další dotazy (ms); do té doby se čtou webové stránky vydání. */
    static volatile long limitedUntil;

    private Net() {}

    static class Status extends IOException {
        final int code;
        Status(int code, String url) { super("HTTP " + code + " " + url); this.code = code; }
    }

    static HttpURLConnection open(String url, String method) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(25000);
        c.setRequestMethod(method);
        c.setRequestProperty("User-Agent", "AppForge/" + BuildConfig.VERSION_NAME + " (Android)");
        return c;
    }

    static String text(String url) throws IOException {
        HttpURLConnection c = open(url, "GET");
        boolean isApi = url.startsWith(api + "/");
        if (isApi) {
            c.setRequestProperty("Accept", "application/vnd.github+json");
            c.setUseCaches(false);
        }
        try {
            int code = c.getResponseCode();
            if (isApi) {
                String left = c.getHeaderField("X-RateLimit-Remaining"), reset = c.getHeaderField("X-RateLimit-Reset");
                if (code == 403 || code == 429 || "0".equals(left)) {
                    long t = 0;
                    try { t = Long.parseLong(reset) * 1000; } catch (NumberFormatException ignored) { }
                    long now = System.currentTimeMillis();
                    limitedUntil = Math.max(now + 60_000, Math.min(t, now + Core.HOUR));
                }
            }
            if (code != 200) throw new Status(code, url);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] b = new byte[16384];
                for (int n; (n = in.read(b)) > 0; ) {
                    o.write(b, 0, n);
                    if (o.size() > 12_000_000) throw new IOException("Příliš dlouhá odpověď " + url);
                }
                return new String(o.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally { c.disconnect(); }
    }

    static boolean limited() { return System.currentTimeMillis() < limitedUntil; }

    static boolean exists(String url) {
        try {
            HttpURLConnection c = open(url, "HEAD");
            try { return c.getResponseCode() == 200; } finally { c.disconnect(); }
        } catch (IOException e) { return false; }
    }
}
