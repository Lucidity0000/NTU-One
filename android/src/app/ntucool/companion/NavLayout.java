package app.ntucool.companion;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The bottom bar and its starting destination are one validated preference. */
final class NavLayout {
    static final int LIMIT = 5;
    private static final String OLD_DEFAULT = "home,courses,tasks,calendar,mail";
    static final String DEFAULT = "home,courses,tasks,grades,mail";
    static final List<String> PAGES =
            Collections.unmodifiableList(
                    Arrays.asList(
                            "home",
                            "courses",
                            "tasks",
                            "mail",
                            "grades",
                            "announcements",
                            "myntu",
                            "profile"));
    private final ArrayList<String> chosen = new ArrayList<>();
    final List<String> items = Collections.unmodifiableList(chosen);
    private String first;

    // Preserve old shortcuts and saved start pages as destinations are consolidated.
    static String canonical(String id) {
        if ("calendar".equals(id)) return "tasks";
        return "more".equals(id) || "settings".equals(id) ? "profile" : id;
    }

    NavLayout(String order, String start) {
        if (OLD_DEFAULT.equals(order)) order = DEFAULT;
        if (order != null && order.length() <= 512) {
            for (String old : order.split(",")) {
                String id = canonical(old);
                if (PAGES.contains(id) && !chosen.contains(id) && chosen.size() < LIMIT)
                    chosen.add(id);
            }
        }
        if (chosen.isEmpty()) chosen.addAll(Arrays.asList(DEFAULT.split(",")));
        start = canonical(start);
        first = chosen.contains(start) ? start : chosen.get(0);
    }

    static String adjacent(List<String> items, String page, int delta) {
        int index = items.indexOf(page);
        if (index < 0 || Math.abs(delta) != 1 || index + delta < 0 || index + delta >= items.size())
            return "";
        return items.get(index + delta);
    }

    String start() {
        return first;
    }

    String order() {
        return String.join(",", chosen);
    }

    void start(String id) {
        if (chosen.contains(id)) first = id;
    }

    void toggle(String id) {
        if (!PAGES.contains(id)) return;
        if (chosen.contains(id)) {
            if (chosen.size() == 1) return;
            chosen.remove(id);
            if (id.equals(first)) first = chosen.get(0);
        } else if (chosen.size() < LIMIT) chosen.add(id);
    }

    void move(String id, int delta) {
        int from = chosen.indexOf(id);
        if (from < 0
                || (delta != 1 && delta != -1)
                || from + delta < 0
                || from + delta >= chosen.size()) return;
        Collections.swap(chosen, from, from + delta);
    }
}
