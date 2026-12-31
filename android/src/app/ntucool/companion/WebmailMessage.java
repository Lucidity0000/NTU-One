package app.ntucool.companion;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.net.URI;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Data for one explicitly opened message. A file reference never contains an authenticated URL. */
final class WebmailMessage {
    static final class File {
        final String part, name;

        File(String part, String name) {
            this.part = part;
            this.name = name;
        }
    }

    final String body;
    final List<MailLink> links = new ArrayList<>();
    final List<File> files = new ArrayList<>();

    WebmailMessage(JSONObject data) {
        if (!(data.opt("body") instanceof String)) throw new IllegalArgumentException();
        body = data.optString("body");
        if (body.length() > 45000) throw new IllegalArgumentException();
        JSONArray anchors = data.optJSONArray("links");
        int remaining = 12000;
        if (anchors != null)
            for (int i = 0; i < Math.min(anchors.length(), MailLink.LIMIT); i++) {
                JSONObject link = anchors.optJSONObject(i);
                if (link == null) continue;
                MailLink target = MailLink.parse(link.optString("url"), link.optString("label"));
                if (target == null || target.url.length() > remaining) continue;
                remaining -= target.url.length();
                MailLink.add(links, target);
            }
        JSONArray parts = data.optJSONArray("files");
        if (parts != null)
            for (int i = 0; i < Math.min(parts.length(), 24); i++) {
                JSONObject file = parts.optJSONObject(i);
                if (file == null) continue;
                String part = file.optString("part"), name = file.optString("name").trim();
                if (validPart(part)
                        && get(part) == null
                        && !name.isEmpty()
                        && name.length() <= 140
                        && !name.matches("(?s).*[\\p{Cc}\\p{Cf}].*"))
                    files.add(new File(part, name.replaceAll("[\\\\/:*?\"<>|]", "_")));
            }
    }

    File get(String id) {
        for (File file : files) if (file.part.equals(id)) return file;
        return null;
    }

    JSONObject snapshot() throws JSONException {
        JSONArray destinations = new JSONArray(), attachments = new JSONArray();
        for (MailLink link : links)
            destinations.put(new JSONObject().put("url", link.url).put("label", link.label));
        for (File file : files)
            attachments.put(new JSONObject().put("part", file.part).put("name", file.name));
        return new JSONObject()
                .put("body", body)
                .put("links", destinations)
                .put("files", attachments);
    }

    static boolean validPart(String part) {
        return part != null
                && part.length() <= 48
                && part.matches("[1-9][0-9]{0,6}(\\.[1-9][0-9]{0,6}){0,7}");
    }

    // Independently verify the observed Webmail control before sending any session cookie.
    static boolean download(int provider, String url, String folder, String uid, String part) {
        if (url == null
                || url.length() > 2400
                || !validPart(part)
                || !WebmailSnapshot.validFolder(folder)
                || !WebmailSnapshot.validUid(uid)) return false;
        try {
            URI uri = URI.create(url);
            if (!"https".equals(uri.getScheme())
                    || !"wmail1.cc.ntu.edu.tw".equals(uri.getRawAuthority())
                    || uri.getRawFragment() != null
                    || uri.getRawQuery() == null) return false;
            Map<String, String> args = new HashMap<>();
            for (String field : uri.getRawQuery().split("&", -1)) {
                int split = field.indexOf('=');
                if (split <= 0 || field.indexOf(';') >= 0) return false;
                String key = field.substring(0, split);
                String value = URLDecoder.decode(field.substring(split + 1), "UTF-8");
                if (args.put(key, value) != null) return false;
            }
            if (provider == 0) {
                if (args.containsKey("_download") && !"1".equals(args.remove("_download")))
                    return false;
                if (args.containsKey("_token")
                        && !args.remove("_token").matches("[a-zA-Z0-9._~-]{1,256}")) return false;
                return uri.getRawPath().matches("/rc/(index\\.php)?")
                        && args.size() == 5
                        && "mail".equals(args.get("_task"))
                        && "get".equals(args.get("_action"))
                        && uid.equals(args.get("_uid"))
                        && folder.equals(args.get("_mbox"))
                        && part.equals(args.get("_part"));
            }
            return provider == 1
                    && "/imp/view.php".equals(uri.getRawPath())
                    && args.size() == 4
                    && "download_attach".equals(args.get("actionID"))
                    && uid.equals(args.get("index"))
                    && part.equals(args.get("id"))
                    && (folder.equals(args.get("mailbox")) || folder.equals(args.get("mbox")));
        } catch (Exception invalid) {
            return false;
        }
    }
}
