package app.ntucool.companion;

import static app.ntucool.companion.CourseApi.*;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Only native display fields and stable COOL routes. Never serialize the raw API response. */
final class CourseData {
    private CourseData() {}

    static JSONObject entry(Entry item) throws JSONException {
        String url = item.web;
        if (!url.isEmpty()
                && (!url.startsWith(CampusUrls.COOL + "courses/")
                        || url.contains("?")
                        || url.contains("#"))) url = "";
        return new JSONObject()
                .put("kind", item.kind.name())
                .put("id", item.id)
                .put("name", item.name)
                .put("web", url)
                .put("sub", item.sub)
                .put("text", item.text)
                .put("mime", item.mime)
                .put("count", item.count)
                .put("size", item.size)
                .put("locked", item.locked)
                .put("pinned", item.pinned)
                .put("unread", item.unread);
    }

    static Entry entry(JSONObject row) throws JSONException {
        Entry item =
                new Entry(
                        Kind.valueOf(row.getString("kind")),
                        row.getString("id"),
                        row.getString("name"),
                        row.getString("web"));
        item.sub = row.getString("sub");
        item.text = row.getString("text");
        item.mime = row.getString("mime");
        item.count = row.getInt("count");
        item.size = row.getLong("size");
        item.locked = row.getBoolean("locked");
        item.pinned = row.getBoolean("pinned");
        item.unread = row.getBoolean("unread");
        return item;
    }

    static JSONObject encode(Result page) throws JSONException {
        JSONArray details = new JSONArray(), items = new JSONArray();
        for (String[] pair : page.details) details.put(new JSONArray().put(pair[0]).put(pair[1]));
        for (Entry item : page.items) {
            if (!item.assignment.isEmpty()) throw new JSONException("Private attempt");
            items.put(entry(item));
        }
        return new JSONObject()
                .put("title", page.title)
                .put("by", page.by)
                .put("text", page.text)
                .put("note", page.note)
                .put("more", page.more)
                .put("embedded", page.embedded)
                .put("details", details)
                .put("items", items);
    }

    static Result decode(JSONObject row) throws JSONException {
        Result page = new Result();
        page.title = row.getString("title");
        page.by = row.getString("by");
        page.text = row.getString("text");
        page.note = row.getString("note");
        page.more = row.getBoolean("more");
        page.embedded = row.getBoolean("embedded");
        JSONArray details = row.getJSONArray("details"), items = row.getJSONArray("items");
        for (int i = 0; i < details.length(); i++) {
            JSONArray pair = details.getJSONArray(i);
            page.field(pair.getString(0), pair.getString(1));
        }
        for (int i = 0; i < items.length(); i++) page.items.add(entry(items.getJSONObject(i)));
        return page;
    }
}
