package app.ntucool.companion;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.ConsoleMessage;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebViewDatabase;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.window.OnBackInvokedDispatcher;

import java.io.ByteArrayInputStream;

/**
 * COOL and mail can remain open side by side. myNTU and the dedicated COOL sign-in each have their
 * own navigation boundaries. The saved login is restricted to the opted-in official sign-in form.
 */
public final class CampusActivity extends SignInHost {
    private static final int COOL = 0, MAIL = 1, MYNTU = 2;
    private static final int NETWORK = 1, CERTIFICATE = 2, ENGINE = 3, OUTSIDE = 4, SERVER = 5;

    private static final class Page {
        WebView view;
        String start, host = "";
        int problem, navigation;
        boolean committed, painted;

        Page(String url) {
            start = url;
        }
    }

    private final Page[] pages = new Page[3];
    private final CourseFullscreen courseVideo = new CourseFullscreen(this);
    private final LinearLayout[] buttons = new LinearLayout[2];
    private int current, provider;
    private boolean handoff, clearing, paused, loginOnly, portal, portalZh;
    private TextView continueButton, portalTitle;
    private FrameLayout viewport;
    private LinearLayout address;
    private ProgressBar progress;
    private View previous, next, waiting;
    private CampusFiles files;
    private CoolSignIn automatic;
    private PortalRoute directory;
    private WebmailFolder serverFolder;
    private boolean webMailLogin, webCoolLogin, returningToCool;
    private boolean protectedLaunch, manual, mailForm;

    void webmailDone(int status) {
        if (!isFinishing() && !isDestroyed()) complete(new Intent().putExtra("mailStatus", status));
    }

    private boolean signingInMail() {
        return serverFolder != null && serverFolder.signingIn();
    }

    private boolean catalog;

    private void protectSignIn() {
        String service = signingInMail() ? t("Webmail", "網頁信箱") : portal ? "myNTU" : "NTU COOL";
        String detail =
                signingInMail()
                        ? t("Mail will retry after NTU confirms your account.", "臺大確認帳號後，信箱會自動重試。")
                        : t("Checking your NTU session.", "正在確認臺大登入狀態。");
        checking(service, detail, this::back);
    }

    // A recognized form, never a path or a mailbox, may be shown after a manual handoff.
    void webmailForm(WebView view, String url) {
        if (!signingInMail()
                || !active(view)
                || !url.equals(view.getUrl())
                || view.getCertificate() == null
                || !page().committed) return;
        mailForm = true;
        if (manual) reveal(view, url);
        else if (automatic == null || !automatic.pending(url)) signInUnavailable();
    }

    @Override
    void signInTimeout() {
        if (!covered() || isFinishing() || isDestroyed()) return;
        if (signingInMail() && !mailForm) webmailDone(WebmailSnapshot.TIMEOUT);
        else signInUnavailable();
    }

    @Override
    void signInUnavailable() {
        if (!covered() || isFinishing() || isDestroyed()) return;
        if (automatic != null) automatic.stop();
        if (signingInMail() && !mailForm) return; // Wait for WebmailSync to verify the form.
        Page p = page();
        WebView view = p.view;
        if (!active(view) || !p.committed || view.getCertificate() == null) {
            fail(p, NETWORK);
            return;
        }
        String url = view.getUrl();
        int navigation = p.navigation;
        offerManual(
                pageHost(url),
                () -> {
                    if (!active(view)
                            || paused
                            || !p.committed
                            || navigation != p.navigation
                            || !url.equals(view.getUrl())
                            || view.getCertificate() == null) return;
                    manual = true;
                    if (automatic != null && automatic.submittedHere()) {
                        // Do not show a form which might still contain a saved password.
                        dispose(p);
                        if (signingInMail()) protectSignIn();
                        else uncover();
                        start(p);
                    } else reveal(view, url);
                });
    }

    // Never remove the native surface on the first paint of an SSO redirect. Even the
    // next frame after onPageFinished can still contain the previous document.
    private void reveal(WebView view, String url) {
        if (!covered()) return;
        Page p = page();
        try {
            view.postVisualStateCallback(
                    p.navigation,
                    new WebView.VisualStateCallback() {
                        @Override
                        public void onComplete(long navigation) {
                            if (navigation != p.navigation
                                    || !p.committed
                                    || !active(view)
                                    || !url.equals(view.getUrl())
                                    || view.getCertificate() == null) return;
                            if (signingInMail() && (!manual || !mailForm)) return;
                            uncover();
                            view.requestFocus();
                        }
                    });
        } catch (RuntimeException gone) {
            fail(p, ENGINE);
        }
    }

    private void signedPage(WebView view, String url) {
        if (!covered() || signingInMail()) return;
        if (portal && !MyNtuSites.signingIn(url)) {
            reveal(view, url);
            return;
        }
        if (automatic != null && automatic.pending(url)) return;
        String host = pageHost(url);
        if ("adfs.ntu.edu.tw".equals(host)
                || "web2.cc.ntu.edu.tw".equals(host)
                        && !java.net.URI.create(url).getRawPath().endsWith("/p6.php")) {
            signInUnavailable();
        }
    }

    static Intent intent(Activity a, String url, boolean zh, int provider, boolean handoff) {
        return new Intent(a, CampusActivity.class)
                .putExtra("url", url)
                .putExtra("zh", zh)
                .putExtra("provider", CampusUrls.account(provider))
                .putExtra("handoff", handoff);
    }

    static Intent erase(Activity a, boolean zh) {
        return new Intent(a, CampusActivity.class).putExtra("zh", zh).putExtra("erase", true);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setupWindow();
        zh = getIntent().getBooleanExtra("zh", false);
        handoff = getIntent().getBooleanExtra("handoff", false);
        loginOnly = getIntent().getBooleanExtra("loginOnly", false);
        provider = CampusUrls.account(getIntent().getIntExtra("provider", 0));
        if (Build.VERSION.SDK_INT >= 33)
            getOnBackInvokedDispatcher()
                    .registerOnBackInvokedCallback(
                            OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
        files = new CampusFiles(this);
        if (getIntent().getBooleanExtra("erase", false)) {
            clearSessions();
            return;
        }
        if (state != null && "signin".equals(getIntent().getStringExtra("serverFolder"))) {
            webmailDone(WebmailSnapshot.CANCELLED);
            return;
        }
        String url = getIntent().getStringExtra("url");
        portalZh = getIntent().getBooleanExtra("portalZh", zh);
        String directoryId = getIntent().getStringExtra("directoryId");
        if (directoryId != null) directory = PortalRoute.launch(directoryId, url, portalZh);
        if (directoryId != null && (directory == null || loginOnly)
                || directory == null && !CampusUrls.allowed(url)
                || (loginOnly && !CampusUrls.SSO.equals(url))) {
            finish();
            return;
        }
        if (loginOnly && state == null && CampusUrls.SSO.equals(url)) {
            String slot = getIntent().getStringExtra("coolSlot");
            if (slot != null && !slot.isEmpty()) automatic = new CoolSignIn(this, slot);
        }
        portal = directory != null || CampusUrls.myNtu(url);
        catalog = CourseCatalog.MODERN.equals(url) || CourseCatalog.MODERN_LOGIN.equals(url);
        if (portal || loginOnly) {
            // Scope the second password adapter to a native, allowlisted myNTU launch.
            // An activity recreation, general browsing or submitting a form cannot re-arm it.
            if (portal
                    && state == null
                    && !loginOnly
                    && (directory != null
                            ? directory.university
                            : url.equals(MyNtuSites.automaticEntry(url, portalZh)))) {
                String slot = getIntent().getStringExtra("portalSlot");
                if (slot != null && !slot.isEmpty())
                    automatic = new CoolSignIn(this, slot, true, catalog);
            }
            if (directory != null) url = directory.start(portalZh, automatic != null);
            handoff = false;
            current = portal ? MYNTU : COOL;
            pages[current] = new Page(url);
        } else {
            int first = CampusUrls.mail(url) ? MAIL : COOL;
            pages[COOL] = new Page(first == COOL ? url : CampusUrls.SSO);
            pages[MAIL] = new Page(first == MAIL ? url : CampusUrls.MAIL[provider]);
            current = state == null ? first : state.getInt("tab", first) == MAIL ? MAIL : COOL;
        }
        if (!portal
                && !loginOnly
                && current == MAIL
                && state == null
                && provider != 2
                && CampusUrls.MAIL[provider].equals(url)) {
            serverFolder =
                    WebmailFolder.selected(
                            this, getIntent().getStringExtra("serverFolder"), provider);
            String slot = getIntent().getStringExtra("studentMailSlot");
            if (provider == 0 && slot != null && !slot.isEmpty()) {
                webMailLogin = true;
                automatic = CoolSignIn.studentMail(this, slot);
            }
        }
        if (!portal
                && !loginOnly
                && current == COOL
                && state == null
                && "cool.ntu.edu.tw".equals(CampusUrls.host(url))) {
            String slot = getIntent().getStringExtra("coolSlot");
            if (slot != null && !slot.isEmpty()) {
                webCoolLogin = true;
                automatic = new CoolSignIn(this, slot);
            }
        }
        buildFrame();
        protectedLaunch =
                signingInMail()
                        || portal
                                && (getIntent().hasExtra("portalSlot") || MyNtuSites.signingIn(url))
                        || loginOnly && getIntent().hasExtra("coolSlot");
        if (protectedLaunch) protectSignIn();
        show(current);
    }

    private Page page() {
        return pages[current];
    }

    private String root() {
        if (directory != null) return directory.entry.url(portalZh);
        if (catalog) return CourseCatalog.MODERN;
        if (portal && CourseCatalog.LEGACY_LOGIN.equals(getIntent().getStringExtra("url")))
            return CourseCatalog.legacy(portalZh);
        if (portal) return MyNtuSites.find("portal").url(portalZh);
        return current == MAIL ? CampusUrls.MAIL[provider] : CampusUrls.COOL;
    }

    private void buildFrame() {
        shell.removeAllViews();
        LinearLayout body = place(shell, column(), MATCH, MATCH, Gravity.CENTER, 0, 0);
        LinearLayout top = add(body, pad(row(), 4, 5));
        fillOrFitIcon(top, "X", t("Close services", "關閉校園服務"), this::closePortal);
        if (loginOnly || signingInMail()) {
            TextView label =
                    fill(
                            top,
                            title(
                                    signingInMail()
                                            ? t("Sign in to Webmail", "登入網頁信箱")
                                            : t("Sign in to NTU COOL", "登入 NTU COOL"),
                                    17));
            label.setGravity(Gravity.CENTER);
            fillOrFitIcon(top, "RefreshCw", t("Reload", "重新整理"), this::reload);
        } else if (portal) {
            portalTitle = fill(top, title("myNTU", 17));
            portalTitle.setGravity(Gravity.CENTER);
            portalTitle.setMaxLines(1);
            portalTitle.setEllipsize(TextUtils.TruncateAt.END);
            fillOrFitIcon(top, "Ellipsis", t("myNTU menu", "myNTU 選單"), this::menu);
        } else {
            LinearLayout tabs = fill(top, round(pad(row(), 3, 3), FAINT, 13, LINE));
            for (int i = 0; i < 2; i++) {
                final int which = i;
                LinearLayout tab = buttons[i] = fill(tabs, row());
                tab.setMinimumHeight(dp(37));
                tab.setGravity(Gravity.CENTER);
                hit(tab, i == 0 ? "NTU COOL" : "NTU Webmail", () -> show(which));
            }
            fillOrFitIcon(top, "Ellipsis", t("Service menu", "服務選單"), this::menu);
        }
        address = add(body, pad(row(), 10, 0, 10, 6));
        address.setGravity(Gravity.CENTER);
        progress =
                add(
                        body,
                        new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal),
                        MATCH,
                        3);
        progress.setMax(100);
        viewport = add(body, new FrameLayout(this), MATCH, 0, 1);
        rule(body);
        LinearLayout controls = add(body, pad(row(), 6, 1));
        if (loginOnly) {
            continueButton =
                    fill(
                            controls,
                            button(t("Continue to courses", "進入課程"), true, this::finishLogin));
            controls.setPadding(dp(16), dp(8), dp(16), dp(8));
            controls.setVisibility(View.GONE);
            return;
        }
        if (signingInMail()) {
            fill(
                    controls,
                    pad(
                            note(t("Mail will retry when sign-in finishes.", "登入完成後，信箱會自動重試。")),
                            10,
                            9));
            return;
        }
        previous =
                fill(
                        controls,
                        tool("ArrowLeft", t("Previous page", "上一頁"), INK, 21, 46, this::previous));
        next = fill(controls, tool("ArrowRight", t("Next page", "下一頁"), INK, 21, 46, this::next));
        fill(
                controls,
                tool("House", t("Service home", "服務首頁"), INK, 21, 46, () -> navigate(root())));
        fill(controls, tool("RefreshCw", t("Reload", "重新整理"), INK, 20, 46, this::reload));
        fill(
                controls,
                tool("PanelsTopLeft", t("Shortcuts", "常用功能"), BLUE, 21, 46, this::shortcuts));
    }

    private void fillOrFitIcon(LinearLayout top, String icon, String label, Runnable doIt) {
        add(top, tool(icon, label, INK, 22, 46, doIt), 46, 46);
    }

    private void finishLogin() {
        Page p = page();
        if (!loginOnly
                || !p.committed
                || !active(p.view)
                || !"cool.ntu.edu.tw".equals(pageHost(p.view.getUrl()))) return;
        complete(new Intent().putExtra("ready", true));
    }

    private void tabs() {
        if (loginOnly || portal || signingInMail()) return;
        for (int i = 0; i < 2; i++) {
            boolean active = i == current;
            int accent = i == COOL ? BLUE : Campus.TEAL;
            LinearLayout box = buttons[i];
            box.removeAllViews();
            round(box, active ? WHITE : CLEAR, 10, active ? LINE : 0);
            box.setSelected(active);
            int color = active ? accent : MUTED;
            if (width() >= 345 && getResources().getConfiguration().fontScale < 1.35f) {
                add(box, icon(i == COOL ? "BookOpen" : "Mail", color), 17, 17);
                space(box, 6);
            }
            TextView v =
                    text(
                            i == COOL ? "COOL" : t("Webmail", "臺大信箱"),
                            typeSize(14),
                            active ? 740 : 590,
                            color);
            v.setGravity(Gravity.CENTER);
            fit(box, v);
        }
    }

    private void status(Page p) {
        if (clearing || p != page() || isDestroyed() || isFinishing()) return;
        address.removeAllViews();
        boolean secure = p.committed && p.problem == 0;
        add(
                address,
                icon(
                        secure ? "LockKeyhole" : p.problem == 0 ? "Globe" : "CircleAlert",
                        secure ? GREEN : p.problem == 0 ? MUTED : RED),
                13,
                13);
        space(address, 5);
        fit(
                address,
                text(p.host.isEmpty() ? pageHost(p.start) : p.host, 12, 590, secure ? INK : MUTED));
        boolean ok = p.view != null && p.problem == 0;
        if (portal) {
            String url = ok ? p.view.getUrl() : null;
            String label =
                    directory != null
                                    && (url == null
                                            || directory.origin.equals(PortalRoute.authority(url)))
                            ? directory.entry.label(zh)
                            : MyNtuSites.title(url == null ? p.start : url, zh);
            if (!label.contentEquals(portalTitle.getText())) portalTitle.setText(label);
        }
        if (loginOnly) {
            ((View) continueButton.getParent())
                    .setVisibility(
                            secure && "cool.ntu.edu.tw".equals(p.host) ? View.VISIBLE : View.GONE);
        } else if (!signingInMail()) {
            availability(previous, ok && p.view.canGoBack());
            availability(next, ok && p.view.canGoForward());
        }
        int value = ok ? p.view.getProgress() : 100;
        progress.setProgress(value);
        progress.setVisibility(value == 100 ? View.INVISIBLE : View.VISIBLE);
    }

    private void availability(View button, boolean enabled) {
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : .32f);
    }

    private void show(int index) {
        if (clearing) return;
        closeSheet();
        Page old = page();
        if (old.view != null && old.problem == 0) old.view.onPause();
        current = index;
        tabs();
        viewport.removeAllViews();
        Page p = page();
        if (p.problem != 0) {
            recovery(p);
            return;
        }
        if (p.view == null) {
            status(p);
            loading();
            // Draw the native controls before starting a cold WebView provider.
            viewport.postOnAnimation(
                    () ->
                            viewport.post(
                                    () -> {
                                        if (!isFinishing()
                                                && !isDestroyed()
                                                && p.view == null
                                                && p.problem == 0) start(p);
                                    }));
            return;
        }
        attach(p);
    }

    private void loading() {
        LinearLayout panel = column();
        panel.setGravity(Gravity.CENTER);
        add(panel, new ProgressBar(this), 32, 32);
        space(panel, 14);
        fit(
                panel,
                note(
                        portal
                                ? t("Opening myNTU…", "正在開啟 myNTU…")
                                : current == MAIL
                                        ? t("Opening Webmail…", "正在開啟網頁信箱…")
                                        : t("Opening NTU COOL…", "正在開啟 NTU COOL…")));
        waiting = place(viewport, panel, MATCH, WRAP, Gravity.CENTER, 0, 0);
    }

    private void contentReady(Page p) {
        p.painted = true;
        if (p == page() && waiting != null) {
            viewport.removeView(waiting);
            waiting = null;
        }
    }

    private void attach(Page p) {
        if (p.view.getParent() instanceof ViewGroup)
            ((ViewGroup) p.view.getParent()).removeView(p.view);
        viewport.removeAllViews();
        place(viewport, p.view, MATCH, MATCH, Gravity.CENTER, 0, 0);
        if (!p.painted) loading();
        if (!paused) p.view.onResume();
        status(p);
    }

    @SuppressLint({"SetJavaScriptEnabled", "ObsoleteSdkInt"})
    @SuppressWarnings("deprecation")
    private void start(Page p) {
        if (clearing || p != page() || !allowedDestination(p.start)) return;
        p.problem = 0;
        p.painted = false;
        p.committed = false;
        p.host = pageHost(p.start);
        try {
            PackageInfo engine = WebView.getCurrentWebViewPackage();
            if (engine == null || Integer.parseInt(engine.versionName.split("[.]")[0]) < 96) {
                fail(p, ENGINE);
                return;
            }
            WebView view = new WebView(this);
            p.view = view;
            view.setSaveEnabled(false);
            if (automatic != null || protectedLaunch || portal) {
                view.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
                if (Build.VERSION.SDK_INT >= 29)
                    view.setImportantForContentCapture(
                            View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
            }
            view.setFilterTouchesWhenObscured(true);
            view.setBackgroundColor(WHITE);
            WebSettings s = view.getSettings();
            s.setAllowContentAccess(false);
            s.setAllowFileAccess(false);
            s.setAllowFileAccessFromFileURLs(false);
            s.setAllowUniversalAccessFromFileURLs(false);
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            s.setSafeBrowsingEnabled(true);
            s.setSupportMultipleWindows(false);
            s.setJavaScriptCanOpenWindowsAutomatically(false);
            s.setGeolocationEnabled(false);
            s.setMediaPlaybackRequiresUserGesture(true);
            s.setSaveFormData(false);
            s.setSavePassword(false);
            s.setDomStorageEnabled(true);
            s.setJavaScriptEnabled(true);
            s.setUseWideViewPort(true);
            s.setLoadWithOverviewMode(true);
            s.setBuiltInZoomControls(true);
            s.setDisplayZoomControls(false);
            s.setCacheMode(WebSettings.LOAD_NO_CACHE);
            CookieManager jar = CookieManager.getInstance();
            jar.setAcceptCookie(true);
            jar.setAcceptThirdPartyCookies(view, false);
            view.setWebViewClient(new Client(p));
            view.setWebChromeClient(new Chrome(p));
            view.setDownloadListener(
                    (url, agent, disposition, mime, length) -> {
                        if (loginOnly
                                || signingInMail()
                                || view != p.view
                                || p != page()
                                || p.problem != 0
                                || clearing) return;
                        if (portal) {
                            unsupported();
                            return;
                        }
                        if (!offerFeed(url)) files.download(view, url, disposition, mime, length);
                    });
            attach(p);
            view.loadUrl(p.start);
        } catch (RuntimeException | LinkageError unavailable) {
            fail(p, ENGINE);
        }
    }

    private void navigate(String url) {
        if (clearing || !allowedDestination(url)) return;
        closeSheet();
        Page p = page();
        p.start = url;
        if (p.view == null || p.problem != 0) {
            dispose(p);
            start(p);
        } else p.view.loadUrl(url);
    }

    private void reload() {
        Page p = page();
        if (p.view == null || p.problem != 0) navigate(p.start);
        else p.view.reload();
    }

    private void previous() {
        if (page().view != null && page().view.canGoBack()) page().view.goBack();
    }

    private void next() {
        if (page().view != null && page().view.canGoForward()) page().view.goForward();
    }

    private void back() {
        if (courseVideo.hide()) return;
        if (serverFolder != null && serverFolder.cancel()) return;
        if (clearing) return;
        if (dialog != null) {
            closeSheet();
            return;
        }
        if (covered()
                || loginOnly
                || page().problem != 0
                || page().view == null
                || !page().view.canGoBack()) closePortal();
        else previous();
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        back();
    }

    private void closePortal() {
        if (!clearing) complete(null);
    }

    private boolean offerFeed(String raw) {
        String url = CampusUrls.calendarLink(raw);
        if (!handoff || url.isEmpty()) return false;
        confirm(
                t("Import COOL calendar?", "匯入 COOL 行事曆？"),
                t(
                        "Return to the planner and preview this private calendar before adding"
                                + " events. The feed link won’t be saved.",
                        "返回計畫並預覽要加入的行程。私人行事曆網址不會儲存。"),
                t("Preview calendar", "預覽行事曆"),
                false,
                () -> complete(new Intent().putExtra("feed", url)));
        return true;
    }

    private void complete(Intent result) {
        if (automatic != null) {
            if (result == null) result = new Intent();
            result.putExtra("existingSession", automatic.existingSession());
            automatic.stop();
            result.putExtra("usedSaved", automatic.used());
            result.putExtra("savedFailed", automatic.failed());
        }
        setResult(RESULT_OK, result);
        finish();
    }

    private boolean allowedDestination(String url) {
        if (signingInMail()) return WebmailFolder.resource(url);
        if (directory != null) return directory.accepts(url);
        if (catalog
                && "adfs.ntu.edu.tw".equals(CampusUrls.host(url))
                && java.net.URI.create(url).getRawPath().startsWith("/adfs/")) return true;
        return CampusUrls.destination(url, loginOnly, portal);
    }

    private String pageHost(String url) {
        return directory != null && directory.accepts(url)
                ? PortalRoute.authority(url)
                : CampusUrls.host(url);
    }

    private final class Client extends WebViewClient {
        private final Page p;

        Client(Page owner) {
            p = owner;
        }

        private boolean live(WebView view) {
            return view == p.view && !clearing && !isFinishing() && !isDestroyed();
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
            if (!live(view)) return true;
            String url = req.getUrl().toString();
            if (!req.isForMainFrame()) return !"https".equals(req.getUrl().getScheme());
            if (p == page() && offerFeed(url)) return true;
            String updated = CampusUrls.upgrade(url);
            if (!loginOnly && !portal && !updated.isEmpty()) {
                view.loadUrl(updated);
                return true;
            }
            if (portal && "GET".equals(req.getMethod())) {
                String records = AcademicRecords.service(url);
                if (!records.isEmpty()) {
                    complete(new Intent().putExtra("portalSite", records));
                    return true;
                }
            }
            if (allowedDestination(url)) return false;
            if (p == page()) unsupported();
            return true;
        }

        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
            if (signingInMail() && !WebmailFolder.resource(req.getUrl().toString()))
                return new WebResourceResponse(
                        "text/plain",
                        "utf-8",
                        403,
                        "Blocked",
                        null,
                        new ByteArrayInputStream(new byte[0]));
            // POST form submissions skip shouldOverrideUrlLoading. Check the main request here too.
            if (req.isForMainFrame() && !allowedDestination(req.getUrl().toString())) {
                view.post(
                        () -> {
                            if (live(view)) fail(p, OUTSIDE);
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
        public void onPageStarted(WebView view, String url, Bitmap icon) {
            if (!live(view)) return;
            if (p == page()) courseVideo.hide();
            if (portal && !AcademicRecords.service(url).isEmpty()) {
                view.stopLoading();
                complete(new Intent().putExtra("portalSite", AcademicRecords.service(url)));
                return;
            }
            p.navigation++;
            if (serverFolder != null && current == MAIL) serverFolder.navigating();
            mailForm = false;
            if (automatic != null) automatic.navigation();
            if (!allowedDestination(url)) {
                view.stopLoading();
                fail(p, OUTSIDE);
                return;
            }
            if (signingInMail()
                    || !manual
                            && (covered()
                                    || protectedLaunch && loginOnly
                                    || portal && MyNtuSites.signingIn(url))) protectSignIn();
            p.host = pageHost(url);
            p.committed = false;
            status(p);
        }

        @Override
        public void onPageCommitVisible(WebView view, String url) {
            if (!live(view)) return;
            if (!allowedDestination(url)) {
                fail(p, OUTSIDE);
                return;
            }
            p.host = pageHost(url);
            contentReady(p);
            p.committed = p.host.equals(pageHost(view.getUrl()));
            status(p);
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            if (!live(view) || p.problem != 0) return;
            String actual = pageHost(view.getUrl());
            if (allowedDestination(url) && actual.equals(pageHost(url))) {
                p.host = actual;
                contentReady(p);
                p.committed = view.getCertificate() != null;
                if (!manual
                        && automatic != null
                        && p.committed
                        && url.equals(view.getUrl())
                        && p == page()) {
                    if (webCoolLogin && current == COOL) {
                        String target = getIntent().getStringExtra("url");
                        String path = java.net.URI.create(url).getRawPath();
                        if (CampusUrls.credentialPage(url) || CampusUrls.SSO.equals(url))
                            returningToCool = true;
                        if (!returningToCool
                                && "cool.ntu.edu.tw".equals(actual)
                                && ("/login".equals(path)
                                        || "/login/canvas".equals(path)
                                        || "/login/".equals(path))) {
                            returningToCool = true;
                            view.loadUrl(CampusUrls.SSO);
                            return;
                        }
                        if (returningToCool
                                && CampusUrls.dashboard(url)
                                && !"".equals(CampusUrls.item(target))
                                && !target.equals(url)) {
                            returningToCool = false;
                            webCoolLogin = false;
                            view.loadUrl(target);
                            return;
                        }
                    }
                    if (webMailLogin
                            || loginOnly
                            || MyNtuSites.credentialPage(url)
                            || CampusUrls.credentialPage(url)) view.requestFocus();
                    int navigation = p.navigation;
                    view.post(() -> tryLogin(view, url, navigation));
                }
                if (serverFolder != null
                        && current == MAIL
                        && page() == p
                        && p.committed
                        && url.equals(view.getUrl())) serverFolder.open(view, url);
                if (loginOnly
                        && p.committed
                        && url.equals(view.getUrl())
                        && CampusUrls.dashboard(url)) {
                    finishLogin();
                    return;
                }
                if (p == page() && p.committed && url.equals(view.getUrl())) signedPage(view, url);
            }
            status(p);
        }

        private void tryLogin(WebView view, String url, int navigation) {
            if (!live(view)
                    || p != page()
                    || navigation != p.navigation
                    || !p.committed
                    || !url.equals(view.getUrl())
                    || automatic == null
                    || manual) return;
            if (!covered() || !automatic.pending(url)) {
                automatic.finished(view, url);
                return;
            }
            // On cold start the native window can be focused before Chromium has focused
            // its document. Wait for both, with the native progress deadline still running.
            Runnable retry = () -> tryLogin(view, url, navigation);
            if (!view.hasFocus() && hasWindowFocus()) view.requestFocus();
            if (!canSignIn(view) || !view.hasFocus()) {
                view.postDelayed(retry, 120);
                return;
            }
            try {
                view.evaluateJavascript(
                        DOCUMENT_READY,
                        ready -> {
                            if (!live(view)
                                    || navigation != p.navigation
                                    || !url.equals(view.getUrl())
                                    || !automatic.pending(url)
                                    || manual) return;
                            if ("true".equals(ready) && canSignIn(view))
                                automatic.finished(view, url);
                            else view.postDelayed(retry, 120);
                        });
            } catch (RuntimeException unsupported) {
                signInUnavailable();
            }
        }

        @Override
        public void doUpdateVisitedHistory(WebView view, String url, boolean reload) {
            if (!live(view)) return;
            String actual = pageHost(url);
            if (!allowedDestination(url)) {
                fail(p, OUTSIDE);
                return;
            }
            if (!p.host.equals(actual)) p.committed = false;
            p.host = actual;
            status(p);
        }

        @Override
        public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
            handler.cancel();
            if (live(view) && error != null && pageHost(error.getUrl()).equals(p.host))
                fail(p, CERTIFICATE);
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError error) {
            if (live(view) && req.isForMainFrame() && p.problem == 0)
                fail(p, error.getErrorCode() == ERROR_FAILED_SSL_HANDSHAKE ? CERTIFICATE : NETWORK);
        }

        @Override
        public void onReceivedHttpError(
                WebView view, WebResourceRequest req, WebResourceResponse res) {
            if (live(view)
                    && req.isForMainFrame()
                    && (res.getStatusCode() >= 500 || (catalog && res.getStatusCode() >= 400)))
                fail(p, SERVER);
        }

        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail details) {
            if (view == p.view) {
                dispose(p);
                if (!clearing && !isDestroyed() && !isFinishing()) fail(p, ENGINE);
            }
            return true;
        }
    }

    private final class Chrome extends SignInChrome {
        private final Page p;

        Chrome(Page owner) {
            p = owner;
        }

        @Override
        public void onShowCustomView(View view, CustomViewCallback callback) {
            if (paused
                    || loginOnly
                    || portal
                    || current != COOL
                    || !active(p.view)
                    || !p.committed
                    || !hasWindowFocus()
                    || dialog != null
                    || !CampusUrls.uploadAllowed(p.view.getUrl())
                    || !"cool.ntu.edu.tw".equals(CampusUrls.host(p.view.getUrl()))) {
                callback.onCustomViewHidden();
                return;
            }
            courseVideo.show(view, callback);
        }

        @Override
        public void onHideCustomView() {
            if (p == page()) courseVideo.hide();
        }

        @Override
        public void onProgressChanged(WebView view, int value) {
            if (p.view == view) status(p);
        }

        @Override
        public boolean onConsoleMessage(ConsoleMessage message) {
            return true;
        }

        @Override
        public void onPermissionRequest(PermissionRequest request) {
            request.deny();
        }

        @Override
        public boolean onShowFileChooser(
                WebView view, ValueCallback<Uri[]> response, FileChooserParams params) {
            if (loginOnly || portal || !active(view) || !CampusUrls.uploadAllowed(view.getUrl())) {
                response.onReceiveValue(null);
                return true;
            }
            return files.choose(view, response, params);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused && automatic != null && page() != null) automatic.focus(page().view);
    }

    boolean canSignIn(WebView view) {
        return (loginOnly
                        || portal
                        || webCoolLogin && current == COOL
                        || webMailLogin && current == MAIL && provider == 0)
                && !manual
                && (!protectedLaunch || covered())
                && !paused
                && active(view)
                && page().committed
                && hasWindowFocus()
                && view.isShown()
                && view.isAttachedToWindow()
                && dialog == null;
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        if (!covered()
                && automatic != null
                && event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN)
            automatic.stop();
        return super.dispatchTouchEvent(event);
    }

    boolean active(WebView view) {
        return view != null
                && !isFinishing()
                && !isDestroyed()
                && !clearing
                && page() != null
                && page().view == view
                && page().problem == 0
                && allowedDestination(view.getUrl());
    }

    void unsupported() {
        toast(t("Only supported NTU pages can open here.", "此處僅能開啟支援的臺大網頁。"));
    }

    private void fail(Page p, int cause) {
        if (p == page()) courseVideo.hide();
        if (clearing || isFinishing() || isDestroyed()) return;
        if (automatic != null) automatic.stop();
        if (signingInMail()) {
            webmailDone(WebmailSnapshot.UNAVAILABLE);
            return;
        }
        p.problem = cause;
        p.committed = false;
        if (p == page()) recovery(p);
    }

    private void recovery(Page p) {
        viewport.removeAllViews();
        uncover();
        status(p);
        boolean mail = current == MAIL;
        String glyph = "WifiOff",
                heading = t("Can’t reach NTU", "無法連上臺大服務"),
                why =
                        t(
                                "Check your internet connection, then try again. Your planner is"
                                        + " still available offline.",
                                "請確認網路連線後重試。離線時仍可使用個人計畫。");
        switch (p.problem) {
            case CERTIFICATE:
                glyph = "ShieldAlert";
                heading = t("Connection blocked", "已封鎖連線");
                why =
                        t(
                                "Android couldn’t verify this website’s certificate. Check your"
                                        + " device’s date and network before trying again.",
                                "Android 無法驗證網站憑證。請確認裝置的日期與網路連線後再試。");
                break;
            case ENGINE:
                glyph = "PanelsTopLeft";
                heading = t("WebView unavailable", "WebView 無法使用");
                why =
                        t(
                                "Update Android System WebView or Chrome on this phone, then retry."
                                        + " Your native planner and mailbox work without WebView.",
                                "請更新手機上的 Android System WebView 或 Chrome，再重新嘗試。原生計畫和信箱不需要"
                                        + " WebView。");
                break;
            case OUTSIDE:
                glyph = "ShieldAlert";
                heading = t("Page outside NTU services", "不支援的外部網頁");
                why =
                        t(
                                "This link isn’t part of a supported sign-in or service. No"
                                        + " external browser was opened.",
                                "此連結不屬於支援的登入頁或服務，未開啟外部瀏覽器。");
                break;
            case SERVER:
                glyph = "CircleAlert";
                heading = t("Service unavailable", "服務暫時無法使用");
                why =
                        t(
                                "The university service reported a problem. Please try again"
                                        + " later.",
                                "校方服務發生問題，請稍後重試。");
                break;
        }
        ScrollView scroll =
                place(viewport, new ScrollView(this), MATCH, MATCH, Gravity.CENTER, 0, 0);
        scroll.setFillViewport(true);
        LinearLayout content = pad(column(), Math.max(22, (width() - 450) / 2), 23);
        content.setGravity(Gravity.CENTER);
        scroll.addView(content, new FrameLayout.LayoutParams(MATCH, WRAP));
        add(content, round(pad(icon(glyph, BLUE), 15, 15), LIGHT, 20, 0), 60, 60);
        space(content, 17);
        TextView title = add(content, title(heading, 21));
        title.setGravity(Gravity.CENTER);
        space(content, 10);
        TextView desc = add(content, note(why));
        desc.setGravity(Gravity.CENTER);
        space(content, 20);
        add(content, button(t("Try again", "重試"), true, this::reload));
        if (catalog) {
            space(content, 9);
            add(
                    content,
                    button(
                            t("Open classic catalog", "開啟原臺大課程網"),
                            false,
                            () -> complete(new Intent().putExtra("portalSite", "classic"))));
        }
        if (handoff && (mail || p.problem == ENGINE)) {
            space(content, 8);
            add(
                    content,
                    button(
                            t("Open native mail", "使用原生信箱"),
                            false,
                            () -> complete(new Intent().putExtra("nativeMail", true))));
        }
        space(content, 9);
        add(
                content,
                linkButton(
                        portal ? t("Close myNTU", "關閉 myNTU") : t("Back to planner", "返回個人計畫"),
                        this::closePortal));
    }

    private void shortcut(LinearLayout list, String icon, String name, String url) {
        menu(list, icon, name, () -> navigate(url));
    }

    // Only a native service tap can request another myNTU destination with the current
    // settings. Never forward a URL or a redirect supplied by a webpage to the planner.
    private void portalLink(LinearLayout list, String icon, MyNtuSites.Site site) {
        menu(
                list,
                icon,
                site.label(zh),
                () -> complete(new Intent().putExtra("portalSite", site.id)));
    }

    private void shortcuts() {
        boolean mail = current == MAIL;
        LinearLayout inner = sheet(portal ? "myNTU" : mail ? "NTU Webmail" : "NTU COOL");
        LinearLayout links = add(inner, card());
        if (portal) {
            MyNtuOptions picks =
                    new MyNtuOptions(
                            getIntent().getStringExtra("portalFavorites"),
                            null,
                            null,
                            true,
                            getIntent().getStringExtra("portalServices"));
            if (picks.services.contains(MyNtuSites.find("portal")))
                portalLink(links, "University", MyNtuSites.find("portal"));
            for (MyNtuSites.Site site : picks.favorites) portalLink(links, "Star", site);
            for (MyNtuSites.Site site : picks.others()) portalLink(links, site.icon, site);
        } else if (mail) {
            shortcut(links, "Mail", t("Student Webmail", "學號信箱"), CampusUrls.STUDENT);
            shortcut(links, "User", t("Hospital staff & alumni", "醫院員工與非學號校友"), CampusUrls.OTHER);
            shortcut(links, "Inbox", "NTU Exchange", CampusUrls.EXCHANGE);
            shortcut(links, "CircleHelp", t("Mail help", "信箱說明"), CampusUrls.MAIL_HELP);
            if (handoff)
                menu(
                        links,
                        "MailOpen",
                        t("Native inbox", "原生收件匣"),
                        () -> complete(new Intent().putExtra("nativeMail", true)));
        } else {
            shortcut(links, "LogIn", t("Sign in with NTU ID", "使用臺大帳號登入"), CampusUrls.SSO);
            shortcut(links, "House", t("Dashboard", "儀表板"), CampusUrls.COOL);
            shortcut(links, "BookOpen", t("My courses", "我的課程"), CampusUrls.COOL + "courses");
            shortcut(links, "CalendarDays", t("Calendar", "行事曆"), CampusUrls.COOL + "calendar");
            shortcut(
                    links,
                    "Mail",
                    t("COOL messages", "COOL 訊息"),
                    CampusUrls.COOL + "conversations");
            shortcut(links, "GraduationCap", t("Grades", "成績"), CampusUrls.COOL + "grades");
        }
    }

    private void menu() {
        Page p = page();
        LinearLayout panel = sheet(portal ? "myNTU" : t("University services", "校園服務"));
        LinearLayout links = add(panel, card());
        if (handoff && active(p.view) && p.committed) {
            String item = CampusUrls.item(p.view.getUrl());
            if (!item.isEmpty()) {
                boolean task = CampusUrls.task(item);
                String title = p.view.getTitle();
                String label =
                        title == null ? "" : title.replaceAll("[\\p{Cntrl}\\p{Cf}]", " ").trim();
                if (!task && !item.equals(p.view.getUrl().split("[?#]", 2)[0].replaceAll("/$", "")))
                    label = "";
                final String suggested = label.length() > 180 ? label.substring(0, 180) : label;
                menu(
                        links,
                        task ? "ListChecks" : "BookMarked",
                        task ? t("Add to tasks", "加入待辦") : t("Save this course", "儲存此課程"),
                        t("Review in your personal planner", "在個人計畫中確認"),
                        () ->
                                complete(
                                        new Intent()
                                                .putExtra("item", item)
                                                .putExtra("name", suggested)));
            }
        }
        if (catalog) portalLink(links, "BookOpen", MyNtuSites.find("classic"));
        menu(links, "PanelsTopLeft", t("Shortcuts", "常用功能"), this::shortcuts);
        if (portal)
            menu(
                    links,
                    "LogIn",
                    t("Sign in with NTU ID", "使用臺大帳號登入"),
                    () -> complete(new Intent().putExtra("portalSignIn", true)));
        else if (current == COOL)
            shortcut(links, "LogIn", t("Sign in with NTU ID", "使用臺大帳號登入"), CampusUrls.SSO);
        if (handoff)
            menu(
                    links,
                    "MailOpen",
                    t("Native inbox", "原生收件匣"),
                    () -> complete(new Intent().putExtra("nativeMail", true)));
        menu(
                links,
                "LogOut",
                t("Clear web sign-ins", "清除網頁登入紀錄"),
                () ->
                        confirm(
                                t("Clear web sign-ins?", "清除網頁登入紀錄？"),
                                t(
                                        "Close NTU pages and disable COOL and myNTU auto-login."
                                            + " Saved courses and native Mail stay on this phone. A"
                                            + " login used by Mail stays saved.",
                                        "清除網頁登入紀錄，停用 COOL 與 myNTU 自動登入。保留已儲存的課程、原生信箱及信箱使用的帳密。"),
                                t("Clear web sign-ins", "清除網頁登入紀錄"),
                                true,
                                this::clearSessions));
        menu(links, "X", t("Close services", "關閉校園服務"), this::closePortal);
        space(panel, 14);
        add(
                panel,
                note(
                        t(
                                "NTU handles website sign-in. Check the domain above each page"
                                        + " before entering your account information.",
                                "網站登入由臺大處理。輸入帳號資訊前，請確認頁面上方的網域名稱。")));
    }

    private WebView cleaner;

    private void clearSessions() {
        if (clearing) return;
        clearing = true;
        CoolProvider.endSession();
        getSharedPreferences("academic", 0).edit().clear().apply();
        closeSheet();
        files.cancel();
        for (Page p : pages) if (p != null) dispose(p);
        shell.removeAllViews();
        TextView loading =
                place(
                        shell,
                        text(t("Clearing sign-ins…", "正在清除登入紀錄…"), 16, 620, INK),
                        MATCH,
                        WRAP,
                        Gravity.CENTER,
                        0,
                        0);
        loading.setGravity(Gravity.CENTER);
        try {
            cleaner = new WebView(this);
            cleaner.clearHistory();
            cleaner.clearFormData();
            cleaner.clearSslPreferences();
            cleaner.clearCache(true);
            WebViewDatabase.getInstance(this).clearHttpAuthUsernamePassword();
            if (Build.VERSION.SDK_INT >= 28) WebStorage.getInstance().deleteAllData();
            else
                WebStorage.getInstance()
                        .getOrigins(
                                origins -> {
                                    if (origins != null)
                                        for (Object origin : origins.keySet())
                                            if (origin instanceof String
                                                    && CampusUrls.storageOrigin((String) origin))
                                                WebStorage.getInstance()
                                                        .deleteOrigin((String) origin);
                                });
            CookieManager jar = CookieManager.getInstance();
            jar.removeAllCookies(
                    done -> {
                        jar.flush();
                        if (!isFinishing() && !isDestroyed())
                            complete(new Intent().putExtra("cleared", true));
                    });
        } catch (RuntimeException | LinkageError unavailable) {
            // The native caller distinguishes an interrupted clear from a confirmed one.
            finish();
        }
    }

    private void dispose(Page p) {
        if (p == page()) courseVideo.hide();
        WebView view = p.view;
        if (view == null) return;
        p.view = null;
        files.detach(view);
        if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
        view.destroy();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putInt("tab", current);
        // Never serialize a page, form, history item or SSO redirect into activity state.
        super.onSaveInstanceState(state);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        files.result(request, result, data);
    }

    @Override
    protected void onPause() {
        paused = true;
        courseVideo.hide();
        if (automatic != null) automatic.stop();
        Page p = page();
        if (p != null && p.view != null && p.problem == 0) {
            if (covered()
                    && (mailForm || portal && p.committed && MyNtuSites.signingIn(p.view.getUrl())))
                signInUnavailable();
            if (p.view != null) p.view.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        paused = false;
        if (page() != null && page().view != null && page().problem == 0) page().view.onResume();
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if (!clearing && page() != null) tabs();
        if (dialog != null
                && dialog.getWindow() != null
                && dialog.getWindow().getAttributes().height != MATCH)
            dialog.getWindow().setLayout(width() < 590 ? MATCH : dp(510), WRAP);
    }

    @Override
    protected void onDestroy() {
        closeSheet();
        if (automatic != null) automatic.stop();
        if (serverFolder != null) serverFolder.cancel();
        if (files != null) files.close();
        for (Page p : pages) if (p != null) dispose(p);
        if (cleaner != null) cleaner.destroy();
        super.onDestroy();
    }
}
