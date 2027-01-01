package app.ntucool.companion;

import static app.ntucool.companion.Board.*;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.Collections;

public class CoolRecordsTest {
    private static void check(boolean result) {
        if (!result) throw new AssertionError();
    }

    private static void equal(Object expected, Object actual) {
        if (!expected.equals(actual)) throw new AssertionError(expected + " != " + actual);
    }

    private static JSONArray rows(JSONObject... values) {
        JSONArray result = new JSONArray();
        for (JSONObject row : values) result.put(row);
        return result;
    }

    private static JSONObject response(JSONArray courses, JSONArray tasks, JSONArray announcements)
            throws JSONException {
        return new JSONObject()
                .put("courses", courses)
                .put("assignments", tasks)
                .put("announcements", announcements);
    }

    private static void rejects(Board board, JSONObject response) {
        String before = board.json(false);
        try {
            CoolRecords.merge(board, response);
            throw new AssertionError("Accepted an invalid response");
        } catch (JSONException expected) {
            equal(before, board.json(false));
        }
    }

    private static void rejectsCourse(Board board, JSONObject response, String cid) {
        String before = board.json(false);
        try {
            CoolRecords.mergeCourse(board, response, cid);
            throw new AssertionError("Accepted a response outside the requested course");
        } catch (JSONException expected) {
            equal(before, board.json(false));
        }
    }

    private static void selectedGrades() throws Exception {
        JSONObject nlp =
                new JSONObject(
                        "{id:81,name:'Natural Language Processing',course_code:'CSIE 52',"
                                + "teachers:[{name:'Teaching team'}],current_score:80,"
                                + "apply_assignment_group_weights:true,"
                                + "assignment_groups:[{id:88,name:'Labs',group_weight:60}]}");
        JSONObject db =
                new JSONObject("{id:82,name:'Databases',course_code:'DB',current_score:95}");
        JSONObject lab =
                new JSONObject(
                        "{course_id:81,id:17,name:'Lab',points_possible:50,assignment_group_id:88,"
                                + "submission:{score:40},score_statistics:{mean:31}}");
        JSONObject extra =
                new JSONObject(
                        "{course_id:81,id:18,name:'Bonus',points_possible:0,submission:{score:3}}");
        JSONObject dbTask = copy(lab).put("course_id", 82).put("name", "SQL");
        Board b = new Board();
        CoolRecords.merge(b, response(rows(db, nlp), rows(dbTask, lab, extra), rows()));
        String id = "cool-course-81";
        check(b.moveCourse(id, 0));
        b.find("courses", id).put("url", "").put("title", "NLP").put("notes", "Keep me");
        b.find("tasks", "cool-task-81-17").put("memo", "Review");
        String link = PORTAL + "/courses/81/assignments/17";
        GradePlan.replace(
                b.find("courses", id), GradePlan.SETTINGS, link, new JSONObject("{weight:25}"));
        // Locally edited URLs in an unrelated course must not capture this refresh.
        b.find("tasks", "cool-task-82-17").put("url", link);
        b.find("grades", "cool-grade-82-17").put("url", link);
        b = Board.read(b.json(false), false);
        JSONObject other = b.find("courses", "cool-course-82");
        JSONObject otherGrade = b.find("grades", "cool-grade-82-17");
        JSONObject otherTask = b.find("tasks", "cool-task-82-17");
        String untouched = rows(other, otherTask, otherGrade).toString();
        JSONObject compact =
                new JSONObject(
                        "{id:81,name:'Natural Language"
                            + " Processing',assignment_groups:[{id:88,name:'Labs'}]}");
        JSONObject posted = new JSONObject("{course_id:81,id:17,name:'Lab',submission:{score:43}}");
        JSONObject zero =
                new JSONObject(
                        "{course_id:81,id:19,name:'Exam',points_possible:100,submission:{score:0}}");
        JSONObject sparse = new JSONObject("{course_id:81,id:18,name:'Bonus'}");
        JSONObject refresh =
                response(rows(compact), rows(posted, zero, sparse), rows())
                        .put("events", rows())
                        .put("partial", true);
        CoolRecords.mergeCourse(b, refresh, "81");
        JSONObject c = b.find("courses", id);
        equal(c, b.courseCards().get(0));
        equal("NLP", str(c, "title"));
        equal("CSIE 52", str(c, "code"));
        equal("Teaching team", str(c, "teacher"));
        equal("Keep me", str(c, "notes"));
        equal("Review", str(b.find("tasks", "cool-task-81-17"), "memo"));
        equal(25, GradePlan.find(c, GradePlan.SETTINGS, link).getInt("weight"));
        equal(60, GradePlan.find(c, "coolGroups", "cool-88").getInt("weight"));
        JSONObject updated = b.find("grades", "cool-grade-81-17");
        equal("cool-88", str(updated, "gradeGroup"));
        equal(43, updated.getInt("score"));
        equal(50, updated.getInt("total"));
        equal(0, b.find("grades", "cool-grade-81-19").getInt("score"));
        equal(3, b.find("tasks", "cool-task-81-18").getInt("releasedPoints"));
        check(!c.has("currentScore") && !updated.has("scoreStatistics"));
        updated.put("score", 48);
        posted.put("submission", new JSONObject("{score:44}"));
        CoolRecords.mergeCourse(b, refresh, "81");
        equal(48, b.find("grades", "cool-grade-81-17").getInt("score"));
        equal(3, b.rows("grades", id).size());
        zero.put("submission", new JSONObject("{hidden:true}"));
        sparse.put("submission", new JSONObject("{score:3,posted_at:null}"));
        CoolRecords.mergeCourse(b, refresh, "81");
        check(b.find("grades", "cool-grade-81-19") == null);
        check(!b.find("tasks", "cool-task-81-18").has("releasedPoints"));
        equal(
                untouched,
                rows(
                                b.find("courses", "cool-course-82"),
                                b.find("tasks", "cool-task-82-17"),
                                b.find("grades", "cool-grade-82-17"))
                        .toString());
        Board.read(b.json(false), false);

        rejectsCourse(b, refresh, "82");
        rejectsCourse(b, refresh, "81/grades");
        rejectsCourse(new Board(), refresh, "81");
        rejectsCourse(b, response(rows(), rows(), rows()), "81");
        rejectsCourse(b, response(rows(nlp, db), rows(), rows()), "81");
        rejectsCourse(b, response(rows(nlp), rows(posted, dbTask), rows()), "81");
        rejectsCourse(
                b, response(rows(nlp), rows(posted, copy(posted).put("id", "bad")), rows()), "81");
        rejectsCourse(b, copy(refresh).put("events", rows(posted)), "81");
        rejectsCourse(b, copy(refresh).put("announcements", rows(posted)), "81");
        rejectsCourse(
                b,
                response(rows(copy(nlp).put("access_restricted_by_date", true)), rows(), rows()),
                "81");
        b.add("courses", copy(c).put("id", "duplicate"));
        rejectsCourse(b, refresh, "81");
    }

    private static void calendar(JSONObject course) throws Exception {
        JSONObject lab =
                new JSONObject()
                        .put("id", 123)
                        .put("course_id", "12")
                        .put("title", "Night lab")
                        .put("description", "<div>Bring <b>gloves</b></div>")
                        .put("start_at", "2027-01-05T15:15:00Z")
                        .put("end_at", "2027-01-05T17:30:00Z")
                        .put("location_name", "Room A")
                        .put("location_address", "Main campus");
        JSONObject full =
                new JSONObject()
                        .put("id", "124")
                        .put("context_code", "course_12")
                        .put("title", "Reading day")
                        .put("all_day", true)
                        .put("all_day_date", "2027-01-11")
                        .put("start_at", "2027-01-11T20:00:00Z")
                        .put("end_at", "2027-01-11T20:00:00Z")
                        .put("location_address", "Library");
        Board b = new Board();
        JSONObject payload =
                response(rows(course), rows(), rows())
                        .put(
                                "events",
                                rows(
                                        lab,
                                        full,
                                        copy(lab).put("context_code", "group_12"),
                                        copy(lab).put("course_id", "42"),
                                        copy(lab).put("id", 125).put("start_at", "invalid"),
                                        copy(full).put("id", 126).put("all_day_date", "2027-02-31"),
                                        copy(lab)
                                                .put("id", 127)
                                                .put("end_at", "2027-01-04T12:34:56Z"),
                                        copy(lab).put("id", 128).put("end_at", JSONObject.NULL)));
        CoolRecords.merge(b, payload);
        equal(3, b.size("events"));
        JSONObject night = b.list("events").get(0), day = b.list("events").get(1);
        String nid = str(night, "id"), did = str(day, "id");
        equal("Night lab", str(night, "title"));
        equal("Bring gloves", str(night, "body"));
        equal("Room A", str(night, "room"));
        equal("2027-01-05T23:15", str(night, "start"));
        equal("2027-01-06T01:30", str(night, "end"));
        equal(PORTAL + "/calendar?event_id=123", str(night, "url"));
        equal(b.list("courses").get(0), b.course(night));
        equal("Library", str(day, "room"));
        equal("2027-01-11T00:00", str(day, "start"));
        equal("2027-01-12T00:00", str(day, "end"));
        check(day.getBoolean("allDay"));
        equal(1, b.on("events", LocalDate.parse("2027-01-06")).size());
        equal(1, b.on("events", LocalDate.parse("2027-01-11")).size());
        equal(0, b.on("events", LocalDate.parse("2027-01-12")).size());
        JSONObject instant = b.list("events").get(2);
        equal(str(instant, "start"), str(instant, "end"));

        night.put("room", "Meet outside").put("start", "2027-01-06T00:15");
        lab.put("start_at", "2027-01-04T13:15:00Z")
                .put("end_at", "2027-01-04T15:30:00Z")
                .put("location_name", "Room B")
                .put("title", "Updated lab");
        full.put("all_day_date", "2027-01-15").put("end_at", "2027-01-13T20:00:00Z");
        b = Board.read(b.json(true), true);
        CoolRecords.merge(b, payload.put("events", rows(lab, full, lab)));
        equal(3, b.size("events"));
        night = b.find("events", nid);
        day = b.find("events", did);
        equal("Meet outside", str(night, "room"));
        equal("Updated lab", str(night, "title"));
        equal("2027-01-06T00:15", str(night, "start"));
        equal("2027-01-06T01:30", str(night, "end"));
        equal("2027-01-15T00:00", str(day, "start"));
        equal("2027-01-17T00:00", str(day, "end"));
        day.put("weeklyUntil", "2027-01-31");
        full.put("all_day_date", "2027-02-15");
        CoolRecords.merge(b, payload);
        equal("2027-01-15T00:00", str(b.find("events", did), "start"));
        Board.read(b.json(true), true);
        rejects(b, payload.put("events", rows(copy(lab).put("id", "99?bad"))));
        rejects(b, payload.put("events", true));
    }

    public static void main(String[] args) throws Exception {
        selectedGrades();
        JSONObject instructor =
                new JSONObject().put("display_name", "Chen 陳").put("login_id", "not-imported");
        JSONObject course =
                new JSONObject()
                        .put("id", 12)
                        .put("name", " 程式設計 ")
                        .put("course_code", "CSIE 1200")
                        .put("teachers", rows(instructor))
                        .put("enrollments", rows(instructor));
        JSONObject submission =
                new JSONObject()
                        .put("workflow_state", "graded")
                        .put("score", 9)
                        .put("graded_at", "2027-01-02T03:30:10+08:00")
                        .put("user_id", "not-imported");
        JSONObject task =
                new JSONObject()
                        .put("id", "37")
                        .put("course_id", 12)
                        .put("name", "Project")
                        .put(
                                "description",
                                "<p>Write &amp; test"
                                    + " &#26085;&#x1F4DA;</p><script>not-imported</script><style>not-imported</style><a"
                                    + " title='a > b' href='?key=not-imported'>Instructions</a>")
                        .put("due_at", "2026-12-31T16:05:36Z")
                        .put("points_possible", 10)
                        .put("html_url", "https://example.org/?token=not-imported")
                        .put("submission", submission);
        JSONObject post =
                new JSONObject()
                        .put("id", "53")
                        .put("context_code", "course_12")
                        .put("title", "Exam week")
                        .put("posted_at", "2026-12-31T17:21:33.456Z")
                        .put("message", "<div>Check<br/>room&nbsp;107</div><!--not-imported-->");
        calendar(course);
        JSONObject payload = response(rows(course), rows(task), rows(post));
        Board board = new Board();
        CoolRecords.merge(board, payload);
        equal(4, board.size());
        check(!board.json(false).contains("not-imported"));
        JSONObject c = board.list("courses").get(0), a = board.list("tasks").get(0);
        JSONObject g = board.list("grades").get(0), p = board.list("announcements").get(0);
        equal("程式設計", str(c, "title"));
        equal("Chen 陳", str(c, "teacher"));
        equal(c, board.course(a));
        equal("Write & test 日📚\nInstructions", str(a, "body"));
        equal("2027-01-01T00:05", str(a, "due"));
        equal(PORTAL + "/courses/12/assignments/37", str(a, "url"));
        check(a.getBoolean("done"));
        equal(9, g.getInt("score"));
        equal(10, g.getInt("total"));
        equal("2027-01-02", str(g, "date"));
        equal("Check\nroom 107", str(p, "body"));
        equal("2027-01-01T01:21", str(p, "posted"));
        check(!p.getBoolean("read"));
        equal(3, Board.read(board.json(true), true).size());

        // Offline edits survive sync. Unedited values (including integer scores after JSON
        // serialization) track corrections. No duplicate rows on repeated pages.
        c.put("notes", "office hours")
                .put("pinned", false)
                .put("title", "MY COURSE")
                .put("cover", "math");
        a.put("memo", "review").put("done", false).put("body", "my own text");
        g.put("title", "project mark");
        p.put("saved", true).put("read", true);
        course.put("name", "Revised").put("course_code", "CSIE 1300");
        task.put("description", "New text")
                .put("name", "Project A")
                .put("due_at", "2027-01-07T01:02:00Z");
        submission.put("score", 8.25);
        post.put("message", "Room 108");
        board = Board.read(board.json(false), false);
        CoolRecords.merge(
                board, response(rows(course, course), rows(task, task), rows(post, post)));
        equal(4, board.size());
        c = board.find("courses", str(c, "id"));
        a = board.find("tasks", str(a, "id"));
        g = board.find("grades", str(g, "id"));
        p = board.find("announcements", str(p, "id"));
        equal("office hours", str(c, "notes"));
        equal("MY COURSE", str(c, "title"));
        equal("CSIE 1300", str(c, "code"));
        equal("math", str(c, "cover"));
        check(!c.getBoolean("pinned"));
        equal("review", str(a, "memo"));
        equal("my own text", str(a, "body"));
        equal("Project A", str(a, "title"));
        check(!a.getBoolean("done"));
        equal("2027-01-07T09:02", str(a, "due"));
        equal("project mark", str(g, "title"));
        equal(8.25, g.getDouble("score"));
        check(p.getBoolean("saved") && p.getBoolean("read"));
        equal("Room 108", str(p, "body"));
        CoolRecords.merge(board, response(rows(), rows(), rows()));
        equal(4, board.size());
        task.put("due_at", JSONObject.NULL);
        CoolRecords.merge(board, payload);
        equal("", str(board.list("tasks").get(0), "due"));
        Board custom = Board.read(board.json(false), false);
        JSONObject changed = custom.list("tasks").get(0);
        planDue(changed, "2027-01-12T17:00");
        equal("", originalDue(changed));
        task.put("due_at", "2027-01-10T12:01:00Z");
        CoolRecords.merge(custom, payload);
        changed = custom.list("tasks").get(0);
        equal("2027-01-12T17:00", str(changed, "due"));
        equal("2027-01-10T20:01", originalDue(changed));
        planDue(changed, originalDue(changed));
        check(!changed.has("sourceDue"));
        task.put("due_at", JSONObject.NULL);
        CoolRecords.merge(custom, payload);
        equal("", str(custom.list("tasks").get(0), "due"));
        check(!custom.list("tasks").get(0).has("sourceDue"));

        Board joined = new Board();
        joined.add("courses", copy(c).put("id", "saved-1").put("coolSync", null));
        joined.add(
                "tasks",
                copy(a).put("id", "ics:item")
                        .put("courseId", "saved-1")
                        .put("source", "calendar")
                        .put("coolSync", null)
                        .put("url", str(a, "url") + "?query=not-imported"));
        CoolRecords.merge(joined, payload);
        equal(4, joined.size());
        equal("review", str(joined.find("tasks", "ics:item"), "memo"));
        equal("saved-1", str(joined.list("grades").get(0), "courseId"));
        check(!joined.json(false).contains("not-imported"));
        Board.read(joined.json(true), true);

        // Clearing a saved course URL must not detach assignments or duplicate the course.
        joined.find("courses", "saved-1").put("url", "");
        CoolRecords.merge(joined, payload);
        equal(4, joined.size());
        equal("", str(joined.find("courses", "saved-1"), "url"));
        equal("saved-1", str(joined.list("tasks").get(0), "courseId"));
        JSONObject literature =
                copy(course).put("id", 55).put("name", "臺灣文學").put("course_code", "FL 1129");
        CoolRecords.merge(joined, response(rows(literature), rows(), rows()));
        equal("literature", str(joined.list("courses").get(1), "cover"));

        Board filtered = new Board();
        JSONObject missing =
                copy(task)
                        .put("id", 45)
                        .put("submission", copy(submission).put("missing", true).put("score", -1));
        JSONObject excused =
                copy(task).put("id", 46).put("submission", copy(submission).put("excused", true));
        JSONObject open =
                copy(task)
                        .put("id", 47)
                        .put("submission", JSONObject.NULL)
                        .put("description", String.join("", Collections.nCopies(16000, "X")))
                        .put("due_at", "invalid");
        CoolRecords.merge(
                filtered,
                response(
                        rows(
                                course,
                                copy(course).put("id", 23).put("access_restricted_by_date", true)),
                        rows(
                                copy(task).put("course_id", 23),
                                copy(task).put("published", false),
                                missing,
                                excused,
                                open),
                        rows(
                                copy(post).put("context_code", "group_12"),
                                copy(post).put("posted_at", "9999-12-12T00:00:00Z"))));
        equal(1, filtered.size("courses"));
        equal(3, filtered.size("tasks"));
        equal(0, filtered.size("grades"));
        equal(0, filtered.size("announcements"));
        check(!filtered.list("tasks").get(0).getBoolean("done"));
        check(filtered.list("tasks").get(1).getBoolean("done"));
        check(!filtered.list("tasks").get(2).getBoolean("done"));
        equal(12000, str(filtered.list("tasks").get(2), "body").length());
        open.put("submission", new JSONObject().put("workflow_state", "submitted"));
        CoolRecords.merge(filtered, response(rows(course), rows(open), rows()));
        check(filtered.list("tasks").get(2).getBoolean("done"));
        Board.read(filtered.json(true), true);

        rejects(board, new JSONObject());
        rejects(board, response(rows(course), rows(copy(task).put("id", "3?unsafe")), rows()));
        rejects(
                board,
                response(
                        rows(copy(course).put("course_code", "should-not-stick")),
                        rows(task),
                        rows(copy(post).put("id", -1))));
        JSONArray tooMany = rows();
        for (int i = 0; i < 101; i++) tooMany.put(course);
        rejects(board, response(tooMany, rows(), rows()));
        System.out.println(
                "Verified native COOL records, calendar events, content filtering, refresh, planner"
                        + " aliases and backup roundtrip.");
    }
}
