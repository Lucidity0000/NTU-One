package app.ntucool.companion;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

/** Official myNTU destinations. User preferences select IDs, never arbitrary launch URLs. */
final class MyNtuSites {
    private MyNtuSites() {}

    static final String LOGIN_ORIGIN = "https://web2.cc.ntu.edu.tw";

    // The public redirect with a service identifier (p6.php) is never a password step.
    static boolean credentialPage(String url) {
        return (LOGIN_ORIGIN + "/p/s/login2/p1.php").equals(url);
    }

    // Presentation only. The separate destination and credential allowlists remain authoritative.
    static boolean signingIn(String url) {
        String host = PortalRoute.authority(url);
        if (host.isEmpty()) return false;
        String path = URI.create(url).getRawPath().toLowerCase(Locale.ROOT);
        return "login".equals(route(host, path))
                || "adfs.ntu.edu.tw".equals(host)
                || "course.ntu.edu.tw".equals(host)
                        && ("/login".equals(path) || path.startsWith("/login/"))
                || ("nol.ntu.edu.tw".equals(host) || "nol2.aca.ntu.edu.tw".equals(host))
                        && "/nol/auth.php".equals(path)
                || "my.ntu.edu.tw".equals(host) && "/stuleavemanagement/login.aspx".equals(path)
                || "if190.aca.ntu.edu.tw".equals(host)
                        && "/stuinfo/studentinfo/ntulogin".equals(path);
    }

    static final class Site {
        final String id, icon, en, zh, url;

        String category(boolean chinese) {
            PortalDirectory.Entry e = PortalDirectory.find(id);
            if (e != null) return e.category(chinese);
            if ("ntu365".equals(id)) return chinese ? "意見交流" : "Feedback";
            return chinese ? "常用服務" : "Essentials";
        }

        boolean academic() {
            return "grades".equals(id) || "portfolio".equals(id);
        }

        private final String english;

        private Site(String id, String icon, String en, String zh, String url) {
            this(id, icon, en, zh, url, url);
        }

        private Site(String id, String icon, String en, String zh, String url, String english) {
            this.id = id;
            this.icon = icon;
            this.en = en;
            this.zh = zh;
            this.url = url;
            this.english = english;
        }

        String label(boolean chinese) {
            return chinese ? zh : en;
        }

        String url(boolean chinese) {
            return chinese ? url : english;
        }
    }

    static final Site[] CORE = {
        new Site(
                "portal",
                "University",
                "myNTU",
                "myNTU",
                CampusUrls.MYNTU + "?lang=tw",
                CampusUrls.MYNTU + "?lang=eng"),
        new Site("map", "MapPin", "Campus map", "校園地圖", "https://map.ntu.edu.tw/"),
        new Site("courses", "BookOpen", "Course catalog", "臺大新課程網", CourseCatalog.MODERN),
        new Site(
                "classic",
                "BookOpen",
                "Classic catalog",
                "原臺大課程網",
                CourseCatalog.legacy(true),
                CourseCatalog.legacy(false)),
        new Site(
                "grades",
                "GraduationCap",
                "Grades & rank",
                "成績與名次",
                "https://if190.aca.ntu.edu.tw/graderanking/index"),
        new Site(
                "leave",
                "ClipboardList",
                "Student leave",
                "學生請假",
                "https://my.ntu.edu.tw/stuLeaveManagement/login.aspx"),
        new Site(
                "records",
                "User",
                "Student records",
                "學籍資料",
                "https://if190.aca.ntu.edu.tw/StuInfo/StudentInfo/NTULogin"),
        new Site(
                "portfolio",
                "BookMarked",
                "ePortfolio",
                "學習歷程",
                "https://portal.aca.ntu.edu.tw/eportfolio/"),
        new Site(
                "events",
                "CalendarPlus",
                "Campus events",
                "活動報名",
                "https://my.ntu.edu.tw/actregister/actionList.aspx"),
        new Site(
                "calendar",
                "CalendarDays",
                "Academic calendar",
                "校行事曆",
                "https://www.aca.ntu.edu.tw/w/aca/calendar",
                "https://www.aca.ntu.edu.tw/w/acaEN/Calendar"),
        new Site(
                "news",
                "Megaphone",
                "Campus news",
                "校園公告",
                "https://ann.cc.ntu.edu.tw/",
                "https://ann.cc.ntu.edu.tw/eng/index.asp")
    };

    static final Site[] ALL = directory();

    private static Site[] directory() {
        Site[] sites = java.util.Arrays.copyOf(CORE, CORE.length + PortalDirectory.ALL.length + 1);
        int n = CORE.length;
        for (PortalDirectory.Entry e : PortalDirectory.ALL) {
            sites[n++] = new Site(e.id, e.icon, e.en, e.zh, e.url(true), e.url(false));
        }
        sites[n] =
                new Site(
                        "ntu365",
                        "Mail",
                        "Administrative suggestions",
                        "行政興革意見信箱",
                        "mailto:secretariat@ntu.edu.tw");
        return sites;
    }

    static Site find(String id) {
        for (Site site : ALL) if (site.id.equals(id)) return site;
        return null;
    }

    static String signIn(boolean chinese) {
        return CampusUrls.MYNTU + "login.aspx" + (chinese ? "" : "?lang=eng");
    }

    /** Only exact, user-selected entry points can start an opted-in attempt. */
    static String automaticEntry(String url, boolean chinese) {
        String catalog = CourseCatalog.automaticEntry(url, chinese);
        if (!catalog.isEmpty()) return catalog;
        Site portal = find("portal");
        if (CampusUrls.MYNTU.equals(url)
                || portal.url(true).equals(url)
                || portal.url(false).equals(url)) return signIn(chinese);
        if (signIn(true).equals(url)
                || signIn(false).equals(url)
                || find("grades").url.equals(url)
                || find("records").url.equals(url)
                || find("leave").url.equals(url)) return url;
        String portfolio = find("portfolio").url;
        if (portfolio.equals(url) || (portfolio + "login").equals(url)) return portfolio + "login";
        return "";
    }

    // The NTU ID form posts to web2, independently of COOL's ADFS login. Only these
    // directories may open in the portal. Parameters (including SSO tickets) are never titles.
    private static final Pattern PATH = Pattern.compile("[a-z0-9_./-]*");

    static String route(String host, String rawPath) {
        String catalog = CourseCatalog.route(host, rawPath);
        if (!catalog.isEmpty()) return catalog;
        String path = rawPath.toLowerCase(Locale.ROOT);
        if (!PATH.matcher(path).matches()
                || path.contains("//")
                || path.contains("/.")
                || path.contains("./")) return "";
        switch (host) {
            case "map.ntu.edu.tw":
                if (path.isEmpty() || path.equals("/")) return "map";
                break;
            case "my.ntu.edu.tw":
                if (path.isEmpty()
                        || path.equals("/")
                        || path.equals("/default.aspx")
                        || path.equals("/logout.aspx")) return "portal";
                if (path.equals("/login.aspx")
                        || path.equals("/v2/login.aspx")
                        || path.equals("/portal/portal.aspx")) return "login";
                if (directory(path, "/v2")) return "portal";
                if (directory(path, "/stuleavemanagement")) return "leave";
                if (directory(path, "/actregister")) return "events";
                break;
            case "web2.cc.ntu.edu.tw":
                if (directory(path, "/p/s/login2")) return "login";
                break;
            case "if190.aca.ntu.edu.tw":
                if (directory(path, "/graderanking")) return "grades";
                if (directory(path, "/stuinfo")) return "records";
                break;
            case "portal.aca.ntu.edu.tw":
                if (directory(path, "/eportfolio")) return "portfolio";
                if (directory(path, "/sso-gateway")) return "login";
                break;
            case "www.aca.ntu.edu.tw":
                if (path.equals("/w/aca/calendar") || path.equals("/w/acaen/calendar"))
                    return "calendar";
                break;
            case "ann.cc.ntu.edu.tw":
                if (path.isEmpty()
                        || path.equals("/")
                        || path.equals("/index.asp")
                        || directory(path, "/asp")
                        || directory(path, "/eng")
                        || directory(path, "/activities")) return "news";
                break;
            default:
                break;
        }
        return "";
    }

    private static boolean directory(String path, String root) {
        return path.equals(root) || path.startsWith(root + "/");
    }

    static String title(String url, boolean chinese) {
        if (!CampusUrls.myNtu(url)) return "myNTU";
        URI uri = URI.create(url);
        String id = route(uri.getHost().toLowerCase(Locale.ROOT), uri.getRawPath());
        if ("login".equals(id)) return chinese ? "myNTU · 登入" : "myNTU · Sign in";
        Site site = find(id);
        return site == null || "portal".equals(id) ? "myNTU" : "myNTU · " + site.label(chinese);
    }
}
