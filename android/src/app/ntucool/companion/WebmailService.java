package app.ntucool.companion;

import static app.ntucool.companion.WebmailSnapshot.*;

import android.annotation.SuppressLint;
import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.graphics.Bitmap;
import android.net.http.SslError;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.Process;
import android.os.RemoteException;
import android.view.View;
import android.webkit.ConsoleMessage;
import android.webkit.CookieManager;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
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

import java.io.ByteArrayInputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Bound to an open mailbox only. The renderer shares :campus cookies, never joins a window, and has
 * no login adapter. Authentication always needs a separate, user-initiated activity.
 */
public final class WebmailService extends Service {
    static final int READ = 1, STOP = 2, READY = 100;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Messenger commands =
            new Messenger(new Handler(Looper.getMainLooper(), this::command));
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private boolean bound;
    private WebmailSync task;
    private Messenger client;
    private String challenge;
    private WebView engine;
    private WebmailDownload download;
    private int redirects;
    private final Runnable stalled = () -> fail(TIMEOUT);
    private final Runnable login = () -> fail(SIGN_IN);

    @Override
    public IBinder onBind(Intent intent) {
        bound = true;
        return commands.getBinder();
    }

    static boolean reply(Messenger receiver, int status, Bundle data) {
        try {
            Message message = Message.obtain(null, status);
            if (data != null) message.setData(data);
            receiver.send(message);
            return true;
        } catch (RemoteException | RuntimeException disconnected) {
            return false;
        }
    }

    void send(int status, Bundle data) {
        reply(client, status, data);
    }

    private boolean command(Message message) {
        if (!bound || message.sendingUid != Process.myUid()) return true;
        Bundle request = message.getData();
        String token = request.getString("mailChallenge");
        if (token == null || !token.matches("[a-f0-9-]{36}")) return true;
        if (message.what == STOP) {
            if (token.equals(challenge)) fail(CANCELLED);
            return true;
        }
        if (message.what != READ) return true;
        int provider = request.getInt("provider", -1);
        Messenger receiver = message.replyTo;
        if (receiver == null) return true;
        if (!MailClient.supportsFolders(provider)
                || request.getString("mailBinding", "").length() != 64) {
            reply(receiver, DENIED, null);
            return true;
        }
        fail(CANCELLED);
        client = receiver;
        challenge = token;
        redirects = 0;
        task = new WebmailSync(this, provider, request);
        start(provider);
        return true;
    }

    void followingLink() {
        redirects = 0;
    }

    private void timer() {
        ui.removeCallbacks(stalled);
        ui.removeCallbacks(login);
        ui.postDelayed(stalled, 15000);
    }

    private void fail(int code) {
        if (task != null) task.end(code);
    }

    boolean active(WebmailSync owner, WebView view) {
        return owner == task && engine == view && WebmailFolder.resource(view.getUrl());
    }

    void finished(WebmailSync owner) {
        if (owner != task) return;
        ui.removeCallbacks(stalled);
        ui.removeCallbacks(login);
        task = null;
        challenge = null;
        client = null;
        if (download != null) download.cancel();
        download = null;
        WebView old = engine;
        engine = null;
        if (old != null) ui.post(old::destroy);
    }

    @Override
    public boolean onUnbind(Intent intent) {
        bound = false;
        fail(CANCELLED);
        return false;
    }

    @Override
    public void onDestroy() {
        bound = false;
        fail(CANCELLED);
        io.shutdownNow();
        super.onDestroy();
    }

    @SuppressLint("SetJavaScriptEnabled")
    @SuppressWarnings("deprecation")
    private void start(int provider) {
        try {
            PackageInfo engineInfo = WebView.getCurrentWebViewPackage();
            if (engineInfo == null
                    || Integer.parseInt(engineInfo.versionName.split("[.]")[0]) < 96) {
                fail(ENGINE);
                return;
            }
            WebView view = engine = new WebView(this);
            view.setSaveEnabled(false);
            view.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
            WebSettings settings = view.getSettings();
            settings.setAllowContentAccess(false);
            settings.setAllowFileAccess(false);
            settings.setAllowFileAccessFromFileURLs(false);
            settings.setAllowUniversalAccessFromFileURLs(false);
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            settings.setSafeBrowsingEnabled(true);
            settings.setSavePassword(false);
            settings.setSaveFormData(false);
            settings.setSupportMultipleWindows(false);
            settings.setJavaScriptCanOpenWindowsAutomatically(false);
            settings.setGeolocationEnabled(false);
            settings.setMediaPlaybackRequiresUserGesture(true);
            settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
            settings.setBlockNetworkImage(true);
            settings.setDomStorageEnabled(true);
            settings.setJavaScriptEnabled(true);
            CookieManager.getInstance().setAcceptThirdPartyCookies(view, false);
            view.setWebViewClient(new Client());
            view.setWebChromeClient(
                    new WebChromeClient() {
                        @Override
                        public boolean onConsoleMessage(ConsoleMessage m) {
                            return true;
                        }

                        @Override
                        public void onPermissionRequest(PermissionRequest r) {
                            r.deny();
                        }

                        @Override
                        public boolean onJsAlert(WebView v, String url, String text, JsResult r) {
                            r.cancel();
                            if (v == engine) fail(DENIED);
                            return true;
                        }

                        @Override
                        public boolean onJsConfirm(WebView v, String url, String text, JsResult r) {
                            return onJsAlert(v, url, text, r);
                        }

                        @Override
                        public boolean onJsPrompt(
                                WebView v,
                                String url,
                                String text,
                                String initial,
                                JsPromptResult r) {
                            return onJsAlert(v, url, text, r);
                        }

                        @Override
                        public boolean onJsBeforeUnload(
                                WebView v, String url, String text, JsResult r) {
                            return onJsAlert(v, url, text, r);
                        }
                    });
            view.setDownloadListener(
                    (url, agent, disposition, mime, size) -> {
                        if (view == engine) fail(DENIED);
                    });
            // Provide a stable viewport for responsive folder lists without drawing web content.
            float scale = getResources().getDisplayMetrics().density;
            int w = (int) (1024 * scale), h = (int) (768 * scale);
            view.measure(
                    View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            view.layout(0, 0, w, h);
            // The inbox guards cold startup on its own looper. Start the navigation
            // timer only once the renderer can actually make a request.
            send(READY, null);
            timer();
            // Process any stop or unbind queued during WebView construction before
            // starting a network request, even when startup was slow.
            ui.post(
                    () -> {
                        if (view != engine || !bound) return;
                        try {
                            view.loadUrl(
                                    provider == 0
                                            ? "https://wmail1.cc.ntu.edu.tw/rc/index.php"
                                            : CampusUrls.OTHER);
                        } catch (RuntimeException unavailable) {
                            fail(UNAVAILABLE);
                        }
                    });
        } catch (RuntimeException | LinkageError unavailable) {
            fail(ENGINE);
        }
    }

    private final class Client extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            if (view != engine) return true;
            if (WebmailFolder.resource(request.getUrl().toString())) return false;
            if (request.isForMainFrame()) fail(DENIED);
            return true;
        }

        @Override
        public WebResourceResponse shouldInterceptRequest(
                WebView view, WebResourceRequest request) {
            if (WebmailFolder.resource(request.getUrl().toString())
                    && (!request.isForMainFrame() || "GET".equals(request.getMethod())))
                return null;
            if (request.isForMainFrame())
                ui.post(
                        () -> {
                            if (view == engine) fail(DENIED);
                        });
            return new WebResourceResponse(
                    "text/plain",
                    "utf-8",
                    403,
                    "Blocked",
                    null,
                    new ByteArrayInputStream(new byte[0]));
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap icon) {
            if (view != engine) return;
            if (!WebmailFolder.resource(url) || ++redirects > 8) {
                fail(DENIED);
                return;
            }
            timer();
            task.navigating();
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            if (view != engine || !url.equals(view.getUrl())) return;
            if (!WebmailFolder.resource(url) || view.getCertificate() == null) {
                fail(DENIED);
                return;
            }
            if (!"wmail1.cc.ntu.edu.tw".equals(CampusUrls.host(url))) {
                // Allow a short client-side redirect from the Webmail landing page.
                ui.removeCallbacks(login);
                ui.postDelayed(login, 2000);
                return;
            }
            task.open(view, url);
        }

        @Override
        public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
            handler.cancel();
            if (view == engine) fail(DENIED);
        }

        @Override
        public void onReceivedError(
                WebView view, WebResourceRequest request, WebResourceError error) {
            if (view == engine && request.isForMainFrame()) fail(UNAVAILABLE);
        }

        @Override
        public void onReceivedHttpError(
                WebView view, WebResourceRequest request, WebResourceResponse response) {
            if (view == engine && request.isForMainFrame()) {
                int code = response.getStatusCode();
                fail(code == 401 || code == 403 ? SIGN_IN : UNAVAILABLE);
            }
        }

        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail details) {
            if (view == engine) fail(ENGINE);
            return true;
        }
    }

    void preview(WebmailSync owner, WebView view, String url, String name) {
        Messenger receiver = client;
        if (!active(owner, view) || download != null) {
            owner.end(DENIED);
            return;
        }
        String page = view.getUrl();
        WebmailDownload request = download = new WebmailDownload();
        ui.removeCallbacks(stalled);
        ui.postDelayed(stalled, 45000);
        io.execute(
                () -> {
                    MailClient.Attachment file = request.read(page, url, name);
                    ui.post(
                            () -> {
                                if (task != owner || download != request) return;
                                if (file == null
                                        || !active(owner, view)
                                        || !page.equals(view.getUrl())) {
                                    fail(DENIED);
                                    return;
                                }
                                io.execute(
                                        () -> {
                                            boolean sent = WebmailPipe.send(receiver, file);
                                            ui.post(
                                                    () -> {
                                                        if (task == owner)
                                                            owner.end(sent ? FILE : DENIED);
                                                    });
                                        });
                            });
                });
    }
}
