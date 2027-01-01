package app.ntucool.companion;

import static app.ntucool.companion.Board.*;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * The phone calendar is an overlay. Only explicit planner items are ever considered for
 * publication.
 */
final class GoogleDates {
    static final int TASKS = 1, EVENTS = 2, UNIVERSITY = 4;
    static final String ZONE = "Asia/Taipei";
    static final DateTimeFormatter UTC =
            DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss'Z'", Locale.US).withZone(ZoneOffset.UTC);
    static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.US);
    static final long DAY = 86400000L;

    static long midnight(LocalDate day, boolean allDay) {
        return day.atStartOfDay(allDay ? ZoneOffset.UTC : TAIPEI).toInstant().toEpochMilli();
    }

    private static long millis(String value) {
        return LocalDateTime.parse(value).atZone(TAIPEI).toInstant().toEpochMilli();
    }

    static String id(String input) {
        return UUID.nameUUIDFromBytes(input.getBytes(StandardCharsets.UTF_8))
                .toString()
                .replace("-", "");
    }

    static final class Entry {
        final String title, rule;
        final long start, end;
        final boolean allDay;

        Entry(String title, long start, long end, boolean allDay, String rule) {
            this.title = title;
            this.start = start;
            this.end = Math.max(start + (allDay ? DAY : 60000L), end);
            this.allDay = allDay;
            this.rule = rule;
        }

        String stamp() {
            return id(start + "|" + end + "|" + allDay + "|" + rule + "|" + title);
        }

        boolean covers(LocalDate date) {
            return start < midnight(date.plusDays(1), allDay) && end > midnight(date, allDay);
        }

        String time(LocalDate date, boolean zh) {
            if (allDay) return zh ? "全天" : "All day";
            String from = start < midnight(date, false) ? "00:00" : clock(start);
            String to = end >= midnight(date.plusDays(1), false) ? "24:00" : clock(end);
            return from + "–" + to;
        }

        private String clock(long value) {
            return Instant.ofEpochMilli(value).atZone(TAIPEI).format(CLOCK);
        }

        @Override
        public boolean equals(Object obj) {
            if (!(obj instanceof Entry)) return false;
            Entry other = (Entry) obj;
            return other.start == start
                    && other.end == end
                    && other.allDay == allDay
                    && other.rule.equals(rule)
                    && other.title.equals(title);
        }

        @Override
        public int hashCode() {
            return Objects.hash(start, end, allDay, rule, title);
        }
    }

    static Map<LocalDate, List<Entry>> incoming(
            List<Entry> instances, LocalDate first, int count, LocalDate today) {
        Map<LocalDate, List<Entry>> result = new LinkedHashMap<>();
        // Bound expansion by the visible grid, even for events lasting several years.
        for (int i = 0; i <= count; i++) {
            LocalDate date = i == count ? today : first.plusDays(i);
            if (result.containsKey(date)) continue;
            List<Entry> on = new ArrayList<>();
            for (Entry item : instances) if (item.covers(date)) on.add(item);
            if (on.isEmpty()) continue;
            on.sort(
                    (x, y) ->
                            x.allDay == y.allDay
                                    ? Long.compare(x.start, y.start)
                                    : x.allDay ? -1 : 1);
            result.put(date, Collections.unmodifiableList(on));
        }
        return result;
    }

    private static String title(JSONObject item, boolean zh) {
        String value = name(item, "title", zh);
        return value.isEmpty() ? str(item, "titleZh") : value;
    }

    /**
     * A rolling year of deadlines, events and optionally official dates. Recurrences stay one
     * series.
     */
    static Map<String, Entry> outgoing(
            Board board, TermDates academic, LocalDate today, int options, boolean zh) {
        Map<String, Entry> result = new LinkedHashMap<>();
        LocalDate horizon = today.plusYears(1);
        if ((options & TASKS) != 0)
            for (JSONObject task : board.list("tasks")) {
                String due = str(task, "due");
                if (due.isEmpty()) continue;
                LocalDate date = LocalDate.parse(day(due));
                if (date.isBefore(today) || !date.isBefore(horizon)) continue;
                long start = millis(due);
                String label =
                        (task.optBoolean("done") ? "✓ " : "")
                                + (zh ? "到期 · " : "Due · ")
                                + title(task, zh);
                result.put(
                        id("task:" + str(task, "id")),
                        new Entry(label, start, start + 15 * 60000L, false, ""));
            }
        if ((options & EVENTS) != 0)
            for (JSONObject event : board.list("events")) {
                String start = str(event, "start"),
                        end = str(event, "end"),
                        until = str(event, "weeklyUntil");
                LocalDate first = LocalDate.parse(day(start)), last = LocalDate.parse(day(end));
                boolean all = event.optBoolean("allDay");
                if (!first.isBefore(horizon)) continue;
                long begin = all ? midnight(first, true) : millis(start);
                if (all && (first.equals(last) || !end.endsWith("T00:00"))) last = last.plusDays(1);
                long finish = all ? midnight(last, true) : millis(end);
                String rule = "";
                if (!until.isEmpty()) {
                    LocalDate stop = LocalDate.parse(until);
                    if (stop.isBefore(today)
                            && finish + (stop.toEpochDay() - first.toEpochDay()) * DAY
                                    <= midnight(today, all)) continue;
                    rule =
                            "FREQ=WEEKLY;UNTIL="
                                    + (all
                                            ? stop.format(DateTimeFormatter.BASIC_ISO_DATE)
                                            : UTC.format(
                                                    Instant.ofEpochMilli(
                                                            midnight(stop.plusDays(1), false)
                                                                    - 1000)));
                } else if (finish <= midnight(today, all) && first.isBefore(today)) continue;
                result.put(
                        id("event:" + str(event, "id")),
                        new Entry(title(event, zh), begin, finish, all, rule));
            }
        if ((options & UNIVERSITY) != 0 && academic != null) {
            Map<LocalDate, Integer> index = new LinkedHashMap<>();
            for (TermDates.Item item : academic.all()) {
                int number = index.getOrDefault(item.day, 0);
                index.put(item.day, number + 1);
                if (item.day.isBefore(today) || !item.day.isBefore(horizon)) continue;
                long start = midnight(item.day, true);
                result.put(
                        id("university:" + item.day + "#" + number),
                        new Entry(
                                (zh ? "臺大 · " : "NTU · ") + item.name,
                                start,
                                start + DAY,
                                true,
                                ""));
            }
        }
        return result;
    }

    /**
     * Preserve externally edited or deleted copies. A marker alone is never authority to change an
     * event.
     */
    enum Action {
        CREATE,
        UPDATE,
        REMOVE,
        KEEP,
        CONFLICT
    }

    static Action action(Entry desired, Entry existing, String published, LocalDate today) {
        if (existing == null) {
            if (desired == null) return Action.KEEP;
            return published.isEmpty() ? Action.CREATE : Action.CONFLICT;
        }
        if (existing.equals(desired)) return Action.KEEP;
        if (!existing.stamp().equals(published)) return Action.CONFLICT;
        if (desired != null) return Action.UPDATE;
        // Do not erase past appointments as the window moves forward.
        if (existing.end <= midnight(today, existing.allDay)) {
            if (existing.rule.isEmpty()) return Action.KEEP;
            String day = existing.rule.substring(existing.rule.lastIndexOf('=') + 1);
            if (day.length() < 8
                    || day.substring(0, 8)
                                    .compareTo(
                                            today.minusDays(1)
                                                    .format(DateTimeFormatter.BASIC_ISO_DATE))
                            <= 0) return Action.KEEP;
        }
        return Action.REMOVE;
    }
}
