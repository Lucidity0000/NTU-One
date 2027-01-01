package app.ntucool.companion;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RemoteViews;

import org.json.JSONObject;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Scrollable, per-instance to-do widgets. No mailbox contents are requested. */
public final class NextWidget extends AppWidgetProvider {
    private static final ExecutorService io = Executors.newSingleThreadExecutor();
    static final String TASKS = "app.ntucool.companion.OPEN_TASKS",
            MAIL = "app.ntucool.companion.OPEN_MAIL",
            CALENDAR = "app.ntucool.companion.OPEN_CALENDAR";

    static final String REFRESH = "app.ntucool.companion.WIDGET_REFRESH";

    static final String ROW_DARK = "widgetDark";
    // Launchers can retain a previous collection, even after a dark -> light -> dark
    // round trip. Give each layout change a fresh adapter. Keep the binding stable for
    // ordinary task edits and for other widgets, so their lists keep their positions.
    private static final ConcurrentHashMap<Integer, ListBinding> bindings =
            new ConcurrentHashMap<>();

    private static final class ListBinding {
        final String layout;
        final long stamp = SystemClock.elapsedRealtimeNanos();

        ListBinding(String layout) {
            this.layout = layout;
        }
    }

    static Intent listIntent(
            Context context,
            int id,
            String key,
            String owner,
            WidgetTasks.Options pref,
            boolean zh,
            boolean dark) {
        String layout = pref.save() + "." + zh + "." + dark;
        ListBinding binding =
                bindings.compute(
                        id,
                        (widget, old) ->
                                old != null && old.layout.equals(layout)
                                        ? old
                                        : new ListBinding(layout));
        return new Intent(context, WidgetListService.class)
                .setAction(WidgetListService.class.getName() + "." + binding.stamp)
                .setData(identity(id, key, owner))
                .putExtra(ROW_DARK, dark)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
    }

    static void manage(StudentActivity a) {
        AppWidgetManager manager = AppWidgetManager.getInstance(a);
        int[] ids =
                manager == null
                        ? new int[0]
                        : manager.getAppWidgetIds(new ComponentName(a, NextWidget.class));

        LinearLayout root = a.sheet(a.t("Home screen widgets", "主畫面小工具"));
        root.setId(R.id.widget_menu);
        LinearLayout list = a.add(root, a.card());
        for (int i = 0; i < ids.length; i++) {
            int id = ids[i];
            WidgetTasks.Options options = settings(a, id);
            a.menu(
                    list,
                    "Settings",
                    a.t("To-do list ", "待辦清單 ") + (i + 1),
                    WidgetSettingsActivity.range(options.range, a.zh),
                    () -> a.startActivity(configure(a, id)));
        }
        a.menu(
                list,
                "ListChecks",
                a.t("Add to-do widget", "新增待辦小工具"),
                a.t("Scroll through unfinished tasks", "捲動查看未完成的待辦"),
                () -> pin(a, NextWidget.class));
        a.menu(
                list,
                "CalendarDays",
                a.t("Add calendar widget", "新增行事曆小工具"),
                a.t("Switch weeks or months and open any day", "切換週、月並查看單日行程"),
                () -> pin(a, CalendarWidget.class));
    }

    static Intent configure(Context context, int id) {
        return new Intent(context, WidgetSettingsActivity.class)
                .setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
    }

    static void pin(StudentActivity a, Class<?> provider) {
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(a);
            if (manager != null
                    && manager.isRequestPinAppWidgetSupported()
                    && manager.requestPinAppWidget(new ComponentName(a, provider), null, null))
                return;
        } catch (RuntimeException unsupported) {
            /* Some launchers support the widget picker only. */
        }
        android.widget.LinearLayout help = a.sheet(a.t("Add a widget", "新增小工具"));
        help.setId(R.id.widget_menu);
        a.add(
                help,
                a.note(
                        a.t(
                                "Touch and hold a blank part of your home screen. Choose Widgets,"
                                        + " then look for NTU One and drag a widget to your"
                                        + " home screen.",
                                "長按主畫面空白處，選擇「小工具」，找到「NTU One」，將小工具拖曳到主畫面。")));
    }

    static String screen(Intent i) {
        if (i == null) return "";
        String action = i.getAction();
        if (TASKS.equals(action)) return StudentActivity.TASKS;
        if (MAIL.equals(action)) return StudentActivity.MAIL;
        if (CALENDAR.equals(action)) return StudentActivity.CALENDAR;
        return "";
    }

    static PendingIntent open(Context c, Intent i, int requestCode) {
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

    static PendingIntent template(Context c, int widgetId, String key, String owner) {
        // A collection requires the launcher to fill in the row ID. Fix the component,
        // action, account and board on the template, and validate again in StudentActivity.
        Intent target =
                new Intent(TASKS)
                        .setComponent(taskEntry(c))
                        .setData(identity(widgetId, key, owner))
                        .putExtra("board", key)
                        .putExtra("owner", owner)
                        .addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK
                                        | Intent.FLAG_ACTIVITY_SINGLE_TOP
                                        | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int mutable = Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0;
        return PendingIntent.getActivity(
                c, widgetId, target, mutable | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static Uri identity(int id, String key, String owner) {
        return new Uri.Builder()
                .scheme("ntuone")
                .authority("todos")
                .appendPath(String.valueOf(id))
                .appendPath(key)
                .appendPath(owner)
                .build();
    }

    static SharedPreferences options(Context c) {
        return c.getSharedPreferences("todo-widgets", Context.MODE_PRIVATE);
    }

    static WidgetTasks.Options settings(Context c, int id) {
        return new WidgetTasks.Options(options(c).getString("widget." + id, ""));
    }

    static boolean valid(Context c, int id) {
        if (id <= 0) return false;
        AppWidgetManager manager = AppWidgetManager.getInstance(c);
        android.appwidget.AppWidgetProviderInfo info =
                manager == null ? null : manager.getAppWidgetInfo(id);
        return info != null && new ComponentName(c, NextWidget.class).equals(info.provider);
    }

    @Override
    public void onDeleted(Context context, int[] ids) {
        SharedPreferences.Editor edit = options(context).edit();
        for (int id : ids) {
            bindings.remove(id);
            edit.remove("widget." + id);
        }
        edit.apply();
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (REFRESH.equals(intent.getAction())) {
            int id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0);
            if (valid(context, id)) {
                bindings.remove(id);
                WidgetRefresh.request(context);
                onUpdate(context, AppWidgetManager.getInstance(context), new int[] {id});
            }
            return;
        }
        super.onReceive(context, intent);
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
        CalendarWidget.changed(context);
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

    static final class Source {
        final boolean zh, demo;
        final String key, owner;
        final Board board;
        final boolean invalid;

        Source(Context c) {
            SharedPreferences prefs = c.getSharedPreferences("planner-v2", Context.MODE_PRIVATE);
            zh = prefs.getBoolean("zh", "zh".equals(Locale.getDefault().getLanguage()));
            demo = prefs.getBoolean("demo", prefs.contains("sample"));
            key =
                    demo
                            ? "sample"
                            : prefs.getBoolean("connected", false) ? CoolSync.SCHOOL : "personal";
            owner = CoolSync.SCHOOL.equals(key) ? prefs.getString("coolOwner", "") : "";
            Board loaded = null;
            try {
                if (!CoolSync.SCHOOL.equals(key) || CoolApi.validId(owner)) {
                    String raw = prefs.getString(key, null);
                    loaded = raw == null ? new Board() : Board.read(raw, false);
                }
            } catch (Exception ignored) {
                /* An unreadable planner must not show stale rows. */
            }
            invalid = loaded == null;
            board = invalid ? new Board() : loaded;
        }

        List<WidgetTasks.Row> rows(WidgetTasks.Options options) {
            return WidgetTasks.rows(board, options, Board.now(), zh);
        }
    }

    static RemoteViews task(Context c, WidgetTasks.Row row, boolean zh, boolean dark) {
        RemoteViews view = new RemoteViews(c.getPackageName(), R.layout.widget_task);
        view.setTextColor(R.id.widget_title, dark ? Appearance.TEXT : 0xff142642);
        view.setTextColor(R.id.widget_course, dark ? Appearance.SECONDARY : 0xff50657f);
        view.setTextViewText(R.id.widget_title, row.title);
        view.setTextViewText(R.id.widget_course, row.course);
        view.setViewVisibility(R.id.widget_course, row.course.isEmpty() ? View.GONE : View.VISIBLE);
        String when =
                row.date
                        + (row.time.isEmpty()
                                ? ""
                                : (row.course.isEmpty() ? " " : "\n") + row.time);
        view.setTextViewText(R.id.widget_info, (row.personal ? "* " : "") + when);
        view.setTextColor(
                R.id.widget_info,
                dark
                        ? (row.late
                                ? Appearance.BAD
                                : row.time.isEmpty() ? Appearance.SECONDARY : Appearance.ACCENT)
                        : row.late ? 0xffad3825 : row.time.isEmpty() ? 0xff536783 : 0xff1358ae);
        view.setContentDescription(
                R.id.widget_task,
                row.title
                        + " "
                        + row.course
                        + " "
                        + (row.late ? (zh ? "逾期 " : "Overdue ") : "")
                        + (row.personal ? (zh ? "自訂日期 " : "Personal date ") : "")
                        + when);
        view.setOnClickFillInIntent(R.id.widget_task, new Intent().putExtra("task", row.id));
        return view;
    }

    @SuppressWarnings("deprecation")
    private static void update(Context c, AppWidgetManager manager, int[] ids) {
        if (manager == null || ids == null || ids.length == 0) return;
        Source source = new Source(c);
        boolean zh = source.zh;
        for (int id : ids) {
            WidgetTasks.Options pref = settings(c, id);
            List<WidgetTasks.Row> rows = source.rows(pref);
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.next_up);
            boolean dark = pref.dark(Appearance.dark(c));
            v.setInt(
                    R.id.summary,
                    "setBackgroundResource",
                    dark ? R.drawable.widget_dark : R.drawable.widget_bg);
            v.setTextColor(R.id.widget_heading, dark ? Appearance.ACCENT : 0xff174dad);
            v.setTextColor(R.id.widget_empty, dark ? Appearance.SECONDARY : 0xff445878);
            v.setImageViewResource(
                    R.id.widget_mail, dark ? R.drawable.widget_mail_dark : R.drawable.widget_mail);
            v.setImageViewResource(
                    R.id.widget_refresh,
                    dark ? R.drawable.widget_refresh_dark : R.drawable.widget_refresh);
            v.setImageViewResource(
                    R.id.widget_settings,
                    dark ? R.drawable.widget_settings_dark : R.drawable.widget_settings);
            String heading = source.demo ? (zh ? "範例" : "Demo") : (zh ? "待辦" : "To-do");
            if (pref.range != WidgetTasks.Range.ALL && !source.demo)
                heading = WidgetSettingsActivity.range(pref.range, zh);
            v.setTextViewText(
                    R.id.widget_heading,
                    WidgetRefresh.running() && CoolSync.SCHOOL.equals(source.key)
                            ? (zh ? "更新中…" : "Refreshing…")
                            : heading + " · " + rows.size());
            v.setTextViewText(
                    R.id.widget_empty,
                    source.invalid || !rows.isEmpty()
                            ? (zh ? "開啟待辦" : "Open Tasks")
                            : pref.range == WidgetTasks.Range.ALL
                                    ? (zh ? "所有待辦已完成" : "All caught up")
                                    : (zh ? "沒有符合的待辦" : "No matching to-dos"));
            v.setViewVisibility(R.id.widget_mail, pref.mail ? View.VISIBLE : View.GONE);
            v.setContentDescription(R.id.widget_mail, zh ? "信箱" : "Mail");
            v.setContentDescription(R.id.widget_refresh, zh ? "更新待辦" : "Refresh to-dos");
            v.setContentDescription(R.id.widget_settings, zh ? "設定小工具" : "Configure widget");
            PendingIntent tasks = summary(c, source.key, source.owner, "");
            v.setOnClickPendingIntent(R.id.widget_heading, tasks);
            v.setOnClickPendingIntent(R.id.widget_empty, tasks);
            v.setOnClickPendingIntent(
                    R.id.widget_mail,
                    open(c, new Intent(c, StudentActivity.class).setAction(MAIL), 0));
            Intent refresh =
                    new Intent(c, NextWidget.class)
                            .setAction(REFRESH)
                            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            v.setOnClickPendingIntent(
                    R.id.widget_refresh,
                    PendingIntent.getBroadcast(
                            c,
                            id,
                            refresh,
                            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            v.setOnClickPendingIntent(
                    R.id.widget_settings,
                    PendingIntent.getActivity(
                            c,
                            id,
                            configure(c, id),
                            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            v.setPendingIntentTemplate(R.id.widget_list, template(c, id, source.key, source.owner));
            v.setEmptyView(R.id.widget_list, R.id.widget_empty);
            boolean direct = Build.VERSION.SDK_INT >= 31 && rows.size() <= 48;
            if (direct) {
                RemoteViews.RemoteCollectionItems.Builder items =
                        new RemoteViews.RemoteCollectionItems.Builder()
                                .setHasStableIds(false)
                                .setViewTypeCount(1);
                for (int i = 0; i < rows.size(); i++)
                    items.addItem(i, task(c, rows.get(i), zh, dark));
                v.setRemoteAdapter(R.id.widget_list, items.build());
                bindings.remove(id);
            } else {
                v.setRemoteAdapter(
                        R.id.widget_list,
                        listIntent(c, id, source.key, source.owner, pref, zh, dark));
            }
            try {
                manager.updateAppWidget(id, v);
                if (!direct) manager.notifyAppWidgetViewDataChanged(id, R.id.widget_list);
            } catch (RuntimeException removed) {
                /* A pinned instance may disappear mid-update. */
            }
        }
    }

    static boolean matches(int id, Source source, Uri binding) {
        return identity(id, source.key, source.owner).equals(binding);
    }
}
