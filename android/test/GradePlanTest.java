package app.ntucool.companion;

import static app.ntucool.companion.Board.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

public final class GradePlanTest {
    static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }

    static void eq(double expected, double value) {
        if (!Double.isFinite(value) || Math.abs(expected - value) > 1e-7)
            throw new AssertionError(expected + " != " + value);
    }

    static JSONObject item(String id, double total, double score, String group) throws Exception {
        JSONObject g =
                new JSONObject("{courseId:'c',title:'Exam',date:'2026-10-17'}")
                        .put("id", id)
                        .put("total", total)
                        .put("gradeGroup", group);
        if (score >= 0) g.put("score", score);
        else g.put("pending", true);
        return g;
    }

    static void weights() throws Exception {
        Board board = new Board();
        JSONObject course =
                new JSONObject(
                        "{id:'c',title:'NLP',code:'L',teacher:'',cover:'code',pinned:false}");
        board.add("courses", course);
        JSONObject quiz = item("a", 25, 20, "hw"),
                lab = item("b", 75, 75, "hw"),
                exam = item("c2", 100, -1, "exam");
        JSONObject ignored = item("d", 100, 0, "exam").put("omitted", true);
        for (JSONObject g : new JSONObject[] {quiz, lab, exam, ignored}) board.add("grades", g);
        List<JSONObject> rows = board.rows("grades", "c");
        GradePlan initial = new GradePlan(course, rows);
        eq(95, initial.current());
        eq(50, initial.covered);
        eq(47.5, initial.earned);
        eq(50, initial.outstanding());
        check(initial.pending == 1 && initial.valid());
        course.put(
                "coolGroups",
                new JSONArray(
                        "[{id:'hw',name:'Homework',weight:40},{id:'exam',name:'Final',weight:60}]"));
        GradePlan plan = new GradePlan(course, rows);
        eq(10, plan.items.get("item-a").weight);
        eq(30, plan.items.get("item-b").weight);
        eq(60, plan.items.get("item-c2").weight);
        eq(40, plan.covered);
        eq(38, plan.earned);
        eq(95, plan.current());
        GradePlan.replace(course, GradePlan.SETTINGS, "item-a", new JSONObject("{weight:20}"));
        GradePlan.replace(course, GradePlan.SETTINGS, "item-c2", new JSONObject("{target:70}"));
        plan = new GradePlan(course, rows);
        eq(36, plan.earned);
        eq(90, plan.current());
        eq(78, plan.projection());
        eq(60, plan.forecastWeight);
        eq(42, plan.forecast);
        eq(0, plan.unassigned);
        eq(20, plan.items.get("item-b").weight);
        eq(0, plan.items.get("item-d").weight);
        check(plan.forecasts == 1);
        // New native planned entries are kept under a course in v1 exports. The
        // web grade list still contains only valid numeric scores.
        for (boolean backup : new boolean[] {true, false}) {
            String raw = board.json(backup);
            if (backup) check(new JSONObject(raw).getJSONArray("grades").length() == 3);
            Board restored = Board.read(raw, backup);
            check(
                    restored.size("grades") == 4
                            && restored.find("grades", "c2").optBoolean("pending"));
            eq(
                    78,
                    new GradePlan(restored.find("courses", "c"), restored.rows("grades", "c"))
                            .projection());
        }
        GradePlan.replace(course, GradePlan.SETTINGS, "item-a", new JSONObject("{weight:41}"));
        plan = new GradePlan(course, rows);
        check(
                !plan.valid()
                        && !Double.isFinite(plan.current())
                        && !Double.isFinite(plan.projection()));
        GradePlan.replace(course, GradePlan.SETTINGS, "item-a", null);
        GradePlan.replace(
                course,
                GradePlan.CATEGORIES,
                "local-project",
                new JSONObject("{name:'Project',weight:15}"));
        check(!new GradePlan(course, rows).valid());
        GradePlan.replace(
                course, GradePlan.CATEGORIES, "hw", new JSONObject("{name:'Lab',weight:25}"));
        GradePlan.replace(
                course, GradePlan.SETTINGS, "item-a", new JSONObject("{category:'local-project'}"));
        plan = new GradePlan(course, rows);
        check(plan.valid());
        eq(15, plan.items.get("item-a").weight);
        eq(25, plan.items.get("item-b").weight);
        GradePlan.replace(
                course,
                GradePlan.SETTINGS,
                "item-a",
                new JSONObject("{category:'local-project',weight:0}"));
        plan = new GradePlan(course, rows);
        eq(0, plan.items.get("item-a").weight);
        eq(15, plan.unassigned);
        eq(100, plan.current());
        check(Double.isNaN(GradePlan.readWeight("")));
        eq(25.5, GradePlan.readWeight("25,5"));
        for (String bad :
                new String[] {"NaN", "-1", "1e3", "100.001", "+10", "1.23456", "Infinity"}) {
            try {
                GradePlan.readWeight(bad);
                throw new AssertionError(bad);
            } catch (NumberFormatException expected) {
            }
        }
    }

    static void extras() throws Exception {
        JSONObject course = new JSONObject("{id:'c'}");
        List<JSONObject> rows = new ArrayList<>();
        rows.add(item("1", 100, 90, "other"));
        rows.add(item("2", 0, 5, "other"));
        rows.add(item("3", 50, 0, "other"));
        GradePlan plan = new GradePlan(course, rows);
        eq(95.0 / 150 * 100, plan.current());
        check(plan.items.get("item-2").bonus());
        eq(0, plan.pending);
        GradePlan.replace(course, GradePlan.SETTINGS, "item-3", new JSONObject("{excluded:true}"));
        plan = new GradePlan(course, rows);
        eq(95, plan.current());
        rows.add(item("4", 100, 110, "other"));
        plan = new GradePlan(course, rows);
        eq(102.5, plan.current());
        eq(100, plan.covered);
        eq(0, plan.outstanding());
        GradePlan.replace(course, GradePlan.SETTINGS, "item-4", new JSONObject("{weight:0}"));
        eq(95, new GradePlan(course, rows).current());
        JSONObject unknown = item("5", 0, -1, "other");
        unknown.remove("total");
        rows.add(unknown);
        GradePlan.replace(
                course,
                GradePlan.SETTINGS,
                "item-5",
                new JSONObject("{weight:40,total:10,target:8}"));
        plan = new GradePlan(course, rows);
        eq(89, plan.projection());
        eq(40, plan.outstanding());
    }

    static void demo() throws Exception {
        String raw =
                "{courses:[{id:'ds',code:'C',title:'Demo',cover:'code',pinned:true,teacher:''}],events:[],announcements:[],tasks:[],"
                    + "grades:[{id:'g1',title:'HW2',courseId:'ds',score:96,total:100,date:'2026-01-13'},"
                    + "{id:'g2',title:'HW1',courseId:'ds',score:92,total:100,date:'2026-01-03'}]}";
        Board sample = Board.demo(raw, java.time.LocalDateTime.now());
        sample = Board.read(sample.json(true), true);
        JSONObject course = sample.find("courses", "ds");
        GradePlan plan = new GradePlan(course, sample.rows("grades", "ds"));
        eq(94, plan.current());
        eq(56.4, plan.earned);
        eq(1, plan.pending);
        GradePlan.replace(
                course, GradePlan.SETTINGS, "item-demo-final", new JSONObject("{target:80}"));
        eq(88.4, new GradePlan(course, sample.rows("grades", "ds")).projection());
        GradePlan.replace(course, GradePlan.SETTINGS, "item-g1", new JSONObject("{weight:20}"));
        eq(88, new GradePlan(course, sample.rows("grades", "ds")).projection());
    }

    static void sync() throws Exception {
        AtomicInteger pages = new AtomicInteger();
        CoolApi.Transport fake =
                new CoolApi.Transport() {
                    public CoolApi.Response get(String url) {
                        if (url.endsWith("/profile")) return CoolApiTest.respond("{id:99}");
                        check(!url.contains("99"));
                        if (url.contains("courses?"))
                            return CoolApiTest.respond(
                                    url.contains("enrollment_state=completed")
                                            ? "[{id:1,name:'Duplicate'},{id:4,name:'Concluded'},{id:5,name:'Restricted',access_restricted_by_date:true}]"
                                            : "[{id:1,name:'Natural Language"
                                                  + " Processing',apply_assignment_group_weights:true},{id:2,name:'Report'},{id:3,name:'No"
                                                  + " grades'}]");
                        if (url.contains("/1/assignment_groups?"))
                            return CoolApiTest.respond(
                                    "[{id:12,name:'Exercises',group_weight:100,rules:{drop_lowest:1},assignments:[{id:81,name:'Lab',points_possible:20},{id:82,name:'Project',points_possible:80}]}]");
                        if (url.contains("/1/students/submissions?")) {
                            check(
                                    url.contains("student_ids%5B%5D=self")
                                            && url.contains("include%5B%5D=assignment"));
                            return CoolApiTest.respond(
                                    "[{user_id:99,assignment_id:81,score:17,workflow_state:'graded',body:'private'},"
                                        + "{user_id:99,assignment_id:83,score:6,workflow_state:'graded',assignment:{id:83,name:'Bonus',omit_from_final_grade:true,points_possible:10}},"
                                        + "{user_id:42,assignment_id:82,score:75,workflow_state:'graded'},"
                                        + "{user_id:99,assignment_id:84,score:10,assignment:{id:84,course_id:77,name:'private',points_possible:10}}]");
                        }
                        if (url.contains("/2/assignments?"))
                            return CoolApiTest.respond(
                                    "[{id:71,name:'Quiz',points_possible:10,post_manually:true},{id:72,name:'Hidden',points_possible:30,submission:{score:28,posted_at:null}}]");
                        return CoolApiTest.respond("[]");
                    }

                    public JSONArray gradePage(String cid, List<String> known, String account) {
                        check("99".equals(account));
                        pages.incrementAndGet();
                        if (!cid.equals("2")) return new JSONArray();
                        check(known.contains("71") && known.contains("72"));
                        try {
                            return new JSONArray(
                                    "[{course_id:2,id:71,name:'Quiz',submission:{assignment_id:71,user_id:99,score:8,workflow_state:'graded'}},"
                                        + "{course_id:2,id:72,name:'Hidden',submission:{assignment_id:72,user_id:99,score:28,workflow_state:'graded'}},"
                                        + "{course_id:2,id:73,name:'Essay',points_possible:10,submission:{assignment_id:73,user_id:99,score:0,workflow_state:'graded'}}]");
                        } catch (Exception ex) {
                            throw new AssertionError(ex);
                        }
                    }
                };
        JSONObject payload = new CoolApi(fake, LocalDate.now()).read();
        check(
                pages.get() == 4
                        && !payload.toString().contains("private")
                        && !payload.toString().contains("user_id"));
        Board board = new Board();
        CoolRecords.merge(board, payload);
        eq(4, board.size("courses"));
        eq(4, board.size("grades"));
        check(board.find("grades", "cool-grade-2-72") == null);
        eq(3, board.rows("grades", "cool-course-1").size());
        eq(3, board.rows("grades", "cool-course-2").size());
        eq(0, board.rows("grades", "cool-course-3").size());
        JSONObject course = board.find("courses", "cool-course-1");
        check(
                "Natural Language Processing".equals(str(course, "title"))
                        && course.optBoolean("gradeDropRules"));
        GradePlan plan = new GradePlan(course, board.rows("grades", "cool-course-1"));
        eq(85, plan.current());
        eq(20, plan.covered);
        String key = PORTAL + "/courses/1/assignments/82";
        check(!plan.items.get(key).known() && plan.pending == 1);
        GradePlan.replace(course, GradePlan.SETTINGS, key, new JSONObject("{target:72,weight:70}"));
        GradePlan.replace(
                course,
                GradePlan.CATEGORIES,
                "cool-12",
                new JSONObject("{name:'Edited',weight:100}"));
        CoolRecords.merge(board, payload);
        board = Board.read(board.json(true), true);
        course = board.find("courses", "cool-course-1");
        plan = new GradePlan(course, board.rows("grades", "cool-course-1"));
        eq(88.5, plan.projection());
        check(plan.items.get(key).category.name.equals("Edited"));
        payload.getJSONArray("assignments")
                .getJSONObject(1)
                .put("submission", new JSONObject("{score:80,workflow_state:'graded'}"));
        CoolRecords.merge(board, payload);
        plan =
                new GradePlan(
                        board.find("courses", "cool-course-1"),
                        board.rows("grades", "cool-course-1"));
        eq(95.5, plan.current());
        eq(70, plan.items.get(key).weight);
        eq(0, plan.forecasts);
        check(plan.items.size() == 3);
        payload.getJSONArray("assignments").getJSONObject(1).remove("submission");
        CoolRecords.merge(board, payload.put("partial", true));
        check(board.find("grades", "cool-grade-1-82") != null);
    }

    static void incomplete() throws Exception {
        CoolApi.Transport partial =
                new CoolApi.Transport() {
                    public CoolApi.Response get(String url) throws java.io.IOException {
                        if (url.endsWith("/profile")) return CoolApiTest.respond("{id:8}");
                        if (url.contains("courses?"))
                            return CoolApiTest.respond("[{id:1,name:'Incomplete'}]");
                        if (url.contains("/assignments?"))
                            return CoolApiTest.respond(
                                    "[{id:71,name:'Homework',points_possible:10,submission:{user_id:8,score:9,workflow_state:'graded'}}]");
                        if (url.contains("/students/submissions?")) throw new CoolApi.Denied(403);
                        return CoolApiTest.respond("[]");
                    }

                    public JSONArray gradePage(String cid, List<String> known, String account) {
                        try {
                            return new JSONArray(
                                    "[{course_id:1,id:71,name:'Changed"
                                        + " name',points_possible:10,submission:{user_id:8,assignment_id:71,score:1,workflow_state:'graded'}},"
                                        + "{course_id:1,id:72,name:'Recovered',points_possible:50,submission:{user_id:8,assignment_id:72,score:41,workflow_state:'graded'}},{course_id:1,id:73,name:'Wrong"
                                        + " student',points_possible:50,submission:{user_id:3,assignment_id:73,score:43,workflow_state:'graded'}}]");
                        } catch (Exception e) {
                            throw new AssertionError(e);
                        }
                    }
                };
        Board board = new Board();
        CoolRecords.merge(board, new CoolApi(partial, LocalDate.now()).read());
        eq(2, board.size("grades"));
        eq(9, board.find("grades", "cool-grade-1-71").optDouble("score"));
        eq(41, board.find("grades", "cool-grade-1-72").optDouble("score"));
    }

    // Generate deterministic two-category syllabi. In each group one item uses a
    // fixed share, the others split the remainder by points. Compute the expected
    // contribution directly for both known scores and projections.
    static void allocations() throws Exception {
        Random r = new Random(321);
        for (int n = 0; n < 500; n++) {
            JSONArray top = new JSONArray();
            JSONObject c = new JSONObject().put("id", "a").put(GradePlan.CATEGORIES, top);
            ArrayList<JSONObject> rows = new ArrayList<>();
            double side = r.nextInt(101);
            double expected = 0, release = 0, projection = 0;
            for (int s = 0; s < 2; s++) {
                String g = "local-" + s;
                double w = s == 0 ? side : 100 - side;
                top.put(new JSONObject().put("id", g).put("name", g).put("weight", w));
                int k = 1 + r.nextInt(20);
                double fixed = r.nextInt(101) * w / 100;
                double[] total = new double[k + 1];
                double sum = 0;
                for (int j = 0; j <= k; j++) {
                    total[j] = r.nextInt(130) + 1;
                    if (j > 0) sum += total[j];
                }
                for (int j = 0; j <= k; j++) {
                    String id = s + "-" + j;
                    double score = r.nextInt((int) total[j] + 1);
                    JSONObject row =
                            new JSONObject()
                                    .put("id", id)
                                    .put("total", total[j])
                                    .put("gradeGroup", g);
                    JSONObject config = new JSONObject();
                    double part = j == 0 ? fixed : (w - fixed) * total[j] / sum;
                    if (j == 0) config.put("weight", fixed);
                    if (r.nextInt(4) == 0) {
                        row.put("pending", true);
                        config.put("target", score);
                    } else {
                        row.put("score", score);
                        expected += score * part / total[j];
                        release += part;
                    }
                    projection += score * part / total[j];
                    GradePlan.replace(c, GradePlan.SETTINGS, "item-" + id, config);
                    rows.add(row);
                }
            }
            GradePlan p = new GradePlan(c, rows);
            eq(expected, p.earned);
            eq(release, p.covered);
            eq(projection, p.projection());
            eq(0, p.unassigned);
            if (release > 0.00001) eq(100 * expected / release, p.current());
        }
        System.out.println(
                "Passed 500 mixed fixed/automatic and pending/what-if grade scenarios against"
                    + " independent arithmetic.");
    }

    public static void main(String[] args) throws Exception {
        allocations();
        incomplete();
        weights();
        extras();
        demo();
        sync();
        System.out.println(
                "PASS  grade weighting, planned work, own submissions, categories, grades page,"
                        + " restore and refresh");
    }
}
