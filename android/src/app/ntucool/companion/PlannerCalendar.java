package app.ntucool.companion;

import static app.ntucool.companion.Board.*;

import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Bounded, offline iCalendar reader and writer for course calendars and Canvas assignments. */
final class PlannerCalendar {
    static final int MAX = 2000000;
    static final DateTimeFormatter BASIC =
            DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss", Locale.ROOT)
                    .withResolverStyle(ResolverStyle.STRICT);
    static final Pattern CODE = Pattern.compile("\\b[A-Za-z]{2,8} ?\\d{3,5}[a-z]?\\b");
    static final Pattern NUMBER = Pattern.compile("(?:/courses/|course_)(\\d+)");
    static final Pattern LABEL = Pattern.compile("\\[([^\\[\\]]+)\\]\\s*$");
    static final Pattern TASK =
            Pattern.compile("(?i)^(?:(?:HW|Assignment|Homework|Quiz|Problem Set)\\b|作業|測驗|小考)");
    static final Pattern TASK_URL = Pattern.compile("(?i)assignment|due[_-]?date|quiz");
    static final Pattern TZ = Pattern.compile("(?i);TZID=\"?([^;\"\\r\\n]+)");
    static final String[] DAYS = {"MO", "TU", "WE", "TH", "FR", "SA", "SU"};
    final Board data = new Board();
    int skipped;
    boolean truncated;
    private final Map<String, String> byCourse = new HashMap<>();
    private final Set<String> overrides = new HashSet<>();
    private final LocalDate today;
    private int budget = 150000;
    private int room = 10500000;

    static final class Entry {
        final Map<String, String> fields = new HashMap<>(), zones = new HashMap<>();
        final boolean todo;
        String course, code, number, url, title;

        Entry(boolean todo) {
            this.todo = todo;
        }

        String get(String k) {
            return fields.getOrDefault(k, "");
        }

        void property(String line) {
            int colon = line.indexOf(':');
            if (colon < 1) return;
            String key = line.substring(0, colon),
                    tag = key.split(";", 2)[0].toUpperCase(Locale.ROOT);
            String value = unescape(line.substring(colon + 1)).trim();
            Matcher tz = TZ.matcher(key);
            if (tz.find()) zones.put(tag, tz.group(1));
            if (tag.equals("EXDATE") || tag.equals("RDATE"))
                fields.merge(tag, value, (a, b) -> a + "," + b);
            else fields.putIfAbsent(tag, value);
        }

        void prepare() {
            String summary = limit(get("SUMMARY"), 500);
            Matcher label = LABEL.matcher(summary);
            course = get("X-COOL-COURSE");
            title = summary;
            if (label.find()) {
                if (course.isEmpty()) course = label.group(1).trim();
                title = summary.substring(0, label.start()).trim();
                if (title.isEmpty()) title = summary;
            }
            url = link(limit(get("URL"), 4096));
            number = first(NUMBER, url, 1);
            code = limit(get("X-COOL-CODE"), 100);
            course = limit(course, 500);
            if (code.isEmpty()) code = first(CODE, course, 0);
            if (course.isEmpty())
                course = !code.isEmpty() ? code : number.isEmpty() ? "" : "NTU COOL " + number;
        }

        ZonedDateTime time(String key) {
            return time(key, get(key));
        }

        ZonedDateTime time(String key, String value) {
            String zone = zones.getOrDefault(key, zones.getOrDefault("DTSTART", "Asia/Taipei"));
            if (value.endsWith("Z")) {
                zone = "UTC";
                value = value.substring(0, value.length() - 1);
            }
            if (zone.equals("Taipei Standard Time")) zone = "Asia/Taipei";
            if (value.length() == 8)
                return LocalDate.parse(value, DateTimeFormatter.BASIC_ISO_DATE)
                        .atStartOfDay(TAIPEI);
            if (value.length() == 13) value += "00";
            LocalDateTime date = LocalDateTime.parse(value, BASIC);
            return date.atZone(ZoneId.of(zone));
        }
    }

    static String first(Pattern pattern, String value, int group) {
        Matcher m = pattern.matcher(value);
        return m.find() ? m.group(group) : "";
    }

    private static String limit(String val, int length) {
        if (val.length() <= length) return val;
        return val.substring(
                0, Character.isHighSurrogate(val.charAt(length - 1)) ? length - 1 : length);
    }

    private static String unescape(String raw) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '\\' && i + 1 < raw.length()) {
                c = raw.charAt(++i);
                if (c == 'n' || c == 'N') c = '\n';
            }
            s.append(c);
        }
        return s.toString();
    }

    private static String encode(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8")
                    .replace("+", "%20")
                    .replace("%7E", "~")
                    .replace("%21", "!")
                    .replace("%27", "'")
                    .replace("%28", "(")
                    .replace("%29", ")");
        } catch (UnsupportedEncodingException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String local(ZonedDateTime when) {
        LocalDateTime t = when.withZoneSameInstant(TAIPEI).toLocalDateTime();
        if (t.getYear() < 1900 || t.getYear() > 2200) throw new IllegalArgumentException("Date");
        return minute(t);
    }

    private static String occurrence(String uid, ZonedDateTime time, boolean date) {
        if (date) return uid + "#" + time.toLocalDate();
        return uid
                + "#"
                + time.format(DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss", Locale.ROOT))
                + (time.getZone().getId().equals("UTC") ? "Z" : "");
    }

    PlannerCalendar(String text, LocalDate today) {
        this.today = today;
        if (text.length() > MAX) throw new IllegalArgumentException("Size");
        String raw =
                text.replace("\uFEFF", "")
                        .trim()
                        .replace("\r\n", "\n")
                        .replace('\r', '\n')
                        .replace("\n ", "")
                        .replace("\n\t", "");
        if (!raw.regionMatches(true, 0, "BEGIN:VCALENDAR", 0, 15)
                || !raw.toUpperCase(Locale.ROOT).endsWith("END:VCALENDAR"))
            throw new IllegalArgumentException("Calendar");
        Entry current = null;
        int depth = 0;
        ArrayList<Entry> entries = new ArrayList<>();
        for (String line : raw.split("\n")) {
            if (current == null) {
                if (line.equalsIgnoreCase("BEGIN:VEVENT") || line.equalsIgnoreCase("BEGIN:VTODO"))
                    current = new Entry(line.equalsIgnoreCase("BEGIN:VTODO"));
            } else if (line.regionMatches(true, 0, "BEGIN:", 0, 6)) depth++;
            else if (line.regionMatches(true, 0, "END:", 0, 4)) {
                if (depth > 0) {
                    depth--;
                    continue;
                }
                if (!line.equalsIgnoreCase(current.todo ? "END:VTODO" : "END:VEVENT"))
                    throw new IllegalArgumentException("Component");
                Entry e = current;
                current = null;
                e.prepare();
                if (!e.number.isEmpty() && !e.course.isEmpty())
                    byCourse.merge(
                            e.course.toLowerCase(Locale.ROOT),
                            e.number,
                            (a, b) -> a.equals(b) ? a : "");
                try {
                    if (!e.get("RECURRENCE-ID").isEmpty())
                        overrides.add(e.get("UID") + "#" + local(e.time("RECURRENCE-ID")));
                    entries.add(e);
                } catch (RuntimeException bad) {
                    skipped++;
                }
                if (entries.size() >= 10000) {
                    truncated = true;
                    break;
                }
            } else if (depth == 0) current.property(line);
        }
        if (current != null) throw new IllegalArgumentException("Incomplete calendar");
        for (Entry e : entries) {
            if (full()) break;
            try {
                expand(e);
            } catch (RuntimeException invalid) {
                skipped++;
            }
        }
    }

    private boolean full() {
        if (budget < 0 || room < 0 || data.size("events") + data.size("tasks") >= 2000) {
            truncated = true;
            return true;
        }
        return false;
    }

    private void expand(Entry e) {
        String key = e.todo && !e.get("DUE").isEmpty() ? "DUE" : "DTSTART";
        String uid = e.get("UID");
        if (e.title.isEmpty()
                || e.get("STATUS").equalsIgnoreCase("CANCELLED")
                || uid.length() > 1024) {
            skipped++;
            return;
        }
        if (e.get(key).isEmpty()) {
            // A non-recurring VTODO may omit both dates. Keep it out of the calendar
            // until the user assigns a planner date. A broken event is still invalid.
            if (e.todo
                    && !"EVENT".equals(e.get("X-COOL-KIND"))
                    && !e.fields.containsKey("DTSTART")
                    && !e.fields.containsKey("DUE")
                    && !e.fields.containsKey("RRULE")
                    && !e.fields.containsKey("RDATE")
                    && !e.fields.containsKey("RECURRENCE-ID")
                    && !e.fields.containsKey("DURATION")) {
                add(e, "", "", uid.isEmpty() ? e.title + "--" + e.url : uid, false);
            } else skipped++;
            return;
        }
        ZonedDateTime start = e.time(key), end = start;
        boolean date = e.get(key).length() == 8;
        if (!e.todo) {
            if (!e.get("DTEND").isEmpty()) end = e.time("DTEND");
            else if (!e.get("DURATION").isEmpty())
                end = start.plus(Duration.parse(e.get("DURATION")));
            else if (date) end = start.plusDays(1);
        }
        if (!e.get("RECURRENCE-ID").isEmpty()) uid = occurrence(uid, e.time("RECURRENCE-ID"), date);
        if (uid.isEmpty()) uid = e.title + "-" + local(start) + "-" + e.url;
        String rule = e.get("RRULE");
        if (rule.isEmpty() && e.get("RDATE").isEmpty()) {
            add(e, start, end, uid, date);
            return;
        }
        Duration duration = Duration.between(start, end);
        Map<String, String> params = new HashMap<>();
        for (String pair : rule.toUpperCase(Locale.ROOT).split(";")) {
            String[] p = pair.split("=", 2);
            if (p.length > 1) params.put(p[0], p[1]);
        }
        String freq = params.getOrDefault("FREQ", "ONCE");
        int interval = Integer.parseInt(params.getOrDefault("INTERVAL", "1"));
        int count = Integer.parseInt(params.getOrDefault("COUNT", "1000000"));
        if (interval < 1 || count < 1 || interval > 10000)
            throw new IllegalArgumentException("Bad interval");
        String days = "," + params.getOrDefault("BYDAY", "") + ",";
        if (!days.equals(",,") && !days.matches(",(?:(?:MO|TU|WE|TH|FR|SA|SU),)+"))
            throw new IllegalArgumentException("Unsupported ordinal");
        for (String part : params.keySet())
            if (!part.matches("FREQ|UNTIL|COUNT|BYDAY|INTERVAL|WKST|BYMONTHDAY|BYMONTH"))
                throw new IllegalArgumentException("Unsupported rule");
        String monthDay = params.get("BYMONTHDAY"), month = params.get("BYMONTH");
        if (monthDay != null && !monthDay.matches("[0-9]{1,2}"))
            throw new IllegalArgumentException("Day");
        if (month != null && !month.matches("[0-9]{1,2}"))
            throw new IllegalArgumentException("Month");
        Set<String> except = new HashSet<>();
        for (String value : e.get("EXDATE").split(","))
            if (!value.isEmpty()) except.add(local(e.time("EXDATE", value)));
        ZonedDateTime until = null;
        if (params.containsKey("UNTIL")) {
            String value = params.get("UNTIL");
            until = e.time("UNTIL", value);
            if (value.length() == 8) until = until.plusDays(1).minusSeconds(1);
        }
        LocalDate low = today.minusDays(365), high = today.plusDays(730);
        LocalDate first = start.toLocalDate();
        int seen = 0;
        for (ZonedDateTime next = start; seen < count; next = next.plusDays(1)) {
            if (full()) return;
            if (until != null && next.isAfter(until)) break;
            LocalDate d = next.toLocalDate();
            if (d.isAfter(high) || --budget < 0 || seen >= 5000) {
                truncated = true;
                break;
            }
            long delta = ChronoUnit.DAYS.between(first, d);
            int weekday = d.getDayOfWeek().getValue();
            if (!days.equals(",,") && !days.contains("," + DAYS[weekday - 1] + ",")) continue;
            if (month != null && Integer.parseInt(month) != d.getMonthValue()) continue;
            int md = monthDay == null ? first.getDayOfMonth() : Integer.parseInt(monthDay);
            if (monthDay != null && md != d.getDayOfMonth()) continue;
            switch (freq) {
                case "ONCE":
                    break;
                case "DAILY":
                    if (delta % interval != 0) continue;
                    break;
                case "WEEKLY":
                    int firstDay = first.getDayOfWeek().getValue();
                    int shift = "SU".equals(params.get("WKST")) ? firstDay % 7 : firstDay - 1;
                    if (((delta + shift) / 7) % interval != 0
                            || days.equals(",,") && delta % 7 != 0) continue;
                    break;
                case "MONTHLY":
                    if (ChronoUnit.MONTHS.between(first.withDayOfMonth(1), d.withDayOfMonth(1))
                                            % interval
                                    != 0
                            || days.equals(",,") && d.getDayOfMonth() != md) continue;
                    break;
                case "YEARLY":
                    if ((d.getYear() - first.getYear()) % interval != 0
                            || month == null && d.getMonthValue() != first.getMonthValue()
                            || d.getDayOfMonth() != md) continue;
                    break;
                default:
                    throw new IllegalArgumentException("Unsupported frequency");
            }
            seen++;
            if (d.isBefore(low)) truncated = true;
            else if (!except.contains(local(next)) && !overrides.contains(uid + "#" + local(next)))
                add(e, next, next.plus(duration), occurrence(uid, next, date), date);
            if (freq.equals("ONCE")) break;
        }
        for (String value : e.get("RDATE").split(",")) {
            if (value.isEmpty() || full()) continue;
            ZonedDateTime z = e.time("RDATE", value);
            if (!except.contains(local(z)) && !overrides.contains(uid + "#" + local(z)))
                add(e, z, z.plus(duration), occurrence(uid, z, date), date);
        }
    }

    private void add(Entry e, ZonedDateTime from, ZonedDateTime to, String uid, boolean date) {
        add(e, local(from), local(to), uid, date);
    }

    private void add(Entry e, String value, String finish, String uid, boolean date) {
        String id = "ics:" + uid;
        String body = limit(e.get("DESCRIPTION"), 12000), roomName = limit(e.get("LOCATION"), 500);
        room -=
                300
                        + body.length()
                        + roomName.length()
                        + id.length()
                        + e.url.length()
                        + e.title.length()
                        + e.course.length() * 2;
        if (full()) return;
        String kind = e.get("X-COOL-KIND");
        boolean task =
                "TASK".equals(kind)
                        || !"EVENT".equals(kind)
                                && (e.todo
                                        || !e.get("DUE").isEmpty()
                                        || TASK_URL.matcher(uid + " " + e.url).find()
                                        || TASK.matcher(e.get("SUMMARY")).find());
        String name = e.course.toLowerCase(Locale.ROOT), number = e.number;
        if (number.isEmpty()) number = byCourse.getOrDefault(name, "");
        String cid =
                name.isEmpty()
                        ? ""
                        : "ics-course-" + (number.isEmpty() ? "label-" + encode(name) : number);
        if (!cid.isEmpty() && data.find("courses", cid) == null) {
            JSONObject course = new JSONObject();
            put(course, "id", cid);
            put(course, "title", e.course);
            put(course, "source", "calendar");
            put(course, "code", e.code.isEmpty() ? "NTU COOL" : e.code);
            put(course, "teacher", "");
            put(course, "cover", COVERS[data.size("courses") % COVERS.length]);
            put(course, "pinned", data.size("courses") < 3);
            if (!number.isEmpty()) put(course, "url", PORTAL + "/courses/" + number);
            data.add("courses", course);
        }
        JSONObject obj = new JSONObject();
        put(obj, "source", "calendar");
        put(obj, "id", id);
        put(obj, "title", e.title);
        put(obj, "courseId", cid);
        put(obj, "body", body);
        put(obj, "url", e.url);
        if (task) {
            put(obj, "due", date ? day(value) + "T23:59" : value);
            put(
                    obj,
                    "done",
                    "COMPLETED".equals(e.get("STATUS")) || "TRUE".equals(e.get("X-COOL-DONE")));
        } else {
            put(obj, "start", value);
            put(obj, "end", finish.compareTo(value) < 0 ? value : finish);
            put(obj, "allDay", date);
            put(obj, "room", roomName);
        }
        data.remove(task ? "events" : "tasks", id);
        data.add(task ? "tasks" : "events", obj);
    }

    private static String escape(String t) {
        return t.replace("\\", "\\\\")
                .replace(",", "\\,")
                .replace(";", "\\;")
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .replace("\n", "\\n");
    }

    private static String utc(String t) {
        return LocalDateTime.parse(t)
                        .atZone(TAIPEI)
                        .withZoneSameInstant(ZoneOffset.UTC)
                        .format(BASIC)
                + "Z";
    }

    private static void line(StringBuilder sb, String text) {
        int bytes = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            int n = cp < 128 ? 1 : cp < 2048 ? 2 : cp < 65536 ? 3 : 4;
            if (bytes + n > 75) {
                sb.append("\r\n ");
                bytes = 1;
            }
            sb.appendCodePoint(cp);
            bytes += n;
            i += Character.charCount(cp);
        }
        sb.append("\r\n");
    }

    static String export(Board board, boolean zh) {
        return export(board, zh, false);
    }

    static String export(Board board, boolean zh, boolean todos) {
        StringBuilder out =
                new StringBuilder(
                        "BEGIN:VCALENDAR\r\n"
                                + "VERSION:2.0\r\n"
                                + "PRODID:-//NTU One//Student Planner//EN\r\n"
                                + "CALSCALE:GREGORIAN\r\n"
                                + "X-WR-CALNAME:NTU One\r\n");
        String stamp = LocalDateTime.now(ZoneOffset.UTC).format(BASIC) + "Z";
        for (String key : new String[] {"events", "tasks"})
            for (JSONObject item : board.tables.get(key).values()) {
                boolean task = key.equals("tasks");
                String id = str(item, "id"), begin = str(item, task ? "due" : "start");
                if (todos && (!task || item.optBoolean("done"))) continue;
                if (begin.isEmpty() && !todos) continue;
                String type = begin.isEmpty() ? "VTODO" : "VEVENT";
                JSONObject c = board.course(item);
                String title = name(item, "title", zh), course = name(c, "title", zh);
                String uid = id.startsWith("ics:") ? id.substring(4) : id + "@cool-companion.local";
                line(out, "BEGIN:" + type);
                line(out, "UID:" + escape(uid));
                line(out, "DTSTAMP:" + stamp);
                line(
                        out,
                        "SUMMARY:" + escape(title + (course.isEmpty() ? "" : " [" + course + "]")));
                if (c != null) {
                    line(out, "X-COOL-COURSE:" + escape(course));
                    line(out, "X-COOL-CODE:" + escape(str(c, "code")));
                }
                line(out, "X-COOL-KIND:" + (task ? "TASK" : "EVENT"));
                if (task) {
                    if (!begin.isEmpty()) line(out, "DTSTART:" + utc(begin));
                    line(out, "X-COOL-DONE:" + (item.optBoolean("done") ? "TRUE" : "FALSE"));
                } else {
                    String end = str(item, "end"), until = str(item, "weeklyUntil");
                    boolean all = item.optBoolean("allDay");
                    if (all) {
                        line(out, "DTSTART;VALUE=DATE:" + day(begin).replace("-", ""));
                        LocalDate last = LocalDate.parse(day(end));
                        if (!end.endsWith("T00:00") || day(begin).equals(day(end)))
                            last = last.plusDays(1);
                        line(
                                out,
                                "DTEND;VALUE=DATE:"
                                        + last.format(DateTimeFormatter.BASIC_ISO_DATE));
                    } else {
                        line(out, "DTSTART:" + utc(begin));
                        if (end.compareTo(begin) > 0) line(out, "DTEND:" + utc(end));
                    }
                    if (!until.isEmpty())
                        line(
                                out,
                                "RRULE:FREQ=WEEKLY;UNTIL="
                                        + (all ? until.replace("-", "") : utc(until + "T23:59")));
                    String room = name(item, "room", zh);
                    if (!room.isEmpty()) line(out, "LOCATION:" + escape(room));
                }
                String body = name(item, "body", zh), url = link(str(item, "url"));
                if (!body.isEmpty()) line(out, "DESCRIPTION:" + escape(body));
                if (!url.isEmpty()) line(out, "URL:" + url);
                line(out, "END:" + type);
            }
        line(out, "END:VCALENDAR");
        return out.toString();
    }
}
