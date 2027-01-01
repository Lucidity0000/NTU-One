package app.ntucool.companion;

import org.json.JSONObject;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Independent display settings for each launcher widget. Only unfinished work is eligible. */
final class WidgetTasks {
    enum Range {
        ALL,
        TODAY,
        WEEK,
        LATE,
        UNDATED
    }

    enum Order {
        NEXT,
        EARLY,
        LATEST
    }

    static final class Options {
        Range range = Range.ALL;
        Order order = Order.NEXT;
        boolean course = true, mail = true;
        String theme = "app";

        boolean dark(boolean app) {
            return "dark".equals(theme) || ("app".equals(theme) && app);
        }

        Options(String raw) {
            try {
                String[] parts = raw.split(",");
                if (parts.length != 4 && parts.length != 5) return;
                Range filter = Range.valueOf(parts[0]);
                order = Order.valueOf(parts[1]);
                range = filter;
                course = !"0".equals(parts[2]);
                mail = !"0".equals(parts[3]);
                if (parts.length == 5 && ("dark".equals(parts[4]) || "light".equals(parts[4])))
                    theme = parts[4];
            } catch (IllegalArgumentException bad) {
                /* Fall back to the default layout. */
            }
        }

        String save() {
            return range.name()
                    + ","
                    + order.name()
                    + ","
                    + (course ? 1 : 0)
                    + ","
                    + (mail ? 1 : 0)
                    + ","
                    + theme;
        }
    }

    static final class Row {
        final String id, title, course, date, time;
        final boolean late, personal;

        Row(Board board, JSONObject task, LocalDateTime now, boolean zh, boolean showCourse) {
            id = Board.str(task, "id");
            title = shorten(Board.name(task, "title", zh), 140);
            course = showCourse ? shorten(Board.name(board.course(task), "title", zh), 100) : "";
            personal = task.has("sourceDue");
            String due = Board.str(task, "due");
            late = !due.isEmpty() && due.compareTo(Board.minute(now)) < 0;
            if (due.isEmpty()) {
                date = zh ? "無日期" : "No date";
                time = "";
            } else {
                LocalDateTime when = LocalDateTime.parse(due);
                String pattern =
                        when.getYear() != now.getYear() ? "yy/MM/dd" : zh ? "M/d" : "MMM d";
                date =
                        when.toLocalDate().equals(now.toLocalDate())
                                ? zh ? "今天" : "Today"
                                : when.toLocalDate().equals(now.toLocalDate().plusDays(1))
                                        ? zh ? "明天" : "Tomorrow"
                                        : when.format(
                                                DateTimeFormatter.ofPattern(pattern, Locale.US));
                time = when.format(DateTimeFormatter.ofPattern("HH:mm", Locale.US));
            }
        }

        private static String shorten(String text, int max) {
            return text.length() > max ? text.substring(0, max - 1) + "…" : text;
        }
    }

    static List<Row> rows(Board board, Options options, LocalDateTime now, boolean zh) {
        List<Row> ready = new ArrayList<>(), late = new ArrayList<>(), noDate = new ArrayList<>();
        String today = now.toLocalDate().toString();
        String filter =
                options.range == Range.WEEK
                        ? "soon"
                        : options.range == Range.LATE ? "late" : "open";
        for (JSONObject task : board.tasks(filter, "", now, options.order == Order.LATEST)) {
            String due = Board.str(task, "due");
            if (options.range == Range.TODAY && !today.equals(Board.day(due))
                    || options.range == Range.UNDATED && !due.isEmpty()) continue;
            Row row = new Row(board, task, now, zh, options.course);
            if (due.isEmpty()) noDate.add(row);
            else if (row.late && options.order == Order.NEXT) late.add(row);
            else ready.add(row);
        }
        java.util.Collections.reverse(late);
        ready.addAll(late);
        ready.addAll(noDate);
        return ready;
    }
}
