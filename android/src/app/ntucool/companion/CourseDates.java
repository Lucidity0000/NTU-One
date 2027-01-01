package app.ntucool.companion;

import static app.ntucool.companion.Board.*;
import static app.ntucool.companion.Design.*;
import static app.ntucool.companion.StudentActivity.*;

import android.app.Dialog;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Per-course Dates. Looking up or selecting a section never creates calendar events. */
final class CourseDates {
    private static final ExecutorService worker = Executors.newFixedThreadPool(2);
    private final StudentActivity a;
    private String id = "", owner = "", cid = "", term = "", key = "", boardKey = "";
    private boolean busy, failed, moreTasks;
    private int generation;
    private LinearLayout card;
    private CourseTimetable current;
    private List<CourseTimetable> choices = new ArrayList<>();

    CourseDates(StudentActivity a) {
        this.a = a;
    }

    private String t(String en, String zh) {
        return a.t(en, zh);
    }

    private boolean showing() {
        return !a.isDestroyed()
                && !a.isFinishing()
                && SINGLE.equals(a.page)
                && EVENTS.equals(a.filter)
                && id.equals(a.courseId)
                && boardKey.equals(a.boardKey())
                && owner.equals(a.connected ? a.prefs.getString("coolOwner", "") : "")
                && a.board.find(COURSES, id) != null;
    }

    private String inferTerm(JSONObject course) {
        String explicit = CourseTimetable.term(str(course, "code") + " " + str(course, "title"));
        if (!explicit.isEmpty()) return explicit;
        Map<String, Integer> votes = new HashMap<>();
        int max = 0;
        String result = CourseTimetable.semester(a.today());
        for (JSONObject task : a.board.rows(TASKS, id)) {
            String due = day(originalDue(task));
            if (due.isEmpty()) continue;
            String semester = CourseTimetable.semester(LocalDate.parse(due));
            int count = votes.getOrDefault(semester, 0) + 1;
            votes.put(semester, count);
            if (count > max) {
                result = semester;
                max = count;
            }
        }
        return result;
    }

    void show(JSONObject course, List<JSONObject> events, int count) {
        String scope = a.connected ? a.prefs.getString("coolOwner", "") : "";
        String courseId = CourseApi.courseId(course);
        boolean reset =
                !a.courseId.equals(id)
                        || !scope.equals(owner)
                        || !cid.equals(courseId)
                        || !boardKey.equals(a.boardKey());
        if (reset) {
            generation++;
            id = a.courseId;
            owner = scope;
            cid = courseId;
            boardKey = a.boardKey();
            term = inferTerm(course);
            key = CourseTimetable.code(str(course, "code") + " " + str(course, "title"));
            moreTasks = busy = failed = false;
            current = CatalogSchedule.remembered(str(course, "catalogSection"));
            if (current != null) {
                term = current.semester;
                key = current.code;
            }
            choices = new ArrayList<>();
        }
        a.section(
                a.main,
                t("Class timetable", "上課時間"),
                a.tool(
                        "RefreshCw",
                        t("Refresh class times", "更新上課時間"),
                        BLUE,
                        18,
                        42,
                        this::refresh));
        card = a.add(a.main, a.pad(a.card(), 14, 12));
        if (reset) refresh();
        else draw();
        a.space(a.main, 15);
        List<JSONObject> tasks = a.board.rows(TASKS, id);
        tasks.removeIf(row -> str(row, "due").isEmpty());
        if (!tasks.isEmpty()) {
            String today = a.today().toString();
            tasks.sort(
                    Comparator.comparing((JSONObject row) -> str(row, "due").compareTo(today) < 0)
                            .thenComparing(
                                    (left, right) ->
                                            str(left, "due").compareTo(today) < 0
                                                    ? str(right, "due").compareTo(str(left, "due"))
                                                    : str(left, "due")
                                                            .compareTo(str(right, "due"))));
            a.section(a.main, t("Deadlines", "截止日期"), null);
            LinearLayout list = a.add(a.main, a.card());
            int n = moreTasks ? Math.min(150, tasks.size()) : Math.min(4, tasks.size());
            for (JSONObject task : tasks.subList(0, n)) {
                String stamp = str(task, "due");
                boolean done = task.optBoolean("done");
                a.menu(
                        list,
                        done ? "CheckCircle2" : "ListChecks",
                        a.label(task),
                        a.relative(stamp)
                                + "  "
                                + clock(stamp)
                                + (done ? t("  ·  Done", "  ·  已完成") : ""),
                        () -> a.edit.openTask(task));
            }
            if (tasks.size() > 4)
                a.add(
                        a.main,
                        a.linkButton(
                                moreTasks ? t("Show fewer", "收合") : t("More deadlines", "更多截止日期"),
                                () -> {
                                    moreTasks = !moreTasks;
                                    a.render(true);
                                }));
            a.space(a.main, 13);
        }
        a.section(
                a.main,
                t("Calendar events", "行事曆活動"),
                a.plus(t("Add event", "新增行程"), () -> a.edit.event(null, id, a.today())));
        if (count == 0)
            a.add(a.main, a.note(t("No events saved for this course.", "這門課尚無已儲存的行程。")));
        else a.eventList(a.main, events, null, count);
    }

    private void draw() {
        if (card == null || !showing()) return;
        card.removeAllViews();
        if (current != null) {
            CourseTimetable info = current;
            LinearLayout head = a.add(card, a.row());
            String source =
                    info.catalog ? t("NTU Course", "臺大課程網") : a.demo ? t("Demo", "範例") : "NTU COOL";
            a.fit(head, a.pill(source, BLUE, LIGHT));
            a.space(head, 9);
            a.fill(head, a.text(section(info), 13, 670, MUTED));
            if (info.catalog && !CatalogSchedule.detailUrl(info).isEmpty())
                a.fit(
                        head,
                        a.tool(
                                "ExternalLink",
                                t("Open catalog listing", "開啟課程頁面"),
                                BLUE,
                                16,
                                40,
                                () -> a.university(CatalogSchedule.detailUrl(info))));
            if (info.catalog
                    && !info.title.isEmpty()
                    && !a.label(a.board.find(COURSES, id)).equals(info.title))
                a.add(card, a.text(info.title, 14, 640, INK));
            for (CourseTimetable.Meeting m : info.rows) {
                a.space(card, 8);
                a.add(card, a.text(m.label(a.zh), 16, 700, INK));
                if (!m.room.isEmpty() || !m.building.isEmpty()) {
                    String room =
                            m.room
                                    + (m.building.isEmpty() || m.room.equals(m.building)
                                            ? ""
                                            : "  " + m.building);
                    LinearLayout line = a.add(card, a.row());
                    a.add(line, a.icon("MapPin", BLUE), 18, 18);
                    a.space(line, 5);
                    a.fill(line, a.pad(a.text(room.trim(), 14, 630, BLUE), 0, 8));
                    a.hit(
                            line,
                            t("Find on campus map ", "在校園地圖搜尋 ") + room,
                            () -> CampusMap.show(a, m.building.isEmpty() ? m.room : m.building));
                }
            }
            ScheduleImport.Term range = range(info);
            if (range.known()) a.add(card, a.note(range.first + "  –  " + range.last));
            if (!info.notes.isEmpty())
                a.add(
                        card,
                        a.linkButton(t("Dated syllabus entries", "課程進度與日期"), () -> notes(info)));
            if (info.rows.isEmpty())
                a.add(
                        card,
                        a.note(
                                t(
                                        "No weekly times were published for this section.",
                                        "這個班次沒有公布每週上課時間。")));
            else if (info.limited)
                a.add(
                        card,
                        a.note(
                                t(
                                        "Intensive course. Check the individual dates in the"
                                                + " catalog.",
                                        "密集課程，請在課程網確認各次上課日期。")));
            else {
                a.space(card, 10);
                a.add(card, a.button(t("Import class dates", "匯入上課日期"), true, () -> review(info)));
            }
        }
        if (busy) a.add(card, a.note(t("Checking class times…", "正在查詢上課時間…")));
        else if (failed)
            a.add(
                    card,
                    a.note(
                            t(
                                    "Couldn’t refresh the timetable. Check the term or retry.",
                                    "無法更新課表，請確認學期或重試。")));
        else if (current == null)
            a.add(
                    card,
                    a.note(
                            choices.isEmpty()
                                    ? t(
                                            "No weekly times found. Look up the course by name,"
                                                    + " code or serial number.",
                                            "找不到每週上課時間，請用課名、課號或流水號查詢。")
                                    : t(
                                            "Choose the matching course and section in NTU Course.",
                                            "請在臺大課程網選擇正確的課程與班次。")));
        if (!busy)
            a.add(
                    card,
                    a.linkButton(
                            choices.isEmpty()
                                    ? t("Find in NTU Course", "查詢臺大課程網")
                                    : t("Choose a section", "選擇班次"),
                            this::find));
        if (!busy && !str(a.board.find(COURSES, id), "catalogSection").isEmpty())
            a.add(card, a.linkButton(t("Forget selected section", "取消已選班次"), this::forget));
    }

    private String section(CourseTimetable row) {
        return (row.semester + "  " + row.code + (row.section.isEmpty() ? "" : "–" + row.section))
                .trim();
    }

    private void notes(CourseTimetable info) {
        LinearLayout sheet = a.sheet(t("Dated syllabus entries", "課程進度與日期"));
        a.add(
                sheet,
                a.note(
                        t(
                                "For reference only. These descriptions don’t create extra calendar"
                                        + " events.",
                                "僅供參考。這些說明不會額外建立行程。")));
        for (String note : info.notes) {
            a.space(sheet, 10);
            a.add(sheet, a.text(note, 14, 540, INK));
        }
    }

    private void refresh() {
        if (busy || !showing()) return;
        boolean hasCatalog =
                current != null
                        && current.catalog
                        && !str(a.board.find(COURSES, id), "catalogSection").isEmpty();
        if (a.demo && !hasCatalog) {
            CourseTimetable sample = new CourseTimetable();
            sample.semester = term;
            switch (id) {
                case "ds":
                    sample.periods(2, "34", "新505", "新生教學館");
                    break;
                case "la":
                    sample.periods(1, "67", "新202", "新生教學館");
                    break;
                case "eco":
                    sample.periods(5, "34", "社科101", "社會科學院");
                    break;
                case "ux":
                    sample.periods(4, "567", "資104", "德田館");
                    break;
                case "lit":
                    sample.periods(3, "23", "共302", "共同教學館");
                    break;
                case "bio":
                    sample.periods(4, "34", "生科332", "生命科學館");
                    break;
            }
            current = sample.rows.isEmpty() ? null : sample;
            draw();
            return;
        }
        boolean readCool =
                CoolApi.validId(owner)
                        && CoolApi.validId(GradeRefresh.scope(a.board.find(COURSES, id)));
        if (!hasCatalog && !readCool && (!CoolApi.validId(cid) || key.isEmpty())) {
            draw();
            return;
        }
        busy = true;
        failed = false;
        draw();
        int ticket = ++generation;
        String account = owner, coolId = cid, fallbackKey = key, fallbackTerm = term;
        CourseTimetable saved = hasCatalog ? current : null;
        worker.execute(
                () -> {
                    CourseTimetable table = null, outline = null;
                    String name = fallbackKey, semester = fallbackTerm, group = "";
                    boolean error = false;
                    List<CourseTimetable> matches = new ArrayList<>();
                    if (readCool && saved == null) {
                        try {
                            JSONObject json =
                                    new JSONObject(
                                            Board.text(
                                                    a.getContentResolver()
                                                            .openInputStream(
                                                                    CoolProvider.schedule(
                                                                            account, coolId)),
                                                    100000));
                            if (!coolId.equals(str(json, "cool"))) throw new java.io.IOException();
                            CourseTimetable cool = CourseTimetable.read(json);
                            if (!cool.semester.isEmpty()) semester = cool.semester;
                            if (!cool.code.isEmpty()) name = cool.code;
                            group = cool.section;
                            if (!cool.notes.isEmpty()) {
                                cool.semester = semester;
                                outline = cool;
                            }
                            if (!cool.rows.isEmpty()) {
                                cool.semester = semester;
                                table = cool;
                            }
                        } catch (Exception unavailable) {
                            error = true;
                        }
                    }
                    // Only course identifiers go to automatic public search. User-entered names
                    // require a deliberate Search, and a name match never silently picks a section.
                    if (table == null && (saved != null || !name.isEmpty())) {
                        try {
                            if (saved != null) table = CatalogSchedule.detail(saved);
                            else {
                                matches = CatalogSchedule.search(semester, name);
                                table = CatalogSchedule.exact(matches, coolId, name, group);
                                if (table != null) {
                                    try {
                                        table = CatalogSchedule.detail(table);
                                    } catch (Exception ignored) {
                                    }
                                }
                            }
                            error = false;
                        } catch (Exception unavailable) {
                            error = true;
                        }
                    }
                    if (outline != null) {
                        if (table == null) table = outline;
                        else if (table != outline) table.notes.addAll(0, outline.notes);
                    }
                    finish(ticket, table, matches, name, semester, error);
                });
    }

    private void finish(
            int ticket,
            CourseTimetable table,
            List<CourseTimetable> matches,
            String query,
            String semester,
            boolean error) {
        a.runOnUiThread(
                () -> {
                    if (generation != ticket || a.isDestroyed()) return;
                    busy = false;
                    failed = error;
                    key = query;
                    term = semester;
                    choices = matches;
                    if (table != null || !error) current = table;
                    draw();
                });
    }

    private void find() {
        LinearLayout p = a.sheet(t("NTU Course", "臺大課程網"));
        Dialog dialog = a.dialog;
        JSONObject course = a.board.find(COURSES, id);
        String text = key.isEmpty() ? Board.courseTitle(course, a.zh) : key;
        EditText query =
                a.field(
                        p,
                        t("Course name, code or serial number", "課名、課號或流水號"),
                        CourseTimetable.clean(text, 90),
                        "AC2003",
                        false,
                        90);
        a.space(p, 10);
        EditText semester = a.field(p, t("Semester", "學期"), term, "115-1", false, 5);
        a.space(p, 8);
        a.add(
                p,
                a.note(
                        t(
                                "Search sends only the text above and semester to"
                                        + " course.ntu.edu.tw.",
                                "僅將上方的搜尋文字及學期傳送至 course.ntu.edu.tw。")));
        LinearLayout results = a.column();
        TextView search =
                a.add(
                        p,
                        a.button(
                                t("Search", "搜尋"),
                                true,
                                () -> {
                                    String word = query.getText().toString().trim(),
                                            term = semester.getText().toString().trim();
                                    if (word.isEmpty() || !term.matches("1\\d\\d-[12]")) {
                                        a.toast(
                                                t(
                                                        "Enter a course and a term such as 115-1.",
                                                        "請輸入課程和學期，例如 115-1。"));
                                        return;
                                    }
                                    int ticket = ++generation;
                                    results.removeAllViews();
                                    a.add(results, a.note(t("Searching…", "查詢中…")));
                                    worker.execute(
                                            () -> {
                                                try {
                                                    List<CourseTimetable> rows =
                                                            CatalogSchedule.search(term, word);
                                                    a.runOnUiThread(
                                                            () -> {
                                                                if (generation != ticket
                                                                        || a.dialog != dialog
                                                                        || !showing()) return;
                                                                results.removeAllViews();
                                                                if (rows.isEmpty())
                                                                    a.add(
                                                                            results,
                                                                            a.note(
                                                                                    t(
                                                                                            "No results"
                                                                                                + " in this"
                                                                                                + " term.",
                                                                                            "這個學期沒有符合的課程。")));
                                                                else list(results, rows);
                                                            });
                                                } catch (Exception unavailable) {
                                                    a.runOnUiThread(
                                                            () -> {
                                                                if (generation != ticket
                                                                        || a.dialog != dialog
                                                                        || !showing()) return;
                                                                results.removeAllViews();
                                                                a.add(
                                                                        results,
                                                                        a.note(
                                                                                t(
                                                                                        "Catalog"
                                                                                            + " unavailable."
                                                                                            + " Try again"
                                                                                            + " or open"
                                                                                            + " NTU Course.",
                                                                                        "課程網暫時無法使用。請重試或直接開啟。")));
                                                            });
                                                }
                                            });
                                }));
        query.setOnEditorActionListener((v, action, event) -> search.performClick());
        a.add(p, results);
        if (!choices.isEmpty()) list(results, choices);
        a.add(
                p,
                a.linkButton(
                        t("Open course.ntu.edu.tw", "開啟臺大課程網"),
                        () -> a.university(CourseCatalog.MODERN)));
    }

    private void list(LinearLayout parent, List<CourseTimetable> rows) {
        a.space(parent, 10);
        if (rows.size() >= 30)
            a.add(
                    parent,
                    a.note(
                            t(
                                    "First 30 results. Enter a serial number to narrow the search.",
                                    "顯示前 30 筆。請輸入流水號縮小搜尋範圍。")));
        a.add(
                parent,
                a.note(
                        t(
                                "Tap a section to remember it for this course. Importing dates is"
                                        + " separate.",
                                "點選班次會記住這門課的選擇。匯入日期需另行確認。")));
        LinearLayout box = a.add(parent, a.card());
        for (CourseTimetable row : rows) {
            String label = section(row) + (row.serial.isEmpty() ? "" : "  ·  " + row.serial);
            if (!row.rows.isEmpty())
                label += "\n" + row.rows.get(0).label(a.zh) + "  " + row.rows.get(0).room;
            a.menu(box, "CalendarDays", row.title, label, () -> select(row));
        }
    }

    private void select(CourseTimetable table) {
        if (!showing()) return;
        a.closeSheet();
        term = table.semester;
        key = table.code;
        current = table;
        String selection = CatalogSchedule.selection(table);
        if (!selection.isEmpty() && !a.localReadError) {
            put(a.board.find(COURSES, id), "catalogSection", selection);
            a.save();
        }
        choices.clear();
        failed = false;
        draw();
        refresh();
    }

    private void forget() {
        if (!showing() || a.localReadError) return;
        JSONObject course = a.board.find(COURSES, id);
        course.remove("catalogSection");
        a.save();
        term = inferTerm(course);
        key = CourseTimetable.code(str(course, "code") + " " + str(course, "title"));
        current = null;
        choices.clear();
        failed = false;
        refresh();
    }

    private ScheduleImport.Term range(CourseTimetable table) {
        return new ScheduleImport.Term(a.academicCalendar.data(), table.semester);
    }

    private void review(CourseTimetable table) {
        if (!showing()) return;
        ScheduleImport.Term term = range(table);
        LinearLayout sheet = a.sheet(t("Review class dates", "確認上課日期"));
        a.add(sheet, a.text(Board.courseTitle(a.board.find(COURSES, id), a.zh), 18, 720, INK));
        a.add(sheet, a.note(section(table)));
        if (table.catalog) a.add(sheet, a.note(table.title));
        for (CourseTimetable.Meeting meeting : table.rows)
            a.add(sheet, a.text(meeting.label(a.zh) + "  " + meeting.room, 14, 680, BLUE));
        a.space(sheet, 12);
        a.add(
                sheet,
                a.note(
                        term.known()
                                ? t(
                                        "Using NTU’s teaching dates. Check the instructor’s changes"
                                                + " and exam dates separately.",
                                        "使用臺大校曆的上課起訖日期。請另外確認教師調課與考試日期。")
                                : t(
                                        "No published teaching range for this term. Enter the first"
                                                + " and last dates (YYYY-MM-DD).",
                                        "缺少此學期的上課起訖資料。請輸入開始與結束日期（YYYY-MM-DD）。")));
        a.space(sheet, 8);
        EditText from =
                a.field(
                        sheet,
                        t("First date", "開始日期"),
                        term.known() ? term.first.toString() : "",
                        "YYYY-MM-DD",
                        false,
                        10);
        a.space(sheet, 8);
        EditText until =
                a.field(
                        sheet,
                        t("Last date", "結束日期"),
                        term.known() ? term.last.toString() : "",
                        "YYYY-MM-DD",
                        false,
                        10);
        a.space(sheet, 12);
        a.add(
                sheet,
                a.button(
                        t("Check dates", "檢查日期"),
                        true,
                        () -> {
                            LocalDate first = null, last = null;
                            try {
                                first = LocalDate.parse(from.getText().toString().trim());
                                last = LocalDate.parse(until.getText().toString().trim());
                            } catch (java.time.DateTimeException invalid) {
                                /* Show the same actionable error. */
                            }
                            if (!ScheduleImport.valid(first, last)
                                    || !CourseTimetable.semester(first).equals(table.semester)
                                    || !CourseTimetable.semester(last).equals(table.semester)) {
                                a.toast(
                                        t(
                                                "Enter dates within "
                                                        + table.semester
                                                        + ", earliest first.",
                                                "請依序輸入 " + table.semester + " 學期內的日期。"));
                                return;
                            }
                            confirm(table, first, last);
                        }));
        a.add(sheet, a.linkButton(t("Cancel", "取消"), a::closeSheet));
    }

    private void confirm(CourseTimetable table, LocalDate first, LocalDate last) {
        if (!showing()) return;
        JSONObject course = a.board.find(COURSES, id);
        ScheduleImport plan =
                new ScheduleImport(a.board, course, table, first, last, range(table).closed);
        int n = plan.additions.size();
        if (n == 0) {
            a.toast(
                    plan.duplicates > 0
                            ? t("These classes are already on your calendar.", "這些課程已在行事曆。")
                            : t("No classes in this range.", "這段期間內沒有上課日期。"));
            return;
        }
        boolean send = a.google.publishesEvents();
        StringBuilder summary =
                new StringBuilder(Board.courseTitle(course, a.zh))
                        .append("\n")
                        .append(section(table))
                        .append("\n\n")
                        .append(
                                t(
                                        "This will add " + n + " separate events to NTU One.",
                                        "將在 NTU One 一次建立 " + n + " 個獨立行程。"));
        if (table.catalog && !table.coolId.isEmpty() && !cid.isEmpty() && !cid.equals(table.coolId))
            summary.append("\n")
                    .append(
                            t(
                                    "This section has a different COOL course ID. Double-check your"
                                            + " choice.",
                                    "此班次的 COOL 課程代碼不同，請再次確認。"));
        if (send)
            summary.append("\n")
                    .append(
                            t(
                                    "Google Calendar sync is on. Eligible events will also be sent"
                                            + " to your connected calendar.",
                                    "已開啟 Google 日曆同步。符合條件的行程也會傳送到已連結的日曆。"));
        summary.append("\n")
                .append(
                        t(
                                "Skipped "
                                        + plan.holidays
                                        + " closures and "
                                        + plan.duplicates
                                        + " existing meetings.",
                                "已略過 "
                                        + plan.holidays
                                        + " 次放假或停課及 "
                                        + plan.duplicates
                                        + " 個已有的行程。"))
                .append("\n");
        for (JSONObject event : plan.additions)
            summary.append("\n")
                    .append(str(event, "start").replace('T', ' '))
                    .append("–")
                    .append(clock(str(event, "end")))
                    .append("  ")
                    .append(str(event, "room"));
        a.confirm(
                t("Import " + n + " class dates?", "要匯入 " + n + " 個上課日期嗎？"),
                summary.toString(),
                t("Import " + n + " events", "匯入 " + n + " 個行程"),
                false,
                () -> {
                    if (!showing() || a.localReadError) return;
                    ScheduleImport check =
                            new ScheduleImport(
                                    a.board,
                                    a.board.find(COURSES, id),
                                    table,
                                    first,
                                    last,
                                    range(table).closed);
                    if (!plan.matches(check) || send != a.google.publishesEvents()) {
                        a.toast(
                                t(
                                        "Dates or sync settings changed. Review the new list.",
                                        "日期或同步設定已變更，請再次確認。"));
                        review(table);
                        return;
                    }
                    if (!check.apply(a.board)) {
                        a.toast(
                                t(
                                        "Couldn’t add this many dates. Try a shorter range.",
                                        "無法加入這麼多行程，請縮短日期範圍。"));
                        return;
                    }
                    a.changed();
                    a.toast(t("Added " + n + " class dates", "已新增 " + n + " 個上課日期"));
                });
    }
}
