package app.ntucool.companion;

import static app.ntucool.companion.Board.*;
import static app.ntucool.companion.Design.*;
import static app.ntucool.companion.StudentActivity.*;

import android.app.Activity;
import android.content.Intent;
import android.view.View;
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
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private int sequence;
    private boolean running;
    private ProgressBar progress;

    CoolSync(StudentActivity student) {
        a = student;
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

    String stamp() {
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
        a.space(p, 14);
        a.add(p, a.button(t("Refresh from COOL", "從 COOL 更新"), true, this::refresh));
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
                                "Sign in on NTU’s page inside this app. NTU handles your password"
                                        + " and any extra verification.",
                                "在 App 內的臺大網頁登入，密碼與額外驗證皆由臺大處理。")));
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
        a.space(p, 17);
        a.add(p, a.button(t("Continue with NTU ID", "使用臺大帳號繼續"), true, this::login));
        a.space(p, 6);
        a.add(
                p,
                a.linkButton(t("Open website only", "僅開啟網頁"), () -> a.campus.open(CampusUrls.SSO)));
    }

    private void login() {
        a.closeSheet();
        a.startActivityForResult(
                CampusActivity.intent(a, CampusUrls.SSO, a.zh, 0, false)
                        .putExtra("loginOnly", true),
                LOGIN);
    }

    boolean result(int request, int code, Intent data) {
        if (request != LOGIN) return false;
        if (code != Activity.RESULT_OK) error("engine");
        else if (data != null && data.getBooleanExtra("ready", false)) run(true);
        return true;
    }

    void refresh() {
        if (!active()) {
            account();
            return;
        }
        run(false);
    }

    private void run(boolean afterLogin) {
        if (running) return;
        a.closeSheet();
        running = true;
        final int seq = ++sequence;
        final String owner = a.prefs.getString("coolOwner", "");
        final String snapshot = a.prefs.getString(SCHOOL, null);
        if (progress != null) progress.setVisibility(View.VISIBLE);
        if (afterLogin) {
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
                        if (seq == sequence && running) cancel();
                    });
        }
        worker.execute(
                () -> {
                    try (InputStream in =
                            a.getContentResolver().openInputStream(CoolProvider.ACTIVE)) {
                        JSONObject payload = new JSONObject(Board.text(in, CoolApi.LIMIT));
                        if (payload.has("error")) {
                            String reason = payload.getString("error");
                            fail(
                                    seq,
                                    afterLogin && "signin".equals(reason) ? "unsupported" : reason,
                                    afterLogin);
                            return;
                        }
                        String id = payload.getString("account");
                        if (!owner.isEmpty() && !id.equals(owner)) {
                            fail(seq, "account", afterLogin);
                            return;
                        }
                        Board next = snapshot == null ? new Board() : Board.read(snapshot, false);
                        CoolRecords.merge(next, payload);
                        String data = next.json(false);
                        String display = payload.getString("name");
                        boolean partial = payload.getBoolean("partial");
                        a.runOnUiThread(
                                () -> {
                                    if (!finish(seq, afterLogin)) return;
                                    if (!java.util.Objects.equals(
                                                    snapshot, a.prefs.getString(SCHOOL, null))
                                            || !afterLogin
                                                    && (!active()
                                                            || a.dialog != null
                                                            || MAIL.equals(a.page))) {
                                        a.toast(
                                                t(
                                                        "Planner changed. Pull down to update"
                                                                + " again.",
                                                        "計畫已變更，請下拉重新整理。"));
                                        return;
                                    }
                                    boolean first = !active();
                                    a.prefs
                                            .edit()
                                            .putString("coolOwner", id)
                                            .putString("coolName", display)
                                            .putString("coolWhen", minute(now()))
                                            .putBoolean("coolPartial", partial)
                                            .putBoolean("connected", true)
                                            .putBoolean("demo", false)
                                            .putString(SCHOOL, data)
                                            .apply();
                                    a.board = next;
                                    a.connected = true;
                                    a.demo = false;
                                    a.localReadError = false;
                                    NextWidget.changed(a);
                                    if (first) {
                                        a.resetTabs();
                                        a.go(HOME);
                                    } else a.render(true);
                                    a.toast(
                                            partial
                                                    ? t(
                                                            "Some items could not be updated.",
                                                            "部分項目無法更新。")
                                                    : t("Courses updated", "課程已更新"));
                                });
                    } catch (java.io.IOException ex) {
                        fail(seq, "engine", afterLogin);
                    } catch (Exception ex) {
                        fail(seq, "unavailable", afterLogin);
                    }
                });
    }

    private void fail(int seq, String message, boolean dialog) {
        a.runOnUiThread(
                () -> {
                    if (!finish(seq, dialog)) return;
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
        running = false;
        if (progress != null) progress.setVisibility(View.GONE);
    }

    void close() {
        cancel();
        worker.shutdownNow();
    }

    void clear() {
        cancel();
        a.prefs
                .edit()
                .remove(SCHOOL)
                .remove("coolOwner")
                .remove("coolName")
                .remove("coolWhen")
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
                        login ? this::login : () -> run(!active())));
        a.space(p, 7);
        a.add(
                p,
                a.linkButton(
                        t("Open NTU COOL website", "開啟 NTU COOL 網頁"),
                        () -> a.campus.open(CampusUrls.COOL)));
        a.add(p, a.linkButton(t("Import calendar", "匯入行事曆"), a.campus::calendar));
    }
}
