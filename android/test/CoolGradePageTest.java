package app.ntucool.companion;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Arrays;

public class CoolGradePageTest {
    static void ok(boolean condition) {
        if (!condition) throw new AssertionError();
    }

    static String row(int id, String score, String attributes) {
        return "<tr class='student_assignment' id='submission_"
                + id
                + "' "
                + attributes
                + "><th class='title'><a href='/courses/54/assignments/"
                + id
                + "'>NLP "
                + id
                + "</a></th><td class='assignment_score'>"
                + score
                + "<span class='original_score'>788</span></td></tr>";
    }

    static JSONArray parse(String html) throws Exception {
        return CoolGradePage.parse("54", "72", html, Arrays.asList("101"));
    }

    // The submission record, assignment, student, and quiz all have different IDs.
    static void studentTable() throws Exception {
        String table =
                "<table id='grades_summary' data-course-id='54' data-student-id='72'><tbody><tr"
                    + " id='submission_7411' class='student_assignment assignment_811'"
                    + " data-assignment-group-id='87'><th scope='row' class='title'><a"
                    + " href='/courses/54/assignments/811/submissions/72'>Word vectors</a><div"
                    + " class='context'>Labs</div></th><td class='assignment_score'><div"
                    + " class='score_holder'><span class='grade'><span class='tooltip_wrap'>Click"
                    + " to test a different score</span>18.5</span><span"
                    + " class='student_entered_score'></span><span class='original_score'>77</span>"
                    + " / 20</div></td></tr><tr id='submission_7021' class='student_assignment'><th"
                    + " class='title'><a"
                    + " href='/courses/54/assignments/812/submissions/72'>Tagging</a></th><td"
                    + " class='assignment_score'><div class='score_holder'>0 / 15</div><div"
                    + " class='details'>Feedback</div></td></tr><tr id='submission_8031'"
                    + " class='student_assignment assignment_813'><th class='title'><a"
                    + " href='/courses/54/quizzes/34'>Quiz</a></th><td"
                    + " class='assignment_score'><span class='grade'>17</span> out of"
                    + " 25</td></tr><tr id='submission_101' class='student_assignment'><th"
                    + " class='title'>Participation<div class='context'>Classwork</div></th><td"
                    + " class='assignment_score'>8</td><td class='points_possible'>10</td></tr>"
                    + "</tbody></table>";
        JSONArray actual = parse(table);
        ok(actual.length() == 4);
        int[] ids = {811, 812, 813, 101}, outOf = {20, 15, 25, 10};
        double[] scores = {18.5, 0, 17, 8};
        for (int i = 0; i < actual.length(); i++) {
            JSONObject entry = actual.getJSONObject(i), sub = entry.getJSONObject("submission");
            ok(entry.getInt("id") == ids[i] && entry.getInt("points_possible") == outOf[i]);
            ok(
                    sub.getInt("assignment_id") == ids[i]
                            && sub.getInt("user_id") == 72
                            && sub.getDouble("score") == scores[i]);
        }
        ok(actual.getJSONObject(0).getInt("assignment_group_id") == 87);
        ok(actual.getJSONObject(3).getString("name").equals("Participation"));
        ok(parse(table.replace("data-course-id='54'", "data-course-id='61'")).length() == 0);
        ok(parse(table.replace("data-student-id='72'", "data-student-id='90'")).length() == 0);
        ok(
                parse(
                                        table.replace(
                                                "assignments/811/submissions/72",
                                                "assignments/811/submissions/12"))
                                .length()
                        == 3);
        ok(parse(table.replace("assignment_811", "assignment_612")).length() == 3);
        ok(
                parse(table.replace("data-assignment-group-id='87'", "data-assignment-id='99'"))
                                .length()
                        == 3);
        ok(
                !parse(
                                table.replace(
                                        "student_entered_score'></span>",
                                        "student_entered_score'>20</span>"))
                        .getJSONObject(0)
                        .has("submission"));
        ok(
                !parse(
                                table.replace(
                                        "class='score_holder'",
                                        "class='score_holder' data-posted='false'"))
                        .getJSONObject(0)
                        .has("submission"));
    }

    static void visibleOnly() throws Exception {
        String scoped =
                "<table id='grades_summary' data-student-id='72' data-course-id='54'><tr"
                    + " class='student_assignment' data-assignment-id='321'><th class='title'><span"
                    + " class='assignment_name'>Reading</span></th><td"
                    + " class='assignment_score'><button class='grade' value='950'>6</button> /"
                    + " 12<button>9</button></td></tr></table>";
        JSONArray isolated = parse(scoped);
        ok(isolated.length() == 1 && isolated.getJSONObject(0).getInt("id") == 321);
        ok(isolated.getJSONObject(0).getJSONObject("submission").getInt("score") == 6);
        ok(!isolated.toString().contains("950"));
        ok(parse(scoped.replace("data-student-id='72'", "")).length() == 0);
        ok(parse(scoped.replace("data-course-id='54'", "")).length() == 0);
        JSONArray sample =
                parse(
                        "<table id='grades_summary'>"
                                + row(
                                        280,
                                        "<span class='grade' hidden>33</span><span"
                                                + " class='points_possible'>50</span>",
                                        "")
                                + row(
                                        281,
                                        "<span class='score_holder'><span"
                                                + " class='grade'>7</span></span> / 10",
                                        "")
                                + row(
                                        282,
                                        "<span data-student-id='84' class='grade'>9</span> / 10",
                                        "")
                                + row(283, "<span class='what-if-score'>20 / 25</span>", "")
                                + row(
                                        284,
                                        "<span class='grade'>9</span> / 10",
                                        "data-grade-hidden=true")
                                + row(101, "17 / 20", "")
                                        .replace("/courses/54", "https://example.org/courses/54")
                                + "</table>");
        ok(sample.length() == 4);
        ok(
                sample.getJSONObject(0).getInt("points_possible") == 50
                        && !sample.getJSONObject(0).has("submission"));
        ok(
                sample.getJSONObject(1).getInt("points_possible") == 10
                        && sample.getJSONObject(1).getJSONObject("submission").getInt("score")
                                == 7);
        ok(
                !sample.getJSONObject(2).has("submission")
                        && !sample.getJSONObject(3).has("submission"));
    }

    public static void main(String[] args) throws Exception {
        studentTable();
        visibleOnly();
        String table =
                "<table id='grades_summary' data-student-id='72'>"
                        + row(
                                101,
                                "<span class='grade'>92.5</span><span class='points_possible'> /"
                                        + " 100</span>",
                                "data-group-id=88")
                        + row(102, "0 / 10", "")
                        + row(103, "– / 3", "")
                        + row(104, "<span style='display: none'>88</span>/ 100", "")
                        + row(105, "92 / 100", "data-posted=false")
                        + row(106, "72 / 100", "data-user-id=990")
                        + row(107, "<span class='grade changed'>31</span>/ 80", "")
                        + row(108, "99 / 100", "hidden")
                        + row(109, "<span class='grade'>97%</span>/ 90", "")
                        + row(110, "80 / 100", "").replace("/54/", "/88/")
                        + row(111, "80 / 100", "")
                                .replace("/assignments/111", "/assignments/111/submissions/22")
                        + row(101, "12 / 100", "")
                        + "</table>";
        JSONArray recovered = parse(table);
        ok(recovered.length() == 7);
        ok(recovered.getJSONObject(0).getJSONObject("submission").getDouble("score") == 92.5);
        ok(recovered.getJSONObject(0).getInt("points_possible") == 100);
        ok(recovered.getJSONObject(0).getInt("assignment_group_id") == 88);
        ok(recovered.getJSONObject(1).getJSONObject("submission").getDouble("score") == 0);
        for (int i = 2; i < recovered.length(); i++)
            ok(!recovered.getJSONObject(i).has("submission"));
        ok(!recovered.toString().contains("788"));
        String quizzes =
                "<table id='grades_summary'>"
                        + row(150, "17 / 20", "data-assignment-id='150'")
                                .replace("/assignments/150", "/quizzes/60")
                        + row(151, "99 / 100", "").replace("/assignments/151", "/quizzes/70")
                        + row(101, "15 / 20", "")
                                .replace("/assignments/101", "/discussion_topics/12")
                        + row(152, "95 / 100", "data-assignment-id='152'")
                                .replace("/54/assignments/152", "/55/quizzes/80")
                        + "</table>";
        JSONArray extra = parse(quizzes);
        ok(
                extra.length() == 2
                        && extra.getJSONObject(0).getInt("id") == 150
                        && extra.getJSONObject(1).getInt("id") == 101);
        ok(parse(table.replace("id='72'", "id='88'")).length() == 0);
        ok(parse(table + "<input type=password>").length() == 0);
        ok(parse("<script>" + table + "</script>").length() == 0);
        System.out.println(
                "PASS  student grade table recovery without assignment scores, wrong course and"
                        + " owner, withheld, what-if and zero scores");
    }
}
