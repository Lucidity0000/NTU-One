package app.ntucool.companion;

import java.util.regex.Pattern;

/** Public catalog entry points from myNTU. The catalogs never receive a saved login. */
final class CourseCatalog {
    private CourseCatalog() {}

    static final String MODERN = "https://course.ntu.edu.tw/";
    static final String MODERN_LOGIN = MODERN + "login";
    static final String LEGACY_LOGIN = "https://nol.ntu.edu.tw/nol/auth.php";
    private static final String LEGACY = "https://nol.ntu.edu.tw/nol/guest/";
    private static final Pattern PATH = Pattern.compile("/[a-zA-Z0-9_./~-]*");

    static String legacy(boolean chinese) {
        return LEGACY + (chinese ? "index.php" : "index_foreng.php");
    }

    /** CampusUrls validates the exact HTTPS authority before this raw path check. */
    static String route(String host, String rawPath) {
        boolean neo = "course.ntu.edu.tw".equals(host);
        if ((!neo && !"nol.ntu.edu.tw".equals(host)) || rawPath == null) return "";
        if (rawPath.isEmpty()) return neo ? "courses" : "";
        if (!PATH.matcher(rawPath).matches()
                || rawPath.contains("//")
                || rawPath.contains("/.")
                || rawPath.contains("./")) return "";
        if (neo) return "courses";
        return rawPath.equals("/nol") || rawPath.startsWith("/nol/") ? "classic" : "";
    }

    // Only a directory launch can arm the existing NTU ID adapter. Never attempt
    // autofill on a catalog page or when following links to arbitrary courses.
    static String automaticEntry(String url, boolean chinese) {
        if (MODERN.equals(url) || MODERN_LOGIN.equals(url)) return MODERN_LOGIN;
        if (LEGACY_LOGIN.equals(url) || legacy(true).equals(url) || legacy(false).equals(url))
            return LEGACY_LOGIN;
        return "";
    }
}
