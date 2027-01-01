package app.ntucool.companion;

import static app.ntucool.companion.Design.*;
import static app.ntucool.companion.GoogleDates.*;

import android.Manifest;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.provider.CalendarContract;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.IOException;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Opt-in, per-planner sync. Android handles the Google account and network transport. */
final class GoogleCalendar {
    static final int REQUEST = 850;
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final StudentActivity a;
    private final GoogleStore store;
    private final SharedPreferences settings;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ContentObserver observer =
            new ContentObserver(handler) {
                @Override
                public void onChange(boolean self) {
                    request(false, 700);
                }
            };
    private Map<LocalDate, List<Entry>> dates = Collections.emptyMap();
    private boolean active, observing, publish, busy, queued, failed;
    private LocalDate first, today;
    private int count = 1;
    private volatile int generation;
    private String input, language, scope = "";
    private TermDates edition;
    private Dialog sheet;
    private TextView status;
    private final Runnable pending = this::run;

    GoogleCalendar(StudentActivity a) {
        this(a, new GoogleStore(a));
    }

    GoogleCalendar(StudentActivity a, GoogleStore store) {
        this.a = a;
        this.store = store;
        settings = a.getSharedPreferences("google-calendar", Context.MODE_PRIVATE);
        first = a.today();
    }

    private String t(String en, String zh) {
        return a.t(en, zh);
    }

    private String owner() {
        if (a.demo) return "";
        if (!a.connected) return "personal";
        String student = a.prefs.getString("coolOwner", "");
        return student.isEmpty() ? "" : "cool-" + id(student);
    }

    private boolean enabled() {
        return !owner().isEmpty()
                && owner().equals(settings.getString("planner", ""))
                && settings.contains("target");
    }

    // Widgets only need counts for the existing, explicitly connected calendar.
    // Never persist a Google event, request a permission or publish from the launcher.
    static void markWidget(
            Context c, NextWidget.Source source, TaskCalendar view, LocalDate today) {
        if (source.demo || source.invalid) return;
        SharedPreferences p = c.getSharedPreferences("google-calendar", Context.MODE_PRIVATE);
        String owner = source.owner.isEmpty() ? "personal" : "cool-" + id(source.owner);
        if (!owner.equals(p.getString("planner", "")) || !p.contains("target")) return;
        GoogleStore store = new GoogleStore(c);
        try {
            if (!store.permission()) return;
            for (GoogleStore.Target target : store.targets()) {
                if (!target.key().equals(p.getString("target", ""))) continue;
                String prefix = "NTU One · " + p.getString("namespace", "") + "/";
                Map<LocalDate, List<Entry>> entries =
                        store.read(target, prefix, view.first, view.weeks * 7, today);
                if (!owner.equals(p.getString("planner", "")) || !store.permission()) return;
                for (LocalDate date : entries.keySet()) {
                    if (view.get(date) != null) view.get(date).events += entries.get(date).size();
                }
                return;
            }
        } catch (IOException | RuntimeException unavailable) {
            // Retain locally stored dates when a calendar is removed or offline.
        }
    }

    boolean publishesEvents() {
        return enabled() && store.permission() && (settings.getInt("send", 0) & EVENTS) != 0;
    }

    private String heading() {
        return t("Google Calendar", "Google 日曆");
    }

    String summary() {
        if (!enabled()) return t("Connect a calendar", "連結日曆");
        if (!store.permission()) return t("Permission needed", "需要日曆權限");
        if (failed) return t("Sync paused · Tap to retry", "同步已暫停，點選重試");
        return settings.getString("label", heading());
    }

    void resume() {
        active = true;
        boolean hadEvents = !dates.isEmpty();
        prepare();
        if (hadEvents && dates.isEmpty()) redraw();
        request(true, 100);
    }

    void pause() {
        active = false;
        cancel();
    }

    private void cancel() {
        generation++;
        handler.removeCallbacks(pending);
        busy = publish = queued = false;
        if (observing) {
            a.getContentResolver().unregisterContentObserver(observer);
            observing = false;
        }
    }

    /**
     * Called when the planner, language, signed-in student or published academic edition changes.
     */
    void prepare() {
        String current = enabled() && store.permission() ? owner() : "";
        if (!current.equals(scope)) {
            cancel();
            scope = current;
            CalendarWidget.changed(a);
            dates = Collections.emptyMap();
            failed = false;
            input = null;
        }
        if (!active || current.isEmpty()) return;
        if (!observing)
            try {
                a.getContentResolver()
                        .registerContentObserver(CalendarContract.CONTENT_URI, true, observer);
                observing = true;
            } catch (RuntimeException ignored) {
                /* Refresh on resume and on demand remains available. */
            }
        String raw = a.prefs.getString(a.boardKey(), null);
        String lang = a.zh ? "zh" : "en";
        TermDates academic =
                (settings.getInt("send", 0) & UNIVERSITY) == 0 ? null : a.academicCalendar.data();
        if (!java.util.Objects.equals(input, raw)
                || !lang.equals(language)
                || !a.today().equals(today)
                || academic != edition) {
            input = raw;
            language = lang;
            today = a.today();
            edition = academic;
            request(true, 250);
        }
    }

    void range(LocalDate start, int days) {
        if (first.equals(start) && count == days) return;
        first = start;
        count = days;
        request(false, 120);
    }

    private void request(boolean outgoing, int delay) {
        if (!active || scope.isEmpty() || !enabled()) return;
        publish |= outgoing;
        if (busy) {
            queued = true;
            return;
        }
        handler.removeCallbacks(pending);
        handler.postDelayed(pending, delay);
    }

    private void run() {
        if (!active || busy || scope.isEmpty()) return;
        if (!enabled() || !store.permission()) {
            prepare();
            update();
            redraw();
            return;
        }
        int ticket = generation;
        boolean send = publish && !a.localReadError;
        boolean partial = a.connected && a.prefs.getBoolean("coolPartial", false);
        publish = queued = false;
        busy = true;
        update();
        LocalDate start = first, now = a.today();
        int days = count;
        boolean zh = a.zh;
        String boardKey = a.boardKey();
        String raw = a.prefs.getString(boardKey, null);
        String key = settings.getString("target", "");
        String prefix = "NTU One · " + settings.getString("namespace", "") + "/";
        int options = settings.getInt("send", 0);
        TermDates academic = (options & UNIVERSITY) == 0 ? null : a.academicCalendar.data();
        worker.execute(
                () -> {
                    Map<LocalDate, List<Entry>> result = null;
                    int conflicts = 0;
                    boolean synced = false;
                    try {
                        GoogleStore.Target selected = null;
                        for (GoogleStore.Target target : store.targets())
                            if (key.equals(target.key())) selected = target;
                        if (selected == null || generation != ticket) throw new IOException();
                        if (send
                                && raw != null
                                && !partial
                                && ((options & UNIVERSITY) == 0 || academic != null)) {
                            Board snapshot = Board.read(raw, false);
                            Map<String, Entry> out = outgoing(snapshot, academic, now, options, zh);
                            conflicts =
                                    store.publish(
                                            selected,
                                            prefix,
                                            out,
                                            now,
                                            () ->
                                                    generation == ticket
                                                            && raw.equals(
                                                                    a.prefs.getString(
                                                                            boardKey, null))
                                                            && scope.equals(
                                                                    settings.getString(
                                                                            "planner", ""))
                                                            && key.equals(
                                                                    settings.getString(
                                                                            "target", "")));
                            synced = true;
                        }
                        if (generation == ticket)
                            result = store.read(selected, prefix, start, days, now);
                    } catch (Exception unavailable) {
                        /* The account may be offline, removed or newly permission-restricted. */
                    }
                    final Map<LocalDate, List<Entry>> next = result;
                    final boolean success = next != null && (!send || synced);
                    final int changes = conflicts;
                    handler.post(
                            () -> {
                                if (generation != ticket) return;
                                busy = false;
                                if (!enabled() || !store.permission()) {
                                    prepare();
                                    update();
                                    redraw();
                                    return;
                                }
                                // A calendar may be hidden, removed or changed while this screen is
                                // open.
                                // Never retain appointments we can no longer read from the selected
                                // calendar.
                                Map<LocalDate, List<Entry>> visible =
                                        next == null ? Collections.emptyMap() : next;
                                boolean changed = !dates.equals(visible);
                                dates = visible;
                                if (send || !success) failed = !success;
                                if (success && send)
                                    settings.edit()
                                            .putString(
                                                    "last",
                                                    Board.minute(Board.now()).replace('T', ' '))
                                            .putInt("conflicts", changes)
                                            .apply();
                                update();
                                if (changed) {
                                    CalendarWidget.changed(a);
                                    redraw();
                                }
                                if (queued) request(publish, 200);
                            });
                });
    }

    private void redraw() {
        if (!a.isFinishing()
                && !a.isDestroyed()
                && (StudentActivity.TASKS.equals(a.page)
                        || StudentActivity.HOME.equals(a.page)
                        || StudentActivity.PROFILE.equals(a.page))) a.render(true);
    }

    List<Entry> on(LocalDate date) {
        return scope.isEmpty()
                ? Collections.emptyList()
                : dates.getOrDefault(date, Collections.emptyList());
    }

    void daily(LocalDate date, boolean home) {
        List<Entry> items = on(date);
        if (items.isEmpty()) return;
        a.add(
                a.main,
                a.pad(a.text(heading() + " · " + items.size(), home ? 14 : 16, 700, BLUE), 2, 9));
        LinearLayout box = a.add(a.main, a.pad(a.card(), 1, 1));
        int limit = home ? Math.min(5, items.size()) : items.size();
        for (int i = 0; i < limit; i++) {
            Entry item = items.get(i);
            if (i > 0) a.rule(box);
            LinearLayout row = a.add(box, a.pad(a.column(), 15, 12));
            a.add(row, a.text(item.title.isEmpty() ? t("Busy", "忙碌") : item.title, 15, 670, INK));
            a.space(row, 3);
            a.add(row, a.text(item.time(date, a.zh), 13, 560, BLUE));
        }
        if (limit < items.size())
            a.add(
                    a.main,
                    a.linkButton(
                            t("View all events", "查看所有行程"), () -> a.go(StudentActivity.CALENDAR)));
    }

    void show() {
        LinearLayout panel = a.sheet(heading());
        sheet = a.dialog;
        status = null;
        if (a.demo) {
            a.add(
                    panel,
                    a.note(
                            t(
                                    "Leave demo mode to connect your calendar. Sample data stays on"
                                            + " this device.",
                                    "請先退出範例模式再連結日曆，範例資料僅會留在裝置上。")));
            return;
        }
        if (enabled()) {
            a.add(panel, a.text(settings.getString("label", heading()), 16, 720, INK));
            a.add(panel, a.note(settings.getString("account", "")));
            status = a.add(panel, a.note(""));
            update();
            a.space(panel, 10);
            if (store.permission()) {
                a.add(
                        panel,
                        a.button(
                                t("Sync now", "立即同步"),
                                true,
                                () -> {
                                    request(true, 0);
                                }));
            } else a.add(panel, a.button(t("Allow calendar access", "允許存取日曆"), true, this::choose));
            a.add(panel, a.linkButton(t("Change calendar or dates", "變更日曆或同步項目"), this::choose));
            a.add(panel, a.linkButton(t("Disconnect", "中斷連結"), this::disconnect));
            a.add(
                    panel,
                    a.note(
                            t(
                                    "Disconnecting stops sync and leaves existing copies in Google"
                                            + " Calendar.",
                                    "中斷後會停止同步，已傳送至 Google 日曆的副本會保留。")));
        } else {
            a.add(
                    panel,
                    a.note(
                            t(
                                    "Show events from one Google calendar here and send the NTU"
                                        + " dates you choose. Android needs calendar access to list"
                                        + " writable Google calendars on this device.",
                                    "在此顯示所選 Google 日曆的行程，並將指定的臺大日期傳送至該日曆。請允許 Android"
                                            + " 存取日曆，才能列出此裝置上可編輯的 Google 日曆。")));
            a.space(panel, 12);
            a.add(panel, a.button(t("Choose Google calendar", "選擇 Google 日曆"), true, this::choose));
            if (settings.contains("target")) {
                a.add(
                        panel,
                        a.note(
                                t(
                                        "A different planner is connected. Connecting this one"
                                                + " stops its sync.",
                                        "其他計畫已連結，連結此計畫會停止先前的同步。")));
                a.add(panel, a.linkButton(t("Disconnect", "中斷連結"), this::disconnect));
            }
        }
    }

    private void update() {
        if (sheet == null || !sheet.isShowing() || status == null) return;
        String time = settings.getString("last", "");
        int conflicts = settings.getInt("conflicts", 0);
        String message =
                !store.permission()
                        ? t("Calendar permission needed", "需要日曆權限")
                        : busy
                                ? t("Syncing…", "同步中…")
                                : failed
                                        ? t(
                                                "Sync paused. Check your Google account, calendar"
                                                        + " visibility and NTU data, then retry.",
                                                "同步已暫停。請確認 Google 帳戶、日曆顯示設定和臺大資料後重試。")
                                        : time.isEmpty()
                                                ? t("Ready to sync", "準備同步")
                                                : t("Last synced · ", "上次同步 · ") + time;
        if (conflicts > 0)
            message += t("\nEdits kept in Google · ", "\n已保留 Google 的變更 · ") + conflicts;
        status.setText(message);
    }

    private void choose() {
        if (owner().isEmpty()) return;
        if (!store.permission()) {
            a.requestPermissions(
                    new String[] {
                        Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR
                    },
                    REQUEST);
            return;
        }
        LinearLayout picker = a.sheet(t("Choose Google calendar", "選擇 Google 日曆"));
        Dialog current = a.dialog;
        String planner = owner();
        a.add(picker, a.note(t("Loading calendars…", "正在讀取日曆…")));
        worker.execute(
                () -> {
                    List<GoogleStore.Target> found;
                    try {
                        found = store.targets();
                    } catch (Exception unavailable) {
                        found = Collections.emptyList();
                    }
                    final List<GoogleStore.Target> calendars = found;
                    handler.post(
                            () -> {
                                if (!current.isShowing()
                                        || a.dialog != current
                                        || !planner.equals(owner())) return;
                                picker.removeAllViews();
                                if (calendars.isEmpty()) {
                                    a.add(
                                            picker,
                                            a.note(
                                                    t(
                                                            "No writable Google calendars found."
                                                                + " Add a Google account on this"
                                                                + " device, enable calendar sync"
                                                                + " and make the calendar visible.",
                                                            "找不到可編輯的 Google 日曆。請在裝置上新增 Google"
                                                                    + " 帳戶，開啟日曆同步並設為顯示。")));
                                    a.add(
                                            picker,
                                            a.button(t("Try again", "重試"), true, this::choose));
                                } else
                                    for (GoogleStore.Target target : calendars)
                                        a.menu(
                                                picker,
                                                "CalendarDays",
                                                target.display,
                                                target.account,
                                                () -> preview(planner, target));
                            });
                });
    }

    void permissionResult() {
        if (store.permission()) choose();
        else {
            show();
            a.toast(
                    t(
                            "Calendar access is off. You can allow it in Android app settings.",
                            "未允許日曆權限。可在 Android 應用程式設定中開啟。"));
        }
    }

    private void preview(String planner, GoogleStore.Target target) {
        if (!planner.equals(owner()) || planner.isEmpty() || a.localReadError) return;
        LinearLayout box = a.sheet(t("Sync with Google", "與 Google 同步"));
        a.add(box, a.text(target.display, 16, 710, INK));
        a.add(box, a.note(target.account));
        a.add(
                box,
                a.note(
                        t(
                                "Google events will appear in Home and Calendar. Choose what to"
                                        + " send for the next year.",
                                "Google 行程將顯示於首頁和行事曆。選擇要傳送的未來一年項目。")));
        int initial = enabled() ? settings.getInt("send", 0) : TASKS | EVENTS;
        LinearLayout options = a.add(box, a.pad(a.card(), 9, 3));
        CheckBox tasks =
                a.loginCheck(options, t("Dated tasks", "有截止日期的待辦"), (initial & TASKS) != 0, BLUE);
        CheckBox events =
                a.loginCheck(
                        options,
                        t("Planner events and classes", "行程與課程"),
                        (initial & EVENTS) != 0,
                        BLUE);
        CheckBox university =
                a.loginCheck(
                        options, t("Academic calendar", "校行事曆"), (initial & UNIVERSITY) != 0, BLUE);
        TextView countLabel = a.add(box, a.pad(a.text("", 14, 680, BLUE), 2, 10));
        Runnable estimate =
                () -> {
                    int flags = options(tasks, events, university);
                    int size =
                            outgoing(
                                            a.board,
                                            university.isChecked()
                                                    ? a.academicCalendar.data()
                                                    : null,
                                            a.today(),
                                            flags,
                                            a.zh)
                                    .size();
                    countLabel.setText(
                            flags == 0
                                    ? t("Show Google events only", "僅顯示 Google 行程")
                                    : t("NTU entries to sync · ", "同步臺大項目 · ") + size);
                };
        for (CheckBox choice : new CheckBox[] {tasks, events, university})
            choice.setOnCheckedChangeListener((v, on) -> estimate.run());
        estimate.run();
        a.add(
                box,
                a.note(
                        t(
                                "Titles, dates, times and completion appear on the selected"
                                    + " calendar. Anyone it’s shared with may see them. Changes"
                                    + " here update or remove upcoming copies. Google events stay"
                                    + " read-only in NTU One.",
                                "標題、日期、時間和完成狀態可能會被共用日曆的人看到。變更項目會更新或移除未來的副本。在臺大 One 內僅可檢視 Google"
                                        + " 行程。")));
        a.space(box, 12);
        a.add(
                box,
                a.button(
                        t("Connect and sync", "連結並同步"),
                        true,
                        () -> {
                            if (!planner.equals(owner()) || !store.permission() || a.localReadError)
                                return;
                            if (!a.prefs.contains(a.boardKey())) a.save();
                            String installation =
                                    settings.getString(
                                            "installation", UUID.randomUUID().toString());
                            cancel();
                            scope = "";
                            dates = Collections.emptyMap();
                            settings.edit()
                                    .putString("installation", installation)
                                    .putString("planner", planner)
                                    .putString("target", target.key())
                                    .putString("label", target.display)
                                    .putString("account", target.account)
                                    .putString(
                                            "namespace",
                                            id(installation + planner + target.key())
                                                    .substring(0, 16))
                                    .putInt("send", options(tasks, events, university))
                                    .remove("last")
                                    .remove("conflicts")
                                    .apply();
                            prepare();
                            request(true, 0);
                            redraw();
                            show();
                        }));
    }

    private int options(CheckBox tasks, CheckBox events, CheckBox university) {
        return (tasks.isChecked() ? TASKS : 0)
                | (events.isChecked() ? EVENTS : 0)
                | (university.isChecked() ? UNIVERSITY : 0);
    }

    void forgetStudent() {
        if (settings.getString("planner", "").startsWith("cool-")) clear();
    }

    private void clear() {
        cancel();
        String installation = settings.getString("installation", "");
        settings.edit().clear().putString("installation", installation).apply();
        dates = Collections.emptyMap();
        scope = "";
        CalendarWidget.changed(a);
    }

    private void disconnect() {
        clear();
        a.closeSheet();
        redraw();
        a.toast(t("Google Calendar disconnected", "已中斷 Google 日曆連結"));
    }
}
