package app.ntucool.companion;

import static app.ntucool.companion.Board.*;
import static app.ntucool.companion.Design.*;
import static app.ntucool.companion.StudentActivity.*;

import android.app.Activity;
import android.content.Intent;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import org.json.JSONObject;

/** Native entry points, account choice and the narrow handoff into the offline planner. */
final class Campus {
    // Keep only which service to retry. Never put a sign-in URL or form in saved state.
    private static final int OPEN_COOL = 827,
            OPEN_MAIL = 828,
            CLEAR_SESSIONS = 829,
            OPEN_MYNTU = 830,
            OPEN_COURSE = 843,
            RENEW_COURSE = 844,
            SIGN_IN_MAIL = 845;
    private Intent pendingCourse;

    void course(Intent request) {
        a.closeSheet();
        pendingCourse = request;
        a.startActivityForResult(request, OPEN_COURSE);
    }

    // Only confirmed attempts from this course and the active owner can check off tasks.
    // The receipt, filenames, submission text and temporary links never enter planner storage.
    private void completed(Intent initial, Intent data) {
        if (initial == null
                || initial.getBooleanExtra("demo", false)
                || !a.sync.active()
                || a.localReadError
                || !a.prefs.getString("coolOwner", "").equals(initial.getStringExtra("owner")))
            return;
        String course = initial.getStringExtra("course");
        java.util.List<String> sent = data.getStringArrayListExtra("submittedAssignments");
        if (sent == null || sent.isEmpty() || !CoolApi.validId(course)) return;
        boolean changed = false;
        for (JSONObject row : a.board.tables.get(TASKS).values()) {
            String id = Homework.taskId(row, course);
            if (id.isEmpty() || !sent.contains(id) || row.optBoolean("done")) continue;
            JSONObject c = a.board.course(row);
            if (c == null || !course.equals(CourseApi.courseId(c))) continue;
            put(row, "done", true);
            changed = true;
        }
        if (changed) a.changed();
    }

    private void courseResult(int request, int code, Intent data) {
        Intent initial = pendingCourse;
        pendingCourse = null;
        if (code != Activity.RESULT_OK || data == null) return;
        if (request == OPEN_COURSE) completed(initial, data);
        if (request == RENEW_COURSE) {
            if (data.getBooleanExtra("savedFailed", false)) a.sync.setEnabled(false);
            if (initial != null && data.getBooleanExtra("ready", false))
                course(initial.putExtra("retried", true));
        } else if (data.getBooleanExtra("courseExpired", false)
                && initial != null
                && !initial.getBooleanExtra("retried", false)) {
            a.confirm(
                    t("Sign in to NTU COOL?", "登入 NTU COOL？"),
                    t(
                            "Your session expired. Sign in to reopen this course.",
                            "登入已過期，請重新登入以開啟這門課程。"),
                    t("Sign in", "登入"),
                    false,
                    () -> {
                        pendingCourse = initial;
                        String id = data.getStringExtra("assignment");
                        if (CoolApi.validId(id) && CoolApi.validId(initial.getStringExtra("owner")))
                            initial.putExtra("assignment", id);
                        Intent sign =
                                CampusActivity.intent(a, CampusUrls.SSO, a.zh, 0, false)
                                        .putExtra("loginOnly", true);
                        String slot = a.sync.saved.slot();
                        if (!slot.isEmpty()) sign.putExtra("coolSlot", slot);
                        a.startActivityForResult(sign, RENEW_COURSE);
                    });
        } else {
            String link = data.getStringExtra("courseUrl");
            if ("cool.ntu.edu.tw".equals(CampusUrls.host(link))) open(link);
        }
    }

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

    void directory(PortalDirectory.Entry service) {
        if ("ntu560".equals(service.id)) {
            a.closeSheet();
            a.sync.account();
            return;
        }
        if ("ntu399".equals(service.id)) {
            a.go(StudentActivity.MAIL);
            return;
        }
        MyNtuOptions options = a.myNtu.options();
        boolean language = options.chinese(a.zh);
        String url = service.url(language);
        PortalRoute route = PortalRoute.launch(service.id, url, language);
        if (route == null) return;
        a.closeSheet();
        Intent request =
                CampusActivity.intent(a, url, a.zh, provider(), false)
                        .putExtra("directoryId", service.id)
                        .putExtra("portalZh", language)
                        .putExtra("portalFavorites", options.ids())
                        .putExtra("portalServices", options.membership());
        String slot = a.sync.saved.portalSlot();
        if (route.university && !slot.isEmpty()) request.putExtra("portalSlot", slot);
        a.startActivityForResult(request, OPEN_MYNTU);
    }

    void serverFolder(String id) {
        if (!("selected".equals(id)
                || "signin".equals(id)
                || "drafts".equals(id)
                || "sent".equals(id)
                || "junk".equals(id)
                || "trash".equals(id))) return;
        SavedCool saved = a.sync.saved;
        String chosen = saved.mailSlot(0);
        if (provider() == 0 && !chosen.isEmpty() && !saved.studentWebmail()) {
            LinearLayout p = a.sheet(t("Student Webmail", "學號網頁信箱"));
            a.add(
                    p,
                    a.note(
                            t(
                                    "Use your saved NTU login for server folders at"
                                            + " wmail1.cc.ntu.edu.tw? You can turn this off under"
                                            + " Auto-login. Your local folders stay on this phone.",
                                    "要在 wmail1.cc.ntu.edu.tw"
                                            + " 使用已儲存的臺大帳密查看校方資料夾嗎？可在自動登入設定關閉。本機資料夾會留在此手機。")));
            a.space(p, 18);
            a.add(
                            p,
                            a.button(
                                    t("Use my NTU login", "使用臺大帳密"),
                                    true,
                                    () -> {
                                        if (provider() != 0 || !chosen.equals(saved.mailSlot(0)))
                                            return;
                                        saved.studentWebmail(true);
                                        launchFolder(id);
                                    }))
                    .setFilterTouchesWhenObscured(true);
            a.space(p, 8);
            a.add(
                    p,
                    a.button(
                            t("Continue without auto-login", "不使用自動登入"),
                            false,
                            () -> launchFolder(id)));
            return;
        }
        launchFolder(id);
    }

    private void launchFolder(String id) {
        a.closeSheet();
        Intent request = CampusActivity.intent(a, mailUrl(), a.zh, provider(), true);
        if (provider() == 0 && a.sync.saved.studentWebmail())
            request.putExtra("studentMailSlot", a.sync.saved.mailSlot(0));
        if (provider() != 2) request.putExtra("serverFolder", id);
        boolean auth = "signin".equals(id);
        if ((auth || "selected".equals(id)) && !a.mailbox.attachWebmail(request)) return;
        a.startActivityForResult(request, auth ? SIGN_IN_MAIL : OPEN_MAIL);
    }

    void academic(MyNtuSites.Site site) {
        if (site == null || !site.academic()) return;
        a.closeSheet();
        a.startActivityForResult(AcademicActivity.intent(a, site), OPEN_MYNTU);
    }

    void open(String raw) {
        String records = AcademicRecords.service(raw);
        if (!records.isEmpty()) {
            academic(MyNtuSites.find(records));
            return;
        }
        String url = CampusUrls.plannerLink(raw);
        if (url.isEmpty()) {
            a.toast(t("This link is outside the supported NTU services.", "這個連結不在支援的臺大服務範圍內。"));
            return;
        }
        a.closeSheet();
        boolean portal = CampusUrls.myNtu(url);
        Intent request = CampusActivity.intent(a, url, a.zh, provider(), !portal);
        if (portal) {
            MyNtuOptions options = a.myNtu.options();
            boolean language = options.chinese(a.zh);
            request.putExtra("portalZh", language);
            request.putExtra("portalFavorites", options.ids());
            request.putExtra("portalServices", options.membership());
            String slot = a.sync.saved.portalSlot();
            String entry = MyNtuSites.automaticEntry(url, language);
            // Only a directory entry point can initiate a fresh login attempt.
            if (!slot.isEmpty() && !entry.isEmpty()) {
                request.putExtra("url", entry);
                request.putExtra("portalSlot", slot);
            }
        }
        if (!portal
                && "cool.ntu.edu.tw".equals(CampusUrls.host(url))
                && !a.sync.saved.slot().isEmpty()) {
            request.putExtra("coolSlot", a.sync.saved.slot());
        }
        if (CampusUrls.STUDENT.equals(url) && provider() == 0 && a.sync.saved.studentWebmail())
            request.putExtra("studentMailSlot", a.sync.saved.mailSlot(0));
        a.startActivityForResult(
                request, portal ? OPEN_MYNTU : CampusUrls.mail(url) ? OPEN_MAIL : OPEN_COOL);
    }

    private void action(
            String icon, String label, String detail, int accent, int background, Runnable tap) {
        boolean blue = accent == WHITE;
        LinearLayout panel =
                a.add(a.main, a.pad(a.round(a.row(), background, 16, blue ? 0 : LINE), 14, 13));
        FrameLayout logo =
                a.add(panel, a.round(new FrameLayout(a), blue ? 0x25ffffff : MINT, 12, 0), 40, 40);
        a.place(logo, a.icon(icon, accent), 22, 22, Gravity.CENTER, 0, 0);
        a.space(panel, 13);
        LinearLayout text = a.fill(panel, a.column());
        a.add(text, a.text(label, a.typeSize(16), 735, blue ? WHITE : INK));
        a.space(text, 3);
        a.add(text, a.text(detail, 12.5f, 530, blue ? 0xffe6eeff : MUTED));
        a.space(panel, 6);
        a.add(panel, a.icon("ChevronRight", blue ? WHITE : MUTED), 19, 19);
        a.hit(panel, label + " · " + detail, tap);
    }

    void home() {
        if (a.demo) return;
        if (a.connected) {
            syncLine();
            return;
        }
        a.space(a.main, 14);
        boolean saved = a.sync.exists();
        action(
                "BookOpen",
                saved
                        ? t("Return to NTU COOL", "回到 NTU COOL")
                        : t("Sign in to NTU COOL", "登入 NTU COOL"),
                saved ? a.sync.stamp() : t("Courses, assignments and grades", "課程、作業與成績"),
                WHITE,
                BLUE,
                a.sync::account);
        a.space(a.main, 10);
        action(
                "Mail",
                t("NTU Mail", "臺大信箱"),
                a.mailbox.active()
                        ? t("Open your inbox", "開啟收件匣")
                        : t("Read, reply and compose", "閱讀、回覆與撰寫郵件"),
                TEAL,
                WHITE,
                () -> a.go(MAIL));
        a.space(a.main, 16);
    }

    void syncLine() {
        LinearLayout bar = a.add(a.main, a.row());
        a.add(bar, a.icon("CloudDownload", BLUE), 17, 17);
        a.space(bar, 7);
        a.fill(bar, a.text(a.sync.stamp(), 12.5f, 590, MUTED));
        a.fit(
                bar,
                a.tool("RefreshCw", t("Refresh courses", "更新課程"), BLUE, 18, 44, a.sync::refresh));
        a.fit(bar, a.tool("Ellipsis", t("COOL account", "COOL 帳號"), INK, 19, 44, a.sync::account));
        a.space(a.main, 6);
    }

    void shortcuts() {
        int unread = 0;
        for (JSONObject o : a.board.list(NEWS)) if (!o.optBoolean("read")) unread++;
        if (a.demo) a.space(a.main, 14);
        LinearLayout line = a.add(a.main, a.row());
        line.setGravity(Gravity.TOP);
        quick(line, "Megaphone", t("News", "公告"), 0xff6742b7, 0xfff1ecff, unread, () -> a.go(NEWS));
        a.space(line, 9);
        quick(line, "GraduationCap", t("Grades", "成績"), TEAL, MINT, 0, () -> a.go(GRADES));
        a.space(line, 9);
        quick(
                line,
                "CalendarPlus",
                t("Add event", "新增行程"),
                0xffb35c10,
                0xfffff1da,
                0,
                () -> a.edit.event(null, "", a.today()));
        a.space(a.main, 12);
    }

    private void quick(
            LinearLayout parent,
            String icon,
            String title,
            int color,
            int bg,
            int badge,
            Runnable action) {
        LinearLayout cell = a.add(parent, a.pad(a.card(), 4, 12), 0, WRAP, 1);
        cell.setGravity(Gravity.CENTER);
        FrameLayout place = a.add(cell, new FrameLayout(a), 56, 34);
        FrameLayout token =
                a.place(
                        place,
                        a.round(new FrameLayout(a), bg, 12, 0),
                        34,
                        34,
                        Gravity.CENTER,
                        0,
                        0);
        a.place(token, a.icon(icon, color), 20, 20, Gravity.CENTER, 0, 0);
        if (badge > 0) {
            android.widget.TextView count =
                    a.round(
                            a.pad(
                                    a.text(
                                            badge > 99 ? "99+" : String.valueOf(badge),
                                            10,
                                            760,
                                            WHITE),
                                    4,
                                    1),
                            0xffc43439,
                            8,
                            WHITE);
            count.setGravity(Gravity.CENTER);
            count.setMinWidth(a.dp(16));
            a.place(place, count, WRAP, WRAP, Gravity.TOP | Gravity.RIGHT, 0, 0);
        }
        a.space(cell, 7);
        android.widget.TextView caption = a.add(cell, a.text(title, 13, 660, INK));
        caption.setGravity(Gravity.CENTER);
        a.hit(cell, title + (badge > 0 ? " " + badge : ""), action);
    }

    void startPlanner() {
        a.section(
                a.main,
                t("My planner", "我的計畫"),
                a.linkButton(t("Try demo", "查看範例"), () -> a.workspace(true)));
        LinearLayout row = a.add(a.main, a.row());
        row.setGravity(Gravity.TOP);
        quick(
                row,
                "BookMarked",
                t("Add course", "新增課程"),
                0xff6742b7,
                0xfff1ecff,
                0,
                () -> a.edit.course(null));
        a.space(row, 9);
        quick(
                row,
                "ListChecks",
                t("Add task", "新增待辦"),
                TEAL,
                MINT,
                0,
                () -> a.edit.task(null, "", a.today()));
        a.space(row, 9);
        quick(row, "CalendarPlus", t("Import", "匯入日曆"), 0xffb35c10, 0xfffff1da, 0, this::calendar);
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
                                "Switching signs you out of native mail and removes your saved mail"
                                        + " login. Use Clear sign-ins to remove web sessions.",
                                "切換會登出原生信箱並移除已儲存的信箱帳密。若要移除網頁登入狀態，請選擇「清除登入紀錄」。")));
        a.space(inner, 9);
        a.add(inner, a.linkButton(t("NTU Mail help", "臺大信箱說明"), () -> open(CampusUrls.MAIL_HELP)));
    }

    void autoLogin() {
        LinearLayout p = a.sheet(t("Auto-login", "自動登入"));
        if (a.sync.saved.stored()) {
            a.sync.saved.manage(p);
            return;
        }
        a.sync.option(p);
        if (!a.sync.exists()) {
            a.space(p, 8);
            a.add(p, a.linkButton(t("Connect NTU COOL", "連結 NTU COOL"), a.sync::connect));
        }
        a.space(p, 18);
        a.add(p, a.title(t("Native mail", "原生信箱"), 17));
        a.space(p, 10);
        a.mailbox.autoLoginRow(a.add(p, a.card()));
        a.space(p, 16);
        a.add(
                p,
                a.note(
                        t(
                                "These options apply to this device. The official Webmail and"
                                        + " Exchange pages manage their own sessions.",
                                "這些選項僅適用於本機。校方網頁信箱與 Exchange 的登入狀態由校方管理。")));
        a.space(p, 15);
        a.add(
                p,
                a.button(
                        t("Done", "完成"),
                        true,
                        () -> {
                            a.closeSheet();
                            a.render(true);
                        }));
    }

    void accountRows(LinearLayout list) {
        a.menu(
                list,
                "University",
                "myNTU",
                t("Home shortcut, favorites and language", "首頁捷徑、常用服務與語言"),
                a.myNtu::configure);
        a.menu(
                list,
                "LockKeyhole",
                t("Auto-login", "自動登入"),
                t("One NTU login for COOL, Mail and myNTU", "共用帳密登入 COOL、信箱和 myNTU"),
                this::autoLogin);
        a.menu(
                list,
                "BookOpen",
                a.sync.exists()
                        ? t("COOL account", "COOL 帳號")
                        : t("Connect NTU COOL", "連結 NTU COOL"),
                a.sync.exists() ? a.sync.stamp() : "cool.ntu.edu.tw",
                a.sync::account);
        a.menu(list, "Globe", t("NTU COOL website", "NTU COOL 網頁"), () -> open(CampusUrls.COOL));
        a.menu(list, "Mail", t("NTU Webmail", "臺大信箱"), kind(provider()), () -> a.go(MAIL));
        a.menu(list, "User", t("Choose a mailbox", "選擇信箱"), this::chooseAccount);
        a.menu(
                list,
                "LogOut",
                t("Clear sign-ins", "清除登入紀錄"),
                t("COOL, myNTU, Webmail and native mail", "COOL、myNTU、網頁信箱與原生信箱"),
                this::clear);
    }

    void clear() {
        a.confirm(
                t("Clear sign-ins?", "清除登入紀錄？"),
                t(
                                "Delete local mail folders, including saved drafts and sent copies."
                                        + " ",
                                "也會刪除本機郵件資料夾、草稿與已寄出副本。")
                        + (a.sync.exists()
                                ? t(
                                        "Remove the COOL copy on this phone, including any notes"
                                            + " and changes in that workspace. Back it up first if"
                                            + " needed. Remove saved logins, sign out of mail and"
                                            + " clear website data. Your personal planner stays on"
                                            + " this device.",
                                        "將移除此手機上的 COOL 資料與該空間的筆記及變更，請先備份。也會刪除已儲存的臺大及信箱帳密、登出信箱並清除"
                                                + " App 網站資料，個人計畫保留。")
                                : t(
                                        "Remove your saved login, sign out of native mail and clear"
                                            + " NTU website data in this app. Your planner and your"
                                            + " mailbox on the server stay intact.",
                                        "移除已儲存的帳密、登出原生信箱，並清除 App 內的臺大網站資料。個人計畫與伺服器上的郵件會保留。")),
                t("Clear sign-ins", "清除登入紀錄"),
                true,
                this::clearSessions);
    }

    private void clearSessions() {
        a.closeSheet();
        a.mailbox.signOut();
        new Thread(
                        () -> {
                            if (!MailStorage.clearAll(a.getApplicationContext()))
                                a.runOnUiThread(
                                        () -> {
                                            if (!a.isDestroyed())
                                                a.toast(
                                                        t(
                                                                "Couldn’t confirm local mail folder"
                                                                        + " removal.",
                                                                "無法確認本機郵件資料夾已刪除。"));
                                        });
                        },
                        "clear-device-mail")
                .start();
        a.sync.clear();
        // Remove messages from the visible hierarchy even if the web process never returns.
        a.render(true);
        a.startActivityForResult(CampusActivity.erase(a, a.zh), CLEAR_SESSIONS);
    }

    boolean handleResult(int request, int code, Intent data) {
        if (request == OPEN_COURSE || request == RENEW_COURSE) {
            courseResult(request, code, data);
            return true;
        }
        if (request == SIGN_IN_MAIL) {
            if (data != null && data.getBooleanExtra("savedFailed", false))
                a.sync.saved.studentWebmail(false);
            a.mailbox.webmailResult(
                    code != Activity.RESULT_OK
                            ? WebmailSnapshot.UNAVAILABLE
                            : data == null
                                    ? WebmailSnapshot.CANCELLED
                                    : data.getIntExtra("mailStatus", WebmailSnapshot.CANCELLED));
            return true;
        }
        if (request == OPEN_COOL && data != null && data.getBooleanExtra("savedFailed", false))
            a.sync.setEnabled(false);
        if (request == CLEAR_SESSIONS) {
            if (code == Activity.RESULT_OK
                    && data != null
                    && data.getBooleanExtra("cleared", false))
                a.toast(t("Web sign-ins cleared on this device.", "已清除此裝置上的網頁登入紀錄。"));
            else interrupted(request);
            return true;
        }
        if (request != OPEN_COOL && request != OPEN_MAIL && request != OPEN_MYNTU) return false;
        if (code != Activity.RESULT_OK) interrupted(request);
        else if (data != null && data.getBooleanExtra("cleared", false)) {
            a.sync.webCleared();
            a.mailbox.clearServer();
            a.render(true);
        } else if (request == OPEN_MYNTU) {
            if (data != null && data.getBooleanExtra("savedFailed", false)) {
                a.sync.saved.disablePortal();
                a.toast(
                        t(
                                "myNTU auto-login paused. Check Auto-login in Settings.",
                                "已暫停 myNTU 自動登入，請查看「設定 → 自動登入」。"));
            }
            if (data != null && data.hasExtra("gradeCourse") && a.sync.active()) {
                String id = data.getStringExtra("gradeCourse");
                if (id != null && a.board.find(COURSES, id) != null) {
                    a.go(GRADES);
                    a.selectCourse(id);
                }
                return true;
            }
            if (data != null && data.getBooleanExtra("academicSetup", false)) {
                if (a.sync.saved.stored()) autoLogin();
                else a.sync.saved.setup();
                return true;
            }
            if (data != null && data.getBooleanExtra("portalSignIn", false))
                open(MyNtuSites.signIn(a.myNtu.options().chinese(a.zh)));
            else if (data != null) {
                MyNtuSites.Site site = MyNtuSites.find(data.getStringExtra("portalSite"));
                if (site != null) a.myNtu.visit(site);
            }
        } else if (data != null) {
            if (request == OPEN_MAIL && data.getBooleanExtra("savedFailed", false))
                a.sync.saved.studentWebmail(false);
            handoff(data);
        }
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
                request == OPEN_MYNTU
                        ? t("Back to myNTU", "返回 myNTU")
                        : erase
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
                            if (request == OPEN_MYNTU) a.myNtu.show();
                            else if (erase) clearSessions();
                            else open(mail ? mailUrl() : CampusUrls.SSO);
                        }));
        if (!erase && request != OPEN_MYNTU && provider() != 2) {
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
