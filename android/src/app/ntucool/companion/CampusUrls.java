package app.ntucool.companion;

import java.net.URI;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** All first-party destinations used by the app. No suffix matches or intent URLs. */
final class CampusUrls {
    static final String COOL = "https://cool.ntu.edu.tw/";
    static final String SSO = COOL + "login/saml";
    static final String MYNTU = "https://my.ntu.edu.tw/v2/";
    static final String STUDENT = "https://webmail2.ntu.edu.tw/";
    static final String OTHER = "https://webmail.ntu.edu.tw/";
    static final String EXCHANGE = "https://mail.ntu.edu.tw/";
    static final String MAIL_HELP = "https://ntumail.cc.ntu.edu.tw/ntumailfaq/";
    static final String COOL_HELP = "https://www.dlc.ntu.edu.tw/";
    static final String[] MAIL = {STUDENT, OTHER, EXCHANGE};
    private static final Set<String> SITES =
            new HashSet<>(
                    Arrays.asList(
                            "cool.ntu.edu.tw",
                            "adfs.ntu.edu.tw",
                            "webmail2.ntu.edu.tw",
                            "webmail.ntu.edu.tw",
                            "wmail1.cc.ntu.edu.tw",
                            "mail.ntu.edu.tw",
                            "ntumail.cc.ntu.edu.tw",
                            "www.dlc.ntu.edu.tw"));
    private static final Pattern ITEM =
            Pattern.compile(
                    "^/courses/([0-9]{1,16})(?:/(assignments|quizzes|discussion_topics)/([0-9]{1,16}))?(?:/.*)?$");
    private static final Pattern FEED =
            Pattern.compile("^/feeds/calendars/[a-zA-Z0-9_-]{4,512}\\.ics$");

    private CampusUrls() {}

    static int account(int index) {
        return index >= 0 && index < MAIL.length ? index : 0;
    }

    static String host(String url) {
        return host(url, false);
    }

    private static String host(String url, boolean storage) {
        if (url == null || url.length() > 131072 || url.indexOf('\\') >= 0) return "";
        try {
            URI uri = URI.create(url);
            String raw = uri.getRawAuthority(), name = uri.getHost();
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || name == null
                    || raw == null
                    || !raw.equalsIgnoreCase(name) && !raw.equalsIgnoreCase(name + ":443"))
                return "";
            name = name.toLowerCase(Locale.ROOT);
            if (SITES.contains(name)) return name;
            if (storage) {
                if (name.equals("web2.cc.ntu.edu.tw")) return name;
                for (MyNtuSites.Site site : MyNtuSites.CORE)
                    if (URI.create(site.url).getHost().equals(name)) return name;
                return "";
            }
            return MyNtuSites.route(name, uri.getRawPath()).isEmpty() ? "" : name;
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    static boolean allowed(String url) {
        return !host(url).isEmpty();
    }

    // WebStorage supplies origins, without the service path used for navigation checks.
    static boolean storageOrigin(String origin) {
        return !host(origin, true).isEmpty() || PortalRoute.storageOrigin(origin);
    }

    static boolean myNtu(String url) {
        String name = host(url);
        return !name.isEmpty() && !SITES.contains(name);
    }

    static boolean destination(String url, boolean loginOnly, boolean portal) {
        if (loginOnly) return !portal && signIn(url);
        String name = host(url);
        return !name.isEmpty() && portal != SITES.contains(name);
    }

    static boolean signIn(String url) {
        String name = host(url);
        return name.equals("cool.ntu.edu.tw") || name.equals("adfs.ntu.edu.tw");
    }

    // Accept only NTU's SAML password step. NTU validates the SAML signature.
    static boolean credentialPage(String url) {
        if (!"adfs.ntu.edu.tw".equals(host(url))) return false;
        URI u = URI.create(url);
        if (!"/adfs/ls/".equals(u.getRawPath())
                || u.getRawFragment() != null
                || u.getRawQuery() == null) return false;
        Set<String> expected = new HashSet<>(Arrays.asList("SAMLRequest", "SigAlg", "Signature"));
        for (String param : u.getRawQuery().split("&")) {
            int i = param.indexOf('=');
            if (i <= 0 || i == param.length() - 1 || !expected.remove(param.substring(0, i)))
                return false;
        }
        return expected.isEmpty();
    }

    // These paths initiate an authenticated profile request. The URL alone never counts as login.
    static boolean dashboard(String url) {
        if (!"cool.ntu.edu.tw".equals(host(url))) return false;
        String path = URI.create(url).getRawPath();
        return path.isEmpty()
                || path.equals("/")
                || path.equals("/dashboard")
                || path.equals("/courses")
                || path.equals("/courses/");
    }

    static boolean mail(String url) {
        String name = host(url);
        return name.equals("webmail2.ntu.edu.tw")
                || name.equals("webmail.ntu.edu.tw")
                || name.equals("wmail1.cc.ntu.edu.tw")
                || name.equals("mail.ntu.edu.tw")
                || name.equals("ntumail.cc.ntu.edu.tw");
    }

    /** Only the two legacy links in NTU's mail directory may be upgraded from HTTP. */
    static String upgrade(String url) {
        if ("http://webmail2.ntu.edu.tw/".equals(url) || "http://webmail2.ntu.edu.tw".equals(url))
            return STUDENT;
        if ("http://webmail.ntu.edu.tw/".equals(url) || "http://webmail.ntu.edu.tw".equals(url))
            return OTHER;
        return "";
    }

    static String plannerLink(String url) {
        if ("mailto:ntucool@ntu.edu.tw".equals(url)) return STUDENT;
        return allowed(url) ? url : "";
    }

    static boolean uploadAllowed(String url) {
        String domain = host(url);
        if (domain.isEmpty()) return false;
        String path = URI.create(url).normalize().getRawPath();
        if (domain.equals("cool.ntu.edu.tw"))
            return !path.startsWith("/login") && !path.startsWith("/auth");
        if (domain.equals("wmail1.cc.ntu.edu.tw"))
            return path.startsWith("/rc/") || path.startsWith("/imp/");
        return domain.equals("mail.ntu.edu.tw")
                && path.startsWith("/owa/")
                && !path.startsWith("/owa/auth/");
    }

    static boolean canDownload(String page, String file) {
        return uploadAllowed(page) && uploadAllowed(file) && host(page).equals(host(file));
    }

    /**
     * Only the course or assignment identity can cross into a backup. Strip query strings and
     * fragments.
     */
    static String item(String url) {
        if (!"cool.ntu.edu.tw".equals(host(url))) return "";
        Matcher match = ITEM.matcher(URI.create(url).normalize().getRawPath());
        if (!match.matches()) return "";
        String path = COOL + "courses/" + match.group(1);
        return match.group(2) == null ? path : path + "/" + match.group(2) + "/" + match.group(3);
    }

    static boolean task(String canonical) {
        return !canonical.isEmpty() && !canonical.equals(Board.courseUrl(canonical));
    }

    static String calendarLink(String raw) {
        if (raw == null) return "";
        String url = raw.replaceFirst("^webcal://", "https://");
        return feed(url) ? url : "";
    }

    static boolean feed(String url) {
        if (!"cool.ntu.edu.tw".equals(host(url))) return false;
        URI uri = URI.create(url);
        return uri.getRawQuery() == null
                && uri.getRawFragment() == null
                && FEED.matcher(uri.getRawPath()).matches();
    }
}
