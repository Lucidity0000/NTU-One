package app.ntucool.companion;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/** Keep course reads independent from the age and success of the full planner update. */
final class GradeRefresh {
    private final Map<String, Long> attempts = new HashMap<>();
    private String owner = "";
    static final long INTERVAL = 90_000L;

    static boolean page(String cid, String owner, String url) {
        if (!CoolApi.validId(cid) || !CoolApi.validId(owner)) return false;
        String base = CampusUrls.COOL + "courses/" + cid + "/grades";
        return base.equals(url)
                || (base + "/").equals(url)
                || (base + "/" + owner).equals(url)
                || (base + "/" + owner + "/").equals(url);
    }

    static boolean allowed(String cid, String owner, String url, boolean main) {
        if (main) return page(cid, owner, url);
        if (!CoolApi.validId(cid)
                || !CoolApi.validId(owner)
                || !"cool.ntu.edu.tw".equals(CampusUrls.host(url))) return false;
        String path = java.net.URI.create(url).getRawPath();
        if (path.contains("%")
                || path.contains("..")
                || path.contains("//")
                || path.contains("/./")) return false;
        return path.startsWith("/api/v1/courses/" + cid + "/")
                || path.startsWith("/api/v1/users/self/courses/" + cid + "/")
                || page(cid, owner, url)
                || path.matches(
                        "/(?:dist|assets|javascripts|stylesheets|brandable_css|webpack|bundles)/[a-zA-Z0-9_./@-]+[.](?:css|js|json|mjs|woff2?)");
    }

    static String scope(JSONObject course) {
        String cid = Board.str(course == null ? null : course.optJSONObject("coolSync"), "course");
        return CoolApi.validId(cid) ? cid : "";
    }

    boolean due(String account, String course, long now) {
        if (!CoolApi.validId(account) || !CoolApi.validId(course)) return false;
        Long previous = account.equals(owner) ? attempts.get(course) : null;
        return previous == null || now < previous || now - previous >= INTERVAL;
    }

    void mark(String account, String course, long now) {
        if (!account.equals(owner)) {
            attempts.clear();
            owner = account;
        }
        attempts.put(course, now);
    }

    void clear() {
        attempts.clear();
        owner = "";
    }

    static int scores(JSONObject payload) {
        int count = 0;
        JSONArray rows = payload.optJSONArray("assignments");
        for (int i = 0; rows != null && i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row != null && GradeStats.released(row, row.optJSONObject("submission"))) count++;
        }
        return count;
    }
}
