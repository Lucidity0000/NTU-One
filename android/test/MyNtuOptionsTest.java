package app.ntucool.companion;

import static app.ntucool.companion.MyNtuOptions.*;
import static app.ntucool.companion.MyNtuSites.*;

import java.util.HashSet;
import java.util.Set;

public final class MyNtuOptionsTest {
    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("myNTU preference check");
    }

    private static void directory(MyNtuOptions options) {
        Set<String> shown = new HashSet<>();
        shown.add(PORTAL);
        for (Site site : options.favorites) check(shown.add(site.id));
        for (Site site : options.others()) check(shown.add(site.id));
        check(shown.size() == CORE.length);
        for (Site site : CORE) {
            check(!site.id.contains(",") && !site.id.isEmpty() && shown.contains(site.id));
            check(
                    !site.icon.isEmpty()
                            && !site.label(false).isEmpty()
                            && !site.label(true).isEmpty());
            check(find(site.id) == site);
            for (boolean zh : new boolean[] {false, true}) {
                String url = site.url(zh);
                check(CampusUrls.myNtu(url) && CampusUrls.plannerLink(url).equals(url));
                check(!CampusUrls.credentialPage(url) && !CampusUrls.signIn(url));
            }
        }
    }

    public static void main(String[] args) {
        check(new MyNtuOptions(null, null, null, true).ids().equals(DEFAULTS));
        MyNtuOptions options = new MyNtuOptions(DEFAULTS, LIST, "", true);
        check(options.visible && options.start == null && options.ids().equals(DEFAULTS));
        check(!options.chinese(false) && options.chinese(true));
        directory(options);
        Site grades = find("grades"), leave = find("leave");
        options.move(grades, -1);
        options.move(grades, -1);
        check(options.ids().equals("grades,courses,portfolio"));
        options.toggle(grades);
        options.toggle(find(PORTAL));
        options.toggle(find("missing"));
        check(options.ids().equals("courses,portfolio"));
        options.toggle(grades);
        options.move(find("portfolio"), 1);
        check(options.ids().equals(DEFAULTS));
        directory(options);
        options = new MyNtuOptions("leave,portal,,grades,grades,unknown,", "grades", "en", false);
        check(options.ids().equals("leave,grades") && !options.visible);
        check(options.start == grades && !options.chinese(true));
        MyNtuOptions saved = new MyNtuOptions(options.ids(), options.start.id, "zh", true);
        check(saved.start == grades && saved.chinese(false) && saved.ids().equals(options.ids()));
        directory(saved);
        options = new MyNtuOptions("", "https://example.org/", "bad", true);
        check(options.favorites.isEmpty() && options.start == null && !options.chinese(false));
        directory(options);
        options = new MyNtuOptions(DEFAULTS, PORTAL, "zh", true);
        check(options.start == find(PORTAL) && options.chinese(false));
        System.out.println("PASS  myNTU preferences, language, directory, ordering and fallback");
    }
}
