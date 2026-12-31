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
 * Read the student-facing Canvas grade table only when the JSON listings returned no scores. Ignore
 * scripts, hidden fields, comment text, peer grades and what-if scores.
 */
final class CoolGradePage {
    static final int LIMIT = 3_000_000;
    private static final String NUMBER = "([0-9]{1,7}(?:[.][0-9]{1,8})?)";
    private static final Pattern FRACTION =
            Pattern.compile("^" + NUMBER + "\\s*/\\s*" + NUMBER + "$");
    private static final Pattern POSSIBLE = Pattern.compile("/\\s*" + NUMBER + "$");
    private static final Pattern SCORE = Pattern.compile("^" + NUMBER + "$");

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

    private static boolean identity(Element e, String key, String expected) {
        return !e.hasAttr(key) || expected.equals(e.attr(key));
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
                        "script,style,noscript,template,input,button,textarea,iframe,form.login,base,[hidden],[aria-hidden=true],.hidden,.hide,.d-none,.screenreader-only,.screenreader_only,.tooltip_text,.tooltip_wrap,.original_score,.what_if_score,.what-if-score,.student-entered-score,.grade-details,.comments")
                .remove();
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
        for (Element tr :
                doc.select(
                        "#grades_summary tr.student_assignment, #grades_summary"
                            + " tr[id^=submission_], table.grades tr.student_assignment,"
                            + " table#grades_summary tr[data-assignment-id]")) {
            if (rows.length() >= 500) break;
            boolean allowed = true;
            for (Element e = tr; e != null; e = e.parent()) {
                if (!identity(e, "data-student-id", account)
                        || !identity(e, "data-user-id", account)
                        || !identity(e, "data-course-id", cid)) {
                    allowed = false;
                    break;
                }
            }
            if (!allowed) continue;
            Element title =
                    tr.selectFirst(
                            "th.title a[href], td.title a[href], th a[href], .assignment_name"
                                + " a[href]");
            if (title == null) continue;
            String url = title.absUrl("href");
            if (!"cool.ntu.edu.tw".equals(CampusUrls.host(url))) continue;
            String href = java.net.URI.create(url).getRawPath();
            Matcher target = path.matcher(href);
            String id = tr.attr("data-assignment-id");
            if (id.isEmpty() && tr.id().startsWith("submission_")) id = tr.id().substring(11);
            if (target.matches()) {
                if (target.group(2) != null && !account.equals(target.group(2))) continue;
                if (!id.isEmpty() && !id.equals(target.group(1))) continue;
                id = target.group(1);
            } else if ((!existing.contains(id) && !tr.hasAttr("data-assignment-id"))
                    || !href.matches("/courses/" + cid + "/(?:quizzes|discussion_topics)/[0-9]+/?"))
                continue;
            String label = text(title);
            if (!CoolApi.validId(id) || label.isEmpty() || !seen.add(id)) continue;
            JSONObject item =
                    new JSONObject()
                            .put("course_id", cid)
                            .put("id", id)
                            .put("name", label.substring(0, Math.min(400, label.length())));
            String group = tr.attr("data-group-id");
            if (CoolApi.validId(group)) item.put("assignment_group_id", group);
            Element cell = tr.selectFirst("td.assignment_score,td.score,td.grade");
            boolean withheld =
                    tr.is(
                                    ".muted,.excused,.unposted,.hidden_grade,.grade_hidden,.what_if,.what-if,[data-muted=true],[data-posted=false],[data-excused=true]")
                            || tr.selectFirst(
                                            ".muted,.excused,.unposted,.grade_hidden,.hidden_grade,.what_if,.what-if,.changed,.student_entered_score,.icon-muted,.icon-off,[data-muted=true],[data-posted=false]")
                                    != null;
            if (cell != null && !withheld) {
                String scoreText = text(cell.selectFirst(".grade,.score_value,.grade_value"));
                String possibleText =
                        text(cell.selectFirst(".points_possible,.points-possible,.possible"));
                String combined = text(cell);
                Matcher fraction = FRACTION.matcher(combined);
                if (fraction.matches()) {
                    if (scoreText.isEmpty()) scoreText = fraction.group(1);
                    if (possibleText.isEmpty()) possibleText = fraction.group(2);
                }
                Matcher denominator = POSSIBLE.matcher(combined);
                if (possibleText.isEmpty() && denominator.find())
                    possibleText = denominator.group(1);
                double score = number(scoreText),
                        possible = number(possibleText.replaceFirst("^/\\s*", ""));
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
            rows.put(item);
        }
        return rows;
    }
}
