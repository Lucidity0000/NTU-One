package app.ntucool.companion;

import static app.ntucool.companion.Board.*;
import static app.ntucool.companion.Design.*;
import static app.ntucool.companion.StudentActivity.*;

import android.content.Intent;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.IOException;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Secondary Android screens and local search. */
final class Sections {
    private final StudentActivity a;

    Sections(StudentActivity a) {
        this.a = a;
    }

    private String t(String en, String tw) {
        return a.t(en, tw);
    }

    private LinearLayout group(String title) {
        a.space(a.main, 15);
        a.add(a.main, a.pad(a.text(title, 13, 690, MUTED), 3, 0, 3, 9));
        return a.add(a.main, a.card());
    }

    private void identity(LinearLayout root) {
        LinearLayout info = a.add(root, a.pad(a.row(), 14, 14));
        if (a.demo) a.add(info, a.round(a.picture("alex"), 0xffffdfa4, 26, 0), 49, 49);
        else {
            TextView initial =
                    a.text(
                            a.who()
                                    .substring(0, a.who().offsetByCodePoints(0, 1))
                                    .toUpperCase(Locale.ROOT),
                            21,
                            760,
                            BLUE);
            initial.setGravity(Gravity.CENTER);
            a.add(info, a.round(initial, LIGHT, 26, 0), 49, 49);
        }
        a.space(info, 13);
        LinearLayout panel = a.fill(info, a.column());
        a.add(panel, a.truncate(a.text(a.who(), 17, 720, INK), 2));
        a.space(panel, 4);
        a.add(
                panel,
                a.text(
                        a.demo
                                ? t("Demo · Sample courses", "範例模式 · 課程範例")
                                : a.connected
                                        ? "NTU COOL · " + a.sync.stamp()
                                        : t("Personal planner · On this device", "個人計畫 · 僅此裝置"),
                        13,
                        500,
                        MUTED));
    }

    private void switchMode(LinearLayout root) {
        a.menu(
                root,
                "User",
                a.demo || a.connected
                        ? t("Use personal planner", "使用個人計畫")
                        : t("View demo", "查看範例"),
                () -> a.workspace(!a.demo && !a.connected));
    }

    private void language(LinearLayout root) {
        a.menu(
                root,
                "Languages",
                a.zh ? "English" : "繁體中文",
                () -> {
                    a.zh = !a.zh;
                    a.prefs.edit().putBoolean("zh", a.zh).apply();
                    NextWidget.changed(a);
                    a.closeSheet();
                    a.render(true);
                });
    }

    private void calendarButton(LinearLayout root) {
        a.menu(root, "Upload", t("Import calendar", "匯入行事曆"), a.campus::calendar);
    }

    private void portal(LinearLayout root) {
        a.menu(
                root,
                "BookOpen",
                a.sync.exists()
                        ? t("COOL account", "COOL 帳號")
                        : t("Connect NTU COOL", "連結 NTU COOL"),
                a.sync.exists() ? a.sync.stamp() : null,
                a.sync::account);
        a.menu(
                root,
                "Globe",
                t("NTU COOL website", "NTU COOL 網頁"),
                () -> a.university(CampusUrls.COOL));
        a.menu(root, "Mail", t("NTU Webmail", "臺大信箱"), () -> a.go(MAIL));
    }

    void profile() {
        LinearLayout panel = a.sheet(t("My planner", "我的計畫"));
        LinearLayout links = a.add(panel, a.card());
        identity(links);
        switchMode(links);
        calendarButton(links);
        language(links);
        a.menu(links, "Settings", t("Settings", "設定"), () -> a.go(SETTINGS));
        a.menu(links, "Ellipsis", t("More tools", "更多工具"), () -> a.go(MORE));
        portal(links);
    }

    void more() {
        a.pageTitle(t("More", "更多"), null);
        LinearLayout person = a.add(a.main, a.card());
        identity(person);
        switchMode(person);
        LinearLayout classTools = group(t("Course tools", "課程工具"));
        a.menu(classTools, "Megaphone", t("Announcements", "公告"), () -> a.go(NEWS));
        a.menu(classTools, "GraduationCap", t("Grades", "成績"), () -> a.go(GRADES));
        calendarButton(classTools);
        portal(classTools);
        LinearLayout manage = group(t("Preferences", "偏好設定"));
        a.menu(
                manage,
                "Settings",
                t("Settings", "設定"),
                t("Name, planner backups and calendar", "姓名、計畫備份及行事曆"),
                () -> a.go(SETTINGS));
        language(manage);
        a.menu(manage, "CircleHelp", t("Help and support", "使用說明與支援"), this::help);
    }

    void settings() {
        a.pageTitle(t("Settings", "設定"), null);
        LinearLayout prefs = a.add(a.main, a.card());
        identity(prefs);
        if (!a.demo && !a.connected)
            a.menu(prefs, "Pencil", t("Edit display name", "編輯顯示名稱"), this::changeName);
        switchMode(prefs);
        language(prefs);
        a.menu(
                prefs,
                "PanelsTopLeft",
                t("Home screen widget", "主畫面小工具"),
                t("Show the next deadline and a Mail shortcut", "顯示下一個截止時間和信箱捷徑"),
                () -> NextWidget.pin(a));
        LinearLayout university = group(t("University accounts", "臺大帳號"));
        a.campus.accountRows(university);
        LinearLayout planner = group(t("Calendar", "行事曆"));
        calendarButton(planner);
        a.menu(
                planner,
                "Download",
                t("Export calendar", "匯出行事曆"),
                t("Events and dated tasks only", "僅行程與有截止日期的待辦"),
                a.files::calendar);
        LinearLayout backup = group(t("Planner backup", "計畫備份"));
        if (a.demo)
            a.menu(
                    backup,
                    "User",
                    t("Use personal planner", "使用個人計畫"),
                    t("Backups are for your personal data.", "備份僅供個人資料使用。"),
                    () -> a.workspace(false));
        else
            a.menu(
                    backup,
                    "Download",
                    t("Download backup", "下載備份"),
                    t("Includes notes and grades", "包含私人筆記與成績"),
                    a.files::backup);
        a.menu(
                backup,
                "RotateCcw",
                t("Restore backup", "還原備份"),
                t("Restore to the personal planner", "將備份還原至個人計畫"),
                a.files::restore);
        if (a.prefs.getBoolean("upgraded", false)) {
            a.menu(
                    backup,
                    "FolderOpen",
                    t("Open the 1.0 planner", "開啟 1.0 版計畫"),
                    t("Download your previous backup, then restore it here.", "下載舊版備份，再回到這裡還原。"),
                    () -> a.startActivity(new Intent(a, PlannerActivity.class)));
        }
        a.space(a.main, 15);
        a.add(
                a.main,
                a.note(
                        t(
                                "Saved on this device. Back up before uninstalling or switching"
                                        + " phones. Times use Asia/Taipei.",
                                "資料儲存在此裝置，請在解除安裝或更換手機前先備份。時間以台北時區為準。")));
        LinearLayout about = group(t("NTU COOL Companion", "NTU COOL 學習助手"));
        a.menu(about, "CircleHelp", t("Help and support", "使用說明與支援"), this::help);
        a.menu(about, "FileText", t("Open-source licenses", "開放原始碼授權"), this::licenses);
        if (a.demo)
            a.menu(
                    about,
                    "RotateCcw",
                    t("Reset demo", "重設範例"),
                    () ->
                            a.confirm(
                                    t("Reset demo?", "重設範例？"),
                                    t(
                                            "This resets sample data only. Your personal planner"
                                                    + " stays intact.",
                                            "只會重設範例，個人計畫不受影響。"),
                                    t("Reset demo", "重設範例"),
                                    true,
                                    () -> {
                                        a.prefs.edit().remove("sample").apply();
                                        a.workspace(true);
                                    }));
        a.space(a.main, 18);
        a.add(
                a.main,
                a.note(t("Independent Android app · Version 1.3.1", "非官方 Android 版 · 1.3.1")));
    }

    void help() {
        LinearLayout p = a.sheet(t("Help and support", "使用說明與支援"));
        a.add(p, a.title(t("Using your own courses", "加入自己的課程"), 17));
        a.space(p, 9);
        a.add(
                p,
                a.note(
                        t(
                                "Tap the profile picture and choose Use personal planner. Add"
                                    + " courses and deadlines with +, or choose Import calendar and"
                                    + " select an .ics file from NTU COOL.",
                                "點選頭像後選擇「使用個人計畫」。可使用「＋」新增課程和待辦，或選擇「匯入行事曆」載入 NTU COOL 的 .ics 檔。")));
        a.space(p, 17);
        a.add(p, a.title(t("Getting a calendar file", "取得行事曆檔案"), 17));
        a.space(p, 9);
        a.add(
                p,
                a.note(
                        t(
                                "Open NTU COOL calendar below. Use Calendar Feed if available, then"
                                    + " download the linked file. Keep the private feed URL to"
                                    + " yourself. Reimport an updated file to refresh deadlines.",
                                "點選下方「開啟 NTU COOL"
                                    + " 行事曆」，若有「行事曆摘要」功能可下載連結中的檔案。請妥善保管私人訂閱網址。再次匯入最新檔案即可更新截止時間。")));
        a.space(p, 15);
        a.add(
                p,
                a.note(
                        t(
                                "Use Mail to read and reply. Official pages inside the app handle"
                                    + " submissions, Exchange and attachments. Clear sign-ins in"
                                    + " Settings removes the COOL workspace and signs you out of"
                                    + " mail.",
                                "在「信箱」閱讀與回覆。請在內建校方網頁繳交作業、使用 Exchange 或管理附件。「設定」內的「清除登入紀錄」會移除 COOL"
                                        + " 空間並登出信箱。")));
        a.space(p, 20);
        LinearLayout links = a.add(p, a.card());
        a.menu(
                links,
                "Mail",
                t("NTU Mail help", "臺大信箱說明"),
                () -> a.university(CampusUrls.MAIL_HELP));
        a.menu(
                links,
                "CalendarDays",
                t("Open NTU COOL calendar", "開啟 NTU COOL 行事曆"),
                () -> a.university(PORTAL + "/calendar"));
        a.menu(
                links,
                "CircleHelp",
                t("Teaching and learning support", "數位教學支援"),
                () -> a.university("https://www.dlc.ntu.edu.tw/"));
    }

    void licenses() {
        LinearLayout view = a.sheet(t("Open-source licenses", "開放原始碼授權"));
        try {
            a.add(
                    view,
                    a.text(
                            Board.text(a.getAssets().open("planner/notices.txt"), 150000),
                            12,
                            460,
                            INK));
        } catch (IOException missing) {
            a.closeSheet();
            a.toast(t("Unable to open licenses.", "無法開啟授權資訊。"));
        }
    }

    void changeName() {
        LinearLayout p = a.sheet(t("Edit display name", "編輯顯示名稱"));
        EditText name =
                a.field(p, t("Display name", "顯示名稱"), a.name, t("Student", "同學"), false, 48);
        a.add(
                p,
                a.button(
                        t("Save", "儲存"),
                        true,
                        () -> {
                            a.name = name.getText().toString().trim();
                            a.prefs.edit().putString("name", a.name).apply();
                            a.closeSheet();
                            a.render(true);
                        }));
    }

    void calendar() {
        LinearLayout actions = a.row();
        a.fit(
                actions,
                a.tool(
                        "Download",
                        t("Export calendar", "匯出行事曆"),
                        MUTED,
                        20,
                        40,
                        a.files::calendar));
        a.fit(actions, a.plus(t("Add event or task", "新增行程或待辦"), this::addOnDay));
        a.pageTitle(t("Calendar", "行事曆"), actions);
        LinearLayout month = a.add(a.main, a.pad(a.card(), 11, 10, 11, 14));
        LinearLayout head = a.add(month, a.row());
        a.fill(head, a.pad(a.title(a.date(a.selected, "MMMM uuuu", "uuuu年M月"), 17), 5, 0));
        a.fit(head, a.linkButton(t("Today", "今天"), () -> day(a.today())));
        a.fit(
                head,
                a.tool(
                        "ChevronLeft",
                        t("Previous month", "上個月"),
                        INK,
                        18,
                        34,
                        () -> day(a.selected.minusMonths(1))));
        a.fit(
                head,
                a.tool(
                        "ChevronRight",
                        t("Next month", "下個月"),
                        INK,
                        18,
                        34,
                        () -> day(a.selected.plusMonths(1))));
        LocalDate d = a.selected.withDayOfMonth(1);
        LocalDate start = d.minusDays(d.getDayOfWeek().getValue() - 1);
        LocalDate last = d.plusMonths(1);
        LinearLayout weekdays = a.add(month, a.row());
        for (int i = 0; i < 7; i++) {
            TextView v = a.text(a.date(start.plusDays(i), "EEE", "EEEEE"), 11.4f, 650, MUTED);
            v.setGravity(Gravity.CENTER);
            a.add(weekdays, v, 0, 33, 1);
        }
        Set<String> dates = new HashSet<>();
        for (JSONObject task : a.board.tables.get(TASKS).values())
            dates.add(Board.day(str(task, "due")));
        LocalDate until = start.plusDays(42);
        for (JSONObject e : a.board.tables.get(EVENTS).values()) {
            LocalDate first = LocalDate.parse(Board.day(str(e, "start"))),
                    finish = LocalDate.parse(Board.day(str(e, "end")));
            if (first.isAfter(until)) continue;
            String repeated = str(e, "weeklyUntil");
            if (repeated.isEmpty()) {
                if (finish.isBefore(start)) continue;
                if (str(e, "end").endsWith("T00:00") && finish.isAfter(first))
                    finish = finish.minusDays(1);
                LocalDate where = first.isBefore(start) ? start : first;
                for (; !where.isAfter(finish) && where.isBefore(until); where = where.plusDays(1))
                    dates.add(where.toString());
            } else {
                for (LocalDate test = start; test.isBefore(until); test = test.plusDays(1)) {
                    if (!Board.occurs(e, test).isEmpty()) dates.add(test.toString());
                }
            }
        }
        for (int week = 0; start.plusWeeks(week).isBefore(last); week++) {
            LinearLayout row = a.add(month, a.row());
            for (int col = 0; col < 7; col++) {
                LocalDate cell = start.plusDays(week * 7L + col);
                boolean active = cell.equals(a.selected), today = cell.equals(a.today());
                boolean marked = dates.contains(cell.toString());
                LinearLayout date = a.column();
                date.setGravity(Gravity.CENTER);
                int color =
                        active
                                ? WHITE
                                : today ? BLUE : cell.getMonth() == d.getMonth() ? INK : 0xff8793a5;
                a.round(date, active ? BLUE : today ? LIGHT : CLEAR, 11, 0);
                a.space(date, 5);
                a.fit(
                        date,
                        a.text(
                                Integer.toString(cell.getDayOfMonth()),
                                14,
                                active || today ? 730 : 520,
                                color));
                a.space(date, 3);
                a.add(
                        date,
                        a.round(new View(a), marked ? (active ? WHITE : BLUE) : CLEAR, 4, 0),
                        5,
                        5);
                date.setSelected(active);
                a.hit(
                        date,
                        a.date(cell, "EEEE, MMMM d", "M月d日 EEEE")
                                + (marked ? t(", scheduled", "，有行程") : ""),
                        () -> day(cell));
                a.add(row, date, 0, 43, 1);
            }
        }
        a.space(a.main, 14);
        a.section(
                a.main,
                a.date(a.selected, "EEE, MMMM d", "M月d日 EEEE"),
                a.linkButton(t("Add event", "新增行程"), () -> a.edit.event(null, "", a.selected)));
        List<JSONObject> events = a.board.on(EVENTS, a.selected),
                tasks = a.board.on(TASKS, a.selected);
        if (events.isEmpty() && tasks.isEmpty())
            a.empty(
                    a.main,
                    "CalendarDays",
                    t("Nothing scheduled", "沒有行程"),
                    t("Add a class, study session or deadline.", "可新增課程、讀書時間或待辦。"),
                    t("Add to calendar", "加入行事曆"),
                    this::addOnDay);
        else {
            a.eventList(a.main, events, a.selected, Math.min(a.limit, events.size()));
            if (!tasks.isEmpty()) {
                a.space(a.main, 12);
                a.taskList(a.main, tasks, Math.min(a.limit, tasks.size()));
            }
            a.loadMore(Math.max(tasks.size(), events.size()));
        }
        a.space(a.main, 12);
        a.add(a.main, a.linkButton(t("Import calendar", "匯入行事曆"), a.campus::calendar));
    }

    void day(LocalDate date) {
        a.selected = date;
        a.limit = 35;
        a.render(true);
    }

    void addOnDay() {
        LinearLayout list = a.sheet(a.date(a.selected, "EEEE, MMM d", "M月d日 EEEE"));
        a.menu(
                list,
                "CalendarPlus",
                t("Add event", "新增行程"),
                () -> a.edit.event(null, "", a.selected));
        a.menu(list, "ListChecks", t("Add task", "新增待辦"), () -> a.edit.task(null, "", a.selected));
    }

    void news() {
        a.pageTitle(
                t("Announcements", "公告"),
                a.tool(
                        "CheckCheck",
                        t("Mark all as read", "全部標記為已讀"),
                        BLUE,
                        21,
                        42,
                        () -> {
                            for (JSONObject o : a.board.tables.get(NEWS).values())
                                put(o, "read", true);
                            a.changed();
                            a.toast(t("All caught up", "已全部讀取"));
                        }));
        if (a.board.size(NEWS) == 0) {
            a.empty(
                    a.main,
                    "Megaphone",
                    t("Course announcements", "課程公告"),
                    t(
                            "See the latest messages from your instructors on NTU COOL.",
                            "前往 NTU COOL 查看老師的最新公告。"),
                    a.connected ? t("Refresh", "更新") : t("Connect NTU COOL", "連結 NTU COOL"),
                    a.connected ? a.sync::refresh : a.sync::account);
            return;
        }
        LinearLayout filters = a.add(a.main, a.row());
        boolean saved = a.filter.equals("saved");
        a.fill(
                filters,
                a.button(
                        t("All", "全部"),
                        !saved,
                        () -> {
                            a.filter = "all";
                            a.render(false);
                        }));
        a.space(filters, 9);
        a.fill(
                filters,
                a.button(
                        t("Saved", "已儲存"),
                        saved,
                        () -> {
                            a.filter = "saved";
                            a.render(false);
                        }));
        a.space(a.main, 16);
        List<JSONObject> list = a.board.rows(NEWS, null);
        if (saved) list.removeIf(o -> !o.optBoolean("saved"));
        if (list.isEmpty()) a.add(a.main, a.note(t("No saved announcements.", "尚無儲存的公告。")));
        else posts(a.main, list, a.limit);
        a.loadMore(list.size());
    }

    void posts(LinearLayout root, List<JSONObject> list, int limit) {
        LinearLayout card = a.add(root, a.card());
        for (int i = 0; i < Math.min(limit, list.size()); i++) {
            if (i > 0) a.rule(card);
            JSONObject post = list.get(i), c = a.board.course(post);
            LinearLayout content = a.add(card, a.pad(a.column(), 16, 15));
            LinearLayout header = a.add(content, a.row());
            if (!post.optBoolean("read")) {
                a.add(header, a.round(new View(a), BLUE, 4, 0), 7, 7);
                a.space(header, 6);
            }
            a.fill(header, a.truncate(a.text(a.label(c), 12, 640, a.color(c)), 1));
            a.fit(header, a.text(a.relative(str(post, "posted")), 12, 500, MUTED));
            a.space(content, 7);
            a.add(content, a.truncate(a.text(a.label(post), 15, 680, INK), 2));
            a.space(content, 5);
            a.add(content, a.truncate(a.text(a.item(post, "body"), 13, 490, MUTED), 2));
            a.hit(content, null, () -> post(post));
        }
    }

    void post(JSONObject post) {
        put(post, "read", true);
        a.save();
        a.render(true);
        LinearLayout p = a.sheet(a.label(post));
        a.add(
                p,
                a.text(
                        a.label(a.board.course(post)) + " · " + a.due(str(post, "posted")),
                        13,
                        600,
                        MUTED));
        a.space(p, 16);
        TextView body = a.text(a.item(post, "body"), 15, 490, INK);
        body.setLineSpacing(a.dp(5), 1.1f);
        body.setTextIsSelectable(true);
        a.add(p, body);
        a.space(p, 18);
        if (!CampusUrls.item(str(post, "url")).isEmpty()) {
            a.add(
                    p,
                    a.button(
                            t("View on NTU COOL", "前往 NTU COOL"),
                            false,
                            () -> a.university(str(post, "url"))));
            a.space(p, 8);
        }
        boolean saved = post.optBoolean("saved");
        a.add(
                p,
                a.button(
                        saved ? t("Remove bookmark", "移除書籤") : t("Save announcement", "儲存公告"),
                        false,
                        () -> {
                            put(post, "saved", !saved);
                            a.changed();
                        }));
    }

    static String number(double v) {
        return v == (long) v ? Long.toString((long) v) : Double.toString(v);
    }

    void grades() {
        a.pageTitle(
                t("Grades", "成績"), a.plus(t("Add grade", "新增成績"), () -> a.edit.grade(null, "")));
        a.add(
                a.main,
                a.note(
                        t(
                                "Personal records. Check NTU COOL for official grades.",
                                "這是個人紀錄，正式成績請至 NTU COOL 查詢。")));
        a.space(a.main, 15);
        List<JSONObject> list = a.board.rows(GRADES, null);
        if (list.isEmpty()) {
            a.empty(
                    a.main,
                    "GraduationCap",
                    t("Record a grade", "記錄成績"),
                    t("Track scores by course.", "依課程記錄成績。"),
                    t("Add grade", "新增成績"),
                    () -> a.edit.grade(null, ""));
        } else {
            double total = 0, score = 0;
            for (JSONObject g : list) {
                total += g.optDouble("total");
                score += g.optDouble("score");
            }
            LinearLayout summary = a.add(a.main, a.pad(a.round(a.column(), LIGHT, 16, 0), 19, 18));
            a.add(summary, a.text(t("Total points earned", "得分比例"), 13, 610, BLUE));
            a.space(summary, 5);
            a.add(
                    summary,
                    a.text(String.format(Locale.US, "%.1f%%", 100 * score / total), 28, 760, INK));
            a.space(a.main, 15);
            gradeRows(a.main, list, a.limit);
            a.loadMore(list.size());
        }
        a.space(a.main, 12);
        a.add(
                a.main,
                a.linkButton(
                        t("View official grades", "查看正式成績"),
                        () -> a.university(PORTAL + "/grades")));
    }

    void gradeRows(LinearLayout root, List<JSONObject> list, int limit) {
        LinearLayout card = a.add(root, a.card());
        for (int i = 0; i < Math.min(limit, list.size()); i++) {
            JSONObject g = list.get(i);
            if (i > 0) a.rule(card);
            LinearLayout r = a.add(card, a.pad(a.row(), 14, 15));
            LinearLayout left = a.fill(r, a.column());
            a.add(left, a.truncate(a.text(a.label(g), 15, 670, INK), 2));
            a.space(left, 5);
            a.add(
                    left,
                    a.truncate(
                            a.text(
                                    a.label(a.board.course(g)) + " · " + a.relative(str(g, "date")),
                                    12,
                                    510,
                                    MUTED),
                            2));
            a.space(r, 8);
            a.fit(
                    r,
                    a.pill(
                            number(g.optDouble("score")) + " / " + number(g.optDouble("total")),
                            GREEN,
                            0xffe1f6ef));
            a.hit(r, null, () -> a.edit.grade(g, str(g, "courseId")));
        }
    }

    void search() {
        LinearLayout p = a.sheet(t("Search", "搜尋"));
        EditText input =
                a.field(
                        p,
                        t("Search your planner", "搜尋計畫"),
                        "",
                        t("Courses, tasks, events…", "課程、待辦、行程…"),
                        false,
                        120);
        LinearLayout results = a.add(p, a.column());
        input.addTextChangedListener(
                new TextWatcher() {
                    public void beforeTextChanged(CharSequence s, int i, int n, int after) {}

                    public void afterTextChanged(Editable s) {}

                    public void onTextChanged(CharSequence s, int i, int before, int n) {
                        results(results, s.toString().trim().toLowerCase(Locale.ROOT));
                    }
                });
        results(results, "");
        input.requestFocus();
    }

    private void results(LinearLayout results, String query) {
        results.removeAllViews();
        String[] keys = {COURSES, TASKS, EVENTS, NEWS, GRADES};
        String[] labels = {
            t("Course", "課程"),
            t("Task", "待辦"),
            t("Event", "行程"),
            t("Announcement", "公告"),
            t("Grade", "成績")
        };
        String[] icons = {"BookOpen", "ListChecks", "CalendarDays", "Megaphone", "GraduationCap"};
        int found = 0;
        for (int i = 0; i < keys.length; i++) {
            String k = keys[i];
            for (JSONObject o : a.board.tables.get(k).values()) {
                if (!query.isEmpty()) {
                    boolean matches = false;
                    for (String name :
                            new String[] {
                                "title",
                                "titleZh",
                                "teacher",
                                "teacherZh",
                                "code",
                                "room",
                                "roomZh",
                                "body",
                                "bodyZh",
                                "memo",
                                "notes"
                            })
                        if (str(o, name).toLowerCase(Locale.ROOT).contains(query)) {
                            matches = true;
                            break;
                        }
                    if (!matches) continue;
                }
                a.menu(
                        results,
                        icons[i],
                        a.label(o),
                        labels[i],
                        () -> {
                            switch (k) {
                                case COURSES:
                                    a.course(str(o, "id"));
                                    break;
                                case TASKS:
                                    a.edit.taskDetail(o);
                                    break;
                                case EVENTS:
                                    a.edit.eventDetail(o, null);
                                    break;
                                case NEWS:
                                    post(o);
                                    break;
                                default:
                                    a.edit.grade(o, str(o, "courseId"));
                            }
                        });
                if (++found >= 30) return;
            }
        }
        if (found == 0) a.add(results, a.note(t("No matches found.", "找不到符合的項目。")));
    }
}
