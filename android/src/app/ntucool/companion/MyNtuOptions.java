package app.ntucool.companion;

import static app.ntucool.companion.MyNtuSites.Site;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Stable IDs only. Removing a service clears its star and any matching Home shortcut. */
final class MyNtuOptions {
    static final String PORTAL = "portal", LIST = "list", DEFAULTS = "courses,grades,portfolio";
    static final String SERVICES =
            "portal,courses,grades,portfolio,map,ntu428,ntu429,ntu445,ntu108,calendar,classic,leave,events,news";
    final List<Site> favorites = new ArrayList<>(), services = new ArrayList<>();
    Site start;
    final String language;
    final boolean visible;

    MyNtuOptions(String selected, String home, String lang, boolean visible) {
        this(selected, home, lang, visible, null);
    }

    MyNtuOptions(String selected, String home, String lang, boolean visible, String membership) {
        boolean defaults = membership == null;
        for (String id : (defaults ? SERVICES : membership).split(",")) {
            Site site = MyNtuSites.find(id);
            if (site != null && !services.contains(site)) services.add(site);
        }
        if (defaults
                && ("records".equals(home)
                        || selected != null
                                && java.util.Arrays.asList(selected.split(","))
                                        .contains("records")))
            include(MyNtuSites.find("records"), true);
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

    // Both pickers share an immutable directory. Normalize its labels and hosts only on
    // the first nonempty search, not on every keystroke. Queries are never cached.
    private static final class SearchIndex {
        static final String[] labels = new String[MyNtuSites.ALL.length];

        static {
            for (int i = 0; i < labels.length; i++) {
                Site s = MyNtuSites.ALL[i];
                String host =
                        s.url.startsWith("mailto:")
                                ? s.url.substring(7)
                                : PortalRoute.authority(s.url);
                labels[i] =
                        fold(
                                String.join(
                                        " ",
                                        s.en,
                                        s.zh,
                                        s.category(true),
                                        s.category(false),
                                        host,
                                        s.id));
            }
        }
    }

    static List<Site> matches(String query, String category, boolean chinese) {
        List<Site> result = new ArrayList<>();
        String normalized = fold(query);
        String[] words = normalized.isEmpty() ? new String[0] : normalized.split("\\s+");
        directory:
        for (int i = 0; i < MyNtuSites.ALL.length; i++) {
            Site site = MyNtuSites.ALL[i];
            if (!category.isEmpty() && !category.equals(site.category(chinese))) continue;
            for (String word : words) if (!SearchIndex.labels[i].contains(word)) continue directory;
            result.add(site);
        }
        return result;
    }

    static String fold(String input) {
        return java.text.Normalizer.normalize(input, java.text.Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT)
                .trim();
    }

    void reorder(boolean pinned, int from, int to) {
        List<Site> list = pinned ? favorites : others();
        if (from < 0 || to < 0 || from >= list.size() || to >= list.size() || from == to) return;
        list.add(to, list.remove(from));
        if (!pinned) {
            int k = 0;
            for (int i = 0; i < services.size(); i++) {
                Site item = services.get(i);
                if (!PORTAL.equals(item.id) && !favorites.contains(item))
                    services.set(i, list.get(k++));
            }
        }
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
