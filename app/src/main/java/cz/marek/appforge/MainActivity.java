package cz.marek.appforge;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/** Obrazovka obchodu. Vzhled je v assets/ui, stránka nikdy neopustí aplikaci. */
public class MainActivity extends Activity {
    private static final String HOME = "https://appforge.local/";
    static volatile boolean visible;
    static volatile Runnable onJobs;
    private WebView w;
    private boolean ready;
    private String go = "";
    private boolean pending;
    private Runnable mine;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (BuildConfig.DEBUG && getIntent().hasExtra("base")) {       // zkouška v emulátoru proti náhradnímu GitHubu
            String s = getIntent().getStringExtra("base");
            Net.api = s + "/api"; Net.web = s + "/web"; Net.raw = s + "/raw"; Net.site = s + "/site/";
            FDroid.REPOS[0].url = s + "/fd";
        }
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        if (Build.VERSION.SDK_INT >= 29) getWindow().setNavigationBarContrastEnforced(false);
        if (BuildConfig.DEBUG) WebView.setWebContentsDebuggingEnabled(true);
        web();
        take(getIntent());
        mine = () -> runOnUiThread(this::push);
        Store.listener = mine;
        onJobs = () -> runOnUiThread(() -> js("onJobs(" + JSONObject.quote(Jobs.view().toString()) + ")"));
        Store.refreshAsync(false);
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private void web() {
        ready = false;
        pending = false;
        w = new WebView(this);
        w.setBackgroundColor(0xFF0D1014);
        w.setOverScrollMode(View.OVER_SCROLL_NEVER);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setTextZoom(100);
        if (BuildConfig.DEBUG) s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        w.addJavascriptInterface(new Bridge(), "Android");
        w.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                String u = r.getUrl().toString();
                return u.startsWith(HOME) ? local(r.getUrl().getPath()) : null;
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { url(r.getUrl().toString()); return true; }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                v.destroy();
                web();
                return true;
            }
        });
        setContentView(w, new FrameLayout.LayoutParams(-1, -1));
        w.setOnApplyWindowInsetsListener((v, i) -> {
            int t, bt, l, r;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets x = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()), k = i.getInsets(WindowInsets.Type.ime());
                t = x.top; bt = x.bottom; l = x.left; r = x.right;
                ((FrameLayout.LayoutParams) v.getLayoutParams()).bottomMargin = k.bottom;
                v.requestLayout();
                if (k.bottom > 0) bt = 0;
            } else { t = i.getSystemWindowInsetTop(); bt = i.getSystemWindowInsetBottom(); l = i.getSystemWindowInsetLeft(); r = i.getSystemWindowInsetRight(); 
                int k = bt > i.getStableInsetBottom() ? bt : 0;       // klávesnice; celoobrazovkové okno Android 10 sám nezmenší
                ((FrameLayout.LayoutParams) v.getLayoutParams()).bottomMargin = k;
                v.requestLayout();
                if (k > 0) bt = 0;
            }
            float d = getResources().getDisplayMetrics().density;
            insets = String.format(Locale.US, "insets(%.1f,%.1f,%.1f,%.1f)", t / d, r / d, bt / d, l / d);
            js(insets);
            return i;
        });
        w.loadUrl(HOME + "index.html");
    }

    private String insets = "";

    /** Soubory obrazovky z aplikace a ikony nainstalovaných aplikací. */
    private WebResourceResponse local(String p) {
        try {
            if (p.startsWith("/icon/")) {
                Drawable d = getPackageManager().getApplicationIcon(p.substring(6));
                Bitmap b = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888);
                d.setBounds(0, 0, 192, 192);
                d.draw(new Canvas(b));
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                b.compress(Bitmap.CompressFormat.PNG, 100, o);
                return new WebResourceResponse("image/png", null, new ByteArrayInputStream(o.toByteArray()));
            }
            String mime = p.endsWith(".html") ? "text/html" : p.endsWith(".js") ? "text/javascript" : p.endsWith(".css") ? "text/css" : p.endsWith(".svg") ? "image/svg+xml" : "application/octet-stream";
            InputStream in = getAssets().open("ui" + p);
            return new WebResourceResponse(mime, "utf-8", in);
        } catch (Exception e) { return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", new HashMap<>(), new ByteArrayInputStream(new byte[0])); }
    }

    private void js(String s) { if (ready && w != null) w.evaluateJavascript(s, null); }

    /** Změn chodí víc za sebou, obrazovka se překreslí nejvýš třikrát za sekundu. */
    private void push() {
        if (pending || !ready) return;
        pending = true;
        w.postDelayed(() -> { pending = false; js("refresh()"); }, 300);
    }

    private void take(Intent i) {
        String g = i.getStringExtra("go");
        if (g == null || !g.matches("[A-Za-z0-9/._:-]{1,200}")) return;
        go = g;
        js("go(" + JSONObject.quote(g) + ")");
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); take(i); }
    @Override protected void onResume() { super.onResume(); visible = true; new Thread(() -> { Jobs.recheck(); Store.changed(); }).start(); }
    @Override protected void onPause() { visible = false; super.onPause(); }

    @Override protected void onDestroy() {
        if (Store.listener == mine) { Store.listener = null; onJobs = null; }      // nová obrazovka už mohla nastavit svoje
        if (w != null) { w.destroy(); w = null; }
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        w.evaluateJavascript("back()", v -> { if (!"true".equals(v)) moveTaskToBack(true); });
    }

    private void url(String u) {
        if (!u.startsWith("https://")) return;
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception e) { Log.w(Store.TAG, "odkaz", e); }
    }

    private class Bridge {
        @JavascriptInterface public String state() { return Store.state(); }

        @JavascriptInterface public void ready() {
            runOnUiThread(() -> {
                ready = true;
                js(insets);
                if (!go.isEmpty()) js("go(" + JSONObject.quote(go) + ")");
                go = "";
            });
        }

        @JavascriptInterface public void refresh() { Store.refreshAsync(true); }

        /** Vrátí "perm", když nejdřív chybí svolení k instalacím. */
        @JavascriptInterface public String install(String ids) {
            if (!getPackageManager().canRequestPackageInstalls()) return "perm";
            try {
                JSONArray a = new JSONArray(ids);
                List<String> l = new ArrayList<>();
                for (int i = 0; i < a.length(); i++) l.add(a.getString(i));
                runOnUiThread(() -> {
                    askNotify();
                    Jobs.start(getApplicationContext(), l);
                });
            } catch (JSONException e) { return "error"; }
            return "";
        }

        @JavascriptInterface public void permission() {
            runOnUiThread(() -> startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))));
        }

        @JavascriptInterface public void cancel(String id) { Jobs.cancel(getApplicationContext(), id); }

        @JavascriptInterface public void open(String p) {
            Intent i = getPackageManager().getLaunchIntentForPackage(p);
            if (i != null) runOnUiThread(() -> startActivity(i));
        }

        @JavascriptInterface public void uninstall(String p) { runOnUiThread(() -> startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + p)))); }

        @JavascriptInterface public void set(String k, String v) {
            if (!k.matches("theme|auto|beta|hours|notifyUpdates|notifyNew|main|fd_fdroid|fd_izzy")) return;
            Store.set(k, v);
            if (k.equals("hours")) CheckJob.plan(getApplicationContext(), true);
            if (v.equals("1") && !k.equals("beta")) runOnUiThread(MainActivity.this::askNotify);
            Store.changed();
            if (k.startsWith("fd_")) FDroid.toggled();
            if (k.equals("main") && v.equals("1")) Store.again();
        }

        /** Stránka seznamu F-Droidu. */
        @JavascriptInterface public String fdList(String w) {
            try { return FDroid.list(new JSONObject(w), Store.pkgs(Store.apps())).toString(); } catch (JSONException e) { return "[]"; }
        }
        @JavascriptInterface public String fdApp(String id) { return String.valueOf(FDroid.app(id)); }
        @JavascriptInterface public String fdCats(String repo) { return FDroid.cats(repo).toString(); }

        /** Přidá GitHub účet nebo repozitář. Vrátí text chyby, nebo nic. */
        @JavascriptInterface public String addSource(String s) { return Store.addSource(s); }
        @JavascriptInterface public void removeSource(String key) { Store.removeSource(key); }

        @JavascriptInterface public void rate(String id, int stars, String text) { Store.rate(id, stars, text); }
        @JavascriptInterface public void url(String u) { runOnUiThread(() -> MainActivity.this.url(u)); }

        @JavascriptInterface public void share(String t) {
            runOnUiThread(() -> startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), "Sdílet aplikaci")));
        }

        @JavascriptInterface public void tick() { runOnUiThread(() -> { if (w != null) w.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); }); }

        @SuppressWarnings("deprecation")
        @JavascriptInterface public void bars(boolean dark, String bg) {
            runOnUiThread(() -> {
                View d = getWindow().getDecorView();
                int light = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                d.setSystemUiVisibility(dark ? d.getSystemUiVisibility() & ~light : d.getSystemUiVisibility() | light);
                try { int c = Color.parseColor(bg); d.setBackgroundColor(c); w.setBackgroundColor(c); } catch (Exception ignored) { }
            });
        }
    }

    private void askNotify() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED && !asked) {
            asked = true;
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    private boolean asked;
}
