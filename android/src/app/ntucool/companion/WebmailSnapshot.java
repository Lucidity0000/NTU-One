package app.ntucool.companion;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Bounded display data. No HTML, mailbox URLs, cookies or login details in a snapshot. */
final class WebmailSnapshot {
    static final int MAX_FOLDERS = 48, MAX_ROWS = 48, MAX_CHARS = 100000;
    static final int FOLDER = 1,
            MESSAGE = 2,
            COMPLETE = 3,
            PARTIAL = 4,
            DENIED = 5,
            ACCOUNT = 6,
            CANCELLED = 7,
            MISSING = 8,
            SIGN_IN = 9,
            TIMEOUT = 10,
            UNAVAILABLE = 11,
            FILE = 12,
            ENGINE = 13;
    final String id, label, kind;
    final List<Row> rows = new ArrayList<>();
    final boolean more;

    static final class Row {
        final String id, subject, from, date;
        // Local display state for this snapshot only. A refresh reads the server's flag again.
        boolean unread;
        String preview;

        Row(JSONObject data) {
            id = field(data, "id", 16);
            if (!id.isEmpty() && !validUid(id)) throw new IllegalArgumentException();
            subject = field(data, "subject", 200);
            from = field(data, "from", 125);
            date = field(data, "date", 44);
            preview = data.has("preview") ? field(data, "preview", 160) : "";
            unread = data.optBoolean("unread");
        }
    }

    WebmailSnapshot(JSONObject json) {
        id = field(json, "id", 220);
        label = field(json, "name", 100);
        kind = field(json, "kind", 10);
        if (!validFolder(id) || !kind.matches("inbox|drafts|sent|junk|trash|"))
            throw new IllegalArgumentException();
        more = json.optBoolean("more");
        JSONArray list = json.optJSONArray("rows");
        if (list == null || list.length() > MAX_ROWS) throw new IllegalArgumentException();
        for (int i = 0; i < list.length(); i++) rows.add(new Row(list.optJSONObject(i)));
    }

    static boolean validFolder(String id) {
        return id != null
                && !id.isEmpty()
                && id.length() <= 220
                && id.equals(id.trim())
                && !id.matches("(?s).*[\\p{Cc}\\p{Cf}].*");
    }

    static boolean validUid(String id) {
        return id != null && id.matches("[1-9][0-9]{0,15}");
    }

    private static String field(JSONObject o, String key, int max) {
        if (o == null || !(o.opt(key) instanceof String)) throw new IllegalArgumentException();
        String field = o.optString(key);
        if (field.length() > max || field.matches("(?s).*[\\p{Cc}\\p{Cf}].*"))
            throw new IllegalArgumentException();
        return field;
    }

    // An activity request binds a fresh challenge to the verified native mailbox.
    // No native account name or password is injected into the website.
    static String binding(String challenge, String login) {
        if (challenge == null
                || !challenge.matches("[a-f0-9-]{36}")
                || login == null
                || !login.matches("[a-zA-Z0-9][a-zA-Z0-9_.-]{0,63}")) return "";
        try {
            byte[] hash =
                    MessageDigest.getInstance("SHA-256")
                            .digest(
                                    (challenge + "|" + login.toLowerCase(Locale.ROOT))
                                            .getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder();
            for (byte b : hash) result.append(Integer.toHexString(256 + (b & 255)), 1, 3);
            return result.toString();
        } catch (Exception unavailable) {
            return "";
        }
    }
}
