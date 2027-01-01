package app.ntucool.companion;

import static app.ntucool.companion.Design.*;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.net.ssl.HttpsURLConnection;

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

    void feedEntry() {
        LinearLayout p = a.sheet(t("COOL calendar feed", "COOL 行事曆摘要"));
        a.add(
                p,
                a.note(
                        t(
                                "Paste the private .ics link from Calendar Feed. It is used once to"
                                        + " preview events and is never saved in your planner.",
                                "請貼上行事曆摘要中的私人 .ics 連結。只用於本次預覽，不會儲存在計畫中。")));
        a.space(p, 14);
        EditText url =
                a.field(
                        p,
                        t("Private calendar link", "私人行事曆連結"),
                        "",
                        "https://cool.ntu.edu.tw/feeds/…",
                        false,
                        750);
        url.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_VARIATION_URI
                        | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        url.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        url.setSaveEnabled(false);
        a.add(
                p,
                a.button(
                        t("Preview calendar", "預覽行事曆"),
                        true,
                        () -> {
                            String entered =
                                    url.getText()
                                            .toString()
                                            .trim()
                                            .replaceFirst("^webcal://", "https://");
                            if (!CampusUrls.feed(entered)) {
                                url.setError(
                                        t(
                                                "Use a COOL calendar feed ending in .ics.",
                                                "請使用結尾為 .ics 的 COOL 行事曆連結。"));
                                return;
                            }
                            url.getText().clear();
                            a.closeSheet();
                            feed(entered);
                        }));
    }

    void feed(String url) {
        if (!CampusUrls.feed(url)) return;
        a.toast(t("Reading COOL calendar…", "正在讀取 COOL 行事曆…"));
        io.execute(
                () -> {
                    HttpsURLConnection connection = null;
                    try {
                        connection = (HttpsURLConnection) new URL(url).openConnection();
                        connection.setConnectTimeout(14000);
                        connection.setReadTimeout(18000);
                        connection.setUseCaches(false);
                        connection.setInstanceFollowRedirects(false);
                        connection.setRequestProperty(
                                "Accept", "text/calendar, application/octet-stream");
                        if (connection.getResponseCode() != 200
                                || connection.getContentLengthLong() > PlannerCalendar.MAX)
                            throw new IOException();
                        String calendar =
                                Board.text(connection.getInputStream(), PlannerCalendar.MAX);
                        PlannerCalendar file =
                                new PlannerCalendar(calendar, Board.now().toLocalDate());
                        if (file.data.size() == 0) throw new IOException();
                        a.runOnUiThread(
                                () -> {
                                    if (!a.isDestroyed() && !a.isFinishing())
                                        preview(file.data, file);
                                });
                    } catch (Exception failed) {
                        a.runOnUiThread(
                                () -> {
                                    if (!a.isDestroyed() && !a.isFinishing())
                                        a.confirm(
                                                t("Calendar unavailable", "無法讀取行事曆"),
                                                t(
                                                        "Check the private link and your"
                                                            + " connection. You can also choose a"
                                                            + " saved .ics file up to 2 MB.",
                                                        "請確認私人連結及網路連線，或選擇已儲存且小於 2 MB 的 .ics 檔案。"),
                                                t("Choose .ics file", "選擇 .ics 檔案"),
                                                false,
                                                this::openCalendar);
                                });
                    } finally {
                        if (connection != null) connection.disconnect();
                    }
                });
    }

    void clearCourseCache() {
        a.confirm(
                t("Clear course cache?", "清除課程快取？"),
                t(
                        "Remove offline course pages and temporary file copies. Files saved to"
                            + " Downloads stay on your device.",
                        "移除離線課程頁面與暫存檔。下載到裝置的檔案會保留。"),
                t("Clear cache", "清除快取"),
                true,
                () ->
                        io.execute(
                                () -> {
                                    boolean ok;
                                    try {
                                        ok =
                                                a.getContentResolver()
                                                                .call(
                                                                        CoolProvider.ACTIVE,
                                                                        "clearCourseCache",
                                                                        null,
                                                                        null)
                                                        != null;
                                    } catch (RuntimeException error) {
                                        ok = false;
                                    }
                                    String message =
                                            ok
                                                    ? t("Course cache cleared", "已清除課程快取")
                                                    : t(
                                                            "Couldn’t clear all course files",
                                                            "有課程檔案無法清除");
                                    a.runOnUiThread(
                                            () -> {
                                                if (!a.isDestroyed() && !a.isFinishing())
                                                    a.toast(message);
                                            });
                                }));
    }

    void restore() {
        pick(true);
    }

    private void pick(boolean json) {
        if (!a.sections.inProfile()) a.closeSheet();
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
            a.toast(t("Add some data first.", "請先新增資料。"));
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

    void todos() {
        save(false, true);
    }

    private void save(boolean json) {
        save(json, false);
    }

    private void save(boolean json, boolean todos) {
        if (!a.sections.inProfile()) a.closeSheet();
        if (json && a.demo) return;
        String name =
                json
                        ? "NTU-One-" + a.today() + ".json"
                        : todos ? "NTU-One-Todos.ics" : "NTU-One.ics";
        output = json ? a.board.json(true) : PlannerCalendar.export(a.board, a.zh, todos);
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
                                        "Restoring replaces local courses, tasks, events and"
                                            + " grades. Your COOL account stays separate. Return to"
                                            + " it from Home.",
                                        "還原會取代本機的課程、待辦、行程與成績。COOL 帳號資料會保留，您可從首頁切回。")
                                : t(
                                        "Add to your calendar. Matching entries will be"
                                                + " updated. Personal dates, completion status and"
                                                + " notes stay intact.",
                                        "加入行事曆，更新相同項目，保留自訂期限、完成狀態與私人筆記。")));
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
                        restore ? t("Replace local data", "取代本機資料") : title,
                        true,
                        () -> {
                            try {
                                if (!restore && a.localReadError) throw new IOException();
                                Board next =
                                        restore
                                                ? incoming
                                                : (a.demo ? a.personal() : a.board).merge(incoming);
                                if (next.json(true).getBytes(StandardCharsets.UTF_8).length
                                        > Board.MAX_BYTES) throw new IOException();
                                if (restore || a.demo) a.importPersonal(next);
                                else {
                                    a.board = next;
                                    a.changed();
                                }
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
