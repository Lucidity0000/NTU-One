package app.ntucool.companion;

import static app.ntucool.companion.Board.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;

public final class GradeStatsTest {
    private static void check(boolean result) {
        if (!result) throw new AssertionError();
    }

    private static void eq(double expected, double value) {
        if (Double.compare(expected, value) != 0)
            throw new AssertionError(expected + " != " + value);
    }

    private static JSONObject first(Board b, String group) {
        return b.list(group).get(0);
    }

    private static JSONObject assignment(int id) throws Exception {
        return new JSONObject(
                        "{name:'Quiz',course_id:1,points_possible:10,"
                            + "submission:{user_id:9,score:7.5,workflow_state:'graded',posted_at:'2026-10-10T18:00:00Z'},"
                            + "score_statistics:{low:1,lower_q:3.5,median:6,upper_q:7.5,high:11,mean:5.75}}")
                .put("id", id);
    }

    private static JSONObject payload(JSONObject... assignments) throws Exception {
        return new JSONObject("{courses:[{id:1,name:'Math',current_score:91.5}],announcements:[]}")
                .put("assignments", new JSONArray(Arrays.asList(assignments)));
    }

    private static void summary() throws Exception {
        JSONObject a = assignment(10), b = assignment(20), c = assignment(30);
        b.put("points_possible", 20)
                .getJSONObject("submission")
                .put("score", 0)
                .put("missing", true);
        c.put("omit_from_final_grade", true);
        JSONObject open = assignment(40).put("submission", JSONObject.NULL);
        JSONObject other = assignment(50).put("course_id", 2);
        other.getJSONObject("submission").put("score", 12);
        JSONObject data = payload(a, b, c, open, other);
        data.getJSONArray("courses").put(new JSONObject("{id:2,name:'Science'}"));
        Board board = new Board();
        CoolRecords.merge(board, data);
        for (boolean backup : new boolean[] {false, true}) {
            board = Board.read(board.json(backup), backup);
            check(board.size("grades") == 4 && board.size("tasks") == 5);
            JSONObject course = first(board, "courses");
            GradeStats result = GradeStats.of(board.rows("grades", str(course, "id")));
            eq(7.5, result.earned);
            eq(30, result.possible);
            eq(25, result.percent);
            check(result.count == 2 && result.omitted == 1);
            eq(91.5, GradeStats.current(course));
            eq(120, GradeStats.of(board.rows("grades", "cool-course-2")).percent);
            eq(Double.NaN, GradeStats.current(board.find("courses", "cool-course-2")));
            eq(10, GradeStats.possible(board.find("tasks", "cool-task-1-40")));
            JSONObject excluded = board.find("grades", "cool-grade-1-30");
            check(GradeStats.omitted(excluded));
            check(GradeStats.omitted(board.find("tasks", "cool-task-1-30")));
            eq(Double.NaN, GradeStats.of(Collections.singletonList(excluded)).percent);
            eq(Double.NaN, GradeStats.of(Collections.emptyList()).percent);
            JSONObject grade = first(board, "grades");
            check("2026-10-11".equals(str(grade, "date")));
            JSONObject stats = GradeStats.distribution(grade);
            check(stats.length() == 6);
            eq(1, stats.getDouble("min"));
            eq(3.5, stats.getDouble("lower_q"));
            eq(6, stats.getDouble("median"));
            eq(7.5, stats.getDouble("upper_q"));
            eq(11, stats.getDouble("max"));
            eq(5.75, stats.getDouble("mean"));
        }
        JSONObject grade = first(board, "grades");
        grade.put("scoreStatistics", new JSONObject("{min:8,max:1}"));
        check(GradeStats.distribution(grade) == null);
        grade.put(
                "scoreStatistics",
                new JSONObject("{min:-1,median:'bad',max:1000001,mean:0,users:[1,2]}"));
        first(board, "courses").put("currentScore", "99");
        first(board, "tasks").put("pointsPossible", true);
        board = Board.read(board.json(true), true);
        JSONObject stats = first(board, "grades").getJSONObject("scoreStatistics");
        check(stats.length() == 1 && stats.getInt("mean") == 0);
        eq(Double.NaN, GradeStats.current(first(board, "courses")));
        eq(Double.NaN, GradeStats.possible(first(board, "tasks")));
    }

    private static void refresh() throws Exception {
        Board board = new Board();
        JSONObject a = assignment(10);
        a.getJSONObject("submission").remove("posted_at");
        CoolRecords.merge(board, payload(a));
        JSONObject grade = first(board, "grades");
        check(grade.getBoolean("importDate"));
        String date = str(grade, "date");
        CoolRecords.merge(board, payload(a));
        check(date.equals(str(first(board, "grades"), "date")));
        a.getJSONObject("submission").put("graded_at", "2026-09-01T12:00:00Z").put("score", 8);
        a.put("score_statistics", new JSONObject("{mean:4}"));
        CoolRecords.merge(board, payload(a));
        grade = first(board, "grades");
        check(!grade.has("importDate") && "2026-09-01".equals(str(grade, "date")));
        eq(8, grade.getDouble("score"));
        JSONObject stats = GradeStats.distribution(grade);
        check(stats.length() == 1 && stats.getInt("mean") == 4);
        CoolRecords.merge(board, payload().put("partial", true));
        check(board.size("grades") == 1 && GradeStats.distribution(first(board, "grades")) == null);
        CoolRecords.merge(board, payload(a));
        check(GradeStats.distribution(first(board, "grades")) != null);
        JSONObject data = payload(a);
        data.getJSONArray("courses")
                .getJSONObject(0)
                .put("hide_final_grades", true)
                .put("hide_distribution_graphs", true);
        CoolRecords.merge(board, data);
        eq(Double.NaN, GradeStats.current(first(board, "courses")));
        check(GradeStats.distribution(first(board, "grades")) == null);
        a.remove("score_statistics");
        CoolRecords.merge(board, payload(a));
        check(GradeStats.distribution(first(board, "grades")) == null);
        a.getJSONObject("submission").put("posted_at", JSONObject.NULL);
        CoolRecords.merge(board, payload(a));
        check(board.size("grades") == 0 && board.size("tasks") == 1);
        a = assignment(10);
        CoolRecords.merge(board, payload(a));
        first(board, "grades").put("score", 9).put("total", 20);
        CoolRecords.merge(board, payload(a));
        check(GradeStats.distribution(first(board, "grades")) == null);
        a.getJSONObject("submission").put("score", JSONObject.NULL);
        CoolRecords.merge(board, payload(a));
        check(board.size("grades") == 1);
        eq(9, first(board, "grades").getDouble("score"));
        eq(20, first(board, "grades").getDouble("total"));
    }

    private static void projection() throws Exception {
        JSONArray incoming = new JSONArray();
        for (int i = 0; i < 14; i++) {
            JSONObject a = assignment(11 + i), s = a.getJSONObject("submission");
            s.put("body", "private");
            a.getJSONObject("score_statistics").put("user_scores", "private").put("user_id", 123);
            switch (i) {
                case 0:
                    break;
                case 1:
                    s.put("user_id", 123);
                    break;
                case 2:
                    s.put("assignment_id", 999);
                    break;
                case 3:
                    s.put("posted_at", JSONObject.NULL);
                    break;
                case 4:
                    s.put("posted_at", "invalid");
                    break;
                case 5:
                    s.put("excused", true);
                    break;
                case 6:
                    a.put("muted", true);
                    break;
                case 7:
                    s.put("hidden", true);
                    break;
                case 8:
                    s.put("score", "6");
                    break;
                case 9:
                    a.put("grading_type", "not_graded");
                    break;
                case 10:
                    s.remove("posted_at");
                    a.put("post_manually", true);
                    break;
                case 11:
                    s.remove("posted_at");
                    s.put("workflow_state", "pending_review");
                    break;
                case 12:
                    a.remove("submission");
                    break;
                case 13:
                    a.put("hide_distribution_graphs", true).put("omit_from_final_grade", true);
                    break;
            }
            incoming.put(a);
        }
        CoolApi service =
                new CoolApi(
                        url -> {
                            if (url.endsWith("/profile")) return CoolApiTest.respond("{id:9}");
                            if (url.contains("courses?")) {
                                check(
                                        url.contains("include%5B%5D=total_scores")
                                                && url.contains("include%5B%5D=teachers"));
                                return CoolApiTest.respond(
                                        "[{id:1,name:'Math',enrollments:["
                                            + "{type:'student',user_id:123,computed_current_score:74},"
                                            + "{type:'teacher',user_id:9,computed_current_score:82},"
                                            + "{type:'student',user_id:9,computed_current_score:91.5,unposted_current_score:88,computed_final_score:50,name:'private'}]},"
                                            + "{id:2,name:'Science',hide_final_grades:true,hide_distribution_graphs:true,enrollments:[{type:'student',computed_current_score:98}]}]");
                            }
                            if (url.contains("/assignments?")) {
                                check(
                                        url.contains("include%5B%5D=score_statistics")
                                                && url.contains("include%5B%5D=submission"));
                                return CoolApiTest.respond(
                                        url.contains("/1/assignments?")
                                                ? incoming.toString()
                                                : "[{id:99,name:'Lab',points_possible:10,submission:{score:4},score_statistics:{mean:5}}]");
                            }
                            return CoolApiTest.respond("[]");
                        },
                        LocalDate.of(2026, 11, 1));
        JSONObject result = service.read();
        check(!result.toString().contains("private") && !result.toString().contains("user_id"));
        JSONArray courses = result.getJSONArray("courses");
        eq(91.5, courses.getJSONObject(0).getDouble("current_score"));
        check(
                !courses.getJSONObject(0).has("enrollments")
                        && !courses.getJSONObject(1).has("current_score"));
        JSONArray assignments = result.getJSONArray("assignments");
        check(assignments.length() == 15);
        for (int i = 0; i < assignments.length(); i++) {
            JSONObject a = assignments.getJSONObject(i), sub = a.optJSONObject("submission");
            check(a.has("score_statistics") == (i == 0));
            check((sub != null && sub.has("score")) == (i == 0 || i >= 13));
        }
        Board board = new Board();
        CoolRecords.merge(board, result);
        check(board.size("grades") == 3 && board.size("tasks") == 15);
        check(!board.json(false).contains("private"));
        check(GradeStats.omitted(board.find("grades", "cool-grade-1-24")));
        eq(
                0,
                GradeStats.canvasCurrent(
                        new JSONObject(
                                "{enrollments:[{type:'StudentEnrollment',grades:{current_score:0}}]}"),
                        "9"));
    }

    public static void main(String[] args) throws Exception {
        summary();
        refresh();
        projection();
        System.out.println(
                "PASS  course points, current score, class statistics, privacy, refresh and"
                    + " backups");
    }
}
