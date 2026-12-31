package app.ntucool.companion;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;

/** Local examples for the opt-in demo planner. Never construct a network client in this mode. */
final class CourseDemo implements CoolApi.Transport {
    private final boolean zh;
    private final String title, teacher, code;

    CourseDemo(boolean zh, String title, String code, String teacher) {
        this.zh = zh;
        this.title = title;
        this.teacher = teacher;
        this.code = code;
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
                        row("id", 12, "name", t("Project workshop", "專題工作坊"), "items_count", 2));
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
            case "courses/1/modules/12/items":
                return list(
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
                return list(outline(), video());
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

    void pdf(OutputStream target) throws IOException {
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
