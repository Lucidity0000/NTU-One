package app.ntucool.companion;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.Set;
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
    private final Set<String> unsupported = new LinkedHashSet<>();
    private boolean partial;
    private int budget = 24_000_000;

    interface Transport {
        Response get(String url) throws IOException;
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
        final boolean invalidQuery;

        Denied() {
            this(0);
        }

        Denied(int status) {
            invalidQuery = status == 400 || status == 422;
        }
    }

    static final class Busy extends IOException {}

    static final class TooLarge extends IOException {}

    CoolApi(Transport transport, LocalDate today) {
        this.transport = transport;
        this.today = today;
    }

    private Response request(String path) throws IOException {
        Response r = transport.get(ROOT + path);
        budget -= r.body.length();
        if (budget < 0) throw new TooLarge();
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

    private void list(String endpoint, int maxPages, Row row) throws IOException, JSONException {
        list(endpoint, "", maxPages, row);
    }

    private void list(String endpoint, String optional, int maxPages, Row row)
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
            if (!r.more) return;
        }
        partial = true;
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
        task.put("submission", own);
        if (!(points >= 0.01) || !GradeStats.released(raw, sub)) return task;

        own.put("score", sub.getDouble("score"));
        for (String key : new String[] {"graded_at", "posted_at"})
            if (!CoolRecords.time(sub, key).isEmpty()) own.put(key, sub.getString(key));
        if (!hideStats && !raw.optBoolean("hide_distribution_graphs")) {
            JSONObject stats = GradeStats.statistics(raw.optJSONObject("score_statistics"));
            if (stats != null) task.put("score_statistics", stats);
        }
        return task;
    }

    JSONObject read() throws IOException, JSONException {
        return read("");
    }

    JSONObject read(String expectedOwner) throws IOException, JSONException {
        unsupported.clear();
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
        list(
                "courses?enrollment_type=student&enrollment_state=active&state%5B%5D=available"
                        + "&include%5B%5D=teachers",
                "&include%5B%5D=total_scores",
                3,
                raw -> {
                    if (raw.optBoolean("access_restricted_by_date")
                            || Board.str(raw, "name").trim().isEmpty()) return;
                    if (ids.size() >= 40) {
                        partial = true;
                        return;
                    }
                    String cid = id(raw);
                    if (!ids.add(cid)) return;
                    JSONObject course = fields(raw, "id", "name", "course_code");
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
                });
        StringBuilder contexts = new StringBuilder();
        for (String cid : ids) {
            contexts.append("&context_codes%5B%5D=course_").append(cid);
            try {
                list(
                        "courses/" + cid + "/assignments?include%5B%5D=submission",
                        "&include%5B%5D=score_statistics",
                        5,
                        raw -> {
                            if (!raw.optBoolean("published", true)
                                    || Board.str(raw, "name").isEmpty()) return;
                            if (raw.has("course_id") && !cid.equals(Board.str(raw, "course_id"))) {
                                partial = true;
                                return;
                            }
                            if (tasks.length() >= 5000) throw new TooLarge();
                            tasks.put(assignment(raw, cid, account, hiddenStats.contains(cid)));
                        });
            } catch (Denied | JSONException inaccessible) {
                partial = true;
            }
        }
        if (!ids.isEmpty()) {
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
            try {
                list(
                        "calendar_events?type=event&start_date="
                                + today.minusDays(30)
                                + "&end_date="
                                + today.plusDays(120)
                                + contexts,
                        5,
                        raw -> {
                            String code = Board.str(raw, "effective_context_code");
                            if (!code.startsWith("course_")) code = Board.str(raw, "context_code");
                            if (!code.startsWith("course_") || !ids.contains(code.substring(7)))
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
