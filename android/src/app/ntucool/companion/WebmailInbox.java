package app.ntucool.companion;

import static app.ntucool.companion.Campus.*;
import static app.ntucool.companion.Design.*;
import static app.ntucool.companion.WebmailSnapshot.*;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONObject;

import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Session-only, native display of verified server folders. Local POP and encrypted drafts are
 * separate. Remote messages have no move, delete, flag or draft overwrite operations.
 */
final class WebmailInbox {
    private static final String ASK_BEFORE_READ = "mailAskBeforeRead";
    private final StudentActivity a;
    private final Mailbox mail;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<String, WebmailSnapshot> folders = new LinkedHashMap<>();
    private final Map<String, WebmailSnapshot> incoming = new LinkedHashMap<>();
    // Row identity scopes a body to one folder in one verified snapshot, including
    // servers which reuse the same message ID in several folders.
    private final Map<Row, WebmailMessage> recent =
            new LinkedHashMap<Row, WebmailMessage>(8, .75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Row, WebmailMessage> oldest) {
                    return size() > 6;
                }
            };
    private String selected = "", query = "", stamp = "", warning = "";
    private WebmailMessage message;
    private WebmailMessage.File attachment;
    private Row request, opened;
    private boolean running, stayLocal;
    private WebmailConnection connection;
    private LinearLayout status, summary;
    private boolean manualIssue;
    private TextView count;
    private int problem, loginResult;
    private Runnable retry;
    private boolean authorizing;
    private int generation;
    private long lastAuto;
    private int scroll;

    WebmailInbox(StudentActivity a, Mailbox owner) {
        this.a = a;
        mail = owner;
    }

    private String t(String en, String zh) {
        return a.t(en, zh);
    }

    boolean selected() {
        return folders.containsKey(selected);
    }

    boolean reading() {
        return opened != null;
    }

    boolean running() {
        return running;
    }

    boolean blocking() {
        return running && !stayLocal;
    }

    void reset() {
        stop();
        generation++;
        problem = loginResult = 0;
        authorizing = false;
        retry = null;
        lastAuto = 0;
        summary = null;
        ui.removeCallbacksAndMessages(null);
        folders.clear();
        recent.clear();
        incoming.clear();
        leave();
        running = stayLocal = false;
        request = null;
        stamp = warning = "";
    }

    void leave() {
        if (running) cancel();
        if (retry != null) {
            warning = "";
            problem = 0;
        }
        retry = null;
        manualIssue = false;
        selected = query = "";
        message = null;
        attachment = null;
        opened = null;
        scroll = 0;
    }

    void pause() {
        if (running) cancel();
    }

    void detach() {
        pause();
        status = summary = null;
    }

    // A user action takes precedence over an explicit request. Automatic refresh can
    // continue in the inbox while a local message is being read.
    void interruptManual() {
        if (blocking()) cancel();
    }

    private void cancel() {
        if (running) complete(CANCELLED);
    }

    private void stop() {
        running = false;
        if (connection != null) connection.close();
        connection = null;
        if (status != null) status.removeAllViews();
        count = null;
    }

    void afterInbox(boolean first) {
        if (!a.sync.saved.studentWebmail() || a.campus.provider() != 0 || running) return;
        long now = SystemClock.elapsedRealtime();
        if (first && lastAuto != 0 && now - lastAuto < 60000) return;
        int token = generation;
        ui.postDelayed(
                () -> {
                    if (token != generation
                            || !mail.readyForAutomaticSync()
                            || !a.sync.saved.studentWebmail()
                            || a.campus.provider() != 0
                            || running
                            || selected()
                            || a.getCurrentFocus() instanceof EditText) return;
                    lastAuto = SystemClock.elapsedRealtime();
                    start(null, true);
                },
                first ? 450 : 0);
    }

    void sync() {
        start(null, false);
    }

    private void start(Row row, boolean stay) {
        start(row, stay, null);
    }

    private void start(Row row, boolean stay, WebmailMessage.File file) {
        if (file != null) interruptManual();
        MailClient client = mail.serverClient();
        if (client == null || authorizing || a.campus.provider() == 2) return;
        if (row != null && (!selected() || !folders.get(selected).rows.contains(row))) return;
        if (file != null && (row != opened || message == null || message.get(file.part) != file))
            return;
        Bundle data = credentials(client);
        if (data == null) return;
        if (running) cancel();
        a.closeSheet();
        attachment = file;
        request = row;
        stayLocal = stay;
        data.putInt("provider", a.campus.provider());
        data.putString("mailFolder", row == null ? "" : selected);
        data.putString("mailUid", row == null ? "" : row.id);
        if (file != null) {
            data.putString("mailPart", file.part);
            data.putString("mailName", file.name);
        }
        final int token = ++generation;
        running = true;
        warning = "";
        problem = 0;
        retry = null;
        incoming.clear();
        manualIssue = false;
        refreshStatus();
        refreshShortcut();
        connection =
                new WebmailConnection(
                        a,
                        data,
                        (code, payload, part) -> {
                            if (!running || token != generation) return;
                            if (a.isDestroyed() || a.isFinishing() || !mail.serverOwner(client)) {
                                reset();
                                return;
                            }
                            // A link review or another user action may now own the screen.
                            if (code != ACCOUNT && !stayLocal && a.dialog != null) {
                                cancel();
                                return;
                            }
                            try {
                                if (code == FOLDER || code == MESSAGE) {
                                    String raw =
                                            payload == null ? null : payload.getString("snapshot");
                                    if (raw == null || raw.length() > MAX_CHARS)
                                        throw new IllegalArgumentException();
                                    JSONObject snapshot = new JSONObject(raw);
                                    if (code == FOLDER) {
                                        if (row != null || incoming.size() >= MAX_FOLDERS)
                                            throw new IllegalArgumentException();
                                        WebmailSnapshot folder = new WebmailSnapshot(snapshot);
                                        if (incoming.put(folder.id, folder) != null)
                                            throw new IllegalArgumentException();
                                        if (count != null)
                                            count.setText(
                                                    t("Folders loaded · ", "已載入資料夾 · ")
                                                            + incoming.size());
                                    } else {
                                        if (row == null
                                                || !selected()
                                                || file != null
                                                || opened != null)
                                            throw new IllegalArgumentException();
                                        message = new WebmailMessage(snapshot);
                                        opened = row;
                                    }
                                } else {
                                    if (code == COMPLETE && file != null && part == null)
                                        code = DENIED;
                                    complete(code);
                                    if (part != null
                                            && code == COMPLETE
                                            && opened == row
                                            && mail.serverOwner(client)) mail.showServerFile(part);
                                }
                            } catch (Exception ignored) {
                                complete(DENIED);
                            }
                        });
        connection.start();
    }

    // Keep progress in the existing window, above the scroll area. A slow request
    // must not take focus, reset scroll, or depend on dismissing another window.
    void progress(LinearLayout parent) {
        // The previous inbox may now be detached, for example after opening a message.
        summary = null;
        status = a.add(parent, a.column());
        refreshStatus();
    }

    private void refreshStatus() {
        count = null;
        if (status == null) return;
        status.removeAllViews();
        if (!blocking()) {
            if (manualIssue && retry != null) notice(status);
            return;
        }
        LinearLayout row = a.add(status, a.pad(a.row(), a.gutter(), 3));
        row.setBackgroundColor(a.bg(MINT));
        a.add(row, new ProgressBar(a), 20, 20);
        a.space(row, 10);
        String label =
                attachment != null
                        ? t("Opening attachment…", "正在開啟附件…")
                        : request != null
                                ? t("Opening message…", "正在開啟郵件…")
                                : incoming.isEmpty()
                                        ? t("Syncing NTU folders…", "正在同步臺大信件匣…")
                                        : t("Folders loaded · ", "已載入資料夾 · ") + incoming.size();
        count = a.fill(row, a.text(label, 14, 640, TEAL));
        count.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        a.fit(row, a.linkButton(t("Cancel", "取消"), this::cancel));
    }

    private static Bundle credentials(MailClient client) {
        String proof = UUID.randomUUID().toString();
        String binding = WebmailSnapshot.binding(proof, client.user);
        if (binding.isEmpty()) return null;
        Bundle data = new Bundle();
        data.putString("mailChallenge", proof);
        data.putString("mailBinding", binding);
        return data;
    }

    // Sign-in returns a verified result. Only "Open original" requests a mailbox page.
    boolean attach(Intent intent, MailClient client) {
        Bundle data = credentials(client);
        if (data == null) return false;
        intent.putExtras(data);
        if ("signin".equals(intent.getStringExtra("serverFolder"))) {
            if (retry == null || authorizing) return false;
            authorizing = true;
            return true;
        }
        if (!selected()) return false;
        intent.putExtra("mailFolder", selected)
                .putExtra("mailUid", opened == null ? "" : opened.id);
        return true;
    }

    void signedIn(int status) {
        if (authorizing) loginResult = status;
    }

    void resume() {
        if (!authorizing || loginResult == 0) return;
        int status = loginResult;
        authorizing = false;
        loginResult = 0;
        if (status == ACCOUNT) {
            complete(ACCOUNT);
        } else if (retry != null && status == COMPLETE) {
            retry.run();
        } else if (retry != null && status != CANCELLED) {
            // The failed operation has already completed. Keep its original target
            // (including an attachment) and the reader open for another sign-in.
            warning = t("Sign-in didn’t finish. Try signing in again.", "登入未完成，請重新登入。");
            if (StudentActivity.MAIL.equals(a.page)) a.render(true);
        }
    }

    private void complete(int code) {
        boolean background = stayLocal;
        stop();
        if ((code == TIMEOUT || code == UNAVAILABLE) && !incoming.isEmpty()) code = PARTIAL;
        problem = code;
        boolean followUp =
                code == SIGN_IN
                        || code == UNAVAILABLE
                        || code == TIMEOUT
                        || code == DENIED
                        || code == ENGINE;
        manualIssue = followUp && !background;
        if (followUp) {
            Row row = request;
            WebmailMessage.File part = attachment;
            retry = () -> start(row, background, part);
        } else retry = null;
        boolean valid = code == COMPLETE || code == PARTIAL;
        boolean file = attachment != null;
        if (file && code != ACCOUNT && opened == request) {
            // Keep the message readable if the file changed, is too large, or was cancelled.
            if (code != COMPLETE && code != CANCELLED)
                warning =
                        t(
                                "Couldn’t preview this file. Open Webmail to check the attachment.",
                                "無法預覽此檔案，請至網頁信箱查看附件。");
        } else if (request == null && valid && !incoming.isEmpty()) {
            recent.clear();
            if (code == PARTIAL) {
                // Keep previously loaded folders when a later page times out. Never mix
                // snapshots after an account mismatch or exceed the normal folder bound.
                for (WebmailSnapshot prior : folders.values()) {
                    if (incoming.size() == MAX_FOLDERS) break;
                    incoming.putIfAbsent(prior.id, prior);
                }
            }
            folders.clear();
            folders.putAll(incoming);
            if (!selected() && !stayLocal) {
                selected = folders.keySet().iterator().next();
                for (WebmailSnapshot box : folders.values())
                    if ("inbox".equals(box.kind)) {
                        selected = box.id;
                        break;
                    }
            }
            opened = null;
            query = "";
            message = null;
            stamp =
                    LocalTime.now(ZoneId.systemDefault())
                            .format(DateTimeFormatter.ofPattern("HH:mm"));
            if (code == PARTIAL)
                warning =
                        t(
                                "Some folders didn’t refresh. Earlier messages may still be shown.",
                                "部分資料夾未能更新，可能仍會顯示先前載入的郵件。");
        } else if (request == null || !valid || opened != request) {
            opened = null;
            message = null;
            if (code == ACCOUNT) {
                recent.clear();
                folders.clear();
                leave();
                stamp = "";
                warning =
                        t(
                                "Webmail is signed in to a different account. Sign out in Webmail"
                                        + " and sync again.",
                                "網頁信箱登入了其他帳號。請先在網頁信箱登出後重新同步。");
            } else if (code == CANCELLED) warning = "";
            else if (code == MISSING)
                warning =
                        t(
                                "This message is no longer on the displayed page. Refresh or open"
                                        + " Webmail.",
                                "目前頁面找不到此信件。請重新整理或開啟網頁信箱。");
            else
                warning =
                        t(
                                "Couldn’t verify this Webmail view. Open Webmail or try syncing"
                                        + " again.",
                                "無法確認此網頁信箱畫面。請開啟網頁信箱或重新同步。");
        }
        // Reuse the text of a message the user already chose to open. Never follow
        // a message link during folder sync just to obtain a preview.
        if (code == COMPLETE && !file && opened != null && message != null) {
            opened.unread = false;
            recent.put(opened, message);
            if (!message.body.isEmpty()) opened.preview = MailClient.snippet(message.body);
        }
        if (code == SIGN_IN) warning = t("Sign in to NTU Webmail to continue.", "請登入臺大網頁信箱後繼續。");
        else if (code == TIMEOUT)
            warning = t("Webmail took too long to respond. Try again.", "網頁信箱回應逾時，請再試一次。");
        else if (code == ENGINE)
            warning =
                    t(
                            "Update Android System WebView or Chrome to sync server folders.",
                            "請更新 Android System WebView 或 Chrome 後再同步伺服器資料夾。");
        else if (code == UNAVAILABLE)
            warning =
                    t(
                            "Couldn’t reach Webmail. Check your connection and try again.",
                            "無法連線至網頁信箱，請確認網路後再試一次。");
        incoming.clear();
        request = null;
        attachment = null;
        stayLocal = false;
        if (!StudentActivity.MAIL.equals(a.page) || a.isFinishing() || a.isDestroyed()) return;
        if (background || code == CANCELLED) refreshShortcut();
        else a.render(file && opened != null || followUp);
    }

    private String label(WebmailSnapshot box) {
        switch (box.kind) {
            case "inbox":
                return t("Inbox", "收件匣");
            case "drafts":
                return t("Drafts", "草稿");
            case "sent":
                return t("Sent", "寄件備份");
            case "junk":
                return t("Junk", "垃圾郵件");
            case "trash":
                return t("Trash", "垃圾桶");
            default:
                return box.label.isEmpty() ? box.id : box.label;
        }
    }

    private String icon(String kind) {
        switch (kind) {
            case "inbox":
                return "Inbox";
            case "drafts":
                return "FileText";
            case "sent":
                return "Send";
            case "junk":
                return "ShieldAlert";
            case "trash":
                return "Trash2";
            default:
                return "FolderOpen";
        }
    }

    private void notice(LinearLayout parent) {
        if (warning.isEmpty() || (manualIssue && retry != null && parent != status)) return;
        if (parent == status) {
            parent = a.add(status, a.pad(a.column(), a.gutter(), 4));
            parent.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        } else a.space(parent, 10);
        a.add(
                parent,
                a.round(a.pad(a.text(warning, 14, 560, 0xff87451a), 12, 10), 0xfffff1df, 12, 0));
        if (retry != null) {
            boolean signIn = problem == SIGN_IN;
            LinearLayout actions = a.add(parent, a.row());
            a.fill(
                    actions,
                    a.linkButton(
                            signIn ? t("Sign in and retry", "登入後重試") : t("Retry", "重試"),
                            signIn ? () -> a.campus.serverFolder("signin") : retry));
            if (manualIssue)
                a.fit(
                        actions,
                        a.linkButton(
                                t("Dismiss", "關閉"),
                                () -> {
                                    retry = null;
                                    warning = "";
                                    problem = 0;
                                    refreshStatus();
                                    refreshShortcut();
                                }));
        } else if (problem == ACCOUNT) {
            a.add(
                    parent,
                    a.linkButton(
                            t("Open NTU Webmail", "開啟臺大網頁信箱"),
                            () -> a.campus.open(a.campus.mailUrl())));
        }
    }

    void shortcut(LinearLayout parent) {
        summary = a.add(parent, a.column());
        refreshShortcut();
    }

    private void refreshShortcut() {
        LinearLayout parent = summary;
        if (parent == null) return;
        parent.removeAllViews();
        // The pinned status already offers Cancel or Retry for a manual sync.
        if (blocking() || (manualIssue && retry != null)) return;
        if (running) {
            LinearLayout line = a.add(parent, a.round(a.pad(a.row(), 12, 6), MINT, 12, 0));
            a.add(line, new ProgressBar(a), 20, 20);
            a.space(line, 10);
            a.fill(line, a.text(t("Syncing NTU folders…", "正在同步臺大信件匣…"), 14, 640, TEAL));
            a.fit(line, a.linkButton(t("Cancel", "取消"), this::cancel));
            return;
        }
        LinearLayout link = a.add(parent, a.round(a.pad(a.row(), 12, 9), MINT, 12, 0));
        a.add(link, a.icon("CloudDownload", TEAL), 20, 20);
        a.space(link, 10);
        LinearLayout info = a.fill(link, a.column());
        a.add(
                info,
                a.text(
                        folders.isEmpty()
                                ? t("Sync server folders", "同步伺服器資料夾")
                                : t("NTU server folders", "臺大伺服器資料夾"),
                        14,
                        680,
                        TEAL));
        a.add(
                info,
                a.text(
                        folders.isEmpty()
                                ? t("Drafts, Sent, Junk, Trash and more", "草稿、寄件備份、垃圾郵件與更多")
                                : folders.size() + t(" folders · ", " 個資料夾 · ") + stamp,
                        12,
                        510,
                        TEAL));
        a.add(link, a.icon("ChevronRight", TEAL), 18, 18);
        a.hit(link, null, folders.isEmpty() ? this::sync : mail::folders);
        link.setEnabled(!running && mail.serverReady());
        notice(parent);
    }

    void picker(LinearLayout p) {
        a.section(p, t("NTU server", "臺大伺服器"), a.linkButton(t("Sync all", "全部同步"), this::sync));
        if (folders.isEmpty()) {
            a.add(
                    p,
                    a.note(
                            t(
                                    "Sync to see recent messages from your NTU Webmail folders. You"
                                            + " may be asked to sign in.",
                                    "同步後可查看臺大網頁信箱各資料夾的近期信件。可能需要另行登入。")));
        } else {
            LinearLayout list = a.add(p, a.card());
            for (String kind : new String[] {"inbox", "drafts", "sent", "junk", "trash", ""})
                for (WebmailSnapshot folder : folders.values())
                    if (kind.equals(folder.kind)) {
                        String count = folder.rows.size() + (folder.more ? "+" : "");
                        a.menu(
                                list,
                                folder.id.equals(selected) ? "CheckCircle2" : icon(kind),
                                label(folder) + "  ·  " + count,
                                () -> {
                                    if (!mail.serverReady()) return;
                                    a.closeSheet();
                                    leave();
                                    selected = folder.id;
                                    a.render(false);
                                });
                    }
        }
        notice(p);
        a.space(p, 12);
        a.section(p, t("Native mail", "原生信箱"), null);
    }

    boolean back() {
        if (blocking()) {
            cancel();
            return true;
        }
        if (!selected()) return false;
        if (opened != null) {
            opened = null;
            message = null;
            attachment = null;
            warning = "";
            retry = null;
            problem = 0;
            a.render(false);
            android.widget.ScrollView root = a.scroll;
            int y = scroll;
            root.post(
                    () -> {
                        if (a.scroll == root) root.scrollTo(0, y);
                    });
        } else if (!query.isEmpty()) {
            query = "";
            a.render(false);
        } else {
            leave();
            a.render(false);
        }
        return true;
    }

    private void original(WebmailSnapshot folder) {
        interruptManual();
        if (selected() && folder.id.equals(selected) && mail.serverReady())
            a.campus.serverFolder("selected");
    }

    private String subject(Row row) {
        return row.subject.isEmpty() ? t("(No subject)", "（無主旨）") : row.subject;
    }

    private boolean askBeforeRead() {
        return a.prefs.getBoolean(ASK_BEFORE_READ, true);
    }

    private void askBeforeRead(boolean ask) {
        a.prefs.edit().putBoolean(ASK_BEFORE_READ, ask).apply();
    }

    void readOption(LinearLayout options) {
        if (options.getChildCount() > 0) a.rule(options);
        LinearLayout area = a.add(options, a.pad(a.column(), 12, 5));
        CheckBox ask =
                a.loginCheck(
                        area,
                        t("Ask before opening unread mail", "開啟未讀郵件前先詢問"),
                        askBeforeRead(),
                        TEAL);
        ask.setOnCheckedChangeListener((box, checked) -> askBeforeRead(checked));
        a.add(
                area,
                a.pad(
                        a.note(
                                t(
                                        "Opening a server message may mark it as read at NTU.",
                                        "開啟伺服器上的郵件可能會在臺大信箱標記為已讀。")),
                        36,
                        0,
                        4,
                        7));
    }

    private void select(WebmailSnapshot folder, Row row) {
        interruptManual();
        if (mail.serverClient() == null
                || running
                || folders.get(selected) != folder
                || !folder.rows.contains(row)) return;
        if (row.id.isEmpty()) {
            a.confirm(
                    t("Open Webmail?", "開啟網頁信箱？"),
                    t(
                            "NTU didn’t provide a readable message link here. Open the official"
                                    + " folder to read it.",
                            "臺大未提供可在此讀取的郵件連結。請至校方信件匣閱讀。"),
                    t("Open Webmail", "開啟網頁信箱"),
                    false,
                    () -> original(folder));
            return;
        }
        scroll = a.scroll.getScrollY();
        WebmailMessage cached = recent.get(row);
        if (cached != null) {
            opened = row;
            message = cached;
            warning = "";
            retry = null;
            problem = 0;
            a.render(false);
            return;
        }
        if (!row.unread || !askBeforeRead()) {
            start(row, false);
            return;
        }
        LinearLayout panel = a.sheet(t("Open unread message?", "開啟未讀郵件？"));
        a.add(panel, a.note(t("NTU Webmail may mark this message as read.", "臺大網頁信箱可能將此信件標記為已讀。")));
        a.space(panel, 10);
        CheckBox skip = a.loginCheck(panel, t("Don’t ask again", "不再詢問"), false, TEAL);
        a.space(panel, 10);
        a.add(
                panel,
                a.button(
                        t("Open", "開啟"),
                        true,
                        () -> {
                            a.closeSheet();
                            if (mail.serverClient() == null || folders.get(selected) != folder)
                                return;
                            if (skip.isChecked()) askBeforeRead(false);
                            start(row, false);
                        }));
        a.space(panel, 7);
        a.add(panel, a.linkButton(t("Cancel", "取消"), a::closeSheet));
    }

    void draw() {
        WebmailSnapshot folder = folders.get(selected);
        if (folder == null) return;
        LinearLayout bar = a.add(a.main, a.row());
        if (opened != null) {
            a.fit(bar, a.tool("ArrowLeft", label(folder), INK, 21, 48, this::back));
            a.fill(bar, a.title(t("Message", "郵件"), 20));
            a.fit(
                    bar,
                    a.tool(
                            "Globe",
                            t("Open Webmail", "開啟網頁信箱"),
                            TEAL,
                            20,
                            48,
                            () -> original(folder)));
            a.space(a.main, 12);
            LinearLayout panel = a.add(a.main, a.pad(a.card(), 16, 17));
            a.add(panel, a.title(subject(opened), 19));
            a.space(panel, 12);
            a.add(panel, a.text(opened.from, 15, 680, TEAL));
            a.add(panel, a.note(opened.date));
            a.space(panel, 12);
            a.rule(panel);
            a.space(panel, 12);
            notice(panel);
            if (message != null) {
                if (!message.files.isEmpty()) {
                    a.add(
                            panel,
                            a.title(t("Attachments", "附件") + "  ·  " + message.files.size(), 16));
                    a.space(panel, 8);
                    LinearLayout files = a.add(panel, a.card());
                    for (WebmailMessage.File file : message.files) {
                        a.menu(
                                files,
                                "Paperclip",
                                file.name,
                                t("Preview from Webmail", "從網頁信箱預覽"),
                                () -> start(opened, false, file));
                    }
                    a.space(panel, 16);
                }
                mail.links.display(
                        panel,
                        message.body.isEmpty() ? t("No text preview.", "沒有文字預覽。") : message.body,
                        message.links);
            }
            a.space(a.main, 12);
            a.add(
                    a.main,
                    a.linkButton(
                            t("Open original in Webmail", "在網頁信箱開啟原信"), () -> original(folder)));
            return;
        }
        LinearLayout title = a.fill(bar, a.row());
        TextView label = a.title(label(folder), 23);
        label.setMaxWidth(a.dp(Math.max(94, a.contentWidth() - 2 * a.gutter() - 132)));
        a.fit(title, a.truncate(label, 1));
        a.space(title, 6);
        a.add(title, a.icon("ChevronDown", TEAL), 20, 20);
        title.setMinimumHeight(a.dp(48));
        a.hit(title, label(folder) + t(", switch folder", "，切換資料夾"), mail::folders);
        a.fit(bar, a.tool("RefreshCw", t("Sync all folders", "同步所有資料夾"), TEAL, 21, 48, this::sync));
        a.fit(bar, a.tool("Ellipsis", t("Mail options", "信箱選單"), INK, 22, 48, mail::options));
        a.space(a.main, 6);
        LinearLayout status = a.add(a.main, a.row());
        a.add(status, a.icon("Globe", TEAL), 16, 16);
        a.space(status, 7);
        a.fill(status, a.text(t("NTU server", "臺大伺服器") + "  ·  " + stamp, 13, 640, TEAL));
        a.fit(status, a.pill(folder.rows.size() + (folder.more ? "+" : ""), TEAL, MINT));
        a.space(a.main, 7);
        LinearLayout controls = a.add(a.main, a.row());
        EditText search = a.fill(controls, new EditText(a));
        search.setTextSize(14);
        search.setSaveEnabled(false);
        search.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setSingleLine(true);
        search.setImeOptions(
                EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        search.setFilters(new InputFilter[] {new InputFilter.LengthFilter(130)});
        a.round(a.pad(search, 12, 9), WHITE, 12, LINE);
        search.setMinHeight(a.dp(46));
        search.setHint(t("Search this folder", "搜尋此資料夾"));
        search.setHintTextColor(a.fg(MUTED));
        search.setTextColor(a.fg(INK));
        search.setText(query);
        search.setSelection(query.length());
        mail.composeButton(controls);
        notice(a.main);
        mail.serverNotice();
        a.space(a.main, 12);
        LinearLayout list = a.add(a.main, a.card());
        List<View> rows = new ArrayList<>(), lines = new ArrayList<>();
        List<String> matches = new ArrayList<>();
        boolean previews = mail.previewsEnabled();
        for (Row row : folder.rows) {
            a.rule(list);
            lines.add(list.getChildAt(list.getChildCount() - 1));
            LinearLayout entry = a.add(list, a.pad(a.row(), 13, 14));
            rows.add(entry);
            a.add(
                    entry,
                    a.icon(row.unread ? "Mail" : "MailOpen", row.unread ? TEAL : MUTED),
                    20,
                    20);
            a.space(entry, 10);
            LinearLayout words = a.fill(entry, a.column());
            LinearLayout sender = a.add(words, a.row());
            a.fill(
                    sender,
                    a.truncate(
                            a.text(
                                    row.from.isEmpty() ? label(folder) : row.from,
                                    14,
                                    row.unread ? 730 : 620,
                                    INK),
                            1));
            a.space(sender, 5);
            TextView date = a.text(row.date, 12, 520, MUTED);
            date.setMaxWidth(a.dp(112));
            a.fit(sender, a.truncate(date, 1));
            a.space(words, 5);
            a.add(
                    words,
                    a.truncate(
                            a.text(
                                    subject(row),
                                    14,
                                    row.unread ? 640 : 500,
                                    row.unread ? INK : MUTED),
                            2));
            String snippet = previews ? row.preview : "";
            mail.addPreview(words, snippet);
            matches.add((row.from + "\n" + row.subject + "\n" + snippet).toLowerCase(Locale.ROOT));
            a.hit(entry, null, () -> select(folder, row));
        }
        TextView empty =
                a.add(
                        list,
                        a.pad(
                                a.note(
                                        folder.rows.isEmpty()
                                                ? t("This folder is empty.", "此資料夾尚無郵件。")
                                                : t("No matches in recent mail.", "近期信件中沒有符合的結果。")),
                                14,
                                16));
        Runnable filter =
                () -> {
                    String needle = query.trim().toLowerCase(Locale.ROOT);
                    int count = 0;
                    for (int i = 0; i < rows.size(); i++) {
                        boolean show = matches.get(i).contains(needle);
                        lines.get(i).setVisibility(show && count > 0 ? View.VISIBLE : View.GONE);
                        rows.get(i).setVisibility(show ? View.VISIBLE : View.GONE);
                        if (show) count++;
                    }
                    empty.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
                };
        filter.run();
        search.addTextChangedListener(
                new TextWatcher() {
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    public void onTextChanged(CharSequence s, int start, int before, int count) {}

                    public void afterTextChanged(Editable s) {
                        if (!search.isAttachedToWindow()) return;
                        query = s.toString();
                        filter.run();
                    }
                });
        a.space(a.main, 8);
        a.add(
                a.main,
                a.note(
                        t(
                                "Recent messages only. Opening unread mail may mark it read at"
                                        + " NTU.",
                                "僅顯示近期信件。開啟未讀郵件可能會在臺大伺服器標記為已讀。")));
        a.add(a.main, a.linkButton(t("Open NTU Webmail", "開啟臺大網頁信箱"), () -> original(folder)));
    }
}
