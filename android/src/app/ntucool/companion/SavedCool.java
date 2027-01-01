package app.ntucool.companion;

import static app.ntucool.companion.Design.*;
import static app.ntucool.companion.LoginAccess.*;

import android.app.Dialog;
import android.content.SharedPreferences;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One device-local login with per-service opt-ins. The launcher is the only writer. */
final class SavedCool {
    private static final ExecutorService STORAGE = Executors.newSingleThreadExecutor();
    private static volatile int generation;
    private final StudentActivity a;
    private final SharedPreferences prefs;
    private final CoolVault vault;
    private static final String CHECKED = "checked";
    private Dialog secureSheet;
    private int saving;

    SavedCool(StudentActivity student) {
        a = student;
        prefs = student.getSharedPreferences("cool-login", 0);
        vault = new CoolVault(student);
        // A previous process may have ended during setup. An unconfirmed login is never reused.
        if (pending()) forget();
    }

    private String t(String en, String tw) {
        return a.t(en, tw);
    }

    private String owner() {
        return a.prefs.getString("coolOwner", "");
    }

    boolean pending() {
        return prefs.getBoolean(PENDING, false);
    }

    private LoginAccess access() {
        return new LoginAccess(
                prefs.getAll(),
                a.sync.exists() ? owner() : "",
                a.sync.enabled(),
                a.campus.provider());
    }

    boolean stored() {
        return access().stored();
    }

    boolean available() {
        return !slot().isEmpty();
    }

    String slot() {
        return access().cool;
    }

    String portalSlot() {
        return access().portal;
    }

    String mailSlot(int provider) {
        return access().mail(provider);
    }

    // Consent to Student Webmail applies only to this shared ID and is revoked
    // when native Mail is disconnected, the account changes or web data is cleared.
    boolean studentWebmail() {
        String id = mailSlot(0);
        return !id.isEmpty() && id.equals(prefs.getString("studentWebmail", ""));
    }

    void studentWebmail(boolean use) {
        String id = mailSlot(0);
        if (use && !id.isEmpty()) prefs.edit().putString("studentWebmail", id).apply();
        else prefs.edit().remove("studentWebmail").apply();
    }

    private boolean sharedMail() {
        return !mailSlot(a.campus.provider()).isEmpty();
    }

    // No second saved copy. MailClient owns its own short-lived character buffer.
    void restoreMail(int provider, java.util.function.Consumer<MailClient> done) {
        final String chosen = mailSlot(provider);
        final int job = generation;
        STORAGE.execute(
                () -> {
                    MailClient client = null;
                    if (!chosen.isEmpty()
                            && job == generation
                            && chosen.equals(mailSlot(provider))) {
                        try (CoolVault.Login login = vault.restore(chosen)) {
                            client = new MailClient(login.user, login.password, provider);
                        } catch (Exception | LinkageError unavailable) {
                            // The caller disables the failed service. Never log the exception or
                            // account.
                        }
                    }
                    MailClient result = client;
                    a.runOnUiThread(
                            () -> {
                                if (job != generation
                                        || chosen.isEmpty()
                                        || !chosen.equals(mailSlot(provider))
                                        || a.isDestroyed()
                                        || a.isFinishing()) {
                                    if (result != null) result.close();
                                    done.accept(null);
                                    return;
                                }
                                done.accept(result);
                            });
                });
    }

    void verified(String account, boolean submitted) {
        boolean first = pending();
        if (!first && !available()) return;
        if (account.equals(owner()) && a.sync.enabled()) {
            prefs.edit()
                    .putString(OWNER, account)
                    .putBoolean(CHECKED, submitted)
                    .remove(PENDING)
                    .apply();
            if (first && sharedMail()) a.mailbox.sharedChanged();
        } else forget();
    }

    void disableMail() {
        prefs.edit().remove(MAIL_PROVIDER).remove("studentWebmail").apply();
        forgetIfUnused();
    }

    void disablePortal() {
        prefs.edit().remove(MYNTU).apply();
        forgetIfUnused();
    }

    void forgetIfUnused() {
        if (stored() && !a.sync.enabled() && !sharedMail() && portalSlot().isEmpty()) forget();
    }

    void forget() {
        ++generation;
        saving = 0;
        boolean mail = prefs.getInt(MAIL_PROVIDER, -1) >= 0 && !pending();
        prefs.edit().clear().apply();
        if (mail && a.mailbox != null) a.mailbox.cancelShared();
        STORAGE.execute(
                () -> {
                    if (!vault.forget())
                        a.runOnUiThread(
                                () -> {
                                    if (!a.isDestroyed())
                                        a.toast(
                                                t(
                                                        "Auto-login is off. Couldn’t confirm"
                                                                + " password removal.",
                                                        "已停用自動登入，但無法確認密碼是否已移除。"));
                                });
                });
    }

    void pause() {
        if (secureSheet != null && secureSheet == a.dialog) a.closeSheet();
        if (saving != 0 && saving == generation) forget();
        secureSheet = null;
    }

    void setup() {
        if (stored()) {
            a.campus.autoLogin();
        } else if (!pending() && saving == 0) entry();
    }

    void intro(LinearLayout p) {
        a.add(p, a.button(t("Use one NTU login", "使用同一組臺大帳密"), true, this::setup));
        a.space(p, 7);
        a.add(
                p,
                a.text(
                        t(
                                "Save once for COOL, native Mail and myNTU. Choose which services"
                                        + " to use.",
                                "儲存一次帳密，即可選擇在 COOL、原生信箱和 myNTU 自動登入。"),
                        13,
                        520,
                        MUTED));
    }

    private String replacement() {
        return t(
                "Using this NTU login replaces the current Mail login and closes the inbox"
                        + " and unsaved edits. Saved folders stay with the original account.",
                "若使用這組臺大帳密登入信箱，將取代原本的信箱登入資訊，並清除未儲存的變更。已儲存的資料夾會留在原帳號。");
    }

    private void chooseMail(boolean all) {
        Runnable enable =
                () -> {
                    int provider = a.campus.provider();
                    if (!stored() || provider == 2) return;
                    if (all) {
                        a.sync.setEnabled(true);
                        prefs.edit().putBoolean(MYNTU, true).apply();
                    }
                    if (!sharedMail()) {
                        prefs.edit().putInt(MAIL_PROVIDER, provider).apply();
                        a.mailbox.sharedChanged();
                    }
                    a.campus.autoLogin();
                };
        if (a.mailbox.hasIndependentLogin()) {
            a.confirm(
                    t("Replace Mail login?", "取代信箱登入資訊？"),
                    replacement(),
                    t("Use NTU login", "使用臺大帳密"),
                    false,
                    enable);
        } else enable.run();
    }

    private void turnOffMail() {
        disableMail();
        a.mailbox.cancelShared();
        updated();
    }

    private void updated() {
        if (!stored()) {
            a.closeSheet();
            a.render(true);
            a.toast(
                    t(
                            "Last service turned off. Saved NTU login removed.",
                            "已關閉最後一項服務，並刪除儲存的臺大帳密。"));
        } else a.campus.autoLogin();
    }

    void manage(LinearLayout p) {
        a.add(p, a.title(t("One NTU login", "共用臺大帳密"), 18));
        a.space(p, 7);
        a.add(
                p,
                a.note(
                        t(
                                "Choose where to use your encrypted NTU login on this phone.",
                                "此手機已加密儲存一組帳密。選擇要自動登入的服務。")));
        if (!prefs.getBoolean(CHECKED, false)) {
            a.space(p, 6);
            a.add(
                    p,
                    a.text(
                            t(
                                    "COOL will check the saved details the next time you sign in.",
                                    "下次登入 COOL 時，校方才會驗證已儲存的帳密。"),
                            13,
                            520,
                            MUTED));
        }
        a.space(p, 13);
        LinearLayout list = a.add(p, a.pad(a.card(), 8, 3));
        int provider = a.campus.provider();
        boolean mail = sharedMail(), portal = !portalSlot().isEmpty();
        CheckBox cool = a.loginCheck(list, "NTU COOL", a.sync.enabled(), BLUE);
        cool.setOnCheckedChangeListener(
                (v, on) -> {
                    a.sync.setEnabled(on);
                    updated();
                });
        a.rule(list);
        if (provider != 2) {
            CheckBox inbox = a.loginCheck(list, t("Native Mail", "原生信箱"), mail, BLUE);
            inbox.setOnCheckedChangeListener(
                    (v, on) -> {
                        if (on) chooseMail(false);
                        else if (a.mailbox.hasSharedDraft()) {
                            a.confirm(
                                    t("Sign out of Mail?", "登出信箱？"),
                                    t(
                                            "Unsaved edits will be lost. Other services keep"
                                                    + " their settings.",
                                            "尚未儲存的變更會遺失，其他服務不受影響。"),
                                    t("Sign out", "登出"),
                                    true,
                                    this::turnOffMail);
                        } else turnOffMail();
                    });
        } else {
            a.menu(
                    list,
                    "Mail",
                    t("Choose a mailbox", "選擇信箱"),
                    t("Exchange requires separate sign-in.", "Exchange 需另外登入。"),
                    a.campus::chooseAccount);
        }
        a.rule(list);
        if (provider == 0 && mail) {
            CheckBox server =
                    a.loginCheck(
                            list,
                            t("Student Webmail folders", "學號網頁信箱資料夾"),
                            studentWebmail(),
                            BLUE);
            server.setOnCheckedChangeListener((v, on) -> studentWebmail(on));
            a.add(
                    list,
                    a.pad(
                            a.text(
                                    t(
                                            "Refresh folders with your inbox. If the session"
                                                    + " expires, tap Sign in and retry to use your"
                                                    + " saved login.",
                                            "收信時一併同步校方資料夾。登入過期時，點選「登入後重試」即可使用儲存的帳密。"),
                                    12,
                                    510,
                                    MUTED),
                            9,
                            5,
                            9,
                            12));
            a.rule(list);
        }
        CheckBox site = a.loginCheck(list, "myNTU", portal, BLUE);
        site.setOnCheckedChangeListener(
                (v, on) -> {
                    if (on) prefs.edit().putBoolean(MYNTU, true).apply();
                    else disablePortal();
                    updated();
                });
        if (provider != 2 && !(mail && portal && available())) {
            a.space(p, 12);
            a.add(p, a.button(t("Use for all three", "三項服務皆使用此帳密"), true, () -> chooseMail(true)))
                    .setFilterTouchesWhenObscured(true);
        }
        a.space(p, 10);
        a.add(
                p,
                a.text(
                        t(
                                "NTU may still ask for verification. Turning off every service"
                                        + " removes the saved password. Open web sessions may stay"
                                        + " signed in.",
                                "校方仍可能要求額外驗證。關閉所有服務會刪除已儲存的密碼，已登入的網頁可能仍會保持登入狀態。"),
                        13,
                        500,
                        MUTED));
        if (!mail && a.mailbox.hasIndependentLogin()) {
            a.space(p, 9);
            a.mailbox.autoLoginRow(a.add(p, a.card()));
        }
        a.space(p, 12);
        a.add(
                p,
                a.button(
                        t("Done", "完成"),
                        false,
                        () -> {
                            a.closeSheet();
                            a.render(true);
                        }));
        a.add(
                p,
                a.linkButton(
                        t("Forget NTU login", "刪除臺大帳密"),
                        () -> {
                            a.confirm(
                                    t("Forget NTU login?", "刪除臺大帳密？"),
                                    t(
                                            "Remove the saved login from this phone and close any"
                                                    + " mailbox using it. Saved folders,"
                                                    + " courses and website sessions stay on this"
                                                    + " device.",
                                            "從此手機刪除已儲存的帳密，並關閉使用此登入的信箱。已儲存的資料夾、課程及網頁登入狀態會保留。"),
                                    t("Forget NTU login", "刪除臺大帳密"),
                                    true,
                                    () -> {
                                        a.sync.setEnabled(false);
                                        if (stored()) forget();
                                        a.closeSheet();
                                        a.render(true);
                                        a.toast(t("Saved NTU login removed", "已刪除臺大帳密"));
                                    });
                        }));
    }

    private void protect(EditText e, boolean password) {
        e.setSaveEnabled(false);
        e.setFilterTouchesWhenObscured(true);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        if (android.os.Build.VERSION.SDK_INT >= 29)
            e.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO);
        e.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | (password
                                ? InputType.TYPE_TEXT_VARIATION_PASSWORD
                                : InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
        e.setImeOptions(
                (password ? EditorInfo.IME_ACTION_DONE : EditorInfo.IME_ACTION_NEXT)
                        | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                        | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
    }

    private void entry() {
        if (a.sync.busy()) {
            a.toast(t("Wait for COOL to finish updating, then try again.", "請等待 COOL 更新完成後再試。"));
            return;
        }
        boolean signIn = !a.sync.exists() || a.sync.needsLogin();
        LinearLayout p = a.sheet(t("One NTU login", "共用臺大帳密"));
        Dialog sheet = secureSheet = a.dialog;
        sheet.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        a.add(
                p,
                a.note(
                        t(
                                "This independent app encrypts your NTU ID and password on this"
                                        + " phone. COOL signs in first. NTU may still ask for"
                                        + " verification.",
                                "此非官方 App 會在本機加密儲存臺大帳密，先登入 COOL。校方仍可能要求額外驗證。")));
        if (!a.sync.exists()) {
            a.space(p, 5);
            a.add(
                    p,
                    a.text(
                            t(
                                    "Read-only sync saves your COOL profile, courses, tasks,"
                                            + " grades, news and calendar here.",
                                    "唯讀同步會在本機儲存 COOL 個人資料、課程、待辦、成績、公告及行事曆。"),
                            13,
                            510,
                            MUTED));
        }
        if (a.sync.exists()) {
            a.space(p, 10);
            a.add(
                    p,
                    a.text(
                            t("Use the same NTU ID as your connected account.", "請使用已連結的臺大帳號。"),
                            14,
                            660,
                            NAVY));
            if (!a.sync.name().isEmpty()) a.add(p, a.note(a.sync.name()));
            if (!signIn)
                a.add(
                        p,
                        a.note(
                                t(
                                        "NTU will check these details the next time you sign in.",
                                        "下次登入時，臺大才會驗證帳密。")));
        }
        a.space(p, 14);
        EditText user =
                a.field(
                        p,
                        t("NTU ID", "臺大帳號"),
                        "",
                        t("Without @ntu.edu.tw", "不含 @ntu.edu.tw"),
                        false,
                        80);
        protect(user, false);
        EditText pass = a.field(p, t("NTU password", "臺大密碼"), "", t("Password", "密碼"), false, 512);
        protect(pass, true);
        user.setNextFocusForwardId(pass.getId());
        sheet.setOnDismissListener(
                ignored -> {
                    user.getText().clear();
                    pass.getText().clear();
                    if (a.dialog == sheet) a.dialog = null;
                    if (secureSheet == sheet) secureSheet = null;
                });
        int provider = a.campus.provider();
        boolean existing = a.mailbox.hasIndependentLogin();
        a.add(p, a.text(t("Also sign in automatically", "一併自動登入"), 14, 690, INK));
        CheckBox mail =
                provider == 2 ? null : a.loginCheck(p, t("Native Mail", "原生信箱"), !existing, BLUE);
        if (provider == 2)
            a.add(p, a.note(t("Exchange requires separate sign-in.", "Exchange 需另外登入。")));
        else if (existing) a.add(p, a.text(replacement(), 13, 550, 0xff875200));
        else
            a.add(
                    p,
                    a.pad(
                            a.text(
                                    t("Mailbox · ", "信箱類型 · ") + a.campus.kind(provider),
                                    12,
                                    520,
                                    MUTED),
                            37,
                            0,
                            0,
                            0));
        CheckBox folders =
                provider == 0
                        ? a.loginCheck(
                                p,
                                t("Sync Student Webmail folders", "同步學號網頁信箱資料夾"),
                                mail.isChecked(),
                                BLUE)
                        : null;
        if (folders != null) {
            folders.setEnabled(mail.isChecked());
            mail.setOnCheckedChangeListener(
                    (v, checked) -> {
                        folders.setEnabled(checked);
                        folders.setChecked(checked);
                    });
            a.add(
                    p,
                    a.pad(
                            a.text(
                                    t(
                                            "Sign in to wmail1.cc.ntu.edu.tw with the same saved"
                                                    + " login.",
                                            "使用同一組臺大帳密登入 wmail1.cc.ntu.edu.tw。"),
                                    12,
                                    520,
                                    MUTED),
                            37,
                            0,
                            0,
                            5));
        }
        CheckBox portal = a.loginCheck(p, "myNTU", true, BLUE);
        a.add(
                p,
                a.text(
                        t(
                                "Use a private phone. Anyone who unlocks it can open these"
                                        + " services.",
                                "請使用私人手機，能解鎖手機的人也能開啟這些服務。"),
                        13,
                        560,
                        0xff875200));
        a.space(p, 12);
        TextView save =
                a.add(
                        p,
                        a.button(
                                signIn
                                        ? t("Save and sign in", "儲存並登入")
                                        : t("Save on this phone", "儲存在此手機"),
                                true,
                                () -> {
                                    if (a.dialog != sheet
                                            || saving != 0
                                            || a.campus.provider() != provider) return;
                                    String name = user.getText().toString().trim();
                                    if (!name.matches("[a-zA-Z0-9][a-zA-Z0-9_.-]{0,23}")) {
                                        user.setError(
                                                t(
                                                        "Enter your NTU ID without @ntu.edu.tw.",
                                                        "請輸入不含 @ntu.edu.tw 的臺大帳號。"));
                                        user.requestFocus();
                                        return;
                                    }
                                    if (pass.length() < 1 || pass.length() > 24) {
                                        pass.setError(
                                                t(
                                                        "Use the 1–24 characters accepted by the"
                                                                + " NTU sign-in page.",
                                                        "請輸入臺大網頁接受的 1 至 24 個字元。"));
                                        pass.requestFocus();
                                        return;
                                    }
                                    char[] password = new char[pass.length()];
                                    pass.getText().getChars(0, password.length, password, 0);
                                    pass.getText().clear();
                                    user.getText().clear();
                                    a.sync.setEnabled(true);
                                    save(
                                            name,
                                            password,
                                            signIn,
                                            mail != null && mail.isChecked() ? provider : -1,
                                            portal.isChecked(),
                                            folders != null && folders.isChecked());
                                }));
        save.setFilterTouchesWhenObscured(true);
        pass.setOnEditorActionListener(
                (field, action, event) ->
                        action == EditorInfo.IME_ACTION_DONE && save.performClick());
        a.add(p, a.linkButton(t("Cancel", "取消"), a::closeSheet));
    }

    private void save(
            String user,
            char[] password,
            boolean signIn,
            int mail,
            boolean portal,
            boolean webmail) {
        String slot = UUID.randomUUID().toString();
        String id = owner();
        int job = saving = ++generation;
        LinearLayout panel = a.sheet(t("Saving securely…", "正在安全儲存…"));
        Dialog progress = secureSheet = a.dialog;
        progress.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        a.add(panel, new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal), MATCH, 5)
                .setIndeterminate(true);
        progress.setOnDismissListener(
                ignored -> {
                    if (a.dialog == progress) a.dialog = null;
                    if (secureSheet == progress) secureSheet = null;
                    if (saving == job && generation == job) forget();
                });
        prefs.edit().clear().putBoolean(PENDING, true).apply();
        STORAGE.execute(
                () -> {
                    boolean ok;
                    try {
                        ok = job == generation && vault.save(slot, user, password);
                    } catch (RuntimeException | LinkageError unavailable) {
                        ok = false;
                    } finally {
                        Arrays.fill(password, '\0');
                    }
                    boolean stored = ok;
                    a.runOnUiThread(
                            () -> {
                                if (job != generation) {
                                    if (a.dialog == progress) a.closeSheet();
                                    return;
                                }
                                saving = 0;
                                if (a.isDestroyed()
                                        || a.isFinishing()
                                        || a.dialog != progress
                                        || !progress.isShowing()
                                        || !a.sync.enabled()
                                        || !id.equals(owner())) {
                                    forget();
                                    return;
                                }
                                a.closeSheet();
                                if (!stored) {
                                    forget();
                                    a.toast(
                                            t(
                                                    "Couldn’t save securely. Use NTU sign-in"
                                                            + " instead.",
                                                    "無法安全儲存，請使用臺大登入。"));
                                    return;
                                }
                                prefs.edit()
                                        .putString(
                                                "studentWebmail", mail == 0 && webmail ? slot : "")
                                        .putString(SLOT, slot)
                                        .putString(OWNER, id)
                                        .putBoolean(PENDING, signIn)
                                        .putInt(MAIL_PROVIDER, mail)
                                        .putBoolean(MYNTU, portal)
                                        .apply();
                                if (signIn) a.sync.login(slot);
                                else {
                                    if (sharedMail()) a.mailbox.sharedChanged();
                                    a.render(true);
                                    a.toast(t("NTU login saved on this phone.", "已在本機儲存臺大帳密。"));
                                }
                            });
                });
    }
}
