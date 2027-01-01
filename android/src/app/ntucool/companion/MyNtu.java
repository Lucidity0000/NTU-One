package app.ntucool.companion;

import static app.ntucool.companion.Design.*;
import static app.ntucool.companion.MyNtuOptions.*;
import static app.ntucool.companion.MyNtuSites.Site;

import android.content.SharedPreferences;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;

import java.util.List;

/** Native personal directory. Only the chosen university service opens a web session. */
final class MyNtu {
    static final String ACTION = "app.ntucool.companion.OPEN_MYNTU";
    private final StudentActivity a;
    private final SharedPreferences prefs;
    private static final String HOME = "destination",
            SHOW = "visible",
            FAVORITES = "favorites",
            LANG = "language",
            MEMBERS = "services";

    MyNtu(StudentActivity a) {
        this.a = a;
        prefs = a.getSharedPreferences("myntu-services", 0);
    }

    private String t(String en, String zh) {
        return a.t(en, zh);
    }

    MyNtuOptions options() {
        return new MyNtuOptions(
                prefs.getString(FAVORITES, DEFAULTS),
                prefs.getString(HOME, LIST),
                prefs.getString(LANG, ""),
                prefs.getBoolean(SHOW, true),
                prefs.getString(MEMBERS, null));
    }

    void home(LinearLayout parent) {
        MyNtuOptions options = options();
        if (!options.visible) return;
        a.space(parent, 9);
        LinearLayout button = a.fit(parent, a.round(a.pad(a.row(), 12, 9), WHITE, 14, LINE));
        button.setMinimumHeight(a.dp(42));
        a.add(button, a.icon("University", BLUE), 18, 18);
        a.space(button, 6);
        a.fit(button, a.text("myNTU", 14, 730, BLUE));
        String desc = options.start == null ? "myNTU" : "myNTU · " + options.start.label(a.zh);
        a.hit(
                button,
                desc,
                () -> {
                    if (options.start == null) show();
                    else visit(options.start);
                });
        button.setOnLongClickListener(
                v -> {
                    configure();
                    return true;
                });
    }

    void visit(Site site) {
        if ("map".equals(site.id)) {
            CampusMap.show(a, "");
            return;
        }
        if ("calendar".equals(site.id)) {
            a.academicCalendar.show();
            return;
        }
        if ("ntu375".equals(site.id)) site = MyNtuSites.find("grades");
        if (site.academic()) {
            if (a.demo) AcademicPanel.demo(a, site);
            else a.campus.academic(site);
            return;
        }
        if ("ntu365".equals(site.id)) {
            LinearLayout sheet = a.sheet(site.label(a.zh));
            android.widget.TextView address = a.add(sheet, a.title("secretariat@ntu.edu.tw", 17));
            address.setTextIsSelectable(true);
            a.space(sheet, 10);
            a.add(
                    sheet,
                    a.button(t("Open native Mail", "開啟原生信箱"), true, () -> a.mailbox.suggestion()));
            return;
        }
        PortalDirectory.Entry entry = PortalDirectory.find(site.id);
        if (entry != null) a.campus.directory(entry);
        else a.university(site.url(options().chinese(a.zh)));
    }

    void saveMembership(MyNtuOptions choices) {
        prefs.edit()
                .putString(MEMBERS, choices.membership())
                .putString(FAVORITES, choices.ids())
                .putString(HOME, choices.start == null ? LIST : choices.start.id)
                .apply();
        if (StudentActivity.HOME.equals(a.page) || StudentActivity.MYNTU.equals(a.page))
            a.render(true);
    }

    private void picker() {
        new ServicePicker(a, options());
    }

    private void addControl(LinearLayout p) {
        a.add(p, a.button(t("Add or remove services", "新增或移除服務"), false, this::picker));
        a.space(p, 10);
    }

    void show() {
        content(a.sheet("myNTU"));
    }

    void content(LinearLayout p) {
        MyNtuOptions choices = options();
        Site portal = MyNtuSites.find(PORTAL);
        if (choices.services.contains(portal)) {
            LinearLayout primary = a.add(p, a.round(a.pad(a.row(), 16, 15), BLUE, 16, 0));
            a.add(primary, a.icon("University", WHITE), 25, 25);
            a.space(primary, 12);
            LinearLayout text = a.fill(primary, a.column());
            a.add(text, a.text(t("Open myNTU", "開啟 myNTU"), 17, 720, WHITE));
            a.space(text, 3);
            a.add(text, a.text("my.ntu.edu.tw", 12.5f, 510, 0xffe6eeff));
            a.add(primary, a.icon("ArrowUpRight", WHITE), 19, 19);
            a.hit(primary, null, () -> visit(portal));
            a.space(p, 10);
        }
        addControl(p);
        boolean favorites = !choices.favorites.isEmpty();
        a.section(
                p,
                favorites ? t("Favorites", "常用服務") : t("Services", "校園服務"),
                a.linkButton(t("Customize", "自訂"), this::configure));
        if (favorites) group(a.add(p, a.card()), choices, true);
        if (choices.services.isEmpty())
            a.add(p, a.note(t("Choose the services you want to see here.", "請加入要在此顯示的服務。")));
        List<Site> others = choices.others();
        if (!others.isEmpty()) {
            if (favorites) {
                a.space(p, 11);
                a.section(p, t("Other services", "其他服務"), null);
            }
            group(a.add(p, a.card()), choices, false);
        }
        a.space(p, 12);
        a.menu(
                a.add(p, a.card()),
                "LockKeyhole",
                t("NTU auto-login", "臺大自動登入"),
                a.sync.saved.portalSlot().isEmpty()
                        ? t("Use one NTU login", "使用同一組臺大帳密")
                        : t("On for catalogs and supported services", "已啟用課程網與支援服務的自動登入"),
                a.campus::autoLogin);
    }

    private void group(LinearLayout card, MyNtuOptions choices, boolean pinned) {
        card.removeAllViews();
        List<Site> sites = pinned ? choices.favorites : choices.others();
        DragRows drag =
                new DragRows(
                        a,
                        (from, to) -> {
                            choices.reorder(pinned, from, to);
                            persistOrder(choices);
                            group(card, choices, pinned);
                        });
        for (Site s : sites) {
            String detail =
                    s.id.equals("courses")
                            ? "course.ntu.edu.tw"
                            : s.id.equals("classic")
                                    ? "nol.ntu.edu.tw"
                                    : s.academic()
                                            ? a.demo
                                                    ? t("Preview sample records", "查看範例紀錄")
                                                    : t("Native records", "原生紀錄")
                                            : null;
            if (card.getChildCount() > 0) a.rule(card);
            LinearLayout line = a.add(card, a.row());
            a.fill(line, a.rowButton(s.icon, s.label(a.zh), detail, BLUE, () -> visit(s)));
            if (sites.size() > 1) drag.add(line, s.label(a.zh));
        }
    }

    private String menuLabel() {
        return t("Service list", "服務清單");
    }

    private String languageLabel(String lang) {
        return "en".equals(lang)
                ? "English"
                : "zh".equals(lang) ? "繁體中文" : t("Follow app", "跟隨 App");
    }

    void configure() {
        MyNtuOptions selected = options();
        LinearLayout p = a.sheet(t("Customize myNTU", "自訂 myNTU"));
        addControl(p);
        LinearLayout settings = a.add(p, a.card());
        CheckBox visible =
                a.loginCheck(
                        settings, t("Show myNTU on Home", "在首頁顯示 myNTU"), selected.visible, BLUE);
        a.pad(visible, 8, 4, 12, 4);
        LinearLayout shortcut = a.add(settings, a.column());
        a.rule(shortcut);
        a.add(
                shortcut,
                a.rowButton(
                        "House",
                        t("Home shortcut opens", "首頁捷徑開啟"),
                        selected.start == null ? menuLabel() : selected.start.label(a.zh),
                        BLUE,
                        this::startPicker));
        shortcut.setVisibility(selected.visible ? View.VISIBLE : View.GONE);
        visible.setOnCheckedChangeListener(
                (button, on) -> {
                    prefs.edit().putBoolean(SHOW, on).apply();
                    shortcut.setVisibility(on ? View.VISIBLE : View.GONE);
                    if (StudentActivity.HOME.equals(a.page) || StudentActivity.MYNTU.equals(a.page))
                        a.render(true);
                });
        a.menu(
                settings,
                "Languages",
                t("Website language", "網站語言"),
                languageLabel(selected.language),
                this::languagePicker);
        a.menu(
                settings,
                "LockKeyhole",
                t("NTU auto-login", "臺大自動登入"),
                a.sync.saved.portalSlot().isEmpty()
                        ? t("Off for myNTU", "已停用 myNTU 自動登入")
                        : t("On for catalogs and supported services", "已啟用課程網與支援服務的自動登入"),
                a.campus::autoLogin);
        a.space(p, 8);
        a.section(
                p,
                t("Favorites", "常用服務"),
                a.linkButton(
                        t("Reset defaults", "恢復預設"),
                        () -> {
                            prefs.edit().clear().apply();
                            if (StudentActivity.HOME.equals(a.page)
                                    || StudentActivity.MYNTU.equals(a.page)) a.render(true);
                            configure();
                        }));
        a.add(
                p,
                a.text(
                        t(
                                "Tap a star to pin a service. Drag a handle to reorder either"
                                        + " list.",
                                "點選星號加入常用服務，拖曳右側把手調整各清單的順序。"),
                        13,
                        520,
                        MUTED));
        a.space(p, 11);
        LinearLayout list = a.add(p, a.card());
        reorder(list, selected);
        a.space(p, 13);
        a.add(p, a.button(t("View myNTU services", "查看 myNTU 服務"), true, this::show));
        a.space(p, 5);
        a.add(p, a.linkButton(t("Done", "完成"), a::closeSheet));
    }

    private void reorder(LinearLayout list, MyNtuOptions choices) {
        list.removeAllViews();
        for (boolean pinned : new boolean[] {true, false}) {
            List<Site> sites = pinned ? choices.favorites : choices.others();
            if (sites.isEmpty()) continue;
            if (!pinned)
                a.add(list, a.pad(a.text(t("Other services", "其他服務"), 13, 700, MUTED), 14, 11));
            DragRows drag =
                    new DragRows(
                            a,
                            (from, to) -> {
                                choices.reorder(pinned, from, to);
                                save(list, choices);
                            });
            for (Site site : sites)
                favoriteRow(list, choices, site, pinned, sites.size() > 1 ? drag : null);
        }
    }

    private void save(LinearLayout list, MyNtuOptions choices) {
        persistOrder(choices);
        if (StudentActivity.MYNTU.equals(a.page)) a.render(true);
        reorder(list, choices);
    }

    private void persistOrder(MyNtuOptions choices) {
        prefs.edit()
                .putString(MEMBERS, choices.membership())
                .putString(FAVORITES, choices.ids())
                .apply();
    }

    private void favoriteRow(
            LinearLayout list, MyNtuOptions choices, Site site, boolean pinned, DragRows drag) {
        if (list.getChildCount() > 0) a.rule(list);
        LinearLayout line = a.add(list, a.pad(a.row(), 3, 1));
        String name = site.label(a.zh);
        LinearLayout label = a.fill(line, a.pad(a.row(), 10, 8));
        label.setMinimumHeight(a.dp(46));
        a.add(label, a.icon("Star", pinned ? 0xffba6500 : 0xff8393aa), 20, 20);
        a.space(label, 11);
        a.fill(label, a.text(name, 14, 650, pinned ? INK : MUTED));
        String action = pinned ? t("Unpin ", "移除常用服務 ") : t("Pin ", "加入常用服務 ");
        a.hit(
                label,
                action + name,
                () -> {
                    choices.toggle(site);
                    save(list, choices);
                });
        if (drag != null) drag.add(line, name);
    }

    private void startPicker() {
        MyNtuOptions current = options();
        LinearLayout p = a.sheet(t("Home shortcut opens", "首頁捷徑開啟"));
        LinearLayout list = a.add(p, a.card());
        a.menu(
                list,
                current.start == null ? "CheckCircle2" : "Circle",
                menuLabel(),
                () -> choose(HOME, LIST));
        for (Site s : current.services) {
            a.menu(
                    list,
                    current.start == s ? "CheckCircle2" : "Circle",
                    s.label(a.zh),
                    () -> choose(HOME, s.id));
        }
        a.add(p, a.linkButton(t("Back", "返回"), this::configure));
    }

    private void languagePicker() {
        MyNtuOptions current = options();
        LinearLayout p = a.sheet(t("Website language", "網站語言"));
        a.add(
                p,
                a.note(
                        t(
                                "Applies where the service offers a language choice. Some sites are"
                                        + " available only in Chinese.",
                                "僅適用於提供語言選項的校方服務，部分網站僅提供中文版本。")));
        a.space(p, 12);
        LinearLayout list = a.add(p, a.card());
        for (String lang : new String[] {"", "zh", "en"})
            a.menu(
                    list,
                    current.language.equals(lang) ? "CheckCircle2" : "Circle",
                    languageLabel(lang),
                    () -> choose(LANG, lang));
        a.add(p, a.linkButton(t("Back", "返回"), this::configure));
    }

    private void choose(String setting, String value) {
        prefs.edit().putString(setting, value).apply();
        if (HOME.equals(setting) && StudentActivity.HOME.equals(a.page)) a.render(true);
        configure();
    }
}
