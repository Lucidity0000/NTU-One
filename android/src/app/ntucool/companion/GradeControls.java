package app.ntucool.companion;

import static app.ntucool.companion.Board.*;
import static app.ntucool.companion.Design.*;
import static app.ntucool.companion.StudentActivity.*;

import android.app.AlertDialog;
import android.text.InputType;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Native editors stage all changes until their course-wide weight checks pass. */
final class GradeControls {
    final StudentActivity a;

    GradeControls(StudentActivity activity) {
        a = activity;
    }

    private String t(String en, String zh) {
        return a.t(en, zh);
    }

    private static String num(double n) {
        return Double.isFinite(n) ? BigDecimal.valueOf(n).stripTrailingZeros().toPlainString() : "";
    }

    private EditText amount(LinearLayout box, String label, double n, String hint) {
        EditText field = a.field(box, label, num(n), hint, false, 12);
        field.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        return field;
    }

    private String input(EditText field) {
        return field.getText().toString().trim();
    }

    private double weight(EditText field) {
        try {
            return GradePlan.readWeight(input(field));
        } catch (NumberFormatException invalid) {
            field.requestFocus();
            field.setError(
                    t("Use 0–100, up to four decimals, or leave blank.", "請輸入 0–100，最多四位小數，或留白。"));
            throw invalid;
        }
    }

    private GradePlan plan(JSONObject course) {
        return new GradePlan(course, a.board.rows(GRADES, str(course, "id")));
    }

    private boolean valid(GradePlan previous, GradePlan next) {
        if (next.valid() || !previous.valid() && next.overrun < previous.overrun - GradePlan.EPS)
            return true;
        for (GradePlan.Category c : next.groups.values()) {
            if (c.assigned > c.fixed + GradePlan.EPS) {
                a.toast(
                        c.label(a.zh)
                                + t(" · Item weights exceed the category's ", " · 項目權重超過類別的 ")
                                + num(c.fixed)
                                + "%");
                return false;
            }
        }
        a.toast(
                t(
                        "Weights exceed 100%. Lower another weight or leave it automatic.",
                        "權重總和超過 100%。請降低其他權重或留白自動分配。"));
        return false;
    }

    private void save(JSONObject course) {
        a.board.add(COURSES, course);
        a.changed();
        a.toast(t("Saved on this device", "已儲存於此裝置"));
    }

    void categories(JSONObject course) {
        GradePlan plan = plan(course);
        LinearLayout p = a.sheet(t("Categories & weights", "類別與權重"));
        a.add(p, a.text(a.label(course), 15, 700, INK));
        a.space(p, 10);
        a.add(
                p,
                a.note(
                        t(
                                "Both category and item percentages refer to the final grade."
                                        + " Automatic items split the remaining weight by points"
                                        + " possible. Unscored work keeps its share.",
                                "類別與項目的百分比皆為佔總成績比例。自動項目依滿分比例分配剩餘權重，尚未評分的項目也會保留比例。")));
        a.space(p, 12);
        a.add(
                p,
                a.text(
                        t("Fixed weights  ", "固定權重  ")
                                + GradeBook.percent(plan.committed)
                                + " / 100%",
                        15,
                        680,
                        plan.valid() ? INK : RED));
        a.space(p, 12);
        LinearLayout card = a.add(p, a.card());
        for (GradePlan.Category c : plan.groups.values()) {
            String desc =
                    Double.isFinite(c.fixed)
                            ? num(c.fixed) + "%"
                            : t("Auto", "自動") + " · " + GradeBook.percent(c.weight);
            if (!c.edited && c.id.startsWith("cool-")) desc += " · COOL";
            if (plan.valid() && c.covered > GradePlan.EPS)
                desc += t(" · Earned ", " · 已取得 ") + GradeBook.percent(c.earned);
            a.menu(
                    card,
                    "Pencil",
                    c.label(a.zh),
                    desc + t(" · " + c.count + " items", " · " + c.count + " 項"),
                    () -> category(course, c));
        }
        a.space(p, 14);
        a.add(p, a.button(t("Add category", "新增類別"), true, () -> category(course, null)));
        if (course.has(GradePlan.CATEGORIES) || course.has(GradePlan.SETTINGS)) {
            a.add(
                    p,
                    a.linkButton(
                            t("Reset weighting and estimates", "重設權重與試算"),
                            () ->
                                    a.confirm(
                                            t("Reset this course?", "重設這門課的試算？"),
                                            t(
                                                    "Remove your category, weight and what-if"
                                                        + " settings for this course. Scores and"
                                                        + " custom entries will stay.",
                                                    "移除這門課自訂的類別、權重與試算設定，保留所有成績和自訂項目。"),
                                            t("Reset", "重設"),
                                            true,
                                            () -> {
                                                JSONObject updated = copy(course);
                                                updated.remove(GradePlan.CATEGORIES);
                                                updated.remove(GradePlan.SETTINGS);
                                                save(updated);
                                            })));
        }
    }

    private void category(JSONObject course, GradePlan.Category prior) {
        boolean fresh = prior == null;
        String id = fresh ? "local-" + UUID.randomUUID().toString() : prior.id;
        GradePlan previous = plan(course);
        LinearLayout p = a.sheet(fresh ? t("Add category", "新增類別") : t("Edit category", "編輯類別"));
        EditText name =
                a.field(
                        p,
                        t("Category", "類別"),
                        fresh ? "" : prior.label(a.zh),
                        t("Exams", "考試"),
                        false,
                        80);
        EditText field =
                amount(
                        p,
                        t("Share of final grade (%)", "佔總成績比例 (%)"),
                        fresh ? Double.NaN : prior.fixed,
                        t("Automatic", "自動分配"));
        a.add(
                p,
                a.note(
                        t(
                                "Leave blank to split the remaining course weight by points. Enter"
                                        + " 0 to give this category no weight.",
                                "留白可依滿分比例分配課程剩餘權重，輸入 0 表示此類別不計分。")));
        if (!fresh && prior.assigned > 0) {
            a.space(p, 7);
            a.add(
                    p,
                    a.text(
                            t("Fixed items  ", "項目已固定  ") + GradeBook.percent(prior.assigned),
                            14,
                            640,
                            INK));
        }
        a.space(p, 14);
        a.add(
                p,
                a.button(
                        t("Save category", "儲存類別"),
                        true,
                        () -> {
                            String title = input(name);
                            if (title.isEmpty()) {
                                name.setError(t("Required", "必填"));
                                return;
                            }
                            for (GradePlan.Category c : previous.groups.values())
                                if (!id.equals(c.id) && title.equalsIgnoreCase(c.label(a.zh))) {
                                    name.setError(
                                            t("Choose a different category name.", "請使用不同的類別名稱。"));
                                    return;
                                }
                            double w;
                            try {
                                w = weight(field);
                            } catch (NumberFormatException invalid) {
                                return;
                            }
                            JSONObject item = put(new JSONObject(), "name", title);
                            if (Double.isFinite(w)) put(item, "weight", w);
                            JSONObject updated = copy(course);
                            GradePlan.replace(updated, GradePlan.CATEGORIES, id, item);
                            if (updated.optJSONArray(GradePlan.CATEGORIES).length()
                                    > GradePlan.GROUP_LIMIT) {
                                a.toast(
                                        t(
                                                "Up to 100 custom categories per course.",
                                                "每門課最多可自訂 100 個類別。"));
                                return;
                            }
                            if (valid(previous, plan(updated))) save(updated);
                        }));
        if (!fresh && prior.edited)
            a.add(
                    p,
                    a.linkButton(
                            prior.custom
                                    ? t("Remove category", "移除類別")
                                    : t("Restore default", "還原預設值"),
                            () -> {
                                JSONObject updated = copy(course);
                                GradePlan.replace(updated, GradePlan.CATEGORIES, id, null);
                                if (prior.custom) {
                                    JSONArray items = updated.optJSONArray(GradePlan.SETTINGS);
                                    for (int i = 0; items != null && i < items.length(); i++) {
                                        JSONObject e = items.optJSONObject(i);
                                        if (id.equals(str(e, "category"))) e.remove("category");
                                    }
                                }
                                if (valid(previous, plan(updated))) save(updated);
                            }));
    }

    void estimate(JSONObject row) {
        JSONObject course = a.board.course(row);
        if (course == null) return;
        LinearLayout p = a.sheet(t("Item settings", "項目設定"));
        a.add(p, a.text(a.label(row), 16, 700, INK));
        a.space(p, 14);
        Fields fields = new Fields(p, str(course, "id"), row, true);
        a.add(
                p,
                a.button(
                        t("Save estimate", "儲存試算"),
                        true,
                        () -> {
                            JSONObject result = fields.update(row);
                            if (result != null) save(result);
                        }));
        if (GradePlan.find(course, GradePlan.SETTINGS, GradePlan.key(row)) != null)
            a.add(
                    p,
                    a.linkButton(
                            t("Reset item settings", "重設項目設定"),
                            () -> {
                                JSONObject updated = copy(course);
                                GradePlan.clearItem(updated, row);
                                if (valid(plan(course), plan(updated))) save(updated);
                            }));
    }

    final class Fields {
        private final EditText weightInput, target, possible;
        private final TextView choice;
        private final CheckBox excluded;

        private GradePlan current;
        private JSONObject course;
        private String selected;

        Fields(LinearLayout p, String cid, JSONObject original, boolean forecast) {

            course = a.board.find(COURSES, cid);
            current = plan(course);
            JSONObject previous =
                    original == null
                            ? null
                            : GradePlan.find(course, GradePlan.SETTINGS, GradePlan.key(original));
            selected = str(previous, "category");
            if (selected.isEmpty()) selected = GradePlan.category(original);
            choice = a.add(p, a.button("", false, this::choose));
            label();
            a.space(p, 12);
            weightInput =
                    amount(
                            p,
                            t("Share of final grade (%)", "佔總成績比例 (%)"),
                            GradePlan.weight(previous),
                            t("Automatic by points", "依滿分自動分配"));
            if (forecast && !(GradeStats.number(original, "total") >= 0.01))
                possible =
                        amount(
                                p,
                                t("Points possible for estimate", "試算用滿分"),
                                GradeStats.number(previous, "total"),
                                "100");
            else possible = null;
            if (forecast && !Double.isFinite(GradeStats.number(original, "score"))) {
                target =
                        amount(
                                p,
                                t("What-if score (points)", "試算得分（分）"),
                                GradeStats.number(previous, "target"),
                                t("Optional", "選填"));
                a.add(
                        p,
                        a.note(
                                t(
                                        "A released COOL score replaces this estimate in the"
                                                + " calculation.",
                                        "COOL 公布成績後，計算時會自動使用實際得分。")));
            } else target = null;
            excluded = new CheckBox(a);
            excluded.setText(t("Exclude from estimate", "不列入試算"));
            excluded.setTextColor(a.fg(INK));
            excluded.setChecked(
                    previous != null && previous.has("excluded")
                            ? previous.optBoolean("excluded")
                            : GradeStats.omitted(original));
            a.add(p, excluded);
            a.space(p, 12);
        }

        void change(String cid) {
            if (cid.equals(str(course, "id"))) return;
            course = a.board.find(COURSES, cid);
            current = plan(course);
            selected = GradePlan.OTHER;
            label();
            weightInput.setText("");
            excluded.setChecked(false);
        }

        private void label() {
            if (!current.groups.containsKey(selected)) selected = GradePlan.OTHER;
            choice.setText(
                    t("Category · ", "類別 · ") + current.groups.get(selected).label(a.zh) + "  ▾");
        }

        private void choose() {
            List<GradePlan.Category> all = new ArrayList<>(current.groups.values());
            String[] options = new String[all.size()];
            for (int i = 0; i < all.size(); i++) {
                GradePlan.Category c = all.get(i);
                options[i] =
                        c.label(a.zh)
                                + (Double.isFinite(c.fixed) ? " · " + num(c.fixed) + "%" : "");
            }
            new AlertDialog.Builder(a)
                    .setTitle(t("Choose category", "選擇類別"))
                    .setItems(
                            options,
                            (d, i) -> {
                                selected = all.get(i).id;
                                label();
                            })
                    .show();
        }

        JSONObject update(JSONObject row) {
            JSONObject updated = copy(course);
            JSONObject setting = new JSONObject();
            if (!selected.equals(GradePlan.category(row))) put(setting, "category", selected);
            if (excluded.isChecked() != GradeStats.omitted(row))
                put(setting, "excluded", excluded.isChecked());
            try {
                double fixed = weight(weightInput);
                if (Double.isFinite(fixed)) put(setting, "weight", fixed);
            } catch (NumberFormatException invalid) {
                return null;
            }
            double total = GradeStats.number(row, "total");
            if (possible != null && !input(possible).isEmpty()) {
                total = number(possible, 0.01);
                if (!Double.isFinite(total)) return null;
                put(setting, "total", total);
            }
            if (target != null && !input(target).isEmpty()) {
                double score = number(target, 0);
                if (!Double.isFinite(score)) return null;
                if (!(total >= 0.01)) {
                    if (possible != null) possible.setError(t("Enter points possible.", "請輸入滿分。"));
                    return null;
                }
                put(setting, "target", score);
            }
            String id = GradePlan.key(row);
            if (target == null && row.optBoolean("pending")) {
                JSONObject existing = GradePlan.find(course, GradePlan.SETTINGS, id);
                double previous = GradeStats.number(existing, "target");
                if (Double.isFinite(previous)) put(setting, "target", previous);
            }
            GradePlan.replace(updated, GradePlan.SETTINGS, id, setting);
            List<JSONObject> rows = a.board.rows(GRADES, str(course, "id"));
            rows.removeIf(item -> GradePlan.key(item).equals(id));
            rows.add(row);
            GradePlan next = new GradePlan(updated, rows);
            return valid(current, next) ? updated : null;
        }

        private double number(EditText field, double min) {
            try {
                double value = Double.parseDouble(input(field).replace(',', '.'));
                if (value >= min && value <= 1000000) return value;
            } catch (NumberFormatException invalid) {
            }
            field.setError(t("Check the points value.", "請確認輸入的分數。"));
            return Double.NaN;
        }
    }
}
