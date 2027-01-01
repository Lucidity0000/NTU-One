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
            PROFILE = "profile",
            MAIL = "mail",
            MYNTU = "myntu",
            SINGLE = "course",
            NEWS = "announcements",
            GRADES = "grades",
            EVENTS = "events";
    Navigation navigation;
    private final CourseDates courseDates = new CourseDates(this);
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
    private String lastScreen = "";

    void resetTabs() {
        offsets.clear();
        tasksTab = "open";
        subjectTab = "";
        if (sections != null) sections.resetCalendar(false);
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
    private static final int RENEW_HOMEWORK = 7342;
    private final java.util.Map<String, LinearLayout> submissionSlots = new java.util.HashMap<>();
    private boolean redrawAfterHomework;
    private JSONObject revealTask;
    Campus campus;
    MyNtu myNtu;
    GradeBook grades;
    Mailbox mailbox;
    AcademicCalendar academicCalendar;
    GoogleCalendar google;
    final HomeSettings homeSettings = new HomeSettings(this);
    private final Runnable clockUpdate =
            new Runnable() {
                @Override
                public void run() {
                    LocalDateTime fresh = now();
                    if (!fresh.equals(time) && dialog == null && homework == null) {
                        boolean refresh =
                                time == null
                                        || !fresh.toLocalDate().equals(time.toLocalDate())
                                        || time.getHour() != fresh.getHour();
                        if (time != null
                                && !sections.daySelected
                                && selected.equals(time.toLocalDate()))
                            selected = fresh.toLocalDate();
                        time = fresh;
                        if (refresh && academicCalendar != null) academicCalendar.check(false);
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
        navigation = new Navigation(this);
        page = navigation.start();
        sync = new CoolSync(this);
        connected = !demo && sync.exists() && prefs.getBoolean("connected", false);
        edit = new Editors(this);
        academicCalendar = new AcademicCalendar(this);
        google = new GoogleCalendar(this);
        sections = new Sections(this);
        files = new Documents(this);
        campus = new Campus(this);
        myNtu = new MyNtu(this);
        grades = new GradeBook(this);
        mailbox = new Mailbox(this);
        load();
        if (saved != null) {
            page = NavLayout.canonical(saved.getString("page", HOME));
            parentPage = NavLayout.canonical(saved.getString("parentPage", HOME));
            parentY = saved.getInt("parentY", 0);
            parentLimit = saved.getInt("parentLimit", 35);
            parentFilter = saved.getString("parentFilter", "open");
            parentSubject = saved.getString("parentSubject", "");
            courseId = saved.getString("course", "");
            filter = saved.getString("filter", "open");
            courseFilter = saved.getString("subject", "");
            selected = LocalDate.parse(saved.getString("day", today().toString()));
            sections.daySelected =
                    saved.getBoolean("daySelected", CALENDAR.equals(saved.getString("page")));
            sections.monthExpanded = saved.getBoolean("monthExpanded", sections.monthExpanded);
            if (saved.containsKey("calendarAnchor"))
                sections.weekAnchor = LocalDate.parse(saved.getString("calendarAnchor"));
            if (!courseFilter.isEmpty() && board.find(COURSES, courseFilter) == null)
                courseFilter = "";
        }
        if (saved == null && !NextWidget.screen(getIntent()).isEmpty())
            page = NextWidget.screen(getIntent());
        if (CALENDAR.equals(page)) {
            page = TASKS;
            sections.resetCalendar(true);
            selected = CalendarWidget.day(getIntent(), selected);
        }
        WidgetRefresh.attach(this);
        // Rebind existing launcher views after an upgrade or a force-stop.
        NextWidget.changed(this);
        render(false);
        if (saved == null) {
            if (getIntent() != null && MyNtu.ACTION.equals(getIntent().getAction())) go(MYNTU);
            else NextWidget.openTask(this, getIntent());
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String target = MyNtu.ACTION.equals(intent.getAction()) ? MYNTU : NextWidget.screen(intent);
        if (target.isEmpty() || homework != null) return;
        if (dialog != null) {
            // Pinning leaves the widget chooser above Profile. Skip both read-only menus,
            // but never let a launcher tap discard a form or an unfinished draft.
            if (!sections.inProfile() && dialog.findViewById(R.id.widget_menu) == null) return;
            sections.forgetProfile();
            closeSheet();
        }
        if (CALENDAR.equals(target)) {
            sections.forgetProfile();
            page = TASKS;
            filter = "open";
            courseFilter = "";
            limit = 35;
            sections.resetCalendar(true);
            selected = CalendarWidget.day(intent, selected);
            render(false);
        } else if (!target.equals(page) || MYNTU.equals(target)) go(target);
        NextWidget.openTask(this, intent);
    }

    private boolean returningFromActivity;

    @Override
    public void startActivityForResult(Intent intent, int request, Bundle options) {
        super.startActivityForResult(intent, request, options);
        // Opening a course, sign-in or a file picker is still the same app visit.
        if (request >= 0) returningFromActivity = true;
    }

    @Override
    protected void onStop() {
        if (!returningFromActivity && !isChangingConfigurations() && mailbox != null)
            mailbox.leftApp();
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        returningFromActivity = false;
        if (shell != null) {
            if (mailbox != null) mailbox.resume();
            sync.resume();
            google.resume();
            academicCalendar.check(false);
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
    public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        if (code == GoogleCalendar.REQUEST) google.permissionResult();
    }

    @Override
    protected void onPause() {
        shell.removeCallbacks(clockUpdate);
        sync.pause();
        google.pause();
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
        out.putBoolean("daySelected", sections.daySelected);
        out.putBoolean("monthExpanded", sections.monthExpanded);
        if (sections.weekAnchor != null)
            out.putString("calendarAnchor", sections.weekAnchor.toString());
        super.onSaveInstanceState(out);
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        render(true);
    }

    @Override
    protected void onActivityResult(int req, int result, Intent data) {
        super.onActivityResult(req, result, data);
        if (req == HomeworkView.PICK) {
            if (homework != null) homework.picked(result, data);
            return;
        }
        if (req == RENEW_HOMEWORK) {
            if (data != null && data.getBooleanExtra("savedFailed", false)) sync.setEnabled(false);
            if (homework != null
                    && result == RESULT_OK
                    && data != null
                    && data.getBooleanExtra("ready", false)) homework.start();
            return;
        }
        if (mailbox != null && mailbox.result(req, result, data)) return;
        if (!sync.result(req, result, data) && !campus.handleResult(req, result, data))
            files.result(req, result, data);
    }

    @Override
    void beforeSheet() {
        if (sections != null) sections.rememberProfile();
    }

    @Override
    void afterSheet() {
        if (!isFinishing() && !isDestroyed() && sections != null && dialog == null) {
            sections.returnToProfile();
            if (mailbox != null && dialog == null && HOME.equals(page)) mailbox.checkHome();
        }
    }

    @Override
    protected void onDestroy() {
        WidgetRefresh.detach(this);
        if (google != null) google.pause();
        if (homework != null) homework.close();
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
        else if (homework != null) homework.back();
        else if (TASKS.equals(page) && sections.daySelected) sections.allDates();
        else if (TASKS.equals(page) && sections.monthExpanded) sections.toggleMonth();
        else if (MAIL.equals(page) && mailbox.back()) return;
        else if (GRADES.equals(page) && grades.back()) return;
        else if (detail(page) && !parentPage.equals(page)) {
            page = parentPage;
            parentPage = HOME;
            filter = parentFilter;
            courseFilter = parentSubject;
            limit = Math.max(35, parentLimit);
            render(false);
            restoreY(parentY);
        } else if (!navigation.start().equals(page)) tab(navigation.start());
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
                            "Could not open this planner. Restore a backup from Profile.",
                            "無法開啟計畫，請從個人選單還原備份。"));
        }
    }

    void save() {
        if (localReadError) {
            toast(t("Restore a backup before saving changes.", "儲存變更前請先還原備份。"));
            return;
        }
        prefs.edit().putString(boardKey(), board.json(false)).apply();
        if (google != null) google.prepare();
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
                && homework == null
                && (MAIL.equals(page)
                        ? mailbox.canRefresh()
                        : sync.active() && !sync.busy() && !PROFILE.equals(page));
    }

    void pull() {
        if (MAIL.equals(page)) mailbox.refresh();
        else sync.refresh();
    }

    private boolean detail(String target) {
        return SINGLE.equals(target)
                || (!navigation.visible(target)
                        && (PROFILE.equals(target)
                                || NEWS.equals(target)
                                || GRADES.equals(target)));
    }

    private void restoreY(int y) {
        ScrollView target = scroll;
        if (y > 0)
            target.post(
                    () -> {
                        if (target == scroll) target.scrollTo(0, y);
                    });
    }

    void tab(String target) {
        if (target.equals(page)) {
            if (MAIL.equals(page) && mailbox.back()) return;
            if (GRADES.equals(page) && grades.back()) return;
            scroll.smoothScrollTo(0, 0);
            return;
        }
        if (!detail(page) && !MAIL.equals(page)) offsets.put(page, scroll.getScrollY());
        if (TASKS.equals(page)) {
            tasksTab = filter;
            subjectTab = courseFilter;
            taskLimit = limit;
        }
        if (TASKS.equals(target)) {
            page = target;
            filter = tasksTab;
            courseFilter = board.find(COURSES, subjectTab) == null ? "" : subjectTab;
            limit = taskLimit;
            render(false);
        } else go(target);
        if (!MAIL.equals(target)) restoreY(offsets.getOrDefault(target, 0));
    }

    void go(String target) {
        sections.forgetProfile();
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
        if (CALENDAR.equals(target) || TASKS.equals(target)) {
            page = TASKS;
            sections.resetCalendar(CALENDAR.equals(target));
        }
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
        if (homework != null) {
            redrawAfterHomework = true;
            return;
        }
        google.prepare();
        submissionSlots.clear();
        int y = keepScroll && scroll != null ? scroll.getScrollY() : 0;
        if (SINGLE.equals(page) && board.find(COURSES, courseId) == null) page = COURSES;
        mailbox.privacy(MAIL.equals(page));
        shell.removeAllViews();
        LinearLayout base = place(shell, column(), MATCH, MATCH, Gravity.CENTER, 0, 0);
        base.setBackgroundColor(bg(FAINT));
        FrameLayout head = add(base, new FrameLayout(this), MATCH, WRAP);
        head.setBackgroundColor(bg(WHITE));
        int max = width() > 820 ? 820 : MATCH;
        place(head, header(), max, WRAP, Gravity.CENTER, 0, 0);
        rule(base);
        sync.progress(base);
        if (MAIL.equals(page)) mailbox.progress(base);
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
            case MAIL:
                mailbox.draw();
                break;
            case MYNTU:
                pageTitle(
                        "myNTU",
                        tool("Settings", t("Customize", "自訂"), INK, 19, 40, myNtu::configure));
                myNtu.content(main);
                break;
            case PROFILE:
                pageTitle(navigation.name(PROFILE), null);
                sections.profileContent(main);
                break;
            case SINGLE:
                singleCourse();
                break;
            case NEWS:
                sections.news();
                break;
            case GRADES:
                grades.show();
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
        bottom.setBackgroundColor(bg(WHITE));
        place(bottom, navigation.bar(), max, WRAP, Gravity.CENTER, 0, 0);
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
        SpannableString title = new SpannableString(getString(R.string.app_name));
        title.setSpan(
                new ForegroundColorSpan(fg(BLUE)),
                4,
                title.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        word.setLetterSpacing(-0.04f);
        word.setText(title);
        fit(brand, word);
        if (demo && width() >= 353 && getResources().getConfiguration().fontScale <= 1.18f) {
            space(brand, 9);
            fit(brand, pill(t("Demo", "範例"), MUTED, FAINT));
        }
        hit(
                brand,
                t("Starting page", "啟動頁面") + " · " + navigation.name(navigation.start()),
                () -> tab(navigation.start()));
        brand.setOnLongClickListener(
                v -> {
                    navigation.all();
                    return true;
                });
        int n = width() < 350 ? 38 : 43;
        add(bar, tool("Search", t("Search", "搜尋"), 0xff374963, 20, n, sections::search), n, n);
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
        hit(avatar, navigation.name(PROFILE), sections::profile);
        return bar;
    }

    void pageTitle(String name, View right) {
        LinearLayout bar = add(main, row());
        if (detail(page) || GRADES.equals(page) && !courseFilter.isEmpty()) {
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
        HomeLayout layout = homeSettings.read();
        for (HomeLayout.Section item : layout.order) {
            if (layout.hidden.contains(item)) continue;
            switch (item) {
                case DATE:
                    homeDate(todayEvents, week);
                    break;
                case ACCOUNT:
                    campus.home();
                    break;
                case SHORTCUTS:
                    homeSettings.shortcuts(layout);
                    break;
                case MAIL:
                    mailbox.home(main, layout.mailRows);
                    break;
                case COURSES:
                    homeCourses();
                    break;
                case TASKS:
                    homeTasks(todo, layout.taskRows);
                    break;
                case SCHEDULE:
                    homeSchedule(todayEvents);
                    break;
                case POSTS:
                    homePosts();
                    break;
                case ACADEMIC:
                    academicCalendar.home();
                    break;
            }
        }
        add(main, linkButton(t("Customize Home", "自訂首頁"), homeSettings::show));
    }

    private void homeDate(List<JSONObject> todayEvents, int week) {
        LinearLayout stripHeader = add(main, row());
        LinearLayout dateBlock = fill(stripHeader, column());
        add(
                dateBlock,
                title(
                        date(today(), width() < 360 ? "EEE, MMM d" : "EEEE, MMM d", "M月d日 EEEE"),
                        21));
        int external = google.on(today()).size();
        if (connected || demo || board.size() > 0 || external > 0) {
            int n = todayEvents.size() + external;
            boolean classes = n > 0 && external == 0;
            for (JSONObject event : todayEvents)
                if (str(event, "courseId").isEmpty()) classes = false;
            String eventsToday =
                    classes
                            ? t(n == 1 ? "class" : "classes", "堂課")
                            : t(n == 1 ? "event" : "events", "個行程");
            space(dateBlock, 4);
            add(
                    dateBlock,
                    text(
                            t(
                                    n
                                            + " "
                                            + eventsToday
                                            + " today · "
                                            + week
                                            + " due within 7 days",
                                    "今天 " + n + " " + eventsToday + " · 7 天內 " + week + " 項到期"),
                            12.5f,
                            560,
                            MUTED));
        }
        dateBlock.setMinimumHeight(dp(42));
        dateBlock.setGravity(Gravity.CENTER_VERTICAL);
        hit(dateBlock, null, () -> go(CALENDAR));
        myNtu.home(stripHeader);
        space(main, 9);
    }

    private void homeCourses() {
        int w = contentWidth() - 2 * gutter();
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
    }

    private void homeTasks(List<JSONObject> todo, int maxRows) {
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
            taskList(main, todo, Math.min(maxRows, todo.size()));
            if (todo.size() > maxRows)
                add(main, linkButton(t("View all tasks", "查看全部待辦"), () -> go(TASKS)));
        }
        space(main, 15);
    }

    private void homeSchedule(List<JSONObject> todayEvents) {
        section(
                main,
                t("Today’s schedule", "今日行程"),
                linkButton(t("Calendar", "行事曆"), () -> go(CALENDAR)));
        if (todayEvents.isEmpty() && google.on(today()).isEmpty())
            add(main, note(t("No events scheduled today.", "今天沒有安排行程。")));
        else eventList(main, todayEvents, today(), Math.min(todayEvents.size(), 7));
        google.daily(today(), true);
        space(main, 15);
    }

    private void homePosts() {
        if (board.size(NEWS) > 0) {
            section(
                    main,
                    t("Announcements", "公告"),
                    linkButton(t("View all", "查看全部"), () -> go(NEWS)));
            sections.posts(main, board.rows(NEWS, null), 3);
            space(main, 15);
        }
    }

    View courseCard(LinearLayout parent, JSONObject c, int width) {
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
        // Give long names a second line while keeping the grid's drag targets aligned.
        int lines = COURSES.equals(page) ? 2 : 1;
        TextView name = add(content, truncate(text(label(c), 15.5f, 750, INK), lines));
        name.setMinLines(lines);
        name.setGravity(Gravity.CENTER_VERTICAL);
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
        return add(parent, card, width, WRAP);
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
        List<JSONObject> all = board.courseCards();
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
        CourseGrid grid = new CourseGrid(this, all);
        if (all.size() > 1) {
            LinearLayout hint = add(main, row());
            hint.setMinimumHeight(dp(40));
            fill(hint, text(t("Hold and drag to reorder", "長按並拖曳以調整順序"), 13, 520, MUTED));
            if (board.customCourseOrder())
                fit(
                        hint,
                        linkButton(
                                t("Reset order", "重設順序"),
                                () -> {
                                    board.resetCourseOrder();
                                    changed();
                                }));
            space(main, 12);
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
            grid.bind(row, courseCard(row, all.get(i), cell));
        }
        loadMore(all.size());
    }

    void courseTab(String group) {
        filter = group;
        limit = 35;
        render(false);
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
        CourseActivity.links(this, c);
        space(main, 16);
        String selectedKey =
                NEWS.equals(filter) || GRADES.equals(filter) || EVENTS.equals(filter)
                        ? filter
                        : TASKS;
        LinearLayout picker = add(main, round(pad(row(), 3, 3), 0xffe7edf6, 13, 0));
        List<String> groups = Navigation.COURSE_TABS;
        String[] names = {t("Tasks", "待辦"), t("News", "公告"), t("Grades", "成績"), t("Dates", "行程")};
        for (int i = 0; i < groups.size(); i++) {
            String group = groups.get(i);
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
            fill(picker, hit(button, names[i], () -> courseTab(group)));
        }
        space(main, 13);
        List<JSONObject> items = board.rows(selectedKey, courseId);
        int n = Math.min(items.size(), limit);
        if (GRADES.equals(selectedKey)) {
            section(
                    main,
                    t("Grades", "成績"),
                    plus(t("Add grade", "新增成績"), () -> edit.grade(null, courseId)));
            grades.course(c, items);
        } else if (NEWS.equals(selectedKey)) {
            section(main, t("Announcements", "公告"), null);
            if (n == 0) add(main, note(t("No announcements yet.", "目前沒有公告。")));
            else sections.posts(main, items, n);
        } else if (EVENTS.equals(selectedKey)) {
            courseDates.show(c, items, n);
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
                track.setProgressTintList(android.content.res.ColorStateList.valueOf(fg(color(c))));
                space(main, 12);
                taskList(main, items, n);
            }
        }
        loadMore(items.size());
    }

    private boolean taskSort(LinearLayout controls) {
        String preference = "taskLatestFirst." + (sections.daySelected ? "day" : filter);
        boolean latest =
                prefs.getBoolean(
                        preference,
                        !sections.daySelected
                                && (filter.equals("past")
                                        || filter.equals("late")
                                        || filter.equals("done")));
        String label = latest ? t("Latest first", "由晚到早") : t("Earliest first", "由早到晚");
        LinearLayout sort = round(pad(row(), 11, 8), LIGHT, 12, 0);
        sort.setMinimumHeight(dp(40));
        sort.setGravity(Gravity.CENTER);
        add(sort, icon(latest ? "ArrowDown" : "ArrowUp", BLUE), 16, 16);
        space(sort, 5);
        fit(sort, text(label, 13, 670, BLUE));
        String description =
                latest
                        ? t("Due time, latest first. Show earliest first", "截止時間由晚到早，點選改為由早到晚")
                        : t("Due time, earliest first. Show latest first", "截止時間由早到晚，點選改為由晚到早");
        hit(
                sort,
                description,
                () -> {
                    prefs.edit().putBoolean(preference, !latest).apply();
                    limit = 35;
                    render(false);
                });
        fit(controls, sort);
        return latest;
    }

    void tasks() {
        LinearLayout actions = row();
        LocalDate date = sections.daySelected ? selected : today();
        fit(
                actions,
                tool(
                        "Ellipsis",
                        t("Calendar files", "行事曆檔案"),
                        MUTED,
                        19,
                        40,
                        sections::calendarFiles));
        fit(
                actions,
                tool(
                        "CalendarPlus",
                        t("Add event", "新增行程"),
                        BLUE,
                        20,
                        44,
                        () -> edit.event(null, courseFilter, date)));
        fit(actions, plus(t("Add task", "新增待辦"), () -> edit.task(null, courseFilter, date)));
        pageTitle(t("Tasks", "待辦事項"), actions);
        sections.taskCalendar();
        if (sections.daySelected)
            section(
                    main,
                    date(selected, "EEE, MMM d", "M月d日 EEEE"),
                    linkButton(t("All dates", "全部日期"), sections::allDates));
        else {
            // Keep all six filters visible, including at larger system text sizes.
            float available =
                    (contentWidth() - 2 * gutter()) / getResources().getConfiguration().fontScale;
            int columns = available >= 570 ? 6 : available >= 270 ? 3 : 2;
            LinearLayout tabs = null;
            String[] keys = {"open", "soon", "past", "late", "done", "all"};
            String[] names = {
                t("To do", "待辦"),
                t("Next 7 days", "7 天內"),
                t("Past", "已截止"),
                t("Overdue", "已逾期"),
                t("Done", "已完成"),
                t("All", "全部")
            };
            for (int i = 0; i < keys.length; i++) {
                if (i % columns == 0) {
                    if (i > 0) space(main, 6);
                    tabs = add(main, row());
                } else space(tabs, 6);
                String value = keys[i];
                boolean active = value.equals(filter);
                TextView choice = pad(text(names[i], 13, 660, active ? WHITE : INK), 4, 8);
                choice.setGravity(Gravity.CENTER);
                choice.setMinHeight(dp(40));
                round(choice, active ? BLUE : WHITE, 19, active ? 0 : LINE);
                choice.setSelected(active);
                fill(
                        tabs,
                        hit(
                                choice,
                                null,
                                () -> {
                                    filter = value;
                                    limit = 35;
                                    render(false);
                                }));
            }
            space(main, 10);
        }
        JSONObject c = board.find(COURSES, courseFilter);
        boolean narrow = width() < 330 || getResources().getConfiguration().fontScale > 1.3f;
        LinearLayout controls = add(main, narrow ? column() : row());
        LinearLayout select = pad(row(), 10, 11);
        add(select, icon("BookOpen", MUTED), 16, 16);
        space(select, 8);
        fill(
                select,
                truncate(
                        text(c == null ? t("All courses", "所有課程") : label(c), 13.5f, 620, MUTED),
                        1));
        add(select, icon("ChevronDown", MUTED), 16, 16);
        hit(
                select,
                null,
                () -> {
                    LinearLayout choose = sheet(t("Filter by course", "依課程篩選"));
                    menu(choose, "BookOpen", t("All courses", "所有課程"), () -> selectCourse(""));
                    for (JSONObject o : board.rows(COURSES, null))
                        menu(choose, "BookMarked", label(o), () -> selectCourse(str(o, "id")));
                });
        if (narrow) add(controls, select);
        else fill(controls, select);
        boolean latest = taskSort(controls);
        space(main, 7);
        if (sections.daySelected) {
            sections.dayList(latest);
            return;
        }
        List<JSONObject> list = board.tasks(filter, courseFilter, time, latest);
        if (revealTask != null && list.indexOf(revealTask) >= limit) {
            list.remove(revealTask);
            list.add(0, revealTask);
        }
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

    void expandTask(JSONObject task, Intent request) {
        closeSheet();
        String id = str(task, "id");
        if (!submissionSlots.containsKey(id)) {
            // Search and widget targets may be beyond the first page or hidden by a filter.
            filter = task.optBoolean("done") ? "done" : "open";
            courseFilter = "";
            page = TASKS;
            sections.resetCalendar(false);
            limit = 35;
            revealTask = task;
            render(false);
            revealTask = null;
        }
        LinearLayout slot = submissionSlots.get(id);
        if (slot == null) return;
        View anchor = (View) slot.getTag();
        if (homework != null) {
            if (homework.anchoredTo(anchor)) homework.back();
            return;
        }
        CourseDemo example = null;
        if (demo) {
            example = new CourseDemo(zh, request.getStringExtra("title"), null, null, true);
            example.task(request);
        }
        homework = new HomeworkView(this, request, example, slot, anchor, scroll);
        homework.start();
        // Search and the launcher can target a row outside the viewport. Never move a visible row.
        if (!anchor.getLocalVisibleRect(new android.graphics.Rect())) {
            ScrollView list = scroll;
            list.post(
                    () -> {
                        if (list != scroll
                                || homework == null
                                || !homework.anchoredTo(anchor)
                                || !anchor.isAttachedToWindow()) return;
                        android.graphics.Rect bounds = new android.graphics.Rect();
                        anchor.getDrawingRect(bounds);
                        list.offsetDescendantRectToMyCoords(anchor, bounds);
                        list.scrollTo(0, Math.max(0, bounds.centerY() - list.getHeight() / 2));
                    });
        }
    }

    void closeHomework() {
        if (homework == null) return;
        homework.close();
        homework = null;
        if (redrawAfterHomework) {
            redrawAfterHomework = false;
            render(true);
        }
    }

    void submitted(Intent request) {
        if (request.getBooleanExtra("demo", false)
                || !sync.active()
                || localReadError
                || !prefs.getString("coolOwner", "").equals(request.getStringExtra("owner")))
            return;
        String course = request.getStringExtra("course"), id = request.getStringExtra("assignment");
        for (JSONObject row : board.tables.get(TASKS).values()) {
            if (!id.equals(Homework.taskId(row, course)) || row.optBoolean("done")) continue;
            JSONObject c = board.course(row);
            if (c != null && course.equals(CourseApi.courseId(c))) {
                put(row, "done", true);
                redrawAfterHomework = true;
            }
        }
        if (redrawAfterHomework) save();
    }

    void renewHomework() {
        Intent sign =
                CampusActivity.intent(this, CampusUrls.SSO, zh, 0, false)
                        .putExtra("loginOnly", true);
        String slot = sync.saved.slot();
        if (!slot.isEmpty()) sign.putExtra("coolSlot", slot);
        startActivityForResult(sign, RENEW_HOMEWORK);
    }

    void homeworkFile(LinearLayout group, Intent task, CourseApi.Entry file) {
        Runnable locked = () -> toast(t("This material is locked in COOL.", "此項目尚未在 COOL 開放。"));
        if (file.locked) {
            courseFileRow(group, file, locked, locked);
            return;
        }
        Intent open = new Intent(task);
        open.removeExtra("assignment");
        open.removeExtra("plannerDue");
        open.putExtra("workFile", file.id)
                .putExtra("workName", file.name)
                .putExtra("workMime", file.mime)
                .putExtra("workSize", file.size)
                .putExtra("workSource", file.assignment)
                .putExtra("workAttempt", file.attempt);
        courseFileRow(
                group,
                file,
                () -> campus.course(open),
                () -> campus.course(new Intent(open).putExtra("download", true)));
    }

    void taskList(LinearLayout parent, List<JSONObject> items, int n) {
        if (n < 1) return;
        LinearLayout box = add(parent, pad(card(), 1, 1));
        for (int i = 0; i < n; i++) {
            if (i > 0) rule(box);
            JSONObject task = items.get(i), course = board.course(task);
            boolean done = task.optBoolean("done");
            boolean assignment = CourseActivity.linked(this, task);
            boolean dates = TASKS.equals(page);
            LinearLayout r = add(box, pad(row(), 3, 3, assignment || dates ? 2 : 14, 3));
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
            if (assignment) {
                LinearLayout head = add(info, row());
                fill(head, text);
                space(head, 5);
                add(head, icon("ChevronDown", BLUE), 16, 16).setId(R.id.submission_chevron);
                LinearLayout slot = add(box, column());
                slot.setTag(info);
                submissionSlots.put(str(task, "id"), slot);
            } else add(info, text);
            if (course != null) {
                space(info, 5);
                LinearLayout meta = add(info, row());
                add(meta, round(new View(this), color(course), 4, 0), 7, 7);
                space(meta, 7);
                fill(meta, truncate(text(label(course), 12.3f, 510, MUTED), 1));
            }
            String due = str(task, "due");
            boolean personal = task.has("sourceDue");
            if (!due.isEmpty() || dates || personal) {
                space(info, 5);
                LinearLayout bottom = add(info, row());
                int ink =
                        personal
                                ? 0xff924400
                                : done
                                        ? GREEN
                                        : !due.isEmpty()
                                                        && day(due).compareTo(today().toString())
                                                                <= 0
                                                ? RED
                                                : MUTED;
                add(
                        bottom,
                        icon(personal ? "CircleAlert" : done ? "CheckCircle2" : "Clock", ink),
                        13,
                        13);
                space(bottom, 5);
                fill(
                        bottom,
                        text(
                                (personal ? t("Personal · ", "自訂 · ") : "") + due(due),
                                12.4f,
                                550,
                                ink));
                if (personal) {
                    space(info, 4);
                    add(info, text(edit.originalDate(task), 12, 520, MUTED));
                }
            }
            hit(info, null, () -> edit.openTask(task));
            if (!assignment && !dates) continue;
            LinearLayout actions = fit(r, column());
            if (assignment)
                add(
                        actions,
                        tool(
                                "Pencil",
                                t("Notes and grades for ", "筆記與成績 · ") + label(task),
                                MUTED,
                                17,
                                46,
                                () -> edit.taskDetail(task)),
                        46,
                        44);
            if (dates) {
                String action =
                        due.isEmpty()
                                ? t("Set due date for ", "設定截止日期 · ")
                                : t("Change due date for ", "變更截止日期 · ");
                add(
                        actions,
                        tool(
                                due.isEmpty() ? "CalendarPlus" : "CalendarDays",
                                action + label(task),
                                due.isEmpty() || personal ? BLUE : MUTED,
                                17,
                                44,
                                () -> edit.deadline(task)),
                        46,
                        44);
            }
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
