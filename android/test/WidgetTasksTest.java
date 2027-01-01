package app.ntucool.companion;

import org.json.JSONObject;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

public final class WidgetTasksTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static String ids(List<WidgetTasks.Row> rows) {
        return rows.stream().map(x -> x.id).collect(Collectors.joining(","));
    }

    public static void main(String[] args) throws Exception {
        Board board = new Board();
        board.add("courses", new JSONObject("{id:'c',title:'Class A',titleZh:'課程'}"));
        String[] due = {
            "2027-01-01T07:00",
            "2027-01-01T18:00",
            "2026-12-10T12:00",
            "2027-01-02T06:30",
            "",
            "2027-03-01T09:00"
        };
        for (int i = 0; i < due.length; i++)
            board.add(
                    "tasks",
                    new JSONObject()
                            .put("id", Integer.toString(i))
                            .put("courseId", "c")
                            .put("title", "H" + i)
                            .put("due", due[i]));
        board.add(
                "tasks",
                new JSONObject(
                        "{id:'old',done:true,courseId:'c',title:'Done',due:'2027-01-03T00:00'}"));
        LocalDateTime now = LocalDateTime.parse("2027-01-01T08:00");
        WidgetTasks.Options opts = new WidgetTasks.Options("old");
        List<WidgetTasks.Row> rows = WidgetTasks.rows(board, opts, now, false);
        check(ids(rows).equals("1,3,5,0,2,4"));
        check(
                rows.get(3).late
                        && rows.get(0).date.equals("Today")
                        && rows.get(0).course.equals("Class A"));
        opts.range = WidgetTasks.Range.TODAY;
        check(ids(WidgetTasks.rows(board, opts, now, false)).equals("1,0"));
        opts.range = WidgetTasks.Range.WEEK;
        opts.order = WidgetTasks.Order.LATEST;
        opts.course = false;
        opts.mail = false;
        if (!opts.dark(true)
                || opts.dark(false)
                || !new WidgetTasks.Options("ALL,NEXT,1,1").dark(true)) throw new AssertionError();
        opts.theme = "light";
        if (new WidgetTasks.Options(opts.save()).dark(true)) throw new AssertionError();
        opts.theme = "dark";
        if (!new WidgetTasks.Options(opts.save()).dark(false)) throw new AssertionError();
        WidgetTasks.Options copy = new WidgetTasks.Options(opts.save());
        rows = WidgetTasks.rows(board, copy, now, true);
        check(
                ids(rows).equals("3,1")
                        && !copy.mail
                        && rows.get(0).course.isEmpty()
                        && rows.get(0).date.equals("明天"));
        opts.range = WidgetTasks.Range.UNDATED;
        check(ids(WidgetTasks.rows(board, opts, now, true)).equals("4"));
        opts.range = WidgetTasks.Range.LATE;
        opts.order = WidgetTasks.Order.EARLY;
        check(ids(WidgetTasks.rows(board, opts, now, true)).equals("2,0"));
        opts.range = WidgetTasks.Range.ALL;
        check(ids(WidgetTasks.rows(board, opts, now, true)).equals("2,0,1,3,5,4"));
        System.out.println(
                "PASS  widget filtering, bilingual deadlines, sorting, completion and"
                        + " configuration");
    }
}
