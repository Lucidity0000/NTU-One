package app.ntucool.companion;

import static app.ntucool.companion.Campus.*;
import static app.ntucool.companion.Design.*;
import static app.ntucool.companion.WebmailSnapshot.*;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ResultReceiver;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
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
    private final StudentActivity a;
    private final Mailbox mail;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<String, WebmailSnapshot> folders = new LinkedHashMap<>();
    private final Map<String, WebmailSnapshot> incoming = new LinkedHashMap<>();
    private String selected = "", query = "", stamp = "", warning = "";
    private WebmailMessage message;
    private WebmailMessage.File attachment;
    private Row request, opened;
    private boolean running, stayLocal;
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

    void reset() {
        generation++;
        ui.removeCallbacksAndMessages(null);
        folders.clear();
        incoming.clear();
        leave();
        running = stayLocal = false;
        request = null;
        stamp = warning = "";
    }

    void leave() {
        selected = query = "";
        message = null;
        attachment = null;
        opened = null;
        scroll = 0;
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
        if (!mail.serverReady() || a.campus.provider() == 2) return;
        if (file != null && (row != opened || message == null || message.get(file.part) != file))
            return;
        a.closeSheet();
        attachment = file;
        request = row;
        stayLocal = stay;
        a.campus.serverFolder("sync");
    }

    // This is called only when the private official Webmail activity is actually launched.
    void attach(Intent intent, MailClient client) {
        if (client == null || running) return;
        final String proof = UUID.randomUUID().toString();
        final String owner = WebmailSnapshot.binding(proof, client.user);
        if (owner.isEmpty()) return;
        intent.putExtra("mailChallenge", proof).putExtra("mailBinding", owner);
        if ("selected".equals(intent.getStringExtra("serverFolder"))) {
            if (selected())
                intent.putExtra("mailFolder", selected)
                        .putExtra("mailUid", opened == null ? "" : opened.id);
            return;
        }
        final int token = ++generation;
        running = true;
        warning = "";
        incoming.clear();
        if (attachment != null)
            intent.putExtra("mailPart", attachment.part).putExtra("mailName", attachment.name);
        intent.putExtra("mailFolder", request == null ? "" : selected)
                .putExtra("mailUid", request == null ? "" : request.id)
                .putExtra(
                        "mailReceiver",
                        new ResultReceiver(ui) {
                            @Override
                            protected void onReceiveResult(int code, Bundle result) {
                                if (!running
                                        || token != generation
                                        || a.isDestroyed()
                                        || a.isFinishing()
                                        || !mail.serverOwner(client)) return;
                                try {
                                    if (code == FOLDER || code == MESSAGE) {
                                        String raw =
                                                result == null
                                                        ? null
                                                        : result.getString("snapshot");
                                        if (raw == null || raw.length() > MAX_CHARS)
                                            throw new IllegalArgumentException();
                                        JSONObject data = new JSONObject(raw);
                                        if (code == FOLDER) {
                                            if (request != null || incoming.size() >= MAX_FOLDERS)
                                                throw new IllegalArgumentException();
                                            WebmailSnapshot folder = new WebmailSnapshot(data);
                                            if (incoming.put(folder.id, folder) != null)
                                                throw new IllegalArgumentException();
                                        } else {
                                            if (request == null
                                                    || !selected()
                                                    || attachment != null)
                                                throw new IllegalArgumentException();
                                            message = new WebmailMessage(data);
                                            opened = request;
                                        }
                                    } else complete(code);
                                } catch (Exception ignored) {
                                    complete(DENIED);
                                }
                            }
                        });
    }

    void finish() {
        if (!running) return;
        int token = generation;
        // The activity result and the final ResultReceiver callback use different Binder paths.
        ui.postDelayed(
                () -> {
                    if (running && token == generation) complete(CANCELLED);
                },
                500);
    }

    private void complete(int code) {
        running = false;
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
                                "Some server folders didn’t load. Open Webmail for the full list.",
                                "部分伺服器資料夾未載入。請開啟網頁信箱查看完整清單。");
        } else if (request == null || !valid || opened != request) {
            opened = null;
            message = null;
            if (code == ACCOUNT) {
                folders.clear();
                leave();
                stamp = "";
                warning =
                        t(
                                "Webmail is signed in to a different account. Sign out in Webmail"
                                        + " and sync again.",
                                "網頁信箱登入了其他帳號。請先在網頁信箱登出後重新同步。");
            } else if (code == CANCELLED) warning = t("Folder sync canceled.", "已取消資料夾同步。");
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
        if (opened != null && message != null && !message.body.isEmpty())
            opened.preview = MailClient.snippet(message.body);
        incoming.clear();
        request = null;
        attachment = null;
        if (StudentActivity.MAIL.equals(a.page) && !a.isFinishing() && !a.isDestroyed())
            a.render(file && opened != null);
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
        if (warning.isEmpty()) return;
        a.space(parent, 10);
        a.add(
                parent,
                a.round(a.pad(a.text(warning, 14, 560, 0xff87451a), 12, 10), 0xfffff1df, 12, 0));
    }

    void shortcut(LinearLayout parent) {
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
        if (!selected()) return false;
        if (opened != null) {
            opened = null;
            message = null;
            attachment = null;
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
        if (selected() && folder.id.equals(selected) && mail.serverReady())
            a.campus.serverFolder("selected");
    }

    private String subject(Row row) {
        return row.subject.isEmpty() ? t("(No subject)", "（無主旨）") : row.subject;
    }

    private void select(WebmailSnapshot folder, Row row) {
        if (!mail.serverReady() || running) return;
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
        if (row.unread)
            a.confirm(
                    t("Open unread message?", "開啟未讀郵件？"),
                    t("NTU Webmail may mark this message as read.", "臺大網頁信箱可能將此信件標記為已讀。"),
                    t("Open", "開啟"),
                    false,
                    () -> start(row, false));
        else start(row, false);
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
        search.setHintTextColor(MUTED);
        search.setTextColor(INK);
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
