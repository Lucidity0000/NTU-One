package app.ntucool.companion;

import static app.ntucool.companion.Board.*;

import org.json.JSONObject;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Counts and day lists are projections of the same board, never copies of a task. */
final class TaskCalendar {
    static final class Day {
        int open, done, events, university;
        boolean overdue;

        int count() {
            return open + done;
        }
    }

    final LocalDate first;
    final int weeks;
    private final Map<String, Day> days = new HashMap<>();

    TaskCalendar(Board board, LocalDate anchor, boolean month, String course, LocalDateTime now) {
        this(board, anchor, month ? 0 : 1, course, now);
    }

    TaskCalendar(Board board, LocalDate anchor, int span, String course, LocalDateTime now) {
        boolean month = span == 0;
        LocalDate start = month ? anchor.withDayOfMonth(1) : anchor;
        first = start.minusDays(start.getDayOfWeek().getValue() - 1);
        weeks =
                month
                        ? (int) ((ChronoUnit.DAYS.between(first, start.plusMonths(1)) + 6) / 7)
                        : span == 2 ? 2 : 1;
        LocalDate until = first.plusWeeks(weeks);
        for (LocalDate d = first; d.isBefore(until); d = d.plusDays(1))
            days.put(d.toString(), new Day());
        String time = minute(now);
        for (JSONObject task : board.tables.get("tasks").values()) {
            if (!matches(task, course)) continue;
            String due = str(task, "due");
            Day cell = days.get(day(due));
            if (cell == null) continue;
            if (task.optBoolean("done")) cell.done++;
            else {
                cell.open++;
                cell.overdue |= due.compareTo(time) < 0;
            }
        }
        String to = until.toString(), from = first.toString();
        for (JSONObject event : board.tables.get("events").values()) {
            if (!matches(event, course)) continue;
            String begins = day(str(event, "start")), ends = day(str(event, "end"));
            boolean weekly = !str(event, "weeklyUntil").isEmpty();
            if (begins.compareTo(to) >= 0 || !weekly && ends.compareTo(from) < 0) continue;
            LocalDate startDay = LocalDate.parse(begins), endDay = LocalDate.parse(ends);
            if (weekly) {
                long offset = Math.max(0, ChronoUnit.WEEKS.between(endDay, first));
                startDay = startDay.plusWeeks(offset);
                endDay = endDay.plusWeeks(offset);
            }
            // An event ending at midnight does not occupy the following day.
            if (str(event, "end").endsWith("T00:00") && endDay.isAfter(startDay))
                endDay = endDay.minusDays(1);
            LocalDate last = weekly ? LocalDate.parse(str(event, "weeklyUntil")) : startDay;
            LocalDate covered = first;
            while (!startDay.isAfter(last) && startDay.isBefore(until)) {
                if (covered.isBefore(startDay)) covered = startDay;
                while (!covered.isAfter(endDay) && covered.isBefore(until)) {
                    get(covered).events++;
                    covered = covered.plusDays(1);
                }
                if (!weekly || !covered.isBefore(until)) break;
                startDay = startDay.plusWeeks(1);
                endDay = endDay.plusWeeks(1);
            }
        }
    }

    Day get(LocalDate date) {
        return days.get(date.toString());
    }

    private static boolean matches(JSONObject item, String course) {
        return course.isEmpty() || course.equals(str(item, "courseId"));
    }

    static List<JSONObject> on(Board board, String table, LocalDate date, String course) {
        List<JSONObject> items = board.on(table, date);
        if (!course.isEmpty()) items.removeIf(item -> !matches(item, course));
        return items;
    }
}
