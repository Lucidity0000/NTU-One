package app.ntucool.companion;

import static app.ntucool.companion.Board.str;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.NodeVisitor;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A single page of an authorized Canvas course. No API or navigation target comes from a Link
 * header, iframe, LTI launch URL or third-party file host.
 */
final class CourseApi {
    enum Kind {
        INFO,
        MODULES,
        FILES,
        DISCUSS,
        MODULE,
        ASSIGNMENT,
        PAGE,
        TOPIC,
        FILE,
        WEB,
        HEADING,
        REPLY
    }

    static final int BATCH = 40, MAX_PAGES = 100;
    private static final Pattern FILE_PATH =
            Pattern.compile(
                    "^/(?:api/v1/)?(?:courses/([1-9][0-9]{0,15})/)?files/([1-9][0-9]{0,15})(?:/(?:download|preview))?/?$");
    private static final Pattern COURSE =
            Pattern.compile(
                    "^https://cool[.]ntu[.]edu[.]tw/courses/([1-9][0-9]{0,15})(?:[/?#].*)?$");
    private final String course, root, expectedOwner;
    private final boolean zh;
    private final CoolApi.Transport transport;
    private int budget;
    private boolean more;
    String account = "";

    /** File URLs are never stored in the planner. A fresh metadata check is required on open. */
    static final class Entry {
        final Kind kind;
        final String id, name, web;
        String sub = "", text = "", mime = "";
        // A submitted file is resolved against this student's attempt, not the course directory.
        String assignment = "";
        int attempt;
        int count = -1;
        long size = -1;
        boolean locked, pinned, unread;

        Entry(Kind kind, String id, String name, String web) {
            this.kind = kind;
            this.id = id;
            this.name = name;
            this.web = web;
        }

        boolean pdf() {
            return !locked
                    && ("application/pdf".equals(mime)
                            || name.toLowerCase(Locale.ROOT).endsWith(".pdf"));
        }

        boolean video() {
            return !locked
                    && (mime.startsWith("video/")
                            || name.toLowerCase(Locale.ROOT)
                                    .matches(".*[.](mp4|webm|m4v|mov|ogv)"));
        }
    }

    static final class Result {
        final List<Entry> items = new ArrayList<>();
        final List<String[]> details = new ArrayList<>();
        String title = "", by = "", text = "", note = "";
        boolean more, embedded;

        void field(String name, String value) {
            if (!value.isEmpty()) details.add(new String[] {name, value});
        }
    }

    CourseApi(String id, String owner, boolean zh, CoolApi.Transport transport) {
        if (!CoolApi.validId(id)) throw new IllegalArgumentException("Invalid course");
        course = id;
        root = CampusUrls.COOL + "courses/" + id;
        expectedOwner = owner;
        this.zh = zh;
        this.transport = transport;
    }

    static String courseId(JSONObject row) {
        String id = str(row.optJSONObject("coolSync"), "course");
        if (CoolApi.validId(id)) return id;
        return webCourse(str(row, "url"));
    }

    static String webCourse(String page) {
        Matcher match = COURSE.matcher(Board.link(page));
        return match.matches() ? match.group(1) : "";
    }

    static String fileId(String course, String raw) {
        if (raw == null || raw.length() > 4096 || !CoolApi.validId(course)) return "";
        try {
            URI link = URI.create(raw);
            if (link.isAbsolute()) {
                if (!"cool.ntu.edu.tw".equals(CampusUrls.host(raw))) return "";
            } else if (!raw.startsWith("/")
                    || raw.startsWith("//")
                    || link.getRawAuthority() != null) return "";
            Matcher m = FILE_PATH.matcher(link.getRawPath());
            if (m.matches() && (m.group(1) == null || course.equals(m.group(1)))) return m.group(2);
        } catch (IllegalArgumentException bad) {
        }
        return "";
    }

    static String slug(String title) {
        if (title == null
                || title.isEmpty()
                || title.length() > 512
                || title.equals(".")
                || title.equals("..")
                || title.matches(".*[/%?#\\\\].*")
                || title.codePoints().anyMatch(Character::isISOControl)) return "";
        try {
            return URLEncoder.encode(title, "UTF-8").replace("+", "%20");
        } catch (java.io.UnsupportedEncodingException never) {
            throw new AssertionError(never);
        }
    }

    Entry home(Kind tab) {
        String path;
        switch (tab) {
            case INFO:
                path = "/assignments/syllabus";
                break;
            case MODULES:
                path = "/modules";
                break;
            case FILES:
                path = "/files";
                break;
            case DISCUSS:
                path = "/discussion_topics";
                break;
            default:
                throw new IllegalArgumentException();
        }
        return new Entry(tab, "", "", root + path);
    }

    private String t(String en, String tw) {
        return zh ? tw : en;
    }

    private static String id(JSONObject data, String key) {
        String v = str(data, key);
        return CoolApi.validId(v) ? v : "";
    }

    private static String clean(String s, int max) {
        if (s.length() > max) s = s.substring(0, max) + "…";
        return s.replaceAll("[\\p{Cc}\\p{Cf}\\s]+", " ").trim();
    }

    private static String name(JSONObject o, String key) {
        return clean(str(o, key), 220);
    }

    private static String author(JSONObject o) {
        String s = name(o.optJSONObject("author"), "display_name");
        if (s.isEmpty()) s = name(o, "user_name");
        return s;
    }

    private static String date(JSONObject o, String key) {
        String s = str(o, key);
        if (s.isEmpty()) return "";
        try {
            return java.time.Instant.parse(s).atZone(Board.TAIPEI).toLocalDate().toString();
        } catch (java.time.DateTimeException invalid) {
            return "";
        }
    }

    static String join(String left, String right) {
        if (left.isEmpty()) return right;
        if (right.isEmpty()) return left;
        return left + "  ·  " + right;
    }

    static String bytes(long n) {
        if (n < 0) return "";
        if (n < 1024) return n + " B";
        if (n < 1048576) return String.format(Locale.US, "%.1f KiB", n / 1024.0);
        return String.format(Locale.US, "%.1f MiB", n / 1048576.0);
    }

    String request(String path) throws IOException {
        CoolApi.Response response = transport.get(CoolApi.ROOT + path);
        String s = response.body;
        if (s == null || (budget -= s.length()) < 0) throw new CoolApi.TooLarge();
        s = s.trim();
        if (s.startsWith("while(1);")) s = s.substring(9).trim();
        if (s.startsWith("<")) throw new CoolApi.SignIn();
        more = response.more;
        return s;
    }

    void authorize() throws IOException, JSONException {
        budget = CoolApi.LIMIT;
        if (!"".equals(expectedOwner) && !CoolApi.validId(expectedOwner))
            throw new CoolApi.AccountChanged();
        String who = id(new JSONObject(request("users/self/profile")), "id");
        if (who.isEmpty()) throw new CoolApi.SignIn();
        if (!expectedOwner.isEmpty() && !expectedOwner.equals(who))
            throw new CoolApi.AccountChanged();
        account = who;
        more = false;
    }

    private static void require(String id) throws IOException {
        if (!CoolApi.validId(id)) throw new CoolApi.Denied();
    }

    private static void sameId(JSONObject o, String id) throws IOException {
        if (!id.equals(str(o, "id"))) throw new CoolApi.Denied();
    }

    Result read(Entry entry, int page) throws IOException, JSONException {
        if (page < 1 || page > MAX_PAGES) throw new CoolApi.TooLarge();
        authorize();
        String base = "courses/" + course, q = "per_page=" + BATCH + "&page=" + page;
        Result result = new Result();
        JSONArray rows;
        switch (entry.kind) {
            case INFO:
                JSONObject info;
                try {
                    info =
                            new JSONObject(
                                    request(
                                            base
                                                    + "?include%5B%5D=syllabus_body&include%5B%5D=teachers&include%5B%5D=term"));
                } catch (CoolApi.Denied e) {
                    if (!e.invalidQuery) throw e;
                    info = new JSONObject(request(base + "?include%5B%5D=syllabus_body"));
                }
                sameId(info, course);
                information(result, info);
                return result;
            case MODULES:
                rows = list(base + "/modules?" + q);
                break;
            case MODULE:
                require(entry.id);
                rows =
                        list(
                                base
                                        + "/modules/"
                                        + entry.id
                                        + "/items?include%5B%5D=content_details&"
                                        + q);
                break;
            case FILES:
                rows = list(base + "/files?sort=name&order=asc&" + q);
                break;
            case DISCUSS:
                rows = list(base + "/discussion_topics?order_by=recent_activity&" + q);
                break;
            case PAGE:
                String slug = slug(entry.id);
                if (slug.isEmpty()) throw new CoolApi.Denied();
                JSONObject article = new JSONObject(request(base + "/pages/" + slug));
                if (locked(article)) throw new CoolApi.Denied();
                result.title = name(article, "title");
                result.by = date(article, "updated_at");
                result.text = rich(result, str(article, "body"));
                return result;
            case TOPIC:
                require(entry.id);
                String thread = base + "/discussion_topics/" + entry.id;
                JSONObject topic = new JSONObject(request(thread));
                sameId(topic, entry.id);
                if (locked(topic)) throw new CoolApi.Denied();
                result.title = name(topic, "title");
                result.by = join(author(topic), date(topic, "posted_at"));
                result.text = rich(result, str(topic, "message"));
                attach(result, topic.optJSONArray("attachments"));
                if (!topic.optBoolean(
                        "user_can_see_posts", !topic.optBoolean("require_initial_post"))) {
                    result.note =
                            t(
                                    "Open the topic in COOL to see when replies are released.",
                                    "請至 COOL 查看回覆的開放條件。");
                    return result;
                }
                if (topic.optInt("discussion_subentry_count", -1) == 0) return result;
                try {
                    rows = list(thread + "/entries?" + q);
                } catch (CoolApi.Denied denied) {
                    result.note =
                            t(
                                    "Open the conversation in COOL to read the replies.",
                                    "請至 COOL 閱讀完整回覆。");
                    return result;
                }
                break;
            default:
                throw new CoolApi.Denied();
        }
        result.more = more && page < MAX_PAGES;
        if (more && !result.more)
            result.note = t("Open COOL for remaining items.", "其餘項目請至 COOL 查看。");
        for (int i = 0; i < rows.length(); i++) {
            JSONObject o = rows.optJSONObject(i);
            if (o == null || !o.optBoolean("published", true)) continue;
            if (entry.kind == Kind.TOPIC) {
                reply(result, o);
                continue;
            }
            String id = id(o, "id");
            if (id.isEmpty()) continue;
            Entry row = null;
            switch (entry.kind) {
                case MODULES:
                    row =
                            new Entry(
                                    Kind.MODULE,
                                    id,
                                    name(o, "name"),
                                    root + "/modules#module_" + id);
                    row.count = o.optInt("items_count", -1);
                    row.locked = "locked".equals(o.optString("state"));
                    break;
                case MODULE:
                    row = moduleItem(o, id);
                    break;
                case FILES:
                    row = file(o, id);
                    break;
                case DISCUSS:
                    if (o.optBoolean("is_announcement") || o.optBoolean("is_deleted")) continue;
                    row =
                            new Entry(
                                    Kind.TOPIC,
                                    id,
                                    name(o, "title"),
                                    root + "/discussion_topics/" + id);
                    row.sub = join(author(o), date(o, "posted_at"));
                    row.count = o.optInt("discussion_subentry_count", -1);
                    row.unread = "unread".equals(o.optString("read_state"));
                    row.pinned = o.optBoolean("pinned");
                    break;
                default:
                    break;
            }
            if (row != null && !row.name.isEmpty()) {
                if (entry.kind != Kind.DISCUSS) row.locked |= locked(o);
                result.items.add(row);
            }
        }
        return result;
    }

    private JSONArray list(String path) throws IOException, JSONException {
        JSONArray records = new JSONArray(request(path));
        if (records.length() > 200) throw new CoolApi.TooLarge();
        return records;
    }

    static boolean locked(JSONObject o) {
        if (o == null) return false;
        return o.optBoolean("locked_for_user")
                || o.optBoolean("hidden_for_user")
                || o.optBoolean("access_restricted_by_date")
                || !o.optBoolean("published", true);
    }

    private void information(Result result, JSONObject course) throws IOException {
        if (locked(course)) throw new CoolApi.Denied();
        result.title = name(course, "name");
        result.field(t("Course code", "課程代碼"), name(course, "course_code"));
        result.field(t("Term", "學期"), name(course.optJSONObject("term"), "name"));
        JSONArray people = course.optJSONArray("teachers");
        List<String> labels = new ArrayList<>();
        for (int i = 0; people != null && i < Math.min(20, people.length()); i++) {
            JSONObject teacher = people.optJSONObject(i);
            String s = name(teacher, "display_name");
            if (s.isEmpty()) s = name(teacher, "name");
            if (!s.isEmpty()) labels.add(s);
        }
        result.field(t("Instructors", "授課教師"), String.join(", ", labels));
        result.field(t("Starts", "開始日期"), date(course, "start_at"));
        result.field(t("Ends", "結束日期"), date(course, "end_at"));
        result.text = rich(result, str(course, "syllabus_body"));
    }

    private Entry moduleItem(JSONObject o, String id) {
        String type = str(o, "type"), title = name(o, "title");
        String web = root + "/modules/items/" + id;
        String ref = id(o, "content_id");
        Entry item;
        if (type.equals("SubHeader")) return new Entry(Kind.HEADING, id, title, "");
        if (type.equals("File") && !ref.isEmpty()) {
            item = new Entry(Kind.FILE, ref, title, web);
            item.sub = t("File", "檔案");
        } else if (type.equals("Assignment") && !ref.isEmpty()) {
            item = new Entry(Kind.ASSIGNMENT, ref, title, root + "/assignments/" + ref);
            item.sub = t("Assignment", "作業");
        } else if (type.equals("Discussion") && !ref.isEmpty()) {
            item = new Entry(Kind.TOPIC, ref, title, root + "/discussion_topics/" + ref);
            item.sub = t("Discussion", "討論");
        } else if (type.equals("Page") && !slug(str(o, "page_url")).isEmpty()) {
            item = new Entry(Kind.PAGE, str(o, "page_url"), title, web);
            item.sub = t("Page", "頁面");
        } else {
            // Keep external tools and relative resources behind the authorized course page.
            item = new Entry(Kind.WEB, id, title, web);
            switch (type) {
                case "Assignment":
                    item.sub = t("Assignment", "作業");
                    break;
                case "Quiz":
                    item.sub = t("Quiz", "測驗");
                    break;
                case "ExternalTool":
                    item.sub = t("Course tool", "課程工具");
                    break;
                case "ExternalUrl":
                    item.sub = t("Link", "連結");
                    break;
                default:
                    item.sub = t("Open in COOL", "在 COOL 開啟");
                    break;
            }
        }
        JSONObject details = o.optJSONObject("content_details");
        item.locked = locked(details);
        if (details != null) item.sub = join(item.sub, date(details, "due_at"));
        return item;
    }

    Result instructions(JSONObject assignment) {
        Result result = new Result();
        result.text = rich(result, str(assignment, "description"));
        attach(result, assignment.optJSONArray("attachments"));
        return result;
    }

    static boolean fileLocked(JSONObject data) {
        return locked(data)
                || data.optBoolean("download_disabled")
                || !data.optBoolean("can_download", true);
    }

    Entry file(JSONObject o, String id) {
        String name = name(o, "display_name");
        if (name.isEmpty()) name = name(o, "filename");
        Entry f = new Entry(Kind.FILE, id, name, root + "/files/" + id);
        f.size = o.optLong("size", -1);
        f.mime = clean(str(o, "content-type"), 96).toLowerCase(Locale.ROOT);
        f.locked = fileLocked(o);
        f.sub =
                join(
                        f.pdf() ? "PDF" : f.video() ? t("Video", "影片") : t("File", "檔案"),
                        bytes(f.size));
        return f;
    }

    static JSONObject resolve(
            String course, String owner, boolean zh, CoolApi.Transport session, Entry item)
            throws IOException, JSONException {
        if (item.kind != Kind.FILE || item.locked) throw new CoolApi.Denied();
        return item.assignment.isEmpty()
                ? new CourseApi(course, owner, zh, session).metadata(item.id)
                : new Homework(course, owner, item.assignment, zh, session).file(item);
    }

    /**
     * Fetch current metadata. A file may have been restricted or replaced since the list loaded.
     */
    JSONObject metadata(String id) throws IOException, JSONException {
        require(id);
        authorize();
        JSONObject data = new JSONObject(request("courses/" + course + "/files/" + id));
        sameId(data, id);
        if (fileLocked(data) || data.has("course_id") && !course.equals(str(data, "course_id")))
            throw new CoolApi.Denied();
        return data;
    }

    private void attach(Result result, JSONArray files) {
        if (files == null) return;
        for (int i = 0; i < Math.min(files.length(), 12); i++) {
            JSONObject o = files.optJSONObject(i);
            String id = id(o, "id");
            if (!id.isEmpty() && (!o.has("course_id") || course.equals(str(o, "course_id"))))
                addFile(result, file(o, id));
        }
    }

    private void addFile(Result result, Entry next) {
        for (Entry old : result.items) {
            if (old.kind != Kind.FILE || !old.id.equals(next.id)) continue;
            old.locked |= next.locked;
            return;
        }
        if (!next.name.isEmpty()) result.items.add(next);
    }

    // Convert the visible prose to inert native text. No HTML is loaded in an application WebView.
    private String rich(Result result, String source) {
        return rich(result, source, 48000, 60);
    }

    private String rich(Result result, String source, int cap, int maxLinks) {
        if (source.isEmpty()) return "";
        if (source.length() > 320000) {
            source = source.substring(0, 320000);
            result.note = t("Open COOL to see the complete page.", "完整頁面請至 COOL 查看。");
        }
        Document doc = Jsoup.parseBodyFragment(source);
        doc.select("script,style,noscript,template,form,button,textarea,[hidden]").remove();
        if (!doc.select("video,iframe,object,embed").isEmpty()) result.embedded = true;
        doc.select("iframe,object,embed").remove();
        int n = 0;
        for (Element link :
                doc.select("a[href],a[data-api-endpoint],img,video,audio,source[src]")) {
            if (n++ >= maxLinks) break;
            // Extract an ID only. Recheck the course's file metadata on each open.
            String fid = fileId(course, link.attr(link.normalName().equals("a") ? "href" : "src"));
            if (fid.isEmpty()) fid = fileId(course, link.attr("data-api-endpoint"));
            if (fid.isEmpty()) continue;
            String title = clean(link.text(), 180);
            if (title.isEmpty()) title = clean(link.attr("title"), 180);
            if (title.isEmpty()) title = clean(link.attr("alt"), 180);
            if (title.isEmpty()) title = t("File ", "檔案 ") + fid;
            Entry f = new Entry(Kind.FILE, fid, title, root + "/files/" + fid);
            f.sub = t("Course file", "課程檔案");
            addFile(result, f);
        }
        doc.select("video,audio").remove();
        return visible(doc, cap);
    }

    static String visible(Document doc, int cap) {
        // Walk once. Inserting a separator node after each paragraph is quadratic on
        // long syllabuses and tables of readings.
        StringBuilder out = new StringBuilder();
        doc.body()
                .traverse(
                        new NodeVisitor() {
                            @Override
                            public void head(Node node, int depth) {
                                if (node instanceof TextNode)
                                    out.append(((TextNode) node).getWholeText());
                            }

                            @Override
                            public void tail(Node node, int depth) {
                                switch (node.nodeName()) {
                                    case "p":
                                    case "li":
                                    case "br":
                                    case "div":
                                    case "h1":
                                    case "h2":
                                    case "h3":
                                    case "h4":
                                    case "h5":
                                    case "h6":
                                    case "tr":
                                    case "blockquote":
                                        out.append('\n');
                                        break;
                                    case "td":
                                    case "th":
                                        out.append(' ');
                                        break;
                                }
                            }
                        });
        String s =
                out.toString()
                        .replaceAll("[\\p{Cf}\\x00-\\x09\\x0b-\\x1f\\x7f\\u00a0]+", " ")
                        .replaceAll(" +", " ")
                        .replaceAll(" *\\n *", "\n")
                        .replaceAll("\\n{3,}", "\n\n")
                        .trim();
        return s.length() > cap ? s.substring(0, cap) + "…" : s;
    }

    private void reply(Result result, JSONObject post) {
        if (locked(post)
                || post.optBoolean("deleted")
                || "deleted".equals(post.optString("workflow_state"))) return;
        String author = author(post), msg = str(post, "message");
        if (msg.length() > 24000) msg = msg.substring(0, 24000) + "…";
        Result content = new Result();
        JSONObject single = post.optJSONObject("attachment");
        if (single != null) attach(content, new JSONArray().put(single));
        attach(content, post.optJSONArray("attachments"));
        Entry e =
                new Entry(
                        Kind.REPLY,
                        id(post, "id"),
                        author.isEmpty() ? t("Reply", "回覆") : author,
                        "");
        e.sub = date(post, "created_at");
        e.text = rich(content, msg, 2400, 12);
        e.count = post.optInt("reply_count", 0);
        if (e.text.isEmpty() && content.items.isEmpty() && post.has("attachment"))
            e.text = t("Attachment in COOL", "附件請至 COOL 查看");
        if (!e.text.isEmpty() || !content.items.isEmpty()) {
            result.items.add(e);
            result.items.addAll(content.items);
        }
    }
}
