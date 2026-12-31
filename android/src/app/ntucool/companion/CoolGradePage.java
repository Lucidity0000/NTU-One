package app.ntucool.companion;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Recover visible rows from the student's own Canvas grade table. Never use embedded script data,
 * hidden fields, peer grades, feedback or a student's what-if values.
 */
final class CoolGradePage {
    static final int LIMIT = 3_000_000;
    private static final String NUMBER = "([0-9]{1,7}(?:[.][0-9]{1,8})?)";
    private static final String DIVIDER = "(?:/|\\bout\\s+of\\b)\\s*";
    private static final Pattern FRACTION =
            Pattern.compile("(?i)^" + NUMBER + "\\s*" + DIVIDER + NUMBER + "$");
    private static final Pattern POSSIBLE = Pattern.compile("(?i)" + DIVIDER + NUMBER + "$");
    private static final Pattern SCORE = Pattern.compile("^" + NUMBER + "$");
    private static final Pattern ASSIGNMENT = Pattern.compile("assignment[_-]([1-9][0-9]{0,15})");
    private static final String WITHHELD =
            ".muted,.excused,.unposted,.hidden_grade,.grade_hidden,.what_if,.what-if,.changed,"
                + ".icon-muted,.icon-off,[data-muted=true],[data-posted=false],[data-excused=true],"
                + "[data-grade-hidden=true],[data-unposted=true]";

    private static double number(String input) {
        if (!SCORE.matcher(input).matches()) return Double.NaN;
        double n = Double.parseDouble(input);
        return n <= 1_000_000 ? n : Double.NaN;
    }

    private static String text(Element e) {
        return e == null
                ? ""
                : e.text()
                        .replace('\u00a0', ' ')
                        .replace('／', '/')
                        .replaceAll("[\\p{Cc}\\p{Cf}]+", " ")
                        .trim();
    }

    private static boolean matches(Element e, String account, String cid) {
        return (!e.hasAttr("data-student-id") || account.equals(e.attr("data-student-id")))
                && (!e.hasAttr("data-user-id") || account.equals(e.attr("data-user-id")))
                && (!e.hasAttr("data-course-id") || cid.equals(e.attr("data-course-id")));
    }

    private static boolean belongs(Element row, String account, String cid) {
        for (Element e = row; e != null; e = e.parent()) {
            if (!matches(e, account, cid)) return false;
        }
        for (Element e : row.select("[data-user-id],[data-student-id],[data-course-id]")) {
            if (!matches(e, account, cid)) return false;
        }
        return true;
    }

    /** A submission row's DOM id may refer to a separate submission record. */
    private static String assignmentId(
            Element row,
            Element link,
            String account,
            Set<String> known,
            Pattern assignmentPath,
            Pattern otherPath) {
        String id = row.attr("data-assignment-id");
        for (String token : row.classNames()) {
            Matcher m = ASSIGNMENT.matcher(token);
            if (!m.matches()) continue;
            if (!id.isEmpty() && !id.equals(m.group(1))) return "";
            id = m.group(1);
        }
        if (link != null) {
            String url = link.absUrl("href");
            if (!"cool.ntu.edu.tw".equals(CampusUrls.host(url))) return "";
            String href = java.net.URI.create(url).getRawPath();
            Matcher target = assignmentPath.matcher(href);
            if (target.matches()) {
                if (target.group(2) != null && !account.equals(target.group(2))) return "";
                if (!id.isEmpty() && !id.equals(target.group(1))) return "";
                return target.group(1);
            }
            // Quiz and topic IDs do not belong to the assignment namespace.
            if (!otherPath.matcher(href).matches()) return "";
        }
        if (!id.isEmpty()) {
            // An unlinked title needs either an API match or explicit binding to both
            // the requested course and student (already checked by belongs).
            boolean scoped =
                    row.closest("[data-course-id]") != null
                            && row.closest("[data-student-id],[data-user-id]") != null;
            return link != null || known.contains(id) || scoped ? id : "";
        }
        // Older tables use the assignment ID for submission_<n>. Only use that
        // ambiguous identifier to fill a known item in this student's course.
        String hint = row.id().startsWith("submission_") ? row.id().substring(11) : "";
        return known.contains(hint) ? hint : "";
    }

    private static boolean withheld(Element row) {
        if (row.is(WITHHELD) || row.selectFirst(WITHHELD) != null) return true;
        // Canvas inserts empty placeholders in otherwise ordinary published rows.
        for (Element e :
                row.select(
                        ".student_entered_score,.student-entered-score,.what_if_score,.what-if-score")) {
            if (!text(e).isEmpty()) return true;
        }
        return false;
    }

    private static void readScore(Element row, JSONObject item, String account, String id)
            throws JSONException {
        Element cell = row.selectFirst("td.assignment_score,td.score,td.grade");
        if (cell == null || withheld(row)) return;
        Element holder = cell.selectFirst(".score_holder,.score-holder");
        String scoreText = text(cell.selectFirst(".grade,.score_value,.grade_value"));
        Element inlineTotal = cell.selectFirst(".points_possible,.points-possible,.possible");
        Element separateTotal =
                row.selectFirst(
                        "td.points_possible,td.points-possible,td.assignment_points_possible");
        String possibleText = text(inlineTotal == null ? separateTotal : inlineTotal);
        String combined = text(holder == null ? cell : holder);
        Matcher fraction = FRACTION.matcher(combined);
        if (fraction.matches()) {
            scoreText = fraction.group(1);
            if (possibleText.isEmpty()) possibleText = fraction.group(2);
        } else if (scoreText.isEmpty() && inlineTotal == null) {
            // Never turn a denominator left behind by a missing score into a full mark.
            scoreText = combined;
        }
        Matcher denominator = POSSIBLE.matcher(text(cell));
        if (possibleText.isEmpty() && denominator.find()) possibleText = denominator.group(1);
        double score = number(scoreText),
                possible = number(possibleText.replaceFirst("(?i)^" + DIVIDER, ""));
        if (Double.isFinite(possible)) item.put("points_possible", possible);
        if (Double.isFinite(score))
            item.put(
                    "submission",
                    new JSONObject()
                            .put("user_id", account)
                            .put("assignment_id", id)
                            .put("workflow_state", "graded")
                            .put("score", score));
    }

    static JSONArray parse(String cid, String account, String html, List<String> known)
            throws JSONException {
        JSONArray rows = new JSONArray();
        if (!CoolApi.validId(cid)
                || !CoolApi.validId(account)
                || html == null
                || html.length() > LIMIT) return rows;
        Document doc = Jsoup.parse(html, CampusUrls.COOL + "courses/" + cid + "/grades");
        if (doc.selectFirst("input[type=password],#login_form,[autocomplete=one-time-code]")
                != null) return rows;
        doc.select(
                        "script,style,noscript,template,input,textarea,iframe,form.login,base,[hidden],[aria-hidden=true],.hidden,.hide,.d-none,.screenreader-only,.screenreader_only,.tooltip_text,.tooltip_wrap,.original_score,.grade-details,.comments")
                .remove();
        // Some score cells render the published number as an editable grade button.
        // Only the visible label of an identified score is eligible, never form values.
        for (Element button : doc.select("button")) {
            if (button.closest("td.assignment_score,td.grade,td.score") == null
                    || button.closest(".grade,.score_value,.grade_value") == null) button.remove();
        }
        for (Element e : doc.select("[style]")) {
            String style =
                    e.attr("style").toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", "");
            if (style.contains("display:none")
                    || style.contains("visibility:hidden")
                    || style.contains("opacity:0")) e.remove();
        }
        Set<String> seen = new HashSet<>(), existing = new HashSet<>(known);
        Pattern path =
                Pattern.compile(
                        "^/courses/"
                                + cid
                                + "/assignments/([1-9][0-9]{0,15})(?:/submissions/([1-9][0-9]{0,15}))?/?$");
        Pattern otherPath =
                Pattern.compile(
                        "^/courses/" + cid + "/(?:quizzes|discussion_topics)/[1-9][0-9]{0,15}/?$");
        for (Element tr :
                doc.select(
                        "#grades_summary tr.student_assignment, #grades_summary"
                                + " tr[id^=submission_], table.grades tr.student_assignment,"
                                + " table#grades_summary tr[data-assignment-id]")) {
            if (rows.length() >= 500) break;
            if (!belongs(tr, account, cid)) continue;
            Element title = tr.selectFirst("th.title,td.title,.assignment_name,th[scope=row]");
            if (title == null) title = tr.selectFirst("th");
            if (title == null) continue;
            Element link = title.selectFirst("a[href]");
            String id = assignmentId(tr, link, account, existing, path, otherPath);
            String label = link != null ? text(link) : title.ownText().trim();
            if (link == null && label.isEmpty())
                label = text(title.selectFirst(".assignment_name,.assignment-name"));
            if (!CoolApi.validId(id) || label.isEmpty() || !seen.add(id)) continue;
            JSONObject item =
                    new JSONObject()
                            .put("course_id", cid)
                            .put("id", id)
                            .put("name", label.substring(0, Math.min(400, label.length())));
            String group = tr.attr("data-group-id");
            if (group.isEmpty()) group = tr.attr("data-assignment-group-id");
            if (CoolApi.validId(group)) item.put("assignment_group_id", group);
            readScore(tr, item, account, id);
            rows.put(item);
        }
        return rows;
    }
}
