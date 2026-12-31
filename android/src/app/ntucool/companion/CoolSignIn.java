package app.ntucool.companion;

import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.webkit.WebMessage;
import android.webkit.WebMessagePort;
import android.webkit.WebView;

import org.json.JSONArray;

import java.io.InputStream;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A single foreground attempt in the private campus process. The public page receives only a fresh
 * nonce and a port scoped to the official NTU origin. The user and password are data on that
 * private port, never JavaScript source, an Intent, or a URL. There is no credential reader or
 * callable Android object in the page.
 */
final class CoolSignIn {
    private static final Uri ORIGIN = Uri.parse("https://adfs.ntu.edu.tw");
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final CampusActivity a;
    private final String slot;
    private final Runnable timeout = this::stop;
    private WebMessagePort port;
    private String waitingForFocus;
    private boolean attempted, stopped, opening, sent, navigated, failed;

    CoolSignIn(CampusActivity activity, String slot) {
        this.a = activity;
        this.slot = slot;
    }

    boolean used() {
        return sent && !failed;
    }

    boolean failed() {
        return failed;
    }

    void stop() {
        stopped = true;
        waitingForFocus = null;
        ui.removeCallbacks(timeout);
        if (port != null) {
            try {
                port.close();
            } catch (RuntimeException ignored) {
                // Its WebView may have already closed.
            }
            port = null;
        }
    }

    void navigation() {
        waitingForFocus = null;
        if (sent) navigated = true;
        if (attempted) stop();
    }

    private boolean active(WebView view, String page) {
        return !stopped
                && a.canSignIn(view)
                && page.equals(view.getUrl())
                && view.getCertificate() != null
                && CampusUrls.credentialPage(page);
    }

    void focus(WebView view) {
        if (waitingForFocus != null && view != null && waitingForFocus.equals(view.getUrl()))
            finished(view, waitingForFocus);
    }

    void finished(WebView view, String page) {
        if (sent && navigated && !failed && "adfs.ntu.edu.tw".equals(CampusUrls.host(page))) {
            // A second password page after submission must never trigger another attempt.
            // Ask only whether it exists. Never read the student's input.
            view.evaluateJavascript(
                    "location.origin==='https://adfs.ntu.edu.tw'&&!!document.querySelector('form#MainForm"
                        + " input#ContentPlaceHolder1_PasswordTextBox[type=password]')",
                    result -> {
                        if ("true".equals(result) && a.active(view) && page.equals(view.getUrl())) {
                            failed = true;
                            a.toast(
                                    a.t(
                                            "Please sign in manually. The saved login will be"
                                                    + " removed.",
                                            "請手動登入。此次儲存的登入資訊將移除。"));
                        }
                    });
            return;
        }
        if (attempted || stopped || !CampusUrls.credentialPage(page)) return;
        if (!a.hasWindowFocus()) {
            waitingForFocus = page;
            ui.removeCallbacks(timeout);
            ui.postDelayed(timeout, 15000);
            return;
        }
        if (!active(view, page)) return;
        waitingForFocus = null;
        attempted = true;
        ui.postDelayed(timeout, 15000);
        IO.execute(
                () -> {
                    try (InputStream in = a.getAssets().open("cool-login.js")) {
                        String source = Board.text(in, 20000);
                        ui.post(() -> install(view, page, source));
                    } catch (Exception unavailable) {
                        ui.post(this::stop);
                    }
                });
    }

    private void install(WebView view, String page, String source) {
        if (!active(view, page)) return;
        String nonce = UUID.randomUUID().toString().replace("-", "");
        try {
            view.evaluateJavascript(
                    "(" + source + "\n)('" + nonce + "')",
                    result -> {
                        if (!active(view, page) || !"true".equals(result)) {
                            stop();
                            return;
                        }
                        try {
                            WebMessagePort[] pair = view.createWebMessageChannel();
                            port = pair[0];
                            port.setWebMessageCallback(
                                    new WebMessagePort.WebMessageCallback() {
                                        @Override
                                        public void onMessage(
                                                WebMessagePort sender, WebMessage message) {
                                            // WebView may wrap the same port in a new object for
                                            // callbacks.
                                            if (stopped || port != pair[0]) return;
                                            if ("skip".equals(message.getData())) {
                                                failed = sent;
                                                stop();
                                            } else if (!opening
                                                    && "ready".equals(message.getData())
                                                    && active(view, page)) {
                                                opening = true;
                                                unlock(view, page);
                                            }
                                        }
                                    });
                            view.postWebMessage(
                                    new WebMessage(nonce, new WebMessagePort[] {pair[1]}), ORIGIN);
                        } catch (RuntimeException unsupported) {
                            stop();
                        }
                    });
        } catch (RuntimeException unsupported) {
            stop();
        }
    }

    private void unlock(WebView view, String page) {
        IO.execute(
                () -> {
                    try {
                        CoolVault.Login login = new CoolVault(a).restore(slot);
                        if (!ui.post(() -> submit(view, page, login))) login.close();
                    } catch (Exception | LinkageError unavailable) {
                        ui.post(
                                () -> {
                                    if (stopped) return;
                                    failed = true;
                                    stop();
                                    a.toast(
                                            a.t(
                                                    "Couldn’t unlock the saved login. Please sign"
                                                            + " in.",
                                                    "無法解鎖儲存的登入資訊，請手動登入。"));
                                });
                    }
                });
    }

    private void submit(WebView view, String page, CoolVault.Login login) {
        try (CoolVault.Login copy = login) {
            if (sent || port == null || !active(view, page)) return;
            String data = new JSONArray().put(copy.user).put(new String(copy.password)).toString();
            sent = true;
            port.postMessage(new WebMessage(data));
        } catch (RuntimeException unsupported) {
            failed = true;
            stop();
        }
    }
}
