package app.ntucool.companion;

import static app.ntucool.companion.Design.*;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.function.IntConsumer;

/** Native sections and record details shared by the live reader and the labeled sample. */
final class AcademicPanel {
    final Design a;
    private final AcademicRecords data;
    private final LinearLayout content;
    private int selected = -1, limit = 35;
    private LinearLayout filters;

    static void demo(StudentActivity a, MyNtuSites.Site site) {
        LinearLayout box = a.sheet(site.label(a.zh));
        a.fit(box, a.pill(a.t("DEMO  ·  SAMPLE RECORDS", "範例  ·  模擬資料"), BLUE, LIGHT));
        a.space(box, 8);
        new AcademicPanel(a, box, AcademicRecords.example(site.id, a.zh), null);
        a.space(box, 12);
        a.add(
                box,
                a.button(
                        a.t("Open my NTU records", "查看我的臺大紀錄"),
                        true,
                        () -> a.campus.academic(site)));
    }

    AcademicPanel(
            Design activity, LinearLayout parent, AcademicRecords records, IntConsumer action) {
        a = activity;
        data = records;
        if (!data.actions.isEmpty() && action != null) {
            LinearLayout actions = a.add(parent, a.card());
            boolean portfolio = "portfolio".equals(data.kind);
            String name =
                    portfolio
                            ? a.t("Portfolio sections", "學習歷程項目")
                            : a.t("Terms and reports", "學期與報表");
            if (data.groups.isEmpty()) {
                a.add(actions, a.pad(a.title(name, 17), 15, 13));
                choices(actions, action, portfolio);
            } else {
                String summary = String.join("  ·  ", data.actions);
                a.menu(
                        actions,
                        portfolio ? "BookMarked" : "CalendarDays",
                        name,
                        summary.length() <= 50 ? summary : null,
                        () -> {
                            LinearLayout choices = a.sheet(name);
                            choices(a.add(choices, a.card()), action, portfolio);
                        });
            }
            a.space(parent, 12);
        }
        if (data.groups.size() > 1) {
            filters = a.row();
            a.add(parent, a.strip(filters));
            addFilter(-1, a.t("All", "全部"));
            for (int i = 0; i < data.groups.size(); i++) addFilter(i, heading(i));
        }
        content = a.add(parent, a.column());
        show();
    }

    private void choices(LinearLayout menu, IntConsumer action, boolean portfolio) {
        for (int i = 0; i < data.actions.size(); i++) {
            int index = i;
            a.menu(
                    menu,
                    portfolio ? "BookMarked" : "CalendarDays",
                    data.actions.get(i),
                    () -> {
                        a.closeSheet();
                        action.accept(index);
                    });
        }
    }

    String heading(int i) {
        AcademicRecords.Group g = data.groups.get(i);
        if (!g.name.isEmpty()) return g.name;
        if (g.keys.isEmpty() && i == 0) return a.t("Overview", "總覽");
        return a.t("Records ", "紀錄 ") + (i + 1);
    }

    private void addFilter(int index, String label) {
        if (index >= 0) a.space(filters, 7);
        TextView tab = a.fit(filters, a.pad(a.text(label, 13, 690, BLUE), 13, 9));
        tab.setGravity(Gravity.CENTER);
        tab.setMinHeight(a.dp(40));
        tab.setTag(Integer.valueOf(index));
        a.hit(
                tab,
                label,
                () -> {
                    selected = index;
                    limit = 35;
                    show();
                });
    }

    private void show() {
        if (filters != null)
            for (int i = 0; i < filters.getChildCount(); i++) {
                View item = filters.getChildAt(i);
                if (!(item instanceof TextView)) continue;
                boolean active = Integer.valueOf(selected).equals(item.getTag());
                a.round(item, active ? BLUE : FAINT, 12, active ? 0 : LINE);
                ((TextView) item).setTextColor(a.fg(active ? WHITE : INK));
                item.setSelected(active);
            }
        content.removeAllViews();
        int shown = 0;
        for (int i = 0; i < data.groups.size(); i++) {
            if (selected >= 0 && selected != i) continue;
            AcademicRecords.Group g = data.groups.get(i);
            LinearLayout card = null;
            for (List<String> row : g.rows) {
                if (++shown > limit) continue;
                if (card == null) {
                    a.space(content, 16);
                    LinearLayout heading = a.add(content, a.row());
                    a.fill(heading, a.title(heading(i), 17));
                    a.space(heading, 8);
                    a.fit(heading, a.pill("" + g.rows.size(), MUTED, FAINT));
                    a.space(content, 8);
                    card = a.add(content, a.card());
                } else a.rule(card);
                record(card, g, row);
            }
        }
        if (shown > limit) {
            a.space(content, 8);
            a.add(
                    content,
                    a.linkButton(
                            a.t("Show more", "顯示更多"),
                            () -> {
                                limit += 35;
                                show();
                            }));
        }
        if (data.cut) {
            a.space(content, 10);
            a.add(
                    content,
                    a.note(a.t("Some records are too large for this view.", "部分資料過大，無法一次顯示。")));
        }
    }

    private void record(LinearLayout card, AcademicRecords.Group group, List<String> fields) {
        int title = group.primary(fields, a.zh), value = group.highlight(fields, title);
        boolean grades = "grades".equals(data.kind);
        boolean pending = grades && group.pending(fields);
        int status = grades ? group.status(fields, title) : -1;
        LinearLayout line = a.add(card, a.pad(a.row(), 14, 12));
        LinearLayout labels = a.fill(line, a.column());
        String name = group.title(fields, title);
        boolean course = "grades".equals(data.kind) && group.courseName(title);
        a.add(
                labels,
                a.text(
                        course ? Board.displayTitle(name, a.zh) : name,
                        15,
                        670,
                        course ? BLUE : INK));
        if (status >= 0) {
            a.space(labels, 4);
            a.add(labels, a.text(group.statusText(fields, status), 13, 600, MUTED));
        }
        StringBuilder subtitle = new StringBuilder();
        for (int j = 0; j < fields.size(); j++) {
            if (j == value || j == status || group.repeated(fields, title, j)) continue;
            if (subtitle.length() > 0) subtitle.append("   ·   ");
            subtitle.append(group.detail(fields, j));
        }
        TextView summary = null;
        // Grades already have the course title and result. Extra columns belong in details.
        if ("portfolio".equals(data.kind) && subtitle.length() > 0) {
            summary =
                    a.add(
                            labels,
                            a.pad(
                                    a.truncate(a.text(subtitle.toString(), 13, 510, MUTED), 2),
                                    0,
                                    4,
                                    0,
                                    0));
        }
        if (pending && status < 0) {
            a.space(line, 6);
            TextView missing = a.fit(line, a.pill(a.t("Unavailable", "尚無成績"), MUTED, FAINT));
            missing.setMaxWidth(a.dp(Math.max(110, a.contentWidth() / 3)));
        } else if (value >= 0
                && !pending
                && value != status
                && (status < 0 || !fields.get(value).equals(fields.get(status)))) {
            a.space(line, 10);
            TextView score =
                    a.fit(
                            line,
                            a.round(
                                    a.pad(
                                            a.text(
                                                    fields.get(value),
                                                    15,
                                                    760,
                                                    group.keys.isEmpty() ? BLUE : GREEN),
                                            10,
                                            6),
                                    group.keys.isEmpty() ? LIGHT : 0xffe4f7f0,
                                    10,
                                    0));
            score.setMaxWidth(a.dp(Math.max(94, a.contentWidth() / 3)));
        }
        if (subtitle.length() == 0) return;
        a.space(line, 7);
        View arrow = a.add(line, a.icon("ChevronDown", MUTED), 15, 15);
        LinearLayout details = a.add(card, a.pad(a.column(), 14, 0, 14, 12));
        details.setVisibility(View.GONE);
        TextView collapsed = summary;
        a.hit(
                line,
                null,
                () -> {
                    boolean open = details.getVisibility() != View.VISIBLE;
                    if (open && details.getChildCount() == 0)
                        for (int j = 0; j < fields.size(); j++) {
                            if (j == value || j == status || group.repeated(fields, title, j))
                                continue;
                            a.add(
                                    details,
                                    a.pad(a.text(group.detail(fields, j), 14, 540, INK), 0, 4));
                        }
                    if (collapsed != null) collapsed.setVisibility(open ? View.GONE : View.VISIBLE);
                    details.setVisibility(open ? View.VISIBLE : View.GONE);
                    arrow.setRotation(open ? 180f : 0f);
                    line.setSelected(open);
                });
    }
}
