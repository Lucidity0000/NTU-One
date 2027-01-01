package app.ntucool.companion;

import static app.ntucool.companion.Homework.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URL;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.cert.Certificate;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;

import javax.net.ssl.HttpsURLConnection;

/** Offline Canvas API contract. No network, university account or real files. */
public final class HomeworkTest {
    private static final String ROOT = CampusUrls.COOL;
    private static final String API = CoolApi.ROOT;
    private static final String PATH = "courses/42/assignments/7";
    private static final String ASSIGNMENT = API + PATH;
    private static final String POST = ASSIGNMENT + "/submissions";
    private static final String CREATE = POST + "/self/files";
    static final String USER = "user=sample; _csrf_token=a%2Bb%2Fc%3D%3D; state=demo";
    private static final String RULES =
            "{id:7,course_id:42,name:'Lab report',allowed_attempts:2,"
                + "submission_types:['online_upload','online_url','online_text_entry'],allowed_extensions:['PDF','.zip'],description:'<p>Read"
                + " this</p><script>hidden</script><a"
                + " href=\"/courses/42/files/4?verifier=hidden\">Guide.pdf</a>'}";
    private static final String NEW =
            "{id:81,user_id:9,assignment_id:7,attempt:null,workflow_state:'unsubmitted'}";
    private static final String FILE =
            "{id:601,display_name:'Report.pdf',size:4,url:'/files/601/download?verifier=private'}";
    private static final String RECEIPT =
            "{id:81,user_id:9,assignment_id:7,attempt:1,workflow_state:'submitted',"
                + "submitted_at:'2026-05-01T05:00:00Z',submission_type:'online_upload',attachments:["
                    + FILE
                    + "]}";
    private static final ArrayDeque<Reply> expected = new ArrayDeque<>();
    private static final CourseTransfer.Progress progress = (n, total) -> {};
    private static int posts;

    static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    interface Step {
        void run() throws Exception;
    }

    static void reject(Class<?> type, Step step) throws Exception {
        try {
            step.run();
        } catch (Exception e) {
            if (type.isInstance(e)) return;
            throw e;
        }
        throw new AssertionError("Expected " + type);
    }

    static final class Reply extends HttpsURLConnection {
        final int status;
        final String verb, body;
        String redirect, disposition, type = "application/json";
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        Reply(String verb, String address, int status, String body) throws Exception {
            super(URI.create(address).toURL());
            this.verb = verb;
            this.status = status;
            this.body = body;
            expected.add(this);
        }

        String sent() {
            return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        }

        public String getCipherSuite() {
            throw new AssertionError();
        }

        public Certificate[] getLocalCertificates() {
            throw new AssertionError();
        }

        public Certificate[] getServerCertificates() {
            throw new AssertionError();
        }

        public void connect() {
            throw new AssertionError();
        }

        public void disconnect() {}

        public boolean usingProxy() {
            return false;
        }

        public String getContentType() {
            return type;
        }

        public String getHeaderField(String name) {
            if (name.equals("Content-Disposition")) return disposition;
            return name.equals("Location") ? redirect : null;
        }

        public OutputStream getOutputStream() {
            check("POST".equals(verb) && getDoOutput() && fixedContentLength > 0);
            posts++;
            return bytes;
        }

        public int getResponseCode() throws IOException {
            check(
                    getRequestMethod().equals(verb)
                            && !getUseCaches()
                            && !getInstanceFollowRedirects());
            check(getReadTimeout() > 0 && getConnectTimeout() > 0);
            if ("POST".equals(verb)) check(getDoOutput() && bytes.size() == fixedContentLength);
            if (url.getPath().equals("/files_api")) {
                check(
                        getRequestProperty("Cookie") == null
                                && getRequestProperty("X-CSRF-Token") == null);
            } else {
                check(USER.equals(getRequestProperty("Cookie")));
                if ("POST".equals(verb))
                    check("a+b/c==".equals(getRequestProperty("X-CSRF-Token")));
            }
            if (status < 0) throw new IOException("Interrupted");
            return status;
        }

        public InputStream getInputStream() {
            check(status == 200 || status == 201);
            return stream(body);
        }
    }

    static ByteArrayInputStream stream(String s) {
        return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8));
    }

    static Reply get(String path, String raw) throws Exception {
        return new Reply("GET", path, 200, raw);
    }

    static void profile() throws Exception {
        get(API + "users/self/profile", "while(1); {id:'9'}");
    }

    static void details(String rules, String current) throws Exception {
        profile();
        get(ASSIGNMENT + "?include%5B%5D=can_submit", rules);
        get(POST + "/self?include%5B%5D=submission_history", current);
    }

    static void ticket(String id, int size) throws Exception {
        new Reply(
                "POST",
                CREATE,
                200,
                "{id:"
                        + id
                        + ",upload_url:'"
                        + ROOT
                        + "files_api?on_duplicate=rename',"
                        + "upload_params:{key:'safe',acl:'private',Policy:'abc',Signature:'def'}}");
        Reply upload = new Reply("POST", ROOT + "files_api?on_duplicate=rename", 302, "");
        upload.redirect = "/api/v1/files/" + id + "/create_success?uuid=sample";
        get(
                ROOT.substring(0, ROOT.length() - 1) + upload.redirect,
                "{id:" + id + ",size:" + size + "}");
    }

    static Homework api() throws IOException {
        CourseTransfer transport = new CourseTransfer(url -> USER, true);
        return new Homework("42", "9", "7", false, new HomeworkHttp(transport, "42", "7"));
    }

    static Page read(String rules, String submission) throws Exception {
        details(rules, submission);
        Page page = api().load();
        check(expected.isEmpty());
        String display = HomeworkData.encode(page, false);
        check(!display.contains("verifier=private"));
        Page restored = HomeworkData.decode(display, false);
        check(restored.matches(page) && restored.reason() == page.reason());
        check(restored.current.answer.equals(page.current.answer));
        check(restored.previous.size() == page.previous.size());
        Page approved = HomeworkData.decode(HomeworkData.encode(restored, true), true);
        check(approved.matches(page) && approved.reason() == page.reason());
        return restored;
    }

    static void pages() throws Exception {
        check(taskId(new JSONObject().put("url", ROOT + PATH), "42").equals("7"));
        for (String bad :
                Arrays.asList(
                        "courses/42/quizzes/7",
                        "courses/43/assignments/7",
                        "courses/42/assignments/7/submissions/5",
                        "courses/42/assignments/7?override=8",
                        "courses/42/assignments/%37",
                        "courses/42/assignments/0")) {
            check(taskId(new JSONObject().put("url", ROOT + bad), "42").isEmpty());
        }
        reject(IllegalArgumentException.class, () -> new Homework("42", "", "7", true, null));
        reject(IllegalArgumentException.class, () -> root("42", "7/other"));
        profile();
        get(ASSIGNMENT + "?include%5B%5D=can_submit", RULES);
        new Reply("GET", POST + "/self?include%5B%5D=submission_history", 403, "");
        Page restricted = api().load();
        check(
                restricted.instructions.items.size() == 1
                        && restricted.recordUnavailable
                        && restricted.reason() == Reason.UNAVAILABLE);
        reject(
                Invalid.class,
                () ->
                        api().submit(
                                        restricted,
                                        new Draft(
                                                Mode.TEXT, Collections.emptyList(), "Do not send"),
                                        progress));
        Page p = read(RULES, NEW);
        check(
                p.reason() == Reason.READY
                        && !p.current.submitted()
                        && p.limit == 2
                        && p.modes.size() == 3);
        check(p.instructions.text.contains("Read this") && !p.instructions.text.contains("hidden"));
        check(
                p.instructions.items.size() == 1
                        && !p.instructions.items.get(0).web.contains("verifier"));
        check(
                p.accepts("資料.PdF")
                        && p.accepts("source.zip")
                        && !p.accepts("name.pdf.exe")
                        && !p.accepts("../fake.pdf"));
        check(
                read(RULES.replace("allowed_attempts:2", "allowed_attempts:1"), RECEIPT).reason()
                        == Reason.ATTEMPTS);
        check(
                read(
                                        RULES.replace("allowed_attempts:2", "allowed_attempts:1"),
                                        RECEIPT.replace("id:81", "id:81,extra_attempts:1"))
                                .reason()
                        == Reason.READY);
        check(read(RULES, NEW.replace("id:81", "id:81,excused:true")).reason() == Reason.EXCUSED);
        check(read(RULES, NEW.replace("unsubmitted", "graded")).reason() == Reason.UNAVAILABLE);
        check(
                read(RULES.replace("id:7", "id:7,can_submit:false"), NEW).reason()
                        == Reason.UNAVAILABLE);
        for (String rule :
                Arrays.asList(
                        "locked_for_user:true",
                        "in_closed_grading_period:true",
                        "unlock_at:'2999-01-01T00:00:00Z'",
                        "lock_at:'2000-01-01T00:00:00Z'",
                        "lock_at:'bad'")) {
            check(read(RULES.replace("id:7", "id:7," + rule), NEW).reason() == Reason.CLOSED);
        }
        for (String rule :
                Arrays.asList(
                        "turnitin_enabled:true", "require_lockdown_browser:true", "quiz_id:78"))
            check(read(RULES.replace("id:7", "id:7," + rule), NEW).reason() == Reason.SPECIAL);
        check(
                read(RULES.replace("id:7", "id:7,due_at:'2000-01-01T00:00:00Z'"), NEW).reason()
                        == Reason.READY);
        get(API + "users/self/profile", "{id:8}");
        reject(CoolApi.AccountChanged.class, () -> api().load());
        profile();
        get(
                ASSIGNMENT + "?include%5B%5D=can_submit",
                RULES.replace("course_id:42", "course_id:43"));
        reject(CoolApi.Denied.class, () -> api().load());
        reject(
                CoolApi.AccountChanged.class,
                () -> read(RULES, NEW.replace("user_id:9", "user_id:8")));
        reject(
                CoolApi.AccountChanged.class,
                () -> read(RULES, NEW.replace("assignment_id:7", "assignment_id:70")));
        JSONObject submitted =
                new JSONObject(RECEIPT)
                        .put("attempt", 2)
                        .put("attachments", new JSONArray())
                        .put(
                                "submission_history",
                                new JSONArray()
                                        .put(new JSONObject(RECEIPT).put("user_id", 8))
                                        .put(new JSONObject(RECEIPT))
                                        .put(new JSONObject(RECEIPT)));
        Page history = read(RULES, submitted.toString());
        check(history.previous.size() == 1 && history.previous.get(0).files.size() == 1);
        CourseApi.Entry item = history.previous.get(0).files.get(0);
        check(item.attempt == 1 && item.assignment.equals("7") && !item.web.contains("private"));
        profile();
        get(POST + "/self?include%5B%5D=submission_history", submitted.toString());
        check(api().file(item).getString("url").contains("verifier=private"));
        profile();
        get(POST + "/self?include%5B%5D=submission_history", RECEIPT.replace("601", "602"));
        reject(CoolApi.Denied.class, () -> api().file(item));
        profile();
        get(
                POST + "/self?include%5B%5D=submission_history",
                RECEIPT.replace("user_id:9", "user_id:8"));
        reject(CoolApi.AccountChanged.class, () -> api().file(item));
        JSONObject past = new JSONObject(RECEIPT);
        past.getJSONArray("attachments").getJSONObject(0).put("id", "missing");
        Page incomplete =
                read(
                        RULES,
                        new JSONObject(submitted.toString())
                                .put("submission_history", new JSONArray().put(past))
                                .toString());
        check(
                incomplete.current.submitted()
                        && incomplete.historyUnavailable
                        && incomplete.previous.isEmpty());
        Page limited = read(RULES, RECEIPT.replace("size:4", "size:4,download_disabled:true"));
        CourseApi.Entry denied = limited.current.files.get(0);
        check(denied.locked);
        reject(CoolApi.Denied.class, () -> CourseApi.resolve("42", "9", false, null, denied));
        check(expected.isEmpty() && posts == 0);
        System.out.println(
                "PASS  assignment identity, history, locks, due dates, attempt limits, private"
                        + " files");
    }

    static void submission(File folder) throws Exception {
        Page page = read(RULES, NEW);
        for (String url :
                Arrays.asList(
                        "file:///hidden",
                        "javascript:void(0)",
                        "https://user@server.net/",
                        "https://example.org:65536",
                        "missing",
                        "https://ex.org/\nhello"))
            check(!new Draft(Mode.URL, Collections.emptyList(), url).valid(page));
        check(!new Draft(Mode.TEXT, Collections.emptyList(), "     ").valid(page));
        for (Mode mode : Arrays.asList(Mode.TEXT, Mode.URL)) {
            String input =
                    mode == Mode.TEXT
                            ? "Hello\n<b> & world"
                            : "https://example.org/work?id=17&ok=1";
            Draft draft = new Draft(mode, Collections.emptyList(), input);
            check(draft.valid(page));
            JSONObject accepted =
                    new JSONObject(RECEIPT)
                            .put("submission_type", mode.wire)
                            .put("attachments", new JSONArray())
                            .put(
                                    mode == Mode.TEXT ? "body" : "url",
                                    mode == Mode.TEXT ? draft.html() : draft.answer);
            details(RULES, NEW);
            Reply send = new Reply("POST", POST, 201, accepted.toString());
            details(RULES, accepted.toString());
            Page response = api().submit(page, draft, progress);
            check(response.current.answer.equals(input) && response.current.submitted());
            check(
                    send.sent()
                            .contains(
                                    mode == Mode.TEXT
                                            ? "Hello%3Cbr%3E%26lt%3Bb%26gt%3B+%26amp%3B+world"
                                            : "id%3D17%26ok%3D1"));
        }
        Draft text = new Draft(Mode.TEXT, Collections.emptyList(), "Practice");
        details(RULES, NEW);
        new Reply("POST", POST, 422, "");
        reject(CoolApi.Denied.class, () -> api().submit(page, text, progress));
        details(RULES, NEW);
        new Reply("POST", POST, 500, "");
        reject(Unconfirmed.class, () -> api().submit(page, text, progress));
        JSONObject other =
                new JSONObject(RECEIPT)
                        .put("submission_type", Mode.TEXT.wire)
                        .put("body", "<p>Different answer</p>");
        details(RULES, NEW);
        new Reply("POST", POST, 201, other.toString());
        details(RULES, other.toString());
        reject(Unconfirmed.class, () -> api().submit(page, text, progress));
        int count = posts;
        details(RULES, NEW);
        new Reply("POST", POST, 0, "");
        reject(
                java.util.concurrent.CancellationException.class,
                () ->
                        api().submit(
                                        page,
                                        text,
                                        (n, total) -> {
                                            if (total == -1)
                                                throw new java.util.concurrent
                                                        .CancellationException();
                                        }));
        check(expected.isEmpty() && posts == count);
        try (WorkFile first =
                        WorkFile.stage(
                                folder, "報告.pdf", "application/pdf", 4, stream("test"), 100);
                WorkFile second =
                        WorkFile.stage(
                                folder, "src.zip", "application/zip", -1, stream("abc"), 100)) {
            check(folder.list().length == 0);
            Draft files = new Draft(Mode.FILES, Arrays.asList(first, second), "");
            check(files.valid(page) && files.bytes() == 7);
            check(!new Draft(Mode.FILES, Arrays.asList(first, first), "").valid(page));
            check(!new Draft(Mode.FILES, Arrays.asList(first), "ignored").valid(page));
            JSONObject both = new JSONObject(RECEIPT);
            both.getJSONArray("attachments")
                    .put(new JSONObject("{id:602,size:3,display_name:'src.zip'}"));
            int before = posts;
            details(RULES, NEW);
            Reply reserve =
                    new Reply(
                            "POST",
                            CREATE,
                            200,
                            "{id:'601',upload_url:'/files_api',upload_params:{Policy:'ticket',Filename:'報告.pdf',Signature:'signed'}}");
            Reply upload = new Reply("POST", ROOT + "files_api", 201, FILE);
            ticket("602", 3);
            details(RULES, NEW);
            Reply submit = new Reply("POST", POST, 201, both.toString());
            details(RULES, both.toString());
            Page response = api().submit(page, files, progress);
            check(posts == before + 5 && response.current.files.size() == 2 && expected.isEmpty());
            check(
                    reserve.sent().contains("submit_assignment=false")
                            && reserve.sent().contains("on_duplicate=rename")
                            && reserve.sent().contains("size=4")
                            && reserve.sent().contains("name=%E5%A0%B1%E5%91%8A.pdf"));
            check(
                    upload.sent().indexOf("name=\"Policy\"")
                            < upload.sent().indexOf("name=\"file\""));
            check(
                    upload.sent().contains("filename=\"報告.pdf\"")
                            && upload.sent().contains("test\r\n--"));
            check(
                    submit.sent()
                            .equals(
                                    "submission%5Bsubmission_type%5D=online_upload"
                                        + "&submission%5Bfile_ids%5D%5B%5D=601&submission%5Bfile_ids%5D%5B%5D=602"));

            before = posts;
            details(RULES, RECEIPT);
            reject(Changed.class, () -> api().submit(page, files, progress));
            details(RULES.replace("id:7", "id:7,group_category_id:5"), NEW);
            reject(Changed.class, () -> api().submit(page, files, progress));
            check(posts == before);
            details(RULES, NEW);
            ticket("601", 4);
            new Reply("POST", CREATE, 403, "");
            reject(CoolApi.Denied.class, () -> api().submit(page, files, progress));
            check(posts == before + 3 && expected.isEmpty());
            Draft one = new Draft(Mode.FILES, Collections.singletonList(first), "");
            details(RULES, NEW);
            ticket("601", 4);
            details(RULES, RECEIPT);
            reject(Changed.class, () -> api().submit(page, one, progress));
            check(expected.isEmpty());
            details(RULES, NEW);
            ticket("601", 4);
            details(RULES, NEW);
            before = posts;
            new Reply("POST", POST, -1, "");
            reject(Unconfirmed.class, () -> api().submit(page, one, progress));
            check(posts == before + 3 && expected.isEmpty());
            details(RULES, NEW);
            ticket("601", 4);
            details(RULES, NEW);
            new Reply("POST", POST, 201, RECEIPT);
            details(RULES, RECEIPT.replace("601", "622"));
            reject(Unconfirmed.class, () -> api().submit(page, one, progress));
            check(expected.isEmpty());
            details(RULES, NEW);
            new Reply(
                    "POST",
                    CREATE,
                    200,
                    "{upload_url:'https://other.invalid/files_api',upload_params:{key:'x'}}");
            reject(CourseTransfer.Unsupported.class, () -> api().submit(page, one, progress));
            check(expected.isEmpty());
        }
        System.out.println(
                "PASS  text, URL, multi-file hand-in, callback, partial failure, changed attempt,"
                        + " lost response and receipt mismatch");
    }

    static void transfer(File folder) throws Exception {
        for (String invalid : Arrays.asList("fake/hi", "..", "x\\y", "x\"\r\n", "x\u202ey", "."))
            check(!WorkFile.validName(invalid));
        reject(
                IOException.class,
                () -> WorkFile.stage(folder, "ok.txt", "text/plain", 4, stream("a"), 4));
        reject(
                IOException.class,
                () -> WorkFile.stage(folder, "ok.txt", "text/plain", -1, stream(""), 4));
        reject(
                CoolApi.TooLarge.class,
                () -> WorkFile.stage(folder, "ok.txt", "text/plain", -1, stream("12345"), 4));
        check(folder.list().length == 0);
        for (String cookie :
                Arrays.asList(
                        "user=test",
                        "_csrf_token=%0aabc",
                        "_csrf_token=ab; _csrf_token=cd",
                        "_csrf_token=%"))
            reject(CoolApi.SignIn.class, () -> HomeworkHttp.csrf(cookie));
        for (String attack :
                Arrays.asList(
                        "https://other.invalid/files_api",
                        "//other.invalid/files_api",
                        "/files_api/../../",
                        "http://cool.ntu.edu.tw/files_api",
                        "/login",
                        "/files_api#x",
                        "/api/v1/files/1/create_success",
                        "https://cool.ntu.edu.tw@evil.invalid/files_api"))
            reject(
                    CourseTransfer.Unsupported.class,
                    () -> HomeworkHttp.destination(attack, false, ""));
        reject(
                CourseTransfer.Unsupported.class,
                () -> HomeworkHttp.destination("/api/v1/files/11/create_success", true, "12"));
        CourseTransfer client = new CourseTransfer(url -> USER);
        JSONObject metadata =
                new JSONObject("{id:21,display_name:'Data.zip',url:'/files/21/download',size:4}");
        String file = ROOT + "files/21/download";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Step save =
                () ->
                        client.save(
                                "42", "21", metadata, out, progress, CourseTransfer.DOWNLOAD_LIMIT);
        get(file, "test").type = "application/zip";
        save.run();
        check(out.toString("UTF-8").equals("test"));
        get(file, "test").type = "text/html; charset=utf-8";
        reject(CoolApi.SignIn.class, save);
        get(file, "ab").type = "application/zip";
        reject(IOException.class, save);
        new Reply("GET", file, 302, "").redirect = "https://other.invalid/file.zip";
        reject(CourseTransfer.Unsupported.class, save);
        reject(CoolApi.TooLarge.class, () -> client.save("42", "21", metadata, out, progress, 3));
        metadata.put("size", 10);
        get(file, " <html>SSO").type = "application/octet-stream";
        reject(CoolApi.SignIn.class, save);
        metadata.put("size", 13).put("display_name", "Handout.pdf");
        get(file, "<html>Sign in").type = "application/octet-stream";
        reject(CourseTransfer.Unsupported.class, save);
        metadata.put("display_name", "Handout.html").put("content-type", "text/html");
        get(file, "<html>Sign in").type = "text/html";
        reject(CoolApi.SignIn.class, save);
        Reply html = get(file, "<html>Example");
        html.type = "text/html; charset=utf-8";
        html.disposition = "attachment; filename=Handout.html";
        out.reset();
        save.run();
        check(out.toString("UTF-8").equals("<html>Example"));
        metadata.put("can_download", false);
        reject(CoolApi.Denied.class, save);
        metadata.put("can_download", true).put("size", CourseTransfer.DOWNLOAD_LIMIT + 1);
        reject(CoolApi.TooLarge.class, save);
        check(expected.isEmpty());
        System.out.println(
                "PASS  private staging, filename and session boundaries, COOL-only transfers,"
                        + " incomplete and restricted downloads");
    }

    static Reply connection(URL url) {
        Reply next = expected.poll();
        if (next == null || !url.toString().equals(next.getURL().toString()))
            throw new AssertionError("Unexpected request " + url);
        return next;
    }

    // Also used by the permissionless Android test with its document picker.
    static void prepareForm(int size) throws Exception {
        check(posts == 0 && expected.isEmpty());
        details(RULES, NEW);
        details(RULES, NEW);
        ticket("601", size);
        ticket("602", size);
        details(RULES, NEW);
        JSONObject stored = new JSONObject(RECEIPT);
        JSONArray files = stored.getJSONArray("attachments");
        files.getJSONObject(0).put("display_name", "Sample.pdf").put("size", size);
        files.put(
                new JSONObject().put("id", 602).put("size", size).put("display_name", "Notes.pdf"));
        new Reply("POST", POST, 201, stored.toString());
        details(RULES, stored.toString());
        details(RULES, stored.toString());
        // The second response is lost. A manual status check must never post again.
        new Reply("POST", POST, -1, "");
        stored.put("attempt", 2)
                .put("body", "<p>Revision</p>")
                .put("submission_type", Mode.TEXT.wire)
                .remove("attachments");
        details(RULES, stored.toString());
    }

    static int writes() {
        return posts;
    }

    static boolean complete() {
        return expected.isEmpty();
    }

    public static void main(String[] args) throws Exception {
        URL.setURLStreamHandlerFactory(
                protocol ->
                        new URLStreamHandler() {
                            @Override
                            protected java.net.URLConnection openConnection(URL url) {
                                return connection(url);
                            }
                        });
        File folder = Files.createTempDirectory("course-test").toFile();
        try {
            pages();
            submission(folder);
            transfer(folder);
        } finally {
            check(folder.delete());
        }
    }
}
