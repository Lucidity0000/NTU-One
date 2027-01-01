package app.ntucool.companion;

import static app.ntucool.companion.Homework.*;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;

/** A transient view of one student's assignment over the private campus pipe. Never cached. */
final class HomeworkData {
    private HomeworkData() {}

    private static JSONObject attempt(Attempt a, boolean compact) throws JSONException {
        JSONArray files = new JSONArray();
        for (CourseApi.Entry item : a.files)
            files.put(compact ? new JSONObject().put("id", item.id) : CourseData.entry(item));
        return new JSONObject()
                .put("attempt", a.number)
                .put("workflow_state", a.state)
                .put("submission_type", a.type)
                .put("id", a.id)
                .put("submitted_at", a.when == null ? null : a.when.toString())
                .put("late", a.late)
                .put("answer", compact ? "" : a.answer)
                .put("files", files);
    }

    private static Attempt attempt(JSONObject row, String id, boolean compact)
            throws JSONException {
        Attempt a = new Attempt(row, row.getString("answer"));
        JSONArray files = row.getJSONArray("files");
        for (int i = 0; i < files.length(); i++) {
            JSONObject file = files.getJSONObject(i);
            CourseApi.Entry item =
                    compact
                            ? new CourseApi.Entry(CourseApi.Kind.FILE, file.getString("id"), "", "")
                            : CourseData.entry(file);
            item.assignment = id;
            item.attempt = a.number;
            a.files.add(item);
        }
        return a;
    }

    // Only comparison fields return to :campus at confirmation. The server is rechecked in full.
    static String encode(Page p, boolean compact) throws JSONException {
        JSONArray modes = new JSONArray();
        for (Mode mode : p.modes) modes.put(mode.wire);
        JSONObject data =
                new JSONObject()
                        .put("course", p.course)
                        .put("owner", p.owner)
                        .put("id", p.id)
                        .put("name", p.title)
                        .put("group_category_id", p.group)
                        .put("updated_at", p.version)
                        .put("due_at", p.due == null ? null : p.due.toString())
                        .put("unlock_at", p.unlock == null ? null : p.unlock.toString())
                        .put("lock_at", p.lock == null ? null : p.lock.toString())
                        .put("locked_for_user", p.closed)
                        .put("requires_pledge", p.special)
                        .put("allowed_attempts", p.limit)
                        .put("excused", p.excused)
                        .put("can_submit", p.permitted)
                        .put("recordUnavailable", p.recordUnavailable)
                        .put("submission_types", modes)
                        .put("allowed_extensions", new JSONArray(p.extensions))
                        .put("current", attempt(p.current, compact));
        if (!compact) {
            JSONArray previous = new JSONArray();
            for (Attempt a : p.previous) previous.put(attempt(a, false));
            data.put("previous", previous)
                    .put("historyUnavailable", p.historyUnavailable)
                    .put("instructions", CourseData.encode(p.instructions));
        }
        return data.toString();
    }

    static Page decode(String raw, boolean compact) throws IOException, JSONException {
        JSONObject data = new JSONObject(raw);
        String id = data.getString("id");
        Page p =
                new Page(
                        data.getString("course"),
                        id,
                        data.getString("owner"),
                        data,
                        data.getBoolean("recordUnavailable") ? null : data,
                        attempt(data.getJSONObject("current"), id, compact),
                        compact
                                ? new CourseApi.Result()
                                : CourseData.decode(data.getJSONObject("instructions")));
        if (!compact) {
            p.historyUnavailable = data.getBoolean("historyUnavailable");
            JSONArray previous = data.getJSONArray("previous");
            for (int i = 0; i < previous.length(); i++)
                p.previous.add(attempt(previous.getJSONObject(i), id, false));
        }
        return p;
    }
}
