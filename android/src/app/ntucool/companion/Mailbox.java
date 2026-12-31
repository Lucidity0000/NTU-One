package app.ntucool.companion;

import static app.ntucool.companion.Campus.*;
import static app.ntucool.companion.Design.*;
import static app.ntucool.companion.StudentActivity.*;

import android.app.AlertDialog;
import android.app.Dialog;
import android.os.SystemClock;
import android.text.Editable;
import android.text.Html;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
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
    private final Set<String> opened = new HashSet<>();
    private MailClient connection;
    private MailClient.Letter current;
    private boolean signedIn, busy, attached, clipped;
    private int total, inboxY;
    private LinearLayout signIn;
    private EditText username, password;
    private boolean signInZh;
    private String body = "", filter = "", message = "", operation = "";
    private String draftTo = "", draftSubject = "", draftBody = "", parent = "", replyKey = "";
    private boolean uncertain;
    private long pausedAt;
    private static final long TIMEOUT = ForegroundLogin.TIMEOUT_MS;
    private Dialog confirmation;
    private final Runnable expire = this::expire;

    Mailbox(StudentActivity student) {
        a = student;
        saved = new SavedMail(student);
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

    boolean canRefresh() {
        return visible() && signedIn && current == null && !busy && a.dialog == null;
    }

    void refresh() {
        if (canRefresh()) refresh(false);
    }

    void privacy(boolean shown) {
        this.shown = shown;
        if (shown) a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        else {
            if (!draftOwner.isEmpty()) clearDraft();
            if (signedIn && a.getCurrentFocus() instanceof EditText)
                dismissKeyboard(a.getCurrentFocus());
            clearFields();
            a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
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
        if (reconnect()) update(false);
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
        if (visible()) a.render(false);
    }

    /** The caller already revoked Mail access. Leave the separate Mail vault alone. */
    void cancelShared() {
        if (sharedSlot.isEmpty()) return;
        release();
        attempted = true;
        if (visible()) a.render(false);
    }

    private void release() {
        release(false);
    }

    private void release(boolean keepDraft) {
        ++attempt;
        sharedSlot = "";
        rememberOnSuccess = false;
        pausedAt = 0;
        a.shell.removeCallbacks(expire);
        if (confirmation != null) {
            confirmation.dismiss();
            confirmation = null;
        }
        if (keepDraft && connection != null && draft()) draftOwner = connection.address;
        else clearDraft();
        if (connection != null) connection.close();
        connection = null;
        signedIn = false;
        busy = false;
        current = null;
        total = inboxY = 0;
        message = body = filter = operation = "";
        letters.clear();
        opened.clear();
        clearFields();
        privacy(visible());
    }

    void close() {
        foreground = false;
        release();
        io.shutdownNow();
    }

    private void clearDraft() {
        draftTo = draftSubject = draftBody = parent = replyKey = draftOwner = "";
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
                    t("Sign in when you open Mail", "開啟信箱時自動登入"),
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
                            "Your draft will be lost. Other services keep their settings.",
                            "未寄出的草稿會遺失。其他服務不受影響。"),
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
                || !visible()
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
                    if (!foreground || !visible() || a.dialog != null) {
                        if (restored != null) restored.close();
                        release();
                        attempted = false;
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
                    refresh(false);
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
        else if (current != null) reader();
        else inbox();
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
        band.setBackgroundColor(MINT);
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
                    t("Separate sign-in for folders and attachments", "另行登入，查看資料夾與附件"),
                    this::web);
        a.menu(choices, "LogOut", t("Clear sign-ins", "清除登入紀錄"), a.campus::clear);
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
        if (connection == null || busy) return;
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
        update(preserve);
        io.execute(
                () -> {
                    if (!authorized(request, provider, slot)
                            || (unlocking && (!foreground || !shown))) {
                        a.runOnUiThread(
                                () -> {
                                    if (!isCurrent(using, request, provider, slot)) return;
                                    release();
                                    attempted = false;
                                    update(false);
                                });
                        return;
                    }
                    try {
                        Runnable apply = task.run(using);
                        a.runOnUiThread(
                                () -> {
                                    if (!isCurrent(using, request, provider, slot)) return;
                                    busy = false;
                                    if (reading != null && reading != current) {
                                        update(true);
                                        return;
                                    }
                                    apply.run();
                                    update(preserve);
                                });
                    } catch (Exception | LinkageError failure) {
                        a.runOnUiThread(
                                () -> {
                                    if (!isCurrent(using, request, provider, slot)) return;
                                    busy = false;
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
                                    if (!signedIn) release();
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
                null,
                false,
                c -> {
                    MailClient.Batch batch = c.recent(before);
                    return () -> {
                        // A draft protected after POP rejection is accessible only once the same
                        // address signs back in on this tab. Never reveal it to another mailbox.
                        if (!draftOwner.isEmpty() && !draftOwner.equals(c.address)) clearDraft();
                        draftOwner = "";
                        signedIn = true;
                        if (rememberOnSuccess) {
                            rememberOnSuccess = false;
                            rememberVerified();
                        }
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
        a.pageTitle(t("Inbox", "收件匣"), tools);
        LinearLayout account = a.add(a.main, a.row());
        a.add(account, a.icon("ShieldCheck", TEAL), 17, 17);
        a.space(account, 7);
        a.fill(account, a.truncate(a.text(connection.address, 14, 620, TEAL), 1));
        a.space(account, 9);
        a.fit(account, a.pill(letters.size() + " / " + total, TEAL, MINT));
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
        query.setTextColor(INK);
        query.setHintTextColor(MUTED);
        query.setSingleLine(true);
        query.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        query.setFilters(new InputFilter[] {new InputFilter.LengthFilter(150)});
        secure(query);
        query.setHint(t("Sender or subject", "搜尋寄件人或主旨"));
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
        notice();
        if (busy) loading(a.main);
        a.space(a.main, 13);
        LinearLayout list = a.add(a.main, a.card());
        List<String> headers = new ArrayList<>();
        List<View> rows = new ArrayList<>();
        List<View> dividers = new ArrayList<>();
        for (MailClient.Letter item : letters) {
            headers.add(
                    (item.subject + "\n" + item.from + "\n" + item.address)
                            .toLowerCase(Locale.ROOT));
            a.rule(list);
            dividers.add(list.getChildAt(list.getChildCount() - 1));
            LinearLayout row = a.add(list, a.pad(a.row(), 12, 14));
            rows.add(row);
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
            a.hit(row, name + ", " + subject(item) + ", " + stamp(item, true), () -> read(item));
            row.setEnabled(!busy);
        }
        TextView empty = a.add(list, a.pad(a.note(""), 16, 18));
        empty.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        // Filtering the already loaded headers never touches the network or replaces the editor.
        Runnable apply =
                () -> {
                    String needle = filter.trim().toLowerCase(Locale.ROOT);
                    clear.setVisibility(filter.isEmpty() ? View.GONE : View.VISIBLE);
                    int count = 0;
                    for (int i = 0; i < headers.size(); i++) {
                        boolean show = headers.get(i).contains(needle);
                        dividers.get(i).setVisibility(show && count > 0 ? View.VISIBLE : View.GONE);
                        rows.get(i).setVisibility(show ? View.VISIBLE : View.GONE);
                        if (show) count++;
                    }
                    empty.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
                    if (count == 0)
                        empty.setText(
                                needle.isEmpty()
                                        ? t("No messages in this inbox.", "此收件匣尚無郵件。")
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
        if (!busy && !letters.isEmpty() && letters.get(letters.size() - 1).number > 1) {
            a.space(a.main, 10);
            a.add(a.main, a.linkButton(t("Load older messages", "載入較早的郵件"), () -> refresh(true)));
        }
    }

    private void options() {
        LinearLayout p = a.sheet(t("Mail options", "信箱選單"));
        a.add(p, a.note(connection.address));
        a.space(p, 14);
        LinearLayout list = a.add(p, a.card());
        a.menu(list, "Globe", t("Official Webmail", "校方網頁信箱"), this::web);
        a.menu(list, "CircleHelp", t("About mail", "關於信箱"), this::help);
        autoLoginRow(list);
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
                                shared()
                                        ? t(
                                                "Turn off shared login for Mail and clear this"
                                                    + " inbox and drafts. Other services keep their"
                                                    + " settings.",
                                                "停用信箱共用登入，並清除此手機的收件匣與草稿。其他服務的設定不變。")
                                        : t(
                                                "Remove your saved mail login and clear the inbox"
                                                        + " and drafts on this phone. Webmail stays"
                                                        + " signed in separately.",
                                                "移除此手機儲存的信箱帳密、收件匣和草稿。網頁信箱仍會保持登入。"),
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
        if (current == null) inboxY = a.scroll.getScrollY();
        current = item;
        body = "";
        attached = clipped = false;
        perform(
                t("Opening message…", "正在開啟郵件…"),
                false,
                item,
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
        a.fit(toolbar, a.tool("ArrowLeft", t("Inbox", "收件匣"), INK, 22, 48, this::back));
        a.fill(toolbar, a.title(t("Message", "郵件"), 20));
        if (!busy && !item.reply.isEmpty())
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
        if (!busy && !item.reply.isEmpty())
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

    private void compose(MailClient.Letter reply) {
        if (busy || connection == null || !signedIn) return;
        if (reply != null && draft() && !replyKey.equals(reply.key)) {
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
        LinearLayout p = a.sheet(replyKey.isEmpty() ? t("Compose mail", "撰寫郵件") : t("Reply", "回覆"));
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
                        if (!draft()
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
                                "Drafts stay in memory while signed in. SMTP won’t save a Sent"
                                        + " copy.",
                                "登入期間只在記憶體中保留草稿，SMTP 不會保留寄件備份。")));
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
                                                                String recipient = draftTo,
                                                                        subject = draftSubject,
                                                                        contents = draftBody,
                                                                        thread = parent;
                                                                send(
                                                                        c -> {
                                                                            c.send(
                                                                                    recipient,
                                                                                            subject,
                                                                                    contents,
                                                                                            thread);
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
                                    dialog.getWindow()
                                            .addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                                    dialog.show();
                                    dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                                            .setFilterTouchesWhenObscured(true);
                                }));
        a.round(review, TEAL, 12, 0);
        review.setFilterTouchesWhenObscured(true);
        a.space(p, 7);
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
