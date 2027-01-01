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
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/** Secondary Android screens and local search. */
final class Sections {
    private final StudentActivity a;

    Sections(StudentActivity a) {
        this.a = a;
        monthExpanded = defaultSpan() == 0;
    }

    private String t(String en, String tw) {
        return a.t(en, tw);
    }

    private LinearLayout group(LinearLayout root, String title) {
        a.space(root, 18);
        a.add(root, a.pad(a.text(title, 13, 690, MUTED), 3, 0, 3, 9));
        return a.add(root, a.card());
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
                                        : t("On this device", "僅此裝置"),
                        13,
                        500,
                        MUTED));
        if (!a.demo && !a.connected)
            a.add(
                    info,
                    a.tool(
                            "Pencil",
                            t("Edit display name", "編輯顯示名稱"),
                            BLUE,
                            17,
                            44,
                            this::changeName),
                    44,
                    44);
        a.rule(root);
        LinearLayout actions = a.add(root, a.pad(a.row(), 5, 4));
        if (!a.connected) {
            a.fill(
                    actions,
                    a.linkButton(
                            a.demo ? t("Exit demo", "離開範例") : t("View demo", "查看範例"),
                            () -> a.workspace(!a.demo)));
            a.add(actions, new View(a), 1, 20).setBackgroundColor(a.bg(LINE));
        } else {
            a.fill(actions, a.pad(a.text(t("Language", "語言"), 14, 610, INK), 10, 0));
        }
        a.fit(actions, a.pad(a.linkButton(a.zh ? "English" : "繁體中文", this::language), 15, 9));
    }

    private void language() {
        rememberProfile();
        a.zh = !a.zh;
        a.academicCalendar.check(false);
        a.prefs.edit().putBoolean("zh", a.zh).apply();
        NextWidget.changed(a);
        a.closeSheet();
        a.render(true);
    }

    private void calendarButton(LinearLayout root) {
        a.menu(root, "Upload", t("Import calendar", "匯入行事曆"), a.campus::calendar);
    }

    // Rebuild the menu on returning from any nested setting, so changed values are current.
    // Each sheet owns its own lifecycle and sensitive form contents.
    private int profileOffset = -1;

    boolean inProfile() {
        return a.dialog != null && a.dialog.findViewById(R.id.profile_menu) != null;
    }

    void rememberProfile() {
        if (!inProfile()) return;
        View content = a.dialog.findViewById(R.id.profile_menu);
        profileOffset = ((ScrollView) content.getParent()).getScrollY();
    }

    void forgetProfile() {
        profileOffset = -1;
    }

    void returnToProfile() {
        if (profileOffset < 0) return;
        int y = profileOffset;
        forgetProfile();
        showProfile(y);
    }

    void profile() {
        if (PROFILE.equals(a.page)) {
            a.scroll.smoothScrollTo(0, 0);
            return;
        }
        showProfile(0);
    }

    private void showProfile(int y) {
        // A temporary menu must leave the current tab, scroll position and Mail draft intact.
        LinearLayout menu = a.sheet(a.navigation.name(PROFILE));
        menu.setId(R.id.profile_menu);
        profileContent(menu);
        if (y > 0) {
            ScrollView scroll = (ScrollView) menu.getParent();
            scroll.post(() -> scroll.scrollTo(0, y));
        }
    }

    void profileContent(LinearLayout root) {
        identity(a.add(root, a.card()));
        a.navigation.shortcuts(root);
        LinearLayout prefs = group(root, t("Personalize", "個人化"));
        a.menu(
                prefs,
                a.dark ? "Moon" : "Sun",
                t("Dark mode", "深色模式"),
                a.dark
                        ? t("On · Tap for light mode", "已開啟 · 點選切換淺色")
                        : t("Off · Tap for dark mode", "已關閉 · 點選切換深色"),
                () -> {
                    boolean reopen = inProfile();
                    int offset =
                            reopen
                                    ? ((ScrollView)
                                                    a.dialog
                                                            .findViewById(R.id.profile_menu)
                                                            .getParent())
                                            .getScrollY()
                                    : 0;
                    a.closeSheet();
                    a.changeAppearance(!a.dark);
                    a.render(true);
                    NextWidget.changed(a);
                    if (reopen) showProfile(offset);
                });
        a.menu(
                prefs,
                "SlidersHorizontal",
                t("Customize Home", "自訂首頁"),
                t("Sections and shortcuts", "區塊與捷徑"),
                a.homeSettings::show);
        a.menu(
                prefs,
                "PanelsTopLeft",
                t("Bottom bar & start page", "底部導覽列與啟動頁面"),
                t("Starts on ", "啟動時開啟 ") + a.navigation.name(a.navigation.start()),
                a.navigation::edit);
        a.menu(
                prefs,
                "House",
                t("Home screen widget", "主畫面小工具"),
                t("Calendar and to-do widgets", "行事曆和待辦清單小工具"),
                () -> NextWidget.manage(a));
        a.menu(
                prefs,
                "University",
                t("Customize myNTU", "自訂 myNTU"),
                t("Home shortcut, favorites and website language", "首頁捷徑、常用服務與網站語言"),
                a.myNtu::configure);
        LinearLayout planner = group(root, t("Calendar", "行事曆"));
        calendarControls(planner);
        calendarButton(planner);
        a.menu(
                planner,
                "Download",
                t("Export calendar", "匯出行事曆"),
                t("Events and dated tasks only", "僅行程與有截止日期的待辦"),
                a.files::calendar);
        LinearLayout backup = group(root, t("Planner backup", "計畫備份"));
        if (!a.demo)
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
                t("Restore data on this device", "還原此裝置上的資料"),
                a.files::restore);
        a.menu(
                backup,
                "FolderOpen",
                t("Clear course cache", "清除課程快取"),
                t("Opened course pages and temporary files", "已開啟的課程頁面和暫存檔"),
                a.files::clearCourseCache);
        if (a.prefs.getBoolean("upgraded", false)) {
            a.menu(
                    backup,
                    "FolderOpen",
                    t("Open the 1.0 planner", "開啟 1.0 版計畫"),
                    t("Download your previous backup, then restore it here.", "下載舊版備份，再回到這裡還原。"),
                    () -> a.startActivity(new Intent(a, PlannerActivity.class)));
        }
        a.space(root, 15);
        a.add(
                root,
                a.note(
                        t(
                                "Saved on this device. Back up before uninstalling or switching"
                                        + " phones. Times use Asia/Taipei.",
                                "資料儲存在此裝置，請在解除安裝或更換手機前先備份。時間以台北時區為準。")));
        a.campus.accountRows(group(root, t("University accounts", "臺大帳號")));
        LinearLayout about = group(root, a.getString(R.string.app_name));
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
                                    t("This only resets the sample data.", "只會重設範例資料。"),
                                    t("Reset demo", "重設範例"),
                                    true,
                                    () -> {
                                        a.prefs.edit().remove("sample").apply();
                                        a.workspace(true);
                                    }));
        a.space(root, 18);
        String info = t("Independent Android app", "非官方 Android 版");
        try {
            info += " · " + a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
            // The independent app notice remains visible if the version is unavailable.
        }
        a.add(root, a.note(info));
    }

    void help() {
        LinearLayout p = a.sheet(t("Help and support", "使用說明與支援"));
        a.add(p, a.title(t("Using your own courses", "加入自己的課程"), 17));
        a.space(p, 9);
        a.add(
                p,
                a.note(
                        t(
                                "Sign in to NTU COOL from Home. You can also add courses and"
                                        + " deadlines with + or import an .ics file from Tasks.",
                                "從首頁登入 NTU COOL，也可以使用「＋」新增課程和待辦，或從「待辦」匯入 .ics 檔。")));
        a.space(p, 17);
        a.add(p, a.title(t("Grades by course", "各課程成績"), 17));
        a.space(p, 9);
        a.add(
                p,
                a.note(
                        t(
                                "Open Grades and choose a course. Tap a score for published class"
                                    + " statistics. Recorded points use the scores shown here. COOL"
                                    + " may apply course weights.",
                                "在「成績」選擇課程，再點選單項成績即可查看已公布的班級統計。已記錄得分依原始分數計算，COOL 可能採用加權方式。")));
        a.space(p, 17);
        a.add(p, a.title("myNTU", 17));
        a.space(p, 9);
        a.add(
                p,
                a.note(
                        t(
                                "Long-press myNTU on Home to choose a destination, reorder"
                                    + " favorites or change the website language. You can also use"
                                    + " Profile → Customize myNTU.",
                                "長按首頁 myNTU 可選擇捷徑目的地、調整常用服務順序及網站語言。也可前往「個人選單 → 自訂 myNTU」。")));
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
                                "Tap a COOL task to submit or review work. Use the pencil beside it"
                                        + " for notes and grades. Download materials from Course"
                                        + " content. Use Mail to read and reply. Clear sign-ins in"
                                        + " Profile removes the COOL workspace and signs you out of"
                                        + " mail.",
                                "點選 COOL"
                                    + " 待辦即可繳交或查看作業。點旁邊的鉛筆可查看筆記與成績。可從課程內容下載教材，並在「信箱」閱讀與回覆。「個人選單」內的「清除登入紀錄」會移除"
                                    + " COOL 空間並登出信箱。")));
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

    boolean daySelected, monthExpanded;
    LocalDate weekAnchor;

    private int defaultSpan() {
        int n = a.prefs.getInt("calendarSpan", 2);
        return n == 0 || n == 1 ? n : 2;
    }

    int weeks() {
        return defaultSpan() == 1 ? 1 : 2;
    }

    private String spanTitle(int n) {
        return n == 0 ? t("Month", "整月") : n == 1 ? t("One week", "一週") : t("Two weeks", "兩週");
    }

    private void calendarSettings() {
        LinearLayout p = a.sheet(t("Calendar view", "行事曆檢視"));
        a.add(p, a.title(t("Default view", "預設檢視"), 16));
        a.space(p, 10);
        LinearLayout list = a.add(p, a.card());
        for (int n : new int[] {1, 2, 0})
            a.menu(
                    list,
                    defaultSpan() == n ? "CheckCircle2" : "Circle",
                    spanTitle(n),
                    () -> {
                        a.prefs.edit().putInt("calendarSpan", n).apply();
                        monthExpanded = n == 0;
                        weekAnchor = null;
                        a.closeSheet();
                        a.render(false);
                    });
        a.space(p, 14);
        android.widget.CheckBox academic =
                a.loginCheck(
                        a.add(p, a.pad(a.card(), 10, 4)),
                        t("Show NTU academic dates", "顯示臺大校行事曆"),
                        a.academicCalendar.visible(),
                        BLUE);
        academic.setOnCheckedChangeListener(
                (v, on) -> {
                    a.prefs.edit().putBoolean("showAcademic", on).apply();
                    CalendarWidget.changed(a);
                    a.render(true);
                });
    }

    private void calendarControls(LinearLayout p) {
        a.menu(
                p,
                "CalendarRange",
                t("Calendar view", "行事曆檢視"),
                spanTitle(defaultSpan()),
                this::calendarSettings);
        a.menu(p, "CalendarCheck", t("Academic calendar", "校行事曆"), a.academicCalendar::show);
        a.menu(p, "Cloud", t("Google Calendar", "Google 日曆"), a.google.summary(), a.google::show);
    }

    void resetCalendar(boolean openToday) {
        a.selected = a.today();
        daySelected = openToday;
        monthExpanded = defaultSpan() == 0;
        weekAnchor = null;
    }

    void day(LocalDate date) {
        daySelected = true;
        a.selected = date;
        a.limit = 35;
        a.render(false);
    }

    void allDates() {
        daySelected = false;
        a.limit = 35;
        a.render(false);
    }

    void toggleMonth() {
        monthExpanded = !monthExpanded;
        weekAnchor = null;
        a.render(false);
    }

    private void shift(int direction) {
        a.selected =
                monthExpanded
                        ? a.selected.plusMonths(direction)
                        : a.selected.plusWeeks(direction * weeks());
        if (!monthExpanded && weekAnchor != null)
            weekAnchor = weekAnchor.plusWeeks(direction * weeks());
        a.limit = 35;
        a.render(false);
    }

    void calendarFiles() {
        LinearLayout menu = a.sheet(t("Calendar files", "行事曆檔案"));
        calendarControls(menu);
        a.menu(menu, "Upload", t("Import calendar", "匯入行事曆"), a.campus::calendar);
        a.menu(
                menu,
                "Download",
                t("Export calendar", "匯出行事曆"),
                () -> {
                    a.closeSheet();
                    a.files.calendar();
                });
        a.menu(
                menu,
                "Download",
                t("Export to-dos (.ics)", "匯出待辦 (.ics)"),
                () -> {
                    a.closeSheet();
                    a.files.todos();
                });
    }

    void taskCalendar() {
        if (weekAnchor == null
                || a.selected.isBefore(weekAnchor)
                || !a.selected.isBefore(weekAnchor.plusWeeks(weeks())))
            weekAnchor = a.selected.minusDays(a.selected.getDayOfWeek().getValue() - 1);
        TaskCalendar calendar =
                new TaskCalendar(
                        a.board,
                        monthExpanded ? a.selected : weekAnchor,
                        monthExpanded ? 0 : weeks(),
                        a.courseFilter,
                        a.time);
        a.google.range(calendar.first, calendar.weeks * 7);
        boolean school = a.courseFilter.isEmpty() && a.academicCalendar.visible();
        LinearLayout panel = a.add(a.main, a.pad(a.card(), 9, 3, 9, 9));
        LinearLayout head = a.add(panel, a.row());
        LinearLayout title = a.fill(head, a.pad(a.row(), 5, 0));
        title.setMinimumHeight(a.dp(42));
        boolean small =
                a.contentWidth() < 355 || a.getResources().getConfiguration().fontScale > 1.1f;
        String month = a.date(a.selected, small ? "MMM uuuu" : "MMMM uuuu", "uuuu年M月");
        LocalDate end = calendar.first.plusWeeks(calendar.weeks).minusDays(1);
        if (!monthExpanded && end.getMonth() != calendar.first.getMonth())
            month = a.date(calendar.first, "MMM", "M月") + " – " + a.date(end, "MMM", "M月");
        a.fit(title, a.text(month, 16, 730, INK));
        a.space(title, 5);
        a.add(title, a.icon(monthExpanded ? "ChevronUp" : "ChevronDown", BLUE), 16, 16);
        a.hit(
                title,
                (monthExpanded ? t("Collapse calendar", "收合行事曆") : t("Expand calendar", "展開行事曆"))
                        + " · "
                        + month,
                this::toggleMonth);
        a.fit(head, a.linkButton(t("Today", "今天"), () -> day(a.today())));
        a.fit(
                head,
                a.tool(
                        "ChevronLeft",
                        monthExpanded
                                ? t("Previous month", "上個月")
                                : weeks() == 2
                                        ? t("Previous two weeks", "前兩週")
                                        : t("Previous week", "上週"),
                        INK,
                        18,
                        40,
                        () -> shift(-1)));
        a.fit(
                head,
                a.tool(
                        "ChevronRight",
                        monthExpanded
                                ? t("Next month", "下個月")
                                : weeks() == 2 ? t("Next two weeks", "後兩週") : t("Next week", "下週"),
                        INK,
                        18,
                        40,
                        () -> shift(1)));
        LinearLayout weekdays = a.add(panel, a.row());
        for (int i = 0; i < 7; i++) {
            TextView v =
                    a.text(
                            a.date(calendar.first.plusDays(i), small ? "EEEEE" : "EEE", "EEEEE"),
                            11,
                            640,
                            MUTED);
            v.setGravity(Gravity.CENTER);
            a.add(weekdays, v, 0, WRAP, 1);
        }
        a.space(panel, 3);
        for (int week = 0; week < calendar.weeks; week++) {
            LinearLayout row = a.add(panel, a.row());
            for (int col = 0; col < 7; col++) {
                LocalDate cell = calendar.first.plusDays(week * 7L + col);
                if (school) calendar.get(cell).university = a.academicCalendar.on(cell).size();
                if (a.courseFilter.isEmpty()) calendar.get(cell).events += a.google.on(cell).size();
                dateCell(row, cell, calendar.get(cell));
            }
        }
        a.space(panel, 6);
        LinearLayout legend = a.add(panel, a.row());
        legend.setGravity(Gravity.CENTER);
        legendItem(legend, BLUE, t("Tasks due", "到期待辦"));
        a.space(legend, small ? 6 : 10);
        legendItem(legend, RED, t("Late", "逾期"));
        a.space(legend, small ? 6 : 10);
        legendItem(legend, GREEN, t("Events", "行程"));
        if (school) {
            a.space(legend, 10);
            legendItem(legend, 0xffe49a32, t("NTU", "校曆"));
        }
        a.space(a.main, 12);
    }

    private void legendItem(LinearLayout line, int color, String label) {
        a.add(
                line,
                a.round(new View(a), color, 4, 0),
                color == GREEN || color == 0xffe49a32 ? 6 : 11,
                color == GREEN || color == 0xffe49a32 ? 6 : 8);
        a.space(line, 5);
        a.fit(line, a.text(label, 11.5f, 580, MUTED));
    }

    private void dateCell(LinearLayout row, LocalDate cell, TaskCalendar.Day marks) {
        boolean active = daySelected && cell.equals(a.selected);
        boolean today = cell.equals(a.today());
        LinearLayout date = a.add(row, a.pad(a.column(), 0, 4), 0, WRAP, 1);
        date.setGravity(Gravity.CENTER);
        int ink =
                active || today
                        ? BLUE
                        : !monthExpanded || cell.getMonth() == a.selected.getMonth() ? INK : MUTED;
        a.round(date, active || today ? LIGHT : CLEAR, 10, active ? BLUE : 0);
        a.fit(
                date,
                a.text(
                        Integer.toString(cell.getDayOfMonth()),
                        14.5f,
                        active || today || marks.open > 0 ? 760 : 520,
                        ink));
        a.space(date, 3);
        LinearLayout badges = a.add(date, a.row());
        badges.setGravity(Gravity.CENTER);
        badges.setMinimumHeight(a.dp(16));
        int count = marks.count();
        if (count > 0) {
            int bg = marks.overdue ? RED : marks.open > 0 ? BLUE : MUTED;
            TextView pill =
                    a.fit(
                            badges,
                            a.round(
                                    a.pad(
                                            a.text(
                                                    count > 99 ? "99+" : String.valueOf(count),
                                                    11,
                                                    750,
                                                    WHITE),
                                            4,
                                            1),
                                    bg,
                                    8,
                                    0));
            pill.setMinWidth(a.dp(19));
            pill.setGravity(Gravity.CENTER);
            pill.setSingleLine();
        }
        if (marks.events > 0) {
            if (count > 0) a.space(badges, 3);
            a.add(badges, a.round(new View(a), GREEN, 4, 0), 6, 6);
        }
        if (marks.university > 0) {
            if (marks.events > 0 || count > 0) a.space(badges, 2);
            a.add(badges, a.round(new View(a), 0xffe49a32, 4, 0), 6, 6);
        }
        date.setSelected(active);
        String description = a.date(cell, "EEEE, MMMM d", "M月d日 EEEE");
        if (count > 0)
            description +=
                    t(", " + count + (count == 1 ? " task" : " tasks"), "，" + count + " 項待辦");
        if (marks.university > 0) description += t(", academic calendar", "，校行事曆");
        if (marks.overdue) description += t(", overdue", "，有逾期項目");
        else if (marks.done > 0 && marks.open == 0) description += t(", all complete", "，已全數完成");
        if (marks.events > 0)
            description +=
                    t(
                            ", " + marks.events + (marks.events == 1 ? " event" : " events"),
                            "，" + marks.events + " 個行程");
        a.hit(
                date,
                description,
                () -> {
                    if (active) allDates();
                    else day(cell);
                });
    }

    void dayList(boolean latest) {
        List<JSONObject> tasks = TaskCalendar.on(a.board, TASKS, a.selected, a.courseFilter);
        List<JSONObject> events = TaskCalendar.on(a.board, EVENTS, a.selected, a.courseFilter);
        if (latest) java.util.Collections.reverse(tasks);
        boolean academic =
                a.courseFilter.isEmpty()
                        && a.academicCalendar.visible()
                        && !a.academicCalendar.on(a.selected).isEmpty();
        boolean google = a.courseFilter.isEmpty() && !a.google.on(a.selected).isEmpty();
        if (tasks.isEmpty() && events.isEmpty() && !academic && !google) {
            a.empty(
                    a.main,
                    "CalendarDays",
                    t("Nothing scheduled", "沒有行程"),
                    t("Add a class, study session or deadline.", "可新增課程、讀書時間或待辦。"),
                    t("Add event", "新增行程"),
                    () -> a.edit.event(null, a.courseFilter, a.selected));
            return;
        }
        if (!tasks.isEmpty()) {
            a.add(
                    a.main,
                    a.pad(
                            a.text(t("Tasks due", "到期待辦") + " · " + tasks.size(), 16, 730, BLUE),
                            2,
                            9));
            a.taskList(a.main, tasks, Math.min(a.limit, tasks.size()));
        }
        if (!events.isEmpty()) {
            if (!tasks.isEmpty()) a.space(a.main, 6);
            a.add(
                    a.main,
                    a.pad(a.text(t("Events", "行程") + " · " + events.size(), 16, 730, GREEN), 2, 9));
            a.eventList(a.main, events, a.selected, Math.min(a.limit, events.size()));
        }
        if (google) a.google.daily(a.selected, false);
        if (academic) a.academicCalendar.daily(a.selected);
        a.loadMore(Math.max(tasks.size(), events.size()));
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
                                    a.edit.openTask(o);
                                    break;
                                case EVENTS:
                                    a.edit.eventDetail(o, null);
                                    break;
                                case NEWS:
                                    post(o);
                                    break;
                                default:
                                    a.grades.detail(o);
                            }
                        });
                if (++found >= 30) return;
            }
        }
        if (found == 0) a.add(results, a.note(t("No matches found.", "找不到符合的項目。")));
    }
}
