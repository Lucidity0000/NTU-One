package app.ntucool.companion;

import static app.ntucool.companion.Board.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Read-only meeting information. It is never itself an event on the board. */
final class CourseTimetable {
    static final String PERIODS = "0123456789XABCD";
    private static final String[] STARTS = {
        "07:10", "08:10", "09:10", "10:20", "11:20", "12:20", "13:20", "14:20", "15:30", "16:30",
        "17:30", "18:25", "19:20", "20:15", "21:10"
    };
    private static final String DAYS = "一二三四五六日";
    private static final Pattern CODE =
            Pattern.compile("(?i)(?<![a-z0-9])([a-z]{2,10})[ _-]?([0-9][a-z0-9]{3})(?![a-z0-9])");
    private static final Pattern NTU_CODE =
            Pattern.compile("(?i)(?<![a-z0-9])([a-z0-9]{3})[ _-]+([a-z0-9]{5})(?![a-z0-9])");
    private static final Pattern TERM =
            Pattern.compile(
                    "(?<![0-9])(1[0-9]{2}|20[0-9]{2})(?:\\s*[-_/]\\s*|\\s*學年度?\\s*第?)([12一二])(?![0-9])");
    private static final Pattern LINK =
            Pattern.compile(
                    "https://course\\.ntu\\.edu\\.tw/(?:en/)?courses/(1\\d\\d-[12])/([a-zA-Z0-9]{3,18})(?:/([A-Za-z0-9]{1,5}))?/?(?:[?#].*)?");
    private static final Pattern SLOT =
            Pattern.compile(
                    "(?i)(?:(?:週|星期|禮拜)([一二三四五六日天])|(mon|tue|wed|thu|fri|sat|sun)(?:day|sday|nesday|rsday|urday)?\\b)[\\s:：,，]*"
                        + "(?:([0-2]?\\d:[0-5]\\d)\\s*[-–—~～至]\\s*([0-2]?\\d:[0-5]\\d)|"
                        + "(?:第\\s*|periods?\\s*)?([0-9XABCD])(?:\\s*[-–—~～至]\\s*([0-9XABCD])|([0-9XABCD](?:[,、]?[0-9XABCD]){0,8})|[,、]([0-9XABCD](?:[,、]?[0-9XABCD]){0,8}))?\\s*(?:節|堂)?(?![\\d:/]))");

    static final class Meeting {
        final int weekday;
        final LocalTime start, end;
        final String room, building, periods;

        Meeting(
                int day,
                LocalTime from,
                LocalTime to,
                String room,
                String building,
                String periods) {
            weekday = day;
            start = from;
            end = to;
            this.room = clean(room, 100);
            this.building = clean(building, 100);
            this.periods = clean(periods, 20);
        }

        String hours() {
            return start + "–" + end;
        }

        String label(boolean zh) {
            String day =
                    zh
                            ? "週" + DAYS.charAt(weekday - 1)
                            : java.time.DayOfWeek.of(weekday)
                                    .getDisplayName(java.time.format.TextStyle.SHORT, Locale.US);
            return day
                    + "  "
                    + hours()
                    + (periods.isEmpty()
                            ? ""
                            : zh ? "  ·  第 " + periods + " 節" : "  ·  P" + periods);
        }
    }

    String semester = "", code = "", serial = "", section = "", title = "", coolId = "";
    boolean catalog, limited;
    final List<Meeting> rows = new ArrayList<>();
    final List<String> notes = new ArrayList<>();

    static String clean(String text, int length) {
        if (text == null || text.startsWith("$")) return "";
        text = text.replaceAll("[\\p{Cc}\\p{Cf}\\s]+", " ").trim();
        return text.substring(0, Math.min(length, text.length()));
    }

    static String term(String text) {
        Matcher m = TERM.matcher(text);
        if (!m.find()) return "";
        int y = Integer.parseInt(m.group(1));
        if (y > 2000) y -= 1911;
        return y < 100 ? "" : y + "-" + ("1一".contains(m.group(2)) ? 1 : 2);
    }

    static String semester(LocalDate date) {
        int month = date.getMonthValue();
        return (date.getYear() - 1911 - (month < 8 ? 1 : 0))
                + "-"
                + (month >= 2 && month <= 7 ? 2 : 1);
    }

    static String code(String text) {
        Matcher m = CODE.matcher(text);
        if (m.find() && !m.group(1).equalsIgnoreCase("COOL")) return m.group(1) + m.group(2);
        m = NTU_CODE.matcher(text);
        if (m.find() && m.group(1).matches(".*\\d.*") && m.group(2).matches(".*\\d.*"))
            return m.group(1) + " " + m.group(2);
        return "";
    }

    private static LocalTime clock(String s) {
        if (s == null || !s.matches("[0-2]?\\d:[0-5]\\d")) return null;
        try {
            return LocalTime.parse(s.length() == 4 ? "0" + s : s);
        } catch (java.time.DateTimeException bad) {
            return null;
        }
    }

    void add(
            int weekday,
            LocalTime from,
            LocalTime to,
            String room,
            String building,
            String periods) {
        if (weekday < 1
                || weekday > 7
                || from == null
                || to == null
                || !to.isAfter(from)
                || rows.size() >= 24) return;
        for (Meeting old : rows)
            if (old.weekday == weekday && old.start.equals(from) && old.end.equals(to)) return;
        rows.add(new Meeting(weekday, from, to, room, building, periods));
        rows.sort(
                Comparator.comparingInt((Meeting row) -> row.weekday)
                        .thenComparing(row -> row.start));
    }

    void periods(int weekday, String periods, String room, String building) {
        String pattern = periods.toUpperCase(Locale.ROOT);
        if (!pattern.matches("[0-9XABCD]{1,15}")) return;
        int first = -1, last = -1;
        for (int i = 0; i <= pattern.length(); i++) {
            int n = i == pattern.length() ? -1 : PERIODS.indexOf(pattern.charAt(i));
            if (first >= 0 && n != last + 1) {
                add(
                        weekday,
                        LocalTime.parse(STARTS[first]),
                        LocalTime.parse(STARTS[last]).plusMinutes(50),
                        room,
                        building,
                        ""
                                + PERIODS.charAt(first)
                                + (first == last ? "" : "–" + PERIODS.charAt(last)));
                first = -1;
            }
            if (first < 0) first = n;
            last = n;
        }
    }

    private void line(String value) {
        String text =
                Normalizer.normalize(clean(value, 350), Normalizer.Form.NFKC)
                        .replaceAll("([0-9XABCD])\\s*[,、]\\s*(?=[0-9XABCD])", "$1,")
                        .replaceAll(
                                "((?:上課時間|上課時段|授課時間|課程時間)\\s*:?\\s*)([一二三四五六日])(?=\\s*(?:第|[0-9XABCD]))",
                                "$1週$2");
        if (text.matches(
                "(?i).*(office hours?|諮詢|晤談|助教時間|考試|exam\\b|截止|deadline|holiday|停課|不上課).*")) return;
        Matcher hit = SLOT.matcher(text);
        while (hit.find()) {
            boolean zh = hit.group(1) != null;
            int day =
                    zh
                            ? DAYS.indexOf(hit.group(1).replace('天', '日')) + 1
                            : "montuewedthufrisatsun".indexOf(hit.group(2).toLowerCase(Locale.ROOT))
                                            / 3
                                    + 1;
            String after = text.substring(hit.end());
            String room = "";
            Matcher found =
                    Pattern.compile(
                                    "(?i)^\\s*[,，、・·|]?\\s*(?:教室|地點|room|location|@|at|\\(|（)\\s*[:：]?\\s*([^()（）|，,;；]{1,55})")
                            .matcher(after);
            if (found.find()) room = found.group(1);
            else {
                Matcher shorthand =
                        Pattern.compile("^\\s*([\\p{L}]{1,10}[AB]?\\d{2,4}[A-Z]?)(?:\\s|$)")
                                .matcher(after);
                if (shorthand.find()) room = shorthand.group(1);
            }
            if (hit.group(3) != null) {
                add(day, clock(hit.group(3)), clock(hit.group(4)), room, "", "");
                continue;
            }
            if (!zh && !hit.group().toLowerCase(Locale.ROOT).contains("period")) continue;
            String pattern = hit.group(5);
            if (hit.group(6) != null) {
                int a = PERIODS.indexOf(pattern.toUpperCase(Locale.ROOT));
                int b = PERIODS.indexOf(hit.group(6).toUpperCase(Locale.ROOT));
                if (a < 0 || b < a || b - a > 8) continue;
                pattern = PERIODS.substring(a, b + 1);
            } else if (hit.group(7) != null || hit.group(8) != null)
                pattern +=
                        (hit.group(7) != null ? hit.group(7) : hit.group(8)).replaceAll("[,、]", "");
            periods(day, pattern, room, "");
        }
    }

    // Only explicitly dated rows in a syllabus table. Never infer weekly meetings or
    // deadlines from arbitrary dates, office hours or the course access window.
    private void outline(Element doc) {
        Pattern heading =
                Pattern.compile("(?i)^(?:date(?:s)?|class date|week / date|日期|上課日期|週次與日期)$");
        Pattern dateValue =
                Pattern.compile(
                        "(?i)^(?:(?:20\\d\\d[-/.年])?\\d{1,2}[-/.月]\\d{1,2}日?|(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?\\s+\\d{1,2})(?!\\d).*");
        int total = 0;
        for (Element table : doc.select("table")) {
            int date = -1;
            for (Element row : table.select("tr")) {
                if (++total > 250 || notes.size() >= 32) return;
                org.jsoup.select.Elements cells = row.children();
                if (cells.size() < 2 || cells.size() > 12) continue;
                if (date < 0) {
                    for (int n = 0; n < cells.size(); n++)
                        if (heading.matcher(cells.get(n).text().trim()).matches()) date = n;
                    continue;
                }
                if (date >= cells.size()) continue;
                String when = clean(cells.get(date).text(), 55);
                if (!dateValue.matcher(when).matches()) continue;
                StringBuilder text = new StringBuilder();
                for (int i = 0; i < cells.size(); i++) {
                    if (i == date) continue;
                    String part = clean(cells.get(i).text(), 150);
                    if (part.isEmpty() || part.matches("\\d{1,2}")) continue;
                    if (text.length() != 0) text.append(" · ");
                    text.append(part);
                }
                if (text.length() > 0) notes.add(when + "  ·  " + clean(text.toString(), 150));
            }
        }
    }

    static CourseTimetable cool(JSONObject course) {
        CourseTimetable result = new CourseTimetable();
        result.coolId = str(course, "id");
        result.title = clean(str(course, "name"), 150);
        String text = str(course, "course_code") + " " + result.title;
        result.code = code(text);
        JSONObject term = course.optJSONObject("term");
        result.semester = term(str(term, "name") + " " + text);
        String date = CoolRecords.time(term == null ? new JSONObject() : term, "start_at");
        if (result.semester.isEmpty() && !date.isEmpty())
            result.semester = semester(LocalDate.parse(day(date)));
        String html = str(course, "syllabus_body");
        if (!html.isEmpty() && html.length() <= 700000) {
            org.jsoup.nodes.Document doc = Jsoup.parseBodyFragment(html);
            for (Element link : doc.select("a[href]")) {
                Matcher m = LINK.matcher(link.attr("href"));
                if (!m.matches()
                        || (!result.semester.isEmpty() && !m.group(1).equals(result.semester)))
                    continue;
                result.semester = m.group(1);
                result.code = m.group(2);
                if (m.group(3) != null) result.section = m.group(3);
                break;
            }
            result.outline(doc);
            doc.select("br").before("\n");
            for (Element block : doc.select("p,li,tr,div,body")) {
                if (!block.is("tr") && !block.children().select("p,li,tr,div").isEmpty()) continue;
                for (String line :
                        (block.is("tr") ? block.text() : block.wholeText()).split("[\\n\\r]+")) {
                    if (line.length() > 350
                            || !line.matches(
                                    "(?i).*(上課(時間|時段|地點)?|授課時間|每(週|星期|禮拜)|class"
                                        + " (time|schedule|meets)|課程時間|meeting time|lecture"
                                        + " time|weekly|every (mon|tue|wed|thu|fri|sat|sun)).*"))
                        continue;
                    result.line(line);
                }
            }
        }
        return result;
    }

    JSONObject json() {
        JSONObject out = new JSONObject();
        put(out, "semester", semester);
        put(out, "code", code);
        put(out, "section", section);
        put(out, "title", title);
        put(out, "cool", coolId);
        put(out, "catalog", catalog);
        put(out, "limited", limited);
        put(out, "serial", serial);
        put(out, "notes", new JSONArray(notes));
        JSONArray meetings = new JSONArray();
        for (Meeting m : rows) {
            JSONObject row = new JSONObject();
            put(row, "day", m.weekday);
            put(row, "start", m.start.toString());
            put(row, "end", m.end.toString());
            put(row, "room", m.room);
            put(row, "building", m.building);
            put(row, "periods", m.periods);
            meetings.put(row);
        }
        return put(out, "rows", meetings);
    }

    static CourseTimetable read(JSONObject input) {
        CourseTimetable table = new CourseTimetable();
        table.coolId = str(input, "cool");
        table.title = clean(str(input, "title"), 150);
        table.code = clean(str(input, "code"), 45);
        table.section = clean(str(input, "section"), 5);
        table.semester = term(str(input, "semester"));
        table.catalog = input.optBoolean("catalog");
        table.limited = input.optBoolean("limited");
        table.serial = clean(str(input, "serial"), 12);
        JSONArray notes = input.optJSONArray("notes");
        if (notes != null)
            for (int n = 0; n < Math.min(notes.length(), 64); n++) {
                String note = clean(notes.optString(n, ""), 240);
                if (!note.isEmpty()) table.notes.add(note);
            }
        JSONArray items = input.optJSONArray("rows");
        for (int i = 0; items != null && i < Math.min(items.length(), 24); i++) {
            JSONObject row = items.optJSONObject(i);
            if (row != null)
                table.add(
                        row.optInt("day"),
                        clock(str(row, "start")),
                        clock(str(row, "end")),
                        str(row, "room"),
                        str(row, "building"),
                        str(row, "periods"));
        }
        return table;
    }
}
