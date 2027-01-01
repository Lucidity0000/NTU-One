package app.ntucool.companion;

import static app.ntucool.companion.CourseApi.Kind.*;

import app.ntucool.companion.CourseApi.Entry;
import app.ntucool.companion.CourseApi.Result;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** Offline Canvas fixtures. No connections, web renderer, student data or real cookies. */
public final class CourseApiTest {
    private static final String COOL = CampusUrls.COOL;

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private interface Attempt {
        void run() throws Exception;
    }

    private static void reject(Class<? extends Exception> why, Attempt attempt) throws Exception {
        try {
            attempt.run();
        } catch (Exception e) {
            if (why.isInstance(e)) return;
            throw e;
        }
        throw new AssertionError("Expected " + why);
    }

    private static final class Canvas implements CoolApi.Transport {
        String profile = "{id:7}";
        final List<String> requests = new ArrayList<>();

        public CoolApi.Response get(String url) {
            check(url.startsWith(CoolApi.ROOT));
            String route = url.substring(CoolApi.ROOT.length());
            requests.add(route);
            String reply;
            String next = null;
            switch (route.split("\\?", 2)[0]) {
                case "users/self/profile":
                    reply = profile;
                    break;
                case "courses/42":
                    reply =
                            "{id:42,course_code:'CS',teachers:[{name:'Instructor'}],syllabus_body:'<p>Reading"
                                + " &amp; exercises</p><script>danger</script>'}";
                    break;
                case "courses/42/modules":
                    if (route.endsWith("page=1")) {
                        next = "<https://other.invalid/page>; rel=\"next\"";
                        reply =
                                "[{id:8,name:'Introduction',items_count:4},{id:9,published:false,name:'Hidden'}]";
                    } else {
                        check(route.endsWith("page=2"));
                        reply = "[{id:10,name:'Later',state:'locked'}]";
                    }
                    break;
                case "courses/42/modules/8/items":
                    reply =
                            "[{id:11,type:'File',title:'Slides.pdf',content_id:81},"
                                + "{id:12,type:'Page',title:'Preparation',page_url:'first-week'},"
                                + "{id:13,type:'Discussion',content_id:90,title:'Project'},"
                                + "{id:14,type:'ExternalTool',external_url:'https://other.invalid',title:'Player'},{id:15,type:'Page',page_url:'../evil',title:'Bad"
                                + " path'},"
                                + "{id:16,type:'File',content_id:82,title:'Upcoming',content_details:{locked_for_user:true}},"
                                + "{id:17,type:'Assignment',title:'Homework',content_id:99}]";
                    break;
                case "courses/42/pages/first-week":
                    reply =
                            "{body:'<h2>Read</h2><p>Monday</p><iframe"
                                + " src=\"https://other.invalid\"></iframe><a"
                                + " href=\"/courses/42/files/81/download?verifier=secret\">Slides.pdf</a><a"
                                + " href=\"/courses/42/files/81\">Same file</a><a"
                                + " href=\"/courses/43/files/84\">Other"
                                + " course</a><form>invisible</form><img alt=\"Map.png\""
                                + " src=\"/courses/42/files/83/preview\"><video><source"
                                + " src=\"/files/84/download\"></video><a"
                                + " data-api-endpoint=\"/api/v1/courses/42/files/85\""
                                + " title=\"Dataset.zip\"></a><img"
                                + " src=\"https://external.invalid/files/888\"></p>'}";
                    break;
                case "courses/42/files":
                    reply =
                            "[{id:81,display_name:'Slides',\"content-type\":'application/pdf',size:2048},"
                                + "{id:82,filename:'Lecture.mp4'},{id:83,filename:'Hidden.pdf',hidden_for_user:true}]";
                    break;
                case "courses/42/files/81":
                    reply = "{id:81,filename:'Slides.pdf'}";
                    break;
                case "courses/42/files/82":
                    reply = "{id:82,locked_for_user:true}";
                    break;
                case "courses/42/files/83":
                    reply = "{id:84}";
                    break;
                case "courses/42/discussion_topics":
                    reply =
                            "[{id:90,title:'Project',pinned:true,read_state:'unread'},{id:91,title:'Respond"
                                + " first'},{id:92,title:'Other',is_announcement:true}]";
                    break;
                case "courses/42/discussion_topics/90":
                    reply =
                            "{id:90,title:'Project',message:'<p>Post"
                                    + " ideas!</p>',attachments:[{id:81,filename:'Slides.pdf'}]}";
                    break;
                case "courses/42/discussion_topics/90/entries":
                    reply =
                            "[{id:1,message:'<p>Response</p>',user_name:'Alex',reply_count:3,attachment:{id:88,filename:'Examples.zip'}},"
                                + "{id:2,attachments:[{id:89,filename:'Hidden.csv',download_disabled:true}]},"
                                + "{id:3,deleted:true,message:'Removed',attachment:{id:21,filename:'Removed.pdf'}},"
                                + "{id:4,hidden_for_user:true,attachment:{id:22,filename:'Hidden.pdf'}}]";
                    break;
                case "courses/42/discussion_topics/91":
                    reply = "{id:91,require_initial_post:true}";
                    break;
                default:
                    throw new AssertionError(route);
            }
            return new CoolApi.Response("while(1); " + reply, next);
        }
    }

    public static void main(String[] args) throws Exception {
        check(CourseApi.courseId(new JSONObject()).isEmpty());
        check(
                CourseApi.courseId(new JSONObject().put("url", COOL + "courses/42/modules"))
                        .equals("42"));
        check(CourseApi.courseId(new JSONObject("{coolSync:{course:42}}")).equals("42"));
        check(
                CourseApi.courseId(
                                new JSONObject()
                                        .put(
                                                "url",
                                                "https://cool.ntu.edu.tw.other.invalid/courses/42"))
                        .isEmpty());
        Canvas canvas = new Canvas();
        CourseApi api = new CourseApi("42", "7", false, canvas);
        Result info = api.read(api.home(INFO), 1);
        check(info.text.equals("Reading & exercises") && info.details.size() == 2);
        check(canvas.requests.get(0).equals("users/self/profile"));
        Result result = api.read(api.home(MODULES), 1);
        check(result.more && result.items.size() == 1 && result.items.get(0).count == 4);
        check(api.read(api.home(MODULES), 2).items.get(0).locked);
        List<Entry> items = api.read(result.items.get(0), 1).items;
        check(items.get(0).pdf() && items.get(0).id.equals("81"));
        check(items.get(2).kind == TOPIC && items.get(2).id.equals("90"));
        check(items.get(3).web.equals(COOL + "courses/42/modules/items/14"));
        check(items.get(4).kind == WEB && items.get(5).locked);
        check(
                items.get(6).kind == ASSIGNMENT
                        && items.get(6).id.equals("99")
                        && items.get(6).web.equals(COOL + "courses/42/assignments/99"));
        Result page = api.read(items.get(1), 1);
        check(page.embedded && page.text.contains("Monday") && !page.text.contains("invisible"));
        check(page.items.size() == 4 && page.items.get(0).web.equals(COOL + "courses/42/files/81"));
        check(
                page.items.get(1).name.equals("Map.png")
                        && page.items.get(2).id.equals("84")
                        && page.items.get(3).name.equals("Dataset.zip"));
        List<Entry> files = api.read(api.home(FILES), 1).items;
        check(
                files.get(0).pdf()
                        && files.get(1).video()
                        && files.get(2).locked
                        && !files.get(2).pdf());
        check(api.metadata("81").getString("filename").equals("Slides.pdf"));
        reject(CoolApi.Denied.class, () -> api.metadata("82"));
        reject(CoolApi.Denied.class, () -> api.metadata("83"));
        reject(CoolApi.Denied.class, () -> api.metadata("1/../3"));
        List<Entry> topics = api.read(api.home(DISCUSS), 1).items;
        check(topics.size() == 2 && topics.get(0).pinned && topics.get(0).unread);
        Result topic = api.read(topics.get(0), 1);
        check(topic.items.size() == 5 && topic.items.get(0).pdf());
        check(
                topic.items.get(2).kind == FILE
                        && topic.items.get(2).name.equals("Examples.zip")
                        && topic.items.get(4).locked);
        Entry reply = topic.items.get(1);
        check(reply.kind == REPLY && reply.text.equals("Response") && reply.count == 3);
        check(!api.read(topics.get(1), 1).note.isEmpty());
        reject(CoolApi.TooLarge.class, () -> api.read(api.home(MODULES), 101));
        canvas.profile = "{id:8}";
        int before = canvas.requests.size();
        reject(CoolApi.AccountChanged.class, () -> api.read(api.home(INFO), 1));
        check(canvas.requests.size() == before + 1);
        canvas.profile = "<html>Sign in</html>";
        reject(CoolApi.SignIn.class, () -> api.metadata("81"));
        transfer();
        System.out.println(
                "Native course information, content, discussions and transfer safeguards passed.");
    }

    private static void transfer() throws Exception {
        for (String path :
                new String[] {"../home", "%2f", "?page", "a\\b", "..", "wiki/path", "#x"})
            check(CourseApi.slug(path).isEmpty());
        check(CourseApi.slug("測驗 1").endsWith("%201"));
        check(CourseApi.fileId("42", "/api/v1/courses/42/files/81").equals("81"));
        String good = COOL + "courses/42/files/81/download?download_frd=1";
        check(CourseTransfer.download("42", "81", good).equals(good));
        check(
                CourseTransfer.download("42", "81", "/files/81/download")
                        .equals(COOL + "files/81/download"));
        for (String bad :
                new String[] {
                    "//other.invalid/files/81/download",
                    "https://cool.ntu.edu.tw@other.invalid/files/81/download",
                    "https://other.invalid/files/81/download",
                    "http://cool.ntu.edu.tw/files/81/download",
                    "/courses/42/files/82/download",
                    "/courses/43/files/81/download",
                    "/files/81/download#x",
                    "/files/81/preview",
                    "/files/81%2f/download",
                    "/files/81/download/../download",
                    "/login"
                }) {
            check(CourseTransfer.download("42", "81", bad).isEmpty());
        }
        check(CourseTransfer.validHeader("....ftypisom".getBytes(StandardCharsets.US_ASCII), true));
        check(
                CourseTransfer.validHeader(
                        "%PDF-1.7 data".getBytes(StandardCharsets.US_ASCII), false));
        check(
                !CourseTransfer.validHeader(
                        "<html>please sign in</html>".getBytes(StandardCharsets.US_ASCII), false));
        AtomicReference<String> fake = new AtomicReference<>("synthetic");
        CourseTransfer request = new CourseTransfer(url -> fake.get());
        reject(CoolApi.Denied.class, () -> request.get("https://other.invalid/"));
        reject(
                CoolApi.TooLarge.class,
                () ->
                        request.copy(
                                "42",
                                "81",
                                new JSONObject("{id:81,filename:'large.pdf',size:50000000}"),
                                new ByteArrayOutputStream(),
                                (n, m) -> {}));
        reject(
                CourseTransfer.Unsupported.class,
                () ->
                        request.copy(
                                "42",
                                "81",
                                new JSONObject("{id:81,filename:'html.html'}"),
                                new ByteArrayOutputStream(),
                                (n, m) -> {}));
        fake.set("replacement");
        reject(CoolApi.SignIn.class, request::check);
        request.cancel();
        reject(IOException.class, request::check);
        reject(CoolApi.SignIn.class, () -> new CourseTransfer(url -> ""));
    }
}
