package app.ntucool.companion;

import static app.ntucool.companion.Design.*;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.window.OnBackInvokedDispatcher;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The student-facing academic screens. All state, including retry, section selection and empty
 * results, is presented by Android. Only a university verification form can be shown.
 */
public final class AcademicActivity extends SignInHost {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private String kind, selected;
    private boolean chinese, paused, started, manual, setup;
    private int sequence;
    private FrameLayout viewport;
    private ScrollView scroll;
    private LinearLayout body, signIn;

    private AcademicReader reader;
    private final AcademicLogin login = new AcademicLogin();
    private CoolSignIn automatic;
    private AcademicHttp http;
    private AcademicHtml standby;
    private String slot = "";

    static Intent intent(StudentActivity a, MyNtuSites.Site site) {
        Intent start =
                new Intent(a, AcademicActivity.class)
                        .putExtra("service", site.id)
                        .putExtra("zh", a.zh)
                        .putExtra("lang", a.myNtu.options().chinese(a.zh))
                        .putExtra("connected", a.sync.exists())
                        .putExtra("portalSlot", a.sync.saved.portalSlot());
        if ("grades".equals(site.id) && a.sync.active()) {
            java.util.ArrayList<String> courses = new java.util.ArrayList<>();
            for (org.json.JSONObject course : a.board.rows(StudentActivity.COURSES, null)) {
                if (course.optJSONObject("coolSync") == null) continue;
                String title = a.label(course),
                        id = Board.str(course, "id"),
                        code = Board.str(course, "code");
                if (title.isEmpty()
                        || title.length() > 240
                        || id.length() > 200
                        || code.length() > 90) continue;
                courses.add(id);
                courses.add(title);
                courses.add(code);
                if (courses.size() >= 120) break;
            }
            if (!courses.isEmpty()) start.putStringArrayListExtra("plannerCourses", courses);
        }
        return start;
    }

    private String entry() {
        return MyNtuSites.find(kind).url(chinese);
    }

    private boolean portfolio() {
        return "portfolio".equals(kind);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        kind = getIntent().getStringExtra("service");
        if (!"grades".equals(kind) && !"portfolio".equals(kind)) {
            finish();
            return;
        }
        zh = getIntent().getBooleanExtra("zh", false);
        chinese = getIntent().getBooleanExtra("lang", zh);
        String stored = getIntent().getStringExtra("portalSlot");
        if (state == null && stored != null) slot = stored;
        setupWindow();
        setResult(Activity.RESULT_OK);
        if (Build.VERSION.SDK_INT >= 33)
            getOnBackInvokedDispatcher()
                    .registerOnBackInvokedCallback(
                            OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
        LinearLayout base = place(shell, column(), MATCH, MATCH, Gravity.CENTER, 0, 0);
        LinearLayout top = add(base, pad(row(), 4, 4));
        add(top, tool("ArrowLeft", t("Back", "返回"), INK, 21, 46, this::back), 46, 46);
        TextView serviceName = fill(top, title(MyNtuSites.find(kind).label(zh), 18));
        serviceName.setGravity(Gravity.CENTER);
        add(
                top,
                tool("RefreshCw", t("Refresh", "重新整理"), BLUE, 20, 46, () -> load(entry())),
                46,
                46);
        rule(base);
        viewport = add(base, new FrameLayout(this), MATCH, 0, 1);
        viewport.setBackgroundColor(bg(FAINT));
        scroll = place(viewport, new ScrollView(this), MATCH, MATCH, Gravity.CENTER, 0, 0);
        scroll.setFillViewport(true);
        scroll.setSaveEnabled(false);
        int pad = Math.max(gutter(), (width() - 720) / 2);
        body = pad(column(), pad, 15, pad, 26);
        scroll.addView(body, new FrameLayout.LayoutParams(MATCH, WRAP));
        if (!slot.isEmpty()
                || getIntent().getBooleanExtra("connected", false)
                || getSharedPreferences("academic", 0).getBoolean("session", false)) {
            protect();
            load(entry());
        } else connect();
    }

    private void protect() {
        if (Build.VERSION.SDK_INT >= 29)
            shell.setImportantForContentCapture(
                    View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
    }

    private void heading() {
        body.removeAllViews();
        scroll.scrollTo(0, 0);
        LinearLayout row = add(body, row());
        add(
                row,
                round(
                        pad(icon(portfolio() ? "BookMarked" : "GraduationCap", BLUE), 11, 11),
                        LIGHT,
                        14,
                        LINE),
                45,
                45);
        space(row, 12);
        LinearLayout text = fill(row, column());
        add(text, title(t("Academic records", "教務紀錄"), 18));
        space(text, 2);
        add(text, text(t("Office of Academic Affairs", "國立臺灣大學教務處"), 13, 550, MUTED));
        space(body, 17);
    }

    private void connect() {
        heading();
        LinearLayout list = add(body, card());
        String[] icons =
                portfolio()
                        ? new String[] {"ChartNoAxesColumn", "BookOpen", "CalendarDays"}
                        : new String[] {"GraduationCap", "ChartNoAxesColumn", "BookOpen"};
        String[] names =
                portfolio()
                        ? new String[] {
                            t("Degree progress", "修課進度"),
                            t("Learning history", "學習歷程"),
                            t("Activities", "活動紀錄")
                        }
                        : new String[] {
                            t("Semester GPA", "學期平均績點"),
                            t("Department rank", "系排名"),
                            t("Courses and credits", "課程及學分")
                        };
        for (int i = 0; i < names.length; i++) {
            if (i > 0) rule(list);
            LinearLayout r = add(list, pad(row(), 15, 16));
            add(r, icon(icons[i], BLUE), 20, 20);
            space(r, 12);
            fill(r, text(names[i], 15, 650, INK));
            add(r, icon("LockKeyhole", MUTED), 16, 16);
        }
        space(body, 21);
        add(
                body,
                note(
                        t(
                                "Connect your NTU ID to see the records NTU has released for your"
                                        + " account.",
                                "連結臺大帳號，即可查看校方已公布的個人紀錄。")));
        space(body, 15);
        add(body, button(t("Use one NTU login", "使用同一組臺大帳密"), true, this::settings));
        space(body, 8);
        add(
                body,
                button(
                        t("Continue to NTU sign-in", "前往臺大登入"),
                        false,
                        () -> {
                            manual = true;
                            load(entry());
                        }));
    }

    private void settings() {
        setup = true;
        finish();
    }

    private void loading() {
        hideForm();
        heading();
        LinearLayout row = add(body, pad(card(), 20, 26));
        row.setGravity(Gravity.CENTER);
        add(row, new ProgressBar(this), 32, 32);
        space(row, 13);
        fit(
                row,
                text(
                        portfolio()
                                ? t("Loading ePortfolio…", "正在載入學習歷程…")
                                : t("Loading grades and rank…", "正在載入成績與名次…"),
                        15,
                        660,
                        INK));
        space(row, 8);
        TextView hint = add(row, note(t("Connecting to myNTU", "連線至 myNTU")));
        hint.setGravity(Gravity.CENTER);
    }

    private void load(String url) {
        protect();
        closeSheet();
        cancel();
        started = true;
        selected = url;
        int request = sequence;
        loading();
        AcademicHttp next =
                new AcademicHttp(
                        new AcademicHttp.Cookies() {
                            public String cookie(String address) {
                                return CookieManager.getInstance().getCookie(address);
                            }

                            public void save(String address, String value) {
                                CookieManager.getInstance().setCookie(address, value);
                            }
                        });
        http = next;
        worker.execute(
                () -> {
                    try {
                        String reportUrl =
                                portfolio() && entry().equals(url) ? url + "basic-info" : url;
                        AcademicHtml result = next.read(kind, reportUrl, chinese);
                        runOnUiThread(
                                () -> {
                                    if (!current(request)) return;
                                    if (result != null
                                            && !result.interactive
                                            && !result.records.groups.isEmpty()) showStatic(result);
                                    else {
                                        standby = result;
                                        sync(
                                                portfolio() && result != null && result.interactive
                                                        ? result.address
                                                        : url);
                                    }
                                });
                    } catch (Exception | LinkageError e) {
                        runOnUiThread(
                                () -> {
                                    if (current(request)) sync(url);
                                });
                    }
                });
    }

    private boolean current(int request) {
        return request == sequence && !isDestroyed() && !isFinishing();
    }

    private void showStatic(AcademicHtml report) {
        show(report.records, i -> load(report.destinations.get(i)));
    }

    private void sync(String url) {
        reader = new AcademicReader(this, kind);
        reader.start(url);
    }

    void show(AcademicRecords data, java.util.function.IntConsumer action) {
        if (data == null || !kind.equals(data.kind)) {
            problem(true);
            return;
        }
        standby = null;
        getSharedPreferences("academic", 0).edit().putBoolean("session", true).apply();
        hideForm();
        heading();
        if (!entry().equals(selected) || reader != null && reader.nested()) {
            add(body, linkButton(t("Back to overview", "回到總覽"), () -> load(entry())));
            space(body, 7);
        }
        new AcademicPanel(this, body, data, action);
        space(body, 14);
        if (!portfolio())
            add(
                    body,
                    text(
                            t("Unavailable grades are left out of calculations.", "尚無成績的科目不列入計算。"),
                            12,
                            520,
                            MUTED));
        missing(data);
    }

    private void missing(AcademicRecords records) {
        if (portfolio()) return;
        java.util.ArrayList<String> courses = getIntent().getStringArrayListExtra("plannerCourses");
        if (courses == null || courses.isEmpty()) return;
        java.util.Set<String> listed =
                records == null ? java.util.Collections.emptySet() : records.listedCourses();
        LinearLayout rows = null;
        for (int i = 0; i + 2 < courses.size(); i += 3) {
            String id = courses.get(i), name = courses.get(i + 1), code = courses.get(i + 2);
            if (AcademicRecords.listed(listed, name, code)) continue;
            if (rows == null) {
                space(body, 18);
                add(body, title(t("COOL courses", "COOL 課程"), 17));
                space(body, 6);
                add(
                        body,
                        note(
                                t(
                                        "No matching entry in this NTU report. Tap a course to"
                                                + " check assignments or estimate a grade on this"
                                                + " phone.",
                                        "此份校方報表中找不到對應紀錄。點選課程可查看作業或在手機上試算成績。")));
                space(body, 10);
                rows = add(body, card());
            }
            menu(
                    rows,
                    "BookOpen",
                    Board.displayTitle(name, zh),
                    t("Official grade unavailable", "無可用的校方成績"),
                    () -> {
                        setResult(
                                RESULT_OK,
                                new Intent()
                                        .putExtra("gradeCourse", id)
                                        .putExtra("savedFailed", failedLogin()));
                        super.finish();
                    });
        }
    }

    void problem(boolean unsupported) {
        if (isFinishing() || isDestroyed()) return;
        AcademicHtml report = standby;
        cancel();
        if (report != null) {
            showStatic(report);
            return;
        }
        heading();
        LinearLayout panel = add(body, pad(card(), 17, 19));
        add(
                panel,
                title(
                        unsupported
                                ? t("No records to display", "尚無可顯示的資料")
                                : t("Couldn’t load records", "無法載入紀錄"),
                        18));
        space(panel, 9);
        add(
                panel,
                note(
                        unsupported
                                ? t(
                                        "NTU may not have published this report yet, or the layout"
                                                + " may have changed.",
                                        "校方可能尚未公布資料，或資料格式已變更。")
                                : t(
                                        "Check your connection and try again. You can manage your"
                                                + " myNTU login in Auto-login.",
                                        "請檢查網路後重試，也可以在自動登入設定管理 myNTU 帳密。")));
        space(panel, 16);
        add(panel, button(t("Try again", "重試"), true, () -> load(entry())));
        add(panel, linkButton(t("Auto-login settings", "自動登入設定"), this::settings));
        missing(null);
    }

    void showForm(WebView view, String url) {
        if (!active(view) || !AcademicReader.authentication(url)) return;
        if (slot.isEmpty() && !manual) {
            cancel();
            connect();
            missing(null);
            return;
        }
        if (signIn != null && view.getParent() == signIn) return;
        protect();
        hideForm();
        signIn = place(viewport, column(), MATCH, MATCH, Gravity.CENTER, 0, 0);
        signIn.setBackgroundColor(bg(WHITE));
        LinearLayout banner = add(signIn, pad(row(), 16, 10));
        add(banner, icon("LockKeyhole", GREEN), 16, 16);
        space(banner, 8);
        fill(banner, text(CampusUrls.host(url), 13, 650, INK));
        add(signIn, view, MATCH, 0, 1);
        scroll.setVisibility(View.GONE);
        if (!manual)
            checking(
                    "myNTU",
                    t("Checking your NTU session for academic records.", "正在確認教務紀錄所需的臺大登入狀態。"),
                    this::back);
        view.setVisibility(View.VISIBLE);
        view.setFocusableInTouchMode(true);
        view.requestFocus();
        if (manual) return;
        if (automatic != null) {
            // Observe a rejected submission without opening a second channel.
            automatic.finished(view, url);
            signInUnavailable();
            return;
        }
        int token = login.attach();
        if (paused || !login.waiting(token, url, 0)) {
            signInUnavailable();
            return;
        }
        long start = SystemClock.elapsedRealtime();
        view.post(() -> whenReady(view, url, token, start));
    }

    private void whenReady(WebView view, String url, int token, long start) {
        if (!active(view)
                || signIn == null
                || view.getParent() != signIn
                || paused
                || !url.equals(view.getUrl())) return;
        if (!login.waiting(token, url, SystemClock.elapsedRealtime() - start)) {
            if (SystemClock.elapsedRealtime() - start >= AcademicLogin.WAIT_MS) signInUnavailable();
            return;
        }
        Runnable retry = () -> whenReady(view, url, token, start);
        if (!view.hasFocus() && hasWindowFocus() && dialog == null && view.isShown()) {
            view.requestFocus();
        }
        if (!canSignIn(view)) {
            view.postDelayed(retry, 120);
            return;
        }
        // Android can attach the form before Chromium observes its visibility.
        // This probe reads no fields. The adapter separately verifies the exact credential form.
        try {
            view.evaluateJavascript(
                    DOCUMENT_READY,
                    ready -> {
                        if (!active(view)
                                || signIn == null
                                || view.getParent() != signIn
                                || !url.equals(view.getUrl())) return;
                        long elapsed = SystemClock.elapsedRealtime() - start;
                        if (login.claim(
                                token, url, elapsed, canSignIn(view), "true".equals(ready))) {
                            automatic = new CoolSignIn(this, slot, true);
                            automatic.finished(view, url);
                        } else if (login.waiting(token, url, elapsed)) {
                            view.postDelayed(retry, 120);
                        } else if (elapsed >= AcademicLogin.WAIT_MS) signInUnavailable();
                    });
        } catch (RuntimeException unavailable) {
            signInUnavailable();
        }
    }

    @Override
    void signInUnavailable() {
        if (!covered() || signIn == null || reader == null) return;
        stopLogin();
        WebView form = reader.view();
        if (!active(form)) return;
        String url = form.getUrl();
        if (!AcademicReader.authentication(url) || form.getCertificate() == null) {
            problem(false);
            return;
        }
        offerManual(
                CampusUrls.host(url),
                () -> {
                    if (!active(form)
                            || !url.equals(form.getUrl())
                            || form.getCertificate() == null
                            || paused) return;
                    manual = true;
                    // A stalled submit may have populated the password box. Start clean in that
                    // case.
                    if (automatic != null && automatic.submittedHere()) load(entry());
                    else {
                        uncover();
                        form.requestFocus();
                    }
                });
    }

    void hideForm() {
        login.detach();
        if (signIn == null) return;
        signIn.removeAllViews();
        viewport.removeView(signIn);
        signIn = null;
        scroll.setVisibility(View.VISIBLE);
        uncover();
    }

    void changing() {
        if (automatic != null) automatic.navigation();
        loading();
    }

    boolean using(AcademicReader source) {
        return reader == source;
    }

    @Override
    boolean active(WebView view) {
        return reader != null && reader.owns(view) && !isFinishing() && !isDestroyed();
    }

    @Override
    boolean canSignIn(WebView view) {
        return active(view)
                && signIn != null
                && !paused
                && hasWindowFocus()
                && dialog == null
                && view.isAttachedToWindow()
                && view.isShown()
                && view.hasFocus()
                && view.getWidth() > 0
                && view.getHeight() > 0
                && view.getCertificate() != null
                && MyNtuSites.credentialPage(view.getUrl());
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused && automatic != null && reader != null) automatic.focus(reader.view());
    }

    private void stopLogin() {
        if (signIn != null) login.interrupt();
        if (automatic != null) automatic.stop();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (!covered() && e.getActionMasked() == MotionEvent.ACTION_DOWN) stopLogin();
        return super.dispatchTouchEvent(e);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (!covered() && e.getAction() == KeyEvent.ACTION_DOWN) stopLogin();
        return super.dispatchKeyEvent(e);
    }

    private boolean failedLogin() {
        return automatic != null && automatic.failed();
    }

    private void cancel() {
        sequence++;
        standby = null;
        if (http != null) {
            http.cancel();
            http = null;
        }
        stopLogin();
        hideForm();
        if (reader != null) reader.close();
        reader = null;
    }

    private void back() {
        if (dialog != null) {
            closeSheet();
            return;
        }
        if (started
                && signIn == null
                && ((!entry().equals(selected)) || reader != null && reader.nested())) {
            load(entry());
            return;
        }
        finish();
    }

    @Override
    public void finish() {
        if (setup || failedLogin())
            setResult(
                    RESULT_OK,
                    new Intent()
                            .putExtra("academicSetup", setup)
                            .putExtra("savedFailed", failedLogin()));
        super.finish();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        back();
    }

    @Override
    protected void onPause() {
        paused = true;
        if (covered()) signInUnavailable();
        else stopLogin();
        if (reader != null) reader.pause();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        paused = false;
        if (reader != null) reader.resume();
    }

    @Override
    protected void onDestroy() {
        closeSheet();
        cancel();
        worker.shutdownNow();
        super.onDestroy();
    }
}
