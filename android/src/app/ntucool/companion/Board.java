package app.ntucool.companion;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The JSON vocabulary is shared with the portable and hosted editions. Times are Taipei wall time.
 */
final class Board {
    static final String FORMAT = "ntu-cool-personal-v1", PORTAL = "https://cool.ntu.edu.tw";
    static final String[] COVERS = {"code", "math", "economics", "design", "biology", "literature"};
    static final String[] GROUPS = {"courses", "tasks", "events", "announcements", "grades"};
    static final int MAX_BYTES = 16000000;
    static final DateTimeFormatter MINUTE =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm", Locale.ROOT);
    static final ZoneId TAIPEI = ZoneId.of("Asia/Taipei");
    static final Pattern COURSE =
            Pattern.compile("^https://cool[.]ntu[.]edu[.]tw/courses/(\\d+)(?:\\b|/)");
    final Map<String, LinkedHashMap<String, JSONObject>> tables = new LinkedHashMap<>();
    private static final Comparator<JSONObject> TASK_ORDER =
            Comparator.comparing((JSONObject obj) -> obj.optBoolean("done"))
                    .thenComparing(byDeadline(false));

    private static final Comparator<JSONObject> NEWEST_DUE = byDeadline(true);
    private static final Comparator<JSONObject> COURSE_TASK_ORDER =
            Comparator.comparing((JSONObject obj) -> obj.optBoolean("done"))
                    .thenComparing(
                            (left, right) ->
                                    left.optBoolean("done")
                                            ? NEWEST_DUE.compare(left, right)
                                            : TASK_ORDER.compare(left, right));

    private static Comparator<JSONObject> byDeadline(boolean latestFirst) {
        Comparator<String> times =
                latestFirst ? Comparator.reverseOrder() : Comparator.naturalOrder();
        return Comparator.comparing((JSONObject task) -> str(task, "due").isEmpty())
                .thenComparing(task -> str(task, "due"), times)
                .thenComparing(task -> str(task, "title"));
    }

    Board() {
        for (String key : GROUPS) tables.put(key, new LinkedHashMap<>());
    }

    static String str(JSONObject obj, String key) {
        return obj == null || obj.isNull(key) ? "" : obj.optString(key, "");
    }

    // Keep the planner's effective date in "due" for widgets, exports and older clients.
    // sourceDue exists only while a personal date differs, including an originally empty date.
    static String originalDue(JSONObject task) {
        return str(task, task.has("sourceDue") ? "sourceDue" : "due");
    }

    static void planDue(JSONObject task, String value) {
        String source = originalDue(task);
        put(task, "due", value);
        put(task, "sourceDue", source.equals(value) ? null : source);
    }

    static JSONObject put(JSONObject obj, String key, Object value) {
        try {
            return obj.put(key, value);
        } catch (JSONException e) {
            throw new IllegalArgumentException(e);
        }
    }

    static JSONObject copy(JSONObject obj) {
        if (obj == null) return put(new JSONObject(), "id", UUID.randomUUID().toString());
        try {
            return new JSONObject(obj.toString());
        } catch (JSONException e) {
            throw new IllegalArgumentException(e);
        }
    }

    static String name(JSONObject item, String field, boolean chinese) {
        String zh = str(item, field + "Zh");
        return chinese && !zh.isEmpty() ? zh : str(item, field);
    }

    // A COOL course code is often the full course name. Use it only as a fallback.
    static String courseTitle(JSONObject course, boolean chinese) {
        String title = name(course, "title", chinese).trim();
        if (title.isEmpty()) title = str(course, "titleZh").trim();
        if (title.isEmpty()) title = str(course, "code").trim();
        return displayTitle(title, chinese);
    }

    static String displayTitle(String title, boolean chinese) {
        String[] parts = title.trim().split("\\s*(?:[/／|｜]|[\\r\\n]+)\\s*");
        if (parts.length == 2 && !parts[0].isEmpty() && !parts[1].isEmpty()) {
            if (parts[0].equalsIgnoreCase(parts[1])) return parts[0];
            // Android 8/9 ICU does not accept the desktop Java IsHan pattern.
            boolean left = parts[0].codePoints().anyMatch(Character::isIdeographic);
            boolean right = parts[1].codePoints().anyMatch(Character::isIdeographic);
            // Keep technical names such as Input/Output and mixed-language titles intact.
            if (left != right && parts[left ? 1 : 0].matches(".*[A-Za-z]{3,}.*"))
                return parts[left == chinese ? 0 : 1];
        }
        return title;
    }

    static String text(InputStream stream, int max) throws IOException {
        if (stream == null) throw new IOException("No document");
        try (InputStream in = stream;
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) != -1; ) {
                if (out.size() + n > max) throw new IOException("Document too large");
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    static String link(String value) {
        if (value == null || !value.startsWith(PORTAL)) return "";
        try {
            URI uri = URI.create(value);
            if ("https".equals(uri.getScheme()) && "cool.ntu.edu.tw".equals(uri.getRawAuthority()))
                return value;
        } catch (IllegalArgumentException ignored) {
        }
        return "";
    }

    static String courseUrl(String value) {
        Matcher m = COURSE.matcher(link(value));
        return m.find() ? PORTAL + "/courses/" + m.group(1) : "";
    }

    static LocalDateTime now() {
        return LocalDateTime.now(TAIPEI).truncatedTo(ChronoUnit.MINUTES);
    }

    static String minute(LocalDateTime when) {
        return when.format(MINUTE);
    }

    static String day(String time) {
        return time.length() >= 10 ? time.substring(0, 10) : "";
    }

    static String clock(String time) {
        return time.length() >= 16 ? time.substring(11, 16) : "";
    }

    JSONObject find(String group, String id) {
        return tables.get(group).get(id);
    }

    JSONObject course(JSONObject item) {
        return find("courses", str(item, "courseId"));
    }

    void add(String key, JSONObject obj) {
        tables.get(key).put(str(obj, "id"), obj);
    }

    void remove(String key, String id) {
        tables.get(key).remove(id);
        if ("courses".equals(key))
            for (String other : GROUPS)
                if (!other.equals(key))
                    tables.get(other).values().removeIf(o -> id.equals(str(o, "courseId")));
    }

    int size(String table) {
        return tables.get(table).size();
    }

    int size() {
        int total = 0;
        for (String k : GROUPS) total += size(k);
        return total;
    }

    List<JSONObject> list(String table) {
        return new ArrayList<>(tables.get(table).values());
    }

    // The Courses grid can be arranged independently of favorite stars. A missing
    // position puts new courses after the existing layout, in their usual order.
    private static final String CARD_POSITION = "cardPosition";

    private static int position(JSONObject course) {
        return course.optInt(CARD_POSITION, Integer.MAX_VALUE);
    }

    List<JSONObject> courseCards() {
        List<JSONObject> cards = rows("courses", null);
        cards.sort(Comparator.comparingInt(Board::position));
        return cards;
    }

    boolean moveCourse(String id, int to) {
        List<JSONObject> cards = courseCards();
        int from = cards.indexOf(find("courses", id));
        if (from < 0 || to < 0 || to >= cards.size() || from == to) return false;
        cards.add(to, cards.remove(from));
        for (int i = 0; i < cards.size(); i++) put(cards.get(i), CARD_POSITION, i);
        return true;
    }

    boolean customCourseOrder() {
        for (JSONObject course : tables.get("courses").values())
            if (course.has(CARD_POSITION)) return true;
        return false;
    }

    void resetCourseOrder() {
        for (JSONObject course : tables.get("courses").values()) course.remove(CARD_POSITION);
    }

    List<JSONObject> rows(String table, String courseId) {
        List<JSONObject> rows = list(table);
        if (courseId != null) rows.removeIf(o -> !courseId.equals(str(o, "courseId")));
        switch (table) {
            case "courses":
                rows.sort(
                        Comparator.comparing((JSONObject o) -> !o.optBoolean("pinned"))
                                .thenComparingInt(Board::position));
                break;
            case "tasks":
                rows.sort(courseId == null ? TASK_ORDER : COURSE_TASK_ORDER);
                break;
            case "grades":
                GradePlan.pending(this, rows, courseId);
                rows.sort((a, b) -> str(b, "date").compareTo(str(a, "date")));
                break;
            case "events":
                rows.sort(Comparator.comparing(o -> str(o, "start")));
                break;
            case "announcements":
                rows.sort((a, b) -> str(b, "posted").compareTo(str(a, "posted")));
                break;
        }
        return rows;
    }

    // The Tasks page orders the whole filtered list before pagination. Other views keep
    // their existing open-first order, including the widget and today's reminders.
    List<JSONObject> tasks(String filter, String course, LocalDateTime time, boolean latestFirst) {
        String now = minute(time), end = time.toLocalDate().plusDays(7).toString();
        List<JSONObject> result = new ArrayList<>();
        for (JSONObject task : tables.get("tasks").values()) {
            if (!course.isEmpty() && !course.equals(str(task, "courseId"))) continue;
            String due = str(task, "due");
            boolean done = task.optBoolean("done");
            boolean past = !due.isEmpty() && due.compareTo(now) < 0;
            switch (filter) {
                case "open":
                    if (done) continue;
                    break;
                case "soon":
                    if (done || due.isEmpty() || past || due.compareTo(end) >= 0) continue;
                    break;
                case "late":
                    if (done || !past) continue;
                    break;
                case "past":
                    if (!past) continue;
                    break;
                case "done":
                    if (!done) continue;
                    break;
            }
            result.add(task);
        }
        result.sort(byDeadline(latestFirst));
        return result;
    }

    /** Return the start of the instance covering this day. Midnight ends are exclusive. */
    static String occurs(JSONObject event, LocalDate day) {
        LocalDateTime start = LocalDateTime.parse(str(event, "start"));
        LocalDateTime end = LocalDateTime.parse(str(event, "end"));
        if (day.isBefore(start.toLocalDate())) return "";
        String until = str(event, "weeklyUntil");
        if (!until.isEmpty()) {
            LocalDate last = LocalDate.parse(until);
            long weeks =
                    ChronoUnit.WEEKS.between(start.toLocalDate(), day.isBefore(last) ? day : last);
            start = start.plusWeeks(weeks);
            end = end.plusWeeks(weeks);
        }
        return day.equals(start.toLocalDate()) || end.isAfter(day.atStartOfDay())
                ? minute(start)
                : "";
    }

    List<JSONObject> on(String key, LocalDate date) {
        List<JSONObject> result = new ArrayList<>();
        for (JSONObject item : tables.get(key).values()) {
            if (key.equals("tasks")
                    ? day(str(item, "due")).equals(date.toString())
                    : !occurs(item, date).isEmpty()) result.add(item);
        }
        result.sort(
                Comparator.comparing(o -> key.equals("tasks") ? str(o, "due") : occurs(o, date)));
        return result;
    }

    static Board demo(String raw, LocalDateTime time) throws JSONException {
        Board board = read(raw, false);
        // Fictional class summaries only for two assignments in the bundled sample.
        JSONObject lists = board.find("grades", "g1"), problemSet = board.find("grades", "g3");
        if ("ds".equals(str(lists, "courseId")))
            put(
                    lists,
                    "scoreStatistics",
                    new JSONObject("{min:40,lower_q:74,median:86,upper_q:93,max:100,mean:82.5}"));
        if ("la".equals(str(problemSet, "courseId")))
            put(
                    problemSet,
                    "scoreStatistics",
                    new JSONObject("{min:22,lower_q:36,median:41,upper_q:46,max:50,mean:40.2}"));
        // The sample shows a real zero-vs-pending distinction without altering
        // the two recorded homework scores. It never runs for connected data.
        JSONObject ds = board.find("courses", "ds"), first = board.find("grades", "g2");
        if (ds != null
                && "ds".equals(str(first, "courseId"))
                && "ds".equals(str(lists, "courseId"))) {
            put(
                    ds,
                    GradePlan.CATEGORIES,
                    new JSONArray(
                            "[{id:'local-hw',name:'Homework · 作業',weight:60},"
                                    + "{id:'local-final',name:'Exams · 考試',weight:40}]"));
            put(lists, "gradeGroup", "local-hw");
            put(first, "gradeGroup", "local-hw");
            board.add(
                    "grades",
                    new JSONObject(
                            "{id:'demo-final',courseId:'ds',title:'Final exam',titleZh:'期末考',"
                                + "date:'2026-01-29',total:100,pending:true,gradeGroup:'local-final'}"));
        }
        LocalDateTime anchor = LocalDateTime.of(2026, 1, 15, 12, 0);
        long days = ChronoUnit.DAYS.between(anchor.toLocalDate(), time.toLocalDate());
        for (String group : GROUPS)
            for (JSONObject item : board.tables.get(group).values()) {
                for (String key :
                        new String[] {"start", "end", "due", "date", "weeklyUntil", "posted"}) {
                    String value = str(item, key);
                    if (value.isEmpty()) continue;
                    if (value.length() == 10)
                        put(item, key, LocalDate.parse(value).plusDays(days).toString());
                    else {
                        LocalDateTime date = LocalDateTime.parse(value);
                        put(
                                item,
                                key,
                                minute(
                                        "posted".equals(key)
                                                ? time.plusMinutes(
                                                        ChronoUnit.MINUTES.between(anchor, date))
                                                : date.plusDays(days)));
                    }
                }
            }
        return board;
    }

    String json(boolean backup) {
        JSONObject root = new JSONObject();
        if (backup) {
            put(root, "format", FORMAT);
            put(root, "saved", minute(now()));
        }
        // Keep v1's numeric score contract for the portable app. Save planned
        // local work with its course instead of inventing a zero grade.
        Map<String, JSONArray> plans = new HashMap<>();
        if (backup)
            for (JSONObject grade : tables.get("grades").values())
                if (grade.optBoolean("pending"))
                    plans.computeIfAbsent(str(grade, "courseId"), ignored -> new JSONArray())
                            .put(grade);
        for (String k : GROUPS) {
            if (backup && "announcements".equals(k)) continue;
            JSONArray a = new JSONArray();
            for (JSONObject obj : tables.get(k).values()) {
                if (backup && "grades".equals(k) && obj.optBoolean("pending")) continue;
                if (backup && "courses".equals(k) && plans.containsKey(str(obj, "id")))
                    obj = put(copy(obj), "plannedGrades", plans.get(str(obj, "id")));
                a.put(obj);
            }
            put(root, k, a);
        }
        return root.toString();
    }

    static Board read(String raw, boolean backup) throws JSONException {
        if (raw == null || (backup && raw.length() > MAX_BYTES))
            throw new JSONException("Invalid size");
        if (backup) checkDepth(raw);
        JSONObject root = new JSONObject(raw);
        if (backup) {
            require(FORMAT.equals(str(root, "format")));
            date(str(root, "saved"), true);
        }
        Board board = new Board();
        Set<String> ids = new HashSet<>();
        for (String group : GROUPS) {
            if (backup && "announcements".equals(group)) continue;
            JSONArray array = root.getJSONArray(group);
            require(!backup || array.length() <= 25000);
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.getJSONObject(i);
                String id = str(item, "id");
                require(!id.trim().isEmpty() && ids.add(id));
                if (backup) board.validate(group, item);
                GradeStats.sanitize(group, item);
                board.add(group, item);
            }
        }
        if (backup)
            for (JSONObject course : board.tables.get("courses").values()) {
                JSONArray planned = course.optJSONArray("plannedGrades");
                course.remove("plannedGrades");
                for (int i = 0; planned != null && i < planned.length(); i++) {
                    JSONObject grade = planned.getJSONObject(i);
                    String id = str(grade, "id");
                    require(
                            !id.trim().isEmpty()
                                    && ids.add(id)
                                    && board.size("grades") < 25000
                                    && str(course, "id").equals(str(grade, "courseId"))
                                    && grade.optBoolean("pending"));
                    board.validate("grades", grade);
                    GradeStats.sanitize("grades", grade);
                    board.add("grades", grade);
                }
            }
        require(!backup || !ids.isEmpty());
        return board;
    }

    private static void require(boolean ok) throws JSONException {
        if (!ok) throw new JSONException("Invalid planner backup");
    }

    private static void checkDepth(String raw) throws JSONException {
        boolean string = false;
        int depth = 0;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (string && c == '\\') i++;
            else if (c == '"') string = !string;
            else if (!string) {
                if (c == '{' || c == '[') require(++depth <= 5);
                else if (c == '}' || c == ']') require(--depth >= 0);
                else if (c == '/' || c == '\'' || c == '#')
                    throw new JSONException("Expected JSON");
            }
        }
        require(depth == 0 && !string && raw.trim().endsWith("}"));
    }

    private static void date(String s, boolean time) throws JSONException {
        try {
            String normalized =
                    time ? minute(LocalDateTime.parse(s)) : LocalDate.parse(s).toString();
            require(s.equals(normalized) && s.compareTo("1900") >= 0 && s.compareTo("2201") < 0);
        } catch (RuntimeException ex) {
            throw new JSONException("Bad date");
        }
    }

    private void validate(String kind, JSONObject obj) throws JSONException {
        for (String field :
                new String[] {
                    "id",
                    "title",
                    "titleZh",
                    "teacher",
                    "teacherZh",
                    "code",
                    "notes",
                    "notesZh",
                    "cover",
                    "courseId",
                    "body",
                    "bodyZh",
                    "memo",
                    "source",
                    "room",
                    "roomZh",
                    "url",
                    "due",
                    "sourceDue",
                    "start",
                    "end",
                    "weeklyUntil",
                    "date"
                }) {
            if (obj.has(field)) require(obj.opt(field) instanceof String);
        }
        require(!str(obj, "title").trim().isEmpty());
        require(Arrays.asList("", "calendar", "local").contains(str(obj, "source")));
        require(link(str(obj, "url")).equals(str(obj, "url")));
        if ("courses".equals(kind)) {
            require(!str(obj, "id").matches(".*[/?#\\s].*") && !str(obj, "code").trim().isEmpty());
            require(obj.has("teacher") && Arrays.asList(COVERS).contains(str(obj, "cover")));
            require(obj.opt("pinned") instanceof Boolean);
            if (obj.has(CARD_POSITION))
                require(
                        obj.opt(CARD_POSITION) instanceof Integer
                                && position(obj) >= 0
                                && position(obj) < 25000);
            return;
        }
        require(obj.has("courseId") && (course(obj) != null || str(obj, "courseId").isEmpty()));
        if ("grades".equals(kind)) {
            require(course(obj) != null);
            for (String k : new String[] {"score", "total"}) {
                if ("score".equals(k) && Boolean.TRUE.equals(obj.opt("pending")) && !obj.has(k))
                    continue;
                require(obj.opt(k) instanceof Number);
                double n = obj.getDouble(k);
                require(n >= ("score".equals(k) ? 0 : 0.01) && n <= 1000000);
            }
            date(str(obj, "date"), false);
            return;
        }
        require(obj.has("body"));
        if ("tasks".equals(kind)) {
            require(obj.has("due") && obj.opt("done") instanceof Boolean);
            require(!obj.has("submitted") && !obj.has("points"));
            if (!str(obj, "due").isEmpty()) date(str(obj, "due"), true);
            if (!str(obj, "sourceDue").isEmpty()) date(str(obj, "sourceDue"), true);
        } else {
            date(str(obj, "start"), true);
            date(str(obj, "end"), true);
            require(str(obj, "end").compareTo(str(obj, "start")) >= 0 && obj.has("room"));
            require(!obj.has("allDay") || obj.opt("allDay") instanceof Boolean);
            if (obj.has("weeklyUntil")) {
                date(str(obj, "weeklyUntil"), false);
                require(str(obj, "weeklyUntil").compareTo(day(str(obj, "start"))) >= 0);
            }
        }
    }

    Board merge(Board incoming) {
        Board out = new Board();
        for (String key : GROUPS) out.tables.get(key).putAll(tables.get(key));
        Map<String, String> byLink = new HashMap<>(), aliases = new HashMap<>();
        for (JSONObject course : list("courses")) {
            String url = courseUrl(str(course, "url"));
            if (!url.isEmpty()) byLink.put(url, str(course, "id"));
        }
        for (JSONObject course : incoming.list("courses")) {
            String root = courseUrl(str(course, "url")), id = str(course, "id");
            if (byLink.containsKey(root)) aliases.put(id, byLink.get(root));
            else if (out.find("courses", id) == null) {
                JSONObject c = copy(course);
                put(c, "pinned", out.size("courses") < 3);
                put(c, "cover", COVERS[out.size("courses") % COVERS.length]);
                out.add("courses", c);
            }
        }
        for (String key : new String[] {"events", "tasks"}) {
            boolean task = "tasks".equals(key);
            for (JSONObject entry : incoming.list(key)) {
                String id = str(entry, "id"), cid = str(entry, "courseId");
                JSONObject obj = copy(entry), old = find(key, id);
                if (aliases.containsKey(cid)) put(obj, "courseId", aliases.get(cid));
                if (task && old != null) {
                    put(obj, "done", old.optBoolean("done"));
                    if (old.has("sourceDue")) planDue(obj, str(old, "due"));
                    if (old.has("memo")) put(obj, "memo", str(old, "memo"));
                }
                out.remove(task ? "events" : "tasks", id);
                out.add(key, obj);
            }
        }
        return out;
    }
}
