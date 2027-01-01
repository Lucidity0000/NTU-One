package app.ntucool.companion;

import static app.ntucool.companion.Board.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public class ScheduleTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static String chunk(String part) {
        return "<script>self.__next_f.push([1," + JSONObject.quote(part) + "])</script>";
    }

    private static CoolApi.Response response(String value) {
        return new CoolApi.Response(value, null);
    }

    public static void main(String[] args) throws Exception {
        check(CourseTimetable.term("115學年度第2學期").equals("115-2"));
        check(CourseTimetable.term("2026-1 計算機").equals("115-1"));
        check(CourseTimetable.code("115-1 CSIE 1212").equals("CSIE1212"));
        LocalDate date = LocalDate.parse("2026-09-07");
        String html =
                "<p>Office hours: 每週一 11:00–12:00</p>"
                        + "<p>上課時間：週二第3-4節（新505）</p><p>Class time: Thursday 15:30–17:20 Room B2</p>"
                        + "<p>Deadline Tuesday 08:30-09:00</p><p>每週三考試 12:30</p>"
                        + "<table><tr><th>週次</th><th>日期</th><th>進度</th></tr>"
                        + "<tr><td>1</td><td>9/7</td><td>Introduction</td></tr></table>";
        JSONObject info =
                new JSONObject("{id:18,name:'Networks',course_code:'CSIE1212',term:{name:'115-1'}}")
                        .put("syllabus_body", html);
        CoolApi api =
                new CoolApi(
                        url -> {
                            if (url.endsWith("users/self/profile")) return response("{id:44}");
                            check(url.contains("/courses/18?") && url.contains("syllabus_body"));
                            return response(info.toString());
                        },
                        date);
        JSONObject parsed = api.readSchedule("44", "18");
        check(!parsed.toString().contains("Deadline"));
        CourseTimetable table = CourseTimetable.read(parsed);
        check(table.rows.size() == 2);
        check(table.notes.size() == 1 && table.notes.get(0).equals("9/7 · Introduction"));
        CourseTimetable compact =
                CourseTimetable.cool(
                        new JSONObject()
                                .put(
                                        "syllabus_body",
                                        "<p>上課時間：二第 ３，４ 節 新505</p><p>課程時間：五6（共104）</p>"));
        check(compact.rows.size() == 2 && compact.rows.get(0).room.equals("新505"));
        check(
                compact.rows.get(0).hours().equals("10:20–12:10")
                        && compact.rows.get(1).hours().equals("13:20–14:10"));
        check(table.rows.get(0).weekday == 2 && table.rows.get(0).hours().equals("10:20–12:10"));
        check(table.rows.get(0).room.equals("新505"));
        check(table.rows.get(1).weekday == 4 && table.rows.get(1).room.equals("B2"));
        try {
            api.readSchedule("99", "18");
            throw new AssertionError();
        } catch (CoolApi.AccountChanged ok) {
        }
        AtomicInteger pages = new AtomicInteger();
        JSONObject data =
                new CoolApi(
                                url -> {
                                    if (url.endsWith("users/self/profile"))
                                        return response("{id:44}");
                                    if (url.contains("/courses?")) {
                                        JSONArray list = new JSONArray();
                                        if (url.contains("enrollment_state=active"))
                                            for (int i = 1; i <= 12; i++)
                                                list.put(
                                                        put(
                                                                put(new JSONObject(), "id", i),
                                                                "name",
                                                                "Lab"));
                                        return response(list.toString());
                                    }
                                    if (url.contains("calendar_events?")) {
                                        pages.incrementAndGet();
                                        int count = url.split("context_codes").length - 1;
                                        check(count == 10 || count == 2);
                                        return response(
                                                "[{id:34,course_id:12,title:'Lab',start_at:'2026-11-11T00:00:00Z'},"
                                                    + "{id:35,course_id:11,context_code:'course_12',start_at:'2026-11-12T00:00:00Z'}]");
                                    }
                                    return response("[]");
                                },
                                date)
                        .read("44");
        check(pages.get() == 2 && data.getJSONArray("events").length() == 1);
        JSONObject raw =
                new JSONObject(
                        "{id:'test',semester:'115-1',identifier:'AC2003',name:'Lab',class:'01',serial:'12345',"
                            + "coolUrl:'https://cool.ntu.edu.tw/courses/18',status:'Normal',"
                            + "schedules:[{weekday:5,intervals:['3','4'],classroom:{name:'新505',buildingName:'新生教學館'}}]}");
        String payload =
                "{\"page\":{\"courses\":["
                        + raw
                        + ","
                        + new JSONObject(raw.toString()).put("class", "02").put("coolUrl", "")
                        + "]}}";
        List<CourseTimetable> list =
                CatalogSchedule.parse(
                        chunk(payload.substring(0, 72)) + chunk(payload.substring(72)),
                        "115-1",
                        false);
        check(list.size() == 2 && CatalogSchedule.exact(list, "18", "", "") == list.get(0));
        check(CatalogSchedule.exact(list, "19", "", "") == null);
        CourseTimetable savedChoice =
                CatalogSchedule.remembered(CatalogSchedule.selection(list.get(0)));
        check(
                savedChoice != null
                        && savedChoice.rows.size() == 1
                        && savedChoice.rows.get(0).building.equals("新生教學館"));
        check(
                CatalogSchedule.remembered(
                                CatalogSchedule.selection(list.get(0))
                                        .replace("AC2003", "evil.com"))
                        == null);
        check(CatalogSchedule.selection(table).isEmpty());
        check(CatalogSchedule.detailUrl(list.get(0)).endsWith("115-1/AC2003/01"));
        check(CatalogSchedule.searchUrl("115-2", "計算機 &test").endsWith("%26test&s=115-2"));
        check(
                CatalogSchedule.parse(chunk("{\"course\":" + raw + "}"), "115-1", true)
                        .get(0)
                        .rows
                        .get(0)
                        .building
                        .equals("新生教學館"));
        try {
            CatalogSchedule.parse(chunk(payload), "115-2", false);
            throw new AssertionError();
        } catch (java.io.IOException ok) {
        }
        for (boolean zh : new boolean[] {true, false}) {
            TermDates academic =
                    TermDates.parse(Files.readString(Path.of("android", TermDates.asset(zh))), zh);
            ScheduleImport.Term term = new ScheduleImport.Term(academic, "115-1");
            check(
                    term.known()
                            && term.first.equals(date)
                            && term.last.equals(LocalDate.parse("2026-12-18")));
            check(term.closed.contains(LocalDate.parse("2026-11-21")));
            check(!term.closed.contains(LocalDate.parse("2026-10-16")));
            check(new ScheduleImport.Term(academic, "115-2").known());
            Board board = new Board();
            JSONObject course =
                    new JSONObject(
                            "{id:'c',code:'AC2003',teacher:'',cover:'math',title:'Lab',pinned:false}");
            board.add("courses", course);
            ScheduleImport plan =
                    new ScheduleImport(
                            board, course, list.get(0), term.first, term.last, term.closed);
            check(plan.additions.size() == 12 && plan.holidays == 3 && board.size("events") == 0);
            check(plan.apply(board) && !plan.apply(board));
            Board saved = Board.read(board.json(true), true);
            check(
                    saved.size("events") == 12
                            && saved.on("events", LocalDate.parse("2026-09-25")).isEmpty());
            JSONObject changed = saved.rows("events", "c").get(0);
            changed.put("start", "2026-09-11T09:10");
            ScheduleImport again =
                    new ScheduleImport(
                            saved, course, list.get(0), term.first, term.last, term.closed);
            check(again.duplicates == 12 && again.additions.isEmpty());
            Board weekly = new Board();
            weekly.add(
                    "events",
                    copy(changed)
                            .put("weeklyUntil", "2026-12-18")
                            .put("start", "2026-09-11T10:20"));
            check(
                    new ScheduleImport(
                                    weekly, course, list.get(0), term.first, term.last, term.closed)
                            .additions.isEmpty());
        }
        HomeLayout home = new HomeLayout("", "", "", true);
        check(home.mailRows == 3 && home.taskRows == 5);
        home.rows(HomeLayout.Section.MAIL, 500);
        home.rows(HomeLayout.Section.TASKS, 0);
        check(home.mailRows == 30 && home.taskRows == 1);
        check(
                NavLayout.adjacent(new NavLayout("tasks,home,grades", "").items, "home", -1)
                        .equals("tasks"));
        check(
                NavLayout.adjacent(new NavLayout("tasks,home,grades", "").items, "grades", 1)
                        .isEmpty());
        Board b = new Board();
        for (int i = 0; i < 5; i++)
            b.add(
                    "tasks",
                    new JSONObject()
                            .put("courseId", "c")
                            .put("id", "" + i)
                            .put("due", i == 4 ? "" : "2026-12-0" + (i + 1) + "T09:00")
                            .put("done", i >= 2));
        check(str(b.rows("tasks", "c").get(0), "id").equals("0"));
        check(str(b.rows("tasks", "c").get(2), "id").equals("3"));
        check(str(b.rows("tasks", "c").get(4), "id").equals("4"));
        System.out.println(
                "PASS  Course meetings, sections, scoped COOL dates, holidays, confirmed imports,"
                        + " course ordering, swipe and Home limits");
    }
}
