package app.ntucool.companion;

import static app.ntucool.companion.Board.*;
import static app.ntucool.companion.Design.*;
import static app.ntucool.companion.StudentActivity.*;

import android.app.Activity;
import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import org.json.JSONObject;

/** Native entry points, account choice and the narrow handoff into the offline planner. */
final class Campus {
    // Keep only which service to retry. Never put a sign-in URL or form in saved state.
    private static final int OPEN_COOL = 827, OPEN_MAIL = 828, CLEAR_SESSIONS = 829;
    static final int TEAL = 0xff087565, MINT = 0xffdef7f1;
    private final StudentActivity a;

    Campus(StudentActivity a) {
        this.a = a;
    }

    private String t(String en, String tw) {
        return a.t(en, tw);
    }

    int provider() {
        return CampusUrls.account(a.prefs.getInt("mailProvider", 0));
    }

    String mailUrl() {
        return CampusUrls.MAIL[provider()];
    }

    String kind(int value) {
        switch (value) {
            case 1:
                return t("Staff & alumni", "醫院員工與校友");
            case 2:
                return t("Exchange", "Exchange 信箱");
            default:
                return t("Student ID", "學號信箱");
        }
    }

    void open(String raw) {
        String url = CampusUrls.plannerLink(raw);
        if (url.isEmpty()) {
            a.toast(t("This link is outside the supported NTU services.", "這個連結不在支援的臺大服務範圍內。"));
            return;
        }
        a.closeSheet();
        a.startActivityForResult(
                CampusActivity.intent(a, url, a.zh, provider(), true),
                CampusUrls.mail(url) ? OPEN_MAIL : OPEN_COOL);
    }

    private void tile(
            LinearLayout row,
            String glyph,
            String label,
            String detail,
            int accent,
            int bg,
            Runnable click) {
        boolean small = a.width() < 355;
        LinearLayout box = a.pad(a.card(), small ? 11 : 14, 13);
        LinearLayout bar = a.add(box, a.row());
        FrameLayout mark = a.add(bar, a.round(new FrameLayout(a), bg, 11, 0), 36, 36);
        a.place(mark, a.icon(glyph, accent), 21, 21, Gravity.CENTER, 0, 0);
        // An empty View with WRAP_CONTENT height can consume the full viewport when
        // ScrollView measures its children again after an inset or font-size change.
        a.add(bar, new View(a), 0, 1, 1);
        a.add(bar, a.icon("ChevronRight", MUTED), 16, 16);
        a.space(box, 9);
        a.add(box, a.text(label, a.typeSize(16), 735, INK));
        a.space(box, 3);
        a.add(box, a.text(detail, 12, 560, MUTED));
        a.add(row, a.hit(box, label + " · " + detail, click), 0, WRAP, 1);
    }

    void home() {
        a.space(a.main, 13);
        LinearLayout services = a.add(a.main, a.row());
        services.setGravity(Gravity.TOP);
        tile(
                services,
                "BookOpen",
                "NTU COOL",
                t("Sign in · Courses", "登入與查看課程"),
                BLUE,
                LIGHT,
                () -> open(CampusUrls.SSO));
        a.space(services, 11);
        tile(
                services,
                "Mail",
                "NTU Webmail",
                a.mailbox.active() ? t("Native inbox", "原生收件匣") : t("Sign in · Inbox", "登入與收信"),
                TEAL,
                MINT,
                () -> {
                    if (a.mailbox.active()) a.go(MAIL);
                    else open(mailUrl());
                });
        a.space(a.main, 15);
    }

    void startPlanner() {
        a.section(
                a.main,
                t("My planner", "我的計畫"),
                a.linkButton(t("Try demo", "查看範例"), () -> a.workspace(true)));
        LinearLayout panel = a.add(a.main, a.card());
        a.menu(
                panel,
                "CalendarPlus",
                t("Import COOL calendar", "匯入 COOL 行事曆"),
                t("Add classes and assignment deadlines", "加入課程與作業截止時間"),
                this::calendar);
        a.menu(panel, "BookMarked", t("Add a course", "新增課程"), () -> a.edit.course(null));
        a.menu(
                panel,
                "ListChecks",
                t("Add a task", "新增待辦"),
                () -> a.edit.task(null, "", a.today()));
    }

    void calendar() {
        LinearLayout p = a.sheet(t("Import COOL calendar", "匯入 COOL 行事曆"));
        a.add(
                p,
                a.note(
                        t(
                                "In the COOL calendar, choose Calendar Feed. Tap its .ics link to"
                                    + " preview your deadlines here, or import a calendar file you"
                                    + " already have.",
                                "在 COOL 行事曆選擇「行事曆摘要」，點選 .ics 連結即可預覽課程與截止時間，也可以匯入已下載的行事曆檔。")));
        a.space(p, 16);
        a.add(
                p,
                a.button(
                        t("Open COOL calendar", "開啟 COOL 行事曆"),
                        true,
                        () -> open(CampusUrls.COOL + "calendar")));
        a.space(p, 10);
        a.add(p, a.button(t("Choose .ics file", "選擇 .ics 檔案"), false, a.files::openCalendar));
        a.space(p, 8);
        a.add(p, a.linkButton(t("Use a private feed link", "使用私人行事曆連結"), a.files::feedEntry));
    }

    void chooseAccount() {
        LinearLayout inner = a.sheet(t("Choose a mailbox", "選擇信箱"));
        String[] descriptions = {
            t(
                    "Students enrolled after May 2020 and alumni using a student ID",
                    "109 年 5 月後入學學生、使用學號的校友"),
            t("NTU Hospital staff and alumni with a name-based account", "臺大醫院員工、使用非學號帳號的校友"),
            t("Faculty, staff and eligible earlier student accounts", "教職員、單位與適用舊制的學生帳號")
        };
        LinearLayout list = a.add(inner, a.card());
        for (int i = 0; i < descriptions.length; i++) {
            final int selection = i;
            a.menu(
                    list,
                    provider() == i ? "CheckCircle2" : "Circle",
                    kind(i),
                    descriptions[i],
                    () -> {
                        if (selection != provider()) {
                            a.mailbox.signOut();
                            a.prefs.edit().putInt("mailProvider", selection).apply();
                        }
                        a.closeSheet();
                        a.render(true);
                    });
        }
        a.space(inner, 13);
        a.add(
                inner,
                a.note(
                        t(
                                "Changes the default Webmail page. Switching closes your native"
                                        + " mailbox. Clear sign-ins to remove web sessions.",
                                "此選項會變更預設的信箱網頁，並關閉原生信箱。若要移除網頁登入狀態，請選擇「清除登入紀錄」。")));
        a.space(inner, 9);
        a.add(inner, a.linkButton(t("NTU Mail help", "臺大信箱說明"), () -> open(CampusUrls.MAIL_HELP)));
    }

    void accountRows(LinearLayout list) {
        a.menu(
                list,
                "BookOpen",
                t("NTU COOL sign-in", "NTU COOL 登入"),
                "cool.ntu.edu.tw",
                () -> open(CampusUrls.SSO));
        a.menu(list, "Mail", t("NTU Webmail", "臺大信箱"), kind(provider()), () -> a.go(MAIL));
        a.menu(list, "User", t("Choose a mailbox", "選擇信箱"), this::chooseAccount);
        a.menu(
                list,
                "LogOut",
                t("Clear sign-ins", "清除登入紀錄"),
                t("NTU COOL, Webmail and native mail", "NTU COOL、網頁信箱與原生信箱"),
                this::clear);
    }

    void clear() {
        a.confirm(
                t("Clear sign-ins?", "清除登入紀錄？"),
                t(
                        "End native mail access and remove NTU cookies and website data in this"
                                + " app. Your planner and your mailbox on the server stay intact.",
                        "登出原生信箱並移除 App 內的臺大網站 Cookie 和網站資料。個人計畫與伺服器上的郵件會保留。"),
                t("Clear sign-ins", "清除登入紀錄"),
                true,
                this::clearSessions);
    }

    private void clearSessions() {
        a.closeSheet();
        a.mailbox.signOut();
        // Remove messages from the visible hierarchy even if the web process never returns.
        a.render(true);
        a.startActivityForResult(CampusActivity.erase(a, a.zh), CLEAR_SESSIONS);
    }

    boolean handleResult(int request, int code, Intent data) {
        if (request == CLEAR_SESSIONS) {
            if (code == Activity.RESULT_OK
                    && data != null
                    && data.getBooleanExtra("cleared", false))
                a.toast(t("Sign-ins cleared on this device.", "已清除此裝置上的登入紀錄。"));
            else interrupted(request);
            return true;
        }
        if (request != OPEN_COOL && request != OPEN_MAIL) return false;
        if (code != Activity.RESULT_OK) interrupted(request);
        else if (data != null) handoff(data);
        return true;
    }

    // This screen lives in the native activity, so it also works if Android closes :campus.
    private void interrupted(int request) {
        if (a.isFinishing() || a.isDestroyed()) return;
        boolean erase = request == CLEAR_SESSIONS, mail = request == OPEN_MAIL;
        String heading =
                erase
                        ? t("Check website sign-ins", "請確認網頁登入狀態")
                        : t("University page closed", "校方網頁已關閉");
        String note =
                erase
                        ? t(
                                "Native mail signed out. The app couldn’t confirm that the website"
                                    + " sign-ins were cleared. Please try again.",
                                "原生信箱已登出，但無法確認網頁登入紀錄是否已清除。請再試一次。")
                        : t(
                                "The page closed unexpectedly. If this happens again, update"
                                    + " Android System WebView or Chrome on your device.",
                                "網頁意外關閉。若再次發生，請更新裝置上的 Android System WebView 或 Chrome。");
        LinearLayout content = a.sheet(heading);
        a.add(content, a.note(note));
        a.space(content, 16);
        String retry =
                erase
                        ? t("Clear website sign-ins", "清除網頁登入紀錄")
                        : mail
                                ? t("Retry Webmail", "重新開啟網頁信箱")
                                : t("Retry NTU COOL", "重新開啟 NTU COOL");
        a.add(
                content,
                a.button(
                        retry,
                        true,
                        () -> {
                            if (erase) clearSessions();
                            else open(mail ? mailUrl() : CampusUrls.SSO);
                        }));
        if (!erase && provider() != 2) {
            a.space(content, 8);
            a.add(content, a.button(t("Open native mail", "使用原生信箱"), false, () -> a.go(MAIL)));
        }
        a.space(content, 6);
        a.add(content, a.linkButton(t("Close", "關閉"), a::closeSheet));
    }

    private void handoff(Intent result) {
        if (result.hasExtra("feed")) {
            String url = result.getStringExtra("feed");
            if (CampusUrls.feed(url)) a.files.feed(url);
        } else if (result.getBooleanExtra("nativeMail", false)) {
            a.go(MAIL);
        } else {
            String safe = CampusUrls.item(result.getStringExtra("item"));
            if (safe.isEmpty()) return;
            String name = result.getStringExtra("name");
            String title = name == null ? "" : name.trim();
            addItem(safe, title.substring(0, Math.min(180, title.length())));
        }
    }

    void addItem(String canonical, String suggested) {
        if (a.demo) {
            a.confirm(
                    t("Use your personal planner?", "使用個人計畫？"),
                    t(
                            "Leave the sample courses and review this item before saving it.",
                            "離開範例模式並在儲存前確認項目。"),
                    t("Continue", "繼續"),
                    false,
                    () -> {
                        a.workspace(false);
                        addItem(canonical, suggested);
                    });
            return;
        }
        if (a.localReadError) {
            a.toast(t("Restore your planner first.", "請先還原個人計畫。"));
            return;
        }
        String course = Board.courseUrl(canonical), id = "";
        for (JSONObject row : a.board.rows(COURSES, null))
            if (!course.isEmpty() && course.equals(Board.courseUrl(str(row, "url")))) {
                id = str(row, "id");
                break;
            }
        if (!canonical.isEmpty() && !CampusUrls.task(canonical)) {
            if (!id.isEmpty()) a.course(id);
            else a.edit.course(null, suggested, canonical);
            return;
        }
        if (!canonical.isEmpty())
            for (JSONObject row : a.board.rows(TASKS, null))
                if (canonical.equals(CampusUrls.item(str(row, "url")))) {
                    a.edit.task(row, str(row, "courseId"), a.today());
                    return;
                }
        a.edit.task(null, id, a.today(), suggested, canonical);
    }
}
