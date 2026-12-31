package app.ntucool.companion;

import static app.ntucool.companion.Board.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A local estimate, independent of the published course score. All weights are percentages of the
 * entire course. Category commitments reserve their share first. Within that share, explicit item
 * weights precede the points split. Categories in automatic mode share one pool of the remaining
 * course weight.
 */
final class GradePlan {
    static final String OTHER = "other", CATEGORIES = "gradeCategories", SETTINGS = "gradeSettings";
    static final double EPS = 0.000001;
    static final int GROUP_LIMIT = 100;
    final Map<String, Category> groups = new LinkedHashMap<>();
    final Map<String, Item> items = new LinkedHashMap<>();
    double committed, covered, earned, forecastWeight, forecast, unassigned, overrun;
    int pending, forecasts;
    boolean weighted;

    static final class Category {
        final String id;
        String name;
        double fixed, weight, assigned, points, earned, covered;
        int count;
        boolean custom, edited;

        Category(String id, String name, double fixed) {
            this.id = id;
            this.name = name;
            this.fixed = fixed;
        }

        String label(boolean zh) {
            return name.isEmpty() ? zh ? "其他項目" : "Other items" : name;
        }
    }

    static final class Item {
        final JSONObject row;
        final Category category;
        final double fixed, score, total, target;
        final boolean excluded, edited;
        double weight, bonus = Double.NaN;

        Item(JSONObject row, JSONObject setting, Category category) {
            this.row = row;
            this.category = category;
            edited = setting != null;
            double possible = GradeStats.number(row, "total");
            double override = GradeStats.number(setting, "total");
            total = possible >= 0.01 || !Double.isFinite(override) ? possible : override;
            score = GradeStats.number(row, "score");
            target = Double.isFinite(score) ? Double.NaN : GradeStats.number(setting, "target");
            fixed = weight(setting);
            excluded =
                    setting != null && setting.opt("excluded") instanceof Boolean
                            ? setting.optBoolean("excluded")
                            : GradeStats.omitted(row);
        }

        boolean known() {
            return Double.isFinite(score) && total >= 0.01;
        }

        boolean bonus() {
            return Double.isFinite(bonus);
        }

        boolean projected() {
            return !known() && Double.isFinite(target) && total >= 0.01;
        }

        double contribution() {
            return bonus()
                    ? bonus
                    : known()
                            ? weight * score / total
                            : projected() ? weight * target / total : Double.NaN;
        }
    }

    static String key(JSONObject row) {
        String link = CampusUrls.item(str(row, "url"));
        return link.isEmpty() ? "item-" + str(row, "id") : link;
    }

    static String category(JSONObject row) {
        String id = str(row, "gradeGroup");
        return id.isEmpty() ? OTHER : id;
    }

    // Pending work is presented alongside scores without exporting a false zero
    // to the web gradebook. A newly released row takes its place by assignment URL.
    static void pending(Board board, List<JSONObject> grades, String course) {
        Set<String> scored = new HashSet<>();
        for (JSONObject g : grades) scored.add(str(g, "courseId") + "\n" + key(g));
        for (JSONObject task : board.tables.get("tasks").values()) {
            String cid = str(task, "courseId");
            if (course != null && !course.equals(cid) || cid.isEmpty()) continue;
            double possible = GradeStats.possible(task);
            if (!task.optBoolean("gradeItem") && !Double.isFinite(possible)) continue;
            if (str(task, "url").isEmpty() || !scored.add(cid + "\n" + key(task))) continue;
            JSONObject g = new JSONObject();
            for (String field :
                    new String[] {"courseId", "title", "titleZh", "url", "omitted", "gradeGroup"})
                if (task.has(field)) put(g, field, task.opt(field));
            put(g, "id", "ungraded-" + str(task, "id"));
            put(g, "virtual", true);
            put(g, "date", day(str(task, "due")));
            if (Double.isFinite(possible)) put(g, "total", possible);
            double mark = GradeStats.number(task, "releasedPoints");
            if (Double.isFinite(mark)) put(g, "score", mark);
            grades.add(g);
        }
    }

    static double weight(JSONObject setting) {
        double value = GradeStats.number(setting, "weight");
        return value <= 100 ? value : Double.NaN;
    }

    static double readWeight(String input) {
        String text = input.trim().replace(',', '.');
        if (text.isEmpty()) return Double.NaN;
        if (!text.matches("(?:[0-9]{1,3}(?:[.][0-9]{0,4})?|[.][0-9]{1,4})"))
            throw new NumberFormatException();
        double result = Double.parseDouble(text);
        if (result > 100) throw new NumberFormatException();
        return result;
    }

    static JSONObject find(JSONObject course, String field, String id) {
        JSONArray entries = course.optJSONArray(field);
        for (int i = 0; entries != null && i < entries.length(); i++) {
            JSONObject e = entries.optJSONObject(i);
            if (id.equals(str(e, "id"))) return e;
        }
        return null;
    }

    static void replace(JSONObject course, String field, String id, JSONObject value) {
        JSONArray rows = course.optJSONArray(field), updated = new JSONArray();
        for (int i = 0; rows != null && i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row != null && !id.equals(str(row, "id"))) updated.put(row);
        }
        if (value != null && value.length() > 0) updated.put(put(value, "id", id));
        put(course, field, updated.length() == 0 ? null : updated);
    }

    static void clearItem(JSONObject course, JSONObject row) {
        replace(course, SETTINGS, key(row), null);
    }

    static void sanitize(JSONObject c) {
        for (String field : new String[] {"coolGroups", CATEGORIES, SETTINGS}) {
            if (!c.has(field)) continue;
            JSONArray in = c.optJSONArray(field), out = new JSONArray();
            Set<String> ids = new HashSet<>();
            boolean item = SETTINGS.equals(field);
            int cap = item ? 25000 : GROUP_LIMIT;
            for (int i = 0; in != null && i < in.length() && out.length() < cap; i++) {
                JSONObject source = in.optJSONObject(i);
                String id = str(source, "id");
                if (id.isEmpty()
                        || id.length() > 512
                        || !ids.add(id)
                        || !item && !id.matches("[a-zA-Z0-9_-]{1,90}")) continue;
                JSONObject safe = put(new JSONObject(), "id", id);
                double w = weight(source);
                if (Double.isFinite(w)) put(safe, "weight", w);
                if (item) {
                    String group = str(source, "category");
                    if (group.matches("[a-zA-Z0-9_-]{1,90}")) put(safe, "category", group);
                    for (String key : new String[] {"target", "total"}) {
                        double value = GradeStats.number(source, key);
                        if (Double.isFinite(value) && (!key.equals("total") || value >= 0.01))
                            put(safe, key, value);
                    }
                    if (source.opt("excluded") instanceof Boolean)
                        put(safe, "excluded", source.optBoolean("excluded"));
                } else {
                    String name = str(source, "name").replaceAll("[\\p{Cc}\\p{Cf}]", " ").trim();
                    if (!name.isEmpty())
                        put(safe, "name", name.substring(0, Math.min(80, name.length())));
                }
                out.put(safe);
            }
            put(c, field, out.length() == 0 ? null : out);
        }
    }

    GradePlan(JSONObject course, List<JSONObject> rows) {
        groups.put(OTHER, new Category(OTHER, "", Double.NaN));
        for (String field : new String[] {"coolGroups", CATEGORIES}) {
            JSONArray categories = course.optJSONArray(field);
            for (int i = 0; categories != null && i < categories.length(); i++) {
                JSONObject entry = categories.optJSONObject(i);
                String id = str(entry, "id");
                if (id.isEmpty()) continue;
                Category g = new Category(id, str(entry, "name"), weight(entry));
                g.custom = id.startsWith("local-");
                g.edited = CATEGORIES.equals(field);
                groups.put(id, g);
            }
        }
        Map<String, JSONObject> settings = new LinkedHashMap<>();
        JSONArray entries = course.optJSONArray(SETTINGS);
        for (int i = 0; entries != null && i < entries.length(); i++) {
            JSONObject e = entries.optJSONObject(i);
            settings.put(str(e, "id"), e);
        }
        double autoPoints = 0;
        for (JSONObject row : rows) {
            String id = key(row);
            if (items.containsKey(id)) continue;
            JSONObject setting = settings.get(id);
            Category group = groups.get(str(setting, "category"));
            if (group == null) group = groups.get(category(row));
            if (group == null) group = groups.get(OTHER);
            Item item = new Item(row, setting, group);
            items.put(id, item);
            if (item.excluded) continue;
            group.count++;
            if (Double.isFinite(item.fixed)) {
                group.assigned += item.fixed;
                weighted = true;
            } else if (item.total >= 0.01) group.points += item.total;
        }
        for (Category group : groups.values()) {
            if (Double.isFinite(group.fixed)) {
                weighted = true;
                committed += group.fixed;
                overrun += Math.max(0, group.assigned - group.fixed);
            } else {
                committed += group.assigned;
                autoPoints += group.points;
            }
        }
        overrun += Math.max(0, committed - 100);
        for (Category group : groups.values()) {
            group.weight =
                    Double.isFinite(group.fixed)
                            ? group.fixed
                            : group.assigned
                                    + (autoPoints > 0
                                            ? Math.max(0, 100 - committed)
                                                    * group.points
                                                    / autoPoints
                                            : 0);
        }
        for (Item item : items.values()) {
            if (item.excluded) continue;
            Category group = item.category;
            item.weight =
                    Double.isFinite(item.fixed)
                            ? item.fixed
                            : item.total >= 0.01
                                    ? Math.max(0, group.weight - group.assigned)
                                            * item.total
                                            / group.points
                                    : 0;
            unassigned += item.weight;
            if (item.total == 0
                    && Double.isFinite(item.score)
                    && !Double.isFinite(item.fixed)
                    && group.points > 0
                    && group.weight > group.assigned) {
                // Canvas zero-point bonus assignments increase the numerator only.
                item.bonus = (group.weight - group.assigned) * item.score / group.points;
                earned += item.bonus;
                group.earned += item.bonus;
            } else if (item.known()) {
                covered += item.weight;
                earned += item.contribution();
                group.earned += item.contribution();
                group.covered += item.weight;
            } else {
                pending++;
                if (item.projected()) {
                    forecasts++;
                    forecast += item.contribution();
                    forecastWeight += item.weight;
                }
            }
        }
        unassigned = Math.max(0, 100 - unassigned);
    }

    boolean valid() {
        return overrun <= EPS;
    }

    double current() {
        return valid() && covered > EPS ? 100 * earned / covered : Double.NaN;
    }

    double projection() {
        return valid() && covered + forecastWeight > EPS
                ? 100 * (earned + forecast) / (covered + forecastWeight)
                : Double.NaN;
    }

    double outstanding() {
        return Math.max(0, 100 - covered);
    }
}
