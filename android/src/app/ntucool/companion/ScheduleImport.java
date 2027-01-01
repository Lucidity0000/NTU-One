package app.ntucool.companion;

import static app.ntucool.companion.Board.*;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.Month;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A proposal is inert until the student accepts it. One local event per meeting allows exceptions.
 */
final class ScheduleImport {
    private static final Pattern END_ZH = Pattern.compile("至(\\d{1,2})月(\\d{1,2})日");
    private static final Pattern END_EN = Pattern.compile("(?i)ends? on ([A-Za-z]+) (\\d{1,2})");

    static final class Term {
        LocalDate first, last;
        final Set<LocalDate> closed = new HashSet<>();

        Term(TermDates data, String semester) {
            if (data == null || !semester.matches("1\\d\\d-[12]")) return;
            for (TermDates.Item row : data.all()) {
                if (!semester.equals(CourseTimetable.semester(row.day))) continue;
                String name = row.name.toLowerCase(Locale.ROOT);
                if (name.endsWith("上課開始") || name.contains("semester classes begin"))
                    first = row.day;
                if (name.endsWith("上課結束") || name.contains("semester classes end")) last = row.day;
                if (name.contains("放假日")
                        || name.contains("補假")
                        || name.contains("(holiday)")
                        || name.contains("停課")
                        || name.contains("no classes")
                        || name.contains("classes suspended")) {
                    closed.add(row.day);
                    Matcher tw = END_ZH.matcher(name), en = END_EN.matcher(name);
                    LocalDate end = row.day;
                    try {
                        if (tw.find())
                            end =
                                    LocalDate.of(
                                            row.day.getYear(),
                                            Integer.parseInt(tw.group(1)),
                                            Integer.parseInt(tw.group(2)));
                        else if (en.find())
                            end =
                                    LocalDate.of(
                                            row.day.getYear(),
                                            Month.valueOf(en.group(1).toUpperCase(Locale.ROOT)),
                                            Integer.parseInt(en.group(2)));
                    } catch (IllegalArgumentException | java.time.DateTimeException ignored) {
                        // Never infer more days than an unambiguous closure states.
                    }
                    if (end.isBefore(row.day.plusDays(14)))
                        for (LocalDate day = row.day.plusDays(1);
                                !day.isAfter(end);
                                day = day.plusDays(1)) closed.add(day);
                }
            }
        }

        boolean known() {
            return valid(first, last);
        }
    }

    static boolean valid(LocalDate first, LocalDate last) {
        return first != null
                && last != null
                && first.getYear() >= 1900
                && last.getYear() <= 2200
                && !last.isBefore(first)
                && ChronoUnit.DAYS.between(first, last) < 185;
    }

    final List<JSONObject> additions = new ArrayList<>();
    int duplicates, holidays;
    private final String id;

    ScheduleImport(
            Board board,
            JSONObject course,
            CourseTimetable timetable,
            LocalDate first,
            LocalDate last,
            Set<LocalDate> closed) {
        id = str(course, "id");
        if (id.isEmpty() || !valid(first, last) || timetable.limited || timetable.rows.isEmpty())
            return;
        List<JSONObject> existing = board.rows("events", id);
        Set<String> seen = new HashSet<>();
        List<JSONObject> repeating = new ArrayList<>();
        for (JSONObject event : existing) {
            seen.add(str(event, "start") + "/" + str(event, "end"));
            seen.add(str(event, "meetingSlot"));
            if (!str(event, "weeklyUntil").isEmpty()) repeating.add(event);
        }
        for (LocalDate date = first; !date.isAfter(last); date = date.plusDays(1)) {
            for (CourseTimetable.Meeting row : timetable.rows) {
                if (date.getDayOfWeek().getValue() != row.weekday) continue;
                if (closed.contains(date)) {
                    holidays++;
                    continue;
                }
                String from = minute(date.atTime(row.start)), to = minute(date.atTime(row.end));
                String slot = from + "/" + to;
                boolean skip = !seen.add(slot);
                for (JSONObject event : repeating) {
                    if (from.equals(occurs(event, date))
                            && clock(str(event, "end")).equals(clock(to))) {
                        skip = true;
                        break;
                    }
                }
                if (skip) {
                    duplicates++;
                    continue;
                }
                JSONObject event = copy(null);
                put(event, "source", "local");
                put(event, "courseId", id);
                put(event, "title", courseTitle(course, false));
                if (!courseTitle(course, true).equals(courseTitle(course, false)))
                    put(event, "titleZh", courseTitle(course, true));
                put(event, "start", from);
                put(event, "end", to);
                put(event, "room", row.room);
                put(
                        event,
                        "body",
                        ((timetable.catalog ? "NTU Course" : "NTU COOL")
                                        + "  "
                                        + timetable.semester
                                        + "  "
                                        + timetable.code
                                        + (timetable.section.isEmpty()
                                                ? ""
                                                : " / " + timetable.section))
                                .trim());
                put(event, "meetingSlot", slot);
                additions.add(event);
            }
        }
    }

    boolean matches(ScheduleImport other) {
        if (!id.equals(other.id) || additions.size() != other.additions.size()) return false;
        for (int i = 0; i < additions.size(); i++)
            for (String key : new String[] {"meetingSlot", "room", "title", "titleZh", "body"})
                if (!str(additions.get(i), key).equals(str(other.additions.get(i), key)))
                    return false;
        return true;
    }

    boolean apply(Board board) {
        if (additions.isEmpty()
                || board.find("courses", id) == null
                || board.size("events") + additions.size() > 25000) return false;
        long bytes = board.json(false).getBytes(StandardCharsets.UTF_8).length;
        for (JSONObject event : additions) {
            if (board.find("events", str(event, "id")) != null) return false;
            bytes += event.toString().getBytes(StandardCharsets.UTF_8).length + 1;
        }
        if (bytes > Board.MAX_BYTES) return false;
        for (JSONObject event : additions) board.add("events", event);
        return true;
    }
}
