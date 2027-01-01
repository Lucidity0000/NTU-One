package app.ntucool.companion;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;

final class HomeLayout {
    static final int DEFAULT_MAIL = 3, DEFAULT_TASKS = 5, MAX_ROWS = 30;
    int mailRows = DEFAULT_MAIL, taskRows = DEFAULT_TASKS;

    int rows(Section section) {
        return section == Section.MAIL ? mailRows : taskRows;
    }

    void rows(Section section, int value) {
        int capped = Math.max(1, Math.min(value, MAX_ROWS));
        if (section == Section.MAIL) mailRows = capped;
        if (section == Section.TASKS) taskRows = capped;
    }

    final java.util.Map<String, String> names = new java.util.HashMap<>();

    void rename(String id, String value) {
        if (!links.contains(id)) return;
        String name = value.trim().replaceAll("[\\p{Cntrl}]+", " ");
        if (name.isEmpty() || name.length() > 36) names.remove(id);
        else names.put(id, name);
    }

    enum Section {
        DATE("Date and myNTU", "日期與 myNTU", "CalendarDays"),
        ACCOUNT("COOL connection", "COOL 連線", "CloudDownload"),
        SHORTCUTS("Shortcuts", "捷徑", "PanelsTopLeft"),
        MAIL("New mail", "新郵件", "Mail"),
        COURSES("My courses", "我的課程", "BookOpen"),
        TASKS("To-do list", "待辦清單", "ListChecks"),
        SCHEDULE("Today’s schedule", "今日行程", "Clock"),
        POSTS("Announcements", "公告", "Megaphone"),
        ACADEMIC("Academic calendar", "校行事曆", "CalendarRange");
        final String en, zh, icon;

        Section(String en, String zh, String icon) {
            this.en = en;
            this.zh = zh;
            this.icon = icon;
        }
    }

    enum Link {
        NEWS("News", "公告", "Megaphone"),
        GRADES("Grades", "成績", "GraduationCap"),
        EVENT("Add event", "新增行程", "CalendarPlus"),
        TASKS("Tasks", "待辦", "ListChecks"),
        TASK("Add task", "新增待辦", "Plus"),
        COURSES("Courses", "課程", "BookOpen"),
        MAIL("Mail", "信箱", "Mail"),
        MYNTU("myNTU services", "myNTU 服務", "University"),
        CALENDAR("Calendar", "行事曆", "CalendarDays"),
        SEARCH("Search", "搜尋", "Search");
        final String en, zh, icon;

        Link(String en, String zh, String icon) {
            this.en = en;
            this.zh = zh;
            this.icon = icon;
        }
    }

    final List<Section> order = new ArrayList<>();
    final EnumSet<Section> hidden = EnumSet.noneOf(Section.class);
    final List<String> links = new ArrayList<>();

    HomeLayout(String sequence, String off, String shortcuts, boolean mail) {
        decode(Section.class, sequence, order);
        for (Section s : Section.values()) if (!order.contains(s)) order.add(s);
        decode(Section.class, off, hidden);
        if (shortcuts != null && shortcuts.length() < 300)
            for (String key : shortcuts.split(","))
                if (links.size() < 3 && !links.contains(key) && valid(key)) links.add(key);
        hide(Section.MAIL, !mail);
        hide(Section.SHORTCUTS, links.isEmpty());
    }

    private static boolean valid(String key) {
        if (key.startsWith("site.")) return MyNtuSites.find(key.substring(5)) != null;
        try {
            Link.valueOf(key);
            return true;
        } catch (IllegalArgumentException bad) {
            return false;
        }
    }

    void assign(int slot, String key) {
        if (slot < 0 || slot >= 3 || slot > links.size()) return;
        if (key.isEmpty()) {
            if (slot < links.size()) names.remove(links.remove(slot));
        } else if (valid(key)) {
            int old = links.indexOf(key);
            if (old >= 0) {
                if (slot < links.size()) Collections.swap(links, old, slot);
            } else if (slot == links.size()) links.add(key);
            else names.remove(links.set(slot, key));
        }
        hide(Section.SHORTCUTS, links.isEmpty());
    }

    private static <T extends Enum<T>> void decode(
            Class<T> type, String value, java.util.Collection<T> into) {
        if (value == null || value.length() > 512) return;
        for (String token : value.split(",")) {
            try {
                T item = Enum.valueOf(type, token);
                if (!into.contains(item)) into.add(item);
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    void hide(Section section, boolean off) {
        if (off) hidden.add(section);
        else hidden.remove(section);
    }

    static <T> void move(List<T> order, int from, int to) {
        if (from != to && from >= 0 && to >= 0 && from < order.size() && to < order.size())
            order.add(to, order.remove(from));
    }

    static String encode(java.util.Collection<? extends Enum<?>> entries) {
        List<String> ids = new ArrayList<>();
        for (Enum<?> item : entries) ids.add(item.name());
        return String.join(",", ids);
    }
}
