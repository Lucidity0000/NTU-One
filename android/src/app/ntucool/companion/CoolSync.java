package app.ntucool.companion;

import static app.ntucool.companion.Board.*;
import static app.ntucool.companion.Design.*;
import static app.ntucool.companion.StudentActivity.*;

import android.app.Activity;
import android.content.Intent;
import android.os.SystemClock;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ProgressBar;

import org.json.JSONObject;

import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A locally editable, offline snapshot that never replaces a personal or demo planner. */
final class CoolSync {
    static final String SCHOOL = "school";
    private static final int LOGIN = 834;
    private final StudentActivity a;
    final SavedCool saved;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final String AUTO = "autoCool", NEEDS_LOGIN = "coolNeedsLogin";
    private final ForegroundLogin visit = new ForegroundLogin();
    private int sequence;
    private boolean automatic, usedSavedLogin, renewing;
    private long started;
    private String lastFailure = "";
    private final GradeRefresh grades = new GradeRefresh();
    private String lastGradeCourse = "", gradeStatus = "", readingGrades = "";
    private boolean foreground;
    private boolean running;
    private ProgressBar progress;

    CoolSync(StudentActivity student) {
        a = student;
        saved = new SavedCool(student);
    }

    private String t(String en, String tw) {
        return a.t(en, tw);
    }

    boolean exists() {
        return a.prefs.contains("coolOwner") && a.prefs.contains(SCHOOL);
    }

    boolean active() {
        return !a.demo && a.connected && exists();
    }

    String name() {
        return a.prefs.getString("coolName", "");
    }

    boolean busy() {
        return running;
    }

    boolean enabled() {
        return a.prefs.getBoolean(AUTO, false);
    }

    boolean needsLogin() {
        return a.prefs.getBoolean(NEEDS_LOGIN, false);
    }

    void setEnabled(boolean on) {
        android.content.SharedPreferences.Editor edit = a.prefs.edit().putBoolean(AUTO, on);
        if (on) edit.remove(NEEDS_LOGIN);
        edit.apply();
        if (!on) {
            saved.forgetIfUnused();
            if (automatic && running) cancel();
        }
        if (on) visit.request();
        else visit.consumed();
    }

    void option(LinearLayout panel) {
        if (saved.stored()) {
            a.menu(
                    a.add(panel, a.card()),
                    "LockKeyhole",
                    t("Manage NTU login", "管理臺大帳密"),
                    t("COOL, native Mail and myNTU", "COOL、原生信箱及 myNTU"),
                    a.campus::autoLogin);
            return;
        }
        saved.intro(panel);
        a.space(panel, 10);
        CheckBox box =
                a.loginCheck(panel, t("Refresh COOL on startup", "啟動時更新 COOL"), enabled(), BLUE);
        box.setOnCheckedChangeListener((v, checked) -> setEnabled(checked));
    }

    void resume() {
        foreground = true;
        visit.resume(SystemClock.elapsedRealtime());
        autoRefresh();
    }

    void pause() {
        foreground = false;
        saved.pause();
        visit.pause(SystemClock.elapsedRealtime());
    }

    private String selectedCourse() {
        if (!active() || a.localReadError) return "";
        String key =
                GRADES.equals(a.page)
                        ? a.courseFilter
                        : SINGLE.equals(a.page) && GRADES.equals(a.filter) ? a.courseId : "";
        if (key.isEmpty()) return "";
        return GradeRefresh.scope(a.board.find(COURSES, key));
    }

    String gradeMessage(String course) {
        return !course.isEmpty() && course.equals(lastGradeCourse) ? gradeStatus : "";
    }

    void autoRefresh() {
        // Opening a connected gradebook is an explicit request for this course, even
        // when a complete global snapshot was just cached. Never run from a dialog.
        String cid = selectedCourse();
        if (!cid.isEmpty()
                && !running
                && !renewing
                && foreground
                && !needsLogin()
                && !a.isFinishing()
                && !a.isDestroyed()
                && a.hasWindowFocus()
                && a.dialog == null
                && grades.due(
                        a.prefs.getString("coolOwner", ""), cid, SystemClock.elapsedRealtime())) {
            run(false, true, cid);
            return;
        }
        if (visit.claim(
                active() && !a.localReadError,
                ForegroundLogin.allowed(enabled(), needsLogin(), saved.available()),
                !running
                        && !a.isFinishing()
                        && !a.isDestroyed()
                        && a.hasWindowFocus()
                        && a.dialog == null
                        && !MAIL.equals(a.page)
                        && !SETTINGS.equals(a.page)
                        && !MORE.equals(a.page))) {
            if (needsLogin()) renew();
            else if (!ForegroundLogin.fresh(
                    a.prefs.getLong("coolFreshAt", 0L),
                    System.currentTimeMillis(),
                    a.prefs.getBoolean("coolPartial", false))) run(false, true);
        }
    }

    private void renew() {
        String slot = saved.slot();
        if (slot.isEmpty()) return;
        login(slot);
        renewing = true;
    }

    String stamp() {
        if (needsLogin()) {
            if (!saved.available()) return t("Sign in again to update", "請重新登入以更新");
            return renewing || running
                    ? t("Renewing NTU session", "正在更新臺大登入狀態")
                    : t("Session expired · Tap refresh", "登入已過期 · 點選更新");
        }
        if (!lastFailure.isEmpty()) return lastFailure;
        String when = a.prefs.getString("coolWhen", "");
        if (when.isEmpty()) return "NTU COOL";
        String status =
                a.prefs.getBoolean("coolPartial", false)
                        ? t("Partial update", "部分更新")
                        : t("Updated", "已更新");
        return status + " " + (day(when).equals(a.today().toString()) ? clock(when) : a.due(when));
    }

    void progress(LinearLayout parent) {
        progress =
                a.add(
                        parent,
                        new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal),
                        MATCH,
                        3);
        progress.setIndeterminate(true);
        progress.setVisibility(running ? View.VISIBLE : View.GONE);
    }

    void account() {
        if (!exists()) {
            connect();
            return;
        }
        if (!active()) {
            switchToSchool();
            return;
        }
        LinearLayout p = a.sheet("NTU COOL");
        a.add(p, a.title(a.who(), 20));
        a.space(p, 5);
        a.add(p, a.note(stamp()));
        if (a.prefs.getBoolean("coolPartial", false)) {
            a.space(p, 6);
            a.add(
                    p,
                    a.note(
                            t(
                                    "Some course data was unavailable. Refresh again later or check"
                                            + " the university site.",
                                    "部分課程資料暫時無法取得，請稍後重新整理或查看校方網頁。")));
        }
        a.space(p, 10);
        option(p);
        a.space(p, 14);
        a.add(
                p,
                a.button(
                        needsLogin()
                                ? t("Sign in again", "重新登入")
                                : t("Refresh from COOL", "從 COOL 更新"),
                        true,
                        this::refresh));
        a.space(p, 10);
        LinearLayout list = a.add(p, a.card());
        a.menu(
                list,
                "Globe",
                t("Open NTU COOL website", "開啟 NTU COOL 網頁"),
                () -> a.university(CampusUrls.COOL));
        a.menu(list, "User", t("Use personal planner", "使用個人計畫"), () -> a.workspace(false));
        a.menu(list, "LogOut", t("Clear sign-ins", "清除登入紀錄"), a.campus::clear);
        a.space(p, 13);
        a.add(
                p,
                a.note(
                        t(
                                "Your courses are available offline. Changes here stay on this"
                                        + " phone. Submit work on NTU COOL.",
                                "課程可以離線查看。在這裡的變更僅保存在本機，作業請至 NTU COOL 繳交。")));
    }

    private void switchToSchool() {
        a.resetTabs();
        a.demo = false;
        a.connected = true;
        a.prefs.edit().putBoolean("demo", false).putBoolean("connected", true).apply();
        a.load();
        visit.request();
        NextWidget.changed(a);
        a.go(HOME);
    }

    void connect() {
        if (running) return;
        if (exists()) {
            account();
            return;
        }
        LinearLayout p = a.sheet(t("Connect NTU COOL", "連結 NTU COOL"));
        a.add(
                p,
                a.note(
                        t(
                                "Sign in once on this phone or use NTU’s sign-in page for this"
                                        + " session.",
                                "可在本機儲存共用帳密，或僅透過臺大網頁登入本次工作階段。")));
        a.space(p, 13);
        LinearLayout panel = a.add(p, a.pad(a.round(a.column(), LIGHT, 14, 0), 16, 15));
        LinearLayout row = a.add(panel, a.row());
        a.add(row, a.icon("CloudDownload", BLUE), 21, 21);
        a.space(row, 8);
        a.fill(row, a.text(t("Read-only access", "唯讀存取"), 15, 700, NAVY));
        a.space(panel, 8);
        a.add(
                panel,
                a.note(
                        t(
                                "Load your name, courses, assignments, scores, calendar and"
                                    + " announcements on this device. Your personal planner stays"
                                    + " separate. Clear sign-ins to remove this copy.",
                                "將姓名、課程、作業、分數、行事曆與公告載入本機，與個人計畫分開。清除登入紀錄即可移除這份資料。")));
        a.space(p, 16);
        saved.intro(p);
        a.space(p, 14);
        a.add(p, a.button(t("Continue with NTU ID", "使用臺大帳號繼續"), false, this::login));
        a.space(p, 6);
        a.add(
                p,
                a.linkButton(t("Open website only", "僅開啟網頁"), () -> a.campus.open(CampusUrls.SSO)));
    }

    private void login() {
        login(saved.slot());
    }

    void login(String slot) {
        renewing = false;
        visit.consumed();
        if (running) cancel();
        a.closeSheet();
        Intent intent =
                CampusActivity.intent(a, CampusUrls.SSO, a.zh, 0, false)
                        .putExtra("loginOnly", true);
        if (!slot.isEmpty() && enabled()) intent.putExtra("coolSlot", slot);
        a.startActivityForResult(intent, LOGIN);
    }

    boolean result(int request, int code, Intent data) {
        if (request != LOGIN) return false;
        boolean ready =
                code == Activity.RESULT_OK && data != null && data.getBooleanExtra("ready", false);
        boolean used = data != null && data.getBooleanExtra("usedSaved", false);
        boolean failed = data != null && data.getBooleanExtra("savedFailed", false);
        // A still-active university SSO session can take us straight to the dashboard.
        // A skipped password form never counts as verifying the password.
        boolean skipped = ready && data.getBooleanExtra("existingSession", false);
        if (failed || (saved.pending() && (!ready || (!used && !skipped)))) {
            if (saved.pending()) saved.forget();
            else if (failed) setEnabled(false);
            if (ready || used || failed)
                a.toast(
                        t(
                                "COOL auto-login paused. Check your login in Settings.",
                                "已暫停 COOL 自動登入，請到設定確認帳密。"));
        }
        usedSavedLogin = ready && used && !failed;
        if (code != Activity.RESULT_OK) error("engine");
        else if (ready)
            run(
                    true,
                    renewing && active() && !saved.pending(),
                    saved.pending() ? "" : selectedCourse());
        renewing = false;
        return true;
    }

    void refresh() {
        if (!active()) {
            account();
            return;
        }
        if (running) {
            a.toast(t("COOL is updating…", "正在更新 COOL…"));
            return;
        }
        if (needsLogin()) login();
        else run(false, false, selectedCourse());
    }

    private void run(boolean afterLogin) {
        run(afterLogin, false);
    }

    private void run(boolean afterLogin, boolean auto) {
        run(afterLogin, auto, "");
    }

    private void run(boolean afterLogin, boolean auto, String cid) {
        if (running) return;
        final boolean scoped = !cid.isEmpty();
        visit.consumed();
        automatic = auto;
        started = SystemClock.elapsedRealtime();
        a.closeSheet();
        running = true;
        final int seq = ++sequence;
        final String owner = a.prefs.getString("coolOwner", "");
        final String snapshot = a.prefs.getString(SCHOOL, null);
        readingGrades = cid;
        if (scoped) {
            lastGradeCourse = cid;
            gradeStatus = "";
        }
        if (progress != null) progress.setVisibility(View.VISIBLE);
        boolean modal = afterLogin && !auto && !scoped;
        if (modal) {
            LinearLayout p = a.sheet(t("Loading your courses", "正在載入課程"));
            a.add(p, new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal), MATCH, 6)
                    .setIndeterminate(true);
            a.space(p, 16);
            a.add(
                    p,
                    a.note(
                            t(
                                    "Getting assignments, announcements and scores from NTU COOL…",
                                    "正在從 NTU COOL 取得作業、公告與分數…")));
            a.space(p, 12);
            a.add(p, a.linkButton(t("Cancel", "取消"), a::closeSheet));
            android.app.Dialog current = a.dialog;
            current.setOnDismissListener(
                    ignored -> {
                        if (a.dialog == current) a.dialog = null;
                        if (seq == sequence && running) {
                            cancel();
                            if (saved.pending()) saved.forget();
                        }
                    });
        }
        worker.execute(
                () -> {
                    try (InputStream in =
                            a.getContentResolver()
                                    .openInputStream(
                                            scoped
                                                    ? CoolProvider.course(owner, cid)
                                                    : CoolProvider.active(owner))) {
                        JSONObject payload = new JSONObject(Board.text(in, CoolApi.LIMIT));
                        if (payload.has("error")) {
                            String reason = payload.getString("error");
                            fail(
                                    seq,
                                    afterLogin && "signin".equals(reason) ? "unsupported" : reason,
                                    modal);
                            return;
                        }
                        String id = payload.getString("account");
                        if (!owner.isEmpty() && !id.equals(owner)) {
                            fail(seq, "account", modal);
                            return;
                        }
                        Board next = snapshot == null ? new Board() : Board.read(snapshot, false);
                        if (scoped) CoolRecords.mergeCourse(next, payload, cid);
                        else CoolRecords.merge(next, payload);
                        final int scores = scoped ? GradeRefresh.scores(payload) : 0;
                        String data = next.json(false);
                        String display = payload.getString("name");
                        boolean partial = payload.getBoolean("partial");
                        a.runOnUiThread(
                                () -> {
                                    if (!finish(seq, modal)) return;
                                    if (!java.util.Objects.equals(
                                                    snapshot, a.prefs.getString(SCHOOL, null))
                                            || !modal
                                                    && (!active()
                                                            || a.dialog != null
                                                            || MAIL.equals(a.page))) {
                                        if (afterLogin && saved.pending()) saved.forget();
                                        if (scoped
                                                && active()
                                                && a.dialog == null
                                                && cid.equals(selectedCourse())) {
                                            a.shell.post(this::autoRefresh);
                                        } else if (!scoped && auto && active() && enabled()) {
                                            // A later draw or focus change can retry once the
                                            // planner is safe to update.
                                            visit.request();
                                        }
                                        if (!auto)
                                            a.toast(
                                                    t(
                                                            "Planner changed. Pull down to update"
                                                                    + " again.",
                                                            "計畫已變更，請下拉重新整理。"));
                                        return;
                                    }
                                    if (scoped) {
                                        if (!owner.equals(a.prefs.getString("coolOwner", "")))
                                            return;
                                        a.prefs
                                                .edit()
                                                .remove(NEEDS_LOGIN)
                                                .putString(SCHOOL, data)
                                                .apply();
                                        if (afterLogin && usedSavedLogin) saved.verified(id, true);
                                        a.board = next;
                                        grades.mark(owner, cid, SystemClock.elapsedRealtime());
                                        gradeStatus =
                                                scores == 0
                                                        ? t(
                                                                "No released scores returned. Check"
                                                                        + " the course grades page"
                                                                        + " below.",
                                                                "未取得已公布的分數，請查看下方的課程成績頁。")
                                                        : t(
                                                                scores == 1
                                                                        ? "1 score from COOL"
                                                                        : scores
                                                                                + " scores from"
                                                                                + " COOL",
                                                                "取得 " + scores + " 筆 COOL 成績");
                                        if (partial)
                                            gradeStatus =
                                                    t("Partial update · ", "部分更新 · ") + gradeStatus;
                                        NextWidget.changed(a);
                                        a.render(true);
                                        return;
                                    }
                                    boolean first = !active();
                                    lastFailure = "";
                                    lastGradeCourse = gradeStatus = "";
                                    a.prefs
                                            .edit()
                                            .remove(NEEDS_LOGIN)
                                            .putString("coolOwner", id)
                                            .putString("coolName", display)
                                            .putLong("coolFreshAt", System.currentTimeMillis())
                                            .putString("coolWhen", minute(now()))
                                            .putBoolean("coolPartial", partial)
                                            .putBoolean("connected", true)
                                            .putBoolean("demo", false)
                                            .putString(SCHOOL, data)
                                            .apply();
                                    if (afterLogin && (usedSavedLogin || saved.pending()))
                                        saved.verified(id, usedSavedLogin);
                                    a.board = next;
                                    a.connected = true;
                                    a.demo = false;
                                    a.localReadError = false;
                                    NextWidget.changed(a);
                                    if (first) {
                                        a.resetTabs();
                                        boolean inbox =
                                                MAIL.equals(a.page)
                                                        && !saved.mailSlot(a.campus.provider())
                                                                .isEmpty();
                                        a.go(inbox ? MAIL : a.navigation.start());
                                    } else a.render(true);
                                    if (!auto)
                                        a.toast(
                                                partial
                                                        ? t(
                                                                "Some items could not be updated.",
                                                                "部分項目無法更新。")
                                                        : t("Courses updated", "課程已更新"));
                                });
                    } catch (java.io.IOException ex) {
                        fail(seq, "engine", modal);
                    } catch (Exception ex) {
                        fail(seq, "unavailable", modal);
                    }
                });
    }

    private void fail(int seq, String message, boolean dialog) {
        a.runOnUiThread(
                () -> {
                    String failedCourse = readingGrades;
                    if (!finish(seq, dialog)) return;
                    if (!failedCourse.isEmpty()) {
                        grades.mark(
                                a.prefs.getString("coolOwner", ""),
                                failedCourse,
                                SystemClock.elapsedRealtime());
                        gradeStatus =
                                t(
                                        "Couldn’t refresh grades. Showing saved items.",
                                        "無法更新成績，顯示已儲存的項目。");
                    }
                    boolean expired = "signin".equals(message);
                    if ((dialog && saved.pending()) || "account".equals(message)) saved.forget();
                    if ((expired || "account".equals(message)) && exists()) {
                        // One automatic attempt per visit, only for an enabled, saved login.
                        a.prefs.edit().putBoolean(NEEDS_LOGIN, true).apply();
                    }
                    long elapsed = SystemClock.elapsedRealtime() - started;
                    boolean focused = a.hasWindowFocus() && !a.isFinishing() && a.dialog == null;
                    if (expired && !dialog && active() && saved.available()) {
                        boolean planner =
                                !MAIL.equals(a.page)
                                        && !MORE.equals(a.page)
                                        && !SETTINGS.equals(a.page);
                        if (visit.canUseSaved(focused, planner, elapsed)) {
                            renew();
                            return;
                        }
                        // Post slow responses through the same foreground gate. A pending
                        // renewal waits until Mail, another activity or a sheet has left.
                        visit.request();
                        a.shell.post(this::autoRefresh);
                        return;
                    }
                    if (automatic) {
                        if (!active()) return;
                        if (failedCourse.isEmpty())
                            lastFailure =
                                    "offline".equals(message)
                                            ? t("Offline · Saved courses", "離線中 · 已儲存的課程")
                                            : t("Update paused · Tap refresh", "更新暫停 · 點選更新");
                        if (a.dialog != null || MAIL.equals(a.page)) return;
                        a.render(true);
                        if ("account".equals(message) && a.hasWindowFocus()) {
                            error(message);
                            return;
                        }
                        if (expired
                                && visit.canResumeSso(
                                        enabled(),
                                        HOME.equals(a.page),
                                        a.hasWindowFocus() && !a.isFinishing(),
                                        SystemClock.elapsedRealtime() - started)) login();
                        return;
                    }
                    if (a.dialog != null || MAIL.equals(a.page) || (!dialog && !active())) {
                        a.toast(t("COOL update paused", "已暫停更新 COOL"));
                        return;
                    }
                    error(message);
                });
    }

    private boolean finish(int seq, boolean close) {
        if (a.isFinishing() || a.isDestroyed() || sequence != seq) return false;
        cancel();
        if (close) a.closeSheet();
        return true;
    }

    private void cancel() {
        sequence++;
        readingGrades = "";
        running = false;
        if (progress != null) progress.setVisibility(View.GONE);
    }

    void close() {
        cancel();
        worker.shutdownNow();
    }

    void webCleared() {
        saved.studentWebmail(false);
        saved.disablePortal();
        setEnabled(false);
        cancel();
        lastFailure = lastGradeCourse = gradeStatus = "";
        grades.clear();
        a.prefs.edit().remove(AUTO).putBoolean(NEEDS_LOGIN, exists()).apply();
    }

    void clear() {
        saved.forget();
        cancel();
        lastFailure = lastGradeCourse = gradeStatus = "";
        grades.clear();
        a.prefs
                .edit()
                .remove(AUTO)
                .remove(NEEDS_LOGIN)
                .remove(SCHOOL)
                .remove("coolOwner")
                .remove("coolName")
                .remove("coolWhen")
                .remove("coolFreshAt")
                .remove("coolPartial")
                .remove("connected")
                .apply();
        if (a.connected) a.workspace(false);
    }

    private void error(String reason) {
        boolean login =
                "signin".equals(reason) || "engine".equals(reason) || "account".equals(reason);
        String heading = t("Couldn’t update COOL", "無法更新 COOL");
        String why;
        switch (reason) {
            case "signin":
                heading = t("Sign in again", "請重新登入");
                why =
                        t(
                                "Your NTU session has ended. Use your NTU ID to refresh these"
                                        + " courses.",
                                "臺大登入已過期，請使用臺大帳號登入以更新課程。");
                break;
            case "engine":
                why =
                        t(
                                "The sign-in screen closed unexpectedly. Check that Android System"
                                        + " WebView is up to date.",
                                "登入畫面意外關閉，請確認 Android System WebView 已更新。");
                break;
            case "account":
                why =
                        t(
                                "This is a different account. Sign in with the original account, or"
                                        + " back up your work and clear sign-ins before switching.",
                                "帳號不符。請用原本帳號登入，或先備份並清除登入紀錄再切換。");
                break;
            case "denied":
            case "unsupported":
                why =
                        t(
                                "NTU did not grant course access for this session. You can still"
                                        + " use the university page or import a calendar.",
                                "校方未允許此次連線讀取課程。仍可使用校方網頁或匯入行事曆。");
                break;
            case "offline":
                why =
                        t(
                                "Check your internet connection. Your saved courses are still"
                                        + " available offline.",
                                "請檢查網路連線，已儲存的課程仍可離線查看。");
                break;
            case "busy":
                why = t("Please wait a moment before refreshing again.", "請稍後再重新整理。");
                break;
            case "size":
                why =
                        t(
                                "This course update is too large. Check NTU COOL for the full"
                                        + " list.",
                                "課程資料過大，請至 NTU COOL 查看完整清單。");
                break;
            default:
                why =
                        t(
                                "Couldn’t read the course data. Your saved planner hasn’t changed.",
                                "無法讀取課程資料，原本的計畫仍保留。");
        }
        LinearLayout p = a.sheet(heading);
        a.add(p, a.note(why));
        a.space(p, 16);
        a.add(
                p,
                a.button(
                        login ? t("Sign in with NTU ID", "使用臺大帳號登入") : t("Try again", "重試"),
                        true,
                        login ? this::login : () -> run(!active(), false, selectedCourse())));
        a.space(p, 7);
        a.add(
                p,
                a.linkButton(
                        t("Open NTU COOL website", "開啟 NTU COOL 網頁"),
                        () -> a.campus.open(CampusUrls.COOL)));
        a.add(p, a.linkButton(t("Import calendar", "匯入行事曆"), a.campus::calendar));
    }
}
