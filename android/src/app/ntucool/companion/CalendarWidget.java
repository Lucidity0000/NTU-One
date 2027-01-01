package app.ntucool.companion;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Each copy has a separate range. No event, course or student names on the launcher. */
public final class CalendarWidget extends AppWidgetProvider {
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final String ACTION = "app.ntucool.companion.CALENDAR_WIDGET.";
    private static final String DAY = "calendarDay";

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("calendar-widgets", Context.MODE_PRIVATE);
    }

    private static LocalDate parse(String text, LocalDate fallback) {
        if (text == null || text.length() != 10) return fallback;
        try {
            LocalDate result = LocalDate.parse(text);
            if (result.getYear() >= 1900 && result.getYear() <= 2200) return result;
        } catch (java.time.DateTimeException invalid) {
            // A malformed launcher intent can't change the selected day.
        }
        return fallback;
    }

    static LocalDate day(Intent intent, LocalDate fallback) {
        return intent != null && NextWidget.CALENDAR.equals(intent.getAction())
                ? parse(intent.getStringExtra(DAY), fallback)
                : fallback;
    }

    private static LocalDate anchor(SharedPreferences p, int id, LocalDate today) {
        // Return to this week after midnight, but keep the user's preferred span.
        if (!today.toString().equals(p.getString("viewed." + id, ""))) return today;
        return parse(p.getString("anchor." + id, ""), today);
    }

    @Override
    public void onDeleted(Context c, int[] ids) {
        SharedPreferences.Editor editor = prefs(c).edit();
        for (int id : ids)
            editor.remove("anchor." + id).remove("viewed." + id).remove("span." + id);
        editor.apply();
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        String action = intent.getAction();
        if (action == null || !action.startsWith(ACTION)) {
            super.onReceive(c, intent);
            return;
        }
        int id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1);
        AppWidgetManager manager = AppWidgetManager.getInstance(c);
        AppWidgetProviderInfo info =
                manager == null || id <= 0 ? null : manager.getAppWidgetInfo(id);
        if (info == null || !new ComponentName(c, CalendarWidget.class).equals(info.provider))
            return;
        SharedPreferences p = prefs(c);
        int span = p.getInt("span." + id, 2);
        LocalDate today = Board.now().toLocalDate();
        LocalDate date = anchor(p, id, today);
        String move = action.substring(ACTION.length());
        switch (move) {
            case "span":
                span = span == 2 ? 0 : span == 0 ? 1 : 2;
                break;
            case "next":
            case "previous":
                int delta = "next".equals(move) ? 1 : -1;
                date =
                        span == 0
                                ? date.withDayOfMonth(1).plusMonths(delta)
                                : date.plusWeeks(delta * span);
                if (date.getYear() < 1900 || date.getYear() > 2200) return;
                break;
            case "today":
                date = today;
                break;
            default:
                return;
        }
        p.edit()
                .putString("viewed." + id, today.toString())
                .putString("anchor." + id, date.toString())
                .putInt("span." + id, span)
                .apply();
        onUpdate(c, manager, new int[] {id});
    }

    @Override
    public void onAppWidgetOptionsChanged(
            Context c, AppWidgetManager manager, int id, Bundle options) {
        onUpdate(c, manager, new int[] {id});
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager manager, int[] ids) {
        PendingResult result = goAsync();
        worker.execute(
                () -> {
                    try {
                        update(c, manager, ids);
                    } finally {
                        if (result != null) result.finish();
                    }
                });
    }

    static void changed(Context context) {
        Context c = context.getApplicationContext();
        worker.execute(
                () -> {
                    try {
                        AppWidgetManager manager = AppWidgetManager.getInstance(c);
                        if (manager != null)
                            update(
                                    c,
                                    manager,
                                    manager.getAppWidgetIds(
                                            new ComponentName(c, CalendarWidget.class)));
                    } catch (RuntimeException unavailable) {
                        // Widgets are optional on some devices.
                    }
                });
    }

    private static void update(Context c, AppWidgetManager manager, int[] ids) {
        if (manager == null || ids == null || ids.length == 0) return;
        NextWidget.Source source = new NextWidget.Source(c);
        TermDates school =
                c.getSharedPreferences("planner-v2", Context.MODE_PRIVATE)
                                .getBoolean("showAcademic", true)
                        ? AcademicCalendar.stored(c, source.zh)
                        : null;
        LocalDateTime now = Board.now();
        LocalDate today = now.toLocalDate();
        for (int id : ids) {
            try {
                int span = prefs(c).getInt("span." + id, 2);
                LocalDate focus = anchor(prefs(c), id, today);
                TaskCalendar grid = new TaskCalendar(source.board, focus, span, "", now);
                GoogleCalendar.markWidget(c, source, grid, today);
                Bundle size = manager.getAppWidgetOptions(id);
                boolean landscape =
                        c.getResources().getConfiguration().orientation
                                == Configuration.ORIENTATION_LANDSCAPE;
                int height =
                        size.getInt(
                                landscape
                                        ? AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
                                        : AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,
                                160);
                manager.updateAppWidget(
                        id,
                        view(
                                c,
                                id,
                                source.zh,
                                grid,
                                school,
                                focus,
                                today,
                                span,
                                height <= 0 ? 160 : height));
            } catch (RuntimeException removed) {
                // An individual widget can disappear during a rebuild.
            }
        }
    }

    private static void button(
            Context c, RemoteViews views, int slot, int id, String move, String label, int color) {
        Intent intent =
                new Intent(c, CalendarWidget.class)
                        .setAction(ACTION + move)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        views.setContentDescription(slot, label);
        views.setTextColor(slot, color);
        views.setOnClickPendingIntent(
                slot,
                PendingIntent.getBroadcast(
                        c,
                        id,
                        intent,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
    }

    private static PendingIntent open(Context c, LocalDate date) {
        Intent intent =
                new Intent(c, StudentActivity.class)
                        .setAction(NextWidget.CALENDAR)
                        .putExtra(DAY, date.toString());
        return NextWidget.open(c, intent, (int) date.toEpochDay() + 100000);
    }

    private static RemoteViews cell(Context c, String value, int color, float size) {
        RemoteViews row = new RemoteViews(c.getPackageName(), R.layout.calendar_day);
        row.setTextViewText(R.id.cal_number, value);
        row.setTextColor(R.id.cal_number, color);
        row.setTextViewTextSize(R.id.cal_number, TypedValue.COMPLEX_UNIT_DIP, size);
        row.setViewVisibility(R.id.cal_marks, View.GONE);
        return row;
    }

    static RemoteViews view(
            Context c,
            int id,
            boolean zh,
            TaskCalendar grid,
            TermDates school,
            LocalDate focus,
            LocalDate today,
            int span,
            int height) {
        boolean dark = Appearance.dark(c);
        int ink = dark ? Appearance.TEXT : 0xff172945,
                secondary = dark ? Appearance.SECONDARY : 0xff556884;
        int blue = dark ? Appearance.ACCENT : 0xff174dad,
                green = dark ? Appearance.GOOD : 0xff007761;
        int red = dark ? Appearance.BAD : 0xffba372a;
        int rowHeight = (height - 55) / grid.weeks;
        boolean legend = rowHeight >= 36 && height - 73 >= grid.weeks * 33;
        if (legend) rowHeight = (height - 73) / grid.weeks;
        boolean stack = rowHeight >= 30;
        RemoteViews views = new RemoteViews(c.getPackageName(), R.layout.calendar_widget);
        views.setInt(
                R.id.cal_root,
                "setBackgroundResource",
                dark ? R.drawable.widget_dark : R.drawable.widget_bg);
        views.setTextColor(R.id.cal_title, ink);
        LocalDate end = grid.first.plusWeeks(grid.weeks).minusDays(1);
        String title =
                focus.format(DateTimeFormatter.ofPattern(zh ? "yyyy年M月" : "MMM yyyy", Locale.US));
        if (span != 0 && grid.first.getMonthValue() != end.getMonthValue()) {
            DateTimeFormatter format = DateTimeFormatter.ofPattern(zh ? "M月" : "MMM", Locale.US);
            title = grid.first.format(format) + " – " + end.format(format);
        }
        views.setTextViewText(R.id.cal_title, title);
        views.setOnClickPendingIntent(R.id.cal_title, open(c, focus));
        views.setTextViewText(R.id.cal_today, zh ? "今天" : "Today");
        views.setTextViewText(
                R.id.cal_span, span == 0 ? (zh ? "月" : "Mo") : span + (zh ? "週" : "W"));
        button(
                c,
                views,
                R.id.cal_span,
                id,
                "span",
                span == 2
                        ? (zh ? "切換到月曆" : "Show month")
                        : span == 0
                                ? (zh ? "顯示一週" : "Show one week")
                                : (zh ? "顯示兩週" : "Show two weeks"),
                blue);
        button(c, views, R.id.cal_before, id, "previous", zh ? "上一期" : "Previous dates", secondary);
        button(c, views, R.id.cal_after, id, "next", zh ? "下一期" : "Next dates", secondary);
        button(c, views, R.id.cal_today, id, "today", zh ? "回到今天" : "Return to today", blue);
        views.removeAllViews(R.id.cal_weekdays);
        views.removeAllViews(R.id.cal_grid);
        for (String day : (zh ? "一 二 三 四 五 六 日" : "M T W T F S S").split(" "))
            views.addView(R.id.cal_weekdays, cell(c, day, secondary, 10));
        for (int week = 0; week < grid.weeks; week++) {
            RemoteViews row = new RemoteViews(c.getPackageName(), R.layout.calendar_week);
            for (int dow = 0; dow < 7; dow++) {
                LocalDate date = grid.first.plusDays(week * 7 + dow);
                TaskCalendar.Day data = grid.get(date);
                boolean current = date.equals(today);
                boolean event = data.events > 0 || (school != null && !school.on(date).isEmpty());
                int color = data.overdue ? red : data.open > 0 ? blue : event ? green : secondary;
                boolean outside = span == 0 && date.getMonth() != focus.getMonth();
                String number = Integer.toString(date.getDayOfMonth());
                if (!stack && (event || data.open > 0)) number += data.open > 0 ? "•" : "·";
                int text = stack || (!event && data.open == 0) ? outside ? secondary : ink : color;
                RemoteViews item =
                        cell(
                                c,
                                number,
                                current ? 0xffffffff : text,
                                Math.max(9, Math.min(stack ? 15 : 13, rowHeight - 3)));
                item.setInt(
                        R.id.cal_day,
                        "setBackgroundResource",
                        current ? R.drawable.widget_today : 0);
                if (stack) {
                    String count =
                            data.open > 0
                                    ? (data.open > 99 ? "99+" : Integer.toString(data.open))
                                    : "";
                    item.setViewVisibility(R.id.cal_marks, View.VISIBLE);
                    item.setTextViewText(R.id.cal_marks, count + (event ? " •" : ""));
                    item.setTextColor(R.id.cal_marks, current ? 0xffffffff : color);
                    item.setTextViewTextSize(R.id.cal_marks, TypedValue.COMPLEX_UNIT_DIP, 10);
                }
                item.setContentDescription(
                        R.id.cal_day,
                        date
                                + (zh ? "，待辦 " : ", to-do ")
                                + data.open
                                + (zh ? "，行程 " : ", events ")
                                + data.events
                                + (school != null && !school.on(date).isEmpty()
                                        ? (zh ? "，校行事曆" : ", academic dates")
                                        : ""));
                item.setOnClickPendingIntent(R.id.cal_day, open(c, date));
                row.addView(R.id.cal_week, item);
            }
            views.addView(R.id.cal_grid, row);
        }
        views.setViewVisibility(R.id.cal_legend, legend ? View.VISIBLE : View.GONE);
        views.setTextViewText(
                R.id.cal_legend,
                zh ? "數字為待辦項目數      •  行程及校曆" : "Numbers show to-dos      •  Events & dates");
        views.setTextColor(R.id.cal_legend, secondary);
        return views;
    }
}
