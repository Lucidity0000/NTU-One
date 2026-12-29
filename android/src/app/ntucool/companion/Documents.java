package app.ntucool.companion;

import static app.ntucool.companion.Design.*;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Intent;
import android.net.Uri;
import android.widget.LinearLayout;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Android grants read or write access only to the one selected document. */
final class Documents {
    private static final int CALENDAR = 200, RESTORE = 201, SAVE = 202;
    private final StudentActivity a;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private String output;

    Documents(StudentActivity app) {
        a = app;
    }

    private String t(String en, String tw) {
        return a.t(en, tw);
    }

    void openCalendar() {
        pick(false);
    }

    void restore() {
        pick(true);
    }

    private void pick(boolean json) {
        a.closeSheet();
        String[] types =
                json
                        ? new String[] {
                            "application/json",
                            "text/json",
                            "text/plain",
                            "application/octet-stream"
                        }
                        : new String[] {
                            "text/calendar",
                            "application/ics",
                            "text/x-vcalendar",
                            "application/icalendar",
                            "text/plain",
                            "application/octet-stream"
                        };
        Intent i =
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*")
                        .putExtra(Intent.EXTRA_MIME_TYPES, types)
                        .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false);
        open(i, json ? RESTORE : CALENDAR);
    }

    private void open(Intent i, int request) {
        try {
            a.startActivityForResult(i, request);
        } catch (ActivityNotFoundException | SecurityException bad) {
            output = null;
            a.toast(a.getString(R.string.no_picker));
        }
    }

    void backup() {
        if (a.demo || a.board.size() == 0) {
            a.toast(t("Add personal planner items first.", "請先新增個人計畫項目。"));
            return;
        }
        a.confirm(
                t("Download backup", "下載備份"),
                t(
                        "This file includes private notes and grades. Save it somewhere only you"
                            + " can access.",
                        "這份檔案包含私人筆記和成績，請儲存在只有你能存取的位置。"),
                t("Choose location", "選擇位置"),
                false,
                () -> save(true));
    }

    void calendar() {
        if (a.board.size("events") == 0
                && a.board.list("tasks").stream().noneMatch(x -> !Board.str(x, "due").isEmpty())) {
            a.toast(t("Add a class or a dated task first.", "請先新增課程或有截止日期的待辦。"));
            return;
        }
        save(false);
    }

    private void save(boolean json) {
        a.closeSheet();
        if (json && a.demo) return;
        String name = json ? "NTU-COOL-" + a.today() + ".json" : "NTU-COOL.ics";
        output = json ? a.board.json(true) : PlannerCalendar.export(a.board, a.zh);
        if (output == null
                || (json && output.getBytes(StandardCharsets.UTF_8).length > Board.MAX_BYTES)) {
            output = null;
            a.toast(
                    t(
                            "This backup is too large. Reduce the size of your notes.",
                            "備份檔過大，請減少筆記內容。"));
            return;
        }
        open(
                new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType(json ? "application/json" : "text/calendar")
                        .putExtra(Intent.EXTRA_TITLE, name),
                SAVE);
    }

    void result(int request, int code, Intent i) {
        if (request != CALENDAR && request != RESTORE && request != SAVE) return;
        String content = output;
        output = null;
        if (code != Activity.RESULT_OK) return;
        Uri uri = i == null ? null : i.getData();
        if (uri == null
                || !ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())
                || uri.getAuthority() == null) {
            a.toast(a.getString(R.string.choose_document));
            return;
        }
        if (request == SAVE) {
            if (content == null) {
                a.toast(a.getString(R.string.save_failed));
                return;
            }
            io.execute(
                    () -> {
                        try (OutputStream out =
                                a.getContentResolver().openOutputStream(uri, "wt")) {
                            if (out == null) throw new IOException("Unavailable");
                            out.write(content.getBytes(StandardCharsets.UTF_8));
                        } catch (IOException | RuntimeException e) {
                            report(R.string.save_failed);
                            return;
                        }
                        report(R.string.file_saved);
                    });
            return;
        }
        boolean restore = request == RESTORE;
        a.toast(restore ? t("Reading backup…", "正在讀取備份…") : t("Reading calendar…", "正在讀取行事曆…"));
        io.execute(
                () -> {
                    try {
                        String text =
                                Board.text(
                                        a.getContentResolver().openInputStream(uri),
                                        restore ? Board.MAX_BYTES : PlannerCalendar.MAX);
                        PlannerCalendar file =
                                restore
                                        ? null
                                        : new PlannerCalendar(text, Board.now().toLocalDate());
                        Board imported = restore ? Board.read(text, true) : file.data;
                        if (imported.size() == 0) throw new IOException("Empty");
                        a.runOnUiThread(
                                () -> {
                                    if (!a.isDestroyed() && !a.isFinishing())
                                        preview(imported, file);
                                });
                    } catch (Exception error) {
                        a.runOnUiThread(
                                () -> {
                                    if (a.isDestroyed() || a.isFinishing()) return;
                                    LinearLayout p = a.sheet(t("Could not open file", "無法開啟檔案"));
                                    a.add(
                                            p,
                                            a.note(
                                                    restore
                                                            ? t(
                                                                    "Choose a valid NTU COOL"
                                                                        + " Companion JSON backup"
                                                                        + " up to 16 MB. Your data"
                                                                        + " is unchanged.",
                                                                    "請選擇 16 MB 以下的有效 JSON"
                                                                        + " 計畫備份，原有資料未變更。")
                                                            : t(
                                                                    "Choose an .ics calendar up to"
                                                                        + " 2 MB with classes or"
                                                                        + " deadlines. Your data is"
                                                                        + " unchanged.",
                                                                    "請選擇 2 MB 以下、有課程或待辦的 .ics"
                                                                        + " 行事曆，原有資料未變更。")));
                                    a.space(p, 18);
                                    a.add(
                                            p,
                                            a.button(
                                                    t("Choose another file", "選擇其他檔案"),
                                                    true,
                                                    () -> pick(restore)));
                                });
                    }
                });
    }

    private void preview(Board incoming, PlannerCalendar file) {
        boolean restore = file == null;
        String title = restore ? t("Restore backup", "還原備份") : t("Import calendar", "匯入行事曆");
        LinearLayout p = a.sheet(title);
        a.add(
                p,
                a.note(
                        restore
                                ? t(
                                        "Restoring replaces your personal courses, tasks, events"
                                            + " and grades on this device.",
                                        "還原會取代此裝置上個人計畫的課程、待辦、行程與成績。")
                                : t(
                                        "Add to your personal planner. Matching entries will be"
                                            + " updated. Your completion status and notes stay"
                                            + " intact.",
                                        "加入個人計畫，更新相同項目，保留完成狀態與私人筆記。")));
        a.space(p, 14);
        String[] names = {
            t("Courses", "課程"), t("Tasks", "待辦"), t("Events", "行程"), t("Grades", "成績")
        };
        String[] tables = {"courses", "tasks", "events", "grades"};
        LinearLayout card = a.add(p, a.card());
        for (int n = 0; n < (restore ? 4 : 3); n++) {
            if (n > 0) a.rule(card);
            LinearLayout row = a.add(card, a.pad(a.row(), 16, 12));
            a.fill(row, a.text(names[n], 15, 570, INK));
            a.fit(row, a.text(Integer.toString(incoming.size(tables[n])), 16, 720, BLUE));
        }
        if (!restore) {
            if (file.skipped > 0 || file.truncated) {
                a.space(p, 9);
                a.add(
                        p,
                        a.note(
                                t(
                                        "Skipped "
                                                + file.skipped
                                                + " invalid or unsupported entries. Repeating"
                                                + " classes are limited to the previous year and"
                                                + " next two years.",
                                        "略過 " + file.skipped + " 筆無效或不支援的資料。重複課程限過去一年至未來兩年。")));
            }
            if (file.truncated)
                a.add(
                        p,
                        a.note(
                                t(
                                        "This is a partial import. Review the counts before"
                                            + " continuing.",
                                        "本次僅可匯入部分項目，請先確認數量。")));
        }
        a.space(p, 19);
        a.add(
                p,
                a.button(
                        restore ? t("Replace personal planner", "取代個人計畫") : title,
                        true,
                        () -> {
                            try {
                                Board next = restore ? incoming : a.personal().merge(incoming);
                                if (next.json(true).getBytes(StandardCharsets.UTF_8).length
                                        > Board.MAX_BYTES) throw new IOException();
                                a.importPersonal(next);
                                a.toast(
                                        restore
                                                ? t("Backup restored", "已還原備份")
                                                : t("Calendar imported", "已匯入行事曆"));
                            } catch (Exception problem) {
                                a.toast(
                                        t(
                                                "Could not save this file. Existing data is"
                                                    + " unchanged.",
                                                "無法儲存，原有資料未變更。"));
                            }
                        }));
        a.space(p, 7);
        a.add(p, a.linkButton(t("Cancel", "取消"), a::closeSheet));
    }

    private void report(int id) {
        a.runOnUiThread(() -> a.toast(a.getString(id)));
    }

    void close() {
        io.shutdown();
    }
}
