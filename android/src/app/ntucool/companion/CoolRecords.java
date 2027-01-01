package app.ntucool.companion;

import static app.ntucool.companion.Board.*;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Converts Canvas responses to bounded, local planner records. Server HTML and arbitrary links
 * never enter the planner. Partial refreshes leave all missing records intact.
 */
final class CoolRecords {
    private static final Pattern NUMBER = Pattern.compile("[1-9][0-9]{0,15}");
    private static final String EVENT = PORTAL + "/calendar?event_id=";
    private static final Pattern MARKUP =
            Pattern.compile(
                    "(?i)<(?:!--|(/?)([a-z][a-z0-9:-]*)(?=[\\s/>]))|&(#x[0-9a-f]{1,6}|#[0-9]{1,7}|[a-z]{2,12});");
    private static final Pattern BLOCK = Pattern.compile("p|div|li|h[1-6]|tr");
    // Same subject order and artwork as the web edition. Only used for new courses.
    private static final Pattern[] SUBJECTS = {
        Pattern.compile("(?i)CSIE|EE\\s?[0-9]|資訊|程式|Computer|Data Structure"),
        Pattern.compile("(?i)MATH|數學|代數|Calculus"),
        Pattern.compile("(?i)ECON|ACCT|經濟|Finance"),
        Pattern.compile("(?i)Design|設計|藝術"),
        Pattern.compile("(?i)BIO|LS\\s?[0-9]|生物|生命|化學"),
        Pattern.compile("(?i)FL\\s?[0-9]|ENGL|English|文學|語文|英文")
    };
    private final Board staged = new Board();
    private final Set<String> ids = new HashSet<>();
    private final Map<String, String> links = new HashMap<>();
    private final Map<String, String> courseIds = new HashMap<>();
    private final Set<String> hiddenStats = new HashSet<>();
    private final MessageDigest digest;
    private int remaining = MAX_BYTES - 512;

    private static String courseLink(JSONObject row) {
        // Prefer the original Canvas ID even if the student changed or cleared the link.
        String origin = str(row.optJSONObject("coolSync"), "course");
        return NUMBER.matcher(origin).matches()
                ? PORTAL + "/courses/" + origin
                : CampusUrls.item(str(row, "url"));
    }

    private CoolRecords(Board target, String selected) throws JSONException {
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
        // Copy the maps only. Each touched row is copied before it is edited.
        for (String group : GROUPS) {
            for (JSONObject row : target.tables.get(group).values()) {
                String id = str(row, "id");
                if (!ids.add(id)) throw new JSONException("Duplicate planner ID");
                boolean course = "courses".equals(group);
                // Carry unrelated rows forward exactly. Do not let an edited URL on an
                // unrelated course, task or score match a record in this refresh.
                if (selected != null && !selected.equals(course ? id : str(row, "courseId"))) {
                    staged.add(group, row);
                    remaining -= bytes(row);
                    continue;
                }
                String url = course ? courseLink(row) : CampusUrls.item(str(row, "url"));
                if ("events".equals(group)) {
                    String event = str(row, "url");
                    if (event.startsWith(EVENT)
                            && NUMBER.matcher(event.substring(EVENT.length())).matches())
                        url = event;
                }
                if (!url.isEmpty()) links.putIfAbsent(group + url, id);
                // A prior publication is not evidence that Canvas still shares these numbers.
                // Even on partial reads, keep personal records but expire their online summaries.
                if (row.has("scoreStatistics") || row.has("currentScore")) {
                    row = copy(row);
                    row.remove("scoreStatistics");
                    row.remove("currentScore");
                }
                staged.add(group, row);
                remaining -= bytes(row);
            }
        }
    }

    /** Never partially mutate a user's planner if parsing or size validation fails. */
    static void merge(Board target, JSONObject payload) throws JSONException {
        merge(target, payload, null);
    }

    /** Refresh grades in one existing course. A scoped response cannot add another course. */
    static void mergeCourse(Board target, JSONObject payload, String cid) throws JSONException {
        if (cid == null || !NUMBER.matcher(cid).matches())
            throw new JSONException("Invalid course ID");
        merge(target, payload, cid);
    }

    private static void merge(Board target, JSONObject payload, String cid) throws JSONException {
        if (payload == null) throw new JSONException("Missing COOL records");
        JSONArray courses = payload.getJSONArray("courses");
        JSONArray assignments = payload.getJSONArray("assignments");
        JSONArray announcements = payload.getJSONArray("announcements");
        JSONArray events = payload.has("events") ? payload.getJSONArray("events") : new JSONArray();
        if (courses.length() > 100
                || assignments.length() > 5000
                || announcements.length() > 2000
                || events.length() > 2000) throw new JSONException("Too many COOL records");
        String selected = null;
        if (cid != null) {
            if (courses.length() != 1 || events.length() != 0 || announcements.length() != 0)
                throw new JSONException("Expected grades from one course");
            JSONObject source = courses.getJSONObject(0);
            if (!cid.equals(str(source, "id"))
                    || source.optBoolean("access_restricted_by_date")
                    || text(source, "name", 200).isEmpty())
                throw new JSONException("Unexpected course");
            String url = PORTAL + "/courses/" + cid;
            for (JSONObject row : target.tables.get("courses").values()) {
                if (!url.equals(courseLink(row))) continue;
                if (selected != null) throw new JSONException("Ambiguous course");
                selected = str(row, "id");
            }
            if (selected == null || selected.isEmpty()) throw new JSONException("Course missing");
            for (int i = 0; i < assignments.length(); i++)
                if (!cid.equals(str(assignments.getJSONObject(i), "course_id")))
                    throw new JSONException("Unexpected assignment course");
        }
        CoolRecords records = new CoolRecords(target, selected);
        for (int i = 0; i < courses.length(); i++) records.course(courses.getJSONObject(i));
        for (int i = 0; i < assignments.length(); i++)
            records.assignment(assignments.getJSONObject(i));
        for (int i = 0; i < announcements.length(); i++)
            records.post(announcements.getJSONObject(i));
        for (int i = 0; i < events.length(); i++) records.event(events.getJSONObject(i));
        target.tables.putAll(records.staged.tables);
    }

    private static int bytes(JSONObject row) {
        return row.toString().getBytes(StandardCharsets.UTF_8).length + 1;
    }

    // Baselines distinguish an edited field from a stale one without retaining an extra copy of
    // descriptions or an edit history. Normalize numeric JSON values across save/load cycles.
    private String fingerprint(Object value) throws JSONException {
        String text =
                value instanceof Number
                        ? JSONObject.numberToString((Number) value)
                        : String.valueOf(value);
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
    }

    private final class Record {
        final String group, id;
        final JSONObject row, baseline;

        Record(String group, String preferred, String url) {
            this.group = group;
            String key = group + url;
            String match = links.get(key);
            if (match == null) {
                match = preferred;
                int suffix = 1;
                while (!ids.add(match)) match = preferred + "-" + ++suffix;
                links.put(key, match);
                row = new JSONObject();
                put(row, "id", match);
                put(row, "source", "local");
            } else {
                JSONObject existing = staged.find(group, match);
                remaining += bytes(existing);
                row = copy(existing);
            }
            id = match;
            JSONObject previous = row.optJSONObject("coolSync");
            if (!"courses".equals(group) || !NUMBER.matcher(str(previous, "course")).matches())
                put(row, "url", url);
            baseline = previous == null ? new JSONObject() : previous;
        }

        boolean canRefresh(String name, Object value) throws JSONException {
            Object current = row.opt(name);
            if (row.isNull(name)) return true;
            String prior = baseline.has(name) ? str(baseline, name) : fingerprint(value);
            return (!baseline.has(name) && "".equals(current))
                    || prior.equals(fingerprint(current));
        }

        void field(String name, Object value) throws JSONException {
            if (canRefresh(name, value)) {
                put(row, name, value);
                put(baseline, name, fingerprint(value));
            }
        }

        void save() throws JSONException {
            if (baseline.length() != 0) put(row, "coolSync", baseline);
            staged.add(group, row);
            remaining -= bytes(row);
            if (remaining < 0 || staged.size(group) > 25000)
                throw new JSONException("Planner capacity exceeded");
        }
    }

    private static String number(JSONObject obj, String field) throws JSONException {
        String id = str(obj, field);
        if (!NUMBER.matcher(id).matches()) throw new JSONException("Invalid COOL record ID");
        return id;
    }

    private void course(JSONObject c) throws JSONException {
        String title = text(c, "name", 200);
        if (title.isEmpty() || c.optBoolean("access_restricted_by_date")) return;
        String cid = number(c, "id");
        Record rec = new Record("courses", "cool-course-" + cid, PORTAL + "/courses/" + cid);
        put(rec.baseline, "course", cid);
        if (c.optBoolean("hide_distribution_graphs")) hiddenStats.add(cid);
        double current = GradeStats.number(c, "current_score");
        if (Double.isFinite(current) && !c.optBoolean("hide_final_grades"))
            put(rec.row, "currentScore", current);
        JSONArray source = c.optJSONArray("assignment_groups");
        if (source != null) {
            JSONArray groups = new JSONArray();
            boolean dropRules = false;
            for (int i = 0; i < Math.min(source.length(), GradePlan.GROUP_LIMIT); i++) {
                JSONObject group = source.optJSONObject(i);
                if (group == null) continue;
                String name = text(group, "name", 80), id = str(group, "id");
                if (!NUMBER.matcher(id).matches() || name.isEmpty()) continue;
                if (group.optBoolean("has_drop_rules")) dropRules = true;
                JSONObject entry = put(new JSONObject(), "id", "cool-" + id);
                put(entry, "name", name);
                double weight = GradeStats.number(group, "group_weight");
                if (c.optBoolean("apply_assignment_group_weights") && weight <= 100)
                    put(entry, "weight", weight);
                else if (!c.has("apply_assignment_group_weights")
                        || c.optBoolean("apply_assignment_group_weights")
                                && !group.has("group_weight")) {
                    JSONObject prior = GradePlan.find(rec.row, "coolGroups", "cool-" + id);
                    double saved = GradePlan.weight(prior);
                    if (Double.isFinite(saved)) put(entry, "weight", saved);
                }
                groups.put(entry);
            }
            put(rec.row, "coolGroups", groups.length() > 0 ? groups : null);
            put(rec.row, "gradeDropRules", dropRules ? true : null);
        }
        String code = text(c, "course_code", 60);
        rec.field("title", title);
        if (!code.isEmpty() || !rec.row.has("code")) rec.field("code", code.isEmpty() ? cid : code);
        JSONArray people = c.optJSONArray("teachers");
        StringBuilder teachers = new StringBuilder();
        for (int i = 0; people != null && i < Math.min(people.length(), 12); i++) {
            JSONObject who = people.optJSONObject(i);
            if (who == null) continue;
            for (String label : new String[] {"display_name", "short_name", "name"}) {
                String name = text(who, label, 160);
                if (name.isEmpty()) continue;
                if (teachers.length() > 0) teachers.append(", ");
                teachers.append(name);
                break;
            }
        }
        if (teachers.length() > 0 || !rec.row.has("teacher"))
            rec.field("teacher", clean(teachers.toString(), 160, false));
        int index = staged.size("courses");
        if (!rec.row.has("pinned")) put(rec.row, "pinned", index < 3);
        if (!rec.row.has("cover")) {
            String subject = code + " " + title;
            int cover = index % COVERS.length;
            for (int i = 0; i < SUBJECTS.length; i++) {
                if (SUBJECTS[i].matcher(subject).find()) {
                    cover = i;
                    break;
                }
            }
            put(rec.row, "cover", COVERS[cover]);
        }
        rec.save();
        courseIds.put(cid, rec.id);
    }

    private void assignment(JSONObject a) throws JSONException {
        String cid = str(a, "course_id");
        String title = text(a, "name", 500);
        if (!courseIds.containsKey(cid) || title.isEmpty() || !a.optBoolean("published", true))
            return;
        String aid = number(a, "id");
        String key = cid + "-" + aid;
        String url = PORTAL + "/courses/" + cid + "/assignments/" + aid;
        Record rec = new Record("tasks", "cool-task-" + key, url);
        rec.field("courseId", courseIds.get(cid));
        rec.field("title", title);
        if (a.has("description") || !rec.row.has("body"))
            rec.field("body", plain(a, "description"));
        String due = time(a, "due_at");
        if (!due.isEmpty() || !rec.row.has("due") || (a.has("due_at") && a.isNull("due_at"))) {
            // A personal deadline does not freeze the official one. Keep the latest COOL
            // value for comparison and reset, including for edits made on older versions.
            if (rec.row.has("sourceDue") || !rec.canRefresh("due", due)) {
                put(rec.row, "sourceDue", due.equals(str(rec.row, "due")) ? null : due);
                put(rec.baseline, "due", fingerprint(due));
            } else rec.field("due", due);
        }
        JSONObject s = a.optJSONObject("submission");
        String status = str(s, "workflow_state");
        boolean submitted =
                s != null
                        && (s.optBoolean("excused")
                                || (!s.optBoolean("missing")
                                        && (!time(s, "submitted_at").isEmpty()
                                                || "submitted".equals(status)
                                                || "graded".equals(status)
                                                || "pending_review".equals(status))));
        if (!rec.row.has("done") || submitted) rec.field("done", submitted);
        double total = GradeStats.number(a, "points_possible");
        // A row recovered from the student grade table can contain a newly posted
        // score without repeating the assignment's denominator or category.
        if (!a.has("points_possible")) total = GradeStats.possible(rec.row);
        boolean omitted =
                a.optBoolean("omit_from_final_grade")
                        || (s != null && s.optBoolean("excused"))
                        || "not_graded".equals(str(a, "grading_type"));
        String group = str(a, "assignment_group_id");
        String category = NUMBER.matcher(group).matches() ? "cool-" + group : null;
        if (!a.has("assignment_group_id") && rec.row.has("gradeGroup"))
            category = str(rec.row, "gradeGroup");
        put(rec.row, "gradeGroup", category);
        put(rec.row, "gradeItem", true);
        boolean reviewed =
                a.has("submission")
                        || a.optBoolean("muted")
                        || a.optBoolean("hidden")
                        || "not_graded".equals(str(a, "grading_type"));
        boolean released = GradeStats.released(a, s);
        if (reviewed)
            put(
                    rec.row,
                    "releasedPoints",
                    !(total >= 0.01) && released ? s.optDouble("score") : null);
        put(rec.row, "pointsPossible", Double.isFinite(total) ? total : null);
        put(rec.row, "omitted", omitted ? true : null);
        rec.save();

        if (!(total >= 0.01) || !released) {
            // Missing in a partially available response is not a withdrawal.
            if (reviewed) withdraw(url);
            return;
        }
        Record grade = new Record("grades", "cool-grade-" + key, url);
        grade.field("title", title);
        grade.field("courseId", courseIds.get(cid));
        grade.field("score", s.getDouble("score"));
        grade.field("total", total);
        String date = day(time(s, "graded_at", "posted_at"));
        if (!date.isEmpty()) {
            grade.field("date", date);
            grade.row.remove("importDate");
        } else if (!grade.row.has("date")) {
            // v1 requires a date. Keep the first import date stable and distinguish it in the UI.
            grade.field("date", now().toLocalDate().toString());
            put(grade.row, "importDate", true);
        }
        boolean sameCourse = courseIds.get(cid).equals(str(grade.row, "courseId"));
        put(grade.row, "omitted", sameCourse && omitted ? true : null);
        put(grade.row, "gradeGroup", sameCourse ? category : null);
        if (sameCourse
                && total == grade.row.optDouble("total")
                && !hiddenStats.contains(cid)
                && !a.optBoolean("hide_distribution_graphs"))
            put(
                    grade.row,
                    "scoreStatistics",
                    GradeStats.statistics(a.optJSONObject("score_statistics")));
        else grade.row.remove("scoreStatistics");
        grade.save();
    }

    // A refreshed assignment can explicitly lose its grade. Only retire an untouched synced row.
    // An absent assignment on a partial page never reaches this method.
    private void withdraw(String url) throws JSONException {
        String id = links.get("grades" + url);
        if (id == null) return;
        JSONObject row = staged.find("grades", id);
        JSONObject prior = row.optJSONObject("coolSync");
        for (String key : new String[] {"courseId", "title", "score", "total", "date"})
            if (!fingerprint(row.opt(key)).equals(str(prior, key))) return;
        if (row.has("memo") || row.has("titleZh")) return;
        staged.remove("grades", id);
        remaining += bytes(row);
        links.remove("grades" + url);
        ids.remove(id);
    }

    private static String courseContext(JSONObject a) {
        String context = str(a, "context_code");
        if (context.isEmpty()) return str(a, "course_id");
        return context.startsWith("course_") ? context.substring(7) : "";
    }

    private void post(JSONObject a) throws JSONException {
        String cid = courseContext(a);
        String posted = time(a, "posted_at", "created_at");
        if (!courseIds.containsKey(cid) || posted.isEmpty() || !a.optBoolean("published", true))
            return;
        String pid = number(a, "id");
        Record rec =
                new Record(
                        "announcements",
                        "cool-news-" + cid + "-" + pid,
                        PORTAL + "/courses/" + cid + "/discussion_topics/" + pid);
        String title = text(a, "title", 350);
        put(rec.row, "title", title.isEmpty() ? "NTU COOL" : title);
        put(rec.row, "courseId", courseIds.get(cid));
        put(rec.row, "posted", posted);
        put(rec.row, "body", plain(a, "message"));
        put(rec.row, "read", rec.row.optBoolean("read") || "read".equals(str(a, "read_state")));
        if (!rec.row.has("saved")) put(rec.row, "saved", false);
        rec.save();
    }

    private void event(JSONObject e) throws JSONException {
        String cid = courseContext(e);
        if (!courseIds.containsKey(cid)
                || (!e.isNull("course_id") && !cid.equals(str(e, "course_id")))) return;
        boolean allDay = e.optBoolean("all_day");
        String start = time(e, "start_at"), end = time(e, "end_at");
        if (!e.isNull("end_at") && end.isEmpty()) return;
        if (!start.isEmpty() && !end.isEmpty() && end.compareTo(start) < 0) return;
        if (allDay) {
            // Canvas supplies the intended calendar date separately from its UTC timestamp.
            // For a multi-day event, keep its span even if converting to Taipei shifts the day.
            String date = str(e, "all_day_date");
            if (date.isEmpty()) date = day(start);
            if (date.length() != 10) return;
            try {
                LocalDate first = LocalDate.parse(date);
                long minutes =
                        start.isEmpty() || end.isEmpty()
                                ? 0
                                : Duration.between(
                                                LocalDateTime.parse(start),
                                                LocalDateTime.parse(end))
                                        .toMinutes();
                LocalDate exclusive = first.plusDays(Math.max(1, (minutes + 1439) / 1440));
                if (first.getYear() < 1900 || exclusive.getYear() > 2200) return;
                start = first + "T00:00";
                end = exclusive + "T00:00";
            } catch (DateTimeException invalid) {
                return;
            }
        } else {
            if (start.isEmpty()) return;
            if (end.isEmpty()) end = start;
        }
        String eid = number(e, "id");
        Record rec = new Record("events", "cool-event-" + cid + "-" + eid, EVENT + eid);
        String title = text(e, "title", 500);
        rec.field("title", title.isEmpty() ? "NTU COOL" : title);
        rec.field("courseId", courseIds.get(cid));
        if (e.has("description") || !rec.row.has("body"))
            rec.field("body", plain(e, "description"));
        if (e.has("location_name") || e.has("location_address") || !rec.row.has("room")) {
            String room = text(e, "location_name", 500);
            rec.field("room", room.isEmpty() ? text(e, "location_address", 500) : room);
        }
        // Treat the interval as one edit. Mixing a local start with a changed online end can
        // make the end earlier than the start or invalidate the student's repeat pattern.
        if (str(rec.row, "weeklyUntil").isEmpty()
                && rec.canRefresh("start", start)
                && rec.canRefresh("end", end)
                && rec.canRefresh("allDay", allDay)) {
            rec.field("start", start);
            rec.field("end", end);
            rec.field("allDay", allDay);
        }
        rec.save();
    }

    static String time(JSONObject o, String... keys) {
        for (String key : keys) {
            String value = str(o, key);
            if (value.length() < 16 || value.length() > 64) continue;
            try {
                LocalDateTime stamp =
                        OffsetDateTime.parse(value).atZoneSameInstant(TAIPEI).toLocalDateTime();
                if (stamp.getYear() >= 1900 && stamp.getYear() <= 2200) return minute(stamp);
            } catch (DateTimeException ignored) {
                // A date outside the supported range must not break the native calendar.
            }
        }
        return "";
    }

    private static String text(JSONObject o, String key, int max) {
        Object value = o.opt(key);
        return value instanceof String ? clean((String) value, max, false) : "";
    }

    private static String clean(String input, int max, boolean multi) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < input.length() && result.length() < max; ) {
            int cp = input.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.getType(cp) == Character.FORMAT
                    || Character.getType(cp) == Character.SURROGATE) continue;
            if (cp == '\n' && multi) result.append('\n');
            else if (Character.isWhitespace(cp) || Character.isISOControl(cp)) result.append(' ');
            else if (result.length() + Character.charCount(cp) <= max) result.appendCodePoint(cp);
        }
        return result.toString().trim();
    }

    // Consume attributes, including '>' within a quoted URL, without retaining their contents.
    private static int afterTag(String html, int start) {
        char quote = 0;
        for (int i = start; i < html.length(); ++i) {
            char c = html.charAt(i);
            if (quote != 0) {
                if (quote == c) quote = 0;
            } else if (c == '"' || c == '\'') quote = c;
            else if (c == '>') return i + 1;
        }
        return html.length();
    }

    // Plain-text previews only. Links, attributes and embedded media are not copied from HTML.
    private static String plain(JSONObject o, String key) {
        if (!(o.opt(key) instanceof String)) return "";
        String source = str(o, key);
        source = source.substring(0, Math.min(source.length(), 80000));
        Matcher tag = MARKUP.matcher(source);
        StringBuilder result = new StringBuilder();
        String hidden = "";
        int position = 0;
        while (tag.find(position)) {
            if (hidden.isEmpty()) result.append(source, position, tag.start());
            position = tag.end();
            if (tag.group(2) != null) {
                position = afterTag(source, position);
                String name = tag.group(2).toLowerCase(Locale.ROOT);
                boolean close = "/".equals(tag.group(1));
                if (hidden.isEmpty()) {
                    if (!close && ("script".equals(name) || "style".equals(name))) hidden = name;
                    if ("br".equals(name) || close && BLOCK.matcher(name).matches())
                        result.append('\n');
                    else if (close && ("td".equals(name) || "th".equals(name))) result.append(' ');
                } else if (close && hidden.equals(name)) hidden = "";
            } else if (tag.group(3) == null) {
                int end = source.indexOf("-->", position);
                position = end < 0 ? source.length() : end + 3;
            } else if (hidden.isEmpty()) result.append(entity(tag.group(3)));
        }
        if (hidden.isEmpty()) result.append(source, position, source.length());
        return clean(
                result.toString().replaceAll("[ \\t]+", " ").replaceAll("\\n{3,}", "\n\n"),
                12000,
                true);
    }

    private static String entity(String name) {
        switch (name) {
            case "amp":
                return "&";
            case "lt":
                return "<";
            case "gt":
                return ">";
            case "quot":
                return "\"";
            case "apos":
                return "'";
            case "nbsp":
                return " ";
            case "ndash":
                return "–";
            case "mdash":
                return "—";
            case "rsquo":
                return "’";
            case "ldquo":
                return "“";
            case "rdquo":
                return "”";
            default:
                if (name.startsWith("#")) {
                    boolean hex = name.startsWith("#x") || name.startsWith("#X");
                    int cp = Integer.parseInt(name.substring(hex ? 2 : 1), hex ? 16 : 10);
                    return Character.isValidCodePoint(cp) ? new String(Character.toChars(cp)) : "";
                }
                return "&" + name + ";";
        }
    }
}
