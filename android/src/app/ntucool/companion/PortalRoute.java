package app.ntucool.companion;

import java.net.URI;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * A directory entry grants navigation to that service for this visit only. It does not extend COOL,
 * mail, arbitrary planner URLs, or password destinations.
 */
final class PortalRoute {
    private static final Set<String> ORIGINS = new HashSet<>();

    static {
        for (PortalDirectory.Entry e : PortalDirectory.ALL) {
            ORIGINS.add(authority(e.url(true)));
            ORIGINS.add(authority(e.url(false)));
        }
    }

    final PortalDirectory.Entry entry;
    final String origin;
    final boolean university;

    private PortalRoute(PortalDirectory.Entry e, String url) {
        entry = e;
        origin = authority(url);
        university = origin.endsWith(".ntu.edu.tw") || origin.equals("ntu.edu.tw");
    }

    static PortalRoute launch(String id, String url, boolean zh) {
        PortalDirectory.Entry e = PortalDirectory.find(id);
        if (e == null || !e.url(zh).equals(url) || authority(url).isEmpty()) return null;
        return new PortalRoute(e, url);
    }

    String start(boolean zh, boolean automatic) {
        return automatic && "ntu319".equals(entry.id)
                ? "https://nol2.aca.ntu.edu.tw/nol/auth.php"
                : entry.url(zh);
    }

    static String authority(String url) {
        if (url == null || url.length() > 131072 || url.indexOf('\\') >= 0) return "";
        try {
            URI uri = URI.create(url);
            String name = uri.getHost(), raw = uri.getRawAuthority();
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || raw == null
                    || uri.getRawUserInfo() != null) return "";
            if (name == null
                    && ("osa_activity.ntu.edu.tw".equals(raw) || "osa_dorm.ntu.edu.tw".equals(raw)))
                name = raw;
            if (name == null || !raw.equalsIgnoreCase(name) && !raw.equalsIgnoreCase(name + ":443"))
                return "";
            return name.toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException ex) {
            return "";
        }
    }

    boolean accepts(String url) {
        String name = authority(url);
        if (name.isEmpty()) return false;
        if (name.equals(origin)) return true;
        if (!university) return false;
        String route = MyNtuSites.route(name, URI.create(url).getRawPath());
        return route.equals("login") || route.equals("portal");
    }

    static boolean storageOrigin(String url) {
        String authority = authority(url);
        return !authority.isEmpty() && ORIGINS.contains(authority);
    }
}
