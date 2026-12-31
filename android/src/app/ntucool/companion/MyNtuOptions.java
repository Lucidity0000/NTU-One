package app.ntucool.companion;

import static app.ntucool.companion.MyNtuSites.Site;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Stable IDs only. Removing a service clears its star and any matching Home shortcut. */
final class MyNtuOptions {
    static final String PORTAL = "portal", LIST = "list", DEFAULTS = "courses,grades,portfolio";
    final List<Site> favorites = new ArrayList<>(), services = new ArrayList<>();
    Site start;
    final String language;
    final boolean visible;

    MyNtuOptions(String selected, String home, String lang, boolean visible) {
        this(selected, home, lang, visible, null);
    }

    MyNtuOptions(String selected, String home, String lang, boolean visible, String membership) {
        if (membership == null) Collections.addAll(services, MyNtuSites.CORE);
        else
            for (String id : membership.split(",")) {
                Site site = MyNtuSites.find(id);
                if (site != null && !services.contains(site)) services.add(site);
            }
        for (String id : (selected == null ? DEFAULTS : selected).split(",")) {
            Site site = MyNtuSites.find(id);
            if (site != null
                    && !PORTAL.equals(id)
                    && services.contains(site)
                    && !favorites.contains(site)) favorites.add(site);
        }
        start = MyNtuSites.find(home);
        if (!services.contains(start)) start = null;
        language = "en".equals(lang) || "zh".equals(lang) ? lang : "";
        this.visible = visible;
    }

    boolean chinese(boolean appZh) {
        return language.isEmpty() ? appZh : "zh".equals(language);
    }

    String ids() {
        return ids(favorites);
    }

    String membership() {
        return ids(services);
    }

    private static String ids(List<Site> input) {
        List<String> result = new ArrayList<>();
        for (Site item : input) result.add(item.id);
        return String.join(",", result);
    }

    List<Site> others() {
        List<Site> result = new ArrayList<>();
        for (Site site : services)
            if (!PORTAL.equals(site.id) && !favorites.contains(site)) result.add(site);
        return result;
    }

    void include(Site site, boolean on) {
        if (site == null || services.contains(site) == on) return;
        if (on) services.add(site);
        else {
            services.remove(site);
            favorites.remove(site);
            if (start == site) start = null;
        }
    }

    static List<Site> matches(String query, String category, boolean chinese) {
        List<Site> result = new ArrayList<>();
        String q = query.toLowerCase(Locale.ROOT).trim();
        for (Site s : MyNtuSites.ALL) {
            if (!category.isEmpty() && !category.equals(s.category(chinese))) continue;
            if (q.isEmpty()
                    || (s.en
                                    + " "
                                    + s.zh
                                    + " "
                                    + s.category(true)
                                    + " "
                                    + s.category(false)
                                    + " "
                                    + (s.url.startsWith("mailto:")
                                            ? s.url.substring(7)
                                            : PortalRoute.authority(s.url))
                                    + " "
                                    + s.id)
                            .toLowerCase(Locale.ROOT)
                            .contains(q)) result.add(s);
        }
        return result;
    }

    void toggle(Site site) {
        if (site != null
                && !PORTAL.equals(site.id)
                && services.contains(site)
                && !favorites.remove(site)) favorites.add(site);
    }

    void move(Site site, int by) {
        int index = favorites.indexOf(site);
        if (index >= 0 && index + by >= 0 && index + by < favorites.size())
            Collections.swap(favorites, index, index + by);
    }
}
