package app.ntucool.companion;

import static app.ntucool.companion.Board.str;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;

/** Canvas submission API. Fixed-length requests, no automatic redirects or repeat writes. */
final class HomeworkHttp implements Homework.Writer {
    private static final Pattern SUCCESS =
            Pattern.compile("^/api/v1/files/([1-9][0-9]{0,15})/create_success/?$");
    private static final String JSON = "application/json+canvas-string-ids, application/json";
    private final String path;
    private final CourseTransfer session;

    HomeworkHttp(CourseTransfer session, String course, String assignment) {
        this.session = session;
        path = Homework.root(course, assignment) + "/submissions";
    }

    @Override
    public CoolApi.Response get(String url) throws IOException {
        return session.get(url);
    }

    static String csrf(String cookie) throws IOException {
        String token = "";
        if (cookie != null) {
            for (String part : cookie.split(";")) {
                String entry = part.trim();
                if (!entry.startsWith("_csrf_token=")) continue;
                if (!token.isEmpty()) throw new CoolApi.SignIn();
                try {
                    token =
                            URLDecoder.decode(
                                    entry.substring("_csrf_token=".length()).replace("+", "%2B"),
                                    "UTF-8");
                } catch (IllegalArgumentException malformed) {
                    throw new CoolApi.SignIn();
                }
            }
        }
        if (!token.matches("[a-zA-Z0-9+/=_-]{1,2048}")) throw new CoolApi.SignIn();
        return token;
    }

    private static String field(String key, String value) throws IOException {
        return URLEncoder.encode(key, "UTF-8") + "=" + URLEncoder.encode(value, "UTF-8");
    }

    private static JSONObject json(String text) throws JSONException, IOException {
        String raw = text.trim();
        if (raw.startsWith("while(1);")) raw = raw.substring(9).trim();
        if (raw.startsWith("<")) throw new CoolApi.SignIn();
        return new JSONObject(raw);
    }

    private JSONObject response(HttpsURLConnection c, int status)
            throws IOException, JSONException {
        if (status == 401 || status >= 300 && status < 400) throw new CoolApi.SignIn();
        if (status == 429) throw new CoolApi.Busy();
        if (status >= 400 && status < 500) throw new CoolApi.Denied(status);
        if (status != 200 && status != 201) throw new IOException();
        String type = c.getContentType();
        if (type == null || !type.toLowerCase(Locale.ROOT).contains("json"))
            throw new CoolApi.SignIn();
        JSONObject data = json(Board.text(c.getInputStream(), CoolApi.LIMIT));
        session.check();
        return data;
    }

    private JSONObject post(String endpoint, String form, Runnable starting)
            throws IOException, JSONException {
        session.deadline(600);
        byte[] bytes = form.getBytes(StandardCharsets.UTF_8);
        HttpsURLConnection c = session.connect(CoolApi.ROOT + endpoint, JSON, true);
        try {
            String token = csrf(c.getRequestProperty("Cookie"));
            c.setRequestMethod("POST");
            c.setRequestProperty("X-CSRF-Token", token);
            c.setRequestProperty("X-Requested-With", "XMLHttpRequest");
            c.setRequestProperty("Origin", "https://cool.ntu.edu.tw");
            c.setRequestProperty(
                    "Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(bytes.length);
            session.check();
            if (starting != null) starting.run();
            int status = -1;
            try {
                try (OutputStream out = c.getOutputStream()) {
                    out.write(bytes);
                }
                status = c.getResponseCode();
                return response(c, status);
            } catch (IOException | JSONException e) {
                // A 4xx refusal is definitive. Other failures after sending the final
                // request can leave the student unsure whether the attempt was used.
                if (starting != null && !(status >= 400 && status < 500))
                    throw new Homework.Unconfirmed(e);
                throw e;
            }
        } finally {
            c.disconnect();
        }
    }

    @Override
    public JSONObject submit(
            String endpoint, Homework.Draft draft, List<String> ids, Runnable starting)
            throws IOException, JSONException {
        if (!path.equals(endpoint)) throw new CoolApi.Denied();
        StringBuilder form =
                new StringBuilder(field("submission[submission_type]", draft.mode.wire));
        switch (draft.mode) {
            case FILES:
                if (ids.isEmpty() || ids.size() != draft.files.size()) throw new CoolApi.Denied();
                for (String id : ids) {
                    if (!CoolApi.validId(id)) throw new CoolApi.Denied();
                    form.append('&').append(field("submission[file_ids][]", id));
                }
                break;
            case TEXT:
                form.append('&').append(field("submission[body]", draft.html()));
                break;
            case URL:
                form.append('&').append(field("submission[url]", draft.answer));
                break;
        }
        return post(endpoint, form.toString(), starting);
    }

    static String destination(String raw, boolean callback, String expectedId) throws IOException {
        if (raw == null || raw.length() > 8192) throw new CourseTransfer.Unsupported();
        if (raw.startsWith("/") && !raw.startsWith("//")) raw = CampusUrls.COOL + raw.substring(1);
        if (!raw.startsWith(CampusUrls.COOL) || !"cool.ntu.edu.tw".equals(CampusUrls.host(raw)))
            throw new CourseTransfer.Unsupported();
        URI uri = URI.create(raw);
        if (uri.getRawFragment() != null) throw new CourseTransfer.Unsupported();
        if (!callback) {
            if (!"/files_api".equals(uri.getRawPath())) throw new CourseTransfer.Unsupported();
        } else {
            Matcher m = SUCCESS.matcher(uri.getRawPath());
            if (!m.matches() || !expectedId.isEmpty() && !m.group(1).equals(expectedId))
                throw new CourseTransfer.Unsupported();
        }
        return raw;
    }

    private static byte[] prefix(JSONObject params, WorkFile file, String boundary)
            throws IOException, JSONException {
        if (params.length() < 1 || params.length() > 64 || !WorkFile.validName(file.name))
            throw new CourseTransfer.Unsupported();
        StringBuilder start = new StringBuilder();
        for (Iterator<String> keys = params.keys(); keys.hasNext(); ) {
            String key = keys.next();
            Object value = params.get(key);
            if (!key.matches("[a-zA-Z0-9_.-]{1,120}")
                    || "file".equalsIgnoreCase(key)
                    || !(value instanceof String
                            || value instanceof Number
                            || value instanceof Boolean)) throw new CourseTransfer.Unsupported();
            start.append("--")
                    .append(boundary)
                    .append("\r\nContent-Disposition: form-data; name=\"")
                    .append(key)
                    .append("\"\r\n\r\n")
                    .append(value)
                    .append("\r\n");
            if (start.length() > 131072) throw new CoolApi.TooLarge();
        }
        // Canvas requires every server-supplied form field first and the file part last.
        return start.append("--")
                .append(boundary)
                .append("\r\nContent-Disposition: form-data; name=\"file\"; filename=\"")
                .append(file.name)
                .append("\"\r\nContent-Type: ")
                .append(file.mime)
                .append("\r\n\r\n")
                .toString()
                .getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public String upload(String endpoint, WorkFile file, CourseTransfer.Progress progress)
            throws IOException, JSONException {
        if (!(path + "/self/files").equals(endpoint)) throw new CoolApi.Denied();
        JSONObject ticket =
                post(
                        endpoint,
                        field("name", file.name)
                                + "&size="
                                + file.size
                                + "&"
                                + field("content_type", file.mime)
                                + "&on_duplicate=rename&submit_assignment=false",
                        null);
        String expected = str(ticket, "id");
        if (!expected.isEmpty() && !CoolApi.validId(expected)) throw new CoolApi.Denied();
        String url = destination(str(ticket, "upload_url"), false, "");
        JSONObject params = ticket.getJSONObject("upload_params");
        String boundary = "NTUOne" + UUID.randomUUID().toString();
        byte[] start = prefix(params, file, boundary);
        byte[] end = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.US_ASCII);
        session.deadline(600);
        // The upload ticket itself authorizes this request. Do not send session headers.
        HttpsURLConnection c = session.connect(url, JSON, false);
        JSONObject uploaded;
        try {
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
            c.setFixedLengthStreamingMode(start.length + file.size + end.length);
            session.check();
            try (OutputStream out = c.getOutputStream()) {
                out.write(start);
                file.writeTo(out, progress);
                out.write(end);
            }
            int status = c.getResponseCode();
            if (status == 301 || status == 302 || status == 303) {
                String location = destination(c.getHeaderField("Location"), true, expected);
                Matcher match = SUCCESS.matcher(URI.create(location).getRawPath());
                if (!match.matches()) throw new CoolApi.Denied();
                expected = match.group(1);
                c.disconnect();
                uploaded = json(session.get(location).body);
            } else uploaded = response(c, status);
        } finally {
            c.disconnect();
        }
        String id = str(uploaded, "id");
        if (!CoolApi.validId(id)
                || !expected.isEmpty() && !expected.equals(id)
                || uploaded.optLong("size", -1) != file.size
                || CourseApi.locked(uploaded)) throw new CoolApi.Denied();
        return id;
    }
}
