package app.ntucool.companion;

import static app.ntucool.companion.Board.str;
import static app.ntucool.companion.CourseTimetable.clean;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

import java.io.IOException;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;

/** Public NTU course search. No COOL session, cookies, student identifiers or API keys. */
final class CatalogSchedule {
    private static final Pattern PAGE =
            Pattern.compile("\"page\"\\s*:\\s*\\{\\s*\"courses\"\\s*:\\s*\\[");
    private static final Pattern DETAIL = Pattern.compile("\"course\"\\s*:\\s*\\{\\s*\"id\"\\s*:");
    private static final Pattern COOL =
            Pattern.compile("https://cool\\.ntu\\.edu\\.tw/courses/([1-9][0-9]{0,15})/?");
    private static final int LIMIT = 2_500_000;

    private CatalogSchedule() {}

    static String searchUrl(String term, String query) throws IOException {
        if (!term.matches("1\\d\\d-[12]") || query.trim().isEmpty() || query.length() > 100)
            throw new IOException("Choose a semester and course.");
        return CourseCatalog.MODERN
                + "search/quick?k="
                + URLEncoder.encode(query.trim(), "UTF-8")
                + "&s="
                + term;
    }

    static String detailUrl(CourseTimetable row) {
        if (!row.semester.matches("1\\d\\d-[12]")
                || !row.code.matches("[A-Za-z0-9]{3,18}")
                || !row.section.matches("[A-Za-z0-9]{0,5}")) return "";
        return CourseCatalog.MODERN
                + "courses/"
                + row.semester
                + "/"
                + row.code
                + (row.section.isEmpty() ? "" : "/" + row.section);
    }

    private static String get(String url) throws IOException {
        if (!url.startsWith(CourseCatalog.MODERN)) throw new IOException();
        HttpsURLConnection request = (HttpsURLConnection) new URL(url).openConnection();
        request.setInstanceFollowRedirects(false);
        request.setConnectTimeout(6500);
        request.setReadTimeout(9500);
        request.setUseCaches(false);
        request.setRequestProperty("Accept", "text/html");
        request.setRequestProperty("Accept-Encoding", "identity");
        try {
            if (request.getResponseCode() != 200 || request.getContentLengthLong() > LIMIT)
                throw new IOException();
            return Board.text(request.getInputStream(), LIMIT);
        } finally {
            request.disconnect();
        }
    }

    static List<CourseTimetable> search(String term, String key) throws IOException {
        return parse(get(searchUrl(term, key)), term, false);
    }

    static CourseTimetable detail(CourseTimetable chosen) throws IOException {
        String url = detailUrl(chosen);
        if (url.isEmpty()) return chosen;
        List<CourseTimetable> data = parse(get(url), chosen.semester, true);
        for (CourseTimetable row : data) {
            if (row.code.equalsIgnoreCase(chosen.code)
                    && row.section.equals(chosen.section)
                    && (chosen.serial.isEmpty() || row.serial.equals(chosen.serial))
                    && (chosen.coolId.isEmpty() || chosen.coolId.equals(row.coolId))
                    && (!row.rows.isEmpty() || chosen.rows.isEmpty())) return row;
        }
        return chosen;
    }

    // Next streams JSON as consecutive text chunks. Decode only the initial catalog page or
    // the single course object. Never execute the scripts or interpret unrelated embedded URLs.
    static List<CourseTimetable> parse(String html, String term, boolean detail)
            throws IOException {
        if (html.length() > LIMIT || !term.matches("1\\d\\d-[12]")) throw new IOException();
        StringBuilder payload = new StringBuilder();
        List<CourseTimetable> results = new ArrayList<>();
        try {
            for (Element script : Jsoup.parse(html).select("script:not([src])")) {
                String data = script.data().trim();
                if (!data.startsWith("self.__next_f.push(")) continue;
                JSONArray part =
                        new JSONArray(new JSONTokener(data.substring(data.indexOf('(') + 1)));
                if (part.optInt(0) == 1 && part.opt(1) instanceof String)
                    payload.append(part.getString(1));
            }
            Matcher match = (detail ? DETAIL : PAGE).matcher(payload);
            if (!match.find()) throw new IOException("Catalog page was unavailable");
            int begin = detail ? payload.indexOf("{", match.start()) : match.end() - 1;
            JSONTokener reader = new JSONTokener(payload.substring(begin));
            JSONArray courses =
                    detail ? new JSONArray().put(new JSONObject(reader)) : new JSONArray(reader);
            for (int i = 0; i < Math.min(courses.length(), 60); i++) {
                JSONObject raw = courses.optJSONObject(i);
                if (raw == null
                        || !term.equals(str(raw, "semester"))
                        || !str(raw, "status").matches("Normal|Updated|New|Added")) continue;
                CourseTimetable entry = new CourseTimetable();
                entry.semester = term;
                entry.catalog = true;
                entry.title = clean(str(raw, "name"), 150);
                entry.code = clean(str(raw, "identifier"), 24);
                entry.section = clean(str(raw, "class"), 8);
                entry.serial = clean(str(raw, "serial"), 12);
                if (entry.title.isEmpty() || entry.code.isEmpty()) continue;
                Matcher id = COOL.matcher(str(raw, "coolUrl"));
                if (id.matches()) entry.coolId = id.group(1);
                JSONArray restricted = raw.optJSONArray("intensiveWeeks");
                entry.limited = restricted != null && restricted.length() > 0;
                JSONArray schedules = raw.optJSONArray("schedules");
                for (int k = 0; schedules != null && k < Math.min(24, schedules.length()); k++) {
                    JSONObject when = schedules.optJSONObject(k);
                    if (when == null) continue;
                    JSONObject room = when.optJSONObject("classroom");
                    JSONArray intervals = when.optJSONArray("intervals");
                    if (intervals == null || intervals.length() > 15) continue;
                    StringBuilder periods = new StringBuilder();
                    for (int p = 0; p < intervals.length(); p++) {
                        String part = intervals.optString(p, "");
                        if (part.length() != 1) {
                            periods.setLength(0);
                            break;
                        }
                        periods.append(part);
                    }
                    int day = when.optInt("weekday", -1);
                    entry.periods(
                            day == 0 ? 7 : day,
                            periods.toString(),
                            str(room, "name"),
                            str(room, "buildingName"));
                }
                JSONObject syllabus = raw.optJSONObject("syllabus");
                JSONArray progress = syllabus == null ? null : syllabus.optJSONArray("progress");
                for (int k = 0; progress != null && k < Math.min(progress.length(), 32); k++) {
                    JSONObject lesson = progress.optJSONObject(k);
                    String date = clean(str(lesson, "date"), 55);
                    String info = clean(Jsoup.parse(str(lesson, "content")).text(), 150);
                    if (!date.isEmpty() && !info.isEmpty()) entry.notes.add(date + "  ·  " + info);
                }
                results.add(entry);
            }
            if (results.isEmpty() && courses.length() != 0)
                throw new IOException("Different semester or unsupported listing");
            return results;
        } catch (JSONException | IllegalArgumentException invalid) {
            throw new IOException("Incomplete catalog response", invalid);
        }
    }

    // A manually chosen public section belongs to the course. Keep only the listing and
    // its time slots for offline display. A backup cannot supply a URL for the lookup.
    static String selection(CourseTimetable table) {
        if (table == null || !table.catalog || detailUrl(table).isEmpty()) return "";
        JSONObject data = table.json();
        data.remove("notes");
        return data.toString();
    }

    static CourseTimetable remembered(String data) {
        if (data.isEmpty() || data.length() > 24000) return null;
        try {
            CourseTimetable table = CourseTimetable.read(new JSONObject(data));
            if (!table.catalog || detailUrl(table).isEmpty() || table.title.isEmpty()) return null;
            return table;
        } catch (JSONException invalid) {
            return null;
        }
    }

    static CourseTimetable exact(
            List<CourseTimetable> results, String cid, String code, String section) {
        if (!CoolApi.validId(cid)) return null;
        CourseTimetable only = null;
        int count = 0;
        for (CourseTimetable row : results) {
            if (!cid.equals(row.coolId)) continue;
            if (!section.isEmpty() && !section.equalsIgnoreCase(row.section)) continue;
            if (!code.isEmpty() && !section.isEmpty() && !code.equalsIgnoreCase(row.code)) continue;
            only = row;
            count++;
        }
        return count == 1 ? only : null;
    }
}
