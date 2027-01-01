package app.ntucool.companion;

import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Local examples for the opt-in demo planner. Never construct a network client in this mode. */
final class CourseDemo implements Homework.Writer {
    private final boolean zh;
    private final String title, teacher, code;
    private final JSONArray attempts = new JSONArray();
    private JSONObject last;
    private final boolean firstPractice;
    private final byte[][] examples = new byte[2][];
    private String taskId = "", taskTitle = "", instructions = "", due = "";

    // Only the seven assignments in mobile/demo.json have simulated submissions.
    // A new local to-do, even in Demo, always opens its planner notes.
    static boolean bundled(String id) {
        return Arrays.asList("hw3", "ps4", "case", "proto", "lab", "hw2", "ps3").contains(id);
    }

    void task(Intent request) {
        taskId = request.getStringExtra("demoTask");
        taskTitle = request.getStringExtra("demoTitle");
        instructions = request.getStringExtra("demoBody");
        due = request.getStringExtra("demoDue");
    }

    boolean zip() {
        return "hw3".equals(taskId);
    }

    String filename(boolean revised) {
        if (!taskId.isEmpty()) return WorkFile.safeName(taskTitle + (zip() ? ".zip" : ".pdf"));
        return revised ? t("Proposal.pdf", "專題提案.pdf") : t("Proposal draft.pdf", "提案初稿.pdf");
    }

    private boolean firstAttempt() {
        return firstPractice && !"hw2".equals(taskId) && !"ps3".equals(taskId);
    }

    JSONObject file(String course, String owner, CourseApi.Entry item) throws Exception {
        if (!item.assignment.isEmpty() && !taskId.isEmpty())
            return row(
                    "id",
                    item.id,
                    "display_name",
                    item.name,
                    "content-type",
                    item.mime,
                    "size",
                    item.size);
        return CourseApi.resolve(course, owner, zh, this, item);
    }

    void write(CourseActivity a, String id, OutputStream out) throws IOException {
        if ("53".equals(id)) {
            out.write(checklistText().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return;
        }
        if ("51".equals(id)) {
            pdf(out);
            return;
        }
        if (!"52".equals(id)) {
            out.write(work(!"70".equals(id)));
            return;
        }
        try (java.io.InputStream clip = a.getAssets().open("grade-example.mp4")) {
            byte[] buffer = new byte[16384];
            int n;
            while ((n = clip.read(buffer)) != -1) {
                if (Thread.currentThread().isInterrupted()) throw new IOException();
                out.write(buffer, 0, n);
            }
        }
    }

    private JSONObject sampleReceipt(int number, String type) throws JSONException {
        return row(
                "id",
                42,
                "assignment_id",
                71,
                "user_id",
                1,
                "attempt",
                number,
                "submitted_at",
                java.time.Instant.now()
                        .minusSeconds(number == 1 && !firstAttempt() ? 3600 : 0)
                        .toString(),
                "workflow_state",
                "submitted",
                "submission_type",
                type);
    }

    @Override
    public String upload(String path, WorkFile file, CourseTransfer.Progress progress) {
        progress.update(file.size, file.size);
        return Integer.toString(100 + attempts.length());
    }

    @Override
    public JSONObject submit(
            String path, Homework.Draft draft, java.util.List<String> ids, Runnable starting)
            throws JSONException {
        starting.run();
        JSONObject receipt = sampleReceipt(attempts.length() + 1, draft.mode.wire);
        if (draft.mode == Homework.Mode.FILES) {
            WorkFile file = draft.files.get(0);
            receipt.put(
                    "attachments",
                    list(
                            row(
                                    "id",
                                    ids.get(0),
                                    "display_name",
                                    file.name,
                                    "size",
                                    file.size,
                                    "content-type",
                                    file.mime)));
        } else if (draft.mode == Homework.Mode.TEXT) receipt.put("body", draft.html());
        else receipt.put("url", draft.answer);
        attempts.put(receipt);
        last = receipt;
        return receipt;
    }

    CourseDemo(boolean zh, String title, String code, String teacher, boolean firstPractice) {
        this.firstPractice = firstPractice;
        this.zh = zh;
        this.title = title;
        this.teacher = teacher;
        this.code = code == null ? "NTU One" : code;
    }

    private String t(String en, String tw) {
        return zh ? tw : en;
    }

    private static JSONObject row(Object... props) throws JSONException {
        JSONObject o = new JSONObject();
        for (int i = 0; i < props.length; i += 2) o.put((String) props[i], props[i + 1]);
        return o;
    }

    private static JSONArray list(JSONObject... items) {
        return new JSONArray(Arrays.asList(items));
    }

    private JSONObject outline() throws JSONException {
        return row(
                "id",
                51,
                "display_name",
                t("Course outline.pdf", "課程大綱.pdf"),
                "content-type",
                "application/pdf");
    }

    private String checklistText() {
        return t(
                "1. State your research question.\n"
                        + "2. Give one worked example.\n"
                        + "3. Check that the PDF opens.",
                "1. 說明你的研究問題。\n2. 附上一個完整的範例。\n3. 確認 PDF 檔案可以開啟。");
    }

    private JSONObject checklist() throws JSONException {
        return row(
                "id",
                53,
                "display_name",
                t("Proposal checklist.txt", "提案檢查表.txt"),
                "content-type",
                "text/plain",
                "size",
                checklistText().getBytes(java.nio.charset.StandardCharsets.UTF_8).length);
    }

    private JSONObject video() throws JSONException {
        return row(
                "id",
                52,
                "display_name",
                t("Weighted grades.mp4", "加權成績試算.mp4"),
                "content-type",
                "video/mp4");
    }

    private JSONObject topic(int number) throws JSONException {
        return row(
                "id",
                number,
                "title",
                number == 31 ? t("Study groups", "讀書小組") : t("Questions about the project", "專題提問"),
                "author",
                row("display_name", t("Teaching team", "課程團隊")),
                "pinned",
                number == 31,
                "discussion_subentry_count",
                2,
                "message",
                number == 31
                        ? t(
                                "When would you like to meet to review this week’s material?",
                                "大家想在哪個時段一起複習本週的內容？")
                        : t(
                                "Bring your questions to the workshop. Let us know which part needs"
                                        + " an example.",
                                "請帶著問題來參加工作坊，也歡迎提出想看範例的部分。"));
    }

    private Object example(String p) throws JSONException, IOException {
        switch (p) {
            case "users/self/profile":
                return row("id", 1);
            case "courses/1":
                return row(
                        "id",
                        1,
                        "name",
                        title,
                        "course_code",
                        code,
                        "term",
                        row("name", t("Fall semester", "第一學期")),
                        "teachers",
                        list(row("name", teacher)),
                        "syllabus_body",
                        t(
                                "<p>Each week starts with a short reading and a worked example."
                                    + " Bring your notes to the workshop.</p><p>Assessment includes"
                                    + " weekly exercises, a group project and a final exam.</p>",
                                "<p>每週先閱讀教材及範例，並帶著筆記參加工作坊。</p><p>評量包含每週練習、小組專題與期末考試。</p>"));
            case "courses/1/modules":
                return list(
                        row("id", 11, "name", t("Getting started", "課前準備"), "items_count", 4),
                        row("id", 12, "name", t("Project workshop", "專題工作坊"), "items_count", 3));
            case "courses/1/modules/11/items":
                return list(
                        row(
                                "id",
                                21,
                                "title",
                                t("Before the first class", "上課前的準備"),
                                "type",
                                "Page",
                                "page_url",
                                "start"),
                        row(
                                "id",
                                22,
                                "title",
                                outline().optString("display_name"),
                                "type",
                                "File",
                                "content_id",
                                51),
                        row(
                                "id",
                                26,
                                "title",
                                video().optString("display_name"),
                                "type",
                                "File",
                                "content_id",
                                52),
                        row(
                                "id",
                                23,
                                "title",
                                topic(31).optString("title"),
                                "type",
                                "Discussion",
                                "content_id",
                                31));
            case "courses/1/assignments/71":
                return row(
                        "id",
                        71,
                        "course_id",
                        1,
                        "name",
                        taskId.isEmpty() ? t("Project proposal", "專題提案") : taskTitle,
                        "due_at",
                        due.isEmpty()
                                ? null
                                : LocalDateTime.parse(due)
                                        .atZone(Board.TAIPEI)
                                        .toInstant()
                                        .toString(),
                        "allowed_attempts",
                        3,
                        "allowed_extensions",
                        new JSONArray().put(zip() ? "zip" : "pdf"),
                        "description",
                        taskId.isEmpty()
                                ? t(
                                        "Include your research question and one example.",
                                        "請附上研究問題和一個例子。")
                                : org.jsoup.nodes.Entities.escape(instructions),
                        "attachments",
                        taskId.isEmpty() ? list(checklist()) : new JSONArray(),
                        "submission_types",
                        zip() || "ps4".equals(taskId)
                                ? new JSONArray().put("online_upload")
                                : new JSONArray()
                                        .put("online_upload")
                                        .put("online_text_entry")
                                        .put("online_url"));
            case "courses/1/assignments/71/submissions/self":
                if (last == null) {
                    if (firstAttempt()) {
                        return row(
                                "id",
                                42,
                                "assignment_id",
                                71,
                                "user_id",
                                1,
                                "attempt",
                                0,
                                "workflow_state",
                                "unsubmitted");
                    }
                    JSONObject initial =
                            row(
                                    "id",
                                    70,
                                    "display_name",
                                    filename(false),
                                    "size",
                                    work(false).length,
                                    "content-type",
                                    "application/pdf");
                    last = sampleReceipt(1, "online_upload").put("attachments", list(initial));
                    attempts.put(last);
                }
                return new JSONObject(last.toString()).put("submission_history", attempts);
            case "courses/1/modules/12/items":
                return list(
                        row(
                                "id",
                                27,
                                "title",
                                t("Project proposal", "專題提案"),
                                "type",
                                "Assignment",
                                "content_id",
                                71),
                        row(
                                "id",
                                24,
                                "title",
                                t("Project brief", "專題說明"),
                                "type",
                                "Page",
                                "page_url",
                                "brief"),
                        row(
                                "id",
                                25,
                                "title",
                                topic(32).optString("title"),
                                "type",
                                "Discussion",
                                "content_id",
                                32));
            case "courses/1/pages/start":
                return row(
                        "title",
                        t("Before the first class", "上課前的準備"),
                        "body",
                        t(
                                        "<p>Read the course outline, then prepare a question to"
                                                + " share in class.</p>",
                                        "<p>請先閱讀課程大綱，並準備一個問題與同學討論。</p>")
                                + "<a href='/courses/1/files/51'>"
                                + outline().optString("display_name")
                                + "</a>");
            case "courses/1/pages/brief":
                return row(
                        "title",
                        t("Project brief", "專題說明"),
                        "body",
                        t(
                                "Choose a topic with a partner. Prepare one example and explain how"
                                        + " you checked the result.",
                                "與組員共同挑選一個主題，準備一個範例，並說明如何驗證結果。"));
            case "courses/1/files":
                return list(outline(), video(), checklist());
            case "courses/1/files/53":
                return checklist();
            case "courses/1/files/52":
                return video();
            case "courses/1/files/51":
                return outline();
            case "courses/1/discussion_topics":
                return list(topic(31), topic(32));
            case "courses/1/discussion_topics/31":
                return topic(31);
            case "courses/1/discussion_topics/32":
                return topic(32);
            case "courses/1/discussion_topics/31/entries":
                return list(
                        row(
                                "id",
                                61,
                                "user_name",
                                "Alex",
                                "message",
                                t(
                                        "I can meet in the library on Thursday afternoon.",
                                        "我星期四下午可以在圖書館見面。")),
                        row(
                                "id",
                                62,
                                "user_name",
                                "Kai",
                                "message",
                                t("That works for me. I’ll bring my notes.", "我也可以，我會帶筆記。")));
            case "courses/1/discussion_topics/32/entries":
                return list(
                        row(
                                "id",
                                63,
                                "user_name",
                                "Sam",
                                "message",
                                t("Can we review a sample report?", "可以一起看報告範例嗎？")),
                        row(
                                "id",
                                64,
                                "user_name",
                                t("Teaching team", "課程團隊"),
                                "message",
                                t("Yes, we’ll start with one in class.", "可以，我們會在上課時先看一份。")));
            default:
                throw new CoolApi.Denied();
        }
    }

    @Override
    public CoolApi.Response get(String address) throws IOException {
        if (!address.startsWith(CoolApi.ROOT)) throw new CoolApi.Denied();
        try {
            return new CoolApi.Response(
                    example(address.substring(CoolApi.ROOT.length()).split("\\?", 2)[0]).toString(),
                    null);
        } catch (JSONException malformed) {
            throw new IOException(malformed);
        }
    }

    // Keep the two example documents byte-for-byte stable when reopened or saved.
    synchronized byte[] work(boolean revised) throws IOException {
        int index = revised ? 1 : 0;
        if (examples[index] != null) return examples[index];
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (zip()) {
            try (ZipOutputStream archive = new ZipOutputStream(out)) {
                archive.putNextEntry(new ZipEntry("README.txt"));
                archive.write(
                        (taskTitle + "\n" + t("Offline practice file", "離線練習檔案"))
                                .getBytes(StandardCharsets.UTF_8));
                archive.closeEntry();
            }
            return examples[index] = out.toByteArray();
        }
        PdfDocument doc = new PdfDocument();
        try {
            PdfDocument.Page page =
                    doc.startPage(new PdfDocument.PageInfo.Builder(380, 425, 1).create());
            Canvas canvas = page.getCanvas();
            Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
            pen.setColor(Design.LIGHT);
            canvas.drawRect(0, 0, 380, 110, pen);
            pen.setTextSize(13);
            pen.setColor(Design.BLUE);
            pen.setTypeface(Typeface.DEFAULT_BOLD);
            canvas.drawText(
                    revised
                            ? t("SAMPLE    /    REVISION", "範例    /    修訂版")
                            : t("SAMPLE    /    DRAFT", "範例    /    初稿"),
                    20,
                    38,
                    pen);
            pen.setTextSize(24);
            pen.setColor(Design.INK);
            String headingText = taskId.isEmpty() ? t("Campus routes", "校園路線規劃") : taskTitle;
            pen.setTextSize(Math.min(24f, 24f * 340f / Math.max(1f, pen.measureText(headingText))));
            canvas.drawText(headingText, 20, 81, pen);
            String[] lines = {
                t("Research question", "研究問題"),
                t("Which routes between classrooms", "從一間教室到另一間教室，"),
                t("have the fewest stairs?", "走哪條路需要爬最少的樓梯？"),
                t("Example", "例子"),
                t("Compare two paths to the library.", "比較兩條通往圖書館的路線。"),
                t("East path    /    14 steps", "東側路線    /    14 階"),
                t("West path    /    Step-free", "西側路線    /    無階梯")
            };
            if (!taskId.isEmpty())
                lines =
                        new String[] {
                            t("Offline practice file", "離線練習檔案"),
                            t("You can preview or save this file.", "可預覽或儲存此檔案。"),
                            t("Nothing was sent to NTU.", "未傳送任何資料至臺大。")
                        };
            pen.setTextSize(16);
            for (int i = 0; i < (revised ? lines.length : 3); i++) {
                boolean heading = i == 0 || i == 3;
                pen.setColor(heading ? Design.BLUE : Design.INK);
                pen.setTypeface(heading ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                canvas.drawText(lines[i], 20, 152 + 31 * i + (i >= 3 ? 20 : 0), pen);
            }
            doc.finishPage(page);
            doc.writeTo(out);
        } finally {
            doc.close();
        }
        examples[index] = out.toByteArray();
        return examples[index];
    }

    private void pdf(OutputStream target) throws IOException {
        PdfDocument doc = new PdfDocument();
        try {
            Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
            for (int index = 0; index < 2; index++) {
                PdfDocument.Page page =
                        doc.startPage(
                                new PdfDocument.PageInfo.Builder(380, 425, index + 1).create());
                Canvas canvas = page.getCanvas();
                pen.setColor(Design.LIGHT);
                canvas.drawRect(0, 0, 380, 110, pen);
                pen.setTextSize(13);
                pen.setColor(Design.BLUE);
                pen.setTypeface(Typeface.DEFAULT_BOLD);
                canvas.drawText(t("DEMO COURSE", "課程範例") + "    /    " + code, 20, 38, pen);
                pen.setColor(Design.INK);
                pen.setTextSize(26);
                canvas.drawText(
                        index == 0 ? t("Course outline", "課程大綱") : t("Example weights", "權重範例"),
                        20,
                        81,
                        pen);
                String[] labels =
                        index == 0
                                ? new String[] {
                                    t("Introduction and readings", "課程導論與閱讀"),
                                    t("Weekly exercises", "每週練習"),
                                    t("Project workshop", "專題工作坊"),
                                    t("Presentations and review", "成果發表與複習")
                                }
                                : new String[] {t("Homework", "作業"), t("Final exam", "期末考試")};
                for (int i = 0; i < labels.length; i++) {
                    int y = 159 + 65 * i;
                    pen.setTextSize(16);
                    pen.setColor(Design.INK);
                    canvas.drawText(labels[i], 20, y, pen);
                    pen.setColor(Design.GREEN);
                    canvas.drawText(
                            index == 0 ? "0" + (i + 1) : new String[] {"60%", "40%"}[i],
                            310,
                            y,
                            pen);
                    pen.setColor(Design.LINE);
                    canvas.drawLine(20, y + 21, 360, y + 21, pen);
                }
                doc.finishPage(page);
            }
            doc.writeTo(target);
        } finally {
            doc.close();
        }
    }
}
