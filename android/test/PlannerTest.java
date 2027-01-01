package app.ntucool.companion;

import static app.ntucool.companion.Board.*;

import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.LocalDateTime;

public class PlannerTest {
    static final LocalDate TODAY = LocalDate.parse("2026-12-30");

    static String field(String value) {
        return "BEGIN:VCALENDAR\nVERSION:2.0\n" + value + "\nEND:VCALENDAR\n";
    }

    static void require(boolean b) {
        if (!b) throw new AssertionError();
    }

    static void equal(Object a, Object b) {
        if (!a.equals(b)) throw new AssertionError(a + " != " + b);
    }

    static void invalid(String raw) {
        try {
            Board.read(raw, true);
            throw new AssertionError("Invalid backup accepted");
        } catch (JSONException expected) {
        }
    }

    private static String order(java.util.List<JSONObject> tasks) {
        StringBuilder ids = new StringBuilder();
        for (JSONObject task : tasks) ids.append(str(task, "id"));
        return ids.toString();
    }

    private static void taskOrder() throws Exception {
        Board board = new Board();
        for (String task :
                new String[] {
                    "{id:'x',courseId:'cs',title:'Undated'}",
                    "{id:'c',courseId:'cs',due:'2026-12-30T12:00'}",
                    "{id:'d',courseId:'cs',due:'2026-12-30T11:40',done:true}",
                    "{id:'a',courseId:'cs',due:'2026-12-30T10:02'}",
                    "{id:'b',courseId:'ma',due:'2026-12-30T11:59'}",
                    "{id:'n',courseId:'cs',due:'2027-01-06T00:00'}",
                    "{id:'z',courseId:'cs',title:'Zero',due:'2026-12-30T11:40',done:true}"
                }) board.add("tasks", new JSONObject(task));
        LocalDateTime noon = TODAY.atTime(12, 0);
        equal(order(board.tasks("all", "", noon, false)), "adzbcnx");
        equal(order(board.tasks("all", "", noon, true)), "ncbdzax");
        equal(order(board.tasks("past", "", noon, true)), "bdza");
        equal(order(board.tasks("past", "cs", noon, false)), "adz");
        equal(order(board.tasks("late", "", noon, true)), "ba");
        equal(order(board.tasks("open", "", noon, true)), "ncbax");
        equal(order(board.tasks("done", "", noon, true)), "dz");
        equal(order(board.tasks("soon", "", noon, false)), "c");
        equal(order(board.rows("tasks", null)), "abcnxdz");
        equal(order(board.list("tasks")), "xcdabnz");
    }

    private static void calendarTasks() throws Exception {
        Board board = new Board();
        for (String task :
                new String[] {
                    "{id:'a',courseId:'cs',due:'2026-12-30T11:00'}",
                    "{id:'b',courseId:'cs',due:'2026-12-30T19:00',done:true}",
                    "{id:'c',courseId:'math',due:'2026-12-30T20:00'}",
                    "{id:'d',courseId:'cs'}"
                }) board.add("tasks", new JSONObject(task));
        for (String event :
                new String[] {
                    "{id:'x',courseId:'cs',start:'2026-12-30T15:00',end:'2026-12-31T00:00'}",
                    "{id:'y',courseId:'math',start:'2026-12-16T23:00',end:'2026-12-17T10:00',weeklyUntil:'2027-01-13'}",
                    "{id:'z',courseId:'cs',start:'2026-01-01T09:00',end:'2026-01-01T10:00',weeklyUntil:'2027-01-26'}",
                    "{id:'q',start:'2026-12-27T12:00',end:'2026-12-29T10:00'}",
                    "{id:'r',start:'2026-11-25T12:00',end:'2026-12-13T10:00',weeklyUntil:'2026-12-28'}"
                }) board.add("events", new JSONObject(event));
        LocalDateTime now = TODAY.atTime(12, 0);
        TaskCalendar week = new TaskCalendar(board, TODAY, false, "", now);
        equal(1, week.weeks);
        TaskCalendar fortnight = new TaskCalendar(board, TODAY, 2, "", now);
        equal(2, fortnight.weeks);
        equal(week.first, fortnight.first);
        require(
                fortnight.get(week.first.plusDays(13)) != null
                        && fortnight.get(week.first.plusDays(14)) == null);
        equal(LocalDate.parse("2026-12-28"), week.first);
        equal(3, week.get(TODAY).count());
        equal(2, week.get(TODAY).open);
        require(week.get(TODAY).overdue);
        require(!new TaskCalendar(board, TODAY, false, "math", now).get(TODAY).overdue);
        for (String course : new String[] {"", "math", "cs"}) {
            for (int m = -2; m < 3; m++) {
                TaskCalendar month =
                        new TaskCalendar(board, TODAY.plusMonths(m), true, course, now);
                require(month.weeks >= 4 && month.weeks <= 6);
                for (int i = 0; i < month.weeks * 7; i++) {
                    LocalDate day = month.first.plusDays(i);
                    equal(
                            TaskCalendar.on(board, "events", day, course).size(),
                            month.get(day).events);
                    equal(
                            TaskCalendar.on(board, "tasks", day, course).size(),
                            month.get(day).count());
                }
            }
        }
        put(board.find("tasks", "a"), "due", "2027-01-01T10:00");
        week = new TaskCalendar(board, TODAY, false, "cs", now);
        equal(1, week.get(TODAY).count());
        equal(1, week.get(TODAY).done);
        equal(1, week.get(TODAY.plusDays(2)).open);
        require(!week.get(TODAY).overdue);
        equal(2, board.tasks("open", "cs", now, false).size());
        JSONObject course = new JSONObject("{title:'Data Structures',titleZh:'資料結構',code:'CS101'}");
        equal("資料結構", courseTitle(course, true));
        equal("Data Structures", courseTitle(course, false));
        equal("資料結構", displayTitle("資料結構 ／ Data Structures", true));
        equal("Data Structures", displayTitle("資料結構 / Data Structures", false));
        equal("Input/Output", displayTitle("Input/Output", false));
        equal("Biology", displayTitle("Biology / Biology", true));
        equal("CS101", courseTitle(new JSONObject("{code:'CS101'}"), true));
        System.out.println(
                "PASS  task counts, course filters, event occurrences, updated dates and localized"
                        + " grade titles");
    }

    private static void cardOrder(Board sample) throws Exception {
        Board cards = new Board();
        for (JSONObject course : sample.list("courses")) cards.add("courses", copy(course));
        String before = order(cards.courseCards());
        require(!cards.customCourseOrder());
        require(!cards.moveCourse("invalid", 0) && !cards.moveCourse("ds", -1));
        require(cards.moveCourse("ux", 0));
        equal(str(cards.courseCards().get(0), "id"), "ux");
        require(!cards.find("courses", "ux").getBoolean("pinned"));
        equal(str(cards.rows("courses", null).get(0), "id"), "ds");
        String moved = order(cards.courseCards());
        Board reopened = Board.read(cards.json(false), false);
        equal(order(reopened.courseCards()), moved);
        equal(order(Board.read(cards.json(true), true).courseCards()), moved);
        reopened.add("courses", new JSONObject("{id:'new',pinned:true}"));
        equal(order(reopened.courseCards()), moved + "new");
        reopened.remove("courses", "new");
        reopened.resetCourseOrder();
        equal(order(reopened.courseCards()), before);
        require(!reopened.customCourseOrder());
    }

    private static void undatedImport() throws Exception {
        String row = "BEGIN:VTODO\nUID:open\nSUMMARY:Read handout [CS]\nEND:VTODO";
        PlannerCalendar file =
                new PlannerCalendar(
                        field(
                                row
                                        + "\n"
                                        + "BEGIN:VEVENT\n"
                                        + "UID:broken\n"
                                        + "SUMMARY:Bad event\n"
                                        + "END:VEVENT\n"
                                        + "BEGIN:VTODO\n"
                                        + "UID:repeat\n"
                                        + "SUMMARY:Read\n"
                                        + "RRULE:FREQ=DAILY\n"
                                        + "END:VTODO\n"
                                        + "BEGIN:VTODO\n"
                                        + "UID:forced\n"
                                        + "SUMMARY:Bad\n"
                                        + "X-COOL-KIND:EVENT\n"
                                        + "END:VTODO\n"
                                        + "BEGIN:VTODO\n"
                                        + "UID:cancelled\n"
                                        + "SUMMARY:Skip\n"
                                        + "STATUS:CANCELLED\n"
                                        + "END:VTODO"),
                        TODAY);
        equal(file.skipped, 4);
        equal(file.data.size("tasks"), 1);
        equal(file.data.size("events"), 0);
        JSONObject item = file.data.find("tasks", "ics:open");
        equal(str(item, "due"), "");
        require(!PlannerCalendar.export(file.data, false).contains("Read handout"));
        String todos = PlannerCalendar.export(file.data, false, true);
        require(todos.contains("BEGIN:VTODO") && !todos.contains("DTSTART"));
        Board roundTrip = new PlannerCalendar(todos, TODAY).data;
        equal(str(roundTrip.find("tasks", "ics:open"), "title"), str(item, "title"));
        equal(roundTrip.size("tasks"), 1);
        planDue(item, "2027-01-04T18:30");
        Board edited = Board.read(file.data.json(true), true);
        JSONObject saved = edited.find("tasks", "ics:open");
        require(saved.has("sourceDue"));
        equal(originalDue(saved), "");
        String withDate =
                row.replace("END:VTODO", "DUE;TZID=America/New_York:20270103T110000\nEND:VTODO");
        Board revised = edited.merge(new PlannerCalendar(field(withDate), TODAY).data);
        JSONObject current = revised.find("tasks", "ics:open");
        equal(str(current, "due"), "2027-01-04T18:30");
        equal(originalDue(current), "2027-01-04T00:00");
        planDue(current, originalDue(current));
        equal(
                str(
                        revised.merge(new PlannerCalendar(field(row), TODAY).data)
                                .find("tasks", "ics:open"),
                        "due"),
                "");
    }

    static void home() {
        HomeLayout layout = new HomeLayout("DATE,MAIL,DATE,ignored", "", "", true);
        require(
                layout.order.size() == HomeLayout.Section.values().length
                        && layout.links.isEmpty()
                        && layout.hidden.contains(HomeLayout.Section.SHORTCUTS));
        layout.assign(0, "NEWS");
        layout.assign(1, "site.ntu429");
        layout.assign(2, "EVENT");
        layout.assign(3, "MAIL");
        HomeLayout.move(layout.order, 1, 0);
        HomeLayout.move(layout.links, 2, 0);
        equal("EVENT,NEWS,site.ntu429", String.join(",", layout.links));
        HomeLayout restored =
                new HomeLayout(
                        HomeLayout.encode(layout.order),
                        "",
                        "site.ntu429,site.ntu429,site.invalid,MAIL,GRADES,EVENT",
                        false);
        equal(HomeLayout.Section.MAIL, restored.order.get(0));
        equal(3, restored.links.size());
        require(restored.hidden.contains(HomeLayout.Section.MAIL));
        restored.assign(0, "GRADES");
        equal("GRADES,MAIL,site.ntu429", String.join(",", restored.links));
        restored.rename("site.ntu429", "  Register 2  ");
        equal("Register 2", restored.names.get("site.ntu429"));
        restored.rename("not-in-list", "other");
        equal(1, restored.names.size());
        restored.assign(1, "site.ntu429");
        equal("Register 2", restored.names.get(restored.links.get(1)));
        for (int i = 0; i < 3; i++) restored.assign(0, "");
        require(restored.names.isEmpty());
        require(restored.hidden.contains(HomeLayout.Section.SHORTCUTS));
    }

    static void academic(String path) throws Exception {
        for (boolean zh : new boolean[] {false, true}) {
            String sample = Files.readString(Paths.get(path, "mobile", TermDates.asset(zh)));
            TermDates stored = TermDates.parse(sample, zh);
            equal(sample, stored.save());
            equal(2026, stored.edition.year);
            equal(147, stored.entries.size());
            equal(LocalDate.parse("2026-09-08"), stored.edition.correction);
            require(!stored.on(LocalDate.parse("2027-01-01")).isEmpty());
            String file = "https://www.aca.ntu.edu.tw/WebUPD/aca/calendar/115.xlsx";
            String label = zh ? "115學年度行事曆" : "2026-2027 Academic Calendar";
            String mark = zh ? "115年9月8日更正" : "Correction on September 8, 2026";
            String fixture =
                    "<ul><li>" + label + "<a href='" + file + "'>xls</a>[" + mark + "]</li></ul>";
            int[] requests = {0};
            require(
                    TermDates.update(
                                    stored,
                                    zh,
                                    url -> {
                                        requests[0]++;
                                        return fixture.getBytes(StandardCharsets.UTF_8);
                                    })
                            == stored);
            equal(1, requests[0]);
            require(
                    !TermDates.validWorkbook(
                            file.replace("www.aca.ntu.edu.tw", "www.aca.ntu.edu.tw.example")));
            String newer = fixture.replace("8日", "9日").replace("8, 2026", "9, 2026");
            requests[0] = 0;
            try {
                TermDates.update(
                        stored,
                        zh,
                        url -> {
                            requests[0]++;
                            return newer.getBytes(StandardCharsets.UTF_8);
                        });
                throw new AssertionError();
            } catch (java.io.IOException expected) {
                equal(2, requests[0]);
            }
            equal(sample, stored.save());
            String nextLabel = zh ? "116學年度行事曆" : "2027-2028 Academic Calendar";
            String fresh =
                    "<ul><li>"
                            + nextLabel
                            + "<a href='notes.pdf'>PDF</a><a href='"
                            + file
                            + "'>xlsx</a></li></ul>";
            TermDates.Edition edition = TermDates.latest(fixture + fresh, zh);
            require(
                    edition.year == 2027
                            && edition.correction == null
                            && edition.newer(stored.edition));
            String nextYear =
                    sample.replace("2027-", "2028-")
                            .replace("2026-", "2027-")
                            .replace("2026	2027-09-08", "2027	-");
            TermDates overlap = TermDates.parse(nextYear, zh).withPrior(stored);
            equal(294, overlap.all().size());
            require(overlap.start().equals(stored.first()));
            require(!overlap.on(LocalDate.parse("2027-01-01")).isEmpty());
            require(!overlap.on(LocalDate.parse("2028-01-01")).isEmpty());
            require(
                    TermDates.update(overlap, zh, url -> fresh.getBytes(StandardCharsets.UTF_8))
                            == overlap);
            equal(nextYear, overlap.save());
        }
        System.out.println(
                "PASS  native calendar editions, unchanged revision, invalid replacement, Home"
                    + " preferences");
    }

    public static void main(String[] args) throws Exception {
        home();
        academic(args[1]);
        taskOrder();
        calendarTasks();
        undatedImport();
        String calendar =
                field(
                        "BEGIN:VEVENT\n"
                                + "SUMMARY:HW 1\\, part A [CSIE 1212]\n"
                                + "DTSTART:20261231T160000Z\n"
                                + "DESCRIPTION:第一行\\n"
                                + "第二行\n"
                                + "UID:assignment-908\n"
                                + "URL:https://cool.ntu.edu.tw/courses/123/assignments/908\n"
                                + "END:VEVENT\n"
                                + "BEGIN:VEVENT\n"
                                + "SUMMARY:Lab [CSIE 1212]\n"
                                + "UID:event-543\n"
                                + "DTSTART;TZID=Asia/Taipei:20261230T131000\n"
                                + "DTEND;TZID=Asia/Taipei:20261230T150000\n"
                                + "RRULE:FREQ=WEEKLY;COUNT=4\n"
                                + "EXDATE;TZID=Asia/Taipei:20270106T131000\n"
                                + "LOCATION:Building A\\, room 100\n"
                                + "END:VEVENT\n"
                                + "BEGIN:VTODO\n"
                                + "UID:meeting\n"
                                + "SUMMARY:Write reflection\n"
                                + "DUE;VALUE=DATE:20270109\n"
                                + "URL:https://example.org\n"
                                + "END:VTODO");
        PlannerCalendar parse = new PlannerCalendar(calendar, TODAY);
        Board imported = parse.data;
        equal(parse.skipped, 0);
        equal(imported.size("courses"), 1);
        equal(imported.size("tasks"), 2);
        equal(imported.size("events"), 3);
        JSONObject task = imported.find("tasks", "ics:assignment-908");
        equal(str(task, "title"), "HW 1, part A");
        equal(str(task, "body"), "第一行\n第二行");
        equal(str(task, "due"), "2027-01-01T00:00");
        equal(str(imported.find("tasks", "ics:meeting"), "due"), "2027-01-09T23:59");
        equal(str(imported.find("tasks", "ics:meeting"), "url"), "");
        equal(str(imported.list("events").get(1), "room"), "Building A, room 100");
        equal(str(imported.list("events").get(1), "start"), "2027-01-13T13:10");
        equal(str(imported.list("events").get(1), "end"), "2027-01-13T15:00");
        equal(str(imported.course(task), "url"), "https://cool.ntu.edu.tw/courses/123");
        put(task, "done", true);
        put(task, "memo", "Private test");
        String refreshed = calendar.replace("20261231T160000Z", "20261231T151000Z");
        Board updated = imported.merge(new PlannerCalendar(refreshed, TODAY).data);
        equal(updated.size("tasks"), 2);
        Board dated = Board.read(updated.json(false), false);
        planDue(dated.find("tasks", "ics:assignment-908"), "2026-12-25T12:34");
        JSONObject reimported = dated.merge(imported).find("tasks", "ics:assignment-908");
        equal(str(reimported, "due"), "2026-12-25T12:34");
        equal(originalDue(reimported), str(task, "due"));
        JSONObject restoredDate =
                Board.read(dated.json(true), true).find("tasks", "ics:assignment-908");
        equal(originalDue(restoredDate), "2026-12-31T23:10");
        equal(str(restoredDate, "due"), "2026-12-25T12:34");
        equal(updated.size("courses"), 1);
        equal(str(updated.find("tasks", "ics:assignment-908"), "due"), "2026-12-31T23:10");
        require(updated.find("tasks", "ics:assignment-908").optBoolean("done"));
        String backup = updated.json(true);
        equal(
                str(Board.read(backup, true).find("tasks", "ics:assignment-908"), "memo"),
                "Private test");
        invalid(backup.replace("ntu-cool-personal-v1", "other"));
        invalid(backup.replace("cool.ntu.edu.tw", "cool.ntu.edu.tw.invalid"));
        invalid(backup.replace("2027-01-09", "2027-02-30"));
        invalid("[[[[[[[[{}]]]]]]]]");
        invalid("{}");
        equal(link(PORTAL + ".test/"), "");
        equal(link(PORTAL + "@example.com"), "");
        equal(link("javascript:alert(1)"), "");
        equal(courseUrl(PORTAL + "/courses/15/assignments/1"), PORTAL + "/courses/15");
        String shared = PlannerCalendar.export(updated, false);
        require(!shared.contains("Private test"));
        equal(new PlannerCalendar(shared, TODAY).data.size("tasks"), 2);
        PlannerCalendar zone =
                new PlannerCalendar(
                        field(
                                "BEGIN:VEVENT\n"
                                        + "UID:abroad\n"
                                        + "SUMMARY:Class\n"
                                        + "DTSTART;TZID=America/New_York:20261230T110000\n"
                                        + "END:VEVENT\n"
                                        + "BEGIN:VEVENT\n"
                                        + "UID:skip\n"
                                        + "SUMMARY:No\n"
                                        + "DTSTART:20261229T130000\n"
                                        + "RRULE:FREQ=SECONDLY;COUNT=100\n"
                                        + "END:VEVENT"),
                        TODAY);
        equal(zone.skipped, 1);
        equal(str(zone.data.list("events").get(0), "start"), "2026-12-31T00:00");
        Board holiday =
                new PlannerCalendar(
                                field(
                                        "BEGIN:VEVENT\n"
                                                + "UID:break\n"
                                                + "SUMMARY:Break\n"
                                                + "DTSTART;VALUE=DATE:20261231\n"
                                                + "DTEND;VALUE=DATE:20270103\n"
                                                + "END:VEVENT"),
                                TODAY)
                        .data;
        equal(holiday.on("events", LocalDate.parse("2027-01-02")).size(), 1);
        equal(holiday.on("events", LocalDate.parse("2027-01-03")).size(), 0);
        equal(
                str(
                        new PlannerCalendar(PlannerCalendar.export(holiday, false), TODAY)
                                .data
                                .list("events")
                                .get(0),
                        "end"),
                "2027-01-03T00:00");
        String raw = new String(Files.readAllBytes(Paths.get(args[0])), StandardCharsets.UTF_8);
        Board sample = Board.demo(raw, LocalDateTime.of(2026, 12, 30, 10, 23));
        cardOrder(sample);
        require(GradeStats.distribution(Board.read(raw, false).find("grades", "g1")) == null);
        equal(GradeStats.distribution(sample.find("grades", "g1")).getDouble("mean"), 82.5);
        equal(GradeStats.distribution(sample.find("grades", "g3")).getDouble("mean"), 40.2);
        require(GradeStats.distribution(sample.find("grades", "g2")) == null);
        equal(GradeStats.of(sample.rows("grades", "ds")).earned, 188.0);
        equal(sample.on("events", TODAY).size(), 2);
        equal(sample.on("tasks", TODAY).size(), 1);
        equal(str(sample.find("announcements", "post1"), "posted"), "2026-12-30T08:46");
        JSONObject demo = sample.list("tasks").get(0);
        String due = str(demo, "due");
        planDue(demo, "2027-01-03T17:15");
        planDue(demo, "2027-01-04T08:45");
        equal(originalDue(demo), due);
        equal(sample.on("tasks", TODAY).size(), 0);
        JSONObject restored = Board.read(sample.json(false), false).find("tasks", str(demo, "id"));
        equal(str(restored, "due"), "2027-01-04T08:45");
        equal(originalDue(restored), due);
        planDue(demo, originalDue(demo));
        require(!demo.has("sourceDue"));
        String chinese = String.join("", java.util.Collections.nCopies(17, "中文，測試;"));
        put(demo, "titleZh", chinese);
        put(demo, "memo", "Private test");
        String agenda = PlannerCalendar.export(sample, true, true);
        Board open = new PlannerCalendar(agenda, TODAY).data;
        equal(open.size("events"), 0);
        equal(open.size("tasks"), sample.tasks("open", "", TODAY.atStartOfDay(), false).size());
        require(!agenda.contains("Private test"));
        String exported = PlannerCalendar.export(sample, true);
        for (String line : exported.split("\r\n"))
            require(line.getBytes(StandardCharsets.UTF_8).length <= 75);
        require(!exported.contains("Private test"));
        Board round = new PlannerCalendar(exported, TODAY).data;
        equal(round.size("tasks"), 7);
        equal(round.size("courses"), 6);
        equal(round.size("events"), 72);
        equal(str(round.list("tasks").get(0), "title"), chinese);
        updated.remove("courses", "ics-course-123");
        equal(updated.size("courses"), 0);
        equal(updated.size("events"), 0);
        equal(updated.size("tasks"), 1);
        if (args.length > 1) {
            // Have the web reader exercise the optional grade metadata as well.
            Board web = Board.read(backup, true);
            JSONObject course = web.list("courses").get(0);
            put(course, "currentScore", 90);
            put(course, "cardPosition", 0);
            planDue(web.find("tasks", "ics:meeting"), "2027-01-04T11:15");
            put(web.list("tasks").get(0), "pointsPossible", 100);
            web.add(
                    "grades",
                    copy(sample.find("grades", "g1"))
                            .put("courseId", str(course, "id"))
                            .put("omitted", true)
                            .put("importDate", true));
            Files.write(
                    Paths.get(args[1], "native.json"),
                    web.json(true).getBytes(StandardCharsets.UTF_8));
            Files.write(Paths.get(args[1], "native.ics"), shared.getBytes(StandardCharsets.UTF_8));
        }
        System.out.println(
                "Passed native task sorting, calendar, course, demo, privacy, backup and merge"
                        + " checks.");
    }
}
