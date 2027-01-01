package app.ntucool.companion;

import static app.ntucool.companion.Board.str;
import static app.ntucool.companion.CourseApi.Kind.*;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.view.Gravity;
import android.view.View;
import android.webkit.CookieManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.window.OnBackInvokedDispatcher;

import app.ntucool.companion.CourseApi.Entry;
import app.ntucool.companion.CourseApi.Kind;
import app.ntucool.companion.CourseApi.Result;

import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Private, session-bound course reader. Only stable course identifiers enter this activity. */
public final class CourseActivity extends Design {
    private static final Kind[] TABS = {INFO, MODULES, FILES, DISCUSS};

    static boolean linked(StudentActivity a, JSONObject task) {
        JSONObject course = a.board.course(task);
        if (course == null) return false;
        if (a.demo) return CourseDemo.bundled(str(task, "id"));
        if (!a.sync.active() || !CoolApi.validId(a.prefs.getString("coolOwner", ""))) return false;
        String id = CourseApi.courseId(course);
        return CoolApi.validId(id) && !Homework.taskId(task, id).isEmpty();
    }

    static Intent assignment(StudentActivity a, JSONObject task) {
        if (!linked(a, task)) return null;
        JSONObject c = a.board.course(task);
        String course = a.demo ? "1" : CourseApi.courseId(c);
        Intent request =
                new Intent(a, CourseActivity.class)
                        .putExtra("course", course)
                        .putExtra("owner", a.demo ? "1" : a.prefs.getString("coolOwner", ""))
                        .putExtra("title", a.label(c))
                        .putExtra("assignment", a.demo ? "71" : Homework.taskId(task, course))
                        .putExtra("zh", a.zh)
                        .putExtra("demo", a.demo);
        if (task.has("sourceDue")) request.putExtra("plannerDue", str(task, "due"));
        if (a.demo) {
            request.putExtra("demoTask", str(task, "id"));
            request.putExtra("demoTitle", a.label(task));
            request.putExtra("demoBody", a.item(task, "body"));
            request.putExtra("demoDue", Board.originalDue(task));
        }
        return request;
    }

    static void links(StudentActivity a, JSONObject c) {
        String id = a.demo ? "1" : CourseApi.courseId(c);
        if (id.isEmpty()) return;
        String owner = a.demo ? "1" : a.sync.active() ? a.prefs.getString("coolOwner", "") : "";
        if (a.sync.active() && !CoolApi.validId(owner)) return;
        a.space(a.main, 14);
        LinearLayout controls = a.add(a.main, a.card());
        controls.setOrientation(LinearLayout.HORIZONTAL);
        Kind[] kinds = {INFO, MODULES, DISCUSS};
        String[] icons = {"BookOpen", "FolderOpen", "Reply"};
        String[] labels = {
            a.t("Course info", "課程資訊"), a.t("Content", "課程內容"), a.t("Discussions", "討論區")
        };
        for (int i = 0; i < kinds.length; i++) {
            Kind tab = kinds[i];
            LinearLayout item = a.fill(controls, a.pad(a.column(), 2, 13));
            item.setGravity(Gravity.CENTER);
            a.add(item, a.icon(icons[i], BLUE), 21, 21);
            a.space(item, 6);
            TextView label = a.add(item, a.text(labels[i], a.width() < 365 ? 12 : 13, 690, INK));
            label.setGravity(Gravity.CENTER);
            a.hit(
                    item,
                    labels[i],
                    () -> {
                        Intent request =
                                new Intent(a, CourseActivity.class)
                                        .putExtra("course", id)
                                        .putExtra("owner", owner)
                                        .putExtra("zh", a.zh)
                                        .putExtra("title", a.label(c))
                                        .putExtra("tab", tab.name())
                                        .putExtra("demo", a.demo)
                                        .putExtra("code", str(c, "code"))
                                        .putExtra("teacher", a.item(c, "teacher"));
                        a.campus.course(request);
                    });
        }
    }

    private static final class Visit {
        final Entry item;
        int offset, number = 1;
        Result data;
        boolean saved;

        Visit(Entry item) {
            this.item = item;
        }
    }

    private String course, owner, title;
    private CourseDemo sample;
    CourseCache cache;
    private LinearLayout tabs, body;
    private ScrollView scroll;
    private View layout;
    private Visit current;
    private final ArrayDeque<Visit> history = new ArrayDeque<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile CourseTransfer transfer;
    private volatile int generation;
    private CourseMedia media;
    private CourseDownload downloading;
    private MailAttachments documents;
    private final ArrayList<String> confirmed = new ArrayList<>();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent intent = getIntent();
        zh = intent.getBooleanExtra("zh", false);
        course = intent.getStringExtra("course");
        owner = intent.getStringExtra("owner");
        title = intent.getStringExtra("title");
        if (!CoolApi.validId(course)
                || owner == null
                || !owner.isEmpty() && !CoolApi.validId(owner)) {
            finish();
            return;
        }
        boolean demo = intent.getBooleanExtra("demo", false);
        if (!demo && CoolApi.validId(owner))
            cache = new CourseCache(getCacheDir(), owner, course, zh);
        if (demo) {
            sample =
                    new CourseDemo(
                            zh,
                            title,
                            intent.getStringExtra("code"),
                            intent.getStringExtra("teacher"),
                            intent.hasExtra("assignment"));
            if (intent.hasExtra("demoTask")) sample.task(intent);
        }
        setupWindow();
        if (Build.VERSION.SDK_INT >= 29)
            shell.setImportantForContentCapture(
                    View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        if (Build.VERSION.SDK_INT >= 33)
            getOnBackInvokedDispatcher()
                    .registerOnBackInvokedCallback(
                            OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
        String assignment = intent.getStringExtra("assignment");
        if (assignment != null) {
            if (!CoolApi.validId(assignment) || !CoolApi.validId(owner)) {
                finish();
                return;
            }
            // A direct session-renewal result has no previous module row to attach to.
            scroll = place(shell, new ScrollView(this), MATCH, MATCH, Gravity.CENTER, 0, 0);
            LinearLayout host = column();
            scroll.addView(host, new FrameLayout.LayoutParams(MATCH, WRAP));
            showHomework(assignment, host, null);
            return;
        }
        if (intent.hasExtra("workFile")) {
            openWorkFile(intent);
            return;
        }
        String file = intent.getStringExtra("previewFile");
        if (!demo && CoolApi.validId(file)) {
            // An in-app browser download. Fetch by validated IDs, never the originating URL.
            media = new CourseMedia(this, course, owner, null, new Entry(FILE, file, title, ""));
            media.start();
            return;
        }
        LinearLayout page = place(shell, column(), MATCH, MATCH, Gravity.CENTER, 0, 0);
        layout = page;
        LinearLayout top = add(page, pad(row(), 5, 4));
        add(top, tool("ArrowLeft", t("Back", "返回"), INK, 21, 46, this::back), 46, 46);
        LinearLayout context = fill(top, column());
        context.setGravity(Gravity.CENTER);
        fit(
                context,
                text(
                        demo ? t("DEMO  ·  SAMPLE COURSE", "範例  ·  課程預覽") : "NTU COOL",
                        11,
                        710,
                        BLUE));
        TextView heading = add(context, truncate(title(title, 17), 1));
        heading.setGravity(Gravity.CENTER);
        add(top, tool("RefreshCw", t("Refresh", "重新整理"), BLUE, 19, 46, this::load), 46, 46);
        tabs = add(page, pad(row(), gutter(), 5, gutter(), 10));
        rule(page);
        scroll = add(page, new ScrollView(this), MATCH, 0, 1);
        scroll.setFillViewport(true);
        scroll.setSaveEnabled(false);
        scroll.setBackgroundColor(bg(FAINT));
        int margin = Math.max(gutter(), (width() - 750) / 2);
        body = pad(column(), margin, 18, margin, 30);
        scroll.addView(body, new FrameLayout.LayoutParams(MATCH, WRAP));
        String tab = intent.getStringExtra("tab");
        select(
                "INFO".equals(tab)
                        ? INFO
                        : "DISCUSS".equals(tab) ? DISCUSS : "FILES".equals(tab) ? FILES : MODULES);
    }

    private String label(Kind tab) {
        switch (tab) {
            case INFO:
                return t("Info", "資訊");
            case MODULES:
                return t("Modules", "單元");
            case FILES:
                return t("Files", "檔案");
            default:
                return t("Discuss", "討論");
        }
    }

    private void select(Kind tab) {
        history.clear();
        tabs.removeAllViews();
        for (Kind k : TABS) {
            boolean checked = k == tab;
            TextView chip =
                    fill(
                            tabs,
                            round(
                                    pad(text(label(k), 13, 700, checked ? WHITE : INK), 2, 10),
                                    checked ? BLUE : WHITE,
                                    12,
                                    0));
            chip.setGravity(Gravity.CENTER);
            chip.setMinHeight(dp(42));
            chip.setSelected(checked);
            hit(chip, label(k), () -> select(k));
        }
        current = new Visit(new CourseApi(course, owner, zh, sample).home(tab));
        load();
    }

    private void abort() {
        ++generation;
        CourseTransfer stop = transfer;
        if (stop != null) stop.cancel();
        transfer = null;
    }

    private void load() {
        if (current == null) return;
        abort();
        int seq = generation;
        Visit page = current;
        int number = page.number;
        page.data = null;
        page.saved = false;
        body.removeAllViews();
        scroll.scrollTo(0, 0);
        LinearLayout loading = add(body, pad(row(), 5, 14));
        add(loading, new ProgressBar(this), 24, 24);
        space(loading, 12);
        fill(loading, note(t("Loading course…", "正在載入課程…")));
        worker.execute(
                () -> {
                    if (seq != generation) return;
                    Result stored = cache == null ? null : cache.read(page.item, number);
                    if (stored != null)
                        runOnUiThread(
                                () -> {
                                    if (!live(seq) || current != page || page.number != number)
                                        return;
                                    page.data = stored;
                                    page.saved = true;
                                    page.offset = 0;
                                    display();
                                });
                    try {
                        CourseTransfer token = null;
                        if (sample == null) {
                            token = new CourseTransfer(CookieManager.getInstance()::getCookie);
                            transfer = token;
                            if (seq != generation) {
                                token.cancel();
                                return;
                            }
                        }
                        CourseApi api =
                                new CourseApi(course, owner, zh, sample == null ? token : sample);
                        Result data = api.read(page.item, number);
                        if (token != null) token.check();
                        if (cache != null && generation == seq) cache.save(page.item, number, data);
                        runOnUiThread(
                                () -> {
                                    if (!live(seq) || current != page || page.number != number)
                                        return;
                                    owner = api.account;
                                    transfer = null;
                                    if (homework != null
                                            || media != null
                                            || downloading != null
                                            || dialog != null) return;
                                    page.offset = page.saved ? scroll.getScrollY() : 0;
                                    page.saved = false;
                                    page.data = data;
                                    display();
                                });
                    } catch (Exception | LinkageError e) {
                        boolean revoked =
                                e instanceof CoolApi.AccountChanged || e instanceof CoolApi.Denied;
                        if (revoked && cache != null) cache.revoke();
                        runOnUiThread(
                                () -> {
                                    if (!live(seq) || current != page || page.number != number)
                                        return;
                                    transfer = null;
                                    if (page.saved && !revoked) {
                                        if (e instanceof CoolApi.SignIn && homework == null)
                                            toast(
                                                    t(
                                                            "Saved copy. Sign in to refresh.",
                                                            "已開啟儲存的副本，請登入以更新。"));
                                        return;
                                    }
                                    if (revoked) {
                                        history.clear();
                                        if (homework != null
                                                || media != null
                                                || downloading != null) return;
                                    }
                                    error(e);
                                });
                    }
                });
    }

    private boolean live(int seq) {
        return seq == generation && !isDestroyed() && !isFinishing();
    }

    private void error(Throwable error) {
        if (error instanceof CoolApi.SignIn && expired()) return;
        body.removeAllViews();
        boolean different = error instanceof CoolApi.AccountChanged;
        if (different) history.clear();
        boolean denied = error instanceof CoolApi.Denied;
        String why =
                different
                        ? t(
                                "This session belongs to another account. Reconnect the original"
                                        + " account from Profile.",
                                "此工作階段屬於其他帳號，請至「個人選單」重新連結原帳號。")
                        : error instanceof CoolApi.SignIn
                                ? t(
                                        "Your COOL session expired. Sign in again to view this"
                                                + " course.",
                                        "COOL 登入已過期，請重新登入以查看課程。")
                                : denied
                                        ? t(
                                                "COOL hasn’t granted access to this material. It"
                                                        + " may be hidden or not yet released.",
                                                "COOL 尚未授權查看此項目，可能已隱藏或尚未開放。")
                                        : error instanceof CoolApi.Busy
                                                ? t(
                                                        "COOL is busy. Please try again shortly.",
                                                        "COOL 忙碌中，請稍後再試。")
                                                : error instanceof CoolApi.TooLarge
                                                        ? t(
                                                                "This page is too large for the"
                                                                        + " native reader.",
                                                                "此頁面太大，請在 COOL 開啟。")
                                                        : t(
                                                                "Check your connection and try"
                                                                        + " again.",
                                                                "請確認網路連線後再試一次。");
        LinearLayout panel = add(body, pad(card(), 18, 18));
        add(panel, title(t("Course unavailable", "暫時無法顯示課程"), 18));
        space(panel, 9);
        add(panel, note(why));
        space(panel, 18);
        add(panel, button(t("Try again", "再試一次"), true, this::load));
        if (!different && sample == null)
            add(panel, linkButton(t("Open in COOL", "在 COOL 開啟"), () -> official(current.item)));
    }

    boolean expired() {
        if (layout == null && homework == null
                || homework != null && media != null
                || sample != null
                || getIntent().getBooleanExtra("retried", false)) return false;
        if (homework != null && homework.confirmExit(this::expired)) return true;
        Intent expired = result().putExtra("courseExpired", true);
        if (homework != null) expired.putExtra("assignment", homework.id);
        setResult(Activity.RESULT_OK, expired);
        finish();
        return true;
    }

    private Intent result() {
        return new Intent()
                .putStringArrayListExtra("submittedAssignments", new ArrayList<>(confirmed));
    }

    void submitted(String id) {
        if (sample != null || confirmed.contains(id)) return;
        confirmed.add(id);
        setResult(Activity.RESULT_OK, result());
    }

    private void showHomework(String id, LinearLayout slot, View anchor) {
        if (homework != null) {
            if (homework.anchoredTo(anchor)) homework.back();
            return;
        }
        Intent info = new Intent(getIntent()).putExtra("assignment", id).putExtra("owner", owner);
        homework = new HomeworkView(this, info, sample, slot, anchor, scroll);
        homework.start();
    }

    // The planner only sends identifiers and display metadata. Re-resolve the selected
    // file against the active owner and attempt in the campus process before any transfer.
    private void openWorkFile(Intent request) {
        String file = request.getStringExtra("workFile");
        String source = request.getStringExtra("workSource");
        int attempt = request.getIntExtra("workAttempt", 0);
        if (!CoolApi.validId(file)
                || !CoolApi.validId(owner)
                || source == null
                || !source.isEmpty() && (!CoolApi.validId(source) || attempt < 1)) {
            finish();
            return;
        }
        Entry entry =
                new Entry(FILE, file, WorkFile.safeName(request.getStringExtra("workName")), "");
        entry.assignment = source;
        entry.attempt = attempt;
        entry.mime = WorkFile.mimeType(request.getStringExtra("workMime"));
        entry.size = request.getLongExtra("workSize", -1L);
        LinearLayout host = place(shell, column(), MATCH, MATCH, Gravity.CENTER, 0, 0);
        layout = host;
        LinearLayout top = add(host, pad(row(), 6, 4));
        add(top, tool("ArrowLeft", t("Back", "返回"), INK, 20, 46, this::back), 46, 46);
        fill(top, truncate(title(title, 17), 1));
        rule(host);
        fileRow(host, entry);
        if (request.getBooleanExtra("download", false)) download(entry);
        else open(entry);
    }

    void closeHomework() {
        homework.close();
        homework = null;
        if (layout == null) finish();
        else layout.setVisibility(View.VISIBLE);
    }

    void official(Entry target) {
        if (homework != null && !target.assignment.isEmpty()) target = homework.original();
        Entry selected = target;
        if (homework != null && homework.confirmExit(() -> visit(selected))) return;
        visit(selected);
    }

    private void visit(Entry target) {
        if (sample != null
                || !target.web.startsWith(CampusUrls.COOL + "courses/" + course + "/")
                || !"cool.ntu.edu.tw".equals(CampusUrls.host(target.web))) return;
        setResult(Activity.RESULT_OK, result().putExtra("courseUrl", target.web));
        finish();
    }

    private void open(Entry item) {
        if (item.locked) {
            toast(t("This material is locked in COOL.", "此項目尚未在 COOL 開放。"));
            return;
        }
        if (item.kind == WEB) {
            official(item);
            return;
        }
        if (item.kind == FILE) {
            if (!item.pdf() && !item.video()) {
                if (item.size > MailClient.MAX_MESSAGE) offerDownload(item);
                else transfer(item, true);
                return;
            }
            previewMedia(item);
            return;
        }
        current.offset = scroll.getScrollY();
        history.push(current);
        current = new Visit(item);
        load();
    }

    void previewMedia(Entry item) {
        if (layout != null) layout.setVisibility(View.GONE);
        else if (homework != null) homework.visible(false);
        media = new CourseMedia(this, course, owner, sample, item);
        media.start();
    }

    void offerDownload(Entry item) {
        LinearLayout sheet = sheet(t("Course file", "課程檔案"));
        add(sheet, title(item.name, 17));
        space(sheet, 7);
        add(sheet, note(CourseApi.join(item.sub, t("Download to view this file.", "請下載後開啟此檔案。"))));
        space(sheet, 15);
        add(
                sheet,
                button(
                        t("Download file", "下載檔案"),
                        true,
                        () -> {
                            closeSheet();
                            download(item);
                        }));
        if (sample == null)
            add(
                    sheet,
                    linkButton(
                            t("Open in COOL", "在 COOL 開啟"),
                            () -> {
                                closeSheet();
                                official(item);
                            }));
    }

    void documentPreview(MailClient.Attachment file) {
        if (documents == null) documents = new MailAttachments(this);
        documents.show(file);
    }

    void download(Entry item) {
        transfer(item, false);
    }

    private void transfer(Entry item, boolean preview) {
        if (downloading != null || item.locked || item.kind != FILE) return;
        downloading = new CourseDownload(this, item.name);
        downloading.start(item, course, owner, sample, preview);
    }

    void savePreview(ParcelFileDescriptor source, String name, String mime) {
        if (downloading != null || source == null) return;
        downloading = new CourseDownload(this, name);
        downloading.preview(source, name, mime);
    }

    void downloadFinished(CourseDownload item) {
        if (downloading == item) downloading = null;
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code == CourseDownload.SAVE && downloading != null) downloading.result(result, data);
        else if (code == HomeworkView.PICK && homework != null) homework.picked(result, data);
        else if (documents != null) documents.result(code, result, data);
    }

    void fileRow(LinearLayout group, Entry file) {
        courseFileRow(group, file, () -> open(file), () -> download(file));
    }

    private void back() {
        if (downloading != null) {
            downloading.back();
            return;
        }
        if (dialog != null) {
            closeSheet();
            return;
        }
        if (media != null) {
            if (media.exitFullscreen()) return;
            media.close();
            media = null;
            if (getIntent().hasExtra("workFile")) finish();
            else if (layout != null) layout.setVisibility(View.VISIBLE);
            else if (homework != null) homework.visible(true);
            else finish();
            return;
        }
        if (homework != null) {
            homework.back();
            return;
        }
        if (history.isEmpty()) {
            finish();
            return;
        }
        abort();
        current = history.pop();
        display();
    }

    void closeMedia() {
        if (media != null) back();
    }

    @Override
    public void onBackPressed() {
        back();
    }

    @Override
    protected void onPause() {
        if (media != null) media.pause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        abort();
        worker.shutdownNow();
        if (downloading != null) downloading.close();
        if (homework != null) homework.close();
        if (documents != null) documents.close();
        if (media != null) {
            media.close();
            media = null;
        }
        super.onDestroy();
    }

    private void display() {
        body.removeAllViews();
        Entry item = current.item;
        Result page = current.data;
        String heading;
        switch (item.kind) {
            case INFO:
                heading = t("Course information", "課程資訊");
                break;
            case MODULES:
                heading = t("Course modules", "課程單元");
                break;
            case FILES:
                heading = t("Course files", "課程檔案");
                break;
            case DISCUSS:
                heading = t("Discussions", "討論區");
                break;
            default:
                heading = page.title.isEmpty() ? item.name : page.title;
                break;
        }
        add(body, title(heading, 21));
        if (current.saved) {
            space(body, 5);
            add(
                    body,
                    note(t("Saved copy · Refresh for the latest version", "儲存的副本 · 重新整理以查看最新版本")));
        }
        if (!page.by.isEmpty()) {
            space(body, 6);
            add(body, note(page.by));
        }
        if (item.kind == INFO) {
            space(body, 14);
            LinearLayout panel = add(body, pad(card(), 15, 14));
            add(panel, title(page.title.isEmpty() ? title : page.title, 17));
            for (String[] field : page.details) {
                space(panel, 10);
                add(panel, text(field[0], 12, 650, MUTED));
                space(panel, 3);
                add(panel, text(field[1], 15, 600, INK));
            }
            space(body, 19);
            add(body, title(t("Syllabus", "課程大綱"), 17));
            if (page.text.isEmpty()) {
                space(body, 6);
                add(body, note(t("No syllabus text has been posted.", "尚未公布課程大綱。")));
            }
        }
        if (!page.text.isEmpty()) {
            space(body, 11);
            LinearLayout block = add(body, pad(card(), 16, 15));
            prose(block, page.text);
        }
        if (sample == null && (item.kind == TOPIC || item.kind == PAGE || item.kind == INFO)) {
            space(body, 12);
            String action =
                    page.embedded
                            ? t("View embedded media in COOL", "在 COOL 觀看內嵌影音")
                            : item.kind == TOPIC
                                    ? t("View thread and reply in COOL", "在 COOL 閱讀討論串並回覆")
                                    : item.kind == INFO
                                            ? t("Full syllabus in COOL", "在 COOL 查看完整大綱")
                                            : t("Open original page", "開啟原始頁面");
            add(body, button(action, page.embedded || item.kind == TOPIC, () -> official(item)));
        }
        if (!page.note.isEmpty()) {
            space(body, 12);
            add(body, note(page.note));
        }
        if ((item.kind == TOPIC || item.kind == PAGE) && !page.items.isEmpty()) space(body, 6);
        if (item.kind == DISCUSS && sample == null) {
            space(body, 5);
            add(
                    body,
                    linkButton(
                            t("Open discussions in COOL", "在 COOL 開啟討論區"), () -> official(item)));
        }
        if (page.items.isEmpty()
                && (item.kind == MODULES
                        || item.kind == MODULE
                        || item.kind == FILES
                        || item.kind == DISCUSS)) {
            space(body, 16);
            add(body, note(t("No items have been shared here.", "此處尚無已分享的項目。")));
        }
        showRows(page);
        if (page.more || current.number > 1) {
            space(body, 15);
            LinearLayout line = add(body, row());
            if (current.number > 1)
                fill(
                        line,
                        button(
                                t("Previous", "上一頁"),
                                false,
                                () -> {
                                    current.number--;
                                    load();
                                }));
            fit(line, pad(text(" " + current.number + " ", 14, 690, MUTED), 9, 8));
            if (page.more)
                fill(
                        line,
                        button(
                                t("Next", "下一頁"),
                                false,
                                () -> {
                                    current.number++;
                                    load();
                                }));
        }
        if (sample == null
                && (item.kind == MODULES
                        || item.kind == MODULE
                        || item.kind == FILES
                        || item.kind == TOPIC)) {
            space(body, 14);
            add(
                    body,
                    linkButton(
                            item.kind == TOPIC
                                    ? t("All replies in COOL", "在 COOL 檢視所有回覆")
                                    : t("Open in COOL", "在 COOL 開啟"),
                            () -> official(item)));
        }
        int offset = current.offset;
        scroll.post(() -> scroll.scrollTo(0, offset));
    }

    private void prose(LinearLayout parent, String content) {
        TextView view = add(parent, text(content, 15, 470, INK));
        view.setLineSpacing(dp(3), 1.12f);
        view.setTextIsSelectable(true);
        view.setSaveEnabled(false);
    }

    private void showRows(Result result) {
        LinearLayout group = null;
        boolean replies = false;
        for (Entry item : result.items) {
            if (item.kind == HEADING) {
                group = null;
                space(body, 16);
                add(body, title(item.name, 16));
                continue;
            }
            if (item.kind == REPLY) {
                if (!replies) {
                    space(body, 19);
                    add(body, title(t("Replies", "回覆"), 17));
                    replies = true;
                }
                space(body, 10);
                LinearLayout card = add(body, pad(card(), 15, 14));
                add(card, title(item.name, 15));
                if (!item.sub.isEmpty()) {
                    space(card, 3);
                    add(card, text(item.sub, 12, 500, MUTED));
                }
                if (!item.text.isEmpty()) {
                    space(card, 9);
                    prose(card, item.text);
                }
                if (item.count > 0 && sample == null) {
                    space(card, 8);
                    add(
                            card,
                            linkButton(
                                    t(
                                            item.count == 1
                                                    ? "1 nested reply in COOL"
                                                    : item.count + " nested replies in COOL",
                                            item.count + " 則回覆，至 COOL 查看"),
                                    () -> official(current.item)));
                }
                group = null;
                continue;
            }
            boolean topic = item.kind == TOPIC && current.item.kind == DISCUSS;
            if (group == null || topic) {
                space(body, 12);
                group = add(body, card());
            }
            if (item.kind == FILE) {
                fileRow(group, item);
                continue;
            }
            String detail = item.sub;
            String glyph;
            switch (item.kind) {
                case MODULE:
                    glyph = "FolderOpen";
                    break;
                case TOPIC:
                    glyph = "Reply";
                    break;
                case PAGE:
                    glyph = "BookOpen";
                    break;
                case ASSIGNMENT:
                    glyph = "ClipboardList";
                    break;
                default:
                    glyph = "ArrowUpRight";
                    break;
            }
            if (item.count >= 0) {
                String n =
                        item.kind == MODULE
                                ? t(
                                        item.count == 1 ? "1 item" : item.count + " items",
                                        item.count + " 個項目")
                                : t(
                                        item.count == 1 ? "1 reply" : item.count + " replies",
                                        item.count + " 則回覆");
                detail = CourseApi.join(detail, n);
            }
            if (item.unread) detail = CourseApi.join(t("Unread", "未讀"), detail);
            if (item.pinned) detail = CourseApi.join(t("Pinned", "置頂"), detail);
            if (item.locked) {
                glyph = "LockKeyhole";
                detail = CourseApi.join(t("Locked", "尚未開放"), detail);
            }
            if (item.kind == ASSIGNMENT && !item.locked) {
                if (group.getChildCount() > 0) rule(group);
                LinearLayout anchor = add(group, pad(row(), 14, 12));
                add(anchor, icon(glyph, BLUE), 20, 20);
                space(anchor, 12);
                LinearLayout label = fill(anchor, column());
                add(label, text(item.name, 15, 650, INK));
                if (!detail.isEmpty()) add(label, text(detail, 12, 520, MUTED));
                add(anchor, icon("ChevronDown", BLUE), 17, 17).setId(R.id.submission_chevron);
                LinearLayout slot = add(group, column());
                hit(anchor, null, () -> showHomework(item.id, slot, anchor));
            } else menu(group, glyph, item.name, detail, () -> open(item));
        }
    }
}
