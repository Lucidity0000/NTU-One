package app.ntucool.companion;

import android.webkit.WebView;

import java.io.InputStream;
import java.net.URI;

/**
 * Follow a verified Webmail link, or read account-bound display data for a native sync. No
 * credentials or session cookies cross this interface.
 */
final class WebmailFolder {
    private final CampusActivity a;
    private final String box;
    private final int provider;
    private boolean consumed;
    private final WebmailSync sync;

    private WebmailFolder(CampusActivity a, String box, int provider) {
        this.a = a;
        this.box = box;
        this.provider = provider;
        sync = "signin".equals(box) || "selected".equals(box) ? new WebmailSync(a, provider) : null;
    }

    static WebmailFolder selected(CampusActivity a, String box, int provider) {
        return "signin".equals(box)
                        || "selected".equals(box)
                        || "drafts".equals(box)
                        || "sent".equals(box)
                        || "junk".equals(box)
                        || "trash".equals(box)
                ? new WebmailFolder(a, box, provider)
                : null;
    }

    boolean signingIn() {
        return "signin".equals(box);
    }

    void navigating() {
        if (sync != null) sync.navigating();
    }

    boolean cancel() {
        return signingIn() && sync.cancel();
    }

    static boolean resource(String url) {
        String host = CampusUrls.host(url);
        return "wmail1.cc.ntu.edu.tw".equals(host)
                || "webmail2.ntu.edu.tw".equals(host)
                || "webmail.ntu.edu.tw".equals(host);
    }

    void open(WebView view, String url) {
        if (sync != null) {
            sync.open(view, url);
            return;
        }
        if (consumed
                || !"wmail1.cc.ntu.edu.tw".equals(CampusUrls.host(url))
                || !URI.create(url).getRawPath().startsWith(provider == 0 ? "/rc/" : "/imp/"))
            return;
        try (InputStream in = a.getAssets().open("webmail-folder.js")) {
            String script = "(" + Board.text(in, 12000) + "\n)('" + box + "'," + provider + ")";
            find(view, url, script, 0);
        } catch (Exception unavailable) {
            consumed = true;
        }
    }

    private void find(WebView view, String url, String script, int attempt) {
        if (consumed
                || !a.active(view)
                || !url.equals(view.getUrl())
                || view.getCertificate() == null) return;
        try {
            view.evaluateJavascript(
                    script,
                    status -> {
                        if (consumed || !a.active(view)) return;
                        if ("true".equals(status)) {
                            consumed = true;
                            return;
                        }
                        if (!url.equals(view.getUrl()) || "null".equals(status)) return;
                        if (attempt < 6)
                            view.postDelayed(() -> find(view, url, script, attempt + 1), 600);
                        else {
                            consumed = true;
                            a.toast(a.t("Choose this folder in NTU Webmail.", "請在臺大網頁信箱選取此資料夾。"));
                        }
                    });
        } catch (RuntimeException ignored) {
            consumed = true;
        }
    }
}
