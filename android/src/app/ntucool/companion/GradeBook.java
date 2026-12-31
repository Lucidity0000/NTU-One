package app.ntucool.companion;

import static app.ntucool.companion.Board.*;
import static app.ntucool.companion.Design.*;
import static app.ntucool.companion.StudentActivity.*;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;

import org.json.JSONObject;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The overview, course tab and assignment sheet all use the same per-course records. */
final class GradeBook {
    private final StudentActivity a;
    private final GradeControls controls;
    private int overviewOffset, overviewLimit = 35;

    GradeBook(StudentActivity activity) {
        a = activity;
        controls = new GradeControls(a);
    }

    private String t(String en, String zh) {
        return a.t(en, zh);
    }

    private static String num(double value) {
        if (!Double.isFinite(value)) return "—";
        return BigDecimal.valueOf(value)
                .setScale(2, RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString();
    }

    static String percent(double value) {
        if (!Double.isFinite(value)) return "—";
        if (value > 0 && value < 0.05) return "<0.1%";
        return String.format(Locale.US, "%.1f%%", value);
    }

    private String points(GradeStats stats) {
        return t(
                num(stats.earned) + " / " + num(stats.possible) + " pts",
                num(stats.earned) + " / " + num(stats.possible) + " 分");
    }

    private String count(int value) {
        return t(value + (value == 1 ? " score" : " scores"), value + " 筆成績");
    }

    private void open(String course) {
        overviewOffset = a.scroll.getScrollY();
        overviewLimit = a.limit;
        a.selectCourse(course);
    }

    boolean back() {
        if (a.courseFilter.isEmpty()) return false;
        a.courseFilter = "";
        a.limit = overviewLimit;
        a.render(false);
        android.widget.ScrollView list = a.scroll;
        list.post(
                () -> {
                    if (list == a.scroll) list.scrollTo(0, overviewOffset);
                });
        return true;
    }

    void show() {
        JSONObject selected = a.board.find(COURSES, a.courseFilter);
        if (selected == null) a.courseFilter = "";
        a.pageTitle(
                t("Grades", "成績"),
                a.plus(t("Add grade", "新增成績"), () -> a.edit.grade(null, a.courseFilter)));
        if (selected != null) {
            a.add(a.main, a.text(str(selected, "code"), 13, 730, a.color(selected)));
            a.space(a.main, 4);
            a.add(a.main, a.title(a.label(selected), 20));
            a.space(a.main, 13);
            List<JSONObject> grades = a.board.rows(GRADES, a.courseFilter);
            course(selected, grades);
            a.loadMore(grades.size());
            return;
        }
        List<JSONObject> courses = a.board.rows(COURSES, null);
        if (courses.isEmpty()) {
            a.empty(
                    a.main,
                    "GraduationCap",
                    t("No courses yet", "尚無課程"),
                    t("Add a course to start recording scores.", "新增課程後即可開始記錄成績。"),
                    t("Add course", "新增課程"),
                    () -> a.edit.course(null));
        } else {
            Map<String, List<JSONObject>> byCourse = new HashMap<>();
            for (JSONObject g : a.board.rows(GRADES, null))
                byCourse.computeIfAbsent(str(g, "courseId"), k -> new ArrayList<>()).add(g);
            // Put courses with results first, preserving the pinned order in each group.
            courses.sort(
                    java.util.Comparator.comparing(
                            c ->
                                    !byCourse.containsKey(str(c, "id"))
                                            && !Double.isFinite(GradeStats.current(c))));
            a.add(a.main, a.text(t("By course", "各課程成績"), 15, 710, INK));
            a.space(a.main, 5);
            a.add(
                    a.main,
                    a.text(
                            t(
                                    "Choose a course to set category and item weights, add grades"
                                            + " or try what-if scores.",
                                    "選擇課程後可設定類別和項目權重、新增成績或試算分數。"),
                            13,
                            510,
                            MUTED));
            a.space(a.main, 14);
            for (int i = 0; i < Math.min(courses.size(), a.limit); i++) {
                JSONObject c = courses.get(i);
                List<JSONObject> group =
                        byCourse.getOrDefault(str(c, "id"), java.util.Collections.emptyList());
                overview(c, GradeStats.of(group), new GradePlan(c, group));
                a.space(a.main, 11);
            }
            a.loadMore(courses.size());
        }
        official(null);
        MyNtuSites.Site records = MyNtuSites.find("grades");
        if (records != null) {
            a.add(
                    a.main,
                    a.linkButton("myNTU · " + records.label(a.zh), () -> a.myNtu.visit(records)));
        }
    }

    private void overview(JSONObject c, GradeStats stats, GradePlan plan) {
        int color = a.color(c);
        double current = GradeStats.current(c);
        double estimate = plan.current();
        boolean reported = Double.isFinite(current), hasPoints = Double.isFinite(estimate);
        LinearLayout card = a.add(a.main, a.pad(a.card(), 16, 14));
        LinearLayout row = a.add(card, a.row());
        LinearLayout left = a.fill(row, a.column());
        a.add(left, a.truncate(a.text(str(c, "code"), 12, 740, color), 1));
        a.space(left, 4);
        a.add(left, a.truncate(a.text(a.label(c), 16, 730, INK), 2));
        if (hasPoints || reported) {
            a.space(row, 8);
            a.fit(row, a.text(percent(reported ? current : estimate), 19, 760, INK));
        }
        a.space(row, 6);
        a.add(row, a.icon("ChevronRight", MUTED), 17, 17);
        a.space(card, 10);
        if (hasPoints || reported) {
            meter(card, reported ? current : estimate, color);
            a.space(card, 9);
        }
        String note =
                reported
                        ? t("COOL grade", "COOL 成績")
                        : hasPoints ? t("Estimate so far", "目前試算") : t("No scores yet", "尚無成績");
        if (reported && hasPoints) note += t("  ·  Estimate ", "  ·  試算 ") + percent(estimate);
        if (plan.pending > 0)
            note += t("  ·  " + plan.pending + " pending", "  ·  " + plan.pending + " 項待評分");
        if (stats.count > 0) note += "  ·  " + points(stats);
        if (!plan.valid()) note += t("  ·  Check weights", "  ·  請檢查權重");
        a.add(card, a.text(note, 12.5f, 560, MUTED));
        a.hit(card, null, () -> open(str(c, "id")));
    }

    private void meter(LinearLayout parent, double pct, int color) {
        LinearLayout bar = a.add(parent, a.round(a.row(), 0xffe9eef6, 4, 0), MATCH, 6);
        float fraction = (float) Math.max(0, Math.min(1, pct / 100));
        bar.setWeightSum(1);
        if (fraction > 0) a.add(bar, a.round(new View(a), color, 4, 0), 0, MATCH, fraction);
        bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private void summary(JSONObject course, GradePlan plan, GradeStats stats) {
        LinearLayout panel = a.add(a.main, a.pad(a.card(), 16, 15));
        double current = GradeStats.current(course);
        if (Double.isFinite(current)) {
            valueLine(panel, t("Current grade on COOL", "COOL 目前成績"), percent(current), BLUE);
            a.space(panel, 12);
            a.rule(panel);
            a.space(panel, 12);
        }
        if (!plan.valid()) {
            a.add(
                    panel,
                    a.text(
                            t(
                                    "Weights exceed the course or category limit. Adjust them to"
                                            + " calculate an estimate.",
                                    "權重超過課程或類別的上限。請先調整權重再進行試算。"),
                            14,
                            650,
                            RED));
        } else {
            valueLine(
                    panel,
                    t("Estimate so far", "目前試算"),
                    Double.isFinite(plan.current()) ? percent(plan.current()) : "—",
                    INK);
            a.space(panel, 5);
            a.add(
                    panel,
                    a.text(
                            t("Scored work only · ", "僅計已評分項目 · ")
                                    + percent(plan.covered)
                                    + t(" of course", " 課程權重"),
                            13,
                            560,
                            MUTED));
            a.space(panel, 10);
            meter(panel, plan.covered, a.color(course));
            a.space(panel, 11);
            a.add(
                    panel,
                    a.text(
                            t("Earned toward final  ", "已取得總成績  ") + num(plan.earned) + " / 100",
                            14,
                            680,
                            INK));
            a.space(panel, 4);
            a.add(
                    panel,
                    a.text(
                            t("Remaining ", "剩餘 ")
                                    + percent(plan.outstanding())
                                    + t(
                                            "  ·  " + plan.pending + " pending",
                                            "  ·  " + plan.pending + " 項待評分"),
                            13,
                            550,
                            MUTED));
            if (plan.forecasts > 0 && plan.forecastWeight > GradePlan.EPS) {
                a.space(panel, 12);
                valueLine(
                        panel,
                        t("With what-if scores", "加入試算得分"),
                        percent(plan.projection()),
                        BLUE);
                a.space(panel, 5);
                a.add(
                        panel,
                        a.text(
                                t("Based on ", "已計入 ")
                                        + percent(plan.covered + plan.forecastWeight)
                                        + t(" of course weight.", " 的課程權重。"),
                                13,
                                560,
                                MUTED));
            }
            double remaining = Math.max(0, plan.outstanding() - plan.forecastWeight);
            double floor = plan.earned + plan.forecast;
            if (remaining > GradePlan.EPS && plan.covered + plan.forecastWeight > GradePlan.EPS) {
                a.space(panel, 8);
                a.add(
                        panel,
                        a.text(
                                t("Final range  ", "期末範圍  ")
                                        + num(floor)
                                        + "–"
                                        + num(floor + remaining)
                                        + t(" / 100", " 分"),
                                14,
                                680,
                                INK));
                a.space(panel, 4);
                a.add(
                        panel,
                        a.text(
                                t("Assumes 0–100% on remaining work.", "假設其餘項目得分為滿分的 0–100%。"),
                                12,
                                510,
                                MUTED));
            }
            if (plan.unassigned > GradePlan.EPS && !plan.items.isEmpty()) {
                a.space(panel, 8);
                a.add(
                        panel,
                        a.text(
                                percent(plan.unassigned)
                                        + t(
                                                " has no allocation. Check category totals and"
                                                        + " missing points.",
                                                " 尚未分配，請檢查類別權重與各項滿分。"),
                                13,
                                620,
                                RED));
            }
        }
        if (Double.isFinite(stats.percent)) {
            a.space(panel, 12);
            a.rule(panel);
            a.space(panel, 10);
            a.add(
                    panel,
                    a.text(
                            t("Recorded points  ", "原始得分  ")
                                    + points(stats)
                                    + " · "
                                    + percent(stats.percent),
                            14,
                            650,
                            INK));
            a.space(panel, 4);
            a.add(
                    panel,
                    a.text(
                            count(stats.count) + t(" · Before weighting", " · 未套用權重"),
                            12.5f,
                            540,
                            MUTED));
        }
        a.space(panel, 13);
        a.add(
                panel,
                a.button(
                        t("Categories & weights", "類別與權重"),
                        false,
                        () -> controls.categories(course)));
        a.space(a.main, 10);
        a.add(
                a.main,
                a.note(
                        t(
                                "Tap an item to adjust its share or estimate a missing score. Local"
                                        + " estimates may differ from COOL.",
                                "點選項目即可調整佔比或試算未公布的成績。本機試算可能與 COOL 不同。")));
        if (course.optBoolean("gradeDropRules")) {
            a.space(a.main, 8);
            a.add(
                    a.main,
                    a.note(
                            t(
                                    "This course has drop rules. Exclude dropped scores in item"
                                            + " settings when COOL does not mark them.",
                                    "此課程設有捨棄成績規則。若 COOL 未標示，請在項目設定中自行排除。")));
        }
        a.space(a.main, 14);
    }

    void course(JSONObject course, List<JSONObject> list) {
        String cid = GradeRefresh.scope(course);
        if (a.sync.active() && !cid.isEmpty()) {
            LinearLayout row = a.add(a.main, a.row());
            a.fill(row, a.text(a.sync.gradeMessage(cid), 12, 560, MUTED));
            a.fit(row, a.linkButton(t("Refresh grades", "更新成績"), a.sync::refresh));
            a.space(a.main, 5);
        }
        GradeStats stats = GradeStats.of(list);
        GradePlan plan = new GradePlan(course, list);
        summary(course, plan, stats);
        if (stats.omitted > 0) {
            a.add(
                    a.main,
                    a.note(
                            t(
                                    "Excluded scores are listed below and left out of the point"
                                            + " total.",
                                    "下列不列入計分的成績已從總得分中排除。")));
            a.space(a.main, 12);
        }
        if (list.isEmpty()) {
            a.add(a.main, a.note(t("No individual scores yet.", "尚無單項成績。")));
            a.space(a.main, 10);
        } else {
            a.add(a.main, a.text(t("Assignments & exams", "作業與考試"), 15, 700, INK));
            a.space(a.main, 10);
            LinearLayout rows = a.add(a.main, a.card());
            for (int i = 0; i < Math.min(a.limit, list.size()); i++) {
                if (i > 0) a.rule(rows);
                row(rows, list.get(i), plan.items.get(GradePlan.key(list.get(i))), plan.valid());
            }
        }
        if (!cid.isEmpty() || !courseUrl(str(course, "url")).isEmpty()) official(course);
    }

    private void official(JSONObject course) {
        String cid = GradeRefresh.scope(course);
        String root =
                course == null
                        ? PORTAL
                        : cid.isEmpty()
                                ? courseUrl(str(course, "url"))
                                : PORTAL + "/courses/" + cid;
        a.space(a.main, 10);
        a.add(
                a.main,
                a.linkButton(
                        t("View grades on NTU COOL", "在 NTU COOL 查看成績"),
                        () -> a.university(root + "/grades")));
    }

    private void valueLine(LinearLayout parent, String label, String value, int color) {
        LinearLayout line = a.add(parent, a.row());
        a.fill(line, a.text(label, 15, 680, INK));
        a.space(line, 8);
        a.fit(line, a.text(value, 23, 780, color));
    }

    private String date(JSONObject g) {
        if (str(g, "date").isEmpty()) return "";
        return (g.optBoolean("virtual")
                        ? t("Due ", "截止 ")
                        : g.optBoolean("importDate") ? t("Imported ", "匯入於 ") : "")
                + a.relative(str(g, "date"));
    }

    private String gradeText(GradePlan.Item item) {
        if (item.known()) return num(item.score) + " / " + num(item.total);
        if (item.projected()) return num(item.target) + " / " + num(item.total);
        if (Double.isFinite(item.score)) return num(item.score) + t(" pts", " 分");
        return t("Pending", "待評分");
    }

    private String contribution(GradePlan.Item item, boolean valid) {
        if (item.excluded) return t("Excluded from estimate", "不列入試算");
        if (!valid) return t("Check weights", "請檢查權重");
        if (item.bonus()) return t("Bonus  +", "加分  +") + num(item.bonus) + t(" pts", " 分");
        return percent(item.weight)
                + t(" of final", " 總成績")
                + (Double.isFinite(item.contribution())
                        ? " · " + num(item.contribution()) + t(" pts", " 分")
                        : "");
    }

    private void row(LinearLayout parent, JSONObject g, GradePlan.Item item, boolean valid) {
        LinearLayout r = a.add(parent, a.pad(a.row(), 14, 14));
        LinearLayout left = a.fill(r, a.column());
        a.add(left, a.truncate(a.text(a.label(g), 15, 690, INK), 2));
        a.space(left, 5);
        String category = item.category.label(a.zh);
        if (valid && Double.isFinite(item.category.fixed))
            category += " · " + percent(item.category.fixed);
        a.add(left, a.truncate(a.text(category, 12, 580, MUTED), 1));
        a.space(left, 3);
        a.add(left, a.text(contribution(item, valid), 12, 550, MUTED));
        JSONObject data = GradeStats.distribution(g);
        if (data != null) {
            a.space(left, 5);
            double avg = data.optDouble("mean");
            LinearLayout info = a.add(left, a.row());
            a.add(info, a.icon("ChartNoAxesColumn", BLUE), 15, 15);
            a.space(info, 4);
            a.fill(
                    info,
                    a.text(
                            Double.isFinite(avg)
                                    ? t("Class mean " + num(avg), "班平均 " + num(avg))
                                    : t("Class statistics", "班級統計"),
                            12.5f,
                            650,
                            BLUE));
        }
        a.space(r, 7);
        LinearLayout score = a.fit(r, a.column());
        score.setGravity(Gravity.END);
        a.fit(score, a.text(gradeText(item), 14, 720, INK));
        a.space(score, 4);
        String caption =
                item.bonus()
                        ? t("Bonus", "加分")
                        : item.known()
                                ? percent(100 * item.score / item.total)
                                : item.projected()
                                        ? t("What-if", "試算")
                                        : item.total >= 0.01
                                                ? t("Out of ", "滿分 ") + num(item.total)
                                                : t("No total", "未設定滿分");
        a.fit(
                score,
                a.text(
                        caption,
                        12.5f,
                        610,
                        item.known() ? GREEN : item.projected() ? BLUE : MUTED));
        a.space(r, 6);
        a.add(r, a.icon("ChevronRight", MUTED), 16, 16);
        a.hit(r, null, () -> detail(g));
    }

    void task(LinearLayout p, JSONObject task, Runnable saveDraft) {
        double possible = GradeStats.possible(task);
        String url = link(str(task, "url"));
        if (!url.isEmpty()) {
            for (JSONObject g : a.board.rows(GRADES, str(task, "courseId"))) {
                if (url.equals(str(g, "url")) && str(g, "courseId").equals(str(task, "courseId"))) {
                    a.menu(
                            p,
                            "GraduationCap",
                            g.has("score")
                                    ? t("Score", "成績")
                                            + "  "
                                            + num(g.optDouble("score"))
                                            + " / "
                                            + num(g.optDouble("total"))
                                    : t("Pending score", "尚未評分"),
                            GradeStats.distribution(g) != null
                                    ? t("View class statistics", "查看班級統計")
                                    : t("View result", "查看詳情"),
                            () -> {
                                saveDraft.run();
                                detail(g);
                            });
                    a.space(p, 13);
                    return;
                }
            }
        }
        if (Double.isFinite(possible)) {
            a.add(p, a.text(t("Points possible  ", "滿分  ") + num(possible), 14, 640, INK));
            a.space(p, 14);
        }
    }

    void detail(JSONObject g) {
        JSONObject course = a.board.course(g);
        if (course == null) return;
        GradePlan plan = new GradePlan(course, a.board.rows(GRADES, str(g, "courseId")));
        GradePlan.Item item = plan.items.get(GradePlan.key(g));
        if (item == null) return;
        double got = item.score, total = item.total;
        LinearLayout p = a.sheet(a.label(g));
        a.add(
                p,
                a.text(
                        a.label(course) + (date(g).isEmpty() ? "" : "  ·  " + date(g)),
                        13,
                        570,
                        MUTED));
        a.space(p, 15);
        LinearLayout box = a.add(p, a.pad(a.round(a.column(), LIGHT, 14, 0), 15, 15));
        valueLine(
                box,
                item.projected() ? t("What-if", "試算") : t("Your score", "你的得分"),
                gradeText(item),
                BLUE);
        a.space(box, 6);
        a.add(
                box,
                a.text(
                        item.category.label(a.zh) + " · " + contribution(item, plan.valid()),
                        14,
                        660,
                        INK));
        if (item.total >= 0.01 && !item.known() && !item.projected()) {
            a.space(box, 5);
            a.add(box, a.text(t("Points possible  ", "滿分  ") + num(item.total), 13, 550, MUTED));
        }
        a.space(p, 12);
        a.add(
                p,
                a.button(
                        t("Adjust weight & estimate", "調整權重與試算"),
                        false,
                        () -> controls.estimate(g)));
        a.space(p, 17);
        JSONObject stats = GradeStats.distribution(g);
        if (stats != null && item.known()) distribution(p, stats, got, total);
        else if (a.connected && g.has("coolSync")) {
            a.add(
                    p,
                    a.note(
                            t(
                                    "COOL has no class statistics available for this score.",
                                    "COOL 未提供此項成績的班級統計。")));
            a.space(p, 14);
        }
        if (!link(str(g, "url")).isEmpty()) {
            a.add(
                    p,
                    a.button(
                            t("Open assignment on COOL", "在 COOL 查看作業"),
                            true,
                            () -> a.university(str(g, "url"))));
            a.space(p, 8);
        }
        if (!g.optBoolean("virtual"))
            a.add(
                    p,
                    a.button(
                            t("Edit local grade", "編輯本機成績"),
                            false,
                            () -> a.edit.grade(g, str(g, "courseId"))));
    }

    private void distribution(LinearLayout p, JSONObject stats, double score, double total) {
        a.add(
                p,
                a.title(
                        a.demo
                                ? t("Sample class statistics", "範例班級統計")
                                : t("Class statistics", "班級統計"),
                        17));
        double mean = stats.optDouble("mean");
        if (Double.isFinite(mean)) {
            a.space(p, 6);
            double delta = score - mean;
            String difference = num(Math.abs(delta));
            String message =
                    "0".equals(difference)
                            ? t("At the class mean", "與班平均相同")
                            : t(
                                    difference
                                            + ("1".equals(difference) ? " point" : " points")
                                            + (delta > 0 ? " above" : " below")
                                            + " the class mean",
                                    (delta > 0 ? "高於" : "低於") + "班平均 " + difference + " 分");
            a.add(p, a.text(message, 14, 640, GREEN));
        }
        a.space(p, 12);
        LinearLayout block = a.add(p, a.pad(a.card(), 14, 13));
        if (stats.has("min") && stats.has("max")) {
            a.add(block, new RangePlot(stats, score, total), MATCH, 32);
            LinearLayout key = a.add(block, a.row());
            mark(key, BLUE, t("You", "你的得分"));
            if (stats.has("median")) mark(key, GREEN, t("Median", "中位數"));
            mark(key, 0xff9baeca, t("Range", "全距"));
            a.space(block, 12);
            a.rule(block);
            a.space(block, 11);
        }
        String[] fields = {"min", "median", "max", "lower_q", "mean", "upper_q"};
        String[] titles = {
            t("Low", "最低分"),
            t("Median", "中位數"),
            t("High", "最高分"),
            t("Lower quartile", "下四分位數"),
            t("Mean", "平均分"),
            t("Upper quartile", "上四分位數")
        };
        int n = 0,
                columns =
                        a.width() < 355 || a.getResources().getConfiguration().fontScale > 1.15f
                                ? 2
                                : 3;
        LinearLayout line = null;
        for (int i = 0; i < fields.length; i++) {
            if (!stats.has(fields[i])) continue;
            if (n % columns == 0) {
                if (n > 0) a.space(block, 14);
                line = a.add(block, a.row());
                line.setGravity(Gravity.TOP);
            }
            LinearLayout cell = a.fill(line, a.pad(a.column(), 2, 0));
            a.add(cell, a.text(titles[i], 12, 520, MUTED));
            a.space(cell, 3);
            a.add(cell, a.text(num(stats.optDouble(fields[i])), 16, 710, INK));
            n++;
        }
        a.space(p, 16);
    }

    private void mark(LinearLayout row, int color, String name) {
        LinearLayout key = a.fill(row, a.row());
        key.setGravity(Gravity.CENTER);
        a.add(key, a.round(new View(a), color, 5, 0), 9, 9);
        a.space(key, 5);
        a.fit(key, a.text(name, 12, 580, MUTED));
    }

    /** Numeric labels and the legend stay in Android views so TalkBack can read them. */
    private final class RangePlot extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final double low, high, student, middle, axisMax;

        RangePlot(JSONObject stats, double score, double total) {
            super(a);
            low = stats.optDouble("min");
            high = stats.optDouble("max");
            middle = stats.optDouble("median");
            student = score;
            axisMax = Math.max(total, Math.max(high, student));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            paint.setStrokeCap(Paint.Cap.ROUND);
        }

        private float x(double value) {
            return a.dp(8) + (float) (value / axisMax) * (getWidth() - a.dp(16));
        }

        @Override
        protected void onDraw(Canvas c) {
            float y = getHeight() / 2f;
            paint.setStrokeWidth(a.dp(5));
            paint.setColor(0xffe8eef6);
            c.drawLine(x(0), y, x(axisMax), y, paint);
            paint.setColor(0xff9baeca);
            paint.setStrokeWidth(a.dp(8));
            c.drawLine(x(low), y, x(high), y, paint);
            if (Double.isFinite(middle)) {
                paint.setColor(GREEN);
                paint.setStrokeWidth(a.dp(3));
                c.drawLine(x(middle), y - a.dp(10), x(middle), y + a.dp(10), paint);
            }
            paint.setColor(WHITE);
            c.drawCircle(x(student), y, a.dp(8), paint);
            paint.setColor(BLUE);
            c.drawCircle(x(student), y, a.dp(6), paint);
        }
    }
}
