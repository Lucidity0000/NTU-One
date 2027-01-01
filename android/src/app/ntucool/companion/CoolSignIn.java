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
    private Uri origin;
    private final boolean portal, course;
    private boolean usePortalForm;
    private final boolean studentMail;
    private static final String MAIL_ORIGIN = "https://wmail1.cc.ntu.edu.tw";
    private static final String MAIL_LOGIN = MAIL_ORIGIN + "/rc/index.php";
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final SignInHost a;
    private final String slot;
    private final Runnable timeout = this::unavailable;
    private WebMessagePort port;
    private String waitingForFocus;
    private boolean attempted, stopped, opening, sent, navigated, failed;

    CoolSignIn(SignInHost activity, String slot) {
        this(activity, slot, false);
    }

    CoolSignIn(SignInHost activity, String slot, boolean portal) {
        this(activity, slot, portal, false);
    }

    CoolSignIn(SignInHost activity, String slot, boolean portal, boolean course) {
        this(activity, slot, portal, course, false);
    }

    static CoolSignIn studentMail(SignInHost activity, String slot) {
        return new CoolSignIn(activity, slot, false, false, true);
    }

    private CoolSignIn(
            SignInHost activity, String slot, boolean portal, boolean course, boolean mail) {
        this.studentMail = mail;
        this.course = course && portal;
        this.a = activity;
        this.slot = slot;
        this.portal = portal;
        usePortalForm = portal;
    }

    private boolean accepts(String page) {
        if (studentMail) return MAIL_LOGIN.equals(page);
        // A Course Neo launch can use either recognized NTU SSO page. Pin one
        // provider on the first attempt, including the message origin and form adapter.
        return (portal && MyNtuSites.credentialPage(page))
                || ((!portal || course) && CampusUrls.credentialPage(page));
    }

    boolean existingSession() {
        return !studentMail && !portal && !attempted && !stopped && waitingForFocus == null;
    }

    boolean used() {
        return sent && !failed;
    }

    boolean failed() {
        return failed;
    }

    boolean pending(String page) {
        return !stopped && accepts(page);
    }

    boolean submittedHere() {
        return sent && !navigated;
    }

    private void unavailable() {
        if (stopped) return;
        stop();
        a.signInUnavailable();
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
                && accepts(page);
    }

    void focus(WebView view) {
        if (waitingForFocus != null && view != null && waitingForFocus.equals(view.getUrl()))
            finished(view, waitingForFocus);
    }

    void finished(WebView view, String page) {
        if (sent
                && navigated
                && !failed
                && (studentMail
                        ? MAIL_LOGIN.equals(page) || (MAIL_ORIGIN + "/rc/?_task=login").equals(page)
                        : usePortalForm
                                ? MyNtuSites.credentialPage(page)
                                : "adfs.ntu.edu.tw".equals(CampusUrls.host(page)))) {
            // A second password page after submission must never trigger another attempt.
            // Ask only whether it exists. Never read the student's input.
            try {
                view.evaluateJavascript(
                        studentMail
                                ? "location.origin==='https://wmail1.cc.ntu.edu.tw'&&!!document.querySelector('form#login-form"
                                      + " input#rcmloginpwd[type=password]')"
                                : usePortalForm
                                        ? "location.origin==='https://web2.cc.ntu.edu.tw'&&!!document.querySelector('form[name=p1]"
                                              + " input[name=pass][type=password]')"
                                        : "location.origin==='https://adfs.ntu.edu.tw'&&!!document.querySelector('form#MainForm"
                                              + " input#ContentPlaceHolder1_PasswordTextBox[type=password]')",
                        result -> {
                            if ("true".equals(result)
                                    && a.active(view)
                                    && page.equals(view.getUrl())) {
                                failed = true;
                                a.signInUnavailable();
                                a.toast(
                                        a.t(
                                                "Auto-login paused for this service. Check your NTU"
                                                        + " login.",
                                                "這項服務的自動登入已暫停。請確認臺大帳密。"));
                            }
                        });
            } catch (RuntimeException unsupported) {
                // Never retry if the WebView disappears while checking for rejection.
                stop();
            }
            return;
        }
        if (attempted || stopped || !accepts(page)) return;
        if (!a.hasWindowFocus()) {
            waitingForFocus = page;
            ui.removeCallbacks(timeout);
            ui.postDelayed(timeout, 15000);
            return;
        }
        if (!active(view, page)) return;
        waitingForFocus = null;
        attempted = true;
        usePortalForm = portal && MyNtuSites.credentialPage(page);
        origin =
                Uri.parse(
                        studentMail
                                ? MAIL_ORIGIN
                                : usePortalForm
                                        ? MyNtuSites.LOGIN_ORIGIN
                                        : "https://adfs.ntu.edu.tw");
        ui.postDelayed(timeout, 15000);
        IO.execute(
                () -> {
                    try (InputStream in =
                            a.getAssets()
                                    .open(
                                            studentMail
                                                    ? "webmail-login.js"
                                                    : usePortalForm
                                                            ? "myntu-login.js"
                                                            : "cool-login.js")) {
                        String source = Board.text(in, 20000);
                        ui.post(() -> install(view, page, source));
                    } catch (Exception unavailable) {
                        ui.post(this::unavailable);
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
                            unavailable();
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
                                                unavailable();
                                            } else if (!opening
                                                    && "ready".equals(message.getData())
                                                    && active(view, page)) {
                                                opening = true;
                                                unlock(view, page);
                                            }
                                        }
                                    });
                            view.postWebMessage(
                                    new WebMessage(nonce, new WebMessagePort[] {pair[1]}), origin);
                        } catch (RuntimeException unsupported) {
                            unavailable();
                        }
                    });
        } catch (RuntimeException unsupported) {
            unavailable();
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
                                    unavailable();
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
            unavailable();
        }
    }
}
