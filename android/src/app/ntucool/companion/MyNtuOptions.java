package app.ntucool.companion;

import static app.ntucool.companion.MyNtuSites.Site;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Device preferences contain stable service IDs only. An empty selection is valid. */
final class MyNtuOptions {
    static final String PORTAL = "portal", LIST = "list", DEFAULTS = "courses,grades,leave";
    final List<Site> favorites = new ArrayList<>();
    final Site start;
    final String language;
    final boolean visible;

    MyNtuOptions(String selected, String home, String lang, boolean visible) {
        for (String id : (selected == null ? DEFAULTS : selected).split(",")) {
            Site site = MyNtuSites.find(id);
            if (site != null && !PORTAL.equals(id) && !favorites.contains(site))
                favorites.add(site);
        }
        start = MyNtuSites.find(home);
        language = "en".equals(lang) || "zh".equals(lang) ? lang : "";
        this.visible = visible;
    }

    boolean chinese(boolean appZh) {
        return language.isEmpty() ? appZh : "zh".equals(language);
    }

    String ids() {
        List<String> result = new ArrayList<>();
        for (Site item : favorites) result.add(item.id);
        return String.join(",", result);
    }

    List<Site> others() {
        List<Site> result = new ArrayList<>();
        for (Site site : MyNtuSites.ALL)
            if (!PORTAL.equals(site.id) && !favorites.contains(site)) result.add(site);
        return result;
    }

    void toggle(Site site) {
        if (site != null && !PORTAL.equals(site.id) && !favorites.remove(site)) favorites.add(site);
    }

    void move(Site site, int by) {
        int index = favorites.indexOf(site);
        if (index >= 0 && index + by >= 0 && index + by < favorites.size())
            Collections.swap(favorites, index, index + by);
    }
}
