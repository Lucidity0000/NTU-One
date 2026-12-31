package app.ntucool.companion;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

/** End-to-end from authenticated transport fixtures to the native gradebook. */
public final class GradeRefreshTest {
    static void check(boolean b) {
        if (!b) throw new AssertionError();
    }

    private static final String DATE = "'2026-09-04T09:20:00Z'";
    private static final String NAME = "Natural Language Processing";

    private static class Fixture implements CoolApi.Transport {
        int requests, details, studentLists, gradePages, renders;
        String rendered = "", primary = "[]";
        String account = "401";
        String enrollment =
                "{id:42,name:'"
                        + NAME
                        + "', enrollments:[{type:'student',user_id:401,computed_current_score:87}]}";
        String initial = "[]", mine = "[]", page = "";
        boolean unsupported, denied;

        public CoolApi.Response get(String url) throws IOException {
            requests++;
            check(url.startsWith(CoolApi.ROOT) && !url.contains(account));
            if (url.endsWith("users/self/profile"))
                return CoolApiTest.respond("{id:" + account + ",name:'Test'}");
            String course = CoolApi.ROOT + "courses/42";
            check(url.startsWith(course));
            String path = url.substring(course.length());
            if (path.startsWith("?include")) return CoolApiTest.respond(enrollment);
            if (path.startsWith("/assignments?")) return CoolApiTest.respond(initial);
            if (path.startsWith("/assignment_groups?")) return CoolApiTest.respond("[]");
            if (path.startsWith("/students/submissions?")) {
                studentLists++;
                if (denied) throw new CoolApi.Denied(403);
                if (path.contains("student_ids%5B%5D=self")) {
                    if (unsupported) throw new CoolApi.Denied(422);
                    return CoolApiTest.respond(primary);
                }
                check(path.startsWith("/students/submissions?include%5B%5D=assignment&"));
                return CoolApiTest.respond(mine);
            }
            details++;
            if (path.equals("/assignments/36"))
                return CoolApiTest.respond(
                        "{id:36,course_id:42,name:'Parsing',points_possible:'25.00'}");
            if (path.equals("/assignments/70/submissions/self"))
                return CoolApiTest.respond(
                        "{user_id:401,assignment_id:70,assignment:{id:70,course_id:42,hidden:true,name:'Withdrawn'}}");
            if (path.equals("/assignments/72/submissions/self"))
                return CoolApiTest.respond(
                        "{user_id:401,assignment_id:72,score:39,posted_at:" + DATE + "}");
            throw new AssertionError("Unexpected request " + path);
        }

        public JSONArray gradePage(String cid, List<String> known, String owner)
                throws IOException {
            check("42".equals(cid) && "401".equals(owner));
            gradePages++;
            try {
                return CoolGradePage.parse(cid, owner, page, known);
            } catch (Exception ex) {
                throw new IOException(ex);
            }
        }

        public JSONArray renderedGrades(String cid, List<String> known, String owner)
                throws IOException {
            renders++;
            try {
                return CoolGradePage.parse(cid, owner, rendered, known);
            } catch (Exception ex) {
                throw new IOException(ex);
            }
        }

        JSONObject read() throws Exception {
            return new CoolApi(this, LocalDate.now()).readCourse("401", "42");
        }
    }

    static void isolated() throws Exception {
        Fixture f = new Fixture();
        f.initial =
                "[{id:71,name:'Vectors',points_possible:10,submission:{score:null,posted_at:null,workflow_state:'unsubmitted'}},"
                    + "{id:72,name:'Exam',points_possible:40,submission:{score:null,posted_at:null}},"
                    + "{id:73,name:'Withheld',points_possible:5,submission:{score:3,posted_at:null}},"
                    + "{id:74,name:'Private',points_possible:5,submission:{hidden:true}}]";
        f.mine =
                "[{user_id:401,assignment_id:71,score:'9.25',posted_at:"
                        + DATE
                        + ",body:'must not export'},"
                        + "{user_id:401,assignment_id:36,score:0,posted_at:"
                        + DATE
                        + "},"
                        + "{user_id:401,assignment_id:73,score:3,posted_at:"
                        + DATE
                        + "},"
                        + "{user_id:401,assignment_id:74,score:2,posted_at:"
                        + DATE
                        + "},{user_id:88,assignment_id:75,score:99},{user_id:401,course_id:55,assignment_id:76,score:98}]";
        f.page =
                "<table id=grades_summary data-student-id=401><tr id=submission_777"
                    + " class=student_assignment><th class=title><a"
                    + " href='/courses/42/assignments/72/submissions/401'>Exam</a></th><td"
                    + " class=assignment_score><span class=grade>33</span> / 40</td></tr></table>";
        f.unsupported = true;
        JSONObject out = f.read();
        check(f.studentLists == 2 && f.gradePages == 1 && f.details == 1 && f.renders == 0);
        check(!out.toString().contains("must not export"));
        check(GradeRefresh.scores(out) == 3);
        Board b = new Board();
        CoolRecords.merge(
                b,
                new JSONObject(
                        "{courses:[{id:42,name:'" + NAME + "'}],assignments:[],announcements:[]}"));
        CoolRecords.mergeCourse(b, out, "42");
        check(b.size("grades") == 3 && b.size("tasks") == 5);
        check(b.find("grades", "cool-grade-42-71").getDouble("score") == 9.25);
        check(b.find("grades", "cool-grade-42-72").getDouble("score") == 33);
        check(b.find("grades", "cool-grade-42-36").getDouble("score") == 0);
        JSONObject course = b.find("courses", "cool-course-42");
        check("42".equals(GradeRefresh.scope(course)));
        check(course.getDouble("currentScore") == 87);
        check(
                GradeRefresh.scope(new JSONObject("{url:'https://cool.ntu.edu.tw/courses/42'}"))
                        .isEmpty());
        CoolRecords.mergeCourse(b, f.read(), "42");
        check(b.size("grades") == 3 && b.size("tasks") == 5);
    }

    static void detail() throws Exception {
        Fixture f = new Fixture();
        f.initial = "[{id:72,name:'Exam',points_possible:40}]";
        JSONObject out = f.read();
        check(GradeRefresh.scores(out) == 1 && f.studentLists == 2 && f.details == 1);
        f = new Fixture();
        f.initial =
                "[{id:70,name:'Withdrawn',points_possible:10},{id:72,name:'Exam',points_possible:40}]";
        out = f.read();
        check(GradeRefresh.scores(out) == 1 && f.details == 2);
        JSONArray rows = out.getJSONArray("assignments");
        check(rows.length() == 1 && rows.getJSONObject(0).getInt("id") == 72);
        f = new Fixture();
        f.denied = true;
        f.initial = "[{id:72,name:'Exam',points_possible:40}]";
        check(GradeRefresh.scores(f.read()) == 0 && f.studentLists == 1 && f.details == 0);
    }

    static void rendered() throws Exception {
        Fixture f = new Fixture();
        f.rendered =
                "<table id=grades_summary><tr class=student_assignment><th class=title><a"
                        + " href='/courses/42/assignments/91'>Parsing</a></th><td"
                        + " class=assignment_score>89 / 100</td></tr></table>";
        JSONObject out = f.read();
        check(f.renders == 1 && GradeRefresh.scores(out) == 1);
        check(
                out.getJSONArray("assignments")
                                .getJSONObject(0)
                                .getJSONObject("submission")
                                .getDouble("score")
                        == 89);
        f.initial =
                "[{id:91,name:'Parsing',points_possible:100,submission:{score:null,posted_at:null}}]";
        for (String privacy :
                new String[] {
                    "hidden:true", "excused:true", "muted:true", "score:47,posted_at:null"
                }) {
            f.mine = "[{user_id:401,assignment_id:91," + privacy + "}]";
            check(GradeRefresh.scores(f.read()) == 0);
        }
        f.initial =
                "[{id:91,name:'Parsing',points_possible:100,submission:{score:89,posted_at:"
                        + DATE
                        + "}}]";
        f.primary = "[{user_id:401,assignment_id:91,score:null,posted_at:null}]";
        check(GradeRefresh.scores(f.read()) == 1);
        f = new Fixture();
        f.initial =
                "[{id:72,name:'Exam',points_possible:40,submission:{score:'39',posted_at:"
                        + DATE
                        + "}}]";
        check(GradeRefresh.scores(f.read()) == 1 && f.details > 0);
        String site = CampusUrls.COOL + "courses/42/grades";
        check(GradeRefresh.allowed("42", "401", site, true));
        check(GradeRefresh.allowed("42", "401", site + "/401/", true));
        check(GradeRefresh.allowed("42", "401", CampusUrls.COOL + "dist/grade.js", false));
        for (String url :
                new String[] {
                    site + "?user=17",
                    site + "/17",
                    site + "#test",
                    site.replace("42", "41"),
                    site.replace("https:", "http:"),
                    site.replace("cool.", "outside.")
                }) check(!GradeRefresh.allowed("42", "401", url, true));
        for (String url :
                new String[] {
                    site + "/17",
                    "https://other.example/grade.js",
                    CampusUrls.COOL + "logout",
                    CampusUrls.COOL + "dist/../bad.js",
                    CampusUrls.COOL + "api/v1/courses/41/gradebook",
                    CampusUrls.COOL + "dist/%2e%2e/script.js"
                }) check(!GradeRefresh.allowed("42", "401", url, false));
    }

    static void boundary() throws Exception {
        Fixture f = new Fixture();
        for (String cid : new String[] {"", "42?", "../42", "00042", "42/7"}) {
            try {
                new CoolApi(f, LocalDate.now()).readCourse("401", cid);
                throw new AssertionError();
            } catch (CoolApi.AccountChanged ok) {
                check(f.requests == 0);
            }
        }
        f.account = "43";
        try {
            f.read();
            throw new AssertionError();
        } catch (CoolApi.AccountChanged ok) {
            check(f.requests == 1);
        }
        f = new Fixture();
        f.enrollment = "{id:43,name:'Wrong'}";
        try {
            f.read();
            throw new AssertionError();
        } catch (CoolApi.Denied ok) {
            check(f.requests == 2);
        }
        GradeRefresh gate = new GradeRefresh();
        check(gate.due("401", "42", 1000));
        gate.mark("401", "42", 1000);
        check(!gate.due("401", "42", 1100));
        check(
                gate.due("402", "42", 1100)
                        && gate.due("401", "43", 1100)
                        && gate.due("401", "42", 91000));
        gate.clear();
        check(gate.due("401", "42", 1100));
    }

    public static void main(String[] args) throws Exception {
        isolated();
        detail();
        rendered();
        boundary();
        System.out.println(
                "PASS  single-course refresh, alternate self submission lists, visible HTML grades,"
                        + " empty placeholders, orphan metadata and isolated merges");
    }
}
