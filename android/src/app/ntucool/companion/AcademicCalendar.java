package app.ntucool.companion;

import static app.ntucool.companion.Design.*;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.net.ssl.HttpsURLConnection;

/** NTU's public academic calendar stays separate from the user's editable courses and events. */
final class AcademicCalendar {
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final StudentActivity a;
    private final SharedPreferences prefs;
    private final TermDates[] loaded = new TermDates[2];
    private final boolean[] busy = new boolean[2];
    private LocalDate month;
    private Dialog sheet;
    private LinearLayout rows, controls;
    private TextView revision;
    private boolean failed;
    private static final long HOUR = 3600000L;

    AcademicCalendar(StudentActivity a) {
        this.a = a;
        prefs = a.getSharedPreferences("university-calendar", Context.MODE_PRIVATE);
    }

    private String t(String en, String zh) {
        return a.t(en, zh);
    }

    boolean visible() {
        return a.prefs.getBoolean("showAcademic", true);
    }

    private int slot() {
        return a.zh ? 1 : 0;
    }

    TermDates data() {
        int id = slot();
        if (loaded[id] != null) return loaded[id];
        return loaded[id] = stored(a, a.zh);
    }

    static TermDates stored(Context context, boolean zh) {
        SharedPreferences prefs =
                context.getSharedPreferences("university-calendar", Context.MODE_PRIVATE);
        String name = TermDates.asset(zh);
        TermDates bundled = null;
        try (InputStream in = context.getAssets().open("mobile/" + name)) {
            bundled =
                    TermDates.parse(
                            new String(TermDates.bytes(in, 1000000), StandardCharsets.UTF_8), zh);
        } catch (Exception ignored) {
        }
        String cache = prefs.getString(name, "");
        if (!cache.isEmpty())
            try {
                TermDates local = TermDates.parse(cache, zh);
                if (bundled == null || local.edition.newer(bundled.edition))
                    bundled = local.withPrior(bundled);
            } catch (Exception ignored) {
            }
        String saved = prefs.getString("prior." + name, "");
        if (bundled != null && !saved.isEmpty())
            try {
                TermDates prior = TermDates.parse(saved, zh);
                if (bundled.prior() == null || prior.edition.newer(bundled.prior().edition))
                    bundled.withPrior(prior);
            } catch (IOException ignored) {
            }
        return bundled;
    }

    List<TermDates.Item> on(LocalDate day) {
        TermDates current = data();
        return current == null ? Collections.emptyList() : current.on(day);
    }

    private static byte[] fetch(String url) throws IOException {
        if (!TermDates.index(true).equals(url)
                && !TermDates.index(false).equals(url)
                && !TermDates.validWorkbook(url)) throw new IOException();
        HttpsURLConnection request = (HttpsURLConnection) new URL(url).openConnection();
        request.setInstanceFollowRedirects(false);
        request.setUseCaches(false);
        request.setConnectTimeout(8500);
        request.setReadTimeout(12000);
        request.setRequestProperty("Accept-Encoding", "identity");
        try {
            if (request.getResponseCode() != 200) throw new IOException();
            try (InputStream stream = request.getInputStream()) {
                return TermDates.bytes(stream, 1600000);
            }
        } finally {
            request.disconnect();
        }
    }

    void check(boolean manual) {
        int id = slot();
        if (busy[id]) return;
        boolean chinese = a.zh;
        String key = TermDates.asset(chinese);
        long now = System.currentTimeMillis();
        String nextKey = "next." + key;
        long next = prefs.getLong(nextKey, 0);
        if (!manual && next > now && next - now <= 24 * HOUR) return;
        if (a.checkSelfPermission(android.Manifest.permission.INTERNET)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) return;
        TermDates previous = data();
        busy[id] = true;
        failed = false;
        updateRevision();
        worker.execute(
                () -> {
                    TermDates result = null;
                    try {
                        result = TermDates.update(previous, chinese, AcademicCalendar::fetch);
                        if (result != previous) {
                            SharedPreferences.Editor save =
                                    prefs.edit().putString(key, result.save());
                            if (result.prior() != null)
                                save.putString("prior." + key, result.prior().save());
                            else save.remove("prior." + key);
                            save.apply();
                        }
                    } catch (IOException | RuntimeException unavailable) {
                        /* Keep the last complete edition. */
                    }
                    final TermDates fresh = result;
                    prefs.edit()
                            .putLong(
                                    nextKey,
                                    System.currentTimeMillis() + (fresh == null ? HOUR : 12 * HOUR))
                            .apply();
                    a.runOnUiThread(
                            () -> {
                                busy[id] = false;
                                if (a.isDestroyed() || a.isFinishing()) return;
                                if (fresh != null) loaded[id] = fresh;
                                if (id != slot()) return;
                                failed = fresh == null;
                                if (fresh != null && fresh != previous) {
                                    CalendarWidget.changed(a);
                                    a.google.prepare();
                                    if (sheet != null && sheet.isShowing()) {
                                        month = initialMonth(fresh);
                                        draw();
                                    }
                                    if (StudentActivity.TASKS.equals(a.page)
                                            || StudentActivity.HOME.equals(a.page)) a.render(true);
                                }
                                updateRevision();
                                if (manual)
                                    a.toast(
                                            failed
                                                    ? t(
                                                            "Couldn’t check NTU. Saved dates are"
                                                                    + " available.",
                                                            "無法確認更新，仍可查看已儲存日期。")
                                                    : fresh == previous
                                                            ? t("Already up to date", "已是最新版")
                                                            : t(
                                                                    "Academic calendar updated",
                                                                    "已更新校行事曆"));
                            });
                });
    }

    private LocalDate initialMonth(TermDates d) {
        LocalDate today = a.today().withDayOfMonth(1);
        return today.isBefore(d.start()) || !today.isBefore(d.first().plusYears(1))
                ? d.first()
                : today;
    }

    private void updateRevision() {
        if (sheet == null || !sheet.isShowing() || revision == null) return;
        TermDates d = data();
        String status =
                busy[slot()]
                        ? t("Checking NTU…", "正在確認更新…")
                        : failed ? t("Offline · ", "離線 · ") : "";
        if (d != null && !busy[slot()]) {
            TermDates.Edition source = month == null ? d.edition : d.forDay(month).edition;
            status +=
                    source.correction == null
                            ? t("Academic year ", "學年度 ") + source.year
                            : t("Corrected ", "更正於 ") + source.correction;
        }
        revision.setText(status);
    }

    void show() {
        TermDates d = data();
        rows = a.sheet(t("Academic calendar", "校行事曆"));
        sheet = a.dialog;
        sheet.setOnDismissListener(
                dialog -> {
                    if (a.dialog == dialog) a.dialog = null;
                    if (sheet == dialog) {
                        sheet = null;
                        rows = controls = null;
                        revision = null;
                    }
                });
        if (d == null) {
            a.add(rows, a.note(t("Saved dates are unavailable.", "目前沒有已儲存的行事曆。")));
            a.add(rows, a.button(t("Refresh", "重新整理"), true, () -> check(true)));
            return;
        }
        LinearLayout fixed = a.pinnedHeader(rows);
        LinearLayout intro = a.add(fixed, a.row());
        LinearLayout title = a.fill(intro, a.column());
        a.add(title, a.text(t("NTU Office of Academic Affairs", "臺大教務處"), 14, 680, INK));
        a.space(title, 3);
        revision = a.add(title, a.text("", 12, 530, MUTED));
        a.fit(
                intro,
                a.tool(
                        "RefreshCw",
                        t("Refresh academic calendar", "更新校行事曆"),
                        BLUE,
                        19,
                        44,
                        () -> check(true)));
        controls = a.add(fixed, a.column());
        month = initialMonth(d);
        draw();
        check(false);
    }

    private void draw() {
        TermDates d = data();
        if (d == null || rows == null || controls == null) return;
        controls.removeAllViews();
        rows.removeAllViews();
        updateRevision();
        LinearLayout bar = a.add(controls, a.row());
        TextView label = a.fill(bar, a.text(a.date(month, "MMMM uuuu", "uuuu年M月"), 17, 720, INK));
        label.setGravity(Gravity.CENTER_VERTICAL);
        a.fit(
                bar,
                a.linkButton(
                        t("Today", "今天"),
                        () -> {
                            month = initialMonth(d);
                            draw();
                        }));
        for (int delta : new int[] {-1, 1}) {
            LocalDate target = month.plusMonths(delta);
            boolean valid = !target.isBefore(d.start()) && target.isBefore(d.first().plusYears(1));
            android.view.View button =
                    a.fit(
                            bar,
                            a.tool(
                                    delta < 0 ? "ChevronLeft" : "ChevronRight",
                                    delta < 0 ? t("Previous month", "上個月") : t("Next month", "下個月"),
                                    INK,
                                    18,
                                    40,
                                    () -> {
                                        month = target;
                                        draw();
                                    }));
            button.setEnabled(valid);
            button.setAlpha(valid ? 1f : .27f);
        }
        LinearLayout strip = a.row();
        android.widget.HorizontalScrollView months = a.add(controls, a.strip(strip));
        for (int n = 0; n < (d.prior() == null ? 12 : 24); n++) {
            LocalDate target = d.start().plusMonths(n);
            boolean current = target.equals(month);
            TextView chip =
                    a.fit(
                            strip,
                            a.pad(
                                    a.text(
                                            a.date(target, "MMM", "M月"),
                                            13,
                                            650,
                                            current ? WHITE : INK),
                                    13,
                                    8));
            chip.setMinHeight(a.dp(38));
            a.round(chip, current ? BLUE : FAINT, 11, 0);
            a.hit(
                    chip,
                    null,
                    () -> {
                        month = target;
                        draw();
                    });
            chip.setSelected(current);
            if (current)
                months.post(() -> months.scrollTo(Math.max(chip.getLeft() - a.dp(40), 0), 0));
            a.space(strip, 6);
        }
        LinearLayout card = a.add(rows, a.card());
        for (TermDates.Item item : d.forDay(month).entries)
            if (item.day.withDayOfMonth(1).equals(month)) row(card, item, true);
        if (card.getChildCount() == 0)
            a.add(rows, a.note(t("No entries this month.", "本月沒有校行事曆項目。")));
        a.space(rows, 14);
        a.add(
                rows,
                a.note(
                        t(
                                "Academic year "
                                        + d.edition.year
                                        + "–"
                                        + (d.edition.year + 1)
                                        + " · "
                                        + d.entries.size()
                                        + " entries",
                                (d.edition.year - 1911) + " 學年度 · " + d.entries.size() + " 筆")));
        a.add(
                rows,
                a.linkButton(
                        t("Official source", "校方原始資料"), () -> a.university(TermDates.index(a.zh))));
        ((ScrollView) rows.getParent()).scrollTo(0, 0);
    }

    private void row(LinearLayout card, TermDates.Item entry, boolean choose) {
        if (card.getChildCount() > 0) a.rule(card);
        LinearLayout line = a.add(card, a.pad(a.row(), 12, 13));
        TextView date =
                a.add(
                        line,
                        a.text(a.date(entry.day, "MMM d\nEEE", "M/d\nEE"), 12, 680, BLUE),
                        59,
                        WRAP);
        date.setGravity(Gravity.CENTER);
        a.space(line, 10);
        a.fill(line, a.text(entry.name, 14, 540, INK));
        if (choose)
            a.hit(
                    line,
                    null,
                    () -> {
                        a.go(StudentActivity.TASKS);
                        a.sections.day(entry.day);
                    });
    }

    void daily(LocalDate day) {
        List<TermDates.Item> items = on(day);
        if (items.isEmpty()) return;
        a.space(a.main, 10);
        a.section(
                a.main,
                t("Academic calendar", "校行事曆"),
                a.linkButton(t("View all", "查看全部"), this::show));
        LinearLayout card = a.add(a.main, a.card());
        for (TermDates.Item item : items) row(card, item, false);
    }

    void home() {
        a.section(
                a.main,
                t("Academic calendar", "校行事曆"),
                a.linkButton(t("View all", "查看全部"), this::show));
        LinearLayout card = a.add(a.main, a.card());
        TermDates d = data();
        int count = 0;
        if (d != null)
            for (TermDates.Item item : d.all())
                if (!item.day.isBefore(a.today())) {
                    row(card, item, true);
                    if (++count == 3) break;
                }
        if (count == 0)
            a.add(a.main, a.note(t("No upcoming university dates.", "目前沒有即將到來的校行事曆項目。")));
        a.space(a.main, 14);
    }
}
