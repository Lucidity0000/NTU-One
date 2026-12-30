package app.ntucool.companion;

import static app.ntucool.companion.Campus.*;
import static app.ntucool.companion.Design.*;
import static app.ntucool.companion.StudentActivity.*;

import android.app.AlertDialog;
import android.app.Dialog;
import android.os.SystemClock;
import android.text.Html;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.mail.AuthenticationFailedException;

/** Native account chooser, encrypted mail login, inbox, reading and sending. */
final class Mailbox {
    private final StudentActivity a;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final List<MailClient.Letter> letters = new ArrayList<>();
    private final Set<String> opened = new HashSet<>();
    private MailClient connection;
    private MailClient.Letter current;
    private boolean signedIn, busy, attached, clipped;
    private int total;
    private String body = "", filter = "", message = "", operation = "";
    private String draftTo = "", draftSubject = "", draftBody = "", parent = "";
    private boolean uncertain;
    private long pausedAt;
    private static final long TIMEOUT = 600000;
    private Dialog confirmation;
    private final Runnable expire = this::expire;

    Mailbox(StudentActivity student) {
        a = student;
    }

    private String t(String en, String tw) {
        return a.t(en, tw);
    }

    private boolean visible() {
        return MAIL.equals(a.page) && !a.isFinishing() && !a.isDestroyed();
    }

    boolean active() {
        return signedIn;
    }

    void privacy(boolean shown) {
        if (shown && connection != null)
            a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        else a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }

    void pause() {
        if (connection == null && !visible()) return;
        pausedAt = SystemClock.elapsedRealtime();
        a.shell.removeCallbacks(expire);
        a.shell.postDelayed(expire, TIMEOUT);
    }

    void resume() {
        a.shell.removeCallbacks(expire);
        if (pausedAt > 0 && SystemClock.elapsedRealtime() - pausedAt >= TIMEOUT) expire();
        pausedAt = 0;
    }

    private void expire() {
        if (pausedAt == 0) return;
        boolean hadAccount = connection != null;
        if (visible()) a.closeSheet();
        signOut();
        if (hadAccount)
            message =
                    t(
                            "Native mail signed out after 10 minutes in the background.",
                            "原生信箱已在背景停留 10 分鐘，因此自動登出。");
        if (visible() || HOME.equals(a.page)) a.render(true);
    }

    void signOut() {
        pausedAt = 0;
        a.shell.removeCallbacks(expire);
        if (confirmation != null) {
            confirmation.dismiss();
            confirmation = null;
        }
        if (connection != null) connection.close();
        connection = null;
        signedIn = false;
        busy = false;
        current = null;
        total = 0;
        message = body = filter = operation = "";
        clearDraft();
        letters.clear();
        opened.clear();
        privacy(false);
    }

    void close() {
        signOut();
        io.shutdownNow();
    }

    private void clearDraft() {
        draftTo = draftSubject = draftBody = parent = "";
        uncertain = false;
    }

    private boolean draft() {
        return !draftTo.isEmpty() || !draftSubject.isEmpty() || !draftBody.isEmpty();
    }

    boolean back() {
        if (current != null) {
            current = null;
            body = "";
            message = "";
            a.render(false);
            return true;
        }
        if (!filter.isEmpty()) {
            filter = "";
            a.render(false);
            return true;
        }
        return false;
    }

    void draw() {
        if (!signedIn) welcome();
        else if (current != null) reader();
        else inbox();
    }

    private void web() {
        a.university(a.campus.mailUrl());
    }

    private void welcome() {
        int provider = a.campus.provider();
        boolean exchange = provider == 2;
        a.pageTitle(
                t("Mail", "信箱"),
                a.tool("CircleHelp", t("Mail help", "信箱說明"), MUTED, 21, 42, this::help));
        LinearLayout hero = a.add(a.main, a.round(a.pad(a.column(), 17, 17), 0xffddf6ee, 18, 0));
        LinearLayout band = a.add(hero, a.row());
        LinearLayout words = a.fill(band, a.column());
        a.fit(words, a.pill(t("NTU Webmail", "臺大信箱"), TEAL, 0xfff4fffb));
        a.space(words, 9);
        a.add(
                words,
                a.text(
                        exchange ? "NTU Exchange" : t("Native inbox", "原生收件匣"),
                        a.typeSize(22),
                        760,
                        0xff0d423e));
        a.space(words, 7);
        a.add(
                words,
                a.text(
                        exchange
                                ? t("Use your university mailbox here.", "在這裡使用校方信箱。")
                                : t("Read, reply and turn mail into tasks.", "收信、回覆，將郵件加入待辦。"),
                        13,
                        530,
                        0xff2f625b));
        int art = a.width() < 360 ? 85 : Math.min(a.contentWidth() / 3, 172);
        a.add(band, a.picture("mail-art"), art, Math.round(art * 0.8f));
        a.space(hero, 16);
        if (busy) {
            loading(hero);
            a.add(
                    hero,
                    a.linkButton(
                            t("Cancel", "取消"),
                            () -> {
                                signOut();
                                a.render(false);
                            }));
        } else {
            TextView sign =
                    a.button(
                            exchange
                                    ? t("Open Exchange", "開啟 Exchange")
                                    : t("Sign in to native mail", "登入原生信箱"),
                            true,
                            exchange ? this::web : this::login);
            a.add(hero, a.round(sign, TEAL, 12, 0));
        }
        notice();
        a.space(a.main, 16);
        LinearLayout choices = a.add(a.main, a.card());
        a.menu(
                choices,
                "User",
                t("Mailbox type", "信箱類型"),
                a.campus.kind(provider),
                a.campus::chooseAccount);
        if (!exchange)
            a.menu(
                    choices,
                    "Globe",
                    t("Open NTU Webmail", "開啟臺大網頁信箱"),
                    t("Official sign-in, folders and attachments", "校方登入頁、資料夾與附件"),
                    this::web);
        a.menu(choices, "LogOut", t("Clear sign-ins", "清除登入紀錄"), a.campus::clear);
        a.space(a.main, 16);
        LinearLayout protection = a.add(a.main, a.pad(a.row(), 3, 2));
        a.add(protection, a.icon("ShieldCheck", TEAL), 20, 20);
        a.space(protection, 10);
        a.fill(
                protection,
                a.note(
                        exchange
                                ? t(
                                        "Sign in on NTU’s Exchange page inside this app.",
                                        "請使用 App 內的臺大 Exchange 登入頁。")
                                : t(
                                        "Native mail connects directly to NTU. Webmail uses a"
                                                + " separate in-app sign-in.",
                                        "原生信箱直接連線至臺大。網頁信箱可在 App 內另行登入。")));
    }

    private void help() {
        LinearLayout p = a.sheet(t("About NTU mail", "關於臺大信箱"));
        a.add(p, a.title(t("Native mail", "原生信箱"), 17));
        a.space(p, 8);
        a.add(
                p,
                a.note(
                        t(
                                "Student ID and name-based Webmail accounts can read recent"
                                        + " messages with POP3 and send plain text with SMTP. Mail"
                                        + " stays on NTU’s server. Read status is local and sending"
                                        + " won’t create a Sent folder copy.",
                                "學號及非學號網頁信箱可使用 POP3 讀取近期郵件，並使用 SMTP"
                                        + " 寄送純文字信件。伺服器上的郵件會保留，已讀狀態僅限於本次登入。寄信不會在「寄件備份」建立副本。")));
        a.space(p, 15);
        a.add(p, a.title(t("Official Webmail", "校方網頁信箱"), 17));
        a.space(p, 8);
        a.add(
                p,
                a.note(
                        t(
                                "Use the university page for folders, file attachments, large"
                                    + " messages and Exchange. Sign-in is handled separately from"
                                    + " COOL and from native mail. Switch service tabs at the top"
                                    + " without leaving the app.",
                                "可在校方網頁管理資料夾、附件、大型信件與 Exchange。網頁信箱、COOL 和原生信箱分別登入。可從上方頁籤切換服務，不必離開"
                                        + " App。")));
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
        e.setImeOptions(e.getImeOptions() | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        e.setFilterTouchesWhenObscured(true);
    }

    private void login() {
        final int provider = a.campus.provider();
        if (provider == 2) {
            web();
            return;
        }
        LinearLayout p = a.sheet(t("Native mail sign-in", "登入原生信箱"));
        a.dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        LinearLayout connectionInfo = a.add(p, a.round(a.pad(a.row(), 12, 12), MINT, 12, 0));
        a.add(connectionInfo, a.icon("LockKeyhole", TEAL), 19, 19);
        a.space(connectionInfo, 10);
        LinearLayout server = a.fill(connectionInfo, a.column());
        a.add(server, a.text(t("Direct connection to NTU", "直接連線至臺大"), 14, 700, TEAL));
        a.space(server, 4);
        a.add(
                server,
                a.text(
                        (provider == 0 ? MailClient.STUDENTS : MailClient.OTHERS)
                                + "  ·  POP3S\n"
                                + MailClient.SEND
                                + "  ·  SMTPS",
                        12,
                        510,
                        TEAL));
        a.space(p, 14);
        EditText login =
                a.field(
                        p,
                        provider == 0
                                ? t("Student ID or NTU email", "學號或臺大信箱")
                                : t("NTU account or email", "臺大帳號或信箱"),
                        "",
                        provider == 0 ? "b12345678@ntu.edu.tw" : "name@ntu.edu.tw",
                        false,
                        80);
        login.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                        | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        secure(login);
        EditText secret =
                a.field(p, t("Webmail password", "信箱密碼"), "", t("Password", "密碼"), false, 512);
        secret.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        secure(secret);
        a.add(
                p,
                a.note(
                        t(
                                "This independent mail client sends your login only to NTU over"
                                    + " TLS. It keeps your password in memory until sign-out, app"
                                    + " closure or 10 minutes in the background.",
                                "此非官方郵件程式只會透過 TLS 向臺大驗證帳密。密碼僅暫存於記憶體，登出、關閉 App 或在背景停留 10 分鐘即清除。")));
        a.space(p, 15);
        TextView enter =
                a.add(
                        p,
                        a.button(
                                t("Sign in", "登入"),
                                true,
                                () -> {
                                    String name = MailClient.userName(login.getText().toString());
                                    if (name.isEmpty()) {
                                        login.setError(
                                                t(
                                                        "Enter an NTU ID or @ntu.edu.tw email.",
                                                        "請輸入臺大帳號或 @ntu.edu.tw 信箱。"));
                                        return;
                                    }
                                    char[] pass = new char[secret.length()];
                                    if (pass.length == 0) {
                                        secret.setError(t("Enter your mail password.", "請輸入信箱密碼。"));
                                        return;
                                    }
                                    secret.getText().getChars(0, pass.length, pass, 0);
                                    secret.getText().clear();
                                    try {
                                        connection = new MailClient(name, pass, provider);
                                    } catch (IllegalArgumentException invalid) {
                                        secret.setError(
                                                t("Check your email and password.", "請確認信箱和密碼。"));
                                        return;
                                    } finally {
                                        Arrays.fill(pass, '\0');
                                    }
                                    a.closeSheet();
                                    refresh(false);
                                }));
        enter.setFilterTouchesWhenObscured(true);
        a.space(p, 6);
        a.add(p, a.linkButton(t("Use NTU’s sign-in page instead", "改用臺大網頁登入"), this::web));
    }

    private void notice() {
        if (message.isEmpty()) return;
        a.space(a.main, 13);
        a.add(
                a.main,
                a.round(a.pad(a.text(message, 14, 560, 0xff87451a), 14, 12), 0xfffff1df, 12, 0));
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

    private void perform(String label, boolean preserve, Action task) {
        if (connection == null || busy) return;
        final MailClient using = connection;
        busy = true;
        operation = label;
        message = "";
        update(preserve);
        io.execute(
                () -> {
                    try {
                        Runnable apply = task.run(using);
                        a.runOnUiThread(
                                () -> {
                                    if (using != connection || a.isDestroyed()) return;
                                    busy = false;
                                    apply.run();
                                    update(preserve);
                                });
                    } catch (Exception | LinkageError failure) {
                        a.runOnUiThread(
                                () -> {
                                    if (using != connection || a.isDestroyed()) return;
                                    busy = false;
                                    if (!signedIn) signOut();
                                    message = problem(failure);
                                    if (failure instanceof MailClient.SendUncertain)
                                        uncertain = true;
                                    update(preserve);
                                });
                    }
                });
    }

    private String problem(Throwable cause) {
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
            return t("Your inbox changed. Go back and refresh it.", "收件匣已有變動，請返回並重新整理。");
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
        int before = more && !letters.isEmpty() ? letters.get(letters.size() - 1).number : 0;
        perform(
                !signedIn ? t("Connecting to NTU…", "正在連線至臺大…") : t("Checking mail…", "正在收信…"),
                more,
                c -> {
                    MailClient.Batch batch = c.recent(before);
                    return () -> {
                        signedIn = true;
                        total = batch.total;
                        if (!more) letters.clear();
                        letters.addAll(batch.letters);
                    };
                });
    }

    private String stamp(MailClient.Letter item, boolean full) {
        if (item.time == 0) return "";
        ZonedDateTime when = Instant.ofEpochMilli(item.time).atZone(Board.TAIPEI);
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
        return letter.from.isEmpty() ? t("Unknown sender", "未知寄件者") : letter.from;
    }

    private void inbox() {
        LinearLayout tools = a.row();
        a.fit(
                tools,
                a.tool("RefreshCw", t("Refresh mail", "重新收信"), BLUE, 20, 43, () -> refresh(false)));
        a.fit(tools, a.tool("Ellipsis", t("Mail options", "信箱選單"), INK, 21, 43, this::options));
        a.pageTitle(t("Inbox", "收件匣"), tools);
        LinearLayout account = a.add(a.main, a.row());
        a.add(account, a.icon("ShieldCheck", TEAL), 17, 17);
        a.space(account, 7);
        a.fill(account, a.truncate(a.text(connection.address, 14, 620, TEAL), 1));
        a.space(account, 9);
        a.fit(account, a.pill(Integer.toString(total), TEAL, MINT));
        a.space(a.main, 13);
        LinearLayout bar = a.add(a.main, a.row());
        TextView compose =
                a.fill(
                        bar,
                        a.button(
                                draft() ? t("Resume draft", "繼續編輯草稿") : t("Compose", "撰寫郵件"),
                                true,
                                () -> compose(null)));
        a.round(compose, TEAL, 12, 0);
        a.space(bar, 9);
        a.fill(bar, a.button(t("Webmail", "網頁信箱"), false, this::web));
        a.space(bar, 9);
        a.fit(
                bar,
                a.round(
                        a.tool(
                                filter.isEmpty() ? "Search" : "X",
                                filter.isEmpty()
                                        ? t("Search loaded mail", "搜尋已載入的信件")
                                        : t("Clear search", "清除搜尋"),
                                INK,
                                20,
                                47,
                                () -> {
                                    if (filter.isEmpty()) search();
                                    else {
                                        filter = "";
                                        a.render(false);
                                    }
                                }),
                        WHITE,
                        12,
                        LINE));
        notice();
        if (busy) loading(a.main);
        if (!filter.isEmpty()) {
            a.space(a.main, 12);
            a.add(
                    a.main,
                    a.truncate(a.note(t("Search results for “", "搜尋「") + filter + t("”", "」")), 2));
        }
        a.space(a.main, 13);
        LinearLayout list = a.add(a.main, a.card());
        int count = 0;
        for (MailClient.Letter item : letters) {
            if (!filter.isEmpty()
                    && !(item.subject + "\n" + item.from + "\n" + item.address)
                            .toLowerCase(Locale.ROOT)
                            .contains(filter.toLowerCase(Locale.ROOT))) continue;
            if (count++ > 0) a.rule(list);
            LinearLayout row = a.add(list, a.pad(a.row(), 12, 14));
            boolean read = opened.contains(item.key);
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
            a.hit(row, null, () -> read(item));
        }
        if (count == 0)
            a.add(
                    list,
                    a.pad(
                            a.note(
                                    filter.isEmpty()
                                            ? t("No messages in this inbox.", "此收件匣尚無郵件。")
                                            : t(
                                                    "No matches among loaded messages.",
                                                    "已載入的信件中沒有符合的結果。")),
                            16,
                            18));
        if (!busy && !letters.isEmpty() && letters.get(letters.size() - 1).number > 1) {
            a.space(a.main, 10);
            a.add(a.main, a.linkButton(t("Load older messages", "載入較早的郵件"), () -> refresh(true)));
        }
    }

    private void search() {
        LinearLayout p = a.sheet(t("Search loaded mail", "搜尋已載入的信件"));
        EditText q =
                a.field(
                        p,
                        t("Sender or subject", "寄件人或主旨"),
                        filter,
                        t("Search…", "搜尋…"),
                        false,
                        150);
        secure(q);
        a.add(
                p,
                a.button(
                        t("Search", "搜尋"),
                        true,
                        () -> {
                            filter = q.getText().toString().trim();
                            a.closeSheet();
                            a.render(false);
                        }));
    }

    private void options() {
        LinearLayout p = a.sheet(t("Mail options", "信箱選單"));
        a.add(p, a.note(connection.address));
        a.space(p, 14);
        LinearLayout list = a.add(p, a.card());
        a.menu(list, "Globe", t("Official Webmail", "校方網頁信箱"), this::web);
        a.menu(list, "CircleHelp", t("About mail", "關於信箱"), this::help);
        if (draft() && !busy)
            a.menu(
                    list,
                    "Trash2",
                    t("Discard draft", "捨棄草稿"),
                    () ->
                            a.confirm(
                                    t("Discard draft?", "捨棄草稿？"),
                                    t("This unsent message will be lost.", "未寄出的內容將會遺失。"),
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
                                t(
                                        "Clear this native mail session and any unsent text. The"
                                                + " separate web sign-in stays active.",
                                        "此操作將清除原生信箱的登入狀態與草稿，網頁登入狀態仍會保留。"),
                                t("Sign out", "登出"),
                                true,
                                () -> {
                                    signOut();
                                    a.render(false);
                                }));
        a.menu(list, "ShieldCheck", t("Clear all sign-ins", "清除所有登入紀錄"), a.campus::clear);
    }

    private void read(MailClient.Letter item) {
        if (busy) return;
        current = item;
        body = "";
        attached = clipped = false;
        perform(
                t("Opening message…", "正在開啟郵件…"),
                false,
                c -> {
                    MailClient.Body content = c.read(item);
                    String plain = content.plain;
                    if (plain.isEmpty() && !content.html.isEmpty()) {
                        // Flatten HTML to plain text. No scripts, remote images, URLs or
                        // interactive spans.
                        plain =
                                Html.fromHtml(content.html, Html.FROM_HTML_MODE_COMPACT)
                                        .toString()
                                        .replace("\ufffc", "")
                                        .trim();
                    }
                    final String display = plain;
                    return () -> {
                        if (current != item) return;
                        body = display;
                        attached = content.attachments;
                        clipped = content.clipped;
                        opened.add(item.key);
                    };
                });
    }

    private void reader() {
        final MailClient.Letter item = current;
        LinearLayout toolbar = a.add(a.main, a.row());
        a.fit(toolbar, a.tool("ArrowLeft", t("Inbox", "收件匣"), INK, 22, 43, this::back));
        a.fill(toolbar, a.title(t("Message", "郵件"), 20));
        a.fit(toolbar, a.tool("Globe", t("Webmail", "網頁信箱"), TEAL, 21, 43, this::web));
        a.space(a.main, 10);
        LinearLayout panel = a.add(a.main, a.pad(a.card(), 16, 17));
        a.add(panel, a.title(subject(item), 19));
        a.space(panel, 12);
        a.add(panel, a.text(from(item), 15, 680, TEAL));
        if (!item.from.equals(item.address)) a.add(panel, a.text(item.address, 13, 540, INK));
        a.space(panel, 4);
        a.add(panel, a.text(stamp(item, true), 12, 480, MUTED));
        a.space(panel, 13);
        a.rule(panel);
        if (busy) loading(panel);
        else if (message.isEmpty() || !body.isEmpty()) {
            a.space(panel, 16);
            TextView text =
                    a.add(
                            panel,
                            a.text(
                                    body.isEmpty()
                                            ? t(
                                                    "No text preview. Open Webmail for the full"
                                                            + " message.",
                                                    "沒有純文字預覽，請至網頁信箱查看完整內容。")
                                            : body,
                                    15,
                                    470,
                                    INK));
            text.setLineSpacing(a.dp(4), 1.1f);
            text.setTextIsSelectable(true);
            if (attached || clipped) {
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
        if (!item.reply.isEmpty())
            a.menu(actions, "Reply", t("Reply", "回覆"), item.reply, () -> compose(item));
        a.menu(
                actions,
                "ListChecks",
                t("Create task from subject", "將主旨加入待辦"),
                () -> a.campus.addItem("", subject(item)));
        a.menu(actions, "MailOpen", t("Open Webmail", "開啟網頁信箱"), this::web);
        if (!busy && !message.isEmpty() && body.isEmpty())
            a.menu(actions, "RefreshCw", t("Retry", "重試"), () -> read(item));
    }

    private void compose(MailClient.Letter reply) {
        if (busy || connection == null || !signedIn) return;
        if (reply != null && draft() && (parent.isEmpty() || !parent.equals(reply.id))) {
            a.confirm(
                    t("Keep editing your draft?", "繼續編輯草稿？"),
                    t(
                            "Send or discard your current draft before starting a new reply.",
                            "開始新回覆前，請先寄送或捨棄目前的草稿。"),
                    t("Resume draft", "繼續編輯草稿"),
                    false,
                    () -> compose(null));
            return;
        }
        if (reply != null && !draft()) {
            draftTo = reply.reply;
            String original = subject(reply);
            draftSubject =
                    MailClient.clean(
                            original.toLowerCase(Locale.ROOT).startsWith("re:")
                                    ? original
                                    : "Re: " + original,
                            250);
            parent = reply.id;
        }
        final MailClient active = connection;
        LinearLayout p = a.sheet(t("Compose mail", "撰寫郵件"));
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
        secure(to);
        secure(topic);
        secure(content);
        Runnable keep =
                () -> {
                    if (connection == active) {
                        draftTo = to.getText().toString().trim();
                        draftSubject = topic.getText().toString().trim();
                        draftBody = content.getText().toString();
                    }
                };
        boolean[] committing = {false};
        editor.setOnDismissListener(
                which -> {
                    if (a.dialog == editor) a.dialog = null;
                    if (!committing[0] && connection == active) {
                        keep.run();
                        if (visible()) a.render(true);
                    }
                });
        a.add(
                p,
                a.note(
                        t(
                                "Drafts stay in memory while signed in. SMTP won’t save a Sent"
                                        + " copy.",
                                "登入期間只在記憶體中保留草稿，SMTP 不會保留寄件備份。")));
        a.space(p, 13);
        a.add(
                p,
                a.button(
                        t("Review before sending", "確認寄送內容"),
                        true,
                        () -> {
                            keep.run();
                            if (!MailClient.recipient(draftTo)) {
                                to.setError(t("Enter one valid email address.", "請輸入一個有效的電子郵件地址。"));
                                return;
                            }
                            if (draftSubject.isEmpty()
                                    || !draftSubject.equals(MailClient.clean(draftSubject, 250))) {
                                topic.setError(t("Enter a valid subject.", "請輸入有效的主旨。"));
                                return;
                            }
                            if (draftBody.trim().isEmpty()) {
                                content.setError(t("Write a message.", "請輸入信件內容。"));
                                return;
                            }
                            String prompt = t("Send to ", "收件人 ") + draftTo + "\n\n" + draftSubject;
                            if (uncertain)
                                prompt =
                                        t(
                                                        "A previous delivery was unconfirmed."
                                                                + " Sending again may create a"
                                                                + " duplicate.\n\n",
                                                        "上次寄送結果未確認，重寄可能造成重複信件。\n\n")
                                                + prompt;
                            AlertDialog dialog =
                                    new AlertDialog.Builder(a)
                                            .setTitle(t("Send this message?", "確定寄送？"))
                                            .setMessage(prompt)
                                            .setNegativeButton(t("Keep editing", "繼續編輯"), null)
                                            .setPositiveButton(
                                                    t("Send", "寄送"),
                                                    (d, i) -> {
                                                        if (connection != active || busy) return;
                                                        committing[0] = true;
                                                        a.closeSheet();
                                                        String recipient = draftTo,
                                                                subject = draftSubject,
                                                                contents = draftBody,
                                                                thread = parent;
                                                        perform(
                                                                t("Sending…", "正在寄送…"),
                                                                false,
                                                                c -> {
                                                                    c.send(
                                                                            recipient, subject,
                                                                            contents, thread);
                                                                    return () -> {
                                                                        clearDraft();
                                                                        current = null;
                                                                        body = "";
                                                                        a.toast(
                                                                                t(
                                                                                        "Message"
                                                                                            + " accepted"
                                                                                            + " by NTU.",
                                                                                        "臺大郵件伺服器已接受信件。"));
                                                                    };
                                                                });
                                                    })
                                            .create();
                            confirmation = dialog;
                            dialog.setOnDismissListener(
                                    which -> {
                                        if (confirmation == dialog) confirmation = null;
                                    });
                            dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                            dialog.show();
                            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                                    .setFilterTouchesWhenObscured(true);
                        }));
        a.space(p, 7);
        a.add(p, a.linkButton(t("Save draft for this session", "本次登入期間暫存草稿"), a::closeSheet));
    }
}
