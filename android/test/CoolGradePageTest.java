package app.ntucool.companion;

import org.json.JSONArray;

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

    public static void main(String[] args) throws Exception {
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
