package app.ntucool.companion;

import java.net.URI;

/** Synthetic URLs only. These checks make no requests and never open a browser. */
public final class CourseCatalogTest {
    private static void require(boolean valid) {
        if (!valid) throw new AssertionError("Course catalog boundary");
    }

    private static void checkEntry(String url, String id, String expected, boolean chinese) {
        URI uri = URI.create(url);
        require("https".equals(uri.getScheme()));
        require(id.equals(CourseCatalog.route(uri.getHost(), uri.getRawPath())));
        require(expected.equals(CourseCatalog.automaticEntry(url, chinese)));
        require(expected.equals(CourseCatalog.automaticEntry(expected, chinese)));
        for (String other :
                new String[] {
                    url + "?next=changed",
                    url + "#fragment",
                    url + "/other",
                    url.replace("https:", "http:"),
                    url.replace(".edu.tw", ".edu.tw.invalid"),
                    url.replace(".edu.tw", ".edu.tw:8443"),
                    url.replace(".edu.tw", ".edu.tw@other.invalid")
                }) require(CourseCatalog.automaticEntry(other, chinese).isEmpty());
    }

    public static void main(String[] args) {
        String modern = "https://course.ntu.edu.tw/";
        String legacy = "https://nol.ntu.edu.tw/nol/guest/";
        String auth = "https://nol.ntu.edu.tw/nol/auth.php";
        require(modern.equals(CourseCatalog.MODERN));
        require(auth.equals(CourseCatalog.LEGACY_LOGIN));
        require((legacy + "index.php").equals(CourseCatalog.legacy(true)));
        require((legacy + "index_foreng.php").equals(CourseCatalog.legacy(false)));
        for (boolean zh : new boolean[] {true, false}) {
            checkEntry(modern, "courses", modern + "login", zh);
            checkEntry(modern + "login", "courses", modern + "login", zh);
            checkEntry(CourseCatalog.legacy(zh), "classic", auth, zh);
            checkEntry(auth, "classic", auth, zh);
            for (String url :
                    new String[] {
                        null,
                        "",
                        modern + "courses/12345",
                        legacy + "frameleft.php",
                        "https://nol.ntu.edu.tw/nol/coursesearch/index.php?lang=EN",
                        "https://nol2.aca.ntu.edu.tw/syllabus/login.php",
                        "https://web2.cc.ntu.edu.tw/p/s/login2/p1.php",
                        "https://adfs.ntu.edu.tw/adfs/ls/",
                        "https://my.ntu.edu.tw/v2/"
                    }) require(CourseCatalog.automaticEntry(url, zh).isEmpty());
        }
        require("courses".equals(CourseCatalog.route("course.ntu.edu.tw", "")));
        require("courses".equals(CourseCatalog.route("course.ntu.edu.tw", "/courses/12345")));
        require(
                "classic"
                        .equals(
                                CourseCatalog.route(
                                        "nol.ntu.edu.tw", "/nol/coursesearch/index.php")));
        for (String name :
                new String[] {
                    null,
                    "other.ntu.edu.tw",
                    "course.ntu.edu.tw.invalid",
                    "course.ntu.edu.tw:8443",
                    "nol2.aca.ntu.edu.tw",
                    "nol.ntu.edu.tw.invalid",
                    "nol.ntu.edu.tw@other.invalid"
                }) require(CourseCatalog.route(name, "/nol/auth.php").isEmpty());
        for (String path :
                new String[] {
                    null,
                    "nol/index.php",
                    "/nol//admin",
                    "/nol/../admin",
                    "/nol/./admin",
                    "/nol/%2e%2e/admin",
                    "/nol/%2Fadmin",
                    "/nol/%5cadmin",
                    "/nol/\\admin",
                    "/nol/a;b",
                    "/nol/auth.php?next=demo",
                    "/nol/.hidden",
                    "/nol/#admin"
                }) {
            require(CourseCatalog.route("course.ntu.edu.tw", path).isEmpty());
            require(CourseCatalog.route("nol.ntu.edu.tw", path).isEmpty());
        }
        for (String path : new String[] {"", "/", "/nol-extra", "/another/nol/auth.php"})
            require(CourseCatalog.route("nol.ntu.edu.tw", path).isEmpty());
        System.out.println(
                "PASS  NTU Course Neo and classic catalog entry points, routes and SSO boundaries");
    }
}
