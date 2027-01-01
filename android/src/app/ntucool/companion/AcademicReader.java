package app.ntucool.companion;

import android.annotation.SuppressLint;
import android.graphics.Bitmap;
import android.net.http.SslError;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.ConsoleMessage;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;

/**
 * Resolve NTU authentication and pages requiring the school's term selector or dynamic rendering.
 * The rendering surface is detached while reading records. It can join the window only on NTU's own
 * verified sign-in page. Native activity owns every other state.
 */
final class AcademicReader {
    private final AcademicActivity a;
    private final String kind;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable timeout = () -> fail(false);
    private WebView engine;
    private int generation;
    private boolean nested, broken;
    private String source;

    AcademicReader(AcademicActivity a, String kind) {
        this.a = a;
        this.kind = kind;
    }

    boolean nested() {
        return nested;
    }

    WebView view() {
        return engine;
    }

    boolean owns(WebView view) {
        return view != null && view == engine && !broken;
    }

    static boolean authentication(String url) {
        return "web2.cc.ntu.edu.tw".equals(CampusUrls.host(url))
                && URI.create(url).getRawPath().startsWith("/p/s/login2/");
    }

    static boolean allowed(String kind, String url) {
        if (authentication(url)) return true;
        if (!"grades".equals(kind) && !"portfolio".equals(kind)) return false;
        if (kind.equals(AcademicRecords.service(url))) return true;
        return "portfolio".equals(kind)
                && "portal.aca.ntu.edu.tw".equals(CampusUrls.host(url))
                && URI.create(url).getRawPath().startsWith("/sso-gateway/");
    }

    @SuppressWarnings("deprecation")
    @SuppressLint("SetJavaScriptEnabled")
    void start(String url) {
        try (InputStream in = a.getAssets().open("academic.js")) {
            source = Board.text(in, 32000);
            String target =
                    url.equals(MyNtuSites.find(kind).url) && kind.equals("portfolio")
                            ? url + "login"
                            : url;
            if (!allowed(kind, target)) {
                fail(true);
                return;
            }
            WebView v = engine = new WebView(a);
            v.setSaveEnabled(false);
            v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
            if (Build.VERSION.SDK_INT >= 29)
                v.setImportantForContentCapture(
                        View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
            v.setFilterTouchesWhenObscured(true);
            WebSettings settings = v.getSettings();
            settings.setAllowFileAccess(false);
            settings.setAllowContentAccess(false);
            settings.setAllowFileAccessFromFileURLs(false);
            settings.setAllowUniversalAccessFromFileURLs(false);
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            settings.setSavePassword(false);
            settings.setSaveFormData(false);
            settings.setSafeBrowsingEnabled(true);
            settings.setGeolocationEnabled(false);
            settings.setJavaScriptCanOpenWindowsAutomatically(false);
            settings.setMediaPlaybackRequiresUserGesture(true);
            settings.setDomStorageEnabled(true);
            settings.setJavaScriptEnabled(true);
            settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
            settings.setUseWideViewPort(true);
            settings.setLoadWithOverviewMode(true);
            CookieManager.getInstance().setAcceptThirdPartyCookies(v, false);
            v.setWebChromeClient(
                    a.new SignInChrome() {
                        @Override
                        public boolean onConsoleMessage(ConsoleMessage m) {
                            return true;
                        }

                        @Override
                        public void onPermissionRequest(PermissionRequest r) {
                            r.deny();
                        }
                    });
            v.setWebViewClient(new Client());
            int width = a.dp(a.contentWidth()), height = Math.max(a.dp(500), a.shell.getHeight());
            v.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            v.layout(0, 0, width, height);
            timer();
            v.loadUrl(target);
        } catch (Exception | LinkageError e) {
            fail(false);
        }
    }

    private void timer() {
        ui.removeCallbacks(timeout);
        ui.postDelayed(timeout, 30000);
    }

    private void fail(boolean unsupported) {
        if (!broken) {
            broken = true;
            ui.post(
                    () -> {
                        if (a.isDestroyed() || a.isFinishing() || !a.using(this)) return;
                        a.problem(unsupported);
                    });
        }
    }

    private final class Client extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            if (!owns(v)) return true;
            if (!r.isForMainFrame()) return !"https".equals(r.getUrl().getScheme());
            if (!allowed(kind, r.getUrl().toString())) {
                fail(true);
                return true;
            }
            if (!authentication(r.getUrl().toString())) a.hideForm();
            return false;
        }

        @Override
        public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            if (r.isForMainFrame() && !allowed(kind, r.getUrl().toString())) {
                ui.post(
                        () -> {
                            if (owns(v)) fail(true);
                        });
                return new WebResourceResponse(
                        "text/plain",
                        "utf-8",
                        403,
                        "Blocked",
                        null,
                        new ByteArrayInputStream(new byte[0]));
            }
            return null;
        }

        @Override
        public void onPageStarted(WebView v, String url, Bitmap icon) {
            if (!owns(v)) return;
            generation++;
            a.changing();
            if (!allowed(kind, url)) {
                v.stopLoading();
                fail(true);
                return;
            }
            timer();
        }

        @Override
        public void onPageFinished(WebView v, String url) {
            if (!owns(v) || url == null || !url.equals(v.getUrl())) return;
            if (!allowed(kind, url) || v.getCertificate() == null) {
                fail(false);
                return;
            }
            if (authentication(url)) {
                if (URI.create(url).getPath().endsWith("/p6.php")) return;
                ui.removeCallbacks(timeout);
                a.showForm(v, url);
                return;
            }
            if (kind.equals(AcademicRecords.service(url))) {
                a.hideForm();
                read(v, url, ++generation, 0, null);
            }
        }

        @Override
        public void onReceivedSslError(WebView v, SslErrorHandler h, SslError e) {
            h.cancel();
            if (owns(v)) fail(false);
        }

        @Override
        public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
            if (owns(v) && r.isForMainFrame()) fail(false);
        }

        @Override
        public void onReceivedHttpError(
                WebView v, WebResourceRequest r, WebResourceResponse response) {
            if (owns(v) && r.isForMainFrame() && response.getStatusCode() >= 400) fail(false);
        }

        @Override
        public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail detail) {
            if (owns(v)) fail(false);
            return true;
        }
    }

    private boolean valid(WebView v, String url, int token) {
        return generation == token
                && a.active(v)
                && url.equals(v.getUrl())
                && v.getCertificate() != null
                && kind.equals(AcademicRecords.service(url))
                && v.getParent() == null;
    }

    private void read(WebView v, String url, int token, int round, String prior) {
        if (!valid(v, url, token)) return;
        try {
            v.evaluateJavascript(
                    "(" + source + "\n)('" + kind + "')",
                    payload -> {
                        if (!valid(v, url, token)) return;
                        AcademicRecords records = AcademicRecords.parse(kind, payload);
                        if (round < 7
                                && (records == null
                                        || !payload.equals(prior)
                                        || records.groups.isEmpty() && round < 3
                                        || "portfolio".equals(kind) && round < 2)) {
                            ui.postDelayed(
                                    () -> read(v, url, token, round + 1, payload),
                                    round < 2 ? 350 : 1000);
                            return;
                        }
                        ui.removeCallbacks(timeout);
                        if (records == null) {
                            fail(true);
                            return;
                        }
                        CookieManager.getInstance().flush();
                        a.show(records, index -> action(v, url, token, records, index));
                    });
        } catch (RuntimeException e) {
            fail(false);
        }
    }

    private void action(WebView v, String url, int token, AcademicRecords records, int index) {
        if (!valid(v, url, token)) return;
        String label =
                JSONObject.quote(records.actions.get(index))
                        .replace("\u2028", "\\u2028")
                        .replace("\u2029", "\\u2029");
        int next = ++generation;
        nested = true;
        a.changing();
        timer();
        try {
            v.evaluateJavascript(
                    "(" + source + "\n)('" + kind + "'," + index + "," + label + ")",
                    result -> {
                        if (generation != next || !owns(v)) return;
                        if (!"true".equals(result)) {
                            fail(true);
                            return;
                        }
                        ui.postDelayed(
                                () -> {
                                    if (generation == next
                                            && owns(v)
                                            && kind.equals(AcademicRecords.service(v.getUrl())))
                                        read(v, v.getUrl(), next, 0, null);
                                },
                                600);
                    });
        } catch (RuntimeException e) {
            fail(false);
        }
    }

    void pause() {
        if (engine != null) engine.onPause();
    }

    void resume() {
        if (engine != null) engine.onResume();
    }

    void close() {
        broken = true;
        generation++;
        ui.removeCallbacksAndMessages(null);
        WebView old = engine;
        engine = null;
        if (old != null) {
            if (old.getParent() instanceof ViewGroup) ((ViewGroup) old.getParent()).removeView(old);
            old.destroy();
        }
    }
}
