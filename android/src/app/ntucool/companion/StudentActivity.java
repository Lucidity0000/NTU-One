package app.ntucool.companion;

import static app.ntucool.companion.Board.*;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.window.OnBackInvokedDispatcher;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Native launcher. Files, navigation, rendering and persisted data work without a WebView provider.
 */
public final class StudentActivity extends Design {
    static final String HOME = "home",
            COURSES = "courses",
            TASKS = "tasks",
            CALENDAR = "calendar",
            MORE = "more",
            MAIL = "mail",
            SINGLE = "course",
            NEWS = "announcements",
            GRADES = "grades",
            SETTINGS = "settings",
            EVENTS = "events";
    static final String[] TABS = {HOME, COURSES, TASKS, CALENDAR, MAIL};
    static final String[] NAV_ICONS = {"House", "BookOpen", "ListChecks", "CalendarDays", "Mail"};
    static final int[] PALETTE = {
        0xff7045ce, 0xff087c67, 0xffb25720, 0xffba467c, 0xff477d31, 0xff376dc4
    };
    SharedPreferences prefs;
    Board board;
    boolean demo, connected;
    CoolSync sync;
    private String parentPage = HOME;
    private int parentY, parentLimit;
    private String parentFilter = "open", parentSubject = "";
    private final java.util.Map<String, Integer> offsets = new java.util.HashMap<>();
    private String tasksTab = "open", subjectTab = "";
    private int taskLimit = 35;
    private LocalDate calendarTab;
    private String lastScreen = "";

    void resetTabs() {
        offsets.clear();
        tasksTab = "open";
        subjectTab = "";
        calendarTab = null;
        taskLimit = 35;
    }

    boolean localReadError;
    String page = HOME, courseId = "", filter = "open", courseFilter = "", name = "";
    LocalDateTime time;
    LocalDate selected;
    int limit = 35;
    ScrollView scroll;
    LinearLayout main;
    Editors edit;
    Documents files;
    Sections sections;
    Campus campus;
    Mailbox mailbox;
    private final Runnable clockUpdate =
            new Runnable() {
                @Override
                public void run() {
                    LocalDateTime fresh = now();
                    if (!fresh.equals(time) && dialog == null) {
                        boolean refresh =
                                time == null
                                        || !fresh.toLocalDate().equals(time.toLocalDate())
                                        || time.getHour() != fresh.getHour();
                        time = fresh;
                        if (refresh || HOME.equals(page) || TASKS.equals(page)) render(true);
                    }
                    shell.postDelayed(this, 60000);
                }
            };

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setupWindow();
        if (Build.VERSION.SDK_INT >= 33)
            getOnBackInvokedDispatcher()
                    .registerOnBackInvokedCallback(
                            OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
        prefs = getSharedPreferences("planner-v2", MODE_PRIVATE);
        if (!prefs.contains("upgraded")) {
            boolean legacy =
                    new java.io.File(getApplicationInfo().dataDir, "app_webview").isDirectory();
            prefs.edit().putBoolean("upgraded", legacy).apply();
        }
        time = now();
        selected = today();
        zh = prefs.getBoolean("zh", "zh".equals(Locale.getDefault().getLanguage()));
        name = prefs.getString("name", "");
        demo = prefs.getBoolean("demo", prefs.contains("sample"));
        sync = new CoolSync(this);
        connected = !demo && sync.exists() && prefs.getBoolean("connected", false);
        edit = new Editors(this);
        sections = new Sections(this);
        files = new Documents(this);
        campus = new Campus(this);
        mailbox = new Mailbox(this);
        load();
        if (saved != null) {
            page = saved.getString("page", HOME);
            parentPage = saved.getString("parentPage", HOME);
            parentY = saved.getInt("parentY", 0);
            parentLimit = saved.getInt("parentLimit", 35);
            parentFilter = saved.getString("parentFilter", "open");
            parentSubject = saved.getString("parentSubject", "");
            courseId = saved.getString("course", "");
            filter = saved.getString("filter", "open");
            courseFilter = saved.getString("subject", "");
            selected = LocalDate.parse(saved.getString("day", today().toString()));
            if (!courseFilter.isEmpty() && board.find(COURSES, courseFilter) == null)
                courseFilter = "";
        }
        if (saved == null && !NextWidget.screen(getIntent()).isEmpty())
            page = NextWidget.screen(getIntent());
        render(false);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String target = NextWidget.screen(intent);
        if (!target.isEmpty() && !target.equals(page) && dialog == null) go(target);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (shell != null) {
            if (mailbox != null) mailbox.resume();
            sync.resume();
            shell.removeCallbacks(clockUpdate);
            clockUpdate.run();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && sync != null) sync.autoRefresh();
    }

    @Override
    protected void onPause() {
        shell.removeCallbacks(clockUpdate);
        sync.pause();
        if (mailbox != null) mailbox.pause();
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        out.putString("page", page);
        out.putString("parentPage", parentPage);
        out.putInt("parentY", parentY);
        out.putInt("parentLimit", parentLimit);
        out.putString("parentFilter", parentFilter);
        out.putString("parentSubject", parentSubject);
        out.putString("course", courseId);
        out.putString("filter", filter);
        out.putString("subject", courseFilter);
        out.putString("day", selected.toString());
        super.onSaveInstanceState(out);
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        render(true);
        if (dialog != null && dialog.getWindow() != null)
            dialog.getWindow().setLayout(width() < 590 ? MATCH : dp(510), WRAP);
    }

    @Override
    protected void onActivityResult(int req, int result, Intent data) {
        super.onActivityResult(req, result, data);
        if (!sync.result(req, result, data) && !campus.handleResult(req, result, data))
            files.result(req, result, data);
    }

    @Override
    protected void onDestroy() {
        closeSheet();
        if (sync != null) sync.close();
        if (mailbox != null) mailbox.close();
        if (files != null) files.close();
        super.onDestroy();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        back();
    }

    private void back() {
        if (dialog != null) closeSheet();
        else if (MAIL.equals(page) && mailbox.back()) return;
        else if (detail(page)) {
            page = parentPage;
            parentPage = HOME;
            filter = parentFilter;
            courseFilter = parentSubject;
            limit = Math.max(35, parentLimit);
            render(false);
            restoreY(parentY);
        } else if (!HOME.equals(page)) go(HOME);
        else moveTaskToBack(true);
    }

    String boardKey() {
        return demo ? "sample" : connected ? CoolSync.SCHOOL : "personal";
    }

    void load() {
        localReadError = false;
        String data = prefs.getString(boardKey(), null);
        try {
            if (data != null) board = Board.read(data, false);
            else if (demo) {
                board = Board.demo(Board.text(getAssets().open("mobile/demo.json"), 500000), time);
                save();
            } else board = new Board();
        } catch (IOException | JSONException | RuntimeException e) {
            localReadError = true;
            board = new Board();
            toast(
                    t(
                            "Could not open this planner. Restore a backup in Settings.",
                            "無法開啟計畫，請從設定還原備份。"));
        }
    }

    void save() {
        if (localReadError) {
            toast(t("Restore a backup before saving changes.", "儲存變更前請先還原備份。"));
            return;
        }
        prefs.edit().putString(boardKey(), board.json(false)).apply();
        NextWidget.changed(this);
    }

    void changed() {
        save();
        closeSheet();
        render(true);
    }

    void workspace(boolean isDemo) {
        resetTabs();
        connected = false;
        demo = isDemo;
        prefs.edit().putBoolean("demo", demo).putBoolean("connected", false).apply();
        load();
        NextWidget.changed(this);
        go(HOME);
    }

    Board personal() throws JSONException {
        if (!demo && !connected && !localReadError) return board;
        String raw = prefs.getString("personal", null);
        return raw == null ? new Board() : Board.read(raw, false);
    }

    void importPersonal(Board value) {
        resetTabs();
        connected = false;
        demo = false;
        board = value;
        localReadError = false;
        prefs.edit()
                .putBoolean("connected", false)
                .putBoolean("demo", false)
                .putString("personal", board.json(false))
                .apply();
        NextWidget.changed(this);
        go(HOME);
    }

    boolean canPull() {
        return dialog == null
                && (MAIL.equals(page)
                        ? mailbox.canRefresh()
                        : sync.active()
                                && !sync.busy()
                                && !SETTINGS.equals(page)
                                && !MORE.equals(page));
    }

    void pull() {
        if (MAIL.equals(page)) mailbox.refresh();
        else sync.refresh();
    }

    private boolean detail(String target) {
        return SINGLE.equals(target)
                || SETTINGS.equals(target)
                || NEWS.equals(target)
                || GRADES.equals(target);
    }

    private void restoreY(int y) {
        ScrollView target = scroll;
        if (y > 0)
            target.post(
                    () -> {
                        if (target == scroll) target.scrollTo(0, y);
                    });
    }

    private void tab(String target) {
        if (target.equals(page)) {
            if (MAIL.equals(page) && mailbox.back()) return;
            scroll.smoothScrollTo(0, 0);
            return;
        }
        if (!detail(page) && !MAIL.equals(page)) offsets.put(page, scroll.getScrollY());
        if (TASKS.equals(page)) {
            tasksTab = filter;
            subjectTab = courseFilter;
            taskLimit = limit;
        }
        if (CALENDAR.equals(page)) calendarTab = selected;
        if (TASKS.equals(target)) {
            page = target;
            filter = tasksTab;
            courseFilter = board.find(COURSES, subjectTab) == null ? "" : subjectTab;
            limit = taskLimit;
            render(false);
        } else if (CALENDAR.equals(target) && calendarTab != null) {
            page = target;
            selected = calendarTab;
            limit = 35;
            render(false);
        } else go(target);
        if (!MAIL.equals(target)) restoreY(offsets.getOrDefault(target, 0));
    }

    void go(String target) {
        closeSheet();
        if (detail(target) && !detail(page)) {
            parentPage = page;
            parentY = scroll == null ? 0 : scroll.getScrollY();
            parentLimit = limit;
            parentFilter = filter;
            parentSubject = courseFilter;
        }
        page = target;
        filter = "open";
        courseFilter = "";
        limit = 35;
        if (CALENDAR.equals(page)) selected = today();
        render(false);
    }

    void university(String url) {
        campus.open(url);
    }

    void course(String id) {
        courseId = id;
        go(SINGLE);
    }

    String who() {
        if (connected && !sync.name().isEmpty()) return sync.name();
        return demo ? t("Alex Chen", "陳柏宇") : name.isEmpty() ? t("Student", "同學") : name;
    }

    String label(JSONObject o) {
        return Board.name(o, "title", zh);
    }

    String item(JSONObject o, String key) {
        return Board.name(o, key, zh);
    }

    LocalDate today() {
        return time.toLocalDate();
    }

    String date(LocalDate d, String en, String tw) {
        return d.format(DateTimeFormatter.ofPattern(t(en, tw), zh ? Locale.TAIWAN : Locale.US));
    }

    String relative(String stamp) {
        if (stamp.isEmpty()) return t("No due date", "無截止日期");
        LocalDate d = LocalDate.parse(day(stamp));
        long gap = ChronoUnit.DAYS.between(today(), d);
        return gap == 0
                ? t("Today", "今天")
                : gap == 1
                        ? t("Tomorrow", "明天")
                        : gap == -1
                                ? t("Yesterday", "昨天")
                                : d.getYear() == today().getYear()
                                        ? date(d, "MMM d", "M月d日")
                                        : date(d, "MMM d, uuuu", "uuuu年M月d日");
    }

    String due(String stamp) {
        return stamp.isEmpty() ? relative(stamp) : relative(stamp) + t(", ", " ") + clock(stamp);
    }

    String when(JSONObject ev) {
        if (ev.optBoolean("allDay")) return t("All day", "全天");
        String from = str(ev, "start"), to = str(ev, "end");
        return clock(from)
                + (to.equals(from)
                        ? ""
                        : " – "
                                + (day(from).equals(day(to)) ? "" : relative(to) + " ")
                                + clock(to));
    }

    int color(JSONObject course) {
        for (int i = 0; i < COVERS.length; i++)
            if (COVERS[i].equals(str(course, "cover"))) return PALETTE[i];
        return BLUE;
    }

    void render(boolean keepScroll) {
        int y = keepScroll && scroll != null ? scroll.getScrollY() : 0;
        if (SINGLE.equals(page) && board.find(COURSES, courseId) == null) page = COURSES;
        mailbox.privacy(MAIL.equals(page));
        shell.removeAllViews();
        LinearLayout base = place(shell, column(), MATCH, MATCH, Gravity.CENTER, 0, 0);
        base.setBackgroundColor(FAINT);
        FrameLayout head = add(base, new FrameLayout(this), MATCH, WRAP);
        head.setBackgroundColor(WHITE);
        int max = width() > 820 ? 820 : MATCH;
        place(head, header(), max, WRAP, Gravity.CENTER, 0, 0);
        rule(base);
        sync.progress(base);
        FrameLayout stage = add(base, new FrameLayout(this), MATCH, 0, 1);
        FrameLayout indicator = round(new FrameLayout(this), WHITE, 21, LINE);
        place(indicator, icon("RefreshCw", BLUE), 22, 22, Gravity.CENTER, 0, 0);
        scroll = place(stage, new PullScroll(this, indicator), MATCH, MATCH, Gravity.CENTER, 0, 0);
        place(stage, indicator, 42, 42, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, 0);
        indicator.setElevation(dp(3));
        indicator.setVisibility(View.INVISIBLE);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        FrameLayout wrapper = new FrameLayout(this);
        scroll.addView(wrapper, new ScrollView.LayoutParams(MATCH, WRAP));
        main = place(wrapper, column(), max, WRAP, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, 0);
        pad(main, gutter(), 18, gutter(), 32);
        switch (page) {
            case COURSES:
                courses();
                break;
            case TASKS:
                tasks();
                break;
            case CALENDAR:
                sections.calendar();
                break;
            case MAIL:
                mailbox.draw();
                break;
            case MORE:
                sections.more();
                break;
            case SINGLE:
                singleCourse();
                break;
            case SETTINGS:
                sections.settings();
                break;
            case NEWS:
                sections.news();
                break;
            case GRADES:
                sections.grades();
                break;
            default:
                home();
        }
        if (!lastScreen.isEmpty()
                && !page.equals(lastScreen)
                && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            scroll.setAlpha(.65f);
            scroll.setTranslationY(dp(7));
            scroll.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(155)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                    .start();
        }
        lastScreen = page;
        rule(base);
        FrameLayout bottom = add(base, new FrameLayout(this), MATCH, WRAP);
        bottom.setBackgroundColor(WHITE);
        place(bottom, nav(), max, WRAP, Gravity.CENTER, 0, 0);
        sync.autoRefresh();
        if (y > 0) {
            ScrollView target = scroll;
            target.post(() -> target.scrollTo(0, y));
        }
    }

    LinearLayout header() {
        LinearLayout bar = pad(row(), gutter(), 8, gutter() - 4, 8);
        bar.setMinimumHeight(dp(63));
        LinearLayout brand = fill(bar, row());
        add(brand, picture("icon"), 32, 32);
        space(brand, 7);
        TextView word = text("", typeSize(19), 800, INK);
        SpannableString title = new SpannableString("NTU COOL");
        title.setSpan(new ForegroundColorSpan(BLUE), 4, 8, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        word.setLetterSpacing(-0.04f);
        word.setText(title);
        fit(brand, word);
        if (demo && width() >= 353 && getResources().getConfiguration().fontScale <= 1.18f) {
            space(brand, 9);
            fit(brand, pill(t("Demo", "範例"), MUTED, FAINT));
        }
        hit(brand, t("Home", "首頁"), () -> go(HOME));
        int n = width() < 350 ? 38 : 43;
        add(bar, tool("Search", t("Search", "搜尋"), 0xff374963, 20, n, sections::search), n, n);
        int unread = 0;
        for (JSONObject p : board.tables.get(NEWS).values()) if (!p.optBoolean("read")) unread++;
        FrameLayout bell =
                add(
                        bar,
                        tool(
                                "Bell",
                                t("Announcements", "公告") + " " + unread,
                                0xff374963,
                                21,
                                n,
                                () -> go(NEWS)),
                        n,
                        n);
        if (unread > 0)
            place(
                    bell,
                    round(new View(this), 0xfff76d5a, 5, WHITE),
                    8,
                    8,
                    Gravity.TOP | Gravity.RIGHT,
                    n / 2 - 13,
                    n / 2 - 13);
        FrameLayout avatar = add(bar, new FrameLayout(this), 45, 45);
        if (demo)
            place(avatar, round(picture("alex"), 0xfffce2b7, 18, 0), 34, 34, Gravity.CENTER, 0, 0);
        else {
            String nme = who();
            TextView initial =
                    text(
                            nme.substring(0, nme.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT),
                            16,
                            720,
                            BLUE);
            initial.setGravity(Gravity.CENTER);
            place(avatar, round(initial, LIGHT, 18, 0), 34, 34, Gravity.CENTER, 0, 0);
        }
        hit(avatar, t("Profile and planner", "個人資料與計畫"), sections::profile);
        return bar;
    }

    LinearLayout nav() {
        LinearLayout nav = pad(row(), 4, 0);
        String[] labels = {
            t("Home", "首頁"),
            t("Courses", "課程"),
            t("Tasks", "待辦"),
            t("Calendar", "行事曆"),
            t("Mail", "信箱")
        };
        String active =
                SINGLE.equals(page)
                        ? COURSES
                        : NEWS.equals(page) || SETTINGS.equals(page) || GRADES.equals(page)
                                ? MORE
                                : page;
        for (int i = 0; i < TABS.length; i++) {
            String target = TABS[i];
            boolean selected = target.equals(active);
            int ink = selected ? BLUE : 0xff62728b;
            LinearLayout tab = pad(column(), 1, 6, 1, 7);
            tab.setGravity(Gravity.CENTER);
            FrameLayout pill =
                    add(
                            tab,
                            round(new FrameLayout(this), selected ? 0xffe4edff : CLEAR, 16, 0),
                            Math.min(57, (width() - 10) / 5),
                            31);
            place(pill, icon(NAV_ICONS[i], ink), 21, 21, Gravity.CENTER, 0, 0);
            space(tab, 3);
            TextView v = text(labels[i], 11, selected ? 750 : 570, ink);
            v.setGravity(Gravity.CENTER);
            fit(tab, v);
            tab.setSelected(selected);
            tab.setMinimumHeight(dp(62));
            fill(nav, hit(tab, labels[i], () -> tab(target)));
        }
        return nav;
    }

    void pageTitle(String name, View right) {
        LinearLayout bar = add(main, row());
        if (SINGLE.equals(page)
                || SETTINGS.equals(page)
                || NEWS.equals(page)
                || GRADES.equals(page)) {
            fit(bar, tool("ArrowLeft", t("Back", "返回"), INK, 20, 38, this::back));
            space(bar, 5);
        }
        fill(bar, title(name, 24));
        if (right != null) fit(bar, right);
        space(main, 17);
    }

    void home() {
        List<JSONObject> todayEvents = board.on(EVENTS, today());
        List<JSONObject> todo = new ArrayList<>();
        int week = 0;
        for (JSONObject o : board.rows(TASKS, null))
            if (!o.optBoolean("done")) {
                todo.add(o);
                String d = day(str(o, "due"));
                if (!d.isEmpty()
                        && d.compareTo(today().toString()) >= 0
                        && d.compareTo(today().plusDays(7).toString()) < 0) week++;
            }
        int w = contentWidth() - 2 * gutter();
        FrameLayout hero = round(new FrameLayout(this), 0xffd4edff, 18, 0);
        int artWidth = Math.min(w, 580), artH = Math.round(artWidth / 3f);
        ImageView heroArt = picture("campus");
        heroArt.setScaleType(ImageView.ScaleType.FIT_XY);
        place(hero, heroArt, artWidth, artH, Gravity.BOTTOM | Gravity.RIGHT, 0, 0);
        GradientDrawable fade =
                new GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[] {0xffd4edff, 0x00d4edff});
        View top = new View(this);
        top.setBackground(fade);
        place(hero, top, artWidth, artH / 3, Gravity.BOTTOM | Gravity.RIGHT, 0, artH - artH / 3);
        if (w > artWidth) {
            View blend = new View(this);
            blend.setBackground(
                    new GradientDrawable(
                            GradientDrawable.Orientation.LEFT_RIGHT,
                            new int[] {0xffd4edff, 0x00d4edff}));
            place(hero, blend, 128, artH, Gravity.BOTTOM | Gravity.RIGHT, artWidth - 128, 0);
        }
        LinearLayout info = pad(column(), 19, 18, 14, Math.max(91, artH - 14));
        LinearLayout dateRow = add(info, row());
        add(dateRow, icon("CalendarDays", 0xff345881), 14, 14);
        space(dateRow, 7);
        fit(
                dateRow,
                text(date(today(), "EEEE, MMMM d, uuuu", "uuuu年M月d日 EEEE"), 12, 580, 0xff345881));
        space(info, 8);
        String greet =
                time.getHour() < 12
                        ? t("Good morning", "早安")
                        : time.getHour() < 18 ? t("Good afternoon", "午安") : t("Good evening", "晚安");
        String who =
                demo
                        ? t("Alex", "柏宇")
                        : connected
                                ? sync.name().split("\\s+")[0]
                                : name.trim().isEmpty() ? "" : name.trim().split("\\s+")[0];
        String hello = greet + (who.isEmpty() ? "" : t(", ", "，") + who) + t("! ", "！") + "👋";
        TextView greeting =
                truncate(text(hello, Math.max(20, Math.min(25, width() * .061f)), 770, NAVY), 2);
        greeting.setLetterSpacing(-0.04f);
        add(info, greeting);
        space(info, 7);
        int n = todayEvents.size();
        String summary =
                !demo && !connected && board.size() == 0
                        ? t("Your classes, deadlines and mail in one place.", "課程、待辦與信箱，一目了然。")
                        : t(
                                n
                                        + (n == 1 ? " class" : " classes")
                                        + " today · "
                                        + week
                                        + (week == 1 ? " task" : " tasks")
                                        + " due within 7 days",
                                "今天 " + n + " 堂課 · 7 天內有 " + week + " 項待辦到期");
        add(info, text(summary, 12.7f, 650, 0xff214d82));
        place(hero, info, MATCH, WRAP, Gravity.TOP, 0, 0);
        add(main, hero);
        campus.home();
        if (!demo && !connected && board.size() == 0) {
            campus.startPlanner();
            return;
        }
        if (demo || connected) campus.shortcuts();
        LinearLayout viewAll = row();
        fit(viewAll, text(t("View all", "查看全部"), 13.5f, 650, BLUE));
        space(viewAll, 7);
        add(viewAll, icon("ArrowRight", BLUE), 16, 16);
        hit(pad(viewAll, 2, 10), null, () -> go(COURSES));
        section(main, t("My courses", "我的課程"), viewAll);
        LinearLayout strip = row();
        strip.setGravity(Gravity.TOP);
        int count = 0;
        for (JSONObject c : board.rows(COURSES, null)) {
            if (count >= 6) break;
            if (count > 0) space(strip, 13);
            courseCard(strip, c, Math.min(245, Math.max(185, Math.round(w * .57f))));
            count++;
        }
        if (count == 0) add(main, button(t("Add course", "新增課程"), false, () -> edit.course(null)));
        else add(main, strip(strip));
        space(main, 17);
        LinearLayout label = row();
        fit(label, title(t("To-do list", "待辦清單"), 19));
        space(label, 9);
        fit(label, pill(Integer.toString(todo.size()), MUTED, 0xffe9eef6));
        LinearLayout taskHead = add(main, row());
        fill(taskHead, label);
        fit(taskHead, plus(t("Add task", "新增待辦"), () -> edit.task(null, "", today())));
        space(main, 8);
        if (todo.isEmpty())
            empty(
                    main,
                    "CheckCircle2",
                    t("All caught up", "已完成所有待辦"),
                    t("Use the + button to add a deadline.", "點選「＋」就能新增待辦。"),
                    null,
                    null);
        else {
            taskList(main, todo, Math.min(5, todo.size()));
            if (todo.size() > 5)
                add(main, linkButton(t("View all tasks", "查看全部待辦"), () -> go(TASKS)));
        }
        space(main, 15);
        section(
                main,
                t("Today’s schedule", "今日行程"),
                linkButton(t("Calendar", "行事曆"), () -> go(CALENDAR)));
        if (todayEvents.isEmpty()) add(main, note(t("No classes scheduled today.", "今天沒有安排課程。")));
        else eventList(main, todayEvents, today(), Math.min(todayEvents.size(), 7));
        if (board.size(NEWS) > 0) {
            space(main, 16);
            section(
                    main,
                    t("Announcements", "公告"),
                    linkButton(t("View all", "查看全部"), () -> go(NEWS)));
            sections.posts(main, board.rows(NEWS, null), 3);
        }
    }

    void courseCard(LinearLayout parent, JSONObject c, int width) {
        LinearLayout card = card();
        int h = Math.round(width * .48f);
        FrameLayout scene = add(card, new FrameLayout(this), MATCH, h);
        ImageView cover = picture(str(c, "cover"));
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        place(scene, cover, MATCH, MATCH, Gravity.CENTER, 0, 0);
        boolean pinned = c.optBoolean("pinned");
        FrameLayout tap = new FrameLayout(this);
        FrameLayout disk = round(new FrameLayout(this), 0xeeffffff, 15, 0);
        place(disk, icon("Star", pinned ? 0xffffaa00 : MUTED), 16, 16, Gravity.CENTER, 0, 0);
        place(tap, disk, 28, 28, Gravity.CENTER, 0, 0);
        hit(
                tap,
                (pinned ? t("Unpin ", "取消最愛 ") : t("Pin ", "加入最愛 ")) + label(c),
                () -> {
                    put(c, "pinned", !pinned);
                    changed();
                    toast(
                            pinned
                                    ? t("Removed from favorites", "已從最愛移除")
                                    : t("Added to favorites", "已加入最愛"));
                });
        place(scene, tap, 46, 46, Gravity.TOP | Gravity.RIGHT, 0, 0);
        LinearLayout content = add(card, pad(column(), 13, 11, 12, 13));
        add(content, truncate(text(str(c, "code"), 11.3f, 750, color(c)), 1));
        space(content, 5);
        add(content, truncate(text(label(c), 15.5f, 750, INK), 1));
        space(content, 6);
        String teacher = item(c, "teacher");
        add(
                content,
                truncate(
                        text(
                                teacher.isEmpty() ? t("View course", "查看課程") : teacher,
                                12.4f,
                                500,
                                MUTED),
                        1));
        hit(card, null, () -> course(str(c, "id")));
        add(parent, card, width, WRAP);
    }

    void empty(
            LinearLayout parent,
            String iconName,
            String title,
            String desc,
            String button,
            Runnable click) {
        LinearLayout p = add(parent, pad(card(), 18, 19));
        p.setGravity(Gravity.CENTER_HORIZONTAL);
        add(p, icon(iconName, BLUE), 26, 26);
        space(p, 10);
        TextView heading = text(title, 16, 700, INK);
        heading.setGravity(Gravity.CENTER);
        add(p, heading);
        if (!desc.isEmpty()) {
            space(p, 6);
            TextView copy = note(desc);
            copy.setGravity(Gravity.CENTER);
            add(p, copy);
        }
        if (button != null) {
            space(p, 14);
            fit(p, button(button, true, click));
        }
    }

    void courses() {
        pageTitle(t("Courses", "課程"), plus(t("Add course", "新增課程"), () -> edit.course(null)));
        if (connected) campus.syncLine();
        else if (!demo) {
            add(
                    main,
                    button(
                            sync.exists()
                                    ? t("View connected courses", "查看已連結的課程")
                                    : t("Connect NTU COOL", "連結 NTU COOL"),
                            true,
                            sync::account));
            space(main, 15);
        }
        List<JSONObject> all = board.rows(COURSES, null);
        if (all.isEmpty()) {
            empty(
                    main,
                    "BookOpen",
                    t("Your courses", "你的課程"),
                    t("Add a course or import your NTU COOL calendar.", "新增課程或匯入 NTU COOL 行事曆。"),
                    t("Add course", "新增課程"),
                    () -> edit.course(null));
            space(main, 9);
            add(main, linkButton(t("Import calendar", "匯入行事曆"), campus::calendar));
            return;
        }
        int cols = contentWidth() < 353 ? 1 : contentWidth() < 610 ? 2 : 3;
        int cell = (contentWidth() - gutter() * 2 - (cols - 1) * 12) / cols;
        LinearLayout row = null;
        for (int i = 0; i < Math.min(all.size(), limit); i++) {
            if (i % cols == 0) {
                if (i > 0) space(main, 14);
                row = add(main, row());
                row.setGravity(Gravity.TOP);
            } else space(row, 12);
            courseCard(row, all.get(i), cell);
        }
        loadMore(all.size());
    }

    void singleCourse() {
        JSONObject c = board.find(COURSES, courseId);
        pageTitle(
                label(c),
                tool("Pencil", t("Edit course", "編輯課程"), INK, 19, 40, () -> edit.course(c)));
        FrameLayout top =
                add(
                        main,
                        round(new FrameLayout(this), color(c), 17, 0),
                        MATCH,
                        Math.min(158, Math.round(contentWidth() * .36f)));
        ImageView artwork = picture(str(c, "cover"));
        artwork.setScaleType(ImageView.ScaleType.CENTER_CROP);
        place(top, artwork, MATCH, MATCH, Gravity.CENTER, 0, 0);
        View shade = new View(this);
        shade.setBackground(
                new GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[] {0x00091835, 0x3a091835, 0xda091835}));
        place(top, shade, MATCH, MATCH, Gravity.CENTER, 0, 0);
        LinearLayout caption = column();
        fit(caption, pill(str(c, "code"), color(c), WHITE));
        if (!item(c, "teacher").isEmpty()) {
            space(caption, 7);
            add(caption, truncate(text(item(c, "teacher"), 15, 720, WHITE), 2));
        }
        pad(caption, 16, 8, 16, 15);
        place(top, caption, MATCH, WRAP, Gravity.BOTTOM, 0, 0);
        if (!link(str(c, "url")).isEmpty()) {
            FrameLayout site =
                    round(
                            tool(
                                    "ArrowUpRight",
                                    t("Open course on NTU COOL", "前往 NTU COOL 課程"),
                                    INK,
                                    21,
                                    43,
                                    () -> university(str(c, "url"))),
                            WHITE,
                            22,
                            0);
            place(top, site, 43, 43, Gravity.TOP | Gravity.RIGHT, 10, 10);
        }
        if (!item(c, "notes").isEmpty()) {
            space(main, 12);
            add(main, note(item(c, "notes")));
        }
        space(main, 16);
        String selectedKey =
                NEWS.equals(filter) || GRADES.equals(filter) || EVENTS.equals(filter)
                        ? filter
                        : TASKS;
        LinearLayout picker = add(main, round(pad(row(), 3, 3), 0xffe7edf6, 13, 0));
        String[] groups = {TASKS, NEWS, GRADES, EVENTS};
        String[] names = {t("Tasks", "待辦"), t("News", "公告"), t("Grades", "成績"), t("Dates", "行程")};
        for (int i = 0; i < groups.length; i++) {
            String group = groups[i];
            boolean active = selectedKey.equals(group);
            TextView button =
                    round(
                            pad(
                                    text(names[i], 13, active ? 740 : 580, active ? BLUE : MUTED),
                                    1,
                                    11),
                            active ? WHITE : CLEAR,
                            10,
                            0);
            button.setGravity(Gravity.CENTER);
            button.setMinHeight(dp(40));
            button.setSelected(active);
            fill(
                    picker,
                    hit(
                            button,
                            names[i],
                            () -> {
                                filter = group;
                                limit = 35;
                                render(false);
                            }));
        }
        space(main, 13);
        List<JSONObject> items = board.rows(selectedKey, courseId);
        int n = Math.min(items.size(), limit);
        if (GRADES.equals(selectedKey)) {
            section(
                    main,
                    t("Grades", "成績"),
                    plus(t("Add grade", "新增成績"), () -> edit.grade(null, courseId)));
            if (n == 0) add(main, note(t("No grades recorded.", "尚未記錄成績。")));
            else sections.gradeRows(main, items, n);
        } else if (NEWS.equals(selectedKey)) {
            section(main, t("Announcements", "公告"), null);
            if (n == 0) add(main, note(t("No announcements yet.", "目前沒有公告。")));
            else sections.posts(main, items, n);
        } else if (EVENTS.equals(selectedKey)) {
            section(
                    main,
                    t("Schedule", "課程表"),
                    plus(t("Add event", "新增行程"), () -> edit.event(null, courseId, today())));
            if (n == 0) add(main, note(t("No scheduled classes.", "尚未安排行程。")));
            else eventList(main, items, null, n);
        } else {
            int finished = 0;
            for (JSONObject task : items) if (task.optBoolean("done")) finished++;
            String summary =
                    n == 0
                            ? t("Tasks", "待辦事項")
                            : t(
                                    finished + " of " + items.size() + " complete",
                                    "已完成 " + finished + " / " + items.size() + " 項");
            section(
                    main,
                    summary,
                    plus(t("Add task", "新增待辦"), () -> edit.task(null, courseId, today())));
            if (n == 0) add(main, note(t("No tasks for this course.", "這門課尚無待辦事項。")));
            else {
                android.widget.ProgressBar track =
                        add(
                                main,
                                new android.widget.ProgressBar(
                                        this, null, android.R.attr.progressBarStyleHorizontal),
                                MATCH,
                                8);
                track.setMax(items.size());
                track.setProgress(finished);
                track.setProgressTintList(android.content.res.ColorStateList.valueOf(color(c)));
                space(main, 12);
                taskList(main, items, n);
            }
        }
        loadMore(items.size());
    }

    void tasks() {
        pageTitle(
                t("Tasks", "待辦事項"),
                plus(t("Add task", "新增待辦"), () -> edit.task(null, courseFilter, today())));
        LinearLayout tabs = row();
        String[] keys = {"open", "soon", "late", "done", "all"};
        String[] names = {
            t("To do", "待辦"),
            t("Next 7 days", "7 天內"),
            t("Overdue", "已逾期"),
            t("Done", "已完成"),
            t("All", "全部")
        };
        for (int i = 0; i < keys.length; i++) {
            String value = keys[i];
            boolean active = value.equals(filter);
            TextView choice = pad(text(names[i], 13, 660, active ? WHITE : INK), 13, 10);
            round(choice, active ? BLUE : WHITE, 18, active ? 0 : LINE);
            choice.setSelected(active);
            fit(
                    tabs,
                    hit(
                            choice,
                            null,
                            () -> {
                                filter = value;
                                limit = 35;
                                render(false);
                            }));
            space(tabs, 6);
        }
        HorizontalScrollView tabrow = add(main, strip(tabs));
        if (filter.equals("all") || filter.equals("done"))
            tabrow.post(() -> tabrow.fullScroll(View.FOCUS_RIGHT));
        space(main, 10);
        JSONObject c = board.find(COURSES, courseFilter);
        LinearLayout select = pad(row(), 10, 11);
        add(select, icon("BookOpen", MUTED), 16, 16);
        space(select, 8);
        fill(
                select,
                truncate(
                        text(c == null ? t("All courses", "所有課程") : label(c), 13.5f, 620, MUTED),
                        1));
        add(select, icon("ChevronDown", MUTED), 16, 16);
        add(
                main,
                hit(
                        select,
                        null,
                        () -> {
                            LinearLayout choose = sheet(t("Filter by course", "依課程篩選"));
                            menu(
                                    choose,
                                    "BookOpen",
                                    t("All courses", "所有課程"),
                                    () -> selectCourse(""));
                            for (JSONObject o : board.rows(COURSES, null))
                                menu(
                                        choose,
                                        "BookMarked",
                                        label(o),
                                        () -> selectCourse(str(o, "id")));
                        }));
        space(main, 7);
        String now = minute(time), end = today().plusDays(7).toString();
        List<JSONObject> list = board.rows(TASKS, courseFilter.isEmpty() ? null : courseFilter);
        list.removeIf(
                o -> {
                    String due = str(o, "due");
                    boolean done = o.optBoolean("done");
                    switch (filter) {
                        case "done":
                            return !done;
                        case "open":
                            return done;
                        case "soon":
                            return done
                                    || due.isEmpty()
                                    || due.compareTo(now) < 0
                                    || due.compareTo(end) >= 0;
                        case "late":
                            return done || due.isEmpty() || due.compareTo(now) >= 0;
                        default:
                            return false;
                    }
                });
        if (list.isEmpty())
            empty(
                    main,
                    "ListChecks",
                    t("No tasks here", "這裡沒有待辦"),
                    t("Try another filter or add a task.", "可調整篩選條件，或新增待辦。"),
                    t("Add task", "新增待辦"),
                    () -> edit.task(null, courseFilter, today()));
        else {
            taskList(main, list, Math.min(list.size(), limit));
            loadMore(list.size());
        }
    }

    void selectCourse(String id) {
        courseFilter = id;
        limit = 35;
        closeSheet();
        render(false);
    }

    void loadMore(int n) {
        if (n > limit) {
            space(main, 12);
            add(
                    main,
                    button(
                            t("Show more", "顯示更多"),
                            false,
                            () -> {
                                limit += 35;
                                render(true);
                            }));
        }
    }

    void taskList(LinearLayout parent, List<JSONObject> items, int n) {
        if (n < 1) return;
        LinearLayout box = add(parent, pad(card(), 1, 1));
        for (int i = 0; i < n; i++) {
            if (i > 0) rule(box);
            JSONObject task = items.get(i), course = board.course(task);
            boolean done = task.optBoolean("done");
            LinearLayout r = add(box, pad(row(), 3, 3, 14, 3));
            r.setGravity(Gravity.TOP);
            FrameLayout toggle = new FrameLayout(this);
            FrameLayout circle =
                    round(new FrameLayout(this), done ? BLUE : WHITE, 12, done ? BLUE : 0xff91a4bf);
            if (done) place(circle, icon("Check", WHITE), 14, 14, Gravity.CENTER, 0, 0);
            place(toggle, circle, 20, 20, Gravity.CENTER, 0, 0);
            toggle.setSelected(done);
            hit(
                    toggle,
                    (done ? t("Mark incomplete", "標記為未完成") : t("Complete", "標記完成"))
                            + " "
                            + label(task),
                    () -> {
                        put(task, "done", !done);
                        changed();
                        toast(
                                done
                                        ? t("Moved to to-do list", "已移回待辦清單")
                                        : t("Task completed", "已完成待辦"));
                    });
            add(r, toggle, 45, 42);
            LinearLayout info = fill(r, pad(column(), 1, 12, 0, 12));
            TextView text = truncate(text(label(task), 15, 690, done ? MUTED : INK), 3);
            if (done) text.setPaintFlags(text.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            add(info, text);
            if (course != null) {
                space(info, 5);
                LinearLayout meta = add(info, row());
                add(meta, round(new View(this), color(course), 4, 0), 7, 7);
                space(meta, 7);
                fill(meta, truncate(text(label(course), 12.3f, 510, MUTED), 1));
            }
            String due = str(task, "due");
            if (!due.isEmpty()) {
                space(info, 5);
                LinearLayout bottom = add(info, row());
                int ink = done ? GREEN : day(due).compareTo(today().toString()) <= 0 ? RED : MUTED;
                add(bottom, icon(done ? "CheckCircle2" : "Clock", ink), 13, 13);
                space(bottom, 5);
                fill(bottom, text(due(due), 12.4f, 550, ink));
            }
            hit(info, null, () -> edit.taskDetail(task));
        }
    }

    void eventList(LinearLayout parent, List<JSONObject> items, LocalDate date, int n) {
        if (n < 1) return;
        LinearLayout box = add(parent, pad(card(), 1, 1));
        for (int i = 0; i < n; i++) {
            if (i > 0) rule(box);
            JSONObject ev = items.get(i), course = board.course(ev);
            LinearLayout r = add(box, pad(row(), 15, 14));
            add(r, round(new View(this), color(course), 4, 0), 4, 47);
            space(r, 12);
            LinearLayout copy = fill(r, column());
            add(copy, truncate(text(label(ev), 15.5f, 700, INK), 2));
            space(copy, 5);
            String stamp = when(ev);
            if (date == null) {
                String repeat = str(ev, "weeklyUntil");
                stamp =
                        (repeat.isEmpty()
                                        ? relative(str(ev, "start"))
                                        : t("Weekly · ", "每週 · ")
                                                + date(
                                                        LocalDate.parse(day(str(ev, "start"))),
                                                        "EEE",
                                                        "EEE"))
                                + "  "
                                + stamp;
            }
            add(copy, text(stamp, 13, 580, color(course)));
            String room = item(ev, "room");
            if (!room.isEmpty()) {
                space(copy, 4);
                add(copy, truncate(text(room, 12.5f, 490, MUTED), 2));
            }
            add(r, icon("ChevronRight", MUTED), 16, 16);
            hit(r, null, () -> edit.eventDetail(ev, date));
        }
    }
}
