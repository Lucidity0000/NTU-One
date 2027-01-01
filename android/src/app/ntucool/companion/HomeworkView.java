package app.ntucool.companion;

import static app.ntucool.companion.Design.*;

import android.app.Activity;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.webkit.CookieManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Native assignment detail, receipt and composer. Nothing here is saved into activity state. */
final class HomeworkView {
    static final int PICK = 7311;
    private static final int MINT = 0xffdef7f1, AMBER = 0xff934200, CREAM = 0xfffff1df;
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("yyyy-MM-dd  HH:mm", Locale.ROOT);
    final String id;
    private final String course, owner, courseName;
    private final Design a;
    final Intent request;
    private final View anchor;
    private final LinearLayout slot;
    private final ScrollView scroller;
    private final CourseDemo example;
    private final LinearLayout root, body;
    private final View reload;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<WorkFile> files = new ArrayList<>();
    private Homework.Page page;
    private Homework.Mode mode;
    private EditText editor;
    private String text = "", url = "", notice = "";
    private boolean editing, picking, confirmed, closed, mustCheck, showAll;
    private int older;
    private Job job;
    private TextView working;
    private ProgressBar progress;
    private View cancel;

    HomeworkView(
            Design parent,
            Intent request,
            CourseDemo example,
            LinearLayout slot,
            View anchor,
            ScrollView scroller) {
        a = parent;
        this.request = request;
        this.example = example;
        this.slot = slot;
        this.anchor = anchor;
        this.scroller = scroller;
        course = request.getStringExtra("course");
        owner = request.getStringExtra("owner");
        id = request.getStringExtra("assignment");
        courseName = request.getStringExtra("title");
        root = a.add(slot, a.column());
        root.setBackgroundColor(a.bg(FAINT));
        root.setSaveFromParentEnabled(false);
        if (anchor != null) {
            anchor.setSelected(true);
            View arrow = anchor.findViewById(R.id.submission_chevron);
            if (arrow != null) arrow.setRotation(180);
        }
        a.rule(root);
        LinearLayout top = a.add(root, a.pad(a.row(), 4, 1));
        LinearLayout collapse = a.fill(top, a.pad(a.row(), 8, 9));
        a.add(collapse, a.icon(anchor == null ? "ArrowLeft" : "ChevronUp", BLUE), 18, 18);
        a.space(collapse, 8);
        a.fill(collapse, a.text(t("Submission", "繳交作業"), 15, 710, INK));
        a.hit(
                collapse,
                anchor == null ? t("Back", "返回") : t("Collapse submission", "收起繳交區"),
                this::back);
        reload =
                a.add(
                        top,
                        a.tool(
                                "RefreshCw",
                                t("Check submission", "查看繳交狀態"),
                                BLUE,
                                18,
                                44,
                                this::start),
                        44,
                        44);
        body = a.add(root, a.pad(a.column(), 10, 0, 10, 12));
    }

    boolean anchoredTo(View view) {
        return anchor == view;
    }

    // A neighbouring task, sort button or tab must not detach a form with unsent work.
    boolean leaveFor(View tapped, Runnable next) {
        if (closed || !root.isShown() || a.dialog != null || anchor == null) return false;
        for (View v = tapped;
                v != null;
                v = v.getParent() instanceof View ? (View) v.getParent() : null) {
            if (v == root || v == anchor) return false;
            if (v == a.shell) {
                Runnable leave =
                        () -> {
                            if (closed) return;
                            // Collapsing a form above another visible assignment removes its
                            // height.
                            // Keep the newly tapped row under the student's finger through layout.
                            boolean switchRow =
                                    tapped.findViewById(R.id.submission_chevron) != null
                                            && tapped.getLocalVisibleRect(
                                                    new android.graphics.Rect());
                            int previous = switchRow ? windowY(tapped) : 0;
                            collapse();
                            next.run();
                            if (switchRow && a.homework != null && a.homework != this)
                                a.homework.keepPosition(previous);
                        };
                if (!confirmExit(leave)) leave.run();
                return true;
            }
        }
        return false;
    }

    private static int windowY(View view) {
        int[] point = new int[2];
        view.getLocationInWindow(point);
        return point[1];
    }

    private void keepPosition(int y) {
        if (anchor == null) return;
        root.getViewTreeObserver()
                .addOnPreDrawListener(
                        new android.view.ViewTreeObserver.OnPreDrawListener() {
                            @Override
                            public boolean onPreDraw() {
                                root.getViewTreeObserver().removeOnPreDrawListener(this);
                                if (!closed && anchor.isAttachedToWindow())
                                    scroller.scrollBy(0, windowY(anchor) - y);
                                return true;
                            }
                        });
    }

    private void focus(View target) {
        scroller.post(
                () -> {
                    if (closed || !target.isAttachedToWindow() || !scroller.isAttachedToWindow())
                        return;
                    android.graphics.Rect box = new android.graphics.Rect();
                    target.getDrawingRect(box);
                    scroller.offsetDescendantRectToMyCoords(target, box);
                    scroller.scrollTo(0, Math.max(0, box.top - a.dp(8)));
                });
    }

    private void focusTop() {
        // Inline content grows below the row. Only a standalone view owns its scroll position.
        if (anchor == null) focus(root);
    }

    private void collapse() {
        if (a instanceof CourseActivity) ((CourseActivity) a).closeHomework();
        else ((StudentActivity) a).closeHomework();
    }

    private void submitted() {
        if (a instanceof CourseActivity) ((CourseActivity) a).submitted(id);
        else ((StudentActivity) a).submitted(request);
    }

    private void expired() {
        if (a instanceof CourseActivity) ((CourseActivity) a).expired();
        else ((StudentActivity) a).renewHomework();
    }

    private void official() {
        if (a instanceof CourseActivity) ((CourseActivity) a).official(original());
        else ((StudentActivity) a).university(original().web);
    }

    private void fileRow(LinearLayout panel, CourseApi.Entry file) {
        if (a instanceof CourseActivity) ((CourseActivity) a).fileRow(panel, file);
        else ((StudentActivity) a).homeworkFile(panel, request, file);
    }

    private String t(String en, String zh) {
        return a.t(en, zh);
    }

    CourseApi.Entry original() {
        return new CourseApi.Entry(
                CourseApi.Kind.ASSIGNMENT,
                id,
                courseName,
                CampusUrls.COOL + Homework.root(course, id));
    }

    void visible(boolean show) {
        root.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void remember() {
        if (editor == null) return;
        if (mode == Homework.Mode.TEXT) text = editor.getText().toString();
        else url = editor.getText().toString();
    }

    private boolean dirty() {
        remember();
        return !files.isEmpty() || !text.trim().isEmpty() || !url.trim().isEmpty();
    }

    private void discard() {
        editor = null;
        text = url = "";
        for (WorkFile file : files) file.close();
        files.clear();
    }

    boolean confirmExit(Runnable leave) {
        if (job != null && job.sending) {
            a.toast(t("Wait for COOL to confirm this attempt.", "請稍候，正在確認繳交結果。"));
            return true;
        }
        if (!dirty()) return false;
        a.confirm(
                t("Discard this draft?", "捨棄這份草稿？"),
                t(
                        "Leaving clears the text and files selected here. Submitted work stays in"
                                + " COOL.",
                        "離開後會清除在此填寫的內容與所選檔案，已繳交的作業仍會保留在 COOL。"),
                t("Discard draft", "捨棄草稿"),
                true,
                () -> {
                    discard();
                    leave.run();
                });
        return true;
    }

    void back() {
        if (job != null) {
            if (job.sending && !job.cancelBeforeSubmit()) {
                a.toast(t("Checking that COOL received your work…", "正在確認 COOL 是否已收到作業…"));
                return;
            }
            if (job.sending || job.selecting) {
                stopJob();
                notice = t("Cancelled. No new attempt was submitted.", "已取消，未繳交新的作答。");
                render(true);
                return;
            }
            stopJob();
        }
        if (!confirmExit(this::collapse)) collapse();
        else if (job == null && working != null) render(false);
    }

    void close() {
        closed = true;
        stopJob();
        discard();
        if (anchor != null) {
            anchor.setSelected(false);
            View arrow = anchor.findViewById(R.id.submission_chevron);
            if (arrow != null) arrow.setRotation(0);
        }
        slot.removeView(root);
    }

    private final class Job {
        final boolean sending, selecting;
        volatile boolean posting, stopped;
        volatile CourseTransfer session;
        final HomeworkChannel channel = new HomeworkChannel();
        WorkPicker picker;
        Thread worker;
        long last;
        final Runnable timeout =
                () -> {
                    if (job != this) return;
                    stopJob();
                    if (posting) unknown();
                    else failure(new IOException());
                };

        Job(boolean sending, boolean selecting) {
            this.sending = sending;
            this.selecting = selecting;
        }

        // The Back button and the final write race on different threads. Exactly one
        // may win. Once the write starts we can only check the result.
        synchronized boolean cancelBeforeSubmit() {
            if (posting) return false;
            stopped = true;
            return true;
        }

        private synchronized void beginSubmit() {
            if (stopped) throw new java.util.concurrent.CancellationException();
            posting = true;
        }

        void progress(int n, long total) {
            if (total == -1) beginSubmit();
            long now = System.nanoTime();
            if (total > 0 && n < total && now - last < 250_000_000L) return;
            last = now;
            ui.post(
                    () -> {
                        if (job != this) return;
                        if (total < 0) {
                            progress.setIndeterminate(true);
                            cancel.setVisibility(View.GONE);
                            working.setText(
                                    total == -1
                                            ? t("Submitting once…", "正在繳交…")
                                            : t("Checking the recorded attempt…", "正在確認繳交紀錄…"));
                        } else if (total > 0) {
                            progress.setIndeterminate(false);
                            progress.setProgress((int) (1000L * n / total));
                            working.setText(
                                    t("Uploading", "正在上傳")
                                            + "  ·  "
                                            + CourseApi.bytes(n)
                                            + " / "
                                            + CourseApi.bytes(total));
                        }
                    });
        }
    }

    private void stopJob() {
        Job pending = job;
        if (pending == null) return;
        job = null;
        ui.removeCallbacks(pending.timeout);
        synchronized (pending) {
            pending.stopped = true;
        }
        pending.channel.cancel();
        if (pending.worker != null) pending.worker.interrupt();
        if (pending.picker != null) pending.picker.cancel();
        CourseTransfer session = pending.session;
        if (session != null) session.cancel();
    }

    private boolean finish(Job active) {
        if (closed || job != active || a.isFinishing() || a.isDestroyed()) return false;
        ui.removeCallbacks(active.timeout);
        job = null;
        return true;
    }

    void start() {
        if (job == null && !closed && !picking && a.dialog == null) run(null);
    }

    private void run(Homework.Draft draft) {
        if (job != null || closed) return;
        remember();
        Homework.Page reviewed = page;
        Job active = job = new Job(draft != null, false);
        busy(
                draft == null
                        ? t("Checking submission…", "正在查看繳交紀錄…")
                        : t("Checking the assignment…", "正在確認作業要求…"));
        ui.postDelayed(active.timeout, active.sending ? 600000L : 55000L);
        active.worker =
                new Thread(
                        () -> {
                            try {
                                Homework.Page latest;
                                if (example == null && a instanceof StudentActivity) {
                                    latest =
                                            active.channel.request(
                                                    a,
                                                    owner,
                                                    course,
                                                    id,
                                                    a.zh,
                                                    reviewed,
                                                    draft,
                                                    active::progress);
                                } else {
                                    CoolApi.Transport source = example;
                                    if (source == null) {
                                        active.session =
                                                new CourseTransfer(
                                                        CookieManager.getInstance()::getCookie,
                                                        active.sending);
                                        if (active.stopped) return;
                                        source = new HomeworkHttp(active.session, course, id);
                                    }
                                    Homework api = new Homework(course, owner, id, a.zh, source);
                                    latest =
                                            draft == null
                                                    ? api.load()
                                                    : api.submit(reviewed, draft, active::progress);
                                    if (active.session != null) active.session.check();
                                }
                                ui.post(
                                        () -> {
                                            if (!finish(active)) return;
                                            boolean changed =
                                                    reviewed != null && !latest.matches(reviewed);
                                            if (mustCheck || changed) editing = false;
                                            page = latest;
                                            older = 0;
                                            confirmed = active.sending;
                                            notice =
                                                    mustCheck || changed && !confirmed
                                                            ? t(
                                                                    "Review the latest attempt"
                                                                        + " below before submitting"
                                                                        + " again.",
                                                                    "再次繳交前，請先核對下方最新的繳交紀錄。")
                                                            : "";
                                            mustCheck = false;
                                            if (confirmed) {
                                                discard();
                                                editing = false;
                                                submitted();
                                            }
                                            if (mode == null || !page.modes.contains(mode))
                                                mode =
                                                        page.modes.isEmpty()
                                                                ? null
                                                                : page.modes.iterator().next();
                                            render(false);
                                        });
                            } catch (Exception | LinkageError error) {
                                ui.post(
                                        () -> {
                                            if (!finish(active)) return;
                                            if (error instanceof Homework.Unconfirmed
                                                    || active.posting
                                                            && !(error instanceof CoolApi.SignIn
                                                                    || error instanceof CoolApi.Busy
                                                                    || error
                                                                            instanceof
                                                                            CoolApi.Denied))
                                                unknown();
                                            else failure(error);
                                        });
                            }
                        },
                        "COOL assignment");
        active.worker.start();
    }

    private void busy(String message) {
        editor = null;
        root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        reload.setVisibility(View.INVISIBLE);
        body.removeAllViews();
        focusTop();
        LinearLayout box = a.add(body, a.pad(a.card(), 17, 17));
        if (anchor == null) {
            a.add(box, a.title(page == null ? t("Assignment", "作業") : page.title, 18));
            a.space(box, 14);
        }
        progress = a.add(box, new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal));
        progress.setIndeterminate(true);
        progress.setMax(1000);
        a.space(box, 7);
        working = a.add(box, a.note(message));
        working.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        a.space(box, 10);
        cancel = a.add(box, a.linkButton(t("Cancel", "取消"), this::back));
    }

    private void unknown() {
        mustCheck = true;
        confirmed = false;
        errorCard(
                t("Submission unconfirmed", "尚未確認繳交結果"),
                t(
                        "COOL may have received this attempt. Check your submission before sending"
                                + " anything again.",
                        "COOL 可能已收到這次作業。請先查看繳交紀錄，避免重複繳交。"),
                false,
                false);
    }

    private void failure(Throwable error) {
        boolean account = error instanceof CoolApi.AccountChanged;
        boolean expired = error instanceof CoolApi.SignIn;
        if (account) {
            discard();
            page = null;
        }
        String why;
        if (account) why = t("Sign back in with the original COOL account.", "請重新登入原本的 COOL 帳號。");
        else if (expired) why = t("Sign in to COOL again to continue.", "請重新登入 COOL 後繼續。");
        else if (error instanceof Homework.Changed)
            why =
                    t(
                            "The assignment or attempt changed. Check the latest version before"
                                    + " submitting.",
                            "作業要求或繳交紀錄有變動，請先查看最新資訊。");
        else if (error instanceof CourseTransfer.Unsupported)
            why =
                    t(
                            "This storage provider requires the official COOL page. No attempt was"
                                    + " submitted.",
                            "此儲存服務需至 COOL 原始頁面使用，尚未繳交作業。");
        else if (error instanceof CoolApi.Denied)
            why =
                    t(
                            "COOL declined the request. Check your permissions, file types and"
                                    + " deadline.",
                            "COOL 拒絕請求，請確認權限、檔案格式和截止時間。");
        else if (error instanceof CoolApi.Busy)
            why = t("COOL is busy. Check again shortly.", "COOL 忙碌中，請稍後再試。");
        else
            why =
                    t(
                            "Check your connection and try again. No work will be resent"
                                    + " automatically.",
                            "請確認網路連線後再試，不會自動重新繳交。");
        errorCard(
                mustCheck
                        ? t("Submission unconfirmed", "尚未確認繳交結果")
                        : t("Couldn’t complete the request", "無法完成請求"),
                why,
                account,
                expired);
    }

    private void errorCard(String heading, String why, boolean account, boolean expired) {
        working = null;
        reload.setVisibility(View.VISIBLE);
        body.removeAllViews();
        focusTop();
        LinearLayout box = a.add(body, a.pad(a.card(), 17, 17));
        a.add(box, a.title(heading, 18));
        a.space(box, 10);
        a.add(box, a.note(why));
        a.space(box, 14);
        if (expired && !request.getBooleanExtra("retried", false)) {
            a.add(box, a.button(t("Sign in again", "重新登入"), true, this::expired));
            a.space(box, 7);
        }
        a.add(box, a.button(t("Check submission", "查看繳交狀態"), !expired, this::start));
        if (!account) originalLink(box);
    }

    private void originalLink(LinearLayout target) {
        if (example == null) {
            a.space(target, 8);
            a.add(
                    target,
                    a.linkButton(t("Open assignment in COOL", "在 COOL 開啟作業"), this::official));
        }
    }

    private String date(Instant instant) {
        return instant == null ? "" : DATE.format(instant.atZone(Board.TAIPEI));
    }

    private String attempts() {
        if (page.limit < 0) return t("Unlimited attempts", "不限繳交次數");
        int left = Math.max(0, page.limit - page.current.number);
        return t(left == 1 ? "1 attempt left" : left + " attempts left", "還可繳交 " + left + " 次");
    }

    private void banner(String message, boolean ok) {
        TextView note =
                a.add(
                        body,
                        a.round(
                                a.pad(a.text(message, 14, 640, ok ? GREEN : AMBER), 13, 11),
                                ok ? MINT : CREAM,
                                12,
                                0));
        note.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        a.space(body, 14);
    }

    private void deadlines(LinearLayout parent) {
        String personal = request.getStringExtra("plannerDue");
        if (page.due == null && personal == null) return;
        a.space(parent, 6);
        String due =
                page.due == null
                        ? t("No deadline listed", "未設定截止日期")
                        : date(page.due) + t("  ·  Taipei", "  ·  台北時間");
        a.add(
                parent,
                a.note(
                        (personal == null
                                        ? t("Due ", "繳交期限 ")
                                        : t("COOL deadline · ", "COOL 期限 · "))
                                + due));
        if (personal != null) {
            String mine =
                    personal.isEmpty() ? t("No due date", "無截止日期") : personal.replace('T', ' ');
            warning(
                    parent,
                    t("Personal · ", "自訂 · ")
                            + mine
                            + t(
                                    "\nYour planner date doesn’t change COOL’s deadline.",
                                    "\n自訂日期不會變更 COOL 的繳交期限。"));
        }
    }

    private void render(boolean focusDraft) {
        working = null;
        editor = null;
        reload.setVisibility(View.VISIBLE);
        body.removeAllViews();
        if (example != null && !confirmed)
            banner(t("Practice only. Nothing is sent to NTU.", "離線練習，不會傳送至臺大。"), true);
        if (confirmed)
            banner(
                    example == null
                            ? t("Submission confirmed by COOL", "COOL 已確認收到作業")
                            : t(
                                    "Practice recorded for this visit. Nothing sent to NTU.",
                                    "已記錄本次練習，未傳送至臺大。離開後將清除"),
                    true);
        if (!notice.isEmpty()) banner(notice, false);
        if (anchor == null) a.add(body, a.title(page.title, 20));
        deadlines(body);
        if (page.lock != null) {
            a.space(body, 4);
            a.add(body, a.note(t("Closes ", "停止收件 ") + date(page.lock)));
        }
        a.space(body, 15);
        receipt(page.current, true);
        if (page.current.submitted() && !page.previous.isEmpty()) {
            int shown = Math.min(older, page.previous.size());
            for (int i = 0; i < shown; i++) {
                a.space(body, 9);
                receipt(page.previous.get(i), false);
            }
            boolean expanded = shown == page.previous.size();
            a.add(
                    body,
                    a.linkButton(
                            expanded
                                    ? t("Hide earlier attempts", "收起歷次繳交紀錄")
                                    : t("Earlier attempts", "歷次繳交紀錄")
                                            + "  ·  "
                                            + (page.previous.size() - shown),
                            () -> {
                                remember();
                                older = expanded ? 0 : older + 3;
                                render(false);
                            }));
        }
        if (page.historyUnavailable)
            a.add(body, a.note(t("Some earlier attempts are unavailable.", "部分歷史紀錄無法取得。")));
        CourseApi.Result info = page.instructions;
        if (!info.text.isEmpty() || !info.items.isEmpty()) {
            a.space(body, 17);
            a.add(body, a.title(t("Instructions", "作業說明"), 17));
            if (!info.text.isEmpty()) {
                a.space(body, 7);
                TextView copy = a.add(body, a.text(info.text, 15, 480, INK));
                copy.setLineSpacing(a.dp(3), 1.08f);
                copy.setTextIsSelectable(true);
                if (info.text.length() > 380 || info.text.split("\n").length > 5) {
                    if (!showAll) a.truncate(copy, 5);
                    a.add(
                            body,
                            a.linkButton(
                                    showAll
                                            ? t("Show less", "收起")
                                            : t("Show full instructions", "展開作業說明"),
                                    () -> {
                                        remember();
                                        showAll = !showAll;
                                        render(false);
                                    }));
                }
            }
            if (!info.items.isEmpty()) {
                a.space(body, 10);
                LinearLayout resources = a.add(body, a.card());
                for (CourseApi.Entry e : info.items) fileRow(resources, e);
            }
        }
        a.space(body, 18);
        LinearLayout action = a.add(body, a.column());
        Homework.Reason reason = page.reason();
        if (reason == Homework.Reason.READY) {
            if (page.current.submitted() && !editing) {
                a.add(
                        action,
                        a.button(
                                example == null
                                        ? t("Start another attempt", "再次繳交作業")
                                        : t("Try another attempt", "再練習一次"),
                                true,
                                () -> {
                                    editing = true;
                                    confirmed = false;
                                    notice = "";
                                    render(true);
                                }));
                a.space(action, 7);
                a.add(action, a.note(attempts())).setGravity(Gravity.CENTER);
            } else composer(action);
        } else {
            String line;
            switch (reason) {
                case ATTEMPTS:
                    line = t("No attempts left.", "已達繳交次數上限。");
                    break;
                case EXCUSED:
                    line = t("You are excused from this assignment.", "你已獲准免交此作業。");
                    break;
                case CLOSED:
                    line =
                            page.unlock != null && page.unlock.isAfter(Instant.now())
                                    ? t("Opens ", "開放繳交 ") + date(page.unlock)
                                    : t("COOL has closed submissions.", "COOL 目前未開放繳交。");
                    break;
                case SPECIAL:
                    line =
                            t(
                                    "Use the official COOL page for this assignment’s submission"
                                            + " steps.",
                                    "此作業有專屬繳交流程，請在 COOL 原始頁面完成。");
                    break;
                default:
                    line = t("COOL isn’t accepting another submission here.", "COOL 目前無法在此接受新的繳交。");
                    break;
            }
            a.add(action, a.note(line));
        }
        originalLink(body);
        if (focusDraft) focus(action);
        else focusTop();
    }

    private void receipt(Homework.Attempt entry, boolean latest) {
        LinearLayout panel = a.add(body, a.card());
        LinearLayout info = a.add(panel, a.pad(a.column(), 15, 14));
        boolean received = entry.submitted();
        LinearLayout title = a.add(info, a.row());
        if (received) {
            a.add(title, a.icon("CheckCircle2", GREEN), 18, 18);
            a.space(title, 8);
        }
        String label;
        if (received) label = latest ? t("Submitted", "已繳交") : t("Earlier submission", "先前繳交");
        else if (page.recordUnavailable) label = t("Submission record unavailable", "無法查看繳交紀錄");
        else if (page.excused) label = t("Excused", "免交");
        else if ("unsubmitted".equals(entry.state)) label = t("Not submitted", "尚未繳交");
        else label = t("No confirmed attempt", "查無已確認的繳交紀錄");
        a.fill(title, a.text(label, 16, 740, received ? GREEN : INK));
        if (received)
            a.fit(title, a.pill(t("Attempt ", "第 ") + entry.number + t("", " 次"), BLUE, LIGHT));
        if (!received) return;
        a.space(info, 7);
        a.add(
                info,
                a.text(
                        date(entry.when)
                                + t("  ·  Taipei", "  ·  台北時間")
                                + (entry.late ? t("  ·  Late", "  ·  遲交") : ""),
                        13,
                        560,
                        entry.late ? AMBER : MUTED));
        if (!entry.answer.isEmpty()) {
            a.space(info, 11);
            TextView answer = a.add(info, a.text(entry.answer, 15, 480, INK));
            answer.setTextIsSelectable(true);
            answer.setSaveEnabled(false);
        }
        if (!entry.files.isEmpty()) {
            a.space(info, 13);
            a.add(
                    info,
                    a.text(
                            t("Submitted files", "已繳交檔案") + "  ·  " + entry.files.size(),
                            13,
                            670,
                            MUTED));
            for (CourseApi.Entry file : entry.files) fileRow(panel, file);
        } else if (entry.answer.isEmpty()) {
            a.space(info, 9);
            a.add(info, a.note(t("COOL returned no files for this attempt.", "COOL 未提供此次繳交的檔案。")));
        }
    }

    private String label(Homework.Mode type) {
        switch (type) {
            case FILES:
                return t("Files", "檔案");
            case TEXT:
                return t("Text", "文字");
            default:
                return t("Link", "網址");
        }
    }

    private void composer(LinearLayout target) {
        LinearLayout box = a.add(target, a.pad(a.card(), 15, 15));
        a.add(
                box,
                a.title(
                        page.current.submitted()
                                ? t("New attempt", "再次繳交")
                                : t("Your work", "我的作業"),
                        18));
        a.space(box, 5);
        a.add(box, a.note(attempts()));
        if (!page.group.isEmpty()) {
            a.space(box, 8);
            a.add(
                    box,
                    a.text(
                            t(
                                    "Group assignment. This may submit for everyone in your group.",
                                    "小組作業，這次繳交可能代表全組成員。"),
                            14,
                            620,
                            AMBER));
        }
        if (page.modes.size() > 1) {
            a.space(box, 14);
            LinearLayout tabs = a.add(box, a.pad(a.round(a.row(), FAINT, 12, 0), 4, 4));
            for (Homework.Mode method : page.modes) {
                boolean on = method == mode;
                TextView tab =
                        a.fill(
                                tabs,
                                a.round(
                                        a.text(label(method), 14, 670, on ? WHITE : INK),
                                        on ? BLUE : FAINT,
                                        9,
                                        0));
                tab.setGravity(Gravity.CENTER);
                tab.setMinHeight(a.dp(44));
                tab.setSelected(on);
                a.hit(
                        tab,
                        label(method),
                        () -> {
                            if (method == mode) return;
                            remember();
                            mode = method;
                            notice = "";
                            render(true);
                        });
            }
        }
        a.space(box, 14);
        if (mode == Homework.Mode.FILES) {
            String allowed =
                    page.extensions.isEmpty()
                            ? ""
                            : t("Accepted files", "可繳交格式")
                                    + "  ·  "
                                    + String.join(", ", page.extensions).toUpperCase(Locale.ROOT)
                                    + "\n";
            String limits =
                    example != null
                            ? example.zip()
                                    ? t("Practice with the included ZIP.", "使用內建範例 ZIP 練習。")
                                    : t("Practice with the included PDF.", "使用內建範例 PDF 練習。")
                            : t(
                                    "Up to 10 files, 100 MiB each, 200 MiB total.",
                                    "最多 10 個檔案，每個 100 MiB，總計 200 MiB 以內。");
            a.add(box, a.note(allowed + limits));
            for (WorkFile file : files) {
                a.space(box, 9);
                LinearLayout line = a.add(box, a.pad(a.round(a.row(), FAINT, 10, 0), 11, 5, 0, 5));
                LinearLayout words = a.fill(line, a.column());
                a.add(words, a.text(file.name, 14, 670, INK));
                a.add(words, a.note(CourseApi.bytes(file.size)));
                a.add(
                        line,
                        a.tool(
                                "X",
                                t("Remove ", "移除 ") + file.name,
                                RED,
                                17,
                                44,
                                () -> {
                                    files.remove(file);
                                    file.close();
                                    notice = "";
                                    render(true);
                                }),
                        44,
                        44);
            }
            if (files.size() < (example == null ? WorkFile.MAX_FILES : 1)) {
                a.space(box, 12);
                a.add(
                        box,
                        a.button(
                                example != null
                                        ? example.zip()
                                                ? t("Use sample ZIP", "使用範例 ZIP")
                                                : t("Use sample PDF", "使用範例 PDF")
                                        : files.isEmpty()
                                                ? t("Choose files", "選擇檔案")
                                                : t("Add files", "新增檔案"),
                                false,
                                this::pick));
            }
            a.space(box, 12);
        } else {
            boolean writing = mode == Homework.Mode.TEXT;
            editor =
                    a.field(
                            box,
                            writing ? t("Text entry", "作答內容") : t("Website URL", "網站網址"),
                            writing ? text : url,
                            writing ? t("Write your answer", "輸入作答內容") : "https://",
                            writing,
                            writing ? 50000 : 2048);
            if (!writing)
                editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            editor.setSaveEnabled(false);
            editor.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
            editor.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        }
        a.add(box, a.button(t("Review submission", "檢查繳交內容"), true, this::review));
    }

    private void pick() {
        if (picking || closed || job != null || page == null || mode != Homework.Mode.FILES) return;
        picking = true;
        if (example != null) {
            picked(Activity.RESULT_OK, new Intent());
            return;
        }
        try {
            Intent open =
                    new Intent(Intent.ACTION_OPEN_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("*/*")
                            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            a.startActivityForResult(open, PICK);
        } catch (RuntimeException unavailable) {
            picking = false;
            a.toast(a.getString(R.string.no_picker));
        }
    }

    void picked(int result, Intent data) {
        if (!picking) return;
        picking = false;
        if (data == null || result != Activity.RESULT_OK || closed || job != null) return;
        Job active = job = new Job(false, true);
        active.picker = new WorkPicker(a);
        List<WorkFile> existing = new ArrayList<>(files);
        Homework.Page target = page;
        busy(t("Preparing selected files…", "正在準備所選檔案…"));
        ui.postDelayed(active.timeout, 120000);
        active.worker =
                new Thread(
                        () -> {
                            try {
                                List<WorkFile> selected =
                                        example != null
                                                ? Collections.singletonList(
                                                        active.picker.example(example))
                                                : active.picker.open(data, target, existing);
                                ui.post(
                                        () -> {
                                            if (!finish(active)) {
                                                for (WorkFile file : selected) file.close();
                                                return;
                                            }
                                            files.addAll(selected);
                                            notice = "";
                                            render(true);
                                        });
                            } catch (IOException | RuntimeException failure) {
                                ui.post(
                                        () -> {
                                            if (!finish(active)) return;
                                            render(true);
                                            a.toast(pickerError(failure));
                                        });
                            }
                        },
                        "Read selected homework files");
        active.worker.start();
    }

    private String pickerError(Exception failure) {
        if (failure instanceof WorkPicker.WrongType)
            return t("Check the filename and allowed extensions.", "請確認檔名及允許的副檔名。");
        if (failure instanceof WorkPicker.Duplicate)
            return t("Each file needs a different name.", "請使用不同的檔名。");
        if (failure instanceof CoolApi.TooLarge)
            return t("Check the file count and size limits.", "請確認檔案數量及大小限制。");
        return t(
                "Couldn’t read the selection. Choose accessible, nonempty files.",
                "無法讀取選取內容，請選擇可開啟且非空白的檔案。");
    }

    private void review() {
        if (job != null || closed || picking || mustCheck || a.dialog != null) return;
        remember();
        Homework.Draft draft =
                new Homework.Draft(
                        mode,
                        mode == Homework.Mode.FILES ? files : Collections.emptyList(),
                        mode == Homework.Mode.TEXT ? text : mode == Homework.Mode.URL ? url : "");
        if (!draft.valid(page)) {
            if (page.reason() != Homework.Reason.READY) {
                render(false);
                return;
            }
            if (mode == Homework.Mode.FILES)
                a.toast(t("Choose files allowed for this assignment.", "請選擇此作業允許的檔案。"));
            else
                editor.setError(
                        mode == Homework.Mode.TEXT
                                ? t("Enter an answer.", "請輸入作答內容。")
                                : t(
                                        "Enter a valid HTTP or HTTPS link.",
                                        "請輸入有效的 HTTP 或 HTTPS 網址。"));
            return;
        }
        LinearLayout panel = a.sheet(t("Review submission", "檢查繳交內容"));
        a.add(panel, a.text(courseName, 14, 680, BLUE));
        a.space(panel, 6);
        a.add(panel, a.title(page.title, 19));
        a.space(panel, 7);
        a.add(
                panel,
                a.note(
                        t("Attempt ", "第 ")
                                + (page.current.number + 1)
                                + t("", " 次")
                                + "  ·  "
                                + attempts()));
        deadlines(panel);
        if (example != null) a.add(panel, a.note(t("Offline practice only", "僅供離線練習")));
        else a.add(panel, a.note(t("COOL account ID ", "COOL 帳號 ID ") + owner));
        a.space(panel, 14);
        LinearLayout selection = a.add(panel, a.pad(a.round(a.column(), FAINT, 12, 0), 14, 13));
        if (draft.mode == Homework.Mode.FILES) {
            a.add(
                    selection,
                    a.text(
                            draft.files.size() == 1
                                    ? t("File to submit", "準備繳交的檔案")
                                    : t("Files to submit", "準備繳交的檔案")
                                            + "  ·  "
                                            + draft.files.size()
                                            + "  ·  "
                                            + CourseApi.bytes(draft.bytes()),
                            14,
                            700,
                            INK));
            for (WorkFile file : draft.files) {
                a.space(selection, 9);
                a.add(selection, a.text(file.name, 15, 640, INK));
                a.add(selection, a.note(CourseApi.bytes(file.size)));
            }
        } else {
            a.add(selection, a.text(label(mode), 14, 700, INK));
            a.space(selection, 6);
            TextView copy = a.add(selection, a.text(draft.answer, 15, 500, INK));
            copy.setTextIsSelectable(true);
            copy.setSaveEnabled(false);
        }
        if (page.current.submitted())
            warning(
                    panel,
                    t(
                            "This creates a new attempt. Earlier files are not added to it.",
                            "這會建立新的繳交紀錄，不會自動附上先前繳交的檔案。"));
        if (!page.group.isEmpty())
            warning(panel, t("This may submit for your whole group.", "這次繳交可能代表全組成員。"));
        if (page.due != null && Instant.now().isAfter(page.due))
            warning(
                    panel,
                    t("Past due. COOL may mark this attempt late.", "已過截止時間，COOL 可能會標示為遲交。"));
        if (page.limit - page.current.number == 1)
            warning(panel, t("This is your last available attempt.", "這是最後一次繳交機會。"));
        if (example == null && draft.mode == Homework.Mode.FILES) {
            a.space(panel, 11);
            a.add(
                    panel,
                    a.note(
                            t(
                                    "COOL may retain uploaded files even if submission is"
                                            + " interrupted.",
                                    "即使繳交中斷，COOL 仍可能保留已上傳的檔案。")));
        }
        a.space(panel, 18);
        TextView submit =
                a.add(
                        panel,
                        a.button(
                                example == null
                                        ? t("Submit to COOL", "確認繳交至 COOL")
                                        : t("Practice submission", "模擬繳交"),
                                true,
                                () -> {
                                    if (closed
                                            || job != null
                                            || a.dialog == null
                                            || !panel.isAttachedToWindow()
                                            || !panel.hasWindowFocus()) return;
                                    a.closeSheet();
                                    run(draft);
                                }));
        submit.setFilterTouchesWhenObscured(true);
        a.space(panel, 5);
        a.add(panel, a.linkButton(t("Back to editing", "返回編輯"), a::closeSheet));
    }

    private void warning(LinearLayout panel, String message) {
        a.space(panel, 10);
        a.add(panel, a.text(message, 14, 640, AMBER));
    }
}
