package app.ntucool.companion;

import static app.ntucool.companion.Design.*;
import static app.ntucool.companion.HomeLayout.*;

import android.content.SharedPreferences;
import android.view.Gravity;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

final class HomeSettings {
    private final StudentActivity a;
    private HomeLayout draft;

    HomeSettings(StudentActivity a) {
        this.a = a;
    }

    HomeLayout read() {
        SharedPreferences p = a.prefs;
        HomeLayout saved =
                new HomeLayout(
                        p.getString("homeOrder", ""),
                        p.getString("homeHidden", "ACADEMIC"),
                        p.getString("homeLinks", ""),
                        p.getBoolean("mailHome", true));
        saved.rows(Section.MAIL, p.getInt("homeMailRows", DEFAULT_MAIL));
        saved.rows(Section.TASKS, p.getInt("homeTaskRows", DEFAULT_TASKS));
        for (String key : saved.links) saved.rename(key, p.getString("homeLabel." + key, ""));
        return saved;
    }

    void show() {
        draft = read();
        edit(0);
    }

    private void edit(int offset) {
        LinearLayout p = a.sheet(a.t("Customize Home", "自訂首頁"));
        LinearLayout fixed = a.pinnedHeader(p);
        LinearLayout top = a.add(fixed, a.row());
        a.fill(top, a.note(a.t("Drag to reorder. Check what to show.", "拖曳排序，勾選要顯示的項目。")));
        a.fit(top, a.linkButton(a.t("Save layout", "儲存版面"), this::save));
        LinearLayout list = a.add(p, a.card());
        draw(list);
        ScrollView scroll = (ScrollView) p.getParent();
        if (offset > 0) scroll.post(() -> scroll.scrollTo(0, offset));
        a.space(p, 12);
        a.add(
                p,
                a.linkButton(
                        a.t("Reset defaults", "恢復預設"),
                        () -> {
                            draft = new HomeLayout("", "ACADEMIC", "", true);
                            draw(list);
                        }));
    }

    private void draw(LinearLayout list) {
        list.removeAllViews();
        DragRows drag =
                new DragRows(
                        a,
                        (from, to) -> {
                            move(draft.order, from, to);
                            draw(list);
                        });
        for (Section item : draft.order) {
            if (list.getChildCount() > 0) a.rule(list);
            LinearLayout unit = a.add(list, a.column());
            LinearLayout line = a.add(unit, a.pad(a.row(), 10, 2, 1, 2));
            String label = a.t(item.en, item.zh);
            if (item == Section.SHORTCUTS) {
                a.add(line, a.icon(item.icon, BLUE), 19, 19);
                a.space(line, 10);
                a.fill(line, a.text(label, 15, 670, INK));
                LinearLayout options = a.add(unit, a.pad(a.column(), 23, 0, 8, 6));
                DragRows links =
                        new DragRows(
                                a,
                                (from, to) -> {
                                    move(draft.links, from, to);
                                    draw(list);
                                });
                for (int k = 0; k < draft.links.size(); k++) {
                    int slot = k;
                    String id = draft.links.get(k);
                    String name = draft.names.getOrDefault(id, label(id));
                    LinearLayout option = a.add(options, a.row());
                    a.fill(
                            option,
                            a.rowButton(
                                    icon(id),
                                    name,
                                    draft.names.containsKey(id) ? label(id) : null,
                                    BLUE,
                                    () -> pick(list, slot)));
                    a.fit(
                            option,
                            a.tool(
                                    "X",
                                    a.t("Remove ", "移除 ") + name,
                                    MUTED,
                                    16,
                                    40,
                                    () -> {
                                        draft.assign(slot, "");
                                        draw(list);
                                    }));
                    if (draft.links.size() > 1) links.add(option, name);
                }
                if (draft.links.size() < 3)
                    a.add(
                            options,
                            a.linkButton(
                                    a.t("Add shortcut", "新增捷徑")
                                            + "  ("
                                            + draft.links.size()
                                            + "/3)",
                                    () -> pick(list, draft.links.size())));
            } else {
                LinearLayout holder = a.fill(line, a.column());
                CheckBox box = a.loginCheck(holder, label, !draft.hidden.contains(item), BLUE);
                LinearLayout limits = a.add(unit, a.column());
                if (item == Section.MAIL || item == Section.TASKS) {
                    rowLimit(limits, item, label);
                    limits.setVisibility(
                            box.isChecked() ? android.view.View.VISIBLE : android.view.View.GONE);
                }
                box.setOnCheckedChangeListener(
                        (v, on) -> {
                            draft.hide(item, !on);
                            limits.setVisibility(
                                    on ? android.view.View.VISIBLE : android.view.View.GONE);
                        });
            }
            drag.add(unit, line, label);
        }
    }

    private void rowLimit(LinearLayout parent, Section item, String name) {
        LinearLayout line = a.add(parent, a.pad(a.row(), 21, 0, 7, 6));
        a.fill(line, a.note(a.t("Max visible rows", "最多顯示筆數")));
        TextView minus = a.add(line, a.linkButton("−", () -> {}), 44, 44);
        TextView count = a.add(line, a.text("", 16, 680, INK), 34, WRAP);
        count.setGravity(Gravity.CENTER);
        count.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        TextView plus = a.add(line, a.linkButton("+", () -> {}), 44, 44);
        minus.setContentDescription(a.t("Show fewer rows for ", "減少顯示筆數，") + name);
        plus.setContentDescription(a.t("Show more rows for ", "增加顯示筆數，") + name);
        Runnable update =
                () -> {
                    int n = draft.rows(item);
                    count.setText(Integer.toString(n));
                    minus.setEnabled(n > 1);
                    plus.setEnabled(n < MAX_ROWS);
                    minus.setAlpha(minus.isEnabled() ? 1 : 0.35f);
                    plus.setAlpha(plus.isEnabled() ? 1 : 0.35f);
                };
        minus.setOnClickListener(
                v -> {
                    draft.rows(item, draft.rows(item) - 1);
                    update.run();
                });
        plus.setOnClickListener(
                v -> {
                    draft.rows(item, draft.rows(item) + 1);
                    update.run();
                });
        update.run();
    }

    private void save() {
        SharedPreferences.Editor write = a.prefs.edit();
        for (String key : read().links) write.remove("homeLabel." + key);
        for (String key : draft.links)
            if (draft.names.containsKey(key))
                write.putString("homeLabel." + key, draft.names.get(key));
        write.putString("homeOrder", encode(draft.order))
                .putString("homeHidden", encode(draft.hidden))
                .putString("homeLinks", String.join(",", draft.links))
                .putInt("homeMailRows", draft.mailRows)
                .putInt("homeTaskRows", draft.taskRows)
                .putBoolean("mailHome", !draft.hidden.contains(Section.MAIL))
                .apply();
        a.closeSheet();
        a.render(false);
        a.toast(a.t("Home layout saved", "已儲存首頁版面"));
    }

    private void pick(LinearLayout list, int slot) {
        ScrollView scroll = DragRows.ancestor(list);
        int offset = scroll == null ? 0 : scroll.getScrollY();
        new ShortcutPicker(a, draft, slot, () -> edit(offset));
    }

    String label(String id) {
        if (id.startsWith("site.")) return MyNtuSites.find(id.substring(5)).label(a.zh);
        Link link = Link.valueOf(id);
        return a.t(link.en, link.zh);
    }

    private String icon(String id) {
        return id.startsWith("site.")
                ? MyNtuSites.find(id.substring(5)).icon
                : Link.valueOf(id).icon;
    }

    void shortcuts(HomeLayout layout) {
        LinearLayout bar = a.add(a.main, a.row());
        for (String id : layout.links) {
            LinearLayout item =
                    a.add(bar, a.round(a.pad(a.column(), 2, 10), LIGHT, 14, 0), 0, MATCH, 1);
            if (bar.getChildCount() > 1)
                ((LinearLayout.LayoutParams) item.getLayoutParams()).setMarginStart(a.dp(7));
            item.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            a.add(item, a.icon(icon(id), BLUE), 20, 20);
            a.space(item, 4);
            String label = layout.names.getOrDefault(id, label(id));
            TextView caption = a.add(item, a.truncate(a.text(label, 13, 650, BLUE), 2));
            caption.setGravity(Gravity.CENTER);
            a.hit(
                    item,
                    label,
                    () -> {
                        if (id.startsWith("site.")) {
                            a.myNtu.visit(MyNtuSites.find(id.substring(5)));
                            return;
                        }
                        switch (Link.valueOf(id)) {
                            case NEWS:
                                a.go(StudentActivity.NEWS);
                                break;
                            case GRADES:
                                a.go(StudentActivity.GRADES);
                                break;
                            case EVENT:
                                a.edit.event(null, "", a.today());
                                break;
                            case TASKS:
                                a.go(StudentActivity.TASKS);
                                break;
                            case TASK:
                                a.edit.task(null, "", a.today());
                                break;
                            case COURSES:
                                a.go(StudentActivity.COURSES);
                                break;
                            case MYNTU:
                                a.myNtu.show();
                                break;
                            case MAIL:
                                a.go(StudentActivity.MAIL);
                                break;
                            case CALENDAR:
                                a.go(StudentActivity.CALENDAR);
                                break;
                            case SEARCH:
                                a.sections.search();
                                break;
                        }
                    });
        }
        a.space(a.main, 12);
    }
}
