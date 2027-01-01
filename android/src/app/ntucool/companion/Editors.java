package app.ntucool.companion;

import static app.ntucool.companion.Board.*;
import static app.ntucool.companion.Design.*;
import static app.ntucool.companion.StudentActivity.*;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.text.InputType;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/** Native entry forms keep uncommitted values out of the saved board. */
final class Editors {
    private final StudentActivity a;

    Editors(StudentActivity app) {
        a = app;
    }

    private String t(String en, String zh) {
        return a.t(en, zh);
    }

    private String value(EditText input) {
        return input.getText().toString().trim();
    }

    private boolean missing(EditText input) {
        if (!value(input).isEmpty()) return false;
        input.requestFocus();
        input.setError(t("Required", "必填"));
        return true;
    }

    private String word(JSONObject o, String field) {
        return a.zh && !str(o, field + "Zh").isEmpty() ? field + "Zh" : field;
    }

    private void write(JSONObject o, String key, EditText edit) {
        put(o, word(o, key), value(edit));
    }

    private CheckBox check(LinearLayout p, String label, boolean initial) {
        CheckBox c = new CheckBox(a);
        c.setText("  " + label);
        c.setContentDescription(label);
        c.setTextSize(14);
        c.setTextColor(a.fg(INK));
        c.setTypeface(a.font(550));
        c.setChecked(initial);
        c.setMinHeight(a.dp(45));
        a.add(p, c);
        return c;
    }

    private void store(String group, JSONObject o) {
        if (str(o, "source").isEmpty() && !a.demo) put(o, "source", "local");
        a.board.add(group, o);
        if (TASKS.equals(group)) followDate(str(o, "due"));
        a.changed();
        a.toast(t("Saved", "已儲存"));
    }

    private void buttons(
            LinearLayout p, String label, String group, JSONObject before, Runnable save) {
        a.space(p, 5);
        a.add(p, a.button(label, true, save));
        if (before == null) return;
        a.space(p, 7);
        TextView remove =
                a.linkButton(
                        t("Delete", "刪除"),
                        () -> {
                            String msg =
                                    group.equals(COURSES)
                                            ? t(
                                                    "This removes the course and all of its tasks,"
                                                            + " classes, grades and notes from this"
                                                            + " planner.",
                                                    "將從此計畫移除課程與所有相關待辦、上課行程、成績及筆記。")
                                            : t(
                                                    "Remove this item from the planner on this"
                                                            + " device?",
                                                    "要從此裝置的計畫中移除此項目嗎？");
                            if (group.equals(EVENTS) && before.has("weeklyUntil"))
                                msg =
                                        t(
                                                "Remove the entire weekly series from this device?",
                                                "要移除此裝置上整個每週重複行程嗎？");
                            a.confirm(
                                    t("Delete item?", "刪除此項目？"),
                                    msg,
                                    t("Delete", "刪除"),
                                    true,
                                    () -> {
                                        if (GRADES.equals(group) && a.board.course(before) != null)
                                            GradePlan.clearItem(a.board.course(before), before);
                                        a.board.remove(group, str(before, "id"));
                                        a.changed();
                                    });
                        });
        remove.setTextColor(a.fg(RED));
        a.add(p, remove);
    }

    private final class Subject {
        String id;
        final TextView view;
        final boolean allowNone;
        Runnable changed;

        Subject(LinearLayout p, String value, boolean optional) {
            allowNone = optional;
            id = a.board.find(COURSES, value) == null ? "" : value;
            if (id.isEmpty() && !optional && a.board.size(COURSES) > 0)
                id = str(a.board.rows(COURSES, null).get(0), "id");
            a.add(p, a.text(t("Course", "課程"), 13, 670, INK));
            a.space(p, 6);
            LinearLayout select = a.add(p, a.round(a.pad(a.row(), 12, 12), WHITE, 11, LINE));
            select.setMinimumHeight(a.dp(47));
            view = a.fill(select, a.truncate(a.text("", 15, 550, INK), 2));
            a.add(select, a.icon("ChevronDown", MUTED), 17, 17);
            a.hit(select, null, this::choose);
            a.space(p, 15);
            refresh();
        }

        void refresh() {
            view.setText(
                    id.isEmpty()
                            ? t("Personal · No course", "個人 · 無課程")
                            : a.label(a.board.find(COURSES, id)));
        }

        void choose() {
            List<JSONObject> items = a.board.rows(COURSES, null);
            if (items.isEmpty()) {
                a.toast(t("Add a course in Courses first.", "請先到課程頁面新增課程。"));
                return;
            }
            List<String> labels = new ArrayList<>();
            if (allowNone) labels.add(t("Personal · No course", "個人 · 無課程"));
            for (JSONObject c : items) labels.add(a.label(c) + "  ·  " + str(c, "code"));
            new AlertDialog.Builder(a)
                    .setTitle(t("Choose a course", "選擇課程"))
                    .setItems(
                            labels.toArray(new String[0]),
                            (d, i) -> {
                                id =
                                        allowNone && i == 0
                                                ? ""
                                                : str(items.get(allowNone ? i - 1 : i), "id");
                                refresh();
                                if (changed != null) changed.run();
                            })
                    .show();
        }
    }

    private final class Moment {
        LocalDate date;
        LocalTime time;
        final LinearLayout row;
        final TextView dayView, clockView;

        Moment(LinearLayout p, String tag, String stamp, boolean withTime) {
            date = LocalDate.parse(day(stamp));
            time = withTime ? LocalTime.parse(clock(stamp)) : LocalTime.MIDNIGHT;
            a.add(p, a.text(tag, 13, 670, INK));
            a.space(p, 6);
            row = a.add(p, a.row());
            dayView = a.fill(row, a.button("", false, () -> pick()));
            if (withTime) {
                a.space(row, 8);
                clockView = a.add(row, a.button("", false, () -> clockPicker()), 100, WRAP);
            } else clockView = null;
            refresh();
            a.space(p, 14);
        }

        void refresh() {
            dayView.setText(a.date(date, "EEE, MMM d, uuuu", "uuuu年M月d日 EEE"));
            dayView.setContentDescription(dayView.getText());
            if (clockView != null) {
                clockView.setText(time.toString());
                clockView.setContentDescription(clockView.getText());
            }
        }

        String stamp() {
            return minute(date.atTime(time));
        }

        void pick() {
            DatePickerDialog picker =
                    new DatePickerDialog(
                            a,
                            (v, y, m, d) -> {
                                date = LocalDate.of(y, m + 1, d);
                                refresh();
                            },
                            date.getYear(),
                            date.getMonthValue() - 1,
                            date.getDayOfMonth());
            picker.getDatePicker()
                    .setMinDate(
                            LocalDate.of(1900, 1, 1)
                                    .atStartOfDay(java.time.ZoneId.systemDefault())
                                    .toInstant()
                                    .toEpochMilli());
            picker.getDatePicker()
                    .setMaxDate(
                            LocalDate.of(2200, 12, 31)
                                    .atStartOfDay(java.time.ZoneId.systemDefault())
                                    .toInstant()
                                    .toEpochMilli());
            picker.show();
        }

        void clockPicker() {
            new TimePickerDialog(
                            a,
                            (v, h, m) -> {
                                time = LocalTime.of(h, m);
                                refresh();
                            },
                            time.getHour(),
                            time.getMinute(),
                            true)
                    .show();
        }
    }

    void course(JSONObject old) {
        course(old, "", "");
    }

    void course(JSONObject old, String suggestedTitle, String suggestedUrl) {
        boolean fresh = old == null;
        JSONObject draft = copy(old);
        String add = t("Add course", "新增課程");
        LinearLayout p = a.sheet(fresh ? add : t("Edit course", "編輯課程"));
        EditText title =
                a.field(
                        p,
                        t("Course name", "課程名稱"),
                        fresh ? suggestedTitle : a.label(old),
                        t("e.g. Data Structures", "例如資料結構"),
                        false,
                        200);
        EditText code =
                a.field(p, t("Course code", "課程代碼"), str(old, "code"), "CSIE 1212", false, 60);
        EditText teacher =
                a.field(
                        p,
                        t("Instructor", "授課教師"),
                        a.item(old, "teacher"),
                        t("Optional", "選填"),
                        false,
                        160);
        a.add(p, a.text(t("Course cover", "課程封面"), 13, 660, INK));
        a.space(p, 8);
        String selected = fresh ? COVERS[a.board.size(COURSES) % COVERS.length] : str(old, "cover");
        put(draft, "cover", selected);
        String[] labels = {
            t("Computer", "電腦"),
            t("Mathematics", "數學"),
            t("Economics", "經濟"),
            t("Design", "設計"),
            t("Biology", "生物"),
            t("Literature", "文學")
        };
        ImageView[] options = new ImageView[COVERS.length];
        Runnable refresh =
                () -> {
                    for (int i = 0; i < options.length; i++) {
                        boolean choice = COVERS[i].equals(str(draft, "cover"));
                        ImageView v = options[i];
                        a.round(v, choice ? BLUE : LINE, 9, 0);
                        v.setSelected(choice);
                    }
                };
        for (int i = 0; i < 2; i++) {
            LinearLayout row = a.add(p, a.row());
            for (int j = 0; j < 3; j++) {
                int index = i * 3 + j;
                if (j > 0) a.space(row, 7);
                String cover = COVERS[index];
                ImageView img = options[index] = a.pad(a.picture(cover), 3, 3);
                img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                img.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
                a.hit(
                        img,
                        labels[index],
                        () -> {
                            put(draft, "cover", cover);
                            refresh.run();
                        });
                a.add(row, img, 0, 53, 1);
            }
            a.space(p, 7);
        }
        refresh.run();
        CheckBox pin =
                check(
                        p,
                        t("Pin to dashboard", "在首頁置頂"),
                        fresh ? a.board.size(COURSES) < 3 : old.optBoolean("pinned"));
        a.space(p, 9);
        EditText url =
                a.field(
                        p,
                        t("NTU COOL course URL", "NTU COOL 課程網址"),
                        fresh ? suggestedUrl : str(old, "url"),
                        PORTAL + "/courses/…",
                        false,
                        2048);
        EditText notes =
                a.field(
                        p,
                        t("Course notes", "課程筆記"),
                        a.item(old, "notes"),
                        t("Room, office hours…", "教室、老師辦公時間…"),
                        true,
                        12000);
        buttons(
                p,
                fresh ? add : t("Save changes", "儲存變更"),
                COURSES,
                old,
                () -> {
                    if (missing(title)) return;
                    String root = courseUrl(value(url));
                    if (!value(url).isEmpty() && root.isEmpty()) {
                        url.requestFocus();
                        url.setError(t("Use an NTU COOL course URL.", "請輸入 NTU COOL 課程網址。"));
                        return;
                    }
                    write(draft, "title", title);
                    write(draft, "teacher", teacher);
                    write(draft, "notes", notes);
                    put(draft, "code", value(code).isEmpty() ? "NTU COOL" : value(code));
                    put(draft, "pinned", pin.isChecked());
                    put(draft, "url", root);
                    store(COURSES, draft);
                });
    }

    void task(JSONObject old, String course, LocalDate date) {
        task(old, course, date, "", "");
    }

    void task(
            JSONObject old,
            String course,
            LocalDate date,
            String suggestedTitle,
            String suggestedUrl) {
        boolean fresh = old == null;
        String add = t("Add task", "新增待辦");
        LinearLayout p = a.sheet(fresh ? add : t("Edit task", "編輯待辦"));
        EditText title =
                a.field(
                        p,
                        t("Task name", "待辦名稱"),
                        fresh ? suggestedTitle : a.label(old),
                        t("What needs doing?", "要完成什麼？"),
                        false,
                        500);
        Subject who = new Subject(p, course, true);
        Deadline deadline = new Deadline(p, old, date, fresh);
        EditText body =
                a.field(
                        p,
                        t("Description", "說明"),
                        a.item(old, "body"),
                        t("Optional", "選填"),
                        true,
                        12000);
        buttons(
                p,
                fresh ? add : t("Save changes", "儲存變更"),
                TASKS,
                old,
                () -> {
                    if (missing(title)) return;
                    JSONObject o = copy(old);
                    write(o, "title", title);
                    write(o, "body", body);
                    put(o, "courseId", who.id);
                    if (fresh) {
                        put(o, "due", deadline.value());
                        put(o, "done", false);
                        if (!suggestedUrl.isEmpty()) put(o, "url", suggestedUrl);
                    } else planDue(o, deadline.value());
                    if (TASKS.equals(a.page) && fresh) {
                        a.filter = "open";
                        a.courseFilter = "";
                    }
                    store(TASKS, o);
                });
    }

    private boolean schoolDate(JSONObject task) {
        return task.has("coolSync") || CourseActivity.linked(a, task);
    }

    String originalDate(JSONObject task) {
        return (schoolDate(task)
                        ? t("COOL deadline · ", "COOL 期限 · ")
                        : t("Original date · ", "原始日期 · "))
                + a.due(originalDue(task));
    }

    private final class Deadline {
        final Moment date;
        final CheckBox none;

        Deadline(LinearLayout p, JSONObject task, LocalDate today, boolean suggest) {
            String due = str(task, "due");
            if (task != null
                    && (schoolDate(task)
                            || !due.isEmpty()
                            || task.has("sourceDue")
                            || task.has("url"))) {
                String warning =
                        originalDate(task)
                                + "\n"
                                + (schoolDate(task)
                                        ? t(
                                                "Changes only affect your planner. COOL still uses"
                                                        + " the official deadline.",
                                                "變更只會套用於個人計畫，實際繳交仍以 COOL 公告的期限為準。")
                                        : t(
                                                "A changed date is marked as personal. You can"
                                                        + " restore the original.",
                                                "變更日期後會標示為自訂，可隨時還原。"));
                a.add(
                        p,
                        a.round(
                                a.pad(a.text(warning, 13, 600, 0xff873f03), 13, 11),
                                0xfffff1df,
                                12,
                                0));
                a.space(p, 14);
            }
            LinearLayout dates = a.add(p, a.column());
            date =
                    new Moment(
                            dates,
                            task == null
                                    ? t("Due in Taipei time", "截止日期與時間（台北）")
                                    : t("Planner deadline · Taipei", "計畫截止時間 · 台北"),
                            due.isEmpty() ? today + "T23:59" : due,
                            true);
            none = check(p, t("No due date", "無截止日期"), !suggest && due.isEmpty());
            dates.setVisibility(none.isChecked() ? View.GONE : View.VISIBLE);
            none.setOnCheckedChangeListener(
                    (x, v) -> dates.setVisibility(v ? View.GONE : View.VISIBLE));
            a.space(p, 6);
        }

        String value() {
            return none.isChecked() ? "" : date.stamp();
        }
    }

    void deadline(JSONObject task) {
        LinearLayout p =
                a.sheet(
                        str(task, "due").isEmpty()
                                ? t("Set due date", "設定截止日期")
                                : t("Change due date", "變更截止日期"));
        a.add(p, a.title(a.label(task), 17));
        a.space(p, 14);
        Deadline deadline = new Deadline(p, task, a.today(), true);
        a.add(
                p,
                a.button(
                        t("Save planner date", "儲存計畫日期"),
                        true,
                        () -> saveDeadline(task, deadline.value())));
        if (task.has("sourceDue")) {
            a.space(p, 6);
            a.add(
                    p,
                    a.linkButton(
                            t("Restore original date", "還原原始日期"),
                            () -> saveDeadline(task, originalDue(task))));
        }
    }

    // Keep the changed task in view when a date edit moves it to another day or month.
    private void followDate(String date) {
        if (!TASKS.equals(a.page) || !a.sections.daySelected) return;
        if (date.isEmpty()) {
            a.sections.daySelected = false;
            a.filter = "all";
        } else a.selected = LocalDate.parse(day(date));
    }

    private void saveDeadline(JSONObject task, String date) {
        if (a.board.find(TASKS, str(task, "id")) != task) {
            a.closeSheet();
            a.toast(t("Task updated. Open it again.", "待辦已更新，請重新開啟。"));
            return;
        }
        planDue(task, date);
        followDate(date);
        a.changed();
        a.toast(
                task.has("sourceDue")
                        ? t("Personal date saved", "已儲存自訂日期")
                        : t("Planner date saved", "已儲存計畫日期"));
    }

    private void metadata(LinearLayout p, JSONObject o, String when) {
        JSONObject course = a.board.course(o);
        if (course != null) {
            a.fit(p, a.pill(a.label(course), a.color(course), FAINT));
            a.space(p, 13);
        }
        LinearLayout r = a.add(p, a.row());
        a.add(r, a.icon("Clock", BLUE), 17, 17);
        a.space(r, 8);
        a.fill(r, a.text(when, 14, 630, INK));
        String room = a.item(o, "room");
        if (!room.isEmpty()) {
            a.space(p, 11);
            LinearLayout row = a.add(p, a.row());
            a.add(row, a.icon("MapPin", BLUE), 17, 17);
            a.space(row, 8);
            a.fill(row, a.text(room, 14, 560, INK));
        }
        if (!a.item(o, "body").isEmpty()) {
            a.space(p, 16);
            TextView body = a.text(a.item(o, "body"), 15, 480, INK);
            body.setLineSpacing(a.dp(4), 1.08f);
            body.setTextIsSelectable(true);
            a.add(p, body);
        }
        if (!link(str(o, "url")).isEmpty()) {
            a.space(p, 12);
            a.add(
                    p,
                    a.button(
                            t("View on NTU COOL", "前往 NTU COOL"),
                            false,
                            () -> a.university(str(o, "url"))));
        }
        a.space(p, 19);
    }

    void openTask(JSONObject task) {
        Intent assignment = CourseActivity.assignment(a, task);
        if (assignment != null) a.expandTask(task, assignment);
        else taskDetail(task);
    }

    void taskDetail(JSONObject o) {
        LinearLayout p = a.sheet(a.label(o));
        metadata(
                p,
                o,
                o.has("sourceDue")
                        ? t("Personal · ", "自訂 · ") + a.due(str(o, "due")) + "\n" + originalDate(o)
                        : a.due(str(o, "due")));
        LinearLayout scorePanel = a.add(p, a.column());
        EditText memo =
                a.field(
                        p,
                        t("My notes", "我的筆記"),
                        str(o, "memo"),
                        t("Only in your planner", "僅存於個人計畫"),
                        true,
                        12000);
        Runnable save = () -> put(o, "memo", value(memo));
        a.grades.task(
                scorePanel,
                o,
                () -> {
                    if (!str(o, "memo").equals(value(memo))) {
                        save.run();
                        a.save();
                    }
                });
        a.add(
                p,
                a.button(
                        t("Save note", "儲存筆記"),
                        false,
                        () -> {
                            save.run();
                            a.save();
                            a.toast(t("Note saved", "已儲存筆記"));
                        }));
        a.space(p, 16);
        boolean done = o.optBoolean("done");
        a.add(
                p,
                a.button(
                        done ? t("Mark incomplete", "標記為未完成") : t("Mark complete", "標記完成"),
                        true,
                        () -> {
                            save.run();
                            put(o, "done", !done);
                            a.changed();
                        }));
        a.space(p, 6);
        a.add(
                p,
                a.linkButton(
                        t("Edit task", "編輯待辦"),
                        () -> {
                            save.run();
                            a.save();
                            task(o, str(o, "courseId"), a.today());
                        }));
        a.add(
                p,
                a.note(
                        t(
                                "Marking a task complete only updates this planner. It does not"
                                        + " submit your work.",
                                "標記完成只會更新個人計畫，並不會繳交作業。")));
    }

    void event(JSONObject old, String course, LocalDate date) {
        boolean fresh = old == null;
        String add = t("Add event", "新增行程");
        LinearLayout p = a.sheet(fresh ? add : t("Edit event", "編輯行程"));
        EditText title =
                a.field(
                        p,
                        t("Event name", "行程名稱"),
                        a.label(old),
                        t("Class or study session", "課程或讀書時間"),
                        false,
                        500);
        Subject who = new Subject(p, course, true);
        String start = fresh ? date + "T09:00" : str(old, "start"),
                end = fresh ? date + "T10:00" : str(old, "end");
        boolean full = !fresh && old.optBoolean("allDay");
        if (full && end.endsWith("T00:00") && day(end).compareTo(day(start)) > 0)
            end = minute(LocalDateTime.parse(end).minusDays(1));
        Moment begins = new Moment(p, t("Starts · Taipei time", "開始 · 台北時間"), start, true);
        Moment ends = new Moment(p, t("Ends", "結束"), end, true);
        CheckBox allDay = check(p, t("All day", "全天"), full);
        Runnable times =
                () -> {
                    int visible = allDay.isChecked() ? View.GONE : View.VISIBLE;
                    begins.clockView.setVisibility(visible);
                    ends.clockView.setVisibility(visible);
                };
        times.run();
        allDay.setOnCheckedChangeListener((box, v) -> times.run());
        String until = str(old, "weeklyUntil");
        CheckBox weekly = check(p, t("Repeat weekly", "每週重複"), !until.isEmpty());
        LinearLayout repeats = a.add(p, a.column());
        Moment last =
                new Moment(
                        repeats,
                        t("Repeat until", "重複至"),
                        until.isEmpty()
                                ? day(start).isEmpty()
                                        ? date.plusWeeks(10).toString()
                                        : LocalDate.parse(day(start)).plusWeeks(10).toString()
                                : until,
                        false);
        repeats.setVisibility(weekly.isChecked() ? View.VISIBLE : View.GONE);
        weekly.setOnCheckedChangeListener(
                (box, v) -> repeats.setVisibility(v ? View.VISIBLE : View.GONE));
        a.space(p, 10);
        EditText room =
                a.field(
                        p,
                        t("Location", "地點"),
                        a.item(old, "room"),
                        t("Room or meeting location", "教室或集合地點"),
                        false,
                        500);
        EditText body =
                a.field(
                        p,
                        t("Description", "說明"),
                        a.item(old, "body"),
                        t("Optional", "選填"),
                        true,
                        12000);
        buttons(
                p,
                fresh ? add : t("Save changes", "儲存變更"),
                EVENTS,
                old,
                () -> {
                    if (missing(title)) return;
                    String first = allDay.isChecked() ? begins.date + "T00:00" : begins.stamp();
                    String finish =
                            allDay.isChecked() ? ends.date.plusDays(1) + "T00:00" : ends.stamp();
                    if (finish.compareTo(first) < 0 || allDay.isChecked() && finish.equals(first)) {
                        a.toast(t("Choose an end after the start.", "結束時間應在開始時間之後。"));
                        return;
                    }
                    if (weekly.isChecked() && last.date.isBefore(begins.date)) {
                        a.toast(t("Choose a repeat end date after the start.", "重複結束日應在開始日期之後。"));
                        return;
                    }
                    JSONObject e = copy(old);
                    write(e, "title", title);
                    write(e, "body", body);
                    write(e, "room", room);
                    put(e, "courseId", who.id);
                    put(e, "start", first);
                    put(e, "end", finish);
                    put(e, "allDay", allDay.isChecked());
                    put(e, "weeklyUntil", weekly.isChecked() ? last.date.toString() : null);
                    if (TASKS.equals(a.page)) {
                        a.sections.daySelected = true;
                        a.selected = begins.date;
                        if (!a.courseFilter.isEmpty()) a.courseFilter = who.id;
                    }
                    store(EVENTS, e);
                });
    }

    void eventDetail(JSONObject e, LocalDate instance) {
        LinearLayout p = a.sheet(a.label(e));
        String start = instance == null ? str(e, "start") : Board.occurs(e, instance);
        metadata(p, e, a.relative(start) + " · " + a.when(e));
        String last = str(e, "weeklyUntil");
        if (!last.isEmpty()) {
            a.add(p, a.note(t("Weekly through ", "每週重複至 ") + last));
            a.space(p, 15);
        }
        a.add(
                p,
                a.button(
                        last.isEmpty()
                                ? t("Edit event", "編輯行程")
                                : t("Edit weekly series", "編輯每週行程"),
                        true,
                        () -> event(e, str(e, "courseId"), a.today())));
    }

    void grade(JSONObject old, String course) {
        if (a.board.size(COURSES) == 0) {
            a.confirm(
                    t("Add a course first", "請先新增課程"),
                    t("Grades belong to a course.", "成績需要對應一門課程。"),
                    t("Add course", "新增課程"),
                    false,
                    () -> course(null));
            return;
        }
        boolean fresh = old == null;
        String add = t("Add grade", "新增成績");
        LinearLayout p = a.sheet(fresh ? add : t("Edit grade", "編輯成績"));
        EditText title =
                a.field(
                        p,
                        t("Assignment or exam", "作業或考試"),
                        a.label(old),
                        t("Midterm", "期中考"),
                        false,
                        500);
        Subject who = new Subject(p, course, false);
        LinearLayout numbers = a.add(p, a.row());
        EditText score =
                a.field(
                        a.fill(numbers, a.column()),
                        t("Score", "得分"),
                        str(old, "score"),
                        old != null && old.has("coolSync") ? "90" : t("Pending", "未評分"),
                        false,
                        12);
        a.space(numbers, 11);
        EditText total =
                a.field(
                        a.fill(numbers, a.column()),
                        t("Out of", "滿分"),
                        fresh ? "100" : str(old, "total"),
                        "100",
                        false,
                        12);
        for (EditText n : new EditText[] {score, total})
            n.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        if (fresh || !old.has("coolSync")) {
            a.add(
                    p,
                    a.note(
                            t(
                                    "Leave Score blank for a future item. Enter 0 for an actual"
                                            + " zero.",
                                    "尚未評分請留白。若實際得分為零，請輸入 0。")));
            a.space(p, 12);
        }
        GradeControls.Fields settings = new GradeControls(a).new Fields(p, who.id, old, false);
        who.changed = () -> settings.change(who.id);
        Moment when =
                new Moment(
                        p, t("Date", "日期"), fresh ? a.today().toString() : str(old, "date"), false);
        buttons(
                p,
                fresh ? add : t("Save changes", "儲存變更"),
                GRADES,
                old,
                () -> {
                    boolean pending = value(score).isEmpty();
                    if (missing(title)
                            || !fresh && old.has("coolSync") && missing(score)
                            || missing(total)) return;
                    try {
                        double
                                value =
                                        pending
                                                ? 0
                                                : Double.parseDouble(
                                                        value(score).replace(',', '.')),
                                max = Double.parseDouble(value(total).replace(',', '.'));
                        if (!(value >= 0 && max >= 0.01 && value <= 1000000 && max <= 1000000))
                            throw new NumberFormatException();
                        JSONObject g = copy(old);
                        write(g, "title", title);
                        if (!fresh && max != old.optDouble("total")) g.remove("scoreStatistics");
                        if (!fresh && !str(old, "courseId").equals(who.id)) {
                            // A moved result belongs to the local planner in its new course.
                            g.remove("url");
                            g.remove("coolSync");
                            g.remove("scoreStatistics");
                            g.remove("omitted");
                            g.remove("gradeGroup");
                        }
                        if (!fresh && !when.date.toString().equals(str(old, "date")))
                            g.remove("importDate");
                        put(g, "score", pending ? null : value);
                        put(g, "pending", pending ? true : null);
                        put(g, "total", max);
                        put(g, "courseId", who.id);
                        put(g, "date", when.date.toString());
                        JSONObject courseSettings = settings.update(g);
                        if (courseSettings == null) return;
                        if (!fresh
                                && !str(old, "courseId").equals(who.id)
                                && a.board.course(old) != null)
                            GradePlan.clearItem(a.board.course(old), old);
                        a.board.add(COURSES, courseSettings);
                        store(GRADES, g);
                    } catch (NumberFormatException invalid) {
                        a.toast(t("Enter a valid score and a positive total.", "請輸入有效得分與大於零的滿分。"));
                    }
                });
    }
}
