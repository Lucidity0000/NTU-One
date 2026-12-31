package app.ntucool.companion;

import static app.ntucool.companion.Board.put;
import static app.ntucool.companion.Board.str;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/** Unweighted course points and independently published Canvas statistics. */
final class GradeStats {
    final double earned, possible, percent;
    final int count, omitted;

    private GradeStats(List<JSONObject> grades) {
        double earned = 0, possible = 0;
        int count = 0, omitted = 0;
        for (JSONObject grade : grades) {
            double score = number(grade, "score"), total = number(grade, "total");
            // A visible zero-point Canvas bonus has no denominator of its own.
            if (!(score >= 0 && (total >= 0.01 || total == 0 && grade.optBoolean("virtual"))))
                continue;
            if (omitted(grade)) {
                omitted++;
                continue;
            }
            earned += score;
            possible += total;
            count++;
        }
        this.earned = earned;
        this.possible = possible;
        this.percent = possible > 0 ? 100 * earned / possible : Double.NaN;
        this.count = count;
        this.omitted = omitted;
    }

    static GradeStats of(List<JSONObject> grades) {
        return new GradeStats(grades);
    }

    static boolean omitted(JSONObject grade) {
        return grade != null && Boolean.TRUE.equals(grade.opt("omitted"));
    }

    static double current(JSONObject course) {
        return number(course, "currentScore");
    }

    static double possible(JSONObject task) {
        return number(task, "pointsPossible");
    }

    static JSONObject distribution(JSONObject grade) {
        return grade == null ? null : statistics(grade.optJSONObject("scoreStatistics"));
    }

    // Numeric zero and extra credit are real scores. Never turn absent values into zero.
    static double number(JSONObject object, String key) {
        if (object == null || !(object.opt(key) instanceof Number)) return Double.NaN;
        double value = object.optDouble(key);
        return value >= 0 && value <= 1_000_000 ? value : Double.NaN;
    }

    // Never use unposted or final grades, other enrollments, or a local average as the course
    // score.
    static double canvasCurrent(JSONObject course, String account) {
        if (course.optBoolean("hide_final_grades")) return Double.NaN;
        JSONArray enrollments = course.optJSONArray("enrollments");
        for (int i = 0; enrollments != null && i < enrollments.length(); i++) {
            JSONObject e = enrollments.optJSONObject(i);
            String type = str(e, "type");
            if (e == null
                    || !("student".equals(type) || "StudentEnrollment".equals(type))
                    || e.has("user_id") && !account.equals(str(e, "user_id"))
                    || e.has("course_id") && !str(course, "id").equals(str(e, "course_id"))
                    || e.has("enrollment_state") && !"active".equals(str(e, "enrollment_state"))
                    || e.optBoolean("hide_final_grades")) continue;
            double value = number(e, "computed_current_score");
            if (!Double.isFinite(value)) value = number(e.optJSONObject("grades"), "current_score");
            if (Double.isFinite(value)) return value;
        }
        return Double.NaN;
    }

    static boolean released(JSONObject assignment, JSONObject submission) {
        if (submission == null
                || assignment.optBoolean("muted")
                || assignment.optBoolean("hidden")
                || "not_graded".equals(str(assignment, "grading_type"))
                || submission.optBoolean("excused")
                || submission.optBoolean("hidden")
                || submission.optBoolean("muted")
                || !Double.isFinite(number(submission, "score"))) return false;
        // Older Canvas versions omit posted_at. An explicit null means the grade is hidden.
        if (submission.has("posted_at"))
            return !CoolRecords.time(submission, "posted_at").isEmpty();
        String state = str(submission, "workflow_state");
        return !assignment.optBoolean("post_manually")
                && (state.isEmpty() || "graded".equals(state));
    }

    private static final String[][] KEYS = {
        {"min", "low"}, {"lower_q", "lower_quartile", "q1"}, {"median"},
        {"upper_q", "upper_quartile", "q3"}, {"max", "high"}, {"mean"}
    };

    /** Copy only published aggregate numbers. A partial distribution is useful on its own. */
    static JSONObject statistics(JSONObject raw) {
        if (raw == null || raw.optBoolean("hidden")) return null;
        JSONObject result = new JSONObject();
        double previous = 0;
        for (String[] names : KEYS) {
            String key = names[0];
            double value = Double.NaN;
            for (String name : names) {
                if (!raw.has(name)) continue;
                value = number(raw, name);
                break;
            }
            if (!Double.isFinite(value)) continue;
            if (!"mean".equals(key)) {
                if (value < previous) return null;
                previous = value;
            }
            put(result, key, value);
        }
        return result.length() == 0 ? null : result;
    }

    /** Optional metadata never makes an otherwise valid v1 planner backup unreadable. */
    static void sanitize(String group, JSONObject row) {
        if ("courses".equals(group)) {
            if (!Double.isFinite(current(row))) row.remove("currentScore");
            GradePlan.sanitize(row);
        } else if ("tasks".equals(group)) {
            if (!Double.isFinite(possible(row))) row.remove("pointsPossible");
            if (!Double.isFinite(number(row, "releasedPoints"))) row.remove("releasedPoints");
            if (!Boolean.TRUE.equals(row.opt("gradeItem"))) row.remove("gradeItem");
            if (!omitted(row)) row.remove("omitted");
        } else if ("grades".equals(group)) {
            row.remove("virtual");
            if (row.has("score") || !Boolean.TRUE.equals(row.opt("pending"))) row.remove("pending");
            if (row.has("scoreStatistics")) put(row, "scoreStatistics", distribution(row));
            if (!omitted(row)) row.remove("omitted");
            if (!Boolean.TRUE.equals(row.opt("importDate"))) row.remove("importDate");
        }
    }
}
