package app.ntucool.companion;

import static app.ntucool.companion.Campus.*;
import static app.ntucool.companion.Design.*;
import static app.ntucool.companion.MailClient.Box;
import static app.ntucool.companion.StudentActivity.*;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import javax.mail.AuthenticationFailedException;

/** Native account chooser, encrypted mail login, inbox, reading and sending. */
final class Mailbox {
    private final StudentActivity a;
    private final SavedMail saved;
    private CheckBox remember;
    private boolean attempted, rememberOnSuccess;
    private volatile boolean foreground, shown;
    private volatile int attempt;
    // Shared login is an opt-in reference. Never copy it into the standalone Mail vault.
    private String sharedSlot = "", rejectedSlot = "", draftOwner = "";
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final List<MailClient.Letter> letters = new ArrayList<>();
    private final Map<String, String> opened = new HashMap<>();
    // Keys are the exact rows in the current list, never a server sequence number.
    private final LruCache<MailClient.Letter, MailClient.Body> bodies =
            new LruCache<MailClient.Letter, MailClient.Body>(4 * 1024 * 1024) {
                @Override
                protected int sizeOf(MailClient.Letter item, MailClient.Body content) {
                    return content.cacheBytes();
                }
            };
    private volatile MailClient.Letter priority;
    private boolean receiving;
    private MailClient connection;
    private MailClient.Letter current, draftSource;
    private final MailAttachments preview;
    final MailLinks links;
    private List<MailLink> destinations = Collections.emptyList();
    private final WebmailInbox server;
    private List<MailClient.Attachment> files = Collections.emptyList();
    private Box box = Box.INBOX;
    private boolean signedIn, busy, attached, clipped, loaded;
    private int total, inboxY, nextBefore;
    private LinearLayout signIn;
    private EditText username, password;
    private boolean signInZh;
    private String body = "", filter = "", message = "", operation = "";
    private String readParent = "";
    private CharSequence formatted = "";
    private boolean showFormatted;
    private String draftTo = "", draftSubject = "", draftBody = "", parent = "", replyKey = "";
    private boolean uncertain;
    private long pausedAt;
    private static final long TIMEOUT = ForegroundLogin.TIMEOUT_MS;
    private Dialog confirmation;
    private final Runnable expire = this::expire;

    Mailbox(StudentActivity student) {
        a = student;
        long now = System.currentTimeMillis();
        since = a.prefs.getLong(LAST_EXIT, 0);
        firstVisit = since <= 0 || since > now;
        if (firstVisit) since = now - 24 * 60 * 60 * 1000L;
        saved = new SavedMail(student);
        links = new MailLinks(student, this::composeAddress);
        preview = new MailAttachments(student, links);
        server = new WebmailInbox(a, this);
    }

    private String t(String en, String tw) {
        return a.t(en, tw);
    }

    private static final String LAST_EXIT = "mailHomeLastExit";
    private long since, nextHomeCheck;
    private volatile boolean homeOpen;
    private boolean firstVisit, homeFailed, abbreviated;
    private int homeY;
    private MailClient.Batch headlines;
    private LinearLayout homeCard;

    void leftApp() {
        firstVisit = false;
        homeFailed = false;
        homeY = 0;
        since = System.currentTimeMillis();
        a.prefs.edit().putLong(LAST_EXIT, since).apply();
        nextHomeCheck = 0;
        headlines = null;
        if (homeCard != null) homeCard.removeAllViews();
    }

    private boolean homeEnabled() {
        return a.prefs.getBoolean("mailHome", true);
    }

    private boolean homeVisible() {
        return homeOpen && HOME.equals(a.page) && !a.isDestroyed() && !a.isFinishing();
    }

    private int visibleRows = HomeLayout.DEFAULT_MAIL;

    void home(LinearLayout parent, int maxRows) {
        visibleRows = maxRows;
        if (!homeEnabled()) return;
        homeCard = a.add(parent, a.column());
        showHeadlines();
        // Never start another render in the middle of building Home.
        if (homeOpen && foreground) a.shell.post(this::checkHome);
    }

    private void showHeadlines() {
        if (homeCard == null) return;
        homeCard.removeAllViews();
        List<MailClient.Letter> rows =
                homeVisible() && headlines != null && serverOwner(connection)
                        ? headlines.since(since, System.currentTimeMillis(), connection.owner)
                        : Collections.emptyList();
        LinearLayout controls = a.row();
        if (!rows.isEmpty()) a.fit(controls, a.pill(Integer.toString(rows.size()), TEAL, MINT));
        a.space(controls, 6);
        a.fit(controls, a.linkButton(t("Inbox", "收件匣"), this::homeInbox));
        if (busy && homeOpen) a.add(controls, new ProgressBar(a), 29, 29);
        else
            a.fit(
                    controls,
                    a.tool(
                            "RefreshCw",
                            t("Refresh new mail", "更新新郵件"),
                            BLUE,
                            18,
                            42,
                            this::manualHome));
        a.section(homeCard, t("New mail", "新郵件"), controls);
        if (rows.isEmpty()) {
            String hint;
            if (a.demo)
                hint =
                        t(
                                "Open Mail or leave demo mode to connect your inbox.",
                                "開啟信箱或離開範例模式以連結收件匣。");
            else if (a.campus.provider() == 2)
                hint = t("Exchange opens in Webmail.", "請使用網頁信箱查看 Exchange 郵件。");
            else if (busy) hint = t("Checking mail…", "正在收信…");
            else if (homeFailed)
                hint = t("Couldn’t check mail. Tap refresh to retry.", "收信失敗，點選更新重試。");
            else if (!serverOwner(connection))
                hint = t("Sign in to Mail to see new messages.", "登入信箱即可顯示新郵件。");
            else if (headlines == null) hint = t("Refresh to check for new mail.", "點選更新以檢查新郵件。");
            else
                hint =
                        firstVisit
                                ? t("No new mail in the last 24 hours.", "過去 24 小時沒有新郵件。")
                                : t("No new mail since your last visit.", "自上次離開以來沒有新郵件。");
            LinearLayout box = a.add(homeCard, a.round(a.pad(a.row(), 14, 13), WHITE, 15, LINE));
            a.add(box, a.icon("Mail", TEAL), 18, 18);
            a.space(box, 10);
            a.fill(box, a.text(hint, 13, 540, MUTED));
            a.hit(box, null, this::homeInbox);
            a.space(homeCard, 14);
            return;
        }
        if (homeFailed)
            a.add(homeCard, a.note(t("Refresh failed. Showing the last check.", "更新失敗，顯示上次收信結果。")));
        LinearLayout shell = a.add(homeCard, a.card());
        LinearLayout list;
        if (rows.size() > visibleRows) {
            ScrollView inner =
                    new ScrollView(a) {
                        // Measure actual rows, including dividers and the current type size.
                        @Override
                        protected void onMeasure(int width, int height) {
                            super.onMeasure(width, height);
                            LinearLayout content = (LinearLayout) getChildAt(0);
                            int cap = 0;
                            for (int i = 0;
                                    i < Math.min(content.getChildCount(), visibleRows * 2 - 1);
                                    i++) cap += content.getChildAt(i).getMeasuredHeight();
                            setMeasuredDimension(
                                    getMeasuredWidth(), Math.min(getMeasuredHeight(), cap));
                        }

                        float y;

                        @Override
                        public boolean dispatchTouchEvent(android.view.MotionEvent e) {
                            int action = e.getActionMasked();
                            if (action == android.view.MotionEvent.ACTION_DOWN) {
                                y = e.getY();
                                getParent().requestDisallowInterceptTouchEvent(true);
                            } else if (action == android.view.MotionEvent.ACTION_MOVE) {
                                float delta = y - e.getY();
                                y = e.getY();
                                if (Math.abs(delta) > 1 && !canScrollVertically(delta > 0 ? 1 : -1))
                                    getParent().requestDisallowInterceptTouchEvent(false);
                            } else if (action == android.view.MotionEvent.ACTION_UP
                                    || action == android.view.MotionEvent.ACTION_CANCEL) {
                                getParent().requestDisallowInterceptTouchEvent(false);
                            }
                            return super.dispatchTouchEvent(e);
                        }
                    };
            inner.setContentDescription(t("New messages", "新郵件清單"));
            inner.setSaveFromParentEnabled(false);
            inner.setScrollbarFadingEnabled(false);
            inner.setVerticalScrollBarEnabled(true);
            a.add(shell, inner, MATCH, WRAP);
            list = a.column();
            inner.addView(list, new FrameLayout.LayoutParams(MATCH, WRAP));
            inner.setOnScrollChangeListener((view, x, y, oldX, oldY) -> homeY = y);
            if (homeY > 0) inner.post(() -> inner.scrollTo(0, homeY));
        } else {
            homeY = 0;
            list = shell;
        }
        for (MailClient.Letter item : rows) {
            if (list.getChildCount() != 0) a.rule(list);
            LinearLayout row = a.add(list, a.pad(a.row(), 13, 11));
            a.add(row, a.icon("Mail", TEAL), 18, 18);
            a.space(row, 11);
            LinearLayout body = a.fill(row, a.column());
            LinearLayout top = a.add(body, a.row());
            a.fill(top, a.truncate(a.text(from(item), 14, 700, INK), 1));
            a.space(top, 6);
            a.fit(top, a.text(stamp(item.received, false), 12, 550, MUTED));
            a.space(body, 4);
            a.add(body, a.truncate(a.text(subject(item), 13.5f, 520, MUTED), 1));
            row.setSaveFromParentEnabled(false);
            a.hit(
                    row,
                    from(item) + ", " + subject(item) + ", " + stamp(item.received, true),
                    () -> openHeadline(item));
        }
        a.space(homeCard, 15);
    }

    private void homeInbox() {
        if (homeVisible() && serverOwner(connection) && headlines != null) openHeadline(null);
        else a.tab(MAIL);
    }

    private void manualHome() {
        if (!homeVisible()) {
            homeInbox();
            return;
        }
        if (busy) return;
        nextHomeCheck = 0;
        homeFailed = false;
        homeY = 0;
        if (connection == null && !autoLogin()) {
            homeInbox();
            return;
        }
        // Retrying a rejected password requires the sign-in form.
        if (connection == null && attempted) {
            homeInbox();
            return;
        }
        checkHome();
        if (!busy && !signedIn) homeInbox();
    }

    private void openHeadline(MailClient.Letter item) {
        if (!homeVisible()
                || !serverOwner(connection)
                || headlines == null
                || item != null && !headlines.letters.contains(item)) return;
        if (busy && !receiving) {
            a.tab(MAIL);
            return;
        }
        server.leave();
        closeReader();
        filter = message = "";
        inboxY = 0;
        if (box != Box.INBOX || !letters.containsAll(headlines.letters)) {
            box = Box.INBOX;
            applyBatch(connection, headlines, false);
            abbreviated = true;
        }
        a.tab(MAIL);
        if (item != null) read(item);
    }

    void checkHome() {
        if (since <= 0
                || !foreground
                || !homeVisible()
                || busy
                || a.dialog != null
                || a.homework != null
                || SystemClock.elapsedRealtime() < nextHomeCheck) return;
        if (connection == null) {
            if (reconnect()) {
                nextHomeCheck = SystemClock.elapsedRealtime() + 60000;
                showHeadlines();
            }
        } else if (serverOwner(connection)) refreshHome();
    }

    private void refreshHome() {
        long cutoff = since;
        boolean first = !signedIn && headlines == null;
        int request = attempt, provider = a.campus.provider();
        String slot = sharedSlot;
        nextHomeCheck = SystemClock.elapsedRealtime() + 60000;
        perform(
                t("Checking mail…", "正在收信…"),
                true,
                null,
                false,
                true,
                c -> {
                    // Give a cold sign-in the same early inbox slice as the Mail tab.
                    // Only publish after the server has authenticated this exact account.
                    Consumer<MailClient.Batch> initial =
                            first
                                    ? rows ->
                                            a.runOnUiThread(
                                                    () -> {
                                                        if (!isCurrent(c, request, provider, slot)
                                                                || !homeVisible()
                                                                || !foreground
                                                                || !busy
                                                                || signedIn
                                                                || since != cutoff
                                                                || a.dialog != null
                                                                || rows.since(
                                                                                cutoff,
                                                                                System
                                                                                        .currentTimeMillis(),
                                                                                c.owner)
                                                                        .isEmpty()) return;
                                                        publishHeadlines(c, rows);
                                                        receiving = true;
                                                        showHeadlines();
                                                    })
                                    : null;
                    MailClient.Batch batch =
                            c.homeHeaders(
                                    cutoff,
                                    initial,
                                    () -> priority != null || !foreground || !(shown || homeOpen));
                    return () -> {
                        if (!foreground || since != cutoff || !(shown || homeOpen)) {
                            if (!signedIn) {
                                release();
                                attempted = false;
                            }
                            nextHomeCheck = 0;
                            return;
                        }
                        homeFailed = false;
                        publishHeadlines(c, batch);
                    };
                });
    }

    // Keep a populated inbox and its cached bodies when the newest rows have not changed.
    // If new mail arrived, the Mail tab can show it immediately while loading the rest.
    private boolean sameHeadlines(MailClient.Batch batch) {
        if (!signedIn
                || box != Box.INBOX
                || total != batch.total
                || letters.size() < batch.letters.size()) return false;
        if (batch.letters.isEmpty()) return letters.isEmpty();
        for (int i = 0; i < batch.letters.size(); i++) {
            MailClient.Letter row = letters.get(i), fresh = batch.letters.get(i);
            if (row.number != fresh.number
                    || !row.key.equals(fresh.key)
                    || !row.owner.equals(fresh.owner)) return false;
        }
        return true;
    }

    private void publishHeadlines(MailClient c, MailClient.Batch batch) {
        if (sameHeadlines(batch)) {
            for (int i = 0; i < batch.letters.size(); i++) batch.letters.set(i, letters.get(i));
        } else if (!signedIn
                || box == Box.INBOX
                        && current == null
                        && !server.selected()
                        && filter.isEmpty()
                        && !draft()) {
            applyBatch(c, batch, false);
            abbreviated = true;
        }
        headlines = batch;
    }

    private void fullInbox() {
        if (!foreground
                || !visible()
                || busy
                || !abbreviated
                || !signedIn
                || server.selected()
                || box != Box.INBOX
                || current != null
                || a.dialog != null) return;
        abbreviated = false;
        refresh(false, true);
    }

    private void toggleHome() {
        a.closeSheet();
        boolean enabled = !homeEnabled();
        a.prefs.edit().putBoolean("mailHome", enabled).apply();
        nextHomeCheck = 0;
        headlines = null;
        a.toast(
                enabled
                        ? t("New mail will appear on Home", "新郵件將顯示在首頁")
                        : t("Mail hidden from Home", "已隱藏首頁郵件"));
    }

    private boolean visible() {
        return MAIL.equals(a.page) && !a.isFinishing() && !a.isDestroyed();
    }

    boolean active() {
        return signedIn;
    }

    boolean canSwipe() {
        return current == null
                && !server.reading()
                && !draft()
                && (password == null || password.length() == 0);
    }

    boolean canRefresh() {
        return serverReady() && current == null && !server.reading() && a.dialog == null;
    }

    void refresh() {
        if (!canRefresh()) return;
        if (server.selected()) server.sync();
        else refresh(false, box == Box.INBOX);
    }

    void progress(LinearLayout parent) {
        server.progress(parent);
    }

    boolean serverReady() {
        return visible() && signedIn && !busy && !server.blocking();
    }

    boolean serverOwner(MailClient client) {
        return signedIn
                && client == connection
                && matches(client, a.campus.provider())
                && authorized(attempt, a.campus.provider(), sharedSlot);
    }

    boolean readyForAutomaticSync() {
        return foreground
                && shown
                && canRefresh()
                && a.hasWindowFocus()
                && !sharedSlot.isEmpty()
                && serverOwner(connection)
                && box == Box.INBOX
                && filter.isEmpty()
                && a.scroll.getScrollY() == 0;
    }

    MailClient serverClient() {
        return serverReady() && serverOwner(connection) ? connection : null;
    }

    boolean attachWebmail(Intent intent) {
        MailClient client = serverClient();
        return client != null && server.attach(intent, client);
    }

    void webmailResult(int status) {
        server.signedIn(status);
    }

    void clearServer() {
        server.reset();
    }

    void showServerFile(MailClient.Attachment part) {
        if (foreground && serverClient() != null && server.reading() && a.dialog == null)
            preview.show(part);
    }

    void serverNotice() {
        notice();
        if (busy) loading(a.main);
    }

    void privacy(boolean shown) {
        this.shown = shown;
        homeOpen = HOME.equals(a.page) && !a.demo && a.campus.provider() != 2 && homeEnabled();
        homeCard = null;
        if (!shown) {
            server.detach();
            preview.dismiss();
            if (!draftOwner.isEmpty()) clearDraft();
            if (signedIn && a.getCurrentFocus() instanceof EditText)
                dismissKeyboard(a.getCurrentFocus());
            clearFields();
        }
    }

    private void dismissKeyboard(View view) {
        InputMethodManager keyboard = a.getSystemService(InputMethodManager.class);
        if (keyboard != null && view.getWindowToken() != null)
            keyboard.hideSoftInputFromWindow(view.getWindowToken(), 0);
        view.clearFocus();
    }

    private void clearFields() {
        if (signIn == null) return;
        password.getText().clear();
        username.getText().clear();
        dismissKeyboard(signIn);
        username = password = null;
        remember = null;
        signIn = null;
    }

    void pause() {
        foreground = false;
        server.pause();
        if (connection == null && !visible()) return;
        pausedAt = SystemClock.elapsedRealtime();
        a.shell.removeCallbacks(expire);
        a.shell.postDelayed(expire, TIMEOUT);
    }

    void resume() {
        a.shell.removeCallbacks(expire);
        if (pausedAt > 0 && SystemClock.elapsedRealtime() - pausedAt >= TIMEOUT) expire();
        pausedAt = 0;
        foreground = true;
        server.resume();
        if (HOME.equals(a.page)) {
            showHeadlines();
            if (homeVisible()) checkHome();
        } else if (reconnect()) update(false);
        else if (visible()) fullInbox();
    }

    boolean result(int request, int result, Intent data) {
        if (pausedAt > 0 && SystemClock.elapsedRealtime() - pausedAt >= TIMEOUT) expire();
        return preview.result(request, result, data);
    }

    private void expire() {
        if (pausedAt == 0) return;
        boolean hadAccount = connection != null;
        if (visible()) a.closeSheet();
        release();
        attempted = false;
        if (hadAccount && !autoLogin())
            message =
                    t(
                            "Native mail signed out after 10 minutes in the background.",
                            "原生信箱已在背景停留 10 分鐘，因此自動登出。");
        if (visible() || HOME.equals(a.page)) a.render(true);
    }

    void signOut() {
        if (shared()) a.sync.saved.disableMail();
        else forget();
        release();
        attempted = true;
    }

    boolean hasIndependentLogin() {
        return saved.enabled(0)
                || saved.enabled(1)
                || saved.saving()
                || (sharedSlot.isEmpty() && (connection != null || busy));
    }

    boolean hasSharedDraft() {
        return shared() && draft();
    }

    /** Called only after explicit consent to replace any independent Mail login. */
    void sharedChanged() {
        if (configuredSlot(a.campus.provider()).isEmpty()) return;
        forget();
        release();
        attempted = false;
        if (visible() || HOME.equals(a.page)) a.render(true);
    }

    /** The caller already revoked Mail access. Leave the separate Mail vault alone. */
    void cancelShared() {
        if (sharedSlot.isEmpty()) return;
        release();
        attempted = true;
        if (visible() || HOME.equals(a.page)) a.render(true);
    }

    private void release() {
        release(false);
    }

    private void release(boolean keepDraft) {
        server.reset();
        ++attempt;
        sharedSlot = "";
        rememberOnSuccess = false;
        pausedAt = 0;
        a.shell.removeCallbacks(expire);
        if (confirmation != null) {
            confirmation.dismiss();
            confirmation = null;
        }
        if (keepDraft && connection != null && draft()) {
            draftOwner = connection.address;
            draftSource = null;
        } else clearDraft();
        if (connection != null) connection.close();
        connection = null;
        signedIn = false;
        headlines = null;
        homeY = 0;
        abbreviated = false;
        busy = false;
        if (homeCard != null && foreground && HOME.equals(a.page)) showHeadlines();
        receiving = false;
        priority = null;
        bodies.evictAll();
        preview.reset();
        closeReader();
        box = Box.INBOX;
        total = inboxY = nextBefore = 0;
        message = body = filter = operation = "";
        letters.clear();
        opened.clear();
        clearFields();
        privacy(visible());
    }

    void close() {
        foreground = false;
        release();
        preview.close();
        io.shutdownNow();
    }

    private void clearDraft() {
        draftTo = draftSubject = draftBody = parent = replyKey = draftOwner = "";
        draftSource = null;
        uncertain = false;
    }

    private boolean draft() {
        return !draftTo.isEmpty() || !draftSubject.isEmpty() || !draftBody.isEmpty();
    }

    private void closeReader() {
        preview.dismiss();
        current = null;
        body = "";
        readParent = "";
        formatted = "";
        destinations = Collections.emptyList();
        showFormatted = false;
        attached = clipped = loaded = false;
        files = Collections.emptyList();
    }

    boolean back() {
        if (server.back()) return true;
        if (current != null) {
            closeReader();
            message = "";
            a.render(false);
            // Android Back returns to the same message even in long, filtered inboxes.
            ScrollView inbox = a.scroll;
            int y = inboxY;
            inbox.post(
                    () -> {
                        if (a.scroll == inbox) inbox.scrollTo(0, y);
                    });
            return true;
        }
        if (!filter.isEmpty()) {
            filter = "";
            a.render(false);
            return true;
        }
        if (signedIn && box != Box.INBOX) {
            if (!busy) openFolder(Box.INBOX);
            return true;
        }
        return false;
    }

    boolean autoLogin() {
        return shared() || saved.enabled(a.campus.provider()) || saved.saving();
    }

    private String configuredSlot(int provider) {
        return provider == 0 || provider == 1 ? a.sync.saved.mailSlot(provider) : "";
    }

    private boolean shared() {
        return !sharedSlot.isEmpty() || !configuredSlot(a.campus.provider()).isEmpty();
    }

    private void forget() {
        saved.forget(
                ok -> {
                    if (!ok && !a.isDestroyed())
                        a.toast(
                                t(
                                        "Auto-login is off. Couldn’t confirm removal of the saved"
                                                + " password. Try clearing sign-ins again.",
                                        "自動登入已關閉，但無法確認已刪除密碼。請再試一次清除登入紀錄。"));
                });
    }

    private void rememberVerified() {
        if (shared() || connection == null || !signedIn) return;
        MailClient verified = connection;
        saved.remember(
                verified,
                a.campus.provider(),
                stored -> {
                    if (verified != connection || a.isDestroyed()) return;
                    a.toast(
                            stored
                                    ? t("Mail auto-login is on", "已啟用信箱自動登入")
                                    : t(
                                            "Couldn’t save this login securely. You’re signed in"
                                                    + " for this session only.",
                                            "無法安全儲存登入資訊。僅限本次登入。"));
                });
    }

    private String storageNotice() {
        return t(
                "Save your mail login encrypted on this phone. Anyone who can unlock it can open"
                        + " your inbox.",
                "在此手機加密儲存信箱帳密。能解鎖此手機的人都可以開啟信箱。");
    }

    void autoLoginRow(LinearLayout list) {
        if (a.campus.provider() == 2) {
            a.menu(
                    list,
                    "Globe",
                    "Exchange",
                    t("NTU manages sign-in on the university page.", "登入狀態由臺大網頁管理。"),
                    this::web);
        } else if (shared()) {
            a.menu(
                    list,
                    "LockKeyhole",
                    t("Turn off shared login for Mail", "停用信箱共用登入"),
                    t(
                            "Sign out of Mail only. Other services keep their settings.",
                            "只登出信箱，其他服務不受影響。"),
                    this::turnOff);
        } else if (autoLogin()) {
            a.menu(
                    list,
                    "LockKeyhole",
                    t("Turn off Mail auto-login", "關閉信箱自動登入"),
                    t("Remove the saved login from this phone", "從此手機移除已儲存的信箱帳密"),
                    this::turnOff);
        } else if (signedIn) {
            a.menu(
                    list,
                    "LockKeyhole",
                    t("Turn on Mail auto-login", "開啟信箱自動登入"),
                    t("Sign in for Mail and new mail on Home", "開啟信箱與首頁新郵件時自動登入"),
                    () ->
                            a.confirm(
                                    t("Auto-login to Mail?", "要自動登入信箱嗎？"),
                                    storageNotice(),
                                    t("Turn on auto-login", "開啟自動登入"),
                                    false,
                                    () -> {
                                        if (signedIn && connection != null) rememberVerified();
                                    }));
        } else {
            a.menu(
                    list,
                    "Mail",
                    t("Set up Mail auto-login", "設定信箱自動登入"),
                    t("Select Auto-login to Mail when you sign in", "登入時勾選「自動登入信箱」"),
                    () -> a.go(MAIL));
        }
    }

    private void turnOff() {
        if (hasSharedDraft()) {
            a.confirm(
                    t("Sign out of Mail?", "登出信箱？"),
                    t(
                            "Unsaved changes will be lost. Other services keep their settings.",
                            "未儲存的內容會遺失。其他服務不受影響。"),
                    t("Sign out", "登出"),
                    true,
                    this::disable);
        } else disable();
    }

    private void disable() {
        a.closeSheet();
        if (signedIn && !shared()) forget();
        else signOut();
        a.render(true);
        a.toast(t("Mail auto-login is off", "已關閉信箱自動登入"));
    }

    // All slot and provider reads are local. Repeat the check on the worker just before I/O.
    private boolean authorized(int request, int provider, String slot) {
        return request == attempt
                && provider == a.campus.provider()
                && slot.equals(configuredSlot(provider));
    }

    private static boolean matches(MailClient client, int provider) {
        return client != null
                && (provider == 0 && MailClient.STUDENTS.equals(client.server)
                        || provider == 1 && MailClient.OTHERS.equals(client.server));
    }

    // Re-rendering (including on rotation) must never retry a rejected password.
    private boolean reconnect() {
        if (!foreground
                || !(visible() || homeVisible())
                || attempted
                || connection != null
                || busy
                || a.dialog != null) return false;
        int provider = a.campus.provider();
        String slot = configuredSlot(provider);
        if (slot.isEmpty() && !saved.enabled(provider)) return false;
        attempted = true;
        if (!slot.isEmpty() && slot.equals(rejectedSlot)) {
            a.sync.saved.disableMail();
            message = rejected();
            return false;
        }
        final int request = ++attempt;
        sharedSlot = slot;
        busy = true;
        operation = t("Signing in to Mail…", "正在登入信箱…");
        message = "";
        clearFields();
        Consumer<MailClient> done =
                restored -> {
                    if (request != attempt || a.isDestroyed() || a.isFinishing()) {
                        if (restored != null) restored.close();
                        return;
                    }
                    busy = false;
                    if (!authorized(request, provider, slot)
                            || (slot.isEmpty() && !saved.enabled(provider))) {
                        if (restored != null) restored.close();
                        release();
                        update(false);
                        return;
                    }
                    if (!foreground || !(visible() || homeVisible()) || a.dialog != null) {
                        if (restored != null) restored.close();
                        release();
                        attempted = false;
                        nextHomeCheck = 0;
                        if (visible()) a.render(false);
                        return;
                    }
                    if (!matches(restored, provider)) {
                        if (restored != null) restored.close();
                        if (slot.isEmpty()) forget();
                        else a.sync.saved.disableMail();
                        release();
                        message =
                                t(
                                        "Couldn’t unlock the saved login. Please sign in to Mail"
                                                + " again.",
                                        "無法解鎖已儲存的登入資訊，請重新登入信箱。");
                        update(false);
                        return;
                    }
                    connection = restored;
                    if (homeVisible()) refreshHome();
                    else refresh(false);
                };
        if (slot.isEmpty()) saved.restore(provider, done);
        else a.sync.saved.restoreMail(provider, done);
        return true;
    }

    private String rejected() {
        return draftOwner.isEmpty()
                ? t(
                        "NTU couldn’t verify this mailbox. Shared login is off for Mail. Check the"
                                + " mailbox type or sign in to Mail separately.",
                        "臺大無法驗證信箱，已停用信箱共用登入。請確認信箱類型，或單獨登入信箱。")
                : t(
                        "NTU rejected this login. Shared login is off for Mail. Sign in to the same"
                                + " mailbox before leaving this tab to recover your draft.",
                        "臺大無法驗證帳密，已停用信箱共用登入。離開此頁籤前重新登入同一信箱，即可取回草稿。");
    }

    void draw() {
        reconnect();
        if (!signedIn) welcome();
        else if (server.selected()) server.draw();
        else if (current != null) reader();
        else {
            inbox();
            if (abbreviated) a.shell.post(this::fullInbox);
        }
    }

    private void web() {
        if (password != null) {
            password.getText().clear();
            dismissKeyboard(signIn);
        }
        a.university(a.campus.mailUrl());
    }

    private void welcome() {
        int provider = a.campus.provider();
        boolean exchange = provider == 2;
        a.pageTitle(
                "NTU Webmail",
                a.tool("CircleHelp", t("Mail help", "信箱說明"), MUTED, 22, 48, this::help));
        LinearLayout panel = a.add(a.main, a.card());
        LinearLayout band = a.add(panel, a.pad(a.row(), 16, 8));
        band.setBackgroundColor(a.bg(MINT));
        LinearLayout words = a.fill(band, a.column());
        a.add(words, a.text(t("Mailbox type", "信箱類型"), 12, 600, TEAL));
        a.space(words, 4);
        LinearLayout choice = a.add(words, a.row());
        a.fit(choice, a.text(a.campus.kind(provider), a.typeSize(19), 720, 0xff0d423e));
        if (!busy) {
            a.space(choice, 7);
            a.add(choice, a.icon("ChevronDown", TEAL), 19, 19);
            a.hit(
                    band,
                    t("Change mailbox type, ", "變更信箱類型，") + a.campus.kind(provider),
                    a.campus::chooseAccount);
        }
        if (a.getResources().getConfiguration().fontScale <= 1.3f && a.width() >= 320) {
            int art = a.width() < 360 ? 74 : 93;
            a.add(band, a.picture("mail-art"), art, Math.round(art * .8f));
        }
        band.setMinimumHeight(a.dp(76));
        LinearLayout area = a.add(panel, a.pad(a.column(), 16, 16));
        if (!message.isEmpty()) {
            alert(area);
            a.space(area, 14);
        }
        if (busy) {
            loading(area);
            a.add(
                    area,
                    a.linkButton(
                            t("Cancel", "取消"),
                            () -> {
                                release();
                                a.render(false);
                            }));
            return;
        }
        if (exchange) {
            a.add(
                    area,
                    a.note(
                            t(
                                    "Sign in on NTU’s Exchange page inside this app.",
                                    "請在 App 內的臺大 Exchange 網頁登入。")));
            a.space(area, 14);
            a.add(
                    area,
                    a.round(
                            a.button(t("Open Exchange", "開啟 Exchange"), true, this::web),
                            TEAL,
                            12,
                            0));
        } else if (autoLogin()) {
            a.add(
                    area,
                    a.note(
                            shared()
                                    ? t("Mail uses your saved NTU login.", "信箱使用已儲存的臺大帳密。")
                                    : t("Auto-login is on for this mailbox.", "這個信箱已啟用自動登入。")));
            a.space(area, 12);
            a.add(
                    area,
                    a.round(
                            a.button(
                                    t("Retry saved login", "使用已儲存的帳密重試"),
                                    true,
                                    () -> {
                                        attempted = false;
                                        a.render(false);
                                    }),
                            TEAL,
                            12,
                            0));
            a.add(area, a.linkButton(t("Turn off Mail auto-login", "關閉信箱自動登入"), this::turnOff));
        } else login(area, provider);
        a.space(a.main, 14);
        LinearLayout choices = a.add(a.main, a.card());
        if (!exchange)
            a.menu(
                    choices,
                    "Globe",
                    t("Open NTU Webmail", "開啟臺大網頁信箱"),
                    t("View folders on NTU’s server", "查看臺大伺服器上的郵件資料夾"),
                    this::web);
        a.menu(choices, "LogOut", t("Clear sign-ins", "清除登入紀錄"), a.campus::clear);
    }

    private void help() {
        LinearLayout p = a.sheet(t("About NTU mail", "關於臺大信箱"));
        a.add(p, a.title(t("NTU server folders", "臺大伺服器資料夾"), 17));
        a.space(p, 8);
        a.add(
                p,
                a.note(
                        t(
                                "Sync checks recent messages using your Webmail session. Tap Sign"
                                    + " in and retry if it expires. Results stay in memory for this"
                                    + " sign-in. Opening mail can mark it read at NTU. Manage the"
                                    + " warning in Mail options.",
                                "同步會讀取網頁信箱的近期郵件，結果只保留在此次登入的記憶體中。登入過期時請點選「登入後重試」。開啟郵件可能在臺大伺服器標記為已讀，可在信箱選單管理提示。")));
        a.space(p, 15);
        a.add(p, a.title(t("Message previews", "郵件預覽"), 17));
        a.space(p, 8);
        a.add(
                p,
                a.note(
                        t(
                                "Search includes the text shown below each subject. Some messages"
                                        + " have no preview. Choose Hide message previews in the"
                                        + " Mail menu to fetch only inbox headers.",
                                "搜尋範圍包含主旨下方的預覽文字。部分郵件無法預覽。若只想讀取收件匣的郵件標頭，請在信箱選單點選「隱藏郵件預覽」。")));
        a.space(p, 15);
        a.add(p, a.title(t("Attachments and links", "附件與連結"), 17));
        a.space(p, 8);
        a.add(
                p,
                a.note(
                        t(
                                "Tap an attachment to preview it or save a copy. Larger messages"
                                    + " and some file types need Webmail. Tap a link to check its"
                                    + " address before opening it. HTTP links can only be copied.",
                                "輕觸附件即可預覽或儲存副本。大型郵件與部分檔案需至網頁信箱查看。輕觸連結可先檢查網址，再決定是否開啟。未加密的 HTTP"
                                        + " 連結僅供複製。")));
        a.space(p, 15);
        a.add(p, a.title(t("Native mail", "原生信箱"), 17));
        a.space(p, 8);
        a.add(
                p,
                a.note(
                        t(
                                "The inbox uses POP3. Drafts and sent copies are encrypted on this"
                                    + " phone. Moving mail to Junk or Trash changes this phone"
                                    + " only. The original inbox message must remain at NTU to open"
                                    + " it here.",
                                "收件匣使用"
                                    + " POP3。草稿和寄件備份加密保存在此手機。將郵件移至垃圾郵件或垃圾桶只影響此手機。讀取收件匣郵件時，臺大伺服器上須保留原信。")));
        a.space(p, 15);
        a.add(
                p,
                a.note(
                        t("NTU’s secure mail servers", "臺大加密郵件伺服器")
                                + "\n"
                                + MailClient.STUDENTS
                                + " / "
                                + MailClient.OTHERS
                                + "  ·  POP3S\n"
                                + MailClient.SEND
                                + "  ·  SMTPS"));
        a.space(p, 15);
        a.add(p, a.title(t("Official Webmail", "校方網頁信箱"), 17));
        a.space(p, 8);
        a.add(
                p,
                a.note(
                        t(
                                "Use NTU Webmail for folders on the server, sending attachments,"
                                    + " large messages and Exchange. You may be asked to sign in.",
                                "校方網頁信箱提供伺服器資料夾、附件寄送、大型信件與 Exchange。可能需要另行登入。")));
        a.space(p, 15);
        a.add(
                p,
                a.button(
                        t("Open NTU Mail help", "開啟臺大信箱說明"),
                        false,
                        () -> a.university(CampusUrls.MAIL_HELP)));
    }

    private void secure(EditText e) {
        e.setSaveEnabled(false);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        e.setImeOptions(
                e.getImeOptions()
                        | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                        | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        e.setFilterTouchesWhenObscured(true);
    }

    private void login(LinearLayout area, int provider) {
        // Keep the live text controls through layout changes without serializing their contents.
        // Leaving this tab, switching mailbox, signing out, or timing out clears both fields.
        if (signIn != null && signInZh != a.zh) clearFields();
        if (signIn != null) {
            if (signIn.getParent() instanceof ViewGroup)
                ((ViewGroup) signIn.getParent()).removeView(signIn);
            a.add(area, signIn);
            return;
        }
        signInZh = a.zh;
        signIn = a.add(area, a.column());
        TextView unified =
                a.add(
                        signIn,
                        a.linkButton(
                                t("Use one NTU login", "使用同一組臺大帳密"),
                                () -> {
                                    if (signIn == null
                                            || busy
                                            || !visible()
                                            || provider != a.campus.provider()) return;
                                    password.getText().clear();
                                    username.getText().clear();
                                    remember.setChecked(false);
                                    dismissKeyboard(signIn);
                                    a.sync.saved.setup();
                                }));
        unified.setFilterTouchesWhenObscured(true);
        a.add(
                signIn,
                a.text(
                        t(
                                "For COOL, myNTU and Mail. Or sign in to Mail only below.",
                                "適用於 COOL、myNTU 和信箱。也可以在下方單獨登入信箱。"),
                        12.5f,
                        490,
                        MUTED));
        a.space(signIn, 13);
        username =
                a.field(
                        signIn,
                        provider == 0
                                ? t("Student ID or NTU email", "學號或臺大信箱")
                                : t("NTU account or email", "臺大帳號或信箱"),
                        "",
                        provider == 0 ? "b12345678@ntu.edu.tw" : "name@ntu.edu.tw",
                        false,
                        80);
        username.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                        | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        username.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        secure(username);
        password =
                a.field(signIn, t("Webmail password", "信箱密碼"), "", t("Password", "密碼"), false, 512);
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setImeOptions(EditorInfo.IME_ACTION_DONE);
        secure(password);
        username.setNextFocusForwardId(password.getId());
        remember = a.loginCheck(signIn, t("Auto-login to Mail", "自動登入信箱"), false, TEAL);
        a.add(signIn, a.text(storageNotice(), 12.5f, 490, MUTED));
        a.space(signIn, 14);
        TextView enter =
                a.add(
                        signIn,
                        a.round(
                                a.button(t("Sign in to inbox", "登入收件匣"), true, this::connect),
                                TEAL,
                                12,
                                0));
        enter.setMinHeight(a.dp(48));
        enter.setFilterTouchesWhenObscured(true);
        password.setOnEditorActionListener(
                (v, action, event) -> {
                    if (action != EditorInfo.IME_ACTION_DONE || v != password) return false;
                    enter.performClick();
                    return true;
                });
        a.space(signIn, 13);
        LinearLayout lock = a.add(signIn, a.row());
        a.add(lock, a.icon("LockKeyhole", TEAL), 14, 14);
        a.space(lock, 6);
        String server = provider == 0 ? MailClient.STUDENTS : MailClient.OTHERS;
        a.fill(lock, a.text(server + "  ·  TLS", 12.5f, 640, TEAL));
        a.space(signIn, 6);
        a.add(
                signIn,
                a.text(
                        t(
                                "This app connects directly to NTU. With auto-login off, your"
                                    + " password is cleared at sign-out or after 10 minutes away.",
                                "此 App 直接連線至臺大。未開啟自動登入時，密碼會在登出或離開 App 10 分鐘後清除。"),
                        12.5f,
                        490,
                        MUTED));
    }

    private void connect() {
        int provider = a.campus.provider();
        if (!visible() || busy || signIn == null || provider == 2 || shared()) return;
        String name = MailClient.userName(username.getText().toString());
        if (name.isEmpty()) {
            username.requestFocus();
            username.setError(
                    t("Enter an NTU ID or @ntu.edu.tw email.", "請輸入臺大帳號或 @ntu.edu.tw 信箱。"));
            return;
        }
        if (password.length() == 0) {
            password.requestFocus();
            password.setError(t("Enter your mail password.", "請輸入信箱密碼。"));
            return;
        }
        char[] pass = new char[password.length()];
        password.getText().getChars(0, pass.length, pass, 0);
        password.getText().clear();
        try {
            connection = new MailClient(name, pass, provider);
        } catch (IllegalArgumentException invalid) {
            password.setError(t("Check your email and password.", "請確認信箱和密碼。"));
            return;
        } finally {
            Arrays.fill(pass, '\0');
        }
        rememberOnSuccess = remember.isChecked();
        clearFields();
        refresh(false);
    }

    private void notice() {
        if (message.isEmpty()) return;
        a.space(a.main, 13);
        alert(a.main);
    }

    private void alert(LinearLayout parent) {
        TextView notice =
                a.add(
                        parent,
                        a.round(
                                a.pad(a.text(message, 14, 560, 0xff87451a), 14, 12),
                                0xfffff1df,
                                12,
                                0));
        notice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    }

    private void loading(LinearLayout p) {
        LinearLayout line = a.add(p, a.pad(a.row(), 5, 12));
        a.add(line, new ProgressBar(a), 24, 24);
        a.space(line, 12);
        a.fill(line, a.note(operation));
    }

    private void update(boolean preserve) {
        if (visible() || HOME.equals(a.page)) a.render(preserve);
    }

    private interface Action {
        Runnable run(MailClient client) throws Exception;
    }

    private void send(Action task) {
        perform(t("Sending…", "正在寄送…"), false, null, true, task);
    }

    // A sign-out, provider change or new opt-in invalidates both queued work and late results.
    private boolean isCurrent(MailClient using, int request, int provider, String slot) {
        if (request != attempt || using != connection || a.isDestroyed() || a.isFinishing())
            return false;
        if (authorized(request, provider, slot) && matches(using, provider)) return true;
        release();
        attempted = true;
        update(false);
        return false;
    }

    private void perform(
            String label,
            boolean preserve,
            MailClient.Letter reading,
            boolean sending,
            Action task) {
        perform(label, preserve, reading, sending, false, task);
    }

    private void perform(
            String label,
            boolean preserve,
            MailClient.Letter reading,
            boolean sending,
            boolean checkingHome,
            Action task) {
        if (connection == null || busy) return;
        server.interruptManual();
        final MailClient using = connection;
        final int request = attempt, provider = a.campus.provider();
        final String slot = sharedSlot;
        if (!isCurrent(using, request, provider, slot)) return;
        final boolean unlocking = !slot.isEmpty() && !signedIn;
        if (visible() && a.getCurrentFocus() instanceof EditText)
            dismissKeyboard(a.getCurrentFocus());
        busy = true;
        operation = label;
        message = "";
        if (!checkingHome) update(preserve);
        else showHeadlines();
        io.execute(
                () -> {
                    if (!authorized(request, provider, slot)
                            || ((unlocking || checkingHome)
                                    && (!foreground || !(shown || checkingHome && homeOpen)))) {
                        a.runOnUiThread(
                                () -> {
                                    if (!isCurrent(using, request, provider, slot)) return;
                                    if (checkingHome && signedIn) {
                                        busy = false;
                                        nextHomeCheck = 0;
                                        update(true);
                                    } else {
                                        release();
                                        attempted = false;
                                        update(false);
                                    }
                                });
                        return;
                    }
                    try {
                        using.enableFolders(new MailStorage(a.getApplicationContext()));
                        Runnable apply = task.run(using);
                        a.runOnUiThread(
                                () -> {
                                    if (!isCurrent(using, request, provider, slot)) return;
                                    busy = false;
                                    finishReceiving();
                                    if (reading != null && reading != current) {
                                        update(true);
                                        return;
                                    }
                                    apply.run();
                                    if (checkingHome && homeVisible() && homeCard != null)
                                        showHeadlines();
                                    else update(preserve);
                                });
                    } catch (Exception | LinkageError failure) {
                        a.runOnUiThread(
                                () -> {
                                    if (!isCurrent(using, request, provider, slot)) return;
                                    busy = false;
                                    finishReceiving();
                                    if (checkingHome) homeFailed = true;
                                    boolean rejected =
                                            failure instanceof AuthenticationFailedException;
                                    if (rejected && !sending && !slot.isEmpty()) {
                                        rejectedSlot = slot;
                                        a.sync.saved.disableMail();
                                        release(foreground && visible());
                                        attempted = true;
                                        message = rejected();
                                        update(false);
                                        return;
                                    }
                                    if (reading != null && reading != current) {
                                        update(true);
                                        return;
                                    }
                                    if (rejected && !sending && autoLogin()) forget();
                                    if (!signedIn) {
                                        release();
                                        if (checkingHome && !rejected) attempted = false;
                                    }
                                    message =
                                            rejected && sending
                                                    ? t(
                                                            "NTU couldn’t authorize sending. Your"
                                                                    + " draft is here. Try official"
                                                                    + " Webmail.",
                                                            "臺大無法授權寄信，草稿已保留。請改用校方網頁信箱。")
                                                    : problem(failure);
                                    if (failure instanceof MailClient.SendUncertain)
                                        uncertain = true;
                                    update(preserve);
                                });
                    }
                });
    }

    private String problem(Throwable cause) {
        if (cause instanceof MailClient.NoFolder)
            return t(
                    "This device folder is unavailable. Try again or open NTU Webmail.",
                    "無法開啟此手機的資料夾，請重試或開啟臺大網頁信箱。");
        if (cause instanceof MailClient.FolderFull)
            return t(
                    "Mail storage is full on this phone. Free up space before saving more.",
                    "此手機上的郵件空間已滿。請先釋出空間，再儲存郵件。");
        if (cause instanceof AuthenticationFailedException)
            return t(
                    "NTU couldn’t verify this sign-in. Check the mailbox type and credentials or"
                            + " use official Webmail.",
                    "臺大無法驗證帳號，請確認信箱類型與帳密，或使用校方網頁信箱。");
        if (cause instanceof MailClient.Large)
            return t(
                    "Open Webmail for messages larger than 6 MB or with an unknown size.",
                    "請在網頁信箱開啟超過 6 MB 或大小不明的郵件。");
        if (cause instanceof MailClient.RefreshNeeded)
            return t(
                    "The folder changed or the message is no longer available. Refresh this"
                            + " folder.",
                    "資料夾已有變動或信件已不存在，請重新整理。");
        if (cause instanceof MailClient.SendUncertain)
            return t(
                    "Delivery is unconfirmed. Check with the recipient before sending again.",
                    "無法確認是否寄達，再次寄送前請先與收件者確認。");
        if (cause instanceof javax.mail.SendFailedException)
            return t(
                    "NTU rejected this message. Check the recipient. Your draft is here.",
                    "臺大未接受此信件。請確認收件人，草稿已暫存。");
        return t(
                "Couldn’t complete the mail request. Check your connection or try NTU Webmail"
                        + " inside the app.",
                "無法完成信箱操作。請確認連線或改用 App 內的臺大網頁信箱。");
    }

    private void refresh(boolean more) {
        refresh(more, false);
    }

    private void refresh(boolean more, boolean syncServer) {
        boolean first = !signedIn;
        int before = more ? nextBefore : 0;
        Box folder = box;
        boolean previews = previewsEnabled();
        int token = attempt, provider = a.campus.provider();
        String slot = sharedSlot;
        perform(
                !signedIn ? t("Connecting to NTU…", "正在連線至臺大…") : t("Checking mail…", "正在收信…"),
                more,
                null,
                false,
                c -> {
                    Consumer<MailClient.Batch> initial =
                            first && folder == Box.INBOX
                                    ? rows ->
                                            a.runOnUiThread(
                                                    () -> {
                                                        if (!isCurrent(c, token, provider, slot)
                                                                || !visible()
                                                                || !foreground
                                                                || !busy
                                                                || signedIn) return;
                                                        applyBatch(c, rows, false);
                                                        receiving = true;
                                                        operation =
                                                                t(
                                                                        "Loading more mail…",
                                                                        "正在載入更多郵件…");
                                                        update(false);
                                                    })
                                    : null;
                    MailClient.Batch batch =
                            c.recent(folder, before, previews, initial, () -> priority != null);
                    return () -> {
                        applyBatch(c, batch, more);
                        if (first || syncServer) server.afterInbox(first);
                    };
                });
    }

    private void applyBatch(MailClient c, MailClient.Batch batch, boolean more) {
        // A draft protected after POP rejection belongs only to the same mailbox.
        if (!draftOwner.isEmpty() && !draftOwner.equals(c.address)) clearDraft();
        draftOwner = "";
        signedIn = true;
        if (rememberOnSuccess) {
            rememberOnSuccess = false;
            rememberVerified();
        }
        total = batch.total;
        nextBefore = batch.nextBefore;
        if (batch.storageUnavailable)
            message =
                    t(
                            "Device folders are unavailable. Showing the server inbox.",
                            "此手機的資料夾無法使用，目前顯示伺服器收件匣。");
        if (!more) {
            abbreviated = false;
            if (box == Box.INBOX && homeEnabled()) {
                homeFailed = false;
                headlines = batch;
                nextHomeCheck = SystemClock.elapsedRealtime() + 60000;
            }
            letters.clear();
            bodies.evictAll();
        }
        letters.addAll(batch.letters);
    }

    private void finishReceiving() {
        if (!receiving) return;
        receiving = false;
        MailClient.Letter chosen = priority;
        priority = null;
        if (chosen != null)
            a.shell.post(
                    () -> {
                        if (foreground
                                && serverReady()
                                && !server.selected()
                                && a.dialog == null
                                && current == null
                                && letters.contains(chosen)) read(chosen);
                    });
    }

    private String stamp(MailClient.Letter item, boolean full) {
        return stamp(item.time, full);
    }

    private String stamp(long timestamp, boolean full) {
        if (timestamp == 0) return "";
        ZonedDateTime when = Instant.ofEpochMilli(timestamp).atZone(Board.TAIPEI);
        String format =
                full
                        ? t("MMM d, uuuu · HH:mm", "uuuu年M月d日 HH:mm")
                        : when.toLocalDate().equals(a.today())
                                ? "HH:mm"
                                : when.getYear() == a.today().getYear()
                                        ? t("MMM d", "M月d日")
                                        : "uuuu/M/d";
        return when.format(DateTimeFormatter.ofPattern(format, a.zh ? Locale.TAIWAN : Locale.US));
    }

    private String subject(MailClient.Letter letter) {
        return letter.subject.isEmpty() ? t("(No subject)", "（無主旨）") : letter.subject;
    }

    private String from(MailClient.Letter letter) {
        if (letter.original == Box.DRAFTS || letter.original == Box.SENT)
            return letter.to.isEmpty() ? t("No recipient", "未填收件人") : letter.to;
        return letter.from.isEmpty() ? t("Unknown sender", "未知寄件者") : letter.from;
    }

    private String folderName(Box folder) {
        switch (folder) {
            case DRAFTS:
                return t("Drafts", "草稿");
            case SENT:
                return t("Sent", "寄件備份");
            case JUNK:
                return t("Junk", "垃圾郵件");
            case TRASH:
                return t("Trash", "垃圾桶");
            default:
                return t("Inbox", "收件匣");
        }
    }

    private String folderIcon(Box folder) {
        switch (folder) {
            case DRAFTS:
                return "FileText";
            case SENT:
                return "Send";
            case JUNK:
                return "ShieldAlert";
            case TRASH:
                return "Trash2";
            default:
                return "Inbox";
        }
    }

    private void openFolder(Box selected) {
        if (busy || !signedIn || connection == null) return;
        a.closeSheet();
        server.leave();
        closeReader();
        box = selected;
        inboxY = nextBefore = total = 0;
        filter = message = "";
        letters.clear();
        bodies.evictAll();
        refresh(false);
    }

    void folders() {
        server.interruptManual();
        if (!serverReady() || connection == null) return;
        LinearLayout p = a.sheet(t("Mail folders", "郵件資料夾"));
        a.add(p, a.truncate(a.note(connection.address), 2));
        a.space(p, 12);
        server.picker(p);
        LinearLayout list = a.add(p, a.card());
        for (Box folder : new Box[] {Box.INBOX, Box.DRAFTS, Box.SENT, Box.JUNK, Box.TRASH}) {
            a.menu(
                    list,
                    folder == box && !server.selected() ? "CheckCircle2" : folderIcon(folder),
                    folderName(folder),
                    folder == Box.INBOX
                            ? t("POP inbox and attachments", "POP 收件匣與附件")
                            : t("On this phone", "此手機"),
                    () -> openFolder(folder));
        }
        a.space(p, 13);
        a.add(
                p,
                a.note(
                        t(
                                "Folders saved on this phone stay separate from the server. Open"
                                        + " Webmail to manage the originals.",
                                "此手機儲存的資料夾與伺服器分開。請開啟網頁信箱管理原始郵件。")));
        a.space(p, 10);
        LinearLayout server = a.add(p, a.card());
        for (Box folder : new Box[] {Box.DRAFTS, Box.SENT, Box.JUNK, Box.TRASH}) {
            a.menu(
                    server,
                    "Globe",
                    folderName(folder),
                    t("NTU Webmail", "校方網頁信箱"),
                    () -> a.campus.serverFolder(folder.name().toLowerCase(Locale.ROOT)));
        }
    }

    private void serverFolder() {
        if (box == Box.INBOX) web();
        else a.campus.serverFolder(box.name().toLowerCase(Locale.ROOT));
    }

    boolean previewsEnabled() {
        return a.prefs.getBoolean("mailPreviews", true);
    }

    private void togglePreviews() {
        if (!serverReady()) return;
        a.closeSheet();
        boolean show = !previewsEnabled();
        a.prefs.edit().putBoolean("mailPreviews", show).apply();
        if (show && !server.selected()) refresh(false);
        else a.render(true);
    }

    void addPreview(LinearLayout words, String snippet) {
        if (snippet.isEmpty()) return;
        a.space(words, 4);
        TextView text = a.add(words, a.truncate(a.text(snippet, 13, 450, MUTED), 2));
        text.setSaveEnabled(false);
    }

    private void inbox() {
        LinearLayout tools = a.add(a.main, a.row());
        LinearLayout choice = a.fill(tools, a.row());
        choice.setMinimumHeight(a.dp(48));
        a.add(choice, a.truncate(a.title(folderName(box), 24), 1), WRAP, WRAP);
        a.space(choice, 6);
        a.add(choice, a.icon("ChevronDown", TEAL), 21, 21);
        a.hit(choice, folderName(box) + t(", switch folder", "，切換資料夾"), this::folders);
        choice.setEnabled(!busy);
        choice.setAlpha(busy ? .65f : 1f);
        FrameLayout refresh =
                a.fit(
                        tools,
                        a.tool(
                                "RefreshCw",
                                t("Refresh mail", "重新收信"),
                                busy ? MUTED : TEAL,
                                21,
                                48,
                                this::refresh));
        refresh.setEnabled(!busy);
        a.fit(tools, a.tool("Ellipsis", t("Mail options", "信箱選單"), INK, 21, 48, this::options));
        a.space(a.main, 8);
        LinearLayout account = a.add(a.main, a.row());
        a.add(account, a.icon("ShieldCheck", TEAL), 17, 17);
        a.space(account, 7);
        a.fill(account, a.truncate(a.text(connection.address, 14, 620, TEAL), 1));
        a.space(account, 9);
        a.fit(
                account,
                a.pill(
                        box == Box.INBOX
                                ? letters.size() + t(" loaded", " 封已載入")
                                : letters.size() + " / " + total,
                        TEAL,
                        MINT));
        if (box == Box.INBOX) {
            a.space(a.main, 9);
            server.shortcut(a.main);
        } else {
            a.space(a.main, 9);
            LinearLayout source = a.add(a.main, a.round(a.pad(a.row(), 12, 6), MINT, 12, 0));
            a.add(source, a.icon("LockKeyhole", TEAL), 16, 16);
            a.space(source, 7);
            a.fill(source, a.text(t("On this phone", "此手機"), 13, 640, TEAL));
            a.fit(source, a.linkButton(t("View in Webmail", "在網頁信箱查看"), this::serverFolder));
        }
        a.space(a.main, 13);
        LinearLayout bar = a.add(a.main, a.row());
        LinearLayout search = a.fill(bar, a.round(a.pad(a.row(), 13, 0, 0, 0), WHITE, 13, LINE));
        a.add(search, a.icon("Search", MUTED), 19, 19);
        EditText query = a.fill(search, new EditText(a));
        query.setBackground(null);
        query.setTextSize(14);
        query.setTypeface(a.font(510));
        query.setMinHeight(a.dp(48));
        a.pad(query, 9, 8);
        query.setTextColor(a.fg(INK));
        query.setHintTextColor(a.fg(MUTED));
        query.setSingleLine(true);
        query.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        query.setFilters(new InputFilter[] {new InputFilter.LengthFilter(150)});
        secure(query);
        boolean previews = previewsEnabled();
        query.setHint(
                previews
                        ? t("Search loaded mail", "搜尋已載入的郵件")
                        : box == Box.SENT || box == Box.DRAFTS
                                ? t("Recipient or subject", "搜尋收件人或主旨")
                                : t("Sender or subject", "搜尋寄件人或主旨"));
        query.setText(filter);
        query.setSelection(query.length());
        query.setOnEditorActionListener(
                (v, action, event) -> {
                    if (action != EditorInfo.IME_ACTION_SEARCH) return false;
                    dismissKeyboard(v);
                    return true;
                });
        FrameLayout clear =
                a.fit(
                        search,
                        a.tool(
                                "X",
                                t("Clear search", "清除搜尋"),
                                MUTED,
                                18,
                                48,
                                () -> {
                                    query.setText("");
                                    dismissKeyboard(query);
                                }));
        composeButton(bar);
        notice();
        if (busy) loading(a.main);
        a.space(a.main, 13);
        LinearLayout list = a.add(a.main, a.card());
        List<String> matches = new ArrayList<>();
        List<View> rows = new ArrayList<>();
        List<View> dividers = new ArrayList<>();
        for (MailClient.Letter item : letters) {
            String snippet = previews ? opened.getOrDefault(item.key, item.preview) : "";
            matches.add(
                    String.join("\n", item.subject, item.from, item.address, item.to, snippet)
                            .toLowerCase(Locale.ROOT));
            a.rule(list);
            dividers.add(list.getChildAt(list.getChildCount() - 1));
            LinearLayout row = a.add(list, a.pad(a.row(), 12, 14));
            rows.add(row);
            boolean read = item.original != Box.INBOX || opened.containsKey(item.key);
            FrameLayout badge =
                    a.add(row, a.round(new FrameLayout(a), read ? FAINT : MINT, 20, 0), 39, 39);
            String name = from(item);
            TextView initial =
                    a.text(
                            name.substring(0, name.offsetByCodePoints(0, 1))
                                    .toUpperCase(Locale.ROOT),
                            16,
                            730,
                            read ? MUTED : TEAL);
            a.place(badge, initial, WRAP, WRAP, Gravity.CENTER, 0, 0);
            a.space(row, 11);
            LinearLayout text = a.fill(row, a.column());
            LinearLayout first = a.add(text, a.row());
            a.fill(first, a.truncate(a.text(name, 14, read ? 565 : 725, INK), 1));
            a.space(first, 7);
            a.fit(first, a.text(stamp(item, false), 12, 530, MUTED));
            a.space(text, 5);
            a.add(
                    text,
                    a.truncate(a.text(subject(item), 14, read ? 470 : 610, read ? MUTED : INK), 2));
            addPreview(text, snippet);
            String description = name + ", " + subject(item) + ", " + stamp(item, true);
            a.hit(
                    row,
                    snippet.isEmpty() ? description : description + ", " + snippet,
                    () -> read(item));
            row.setEnabled(!busy || receiving && priority == null);
        }
        TextView empty = a.add(list, a.pad(a.note(""), 16, 18));
        empty.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        // Filtering the already loaded text never touches the network or replaces the editor.
        Runnable apply =
                () -> {
                    String needle = filter.trim().toLowerCase(Locale.ROOT);
                    clear.setVisibility(filter.isEmpty() ? View.GONE : View.VISIBLE);
                    int count = 0;
                    for (int i = 0; i < matches.size(); i++) {
                        boolean show = matches.get(i).contains(needle);
                        dividers.get(i).setVisibility(show && count > 0 ? View.VISIBLE : View.GONE);
                        rows.get(i).setVisibility(show ? View.VISIBLE : View.GONE);
                        if (show) count++;
                    }
                    empty.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
                    if (count == 0)
                        empty.setText(
                                needle.isEmpty()
                                        ? busy
                                                ? t("Loading messages…", "正在載入郵件…")
                                                : nextBefore > 0
                                                        ? t(
                                                                "Load older messages to see more.",
                                                                "請載入較早的郵件。")
                                                        : !message.isEmpty()
                                                                ? t(
                                                                        "Refresh to try again.",
                                                                        "請重新整理以再試一次。")
                                                                : t(
                                                                        "This folder is empty.",
                                                                        "此資料夾尚無郵件。")
                                        : t(
                                                "No matches among loaded messages.",
                                                "已載入的信件中沒有符合的結果。"));
                };
        apply.run();
        query.addTextChangedListener(
                new TextWatcher() {
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    public void onTextChanged(CharSequence s, int start, int before, int count) {}

                    public void afterTextChanged(Editable s) {
                        if (!signedIn || !query.isAttachedToWindow()) return;
                        filter = s.toString();
                        apply.run();
                    }
                });
        if (!busy && nextBefore > 0) {
            a.space(a.main, 10);
            a.add(a.main, a.linkButton(t("Load older messages", "載入較早的郵件"), () -> refresh(true)));
        }
    }

    void composeButton(LinearLayout bar) {
        a.space(bar, 9);
        String action = draft() ? t("Resume draft", "繼續編輯草稿") : t("Compose", "撰寫郵件");
        LinearLayout compose = a.fit(bar, a.round(a.pad(a.row(), 14, 12), TEAL, 13, 0));
        compose.setMinimumHeight(a.dp(48));
        a.add(compose, a.icon(draft() ? "FileText" : "SquarePen", WHITE), 20, 20);
        boolean wide =
                a.contentWidth() >= 360 && a.getResources().getConfiguration().fontScale <= 1.1f;
        if (wide) {
            a.space(compose, 7);
            a.fit(compose, a.text(draft() ? t("Draft", "草稿") : t("Compose", "寫信"), 14, 680, WHITE));
        }
        a.hit(compose, action, () -> compose(null));
        compose.setEnabled(!busy);
        if (busy) compose.setAlpha(.55f);
    }

    void options() {
        server.interruptManual();
        LinearLayout p = a.sheet(t("Mail options", "信箱選單"));
        a.add(p, a.note(connection.address));
        a.space(p, 14);
        LinearLayout list = a.add(p, a.card());
        if (!busy) a.menu(list, "FolderOpen", t("Mail folders", "郵件資料夾"), this::folders);
        if (!busy)
            a.menu(list, "CloudDownload", t("Sync all server folders", "同步所有伺服器資料夾"), server::sync);
        if (!busy)
            a.menu(
                    list,
                    "MailOpen",
                    previewsEnabled()
                            ? t("Hide message previews", "隱藏郵件預覽")
                            : t("Show message previews", "顯示郵件預覽"),
                    previewsEnabled()
                            ? t("Fetch only headers on the next inbox refresh", "下次收信時只讀取郵件標頭")
                            : t("Include up to two lines below each subject", "在主旨下方顯示最多兩行內文"),
                    this::togglePreviews);
        a.menu(
                list,
                "House",
                homeEnabled()
                        ? t("Hide new mail on Home", "隱藏首頁新郵件")
                        : t("Show new mail on Home", "在首頁顯示新郵件"),
                t(
                        "Sender and subject of new messages since your last visit",
                        "顯示上次離開後收到的新郵件寄件人與主旨"),
                this::toggleHome);
        server.readOption(list);
        a.menu(list, "Globe", t("Official Webmail", "校方網頁信箱"), this::web);
        a.menu(list, "CircleHelp", t("About mail", "關於信箱"), this::help);
        autoLoginRow(list);
        if (draft() && !busy)
            a.menu(
                    list,
                    "Trash2",
                    t("Discard unsaved changes", "捨棄未儲存的變更"),
                    () ->
                            a.confirm(
                                    t("Discard unsaved changes?", "捨棄未儲存的變更？"),
                                    t(
                                            "Saved drafts on this phone will remain unchanged.",
                                            "此手機已儲存的草稿維持原狀。"),
                                    t("Discard", "捨棄"),
                                    true,
                                    () -> {
                                        clearDraft();
                                        a.render(true);
                                    }));
        a.menu(
                list,
                "LogOut",
                t("Sign out of native mail", "登出原生信箱"),
                () ->
                        a.confirm(
                                t("Sign out?", "登出？"),
                                shared()
                                        ? t(
                                                "Turn off shared login for Mail and discard unsaved"
                                                    + " changes. Encrypted folders stay on this"
                                                    + " phone. Other services keep their settings.",
                                                "停用信箱共用登入並捨棄未儲存的內容。加密資料夾仍留在此手機，其他服務的設定不變。")
                                        : t(
                                                "Remove the saved mail login and discard unsaved"
                                                    + " changes. Encrypted folders stay on this"
                                                    + " phone. Webmail stays signed in separately.",
                                                "移除儲存的信箱帳密並捨棄未儲存的內容。加密資料夾仍留在此手機，網頁信箱仍保持登入。"),
                                t("Sign out", "登出"),
                                true,
                                () -> {
                                    signOut();
                                    a.render(false);
                                }));
        a.menu(list, "ShieldCheck", t("Clear all sign-ins", "清除所有登入紀錄"), a.campus::clear);
    }

    private void read(MailClient.Letter item) {
        if (receiving && priority == null && letters.contains(item)) {
            priority = item;
            operation = t("Opening message…", "正在開啟郵件…");
            update(true);
            return;
        }
        if (busy) return;
        if (current == null) inboxY = a.scroll.getScrollY();
        closeReader();
        current = item;
        perform(
                t("Opening message…", "正在開啟郵件…"),
                false,
                item,
                false,
                c -> {
                    MailClient.Body cached = bodies.get(item);
                    MailClient.Body content = cached != null ? cached : c.read(item);
                    List<MailLink> targets = new ArrayList<>();
                    CharSequence styled = links.html(content.html, targets);
                    String plain =
                            content.plain.isEmpty() ? styled.toString().trim() : content.plain;
                    String snippet = MailClient.snippet(plain);
                    return () -> {
                        if (item.original == Box.INBOX && content.cacheBytes() <= bodies.maxSize())
                            bodies.put(item, content);
                        body = plain;
                        formatted = styled;
                        destinations = targets;
                        showFormatted = content.plain.isEmpty();
                        attached = content.attachments;
                        files = content.files;
                        readParent = content.parent;
                        clipped = content.clipped;
                        loaded = true;
                        opened.put(item.key, snippet);
                    };
                });
    }

    private void change(MailClient.Letter item, Box destination) {
        if (busy || current != item) return;
        if (draftSource != null && draftSource.key.equals(item.key)) {
            a.confirm(
                    t("Unsaved changes", "尚未儲存的變更"),
                    t("Save or discard your changes before moving this draft.", "移動草稿前，請先儲存或捨棄變更。"),
                    t("Resume draft", "繼續編輯草稿"),
                    false,
                    () -> compose(null));
            return;
        }
        boolean delete = destination == null;
        String target = delete ? "" : folderName(destination);
        a.confirm(
                delete
                        ? t("Delete this copy?", "刪除此副本？")
                        : t("Move to ", "移至") + target + t("?", "？"),
                delete
                        ? t(
                                "Permanently delete this message from this phone. This can’t be"
                                        + " undone.",
                                "從此手機永久刪除這封信件，此操作無法復原。")
                        : t(
                                "This only changes the folder on this phone. Mail on NTU’s server"
                                        + " stays where it is.",
                                "只會變更此手機的資料夾。臺大伺服器上的郵件維持原狀。"),
                delete ? t("Delete", "刪除") : t("Move", "移動"),
                delete,
                () -> {
                    if (current != item || busy) return;
                    perform(
                            delete ? t("Deleting…", "正在刪除…") : t("Moving…", "正在移動…"),
                            false,
                            null,
                            false,
                            c -> {
                                if (delete) c.remove(item);
                                else c.move(item, destination);
                                return () -> {
                                    closeReader();
                                    letters.remove(item);
                                    if (headlines != null)
                                        headlines.letters.removeIf(row -> row.key.equals(item.key));
                                    nextHomeCheck = 0;
                                    bodies.remove(item);
                                    if (box != Box.INBOX) total = Math.max(0, total - 1);
                                    if (!visible()) return;
                                    a.toast(
                                            delete
                                                    ? t("Deleted from this phone", "已從此手機刪除")
                                                    : t("Moved to ", "已移至") + target);
                                };
                            });
                });
    }

    private void editDraft(MailClient.Letter item) {
        if (!loaded || current != item || busy || item.box != Box.DRAFTS) return;
        if (draft() && (draftSource == null || !draftSource.key.equals(item.key))) {
            a.confirm(
                    t("Resume your current draft?", "繼續編輯目前的草稿？"),
                    t(
                            "Save or discard the message you’re writing before editing another"
                                    + " draft.",
                            "編輯另一封草稿前，請先儲存或捨棄目前的信件。"),
                    t("Resume draft", "繼續編輯草稿"),
                    false,
                    () -> compose(null));
            return;
        }
        if (!draft()) {
            clearDraft();
            draftSource = item;
            draftTo = item.to;
            draftSubject = item.subject;
            draftBody = body;
            parent = readParent;
        }
        compose(null);
    }

    private void reader() {
        final MailClient.Letter item = current;
        LinearLayout toolbar = a.add(a.main, a.row());
        boolean editing = box == Box.DRAFTS;
        boolean reply = item.original == Box.INBOX && !item.reply.isEmpty();
        a.fit(toolbar, a.tool("ArrowLeft", folderName(box), INK, 22, 48, this::back));
        a.fill(toolbar, a.title(editing ? t("Draft", "草稿") : t("Message", "郵件"), 20));
        if (!busy && editing && loaded)
            a.fit(
                    toolbar,
                    a.tool(
                            "SquarePen",
                            t("Edit draft", "編輯草稿"),
                            TEAL,
                            22,
                            48,
                            () -> editDraft(item)));
        if (!busy && reply)
            a.fit(
                    toolbar,
                    a.round(
                            a.tool(
                                    "Reply",
                                    t("Reply to ", "回覆 ") + item.reply,
                                    TEAL,
                                    22,
                                    48,
                                    () -> compose(item)),
                            MINT,
                            24,
                            0));
        a.fit(toolbar, a.tool("Globe", t("Webmail", "網頁信箱"), TEAL, 21, 48, this::web));
        a.space(a.main, 10);
        LinearLayout panel = a.add(a.main, a.pad(a.card(), 16, 17));
        a.add(panel, a.title(subject(item), 19));
        a.space(panel, 12);
        a.add(
                panel,
                a.text(
                        item.original == Box.INBOX ? from(item) : t("To ", "收件人 ") + from(item),
                        15,
                        680,
                        TEAL));
        if (item.original == Box.INBOX && !item.from.equals(item.address))
            a.add(panel, a.text(item.address, 13, 540, INK));
        a.space(panel, 4);
        a.add(panel, a.text(stamp(item, true), 12, 480, MUTED));
        a.space(panel, 13);
        a.rule(panel);
        if (busy) loading(panel);
        else if (loaded) {
            if (editing) {
                a.space(panel, 12);
                a.add(
                        panel,
                        a.round(
                                a.button(t("Edit draft", "編輯草稿"), true, () -> editDraft(item)),
                                TEAL,
                                12,
                                0));
            }
            if (!files.isEmpty()) {
                a.space(panel, 13);
                a.add(
                        panel,
                        a.text(t("Attachments", "附件") + "  ·  " + files.size(), 14, 670, TEAL));
                a.space(panel, 7);
                LinearLayout entries = a.add(panel, a.card());
                for (MailClient.Attachment file : files) preview.add(entries, file, this::web);
            }
            a.space(panel, 16);
            if (formatted.length() > 0) {
                a.fit(
                        panel,
                        a.linkButton(
                                showFormatted
                                        ? t("Show plain text", "顯示純文字")
                                        : t("Formatted preview", "預覽排版"),
                                () -> {
                                    showFormatted = !showFormatted;
                                    a.render(true);
                                }));
                a.space(panel, 6);
            }
            links.display(
                    panel,
                    showFormatted && formatted.length() > 0
                            ? formatted
                            : body.isEmpty() ? t("No message text.", "此郵件沒有文字內容。") : body,
                    destinations);
            if ((attached && files.isEmpty()) || clipped) {
                a.space(panel, 15);
                a.add(
                        panel,
                        a.note(
                                t(
                                        "Open Webmail for the complete message and attachments.",
                                        "請開啟網頁信箱查看完整信件和附件。")));
            }
        }
        notice();
        a.space(a.main, 12);
        LinearLayout actions = a.add(a.main, a.card());
        if (!busy && reply)
            a.menu(actions, "Reply", t("Reply", "回覆"), item.reply, () -> compose(item));
        a.menu(
                actions,
                "ListChecks",
                t("Create task from subject", "將主旨加入待辦"),
                () -> a.campus.addItem("", subject(item)));
        a.menu(actions, "MailOpen", t("Open Webmail", "開啟網頁信箱"), this::web);
        if (!busy && !message.isEmpty() && !loaded)
            a.menu(actions, "RefreshCw", t("Retry", "重試"), () -> read(item));
        if (!busy) {
            a.space(a.main, 14);
            a.add(a.main, a.text(t("On this phone", "此手機"), 14, 670, MUTED));
            a.space(a.main, 7);
            LinearLayout moves = a.add(a.main, a.card());
            if (box == Box.JUNK || box == Box.TRASH)
                a.menu(
                        moves,
                        "RotateCcw",
                        t("Restore to ", "還原至") + folderName(item.original),
                        () -> change(item, item.original));
            if (box == Box.INBOX)
                a.menu(
                        moves,
                        "ShieldAlert",
                        t("Move to Junk", "移至垃圾郵件"),
                        () -> change(item, Box.JUNK));
            if (box != Box.TRASH)
                a.menu(moves, "Trash2", t("Move to Trash", "移至垃圾桶"), () -> change(item, Box.TRASH));
            else if (item.original != Box.INBOX)
                a.menu(
                        moves,
                        "Trash2",
                        t("Delete from this phone", "從此手機刪除"),
                        () -> change(item, null));
        }
    }

    private void composeAddress(String address) {
        server.interruptManual();
        if (!serverReady() || !MailClient.recipient(address)) return;
        if (draft()) {
            a.toast(t("Finish your current draft first.", "請先完成目前的草稿。"));
            return;
        }
        draftTo = address;
        compose(null);
    }

    void suggestion() {
        a.go(MAIL);
        if (signedIn && !busy && !draft()) {
            draftTo = "secretariat@ntu.edu.tw";
            compose(null);
        } else
            a.toast(
                    t(
                            "Send suggestions to secretariat@ntu.edu.tw",
                            "行政興革意見請寄至 secretariat@ntu.edu.tw"));
    }

    private void saveDeviceDraft() {
        String to = draftTo, subject = draftSubject, text = draftBody, thread = parent;
        MailClient.Letter prior = draftSource;
        perform(
                t("Saving draft…", "正在儲存草稿…"),
                false,
                null,
                false,
                c -> {
                    c.saveDraft(to, subject, text, thread, prior);
                    return () -> {
                        clearDraft();
                        closeReader();
                        if (visible()) {
                            a.toast(t("Draft saved on this phone", "已將草稿儲存在此手機"));
                            openFolder(Box.DRAFTS);
                        } else if (box == Box.DRAFTS) refresh(false);
                    };
                });
    }

    private void submitMessage() {
        String to = draftTo, subject = draftSubject, text = draftBody, thread = parent;
        MailClient.Letter prior = draftSource;
        send(
                c -> {
                    boolean copied = c.send(to, subject, text, thread, prior);
                    return () -> {
                        clearDraft();
                        closeReader();
                        if (!copied) {
                            message =
                                    t(
                                            "Sent successfully. The Sent copy couldn’t be saved on"
                                                    + " this phone.",
                                            "已成功寄出，但無法在此手機儲存寄件備份。");
                        } else if (visible()) {
                            a.toast(t("Sent. A copy is saved on this phone.", "已寄出。此手機已儲存寄件備份。"));
                            openFolder(Box.SENT);
                        } else if (box == Box.SENT) refresh(false);
                    };
                });
    }

    private void compose(MailClient.Letter reply) {
        server.interruptManual();
        if (busy || connection == null || !signedIn) return;
        if (reply != null && draft() && !replyKey.equals(reply.key)) {
            a.confirm(
                    t("Keep editing your draft?", "繼續編輯草稿？"),
                    t(
                            "Save, send or discard your current draft before starting a new reply.",
                            "開始新回覆前，請先儲存、寄送或捨棄目前的草稿。"),
                    t("Resume draft", "繼續編輯草稿"),
                    false,
                    () -> compose(null));
            return;
        }
        boolean newReply = reply != null && !draft();
        if (newReply) {
            draftTo = reply.reply;
            String original = subject(reply);
            draftSubject =
                    MailClient.clean(
                            original.toLowerCase(Locale.ROOT).startsWith("re:")
                                    ? original
                                    : "Re: " + original,
                            250);
            parent = reply.id;
            replyKey = reply.key;
        }
        final String prefilledTo = draftTo, prefilledSubject = draftSubject;
        final MailClient active = connection;
        LinearLayout p =
                a.sheet(
                        draftSource != null
                                ? t("Edit draft", "編輯草稿")
                                : replyKey.isEmpty()
                                        ? t("Compose mail", "撰寫郵件")
                                        : t("Reply", "回覆"));
        Dialog editor = a.dialog;
        a.add(p, a.truncate(a.note(t("From ", "寄件者 ") + active.address), 2));
        a.space(p, 13);
        EditText to =
                a.field(p, t("To", "收件人"), draftTo, t("One email address", "一個電子郵件地址"), false, 254);
        to.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText topic =
                a.field(p, t("Subject", "主旨"), draftSubject, t("Subject", "主旨"), false, 250);
        EditText content =
                a.field(
                        p,
                        t("Message", "內容"),
                        draftBody,
                        t("Write a message…", "撰寫內容…"),
                        true,
                        48000);
        content.setMinLines(5);
        to.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        to.setNextFocusForwardId(topic.getId());
        topic.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        topic.setNextFocusForwardId(content.getId());
        secure(to);
        secure(topic);
        secure(content);
        EditText focus = draftTo.isEmpty() ? to : draftSubject.isEmpty() ? topic : content;
        focus.post(
                () -> {
                    if (connection != active
                            || a.dialog != editor
                            || !editor.isShowing()
                            || pausedAt > 0) return;
                    focus.requestFocus();
                    focus.setSelection(focus.length());
                    InputMethodManager keyboard = a.getSystemService(InputMethodManager.class);
                    if (keyboard != null)
                        keyboard.showSoftInput(focus, InputMethodManager.SHOW_IMPLICIT);
                });
        Runnable keep =
                () -> {
                    if (connection == active) {
                        draftTo = to.getText().toString().trim();
                        draftSubject = topic.getText().toString().trim();
                        draftBody = content.getText().toString();
                    }
                };
        boolean[] committing = {false}, saving = {false};
        editor.setOnDismissListener(
                which -> {
                    if (a.dialog == editor) a.dialog = null;
                    if (!committing[0] && connection == active) {
                        keep.run();
                        boolean unchanged =
                                draftSource != null
                                        && current != null
                                        && loaded
                                        && current.key.equals(draftSource.key)
                                        && draftTo.equals(draftSource.to)
                                        && draftSubject.equals(draftSource.subject)
                                        && draftBody.equals(body);
                        if (!draft()
                                || (unchanged && !saving[0])
                                || (newReply
                                        && !saving[0]
                                        && draftBody.isEmpty()
                                        && draftTo.equals(prefilledTo)
                                        && draftSubject.equals(prefilledSubject))) clearDraft();
                        else if (draft() && visible())
                            a.toast(t("Draft saved for this session.", "草稿已暫存至本次登入結束。"));
                        if (visible()) a.render(true);
                    }
                });
        a.add(
                p,
                a.note(
                        t(
                                "Save to Drafts to keep this message encrypted on this phone."
                                    + " Closing the editor keeps changes only for this session.",
                                "儲存至草稿可將郵件加密保存在此手機。直接關閉編輯器只會暫存至此次登入結束。")));
        a.space(p, 13);
        TextView review =
                a.add(
                        p,
                        a.button(
                                t("Review before sending", "確認寄送內容"),
                                true,
                                () -> {
                                    keep.run();
                                    if (!MailClient.recipient(draftTo)) {
                                        to.requestFocus();
                                        to.setError(
                                                t(
                                                        "Enter one valid email address.",
                                                        "請輸入一個有效的電子郵件地址。"));
                                        return;
                                    }
                                    if (draftSubject.isEmpty()
                                            || !draftSubject.equals(
                                                    MailClient.clean(draftSubject, 250))) {
                                        topic.requestFocus();
                                        topic.setError(t("Enter a valid subject.", "請輸入有效的主旨。"));
                                        return;
                                    }
                                    if (draftBody.trim().isEmpty()) {
                                        content.requestFocus();
                                        content.setError(t("Write a message.", "請輸入信件內容。"));
                                        return;
                                    }
                                    String prompt =
                                            t("Send to ", "收件人 ") + draftTo + "\n\n" + draftSubject;
                                    if (uncertain)
                                        prompt =
                                                t(
                                                                "A previous delivery was"
                                                                    + " unconfirmed. Sending again"
                                                                    + " may create a"
                                                                    + " duplicate.\n\n",
                                                                "上次寄送結果未確認，重寄可能造成重複信件。\n\n")
                                                        + prompt;
                                    AlertDialog dialog =
                                            new AlertDialog.Builder(a)
                                                    .setTitle(t("Send this message?", "確定寄送？"))
                                                    .setMessage(prompt)
                                                    .setNegativeButton(
                                                            t("Keep editing", "繼續編輯"), null)
                                                    .setPositiveButton(
                                                            t("Send", "寄送"),
                                                            (d, i) -> {
                                                                if (connection != active || busy)
                                                                    return;
                                                                committing[0] = true;
                                                                a.closeSheet();
                                                                submitMessage();
                                                            })
                                                    .create();
                                    confirmation = dialog;
                                    dialog.setOnDismissListener(
                                            which -> {
                                                if (confirmation == dialog) confirmation = null;
                                            });
                                    dialog.show();
                                    dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                                            .setFilterTouchesWhenObscured(true);
                                }));
        a.round(review, TEAL, 12, 0);
        review.setFilterTouchesWhenObscured(true);
        a.space(p, 7);
        TextView save =
                a.add(
                        p,
                        a.button(
                                t("Save to Drafts", "儲存至草稿"),
                                false,
                                () -> {
                                    if (busy || connection != active || a.dialog != editor) return;
                                    keep.run();
                                    if (!draftTo.isEmpty() && !MailClient.recipient(draftTo)) {
                                        to.requestFocus();
                                        to.setError(
                                                t(
                                                        "Enter one email address or leave it"
                                                                + " blank.",
                                                        "請輸入一個電子郵件地址或留白。"));
                                        return;
                                    }
                                    if (!draftSubject.equals(MailClient.clean(draftSubject, 250))) {
                                        topic.requestFocus();
                                        topic.setError(t("Enter a valid subject.", "請輸入有效的主旨。"));
                                        return;
                                    }
                                    if (draftTo.isEmpty()
                                            && draftSubject.isEmpty()
                                            && draftBody.trim().isEmpty()) {
                                        content.requestFocus();
                                        content.setError(
                                                t("Add some text before saving.", "儲存前請先輸入內容。"));
                                        return;
                                    }
                                    committing[0] = true;
                                    a.closeSheet();
                                    saveDeviceDraft();
                                }));
        save.setFilterTouchesWhenObscured(true);
        a.space(p, 4);
        a.add(
                p,
                a.linkButton(
                        t("Save draft for this session", "本次登入期間暫存草稿"),
                        () -> {
                            saving[0] = true;
                            a.closeSheet();
                        }));
    }
}
