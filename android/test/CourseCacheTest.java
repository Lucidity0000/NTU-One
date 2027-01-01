package app.ntucool.companion;

import static app.ntucool.companion.CourseApi.*;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Test private-cache recovery across restarts, sign-out, corruption and file revocation. */
public final class CourseCacheTest {
    static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    public static void main(String[] args) throws Exception {
        File root = Files.createTempDirectory("course-cache-test").toFile();
        File directory = CourseCache.directory(root);
        try {
            CourseCache cache = new CourseCache(root, "9", "42", false);
            CourseCache other = new CourseCache(root, "8", "42", false);
            CourseCache sibling = new CourseCache(root, "9", "41", false);
            CourseCache zh = new CourseCache(root, "9", "42", true);
            Entry page = new Entry(Kind.PAGE, "intro", "Intro", "");
            Entry document =
                    new Entry(
                            Kind.FILE,
                            "31",
                            "Notes.pdf",
                            "https://cool.ntu.edu.tw/courses/42/files/31?verifier=private");
            document.mime = "application/pdf";
            document.size = 7;
            Result result = new Result();
            result.text = "Week one";
            result.field("Room", "101");
            result.items.add(document);
            result.more = true;
            cache.save(page, 1, result);
            check(
                    zh.read(page, 1) == null
                            && other.read(page, 1) == null
                            && sibling.read(page, 1) == null);
            check(cache.read(page, 2) == null);
            CourseCache reopened = new CourseCache(root, "9", "42", false);
            Result copy = reopened.read(page, 1);
            check(copy.more && "Week one".equals(copy.text) && copy.items.get(0).pdf());
            check(copy.items.get(0).web.isEmpty() && "101".equals(copy.details.get(0)[1]));
            for (File f : directory.listFiles())
                check(
                        !new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)
                                .contains("verifier"));
            File part = cache.temporary(document, 7);
            check(part != null && cache.file(document) == null);
            Files.write(part.toPath(), "example".getBytes(StandardCharsets.UTF_8));
            cache.store(document, part, document.name, document.mime, 7);
            check(!part.exists());
            CourseCache.Saved saved = reopened.fallback(document, new IOException());
            check(saved != null && saved.file.length() == 7 && document.name.equals(saved.name));
            check(other.file(document) == null && sibling.file(document) == null);
            check(cache.temporary(document, CourseCache.MAX_FILE + 1) == null);
            document.size = 10;
            check(cache.file(document) == null);
            document.size = 7;
            document.locked = true;
            check(cache.file(document) == null);
            document.locked = false;
            document.assignment = "7";
            check(cache.file(document) == null && cache.temporary(document, 7) == null);
            cache.save(page, 2, result);
            check(cache.read(page, 2) == null);
            document.assignment = "";
            check(saved.file.setLastModified(System.currentTimeMillis() - CourseCache.DAYS - 5000));
            check(cache.file(document) == null);
            check(cache.fallback(document, new CoolApi.Denied()) == null);
            check(cache.read(page, 1) == null);
            cache.save(page, 1, result);
            for (File f : directory.listFiles())
                if (f.getName().endsWith(".json")) Files.write(f.toPath(), new byte[] {1, 2});
            check(cache.read(page, 1) == null);
            check(CourseCache.clear(root));
            cache.save(page, 1, result);
            check(cache.read(page, 1) == null && directory.listFiles().length == 0);
            System.out.println(
                    "PASS  course cache restart, ownership, language, redaction, expiry, revocation"
                        + " and stale writers");
        } finally {
            CourseCache.clear(root);
            directory.delete();
            root.delete();
        }
    }
}
