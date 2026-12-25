package nl.workoutlog.app;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Schil om de web-app. Alles behalve de rusttimer zit in de web-app, zodat wijzigingen daar vanzelf binnenkomen. */
public class MainActivity extends Activity {
    static final String HOME = "https://dylanmeegs.github.io/workout-log/";
    static final int PICK = 1, SAVE = 2, NOTIFY = 3;
    private static final String LINK = "https://script\\.google\\.com/macros/s/[\\w-]+/exec";

    private WebView web;
    private ValueCallback<Uri[]> picked;
    private String toSave;
    private volatile String link;
    private boolean asked;

    static boolean own(Uri u) {
        return u.toString().startsWith(HOME) && !u.toString().endsWith(".apk");
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        readLink(getIntent());
        TimerService.onChange = new Runnable() {
            @Override public void run() { js("window.timerGestopt&&timerGestopt()"); }
        };
        build();
    }

    private void build() {
        web = new WebView(this);
        web.setBackgroundColor(getColor(R.color.vlak));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setTextZoom(100);
        web.addJavascriptInterface(new Bridge(), "Android");
        web.setWebViewClient(new WebViewClient() {
            /* Alleen de eigen app opent hier, al het andere in de browser. */
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                if (own(r.getUrl())) return false;
                String scheme = r.getUrl().getScheme();
                if ("https".equals(scheme) || "http".equals(scheme)) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl())); }
                    catch (ActivityNotFoundException e) { Log.w("Workout", "geen browser", e); }
                }
                return true;
            }
            @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame()) v.loadDataWithBaseURL(null, "<meta name=viewport content='width=device-width'><meta name=color-scheme content='light dark'>"
                        + "<body style='font:18px sans-serif;padding:24px'><h1>Geen verbinding</h1><p>De eerste keer heeft de app internet nodig. Daarna werkt hij ook zonder.</p>"
                        + "<p><a href='" + HOME + "'>Opnieuw proberen</a></p>", "text/html", "utf-8", null);
            }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                v.destroy();
                build();
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> done, FileChooserParams p) {
                if (picked != null) picked.onReceiveValue(null);
                picked = done;
                try {
                    startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK);
                } catch (ActivityNotFoundException e) { picked = null; return false; }
                return true;
            }
        });
        setContentView(web);
        web.loadUrl(HOME);
    }

    private void js(final String code) {
        runOnUiThread(new Runnable() {
            @Override public void run() { web.evaluateJavascript(code, null); }
        });
    }

    private void readLink(Intent i) {
        Uri u = i == null ? null : i.getData();
        if (u == null || !"workoutlog".equals(u.getScheme())) return;
        String s = u.getQueryParameter("u");
        if (s != null && s.matches(LINK)) link = s;
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        readLink(i);
        if (link != null) js("window.koppelBinnen&&koppelBinnen()");
    }

    /* De web-app beslist wat terug doet. Op Home gaat de app naar de achtergrond en loopt de timer door. */
    @Override public void onBackPressed() {
        web.evaluateJavascript("!!(window.appTerug&&appTerug())", new ValueCallback<String>() {
            @Override public void onReceiveValue(String v) { if (!"true".equals(v)) moveTaskToBack(true); }
        });
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        Uri u = result == RESULT_OK && data != null ? data.getData() : null;
        if (request == PICK && picked != null) {
            picked.onReceiveValue(u == null ? null : new Uri[]{u});
            picked = null;
        } else if (request == SAVE) {
            if (u != null && toSave != null) try (OutputStream o = getContentResolver().openOutputStream(u)) {
                o.write(toSave.getBytes(StandardCharsets.UTF_8));
            } catch (Exception e) { Log.w("Workout", "bewaren lukt niet", e); }
            toSave = null;
        }
    }

    @Override protected void onDestroy() {
        TimerService.onChange = null;
        web.destroy();
        super.onDestroy();
    }

    /** Wat de web-app van Android kan gebruiken. */
    class Bridge {
        @JavascriptInterface public int version() { return 2; }

        @JavascriptInterface public void start(double end, boolean sound, boolean duck, String next) {
            askNotify();
            try { TimerService.start(MainActivity.this, (long) end, sound, duck, next); }
            catch (RuntimeException e) { TimerService.end = 0; Log.w(TimerService.TAG, "starten lukt niet", e); }
        }

        @JavascriptInterface public void stop() {
            try { TimerService.stop(MainActivity.this); }
            catch (RuntimeException e) { Log.w(TimerService.TAG, "stoppen lukt niet", e); }
        }

        /** Tijdstip waarop de lopende timer klaar is, of 0. */
        @JavascriptInterface public double end() { return TimerService.end; }

        @JavascriptInterface public boolean notifies() {
            return getSystemService(NotificationManager.class).areNotificationsEnabled();
        }

        @JavascriptInterface public void openSettings() {
            startActivity(new Intent("android.settings.APP_NOTIFICATION_SETTINGS")
                    .putExtra("android.provider.extra.APP_PACKAGE", getPackageName()));
        }

        /** Doorgegeven Drive-koppeling, één keer op te halen. */
        @JavascriptInterface public String link() { String s = link; link = null; return s == null ? "" : s; }

        @JavascriptInterface public void save(final String name, final String text) {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    toSave = text;
                    startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("application/json").putExtra(Intent.EXTRA_TITLE, name), SAVE);
                }
            });
        }
    }

    private void askNotify() {
        if (Build.VERSION.SDK_INT < 33 || asked) return;
        asked = true;
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            runOnUiThread(new Runnable() {
                @Override public void run() { requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFY); }
            });
    }

    /* Toestemming net gegeven terwijl de timer al loopt: melding alsnog tonen. */
    @Override public void onRequestPermissionsResult(int request, String[] names, int[] results) {
        if (request == NOTIFY && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) js("window.timerOpnieuw&&timerOpnieuw()");
    }
}
