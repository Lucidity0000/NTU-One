package app.ntucool.companion;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.http.SslError;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.ConsoleMessage;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * A last read for a single, authorized student gradebook that uses script-rendered rows. Runs only
 * after a successful HTTPS grade-page read. Never signs in or follows SSO. The detached WebView
 * stays in the same private process as the existing COOL session.
 */
final class CoolRenderedGrades extends WebViewClient {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final CountDownLatch finished = new CountDownLatch(1);
    private final String cid, owner, entry, script;
    private final BooleanSupplier current;
    private WebView engine;
    private int navigation;
    private volatile String table = "";
    private volatile boolean ended;

    private CoolRenderedGrades(String cid, String owner, String source, BooleanSupplier current) {
        this.cid = cid;
        this.owner = owner;
        this.current = current;
        entry = CampusUrls.COOL + "courses/" + cid + "/grades";
        script =
                "(" + source + "\n)(" + JSONObject.quote(cid) + "," + JSONObject.quote(owner) + ")";
    }

    static String read(Context context, String cid, String owner, BooleanSupplier current)
            throws IOException {
        if (context == null
                || !CoolApi.validId(cid)
                || !CoolApi.validId(owner)
                || Looper.myLooper() == Looper.getMainLooper()
                || !current.getAsBoolean()) return "";
        String source;
        try (InputStream in = context.getAssets().open("cool-grades.js")) {
            source = Board.text(in, 24000);
        }
        CoolRenderedGrades job = new CoolRenderedGrades(cid, owner, source, current);
        job.main.post(() -> job.start(context.getApplicationContext()));
        try {
            if (job.finished.await(10, TimeUnit.SECONDS) && current.getAsBoolean())
                return job.table;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            job.ended = true;
            job.main.post(job::dispose);
        }
        return "";
    }

    @SuppressLint("SetJavaScriptEnabled")
    @SuppressWarnings("deprecation")
    private void start(Context context) {
        if (ended || !current.getAsBoolean()) {
            finish("");
            return;
        }
        try {
            WebView v = engine = new WebView(context);
            v.setSaveEnabled(false);
            v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
            WebSettings s = v.getSettings();
            s.setAllowContentAccess(false);
            s.setAllowFileAccess(false);
            s.setAllowFileAccessFromFileURLs(false);
            s.setAllowUniversalAccessFromFileURLs(false);
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            s.setJavaScriptCanOpenWindowsAutomatically(false);
            s.setSavePassword(false);
            s.setSaveFormData(false);
            s.setDomStorageEnabled(true);
            s.setCacheMode(WebSettings.LOAD_NO_CACHE);
            s.setGeolocationEnabled(false);
            s.setBlockNetworkImage(true);
            s.setJavaScriptEnabled(true);
            CookieManager.getInstance().setAcceptThirdPartyCookies(v, false);
            v.setWebChromeClient(
                    new WebChromeClient() {
                        @Override
                        public boolean onConsoleMessage(ConsoleMessage m) {
                            return true;
                        }

                        @Override
                        public void onPermissionRequest(PermissionRequest p) {
                            p.deny();
                        }
                    });
            v.setWebViewClient(this);
            int width = (int) (1024 * context.getResources().getDisplayMetrics().density);
            v.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY));
            v.layout(0, 0, width, width);
            v.loadUrl(entry);
        } catch (RuntimeException | LinkageError unavailable) {
            finish("");
        }
    }

    private boolean valid(WebView v, String url) {
        return !ended
                && v == engine
                && current.getAsBoolean()
                && GradeRefresh.page(cid, owner, url);
    }

    @Override
    public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
        return !r.isForMainFrame() || !valid(v, r.getUrl().toString());
    }

    @Override
    public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
        if (!ended
                && current.getAsBoolean()
                && "GET".equals(r.getMethod())
                && GradeRefresh.allowed(cid, owner, r.getUrl().toString(), r.isForMainFrame()))
            return null;
        return new WebResourceResponse(
                "text/plain", "utf-8", 403, "Blocked", null, new ByteArrayInputStream(new byte[0]));
    }

    @Override
    public void onPageStarted(WebView v, String url, Bitmap icon) {
        navigation++;
        if (!valid(v, url)) finish("");
    }

    @Override
    public void onReceivedSslError(WebView v, SslErrorHandler h, SslError e) {
        h.cancel();
        finish("");
    }

    @Override
    public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
        if (r.isForMainFrame()) finish("");
    }

    @Override
    public void onReceivedHttpError(WebView v, WebResourceRequest r, WebResourceResponse response) {
        if (r.isForMainFrame()) finish("");
    }

    @Override
    public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail detail) {
        finish("");
        return true;
    }

    @Override
    public void onPageFinished(WebView v, String url) {
        if (valid(v, url) && url.equals(v.getUrl()) && v.getCertificate() != null)
            inspect(v, url, ++navigation, 0, "");
    }

    private void inspect(WebView v, String url, int token, int round, String previous) {
        if (token != navigation
                || !valid(v, url)
                || !url.equals(v.getUrl())
                || v.getCertificate() == null) return;
        try {
            v.evaluateJavascript(
                    script,
                    raw -> {
                        if (token != navigation
                                || !valid(v, url)
                                || !url.equals(v.getUrl())
                                || v.getCertificate() == null) return;
                        try {
                            if (raw == null || raw.length() > 1_900_000) {
                                finish("");
                                return;
                            }
                            Object value = new JSONArray("[" + raw + "]").opt(0);
                            String html = value instanceof String ? (String) value : "";
                            if (html.length() > 300000) {
                                finish("");
                                return;
                            }
                            if (round >= 5
                                    || (round >= 3 && !html.isEmpty() && html.equals(previous))) {
                                finish(html);
                                return;
                            }
                            main.postDelayed(
                                    () -> inspect(v, url, token, round + 1, html),
                                    round < 2 ? 350 : 850);
                        } catch (Exception bad) {
                            finish("");
                        }
                    });
        } catch (RuntimeException unavailable) {
            finish("");
        }
    }

    private void finish(String html) {
        if (ended) return;
        table = html;
        ended = true;
        finished.countDown();
    }

    private void dispose() {
        main.removeCallbacksAndMessages(null);
        WebView old = engine;
        engine = null;
        if (old != null)
            try {
                old.destroy();
            } catch (RuntimeException ignored) {
            }
    }
}
