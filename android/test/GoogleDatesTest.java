package app.ntucool.companion;

import static app.ntucool.companion.GoogleDates.*;

import org.json.JSONObject;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

public final class GoogleDatesTest {
    private static void expect(boolean valid) {
        if (!valid) throw new AssertionError();
    }

    private static long epoch(String utc) {
        return Instant.parse(utc).toEpochMilli();
    }

    public static void main(String[] args) throws Exception {
        LocalDate day = LocalDate.parse("2026-09-01");
        Board board = new Board();
        board.add(
                "tasks",
                new JSONObject(
                        "{id:'t',title:'Essay',titleZh:'作文',body:'Do not"
                            + " send',url:'private',due:'2026-09-01T00:05'}"));
        board.add("tasks", new JSONObject("{id:'old',title:'Done',due:'2026-08-31T23:59'}"));
        board.add("tasks", new JSONObject("{id:'undated',title:'Later',due:''}"));
        board.add("tasks", new JSONObject("{id:'far',title:'Next year',due:'2027-09-01T09:00'}"));
        board.add(
                "events",
                new JSONObject(
                        "{id:'class',title:'Strings',start:'2026-08-31T10:10',end:'2026-08-31T11:00',weeklyUntil:'2027-01-01'}"));
        board.add(
                "events",
                new JSONObject(
                        "{id:'old',title:'Expired',start:'2026-03-03T12:00',end:'2026-03-03T13:00',weeklyUntil:'2026-06-12'}"));
        board.add(
                "events",
                new JSONObject(
                        "{id:'trip',title:'Trip',start:'2026-09-01T00:00',end:'2026-09-03T00:00',allDay:true}"));
        Map<String, Entry> out = outgoing(board, null, day, EVENTS | TASKS, false);
        expect(out.size() == 3);
        Entry task = out.get(id("task:t")),
                trip = out.get(id("event:trip")),
                weekly = out.get(id("event:class"));
        expect(
                task.title.equals("Due · Essay")
                        && task.start == epoch("2026-08-31T16:05:00Z")
                        && task.time(day, false).equals("00:05–00:20"));
        expect(weekly.rule.equals("FREQ=WEEKLY;UNTIL=20270101T155959Z"));
        expect(weekly.end - weekly.start == 50 * 60000L);
        expect(
                trip.allDay
                        && trip.start == epoch("2026-09-01T00:00:00Z")
                        && trip.end == epoch("2026-09-03T00:00:00Z"));
        expect(outgoing(board, null, day, 0, true).isEmpty());
        expect(outgoing(board, null, day, EVENTS, false).size() == 2);
        TermDates campus =
                TermDates.parse(Files.readString(Paths.get("android/academic-en.tsv")), false);
        Map<String, Entry> school = outgoing(board, campus, day, UNIVERSITY, false);
        expect(
                school.size() > 95
                        && school.values().stream()
                                .allMatch(e -> e.allDay && e.title.startsWith("NTU · ")));
        Entry night =
                new Entry(
                        "Lab",
                        epoch("2026-09-01T15:00:00Z"),
                        epoch("2026-09-01T17:00:00Z"),
                        false,
                        "");
        Map<LocalDate, List<Entry>> shown =
                incoming(Arrays.asList(task, night, trip, weekly), day, 14, day);
        expect(shown.size() == 2 && shown.get(day).equals(Arrays.asList(trip, task, night)));
        expect(shown.get(day.plusDays(1)).equals(Arrays.asList(trip, night)));
        expect(night.time(day, false).equals("23:00–24:00"));
        expect(night.time(day.plusDays(1), false).equals("00:00–01:00"));
        expect(incoming(Arrays.asList(night), day.minusYears(1), 42, day).size() == 1);
        expect(action(task, null, "", day) == Action.CREATE);
        expect(action(task, task, task.stamp(), day) == Action.KEEP);
        expect(action(null, task, task.stamp(), day) == Action.REMOVE);
        expect(action(null, task, task.stamp(), day.plusDays(1)) == Action.KEEP);
        Board.put(board.find("tasks", "t"), "done", true);
        Board.put(board.find("tasks", "t"), "due", "2026-09-03T16:20");
        Entry changed = outgoing(board, null, day, TASKS, true).get(id("task:t"));
        expect(changed.title.equals("✓ 到期 · 作文") && changed.start == epoch("2026-09-03T08:20:00Z"));
        expect(action(changed, task, task.stamp(), day) == Action.UPDATE);
        expect(action(changed, night, task.stamp(), day) == Action.CONFLICT);
        expect(action(null, night, "", day) == Action.CONFLICT);
        expect(action(changed, null, task.stamp(), day) == Action.CONFLICT);
        System.out.println(
                "Google dates · outgoing opt-in, privacy, updates, external edits, deletions,"
                    + " all-day, recurrence and incoming overlays passed");
    }
}
