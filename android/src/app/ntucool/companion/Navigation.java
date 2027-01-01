package app.ntucool.companion;

import static app.ntucool.companion.Design.*;
import static app.ntucool.companion.StudentActivity.*;

import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

final class Navigation {
    private static final String ORDER = "navOrder", START = "navStart";
    private final StudentActivity a;
    private NavLayout saved;

    Navigation(StudentActivity a) {
        this.a = a;
        saved = new NavLayout(a.prefs.getString(ORDER, null), a.prefs.getString(START, null));
    }

    boolean visible(String id) {
        return saved.items.contains(id);
    }

    static final java.util.List<String> COURSE_TABS =
            java.util.Collections.unmodifiableList(
                    java.util.Arrays.asList(TASKS, NEWS, GRADES, EVENTS));

    String adjacent(int delta) {
        if (a.dialog != null || a.homework != null || a.isFinishing() || a.isDestroyed()) return "";
        if (SINGLE.equals(a.page))
            return NavLayout.adjacent(
                    COURSE_TABS, COURSE_TABS.contains(a.filter) ? a.filter : TASKS, delta);
        if (MAIL.equals(a.page) && !a.mailbox.canSwipe()
                || GRADES.equals(a.page) && !a.courseFilter.isEmpty()) return "";
        return NavLayout.adjacent(saved.items, a.page, delta);
    }

    void swipe(int delta) {
        String next = adjacent(delta);
        if (next.isEmpty()) return;
        if (SINGLE.equals(a.page)) a.courseTab(next);
        else a.tab(next);
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            a.scroll.setTranslationX(a.dp(32) * delta);
            a.scroll.animate().translationX(0).setDuration(160).start();
        }
    }

    String start() {
        return saved.start();
    }

    String name(String id) {
        switch (id) {
            case HOME:
                return a.t("Home", "首頁");
            case COURSES:
                return a.t("Courses", "課程");
            case TASKS:
                return a.t("Tasks", "待辦");
            case CALENDAR:
                return a.t("Calendar", "行事曆");
            case MAIL:
                return a.t("Mail", "信箱");
            case NEWS:
                return a.t("News", "公告");
            case GRADES:
                return a.t("Grades", "成績");
            case MYNTU:
                return "myNTU";
            case PROFILE:
                return a.t("Profile", "個人選單");
            default:
                return "";
        }
    }

    private String icon(String id) {
        switch (id) {
            case HOME:
                return "House";
            case COURSES:
                return "BookOpen";
            case TASKS:
            case CALENDAR:
                return "CalendarDays";
            case MAIL:
                return "Mail";
            case NEWS:
                return "Megaphone";
            case GRADES:
                return "GraduationCap";
            case MYNTU:
                return "University";
            case PROFILE:
                return "User";
            default:
                return "Ellipsis";
        }
    }

    // Keep core destinations reachable even when the student hides their tabs.
    void shortcuts(LinearLayout root) {
        java.util.List<String> missing = new java.util.ArrayList<>();
        for (String id : NavLayout.DEFAULT.split(",")) if (!visible(id)) missing.add(id);
        if (missing.isEmpty()) return;
        a.space(root, 12);
        LinearLayout list = a.add(root, a.card());
        int remaining = missing.size();
        int columns =
                remaining == 4
                                || a.width() < 350
                                || a.getResources().getConfiguration().fontScale > 1.25f
                        ? 2
                        : 3;
        LinearLayout row = null;
        int count = 0;
        for (String id : missing) {
            if (count % columns == 0) {
                if (row != null) a.rule(list);
                row = a.add(list, a.row());
            }
            count++;
            LinearLayout tile = a.fill(row, a.pad(a.column(), 4, 13));
            tile.setGravity(Gravity.CENTER);
            a.add(tile, a.icon(icon(id), BLUE), 21, 21);
            a.space(tile, 6);
            a.add(tile, a.text(name(id), 13, 660, INK)).setGravity(Gravity.CENTER);
            a.hit(
                    tile,
                    name(id),
                    () -> {
                        a.closeSheet();
                        if (!id.equals(a.page)) a.tab(id);
                    });
        }
    }

    void all() {
        LinearLayout p = a.sheet(a.t("All pages", "所有頁面"));
        LinearLayout list = a.add(p, a.card());
        for (String id : NavLayout.PAGES)
            a.menu(
                    list,
                    icon(id),
                    name(id),
                    id.equals(start()) ? a.t("Starting page", "啟動頁面") : null,
                    () -> {
                        a.closeSheet();
                        a.tab(id);
                    });
        a.add(p, a.linkButton(a.t("Edit bottom bar", "編輯底部導覽列"), this::edit));
    }

    LinearLayout bar() {
        LinearLayout nav = a.pad(a.row(), 4, 0);
        String active = SINGLE.equals(a.page) ? COURSES : a.page;
        int n = saved.items.size(), max = (a.width() - 10) / n;
        for (String id : saved.items) {
            boolean selected = id.equals(active);
            int ink = selected ? BLUE : 0xff62728b;
            LinearLayout tab = a.pad(a.column(), 1, 6, 1, 7);
            tab.setGravity(Gravity.CENTER);
            FrameLayout pill =
                    a.add(
                            tab,
                            a.round(new FrameLayout(a), selected ? 0xffe4edff : CLEAR, 16, 0),
                            Math.min(57, max),
                            31);
            a.place(pill, a.icon(icon(id), ink), 21, 21, Gravity.CENTER, 0, 0);
            a.space(tab, 3);
            TextView v = a.truncate(a.text(name(id), 11, selected ? 750 : 570, ink), 1);
            v.setMaxWidth(a.dp(Math.max(40, max - 5)));
            v.setGravity(Gravity.CENTER);
            a.fit(tab, v);
            tab.setSelected(selected);
            tab.setMinimumHeight(a.dp(62));
            a.fill(nav, a.hit(tab, name(id), () -> a.tab(id)));
            tab.setOnLongClickListener(
                    view -> {
                        edit();
                        return true;
                    });
        }
        return nav;
    }

    void edit() {
        editor(new NavLayout(saved.order(), saved.start()));
    }

    private void editor(NavLayout pending) {
        LinearLayout p = a.sheet(a.t("Bottom bar", "底部導覽列"));
        a.add(
                p,
                a.note(
                        a.t(
                                "Tap a page name to make it your starting page. Use the arrows to"
                                        + " reorder the bar.",
                                "點選頁面名稱即可設為啟動頁面。使用箭頭變更順序。")));
        a.space(p, 12);
        LinearLayout controls = a.add(p, a.column());
        draw(controls, pending);
        a.space(p, 14);
        a.add(
                p,
                a.button(
                        a.t("Save layout", "儲存配置"),
                        true,
                        () -> {
                            saved = pending;
                            a.prefs
                                    .edit()
                                    .putString(ORDER, pending.order())
                                    .putString(START, pending.start())
                                    .apply();
                            a.closeSheet();
                            a.render(true);
                            a.toast(a.t("Starting page · ", "啟動頁面 · ") + name(start()));
                        }));
        a.add(
                p,
                a.linkButton(
                        a.t("Restore defaults", "恢復預設"), () -> editor(new NavLayout(null, null))));
    }

    private void draw(LinearLayout controls, NavLayout pending) {
        controls.removeAllViews();
        LinearLayout list = a.add(controls, a.card());
        int n = pending.items.size();
        for (int i = 0; i < n; i++) {
            if (i > 0) a.rule(list);
            String id = pending.items.get(i);
            boolean first = id.equals(pending.start());
            LinearLayout row = a.add(list, a.pad(a.row(), 5, 3));
            LinearLayout choose = a.fill(row, a.pad(a.row(), 7, 4));
            choose.setMinimumHeight(a.dp(47));
            a.add(choose, a.icon(first ? "CheckCircle2" : "Circle", first ? BLUE : MUTED), 19, 19);
            a.space(choose, 8);
            LinearLayout label = a.fill(choose, a.column());
            a.add(label, a.text(name(id), 14, 670, first ? BLUE : INK));
            if (first) a.add(label, a.text(a.t("Starting page", "啟動頁面"), 12, 530, BLUE));
            a.hit(
                    choose,
                    a.t("Start on ", "設為啟動頁面 ") + name(id),
                    () -> {
                        pending.start(id);
                        draw(controls, pending);
                    });
            choose.setSelected(first);
            for (int direction : new int[] {-1, 1}) {
                View move =
                        a.fit(
                                row,
                                a.tool(
                                        direction < 0 ? "ArrowUp" : "ArrowDown",
                                        (direction < 0
                                                        ? a.t("Move up ", "上移 ")
                                                        : a.t("Move down ", "下移 "))
                                                + name(id),
                                        BLUE,
                                        17,
                                        43,
                                        () -> {
                                            pending.move(id, direction);
                                            draw(controls, pending);
                                        }));
                if (i + direction < 0 || i + direction >= n) move.setVisibility(View.INVISIBLE);
            }
            View remove =
                    a.fit(
                            row,
                            a.tool(
                                    "X",
                                    a.t("Hide ", "隱藏 ") + name(id),
                                    MUTED,
                                    18,
                                    43,
                                    () -> {
                                        pending.toggle(id);
                                        draw(controls, pending);
                                    }));
            if (n == 1) remove.setVisibility(View.INVISIBLE);
        }
        a.space(controls, 15);
        a.section(
                controls,
                a.t("Other pages", "其他頁面"),
                a.pill(n + " / " + NavLayout.LIMIT, BLUE, LIGHT));
        boolean full = n == NavLayout.LIMIT;
        if (full) {
            a.add(
                    controls,
                    a.note(
                            a.t(
                                    "Hide a page above to add another. All pages stay available"
                                            + " from Profile.",
                                    "請先移除上方一個頁面再新增。仍可從個人資料開啟所有頁面。")));
            a.space(controls, 8);
        }
        LinearLayout others = a.add(controls, a.card());
        for (String id : NavLayout.PAGES)
            if (!pending.items.contains(id)) {
                if (others.getChildCount() > 0) a.rule(others);
                LinearLayout row = a.add(others, a.pad(a.row(), 13, 10));
                row.setMinimumHeight(a.dp(48));
                a.add(row, a.icon(icon(id), MUTED), 18, 18);
                a.space(row, 10);
                a.fill(row, a.text(name(id), 14, 600, INK));
                a.add(row, a.icon("Plus", full ? MUTED : BLUE), 18, 18);
                if (full) row.setAlpha(.6f);
                else
                    a.hit(
                            row,
                            a.t("Add ", "新增 ") + name(id),
                            () -> {
                                pending.toggle(id);
                                draw(controls, pending);
                            });
            }
    }
}
