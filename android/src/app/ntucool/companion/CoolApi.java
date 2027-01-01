package app.ntucool.companion;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * A bounded read of the current student's Canvas data. Never follows a URL supplied by a response.
 */
final class CoolApi {
    static final String ROOT = CampusUrls.COOL + "api/v1/";
    static final int LIMIT = 8_000_000;
    private static final Pattern MORE = Pattern.compile("(?i)\\brel\\s*=\\s*\"?next\\b");
    private final Transport transport;
    private final LocalDate today;
    private final Set<String> unsupported = ConcurrentHashMap.newKeySet();
    private volatile boolean partial;
    private final AtomicInteger budget = new AtomicInteger(24_000_000);

    interface Transport {
        Response get(String url) throws IOException;

        default JSONArray renderedGrades(String cid, List<String> known, String accountId)
                throws IOException {
            return new JSONArray();
        }

        default JSONArray gradePage(String cid, List<String> known, String accountId)
                throws IOException {
            return new JSONArray();
        }
    }

    static final class Response {
        final String body;
        final boolean more;

        Response(String body, String link) {
            this(body, link != null && MORE.matcher(link).find());
        }

        private Response(String body, boolean more) {
            this.body = body;
            this.more = more;
        }
    }

    static final class SignIn extends IOException {}

    static final class AccountChanged extends IOException {}

    static final class Denied extends IOException {
        final boolean invalidQuery, missing;

        Denied() {
            this(0);
        }

        Denied(int status) {
            invalidQuery = status == 400 || status == 422;
            missing = status == 404;
        }
    }

    static final class Busy extends IOException {}

    static final class TooLarge extends IOException {}

    CoolApi(Transport transport, LocalDate today) {
        this.transport = transport;
        this.today = today;
    }

    private Response request(String path) throws IOException {
        if (Thread.currentThread().isInterrupted()) throw new IOException();
        Response r = transport.get(ROOT + path);
        if (budget.addAndGet(-r.body.length()) < 0) throw new TooLarge();
        // Canvas can guard cookie-authenticated JSON with an anti-script prefix.
        String json = r.body.trim();
        if (json.startsWith("while(1);")) json = json.substring(9).trim();
        if (json.startsWith("<")) throw new SignIn();
        if (!json.startsWith("[") && !json.startsWith("{")) throw new IOException();
        return new Response(json, r.more);
    }

    private interface Row {
        void accept(JSONObject row) throws JSONException, IOException;
    }

    private boolean list(String endpoint, int maxPages, Row row) throws IOException, JSONException {
        return list(endpoint, "", maxPages, row);
    }

    private boolean list(String endpoint, String optional, int maxPages, Row row)
            throws IOException, JSONException {
        for (int page = 1; page <= maxPages; page++) {
            String suffix = "&per_page=100&page=" + page;
            String extra = unsupported.contains(optional) ? "" : optional;
            Response r;
            try {
                r = request(endpoint + extra + suffix);
            } catch (Denied error) {
                // Older installations can reject an unknown include. Retry just that page once
                // with the base query. Authentication and permission denials are never retried.
                if (!error.invalidQuery || extra.isEmpty()) throw error;
                r = request(endpoint + suffix);
                unsupported.add(extra);
            }
            JSONArray raw = new JSONArray(r.body);
            if (raw.length() > 500) throw new TooLarge();
            for (int i = 0; i < raw.length(); i++) row.accept(raw.getJSONObject(i));
            if (!r.more) return true;
        }
        partial = true;
        return false;
    }

    static boolean validId(String id) {
        return id != null && id.matches("[1-9][0-9]{0,15}");
    }

    private static String id(JSONObject o) throws JSONException {
        String id = Board.str(o, "id");
        if (!validId(id)) throw new JSONException("Invalid ID");
        return id;
    }

    // Copy only display metadata. Exclude submission contents, attachments and private profile
    // fields.
    private static JSONObject fields(JSONObject from, String... keys) throws JSONException {
        JSONObject to = new JSONObject();
        for (String key : keys) {
            Object x = from.opt(key);
            if (x == JSONObject.NULL
                    || x instanceof Number
                    || x instanceof Boolean
                    || x instanceof String) to.put(key, x);
        }
        return to;
    }

    private static JSONObject assignment(
            JSONObject raw, String cid, String account, boolean hideStats) throws JSONException {
        JSONObject task = fields(raw, "id", "name", "due_at", "description");
        if (validId(Board.str(raw, "assignment_group_id")))
            task.put("assignment_group_id", Board.str(raw, "assignment_group_id"));
        if ("not_graded".equals(Board.str(raw, "grading_type")))
            task.put("grading_type", "not_graded");
        task.put("course_id", cid);
        double points = GradeStats.number(raw, "points_possible");
        if (Double.isFinite(points)) task.put("points_possible", points);
        if (raw.optBoolean("omit_from_final_grade")) task.put("omit_from_final_grade", true);
        JSONObject sub = raw.optJSONObject("submission");
        if (sub == null
                || sub.has("user_id") && !account.equals(Board.str(sub, "user_id"))
                || sub.has("assignment_id")
                        && !Board.str(raw, "id").equals(Board.str(sub, "assignment_id")))
            return task;
        JSONObject own = fields(sub, "missing", "submitted_at", "excused", "workflow_state");
        if (sub.optBoolean("dropped")) task.put("omit_from_final_grade", true);
        task.put("submission", own);
        if (!GradeStats.released(raw, sub)) {
            if (sub.optBoolean("hidden")
                    || sub.optBoolean("muted")
                    || raw.optBoolean("muted")
                    || sub.has("posted_at")
                            && !sub.isNull("score")
                            && CoolRecords.time(sub, "posted_at").isEmpty())
                own.put("hidden", true);
            return task;
        }

        own.put("score", sub.getDouble("score"));
        for (String key : new String[] {"graded_at", "posted_at"})
            if (!CoolRecords.time(sub, key).isEmpty()) own.put(key, sub.getString(key));
        if (!hideStats && !raw.optBoolean("hide_distribution_graphs")) {
            JSONObject stats = GradeStats.statistics(raw.optJSONObject("score_statistics"));
            if (stats != null) task.put("score_statistics", stats);
        }
        return task;
    }

    /**
     * Per-course staging. Only the selected student's submissions can fill gaps. Do not retain
     * other students, submission bodies, attachments, URLs or comments.
     */
    private final class CourseRead {
        final String cid, account, root;
        final boolean hideStats, targeted;
        final Map<String, JSONObject> unlinked = new LinkedHashMap<>();

        final Map<String, JSONObject> assignments = new LinkedHashMap<>();
        final JSONArray groups = new JSONArray();
        final Set<String> blocked = new LinkedHashSet<>();
        boolean groupsLoaded;

        CourseRead(String cid, String account, boolean hideStats, boolean targeted) {
            this.targeted = targeted;
            this.cid = cid;
            this.account = account;
            this.hideStats = hideStats;
            root = "courses/" + cid + "/";
        }

        void collect(JSONObject raw, String group) throws JSONException, IOException {
            collect(raw, group, false);
        }

        void collect(JSONObject raw, String group, boolean visible)
                throws JSONException, IOException {
            if (raw == null) return;
            if (raw.has("course_id") && !cid.equals(Board.str(raw, "course_id"))) {
                partial = true;
                return;
            }
            String aid = Board.str(raw, "id");
            if (!validId(aid)) {
                partial = true;
                return;
            }
            if (!raw.optBoolean("published", true) || raw.optBoolean("hidden")) {
                blocked.add(aid);
                assignments.remove(aid);
                return;
            }
            if (blocked.contains(aid) || Board.str(raw, "name").trim().isEmpty()) return;
            JSONObject existing = assignments.get(aid);
            if (existing == null) {
                if (assignments.size() >= 500) {
                    partial = true;
                    return;
                }
                existing =
                        fields(
                                raw,
                                "id",
                                "name",
                                "due_at",
                                "description",
                                "points_possible",
                                "grading_type",
                                "assignment_group_id",
                                "omit_from_final_grade",
                                "post_manually",
                                "muted",
                                "hide_distribution_graphs");
                assignments.put(aid, existing);
            } else {
                for (String field :
                        new String[] {
                            "points_possible", "assignment_group_id", "grading_type", "due_at"
                        })
                    if (existing.isNull(field) && !raw.isNull(field))
                        existing.put(field, raw.opt(field));
                for (String field :
                        new String[] {
                            "muted",
                            "post_manually",
                            "hide_distribution_graphs",
                            "omit_from_final_grade"
                        }) if (raw.optBoolean(field)) existing.put(field, true);
            }
            if (validId(group) && existing.isNull("assignment_group_id"))
                existing.put("assignment_group_id", group);
            if (existing.isNull("score_statistics")) {
                JSONObject stats = GradeStats.statistics(raw.optJSONObject("score_statistics"));
                if (stats != null) existing.put("score_statistics", stats);
            }
            decimal(existing, "points_possible");
            submission(existing, raw.optJSONObject("submission"), visible);
            JSONObject pending = unlinked.remove(aid);
            if (pending != null) submission(existing, pending, false);
        }

        // Only Canvas numeric fields here, never grade labels, percents, or stored planner input.
        void decimal(JSONObject object, String key) throws JSONException {
            Object raw = object.opt(key);
            if (!(raw instanceof String)
                    || !((String) raw).matches("[0-9]{1,7}(?:[.][0-9]{1,10})?")) return;
            double n = Double.parseDouble((String) raw);
            if (n <= 1_000_000) object.put(key, n);
        }

        boolean releasedScore() {
            for (JSONObject item : assignments.values())
                if (GradeStats.released(item, item.optJSONObject("submission"))
                        && GradeStats.number(item, "points_possible") >= 0.01) return true;
            return false;
        }

        void own(JSONObject sub) throws IOException, JSONException {
            if (!account.equals(Board.str(sub, "user_id"))
                    || sub.has("course_id") && !cid.equals(Board.str(sub, "course_id"))) return;
            String aid = Board.str(sub, "assignment_id");
            if (!validId(aid) || blocked.contains(aid)) return;
            JSONObject item = sub.optJSONObject("assignment");
            if (item != null) {
                if (!aid.equals(Board.str(item, "id"))
                        || item.has("course_id") && !cid.equals(Board.str(item, "course_id")))
                    return;
                collect(item, "");
                if (blocked.contains(aid)) return;
            }

            // Retain no submission bodies or other users' records, even while resolving metadata.
            JSONObject mine =
                    fields(
                            sub,
                            "user_id",
                            "assignment_id",
                            "score",
                            "workflow_state",
                            "missing",
                            "excused",
                            "dropped",
                            "submitted_at",
                            "posted_at",
                            "graded_at",
                            "hidden",
                            "muted");
            if (!CoolRecords.time(mine, "posted_at").isEmpty()) decimal(mine, "score");
            JSONObject existing = assignments.get(aid);
            if (existing != null) submission(existing, mine, false);
            else if (unlinked.size() < 500) {
                JSONObject earlier = unlinked.get(aid);
                if (earlier == null
                        || !privateMark(earlier) && (privateMark(mine) || earlier.isNull("score")))
                    unlinked.put(aid, mine);
            } else partial = true;
        }

        // A course-level request can fill gaps without the all-course byte budget.
        // Use IDs from this learner's responses only. Never follow an assignment URL.
        void resolve() throws IOException {
            int left = 12;
            for (String aid : new ArrayList<>(unlinked.keySet())) {
                if (left-- <= 0 || Thread.currentThread().isInterrupted()) break;
                if (blocked.contains(aid)) continue;
                try {
                    JSONObject item = new JSONObject(request(root + "assignments/" + aid).body);
                    if (aid.equals(Board.str(item, "id"))
                            && cid.equals(Board.str(item, "course_id"))) collect(item, "");
                } catch (SignIn | Busy | AccountChanged | TooLarge e) {
                    throw e;
                } catch (Denied e) {
                    if (e.missing) continue;
                    partial = true;
                    return;
                } catch (IOException | JSONException e) {
                    partial = true;
                    break;
                }
            }
            if (!unlinked.isEmpty()) partial = true;
            if (releasedScore()) return;
            // A detail response can withdraw an assignment from the course.
            for (JSONObject item : new ArrayList<>(assignments.values())) {
                String aid = Board.str(item, "id");
                JSONObject previous = item.optJSONObject("submission");
                if (item.optBoolean("muted")
                        || "not_graded".equals(Board.str(item, "grading_type"))
                        || previous != null
                                && (Double.isFinite(GradeStats.number(previous, "score"))
                                        || privateMark(previous))) continue;
                if (left-- <= 0 || Thread.currentThread().isInterrupted()) {
                    partial = true;
                    break;
                }
                try {
                    JSONObject sub =
                            new JSONObject(
                                    request(root + "assignments/" + aid + "/submissions/self")
                                            .body);
                    if (aid.equals(Board.str(sub, "assignment_id"))) own(sub);
                } catch (SignIn | Busy | AccountChanged | TooLarge e) {
                    throw e;
                } catch (Denied e) {
                    if (e.missing) continue;
                    partial = true;
                    return;
                } catch (IOException | JSONException e) {
                    partial = true;
                    break;
                }
            }
        }

        private boolean privateMark(JSONObject result) {
            return result.optBoolean("hidden")
                    || result.optBoolean("muted")
                    || result.optBoolean("excused")
                    || result.has("posted_at")
                            && !result.isNull("score")
                            && CoolRecords.time(result, "posted_at").isEmpty();
        }

        void submission(JSONObject item, JSONObject sub, boolean visible) throws JSONException {
            if (sub == null
                    || sub.has("user_id") && !account.equals(Board.str(sub, "user_id"))
                    || sub.has("assignment_id")
                            && !Board.str(item, "id").equals(Board.str(sub, "assignment_id")))
                return;
            JSONObject previous = item.optJSONObject("submission");
            if (previous != null) {
                // Explicit withdrawal always takes precedence over a stale table or a
                // placeholder. An empty submission from a different list is not evidence
                // that a released score disappeared during this same read.
                if (privateMark(previous)) return;
                if (!privateMark(sub)) {
                    if (GradeStats.released(item, previous)) return;
                    if (previous.has("posted_at")
                            && CoolRecords.time(previous, "posted_at").isEmpty()) {
                        boolean proof = visible || !CoolRecords.time(sub, "posted_at").isEmpty();
                        if (!previous.isNull("score")
                                || !previous.isNull("posted_at")
                                || !proof
                                || !account.equals(Board.str(sub, "user_id"))
                                || !Board.str(item, "id").equals(Board.str(sub, "assignment_id"))
                                || !Double.isFinite(GradeStats.number(sub, "score"))) return;
                    }
                }
            }
            item.put(
                    "submission",
                    fields(
                            sub,
                            "score",
                            "workflow_state",
                            "missing",
                            "excused",
                            "dropped",
                            "submitted_at",
                            "posted_at",
                            "graded_at",
                            "hidden",
                            "muted"));
        }

        void fetch() throws IOException {
            boolean incomplete;
            try {
                incomplete =
                        !list(
                                        root + "assignments?include%5B%5D=submission",
                                        "&include%5B%5D=score_statistics",
                                        5,
                                        raw -> collect(raw, ""))
                                || assignments.isEmpty();
            } catch (SignIn | Busy | AccountChanged | TooLarge fatal) {
                throw fatal;
            } catch (IOException | JSONException unavailable) {
                incomplete = true;
                partial = true;
            }
            try {
                list(
                        root + "assignment_groups?include%5B%5D=assignments",
                        2,
                        raw -> {
                            if (raw.has("course_id") && !cid.equals(Board.str(raw, "course_id")))
                                return;
                            String group = Board.str(raw, "id");
                            if (!validId(group)) {
                                partial = true;
                                return;
                            }
                            if (groups.length() < 100) {
                                JSONObject info = fields(raw, "id", "name", "group_weight");
                                JSONObject rules = raw.optJSONObject("rules");
                                if (rules != null
                                        && (rules.optInt("drop_lowest") > 0
                                                || rules.optInt("drop_highest") > 0))
                                    info.put("has_drop_rules", true);
                                groups.put(info);
                            }
                            JSONArray items = raw.optJSONArray("assignments");
                            for (int i = 0; items != null && i < Math.min(items.length(), 500); i++)
                                collect(items.optJSONObject(i), group);
                        });
                groupsLoaded = true;
            } catch (SignIn | Busy | AccountChanged | TooLarge fatal) {
                throw fatal;
            } catch (IOException | JSONException unavailable) {
                // Course permissions can omit category details without affecting scores.
                if (!(unavailable instanceof Denied)) partial = true;
            }
            boolean canCheck = true;
            try {
                boolean alternate = false;
                try {
                    incomplete |=
                            !list(
                                    root
                                            + "students/submissions?student_ids%5B%5D=self&include%5B%5D=assignment",
                                    5,
                                    this::own);
                    alternate = targeted && !releasedScore();
                } catch (Denied bad) {
                    if (!bad.invalidQuery || !targeted) throw bad;
                    alternate = true;
                }
                // Canvas defaults to the current student if student_ids is omitted. Some
                // installations reject or ignore the "self" alias on the list endpoint.
                if (alternate)
                    incomplete |=
                            !list(
                                    root + "students/submissions?include%5B%5D=assignment",
                                    5,
                                    this::own);
            } catch (SignIn | Busy | AccountChanged | TooLarge fatal) {
                throw fatal;
            } catch (IOException | JSONException unavailable) {
                incomplete = true;
                canCheck = !(unavailable instanceof Denied);
                if (canCheck) partial = true;
            }
            boolean hasScores = releasedScore();
            if ((targeted || !hasScores || incomplete || !unlinked.isEmpty())
                    && !Thread.currentThread().isInterrupted()) page(false);
            if (targeted && canCheck) resolve();
            if (targeted && !releasedScore() && !Thread.currentThread().isInterrupted()) page(true);
        }

        private void page(boolean rendered) throws IOException {
            try {
                JSONArray extra =
                        rendered
                                ? transport.renderedGrades(
                                        cid, new ArrayList<>(assignments.keySet()), account)
                                : transport.gradePage(
                                        cid, new ArrayList<>(assignments.keySet()), account);
                for (int i = 0; extra != null && i < Math.min(extra.length(), 500); i++) {
                    JSONObject pageRow = extra.optJSONObject(i);
                    if (pageRow == null || !cid.equals(Board.str(pageRow, "course_id"))) continue;
                    JSONObject existing = assignments.get(Board.str(pageRow, "id"));
                    if (existing != null
                            && GradeStats.number(existing, "points_possible") >= 0.01
                            && GradeStats.released(existing, existing.optJSONObject("submission")))
                        continue;
                    JSONObject shown = pageRow.optJSONObject("submission");
                    if (shown != null
                            && (!account.equals(Board.str(shown, "user_id"))
                                    || !Board.str(pageRow, "id")
                                            .equals(Board.str(shown, "assignment_id")))) continue;
                    collect(pageRow, "", shown != null && GradeStats.released(pageRow, shown));
                    JSONObject row = assignments.get(Board.str(pageRow, "id"));
                    // A learner-visible grade is affirmative evidence of release on
                    // older Canvas versions that omit posted_at for manual grading.
                    if (row != null && shown != null && GradeStats.released(pageRow, shown))
                        row.remove("post_manually");
                }
            } catch (SignIn | Busy | AccountChanged | TooLarge fatal) {
                throw fatal;
            } catch (IOException | JSONException unavailable) {
                partial = true;
            }
        }
    }

    private void courseData(
            JSONArray courses,
            JSONArray tasks,
            String account,
            Set<String> hiddenStats,
            boolean targeted)
            throws IOException, JSONException {
        if (courses.length() == 0) return;
        ExecutorService pool = Executors.newFixedThreadPool(Math.min(courses.length(), 3));
        ExecutorCompletionService<Void> done = new ExecutorCompletionService<>(pool);
        List<CourseRead> results = new ArrayList<>();
        try {
            for (int i = 0; i < courses.length(); i++) {
                String cid = id(courses.getJSONObject(i));
                CourseRead course =
                        new CourseRead(cid, account, hiddenStats.contains(cid), targeted);
                results.add(course);
                done.submit(
                        () -> {
                            course.fetch();
                            return null;
                        });
            }
            for (int i = 0; i < results.size(); i++) done.take().get();
            for (int i = 0; i < results.size(); i++) {
                CourseRead course = results.get(i);
                if (course.groupsLoaded)
                    courses.getJSONObject(i).put("assignment_groups", course.groups);
                for (JSONObject raw : course.assignments.values()) {
                    if (tasks.length() >= 5000) throw new TooLarge();
                    tasks.put(assignment(raw, course.cid, account, course.hideStats));
                }
            }
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
            throw new IOException(cancelled);
        } catch (ExecutionException failed) {
            Throwable cause = failed.getCause();
            if (cause instanceof IOException) throw (IOException) cause;
            if (cause instanceof RuntimeException) throw (RuntimeException) cause;
            if (cause instanceof Error) throw (Error) cause;
            throw new IOException(cause);
        } finally {
            pool.shutdownNow();
        }
    }

    JSONObject read() throws IOException, JSONException {
        return read("");
    }

    JSONObject read(String expectedOwner) throws IOException, JSONException {
        return readScope(expectedOwner, "");
    }

    JSONObject readCourse(String expectedOwner, String cid) throws IOException, JSONException {
        if (!validId(cid) || !validId(expectedOwner)) throw new AccountChanged();
        return readScope(expectedOwner, cid);
    }

    // Dates fetches metadata for one authorized course only, without a grade or file sync.
    JSONObject readSchedule(String expectedOwner, String cid) throws IOException, JSONException {
        if (!validId(cid) || !validId(expectedOwner)) throw new AccountChanged();
        budget.set(4_000_000);
        JSONObject profile = new JSONObject(request("users/self/profile").body);
        if (!expectedOwner.equals(id(profile))) throw new AccountChanged();
        Response response;
        try {
            response =
                    request("courses/" + cid + "?include%5B%5D=term&include%5B%5D=syllabus_body");
        } catch (Denied denied) {
            if (!denied.invalidQuery) throw denied;
            response = request("courses/" + cid);
        }
        JSONObject course = new JSONObject(response.body);
        if (!cid.equals(id(course)) || course.optBoolean("access_restricted_by_date"))
            throw new Denied();
        return CourseTimetable.cool(course).json();
    }

    private JSONObject readScope(String expectedOwner, String selected)
            throws IOException, JSONException {
        unsupported.clear();
        budget.set(24_000_000);
        partial = false;
        // Compare locally before any course request. Never put the owner's ID in the request.
        if (!"".equals(expectedOwner) && !validId(expectedOwner)) throw new AccountChanged();
        JSONObject profile = new JSONObject(request("users/self/profile").body);
        String account = id(profile);
        if (!expectedOwner.isEmpty() && !account.equals(expectedOwner)) throw new AccountChanged();
        String name = Board.str(profile, "short_name").trim();
        if (name.isEmpty()) name = Board.str(profile, "name").trim();
        name = name.replaceAll("[\\p{Cc}\\p{Cf}]+", " ").trim();
        JSONArray courses = new JSONArray(),
                tasks = new JSONArray(),
                posts = new JSONArray(),
                events = new JSONArray();
        Set<String> ids = new LinkedHashSet<>(), hiddenStats = new LinkedHashSet<>();
        Row addCourse =
                raw -> {
                    if (raw.optBoolean("access_restricted_by_date")
                            || Board.str(raw, "name").trim().isEmpty()) return;
                    if (ids.size() >= 40) {
                        partial = true;
                        return;
                    }
                    String cid = id(raw);
                    if (!ids.add(cid)) return;
                    JSONObject course =
                            fields(
                                    raw,
                                    "id",
                                    "name",
                                    "course_code",
                                    "apply_assignment_group_weights");
                    if (raw.optBoolean("hide_distribution_graphs")) hiddenStats.add(cid);
                    double current = GradeStats.canvasCurrent(raw, account);
                    if (Double.isFinite(current)) course.put("current_score", current);
                    JSONArray source = raw.optJSONArray("teachers"), teachers = new JSONArray();
                    if (source != null)
                        for (int i = 0; i < Math.min(12, source.length()); i++)
                            teachers.put(
                                    fields(
                                            source.getJSONObject(i),
                                            "display_name",
                                            "name",
                                            "short_name"));
                    courses.put(course.put("teachers", teachers));
                };
        String include = "&include%5B%5D=total_scores";
        if (!selected.isEmpty()) {
            String path = "courses/" + selected;
            Response response;
            try {
                response = request(path + "?include%5B%5D=teachers" + include);
            } catch (Denied e) {
                if (!e.invalidQuery) throw e;
                response = request(path);
            }
            JSONObject meta = new JSONObject(response.body);
            if (!selected.equals(id(meta))) throw new Denied();
            addCourse.accept(meta);
            if (courses.length() != 1) throw new Denied();
        } else {
            list(
                    "courses?enrollment_type=student&enrollment_state=active&state%5B%5D=available"
                            + "&state%5B%5D=completed&include%5B%5D=teachers",
                    include, 3, addCourse);
            // Enrollment dates can conclude before all grades are released. Include any
            // remaining available or completed student courses, prioritizing recent IDs.
            if (ids.size() < 40) {
                List<JSONObject> previous = new ArrayList<>();
                try {
                    list(
                            "courses?enrollment_type=student&enrollment_state=completed&state%5B%5D=available"
                                + "&state%5B%5D=completed&include%5B%5D=teachers",
                            include,
                            3,
                            raw -> {
                                if (!ids.contains(id(raw))) previous.add(raw);
                            });
                    previous.sort(
                            (left, right) ->
                                    Long.compare(
                                            Long.parseLong(Board.str(right, "id")),
                                            Long.parseLong(Board.str(left, "id"))));
                    for (JSONObject old : previous) addCourse.accept(old);
                } catch (SignIn | Busy | AccountChanged | TooLarge fatal) {
                    throw fatal;
                } catch (IOException | JSONException unavailable) {
                    partial = true;
                }
            }
        }
        StringBuilder contexts = new StringBuilder();
        for (String cid : ids) contexts.append("&context_codes%5B%5D=course_").append(cid);
        courseData(courses, tasks, account, hiddenStats, !selected.isEmpty());
        if (selected.isEmpty() && !ids.isEmpty()) {
            try {
                list(
                        "announcements?active_only=true&start_date="
                                + today.minusDays(120)
                                + "&end_date="
                                + today.plusDays(1)
                                + contexts,
                        5,
                        raw -> {
                            if (!raw.optBoolean("published", true)) return;
                            String code = Board.str(raw, "context_code");
                            String cid =
                                    code.startsWith("course_")
                                            ? code.substring(7)
                                            : Board.str(raw, "course_id");
                            if (!ids.contains(cid)) return;
                            if (posts.length() >= 2000) throw new TooLarge();
                            posts.put(
                                    fields(
                                                    raw,
                                                    "id",
                                                    "title",
                                                    "message",
                                                    "posted_at",
                                                    "created_at",
                                                    "read_state")
                                            .put("course_id", cid)
                                            .put("context_code", "course_" + cid));
                        });
            } catch (Denied | JSONException inaccessible) {
                partial = true;
            }
            // Canvas accepts at most ten course contexts per calendar call.
            List<String> courseIds = new ArrayList<>(ids);
            for (int start = 0; start < courseIds.size(); start += 10) {
                List<String> slice =
                        courseIds.subList(start, Math.min(start + 10, courseIds.size()));
                StringBuilder query = new StringBuilder();
                for (String cid : slice) query.append("&context_codes%5B%5D=course_").append(cid);
                try {
                    list(
                            "calendar_events?type=event&start_date="
                                    + today.minusDays(155)
                                    + "&end_date="
                                    + today.plusDays(180)
                                    + query,
                            5,
                            raw -> {
                                String code = Board.str(raw, "effective_context_code");
                                if (!code.startsWith("course_"))
                                    code = Board.str(raw, "context_code");
                                String parent = Board.str(raw, "course_id");
                                if (code.isEmpty() && validId(parent)) code = "course_" + parent;
                                if (!code.startsWith("course_")
                                        || !slice.contains(code.substring(7))
                                        || !parent.isEmpty() && !code.equals("course_" + parent)
                                        || raw.optBoolean("hidden")
                                        || "deleted".equals(Board.str(raw, "workflow_state")))
                                    return;
                                if (events.length() >= 2000) throw new TooLarge();
                                events.put(
                                        fields(
                                                        raw,
                                                        "id",
                                                        "title",
                                                        "description",
                                                        "start_at",
                                                        "end_at",
                                                        "all_day",
                                                        "all_day_date",
                                                        "location_name",
                                                        "location_address")
                                                .put("course_id", code.substring(7))
                                                .put("context_code", code));
                            });
                } catch (Denied | JSONException inaccessible) {
                    partial = true;
                }
            }
        }
        return new JSONObject()
                .put("account", account)
                .put("name", name.substring(0, Math.min(name.length(), 90)))
                .put("courses", courses)
                .put("assignments", tasks)
                .put("announcements", posts)
                .put("events", events)
                .put("partial", partial);
    }
}
