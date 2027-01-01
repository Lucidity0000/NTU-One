package app.ntucool.companion;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.RemoteViews;

import org.json.JSONObject;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Opt-in home screen view of the open planner. No mailbox data or network access. */
public final class NextWidget extends AppWidgetProvider {
    private static final ExecutorService io = Executors.newSingleThreadExecutor();
    static final String TASKS = "app.ntucool.companion.OPEN_TASKS",
            MAIL = "app.ntucool.companion.OPEN_MAIL",
            CALENDAR = "app.ntucool.companion.OPEN_CALENDAR";

    static void pin(StudentActivity a) {
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(a);
            if (manager != null
                    && manager.isRequestPinAppWidgetSupported()
                    && manager.requestPinAppWidget(
                            new ComponentName(a, NextWidget.class), null, null)) return;
        } catch (RuntimeException unsupported) {
            /* Some launchers support the widget picker only. */
        }
        android.widget.LinearLayout help = a.sheet(a.t("Add a widget", "新增小工具"));
        a.add(
                help,
                a.note(
                        a.t(
                                "Touch and hold a blank part of your home screen. Choose Widgets,"
                                        + " then look for NTU One and drag Next up to your"
                                        + " home screen.",
                                "長按主畫面空白處，選擇「小工具」，找到「NTU One」，將「下一個待辦」拖曳到主畫面。")));
    }

    static String screen(Intent i) {
        if (i == null) return "";
        String action = i.getAction();
        if (TASKS.equals(action)) return StudentActivity.TASKS;
        if (MAIL.equals(action)) return StudentActivity.MAIL;
        if (CALENDAR.equals(action)) return StudentActivity.CALENDAR;
        return "";
    }

    private static PendingIntent open(Context c, Intent i, int requestCode) {
        i.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(
                c,
                requestCode,
                i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static ComponentName taskEntry(Context c) {
        return new ComponentName(c, NextWidget.class.getName() + "Task");
    }

    static PendingIntent summary(Context c, String key, String owner, String id) {
        if (id.isEmpty()) return open(c, new Intent(c, StudentActivity.class).setAction(TASKS), 0);
        Intent i =
                new Intent(TASKS)
                        .setComponent(taskEntry(c))
                        .putExtra("board", key)
                        .putExtra("owner", owner)
                        .putExtra("task", id);
        // A previous widget may still be on screen while its replacement is delivered.
        return open(c, i, Objects.hash(key, owner, id));
    }

    // Resolve from the active board at tap time. A public shortcut, stale account or
    // deleted/completed task should leave the user in Tasks without opening anything.
    static void openTask(StudentActivity a, Intent i) {
        if (i == null
                || !taskEntry(a).equals(i.getComponent())
                || !TASKS.equals(i.getAction())
                || !a.boardKey().equals(i.getStringExtra("board"))) return;
        String owner = i.getStringExtra("owner");
        if (a.connected
                && (!CoolApi.validId(owner) || !owner.equals(a.prefs.getString("coolOwner", ""))))
            return;
        String id = i.getStringExtra("task");
        if (id == null || id.isEmpty()) return;
        JSONObject task = a.board.find(StudentActivity.TASKS, id);
        if (task != null && !task.optBoolean("done")) a.edit.openTask(task);
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        PendingResult result = goAsync();
        io.execute(
                () -> {
                    try {
                        update(context, manager, ids);
                    } finally {
                        result.finish();
                    }
                });
    }

    static void changed(Context context) {
        Context c = context.getApplicationContext();
        io.execute(
                () -> {
                    try {
                        AppWidgetManager manager = AppWidgetManager.getInstance(c);
                        if (manager != null)
                            update(
                                    c,
                                    manager,
                                    manager.getAppWidgetIds(
                                            new ComponentName(c, NextWidget.class)));
                    } catch (RuntimeException unavailable) {
                        /* A device without a widget host. */
                    }
                });
    }

    private static void update(Context c, AppWidgetManager manager, int[] ids) {
        if (ids == null || ids.length == 0) return;
        SharedPreferences prefs = c.getSharedPreferences("planner-v2", Context.MODE_PRIVATE);
        boolean zh = prefs.getBoolean("zh", "zh".equals(Locale.getDefault().getLanguage()));
        boolean demo = prefs.getBoolean("demo", prefs.contains("sample"));
        String key =
                demo
                        ? "sample"
                        : prefs.getBoolean("connected", false) ? CoolSync.SCHOOL : "personal";
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.next_up);
        String course = "", id = "";
        String owner = CoolSync.SCHOOL.equals(key) ? prefs.getString("coolOwner", "") : "";
        String title = zh ? "沒有待辦事項" : "All caught up";
        String label = zh ? "查看待辦事項" : "View tasks";
        try {
            String raw = prefs.getString(key, null);
            Board board = raw == null ? new Board() : Board.read(raw, false);
            // Prioritize the soonest upcoming deadline. When none remain, show the most recent
            // overdue one.
            JSONObject chosen = null;
            LocalDateTime now = Board.now();
            for (JSONObject task : board.rows("tasks", null)) {
                if (task.optBoolean("done")) continue;
                String due = Board.str(task, "due");
                if (due.isEmpty() && chosen != null) break;
                chosen = task;
                if (due.isEmpty() || due.compareTo(Board.minute(now)) >= 0) break;
            }
            if (chosen != null) {
                title = Board.name(chosen, "title", zh);
                course = Board.name(board.course(chosen), "title", zh);
                String due = Board.str(chosen, "due");
                if (due.isEmpty()) label = zh ? "無截止日期" : "No deadline";
                else {
                    LocalDateTime date = LocalDateTime.parse(due);
                    label =
                            (date.isBefore(now)
                                            ? (zh ? "逾期  " : "Overdue  ")
                                            : (zh ? "截止  " : "Due  "))
                                    + date.format(
                                            DateTimeFormatter.ofPattern(
                                                    zh ? "M月d日 HH:mm" : "MMM d · HH:mm",
                                                    zh ? Locale.TAIWAN : Locale.US));
                }
                if (chosen.has("sourceDue")) label = (zh ? "自訂 · " : "Personal · ") + label;
                id = Board.str(chosen, "id");
            }
        } catch (Exception invalid) {
            title = zh ? "開啟計畫" : "Open planner";
        }
        v.setTextViewText(R.id.widget_title, title.substring(0, Math.min(160, title.length())));
        v.setTextViewText(R.id.widget_info, (demo ? (zh ? "範例 · " : "Demo · ") : "") + label);
        v.setTextViewText(R.id.widget_mail, zh ? "信箱" : "Mail");
        v.setOnClickPendingIntent(R.id.summary, summary(c, key, owner, id));
        v.setOnClickPendingIntent(
                R.id.widget_mail, open(c, new Intent(c, StudentActivity.class).setAction(MAIL), 0));
        // Modern launchers choose a layout for the actual widget size and orientation.
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            RemoteViews tall = new RemoteViews(v);
            tall.setTextViewTextSize(
                    R.id.widget_title, android.util.TypedValue.COMPLEX_UNIT_SP, 21f);
            tall.setTextViewTextSize(
                    R.id.widget_info, android.util.TypedValue.COMPLEX_UNIT_SP, 14f);
            if (!course.isEmpty()) {
                tall.setTextViewText(
                        R.id.widget_course, course.substring(0, Math.min(130, course.length())));
                tall.setViewVisibility(R.id.widget_course, android.view.View.VISIBLE);
            }
            java.util.Map<android.util.SizeF, RemoteViews> layouts = new java.util.HashMap<>();
            layouts.put(new android.util.SizeF(180, 96), v);
            layouts.put(new android.util.SizeF(190, 192), tall);
            v = new RemoteViews(layouts);
        }
        try {
            manager.updateAppWidget(ids, v);
        } catch (RuntimeException unavailable) {
            /* Widget was removed. */
        }
    }
}
