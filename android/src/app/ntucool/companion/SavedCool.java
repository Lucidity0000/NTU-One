package app.ntucool.companion;

import static app.ntucool.companion.Design.*;

import android.app.Dialog;
import android.content.SharedPreferences;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Explicit local storage for COOL. Only the launcher writes this record. */
final class SavedCool {
    private static final ExecutorService STORAGE = Executors.newSingleThreadExecutor();
    private static volatile int generation;
    private static final String SLOT = "slot", OWNER = "owner", PENDING = "pending";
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

    boolean available() {
        String id = owner();
        return !pending()
                && !id.isEmpty()
                && a.sync.enabled()
                && a.sync.exists()
                && id.equals(prefs.getString(OWNER, ""))
                && !prefs.getString(SLOT, "").isEmpty();
    }

    String slot() {
        return available() ? prefs.getString(SLOT, "") : "";
    }

    void verified(String account) {
        if (!pending() && !available()) return;
        if (account.equals(owner()) && a.sync.enabled()) {
            prefs.edit()
                    .putString(OWNER, account)
                    .putBoolean(CHECKED, true)
                    .remove(PENDING)
                    .apply();
        } else forget();
    }

    void forget() {
        ++generation;
        saving = 0;
        prefs.edit().clear().apply();
        STORAGE.execute(
                () -> {
                    if (!vault.forget())
                        a.runOnUiThread(
                                () -> {
                                    if (!a.isDestroyed())
                                        a.toast(
                                                t(
                                                        "COOL auto-fill is off. Couldn’t confirm"
                                                                + " password removal.",
                                                        "已停用 COOL 自動填入，但無法確認密碼是否已移除。"));
                                });
                });
    }

    void pause() {
        if (secureSheet != null && secureSheet == a.dialog) a.closeSheet();
        if (saving != 0 && saving == generation) forget();
        secureSheet = null;
    }

    void row(LinearLayout panel) {
        if (available()) {
            a.add(
                    panel,
                    a.note(
                            prefs.getBoolean(CHECKED, false)
                                    ? t(
                                            "Your COOL login is saved on this phone.",
                                            "已在這支手機儲存 COOL 登入資訊。")
                                    : t(
                                            "Saved on this phone. NTU will check this login when"
                                                + " your session expires.",
                                            "已儲存於本機，登入過期後才會透過臺大驗證帳密。")));
            a.add(
                    panel,
                    a.linkButton(
                            t("Forget COOL login", "刪除 COOL 帳密"),
                            () -> {
                                forget();
                                a.closeSheet();
                                a.toast(t("Saved COOL login removed", "已移除 COOL 登入資訊"));
                            }));
        } else {
            a.add(panel, a.linkButton(t("Save COOL login", "儲存 COOL 帳密"), this::entry));
        }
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
        if (!a.sync.enabled()) return;
        boolean signIn = !a.sync.exists() || a.sync.needsLogin();
        LinearLayout p = a.sheet(t("Save COOL login", "儲存 COOL 帳密"));
        Dialog sheet = secureSheet = a.dialog;
        sheet.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        a.add(
                p,
                a.note(
                        t(
                                "This independent app will encrypt your NTU ID and password on this"
                                        + " phone. When COOL expires, it will try once on"
                                        + " adfs.ntu.edu.tw. NTU may still ask for verification.",
                                "此非官方 App 會在本機加密儲存臺大帳密。COOL 登入過期後，會在 adfs.ntu.edu.tw"
                                        + " 嘗試登入一次。校方仍可能要求額外驗證。")));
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
                                        "NTU will check these details the next time your session"
                                            + " expires.",
                                        "登入過期後，才會透過臺大驗證帳密。")));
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
        a.add(
                p,
                a.text(
                        t(
                                "Use only on a private phone. Anyone who can unlock it may access"
                                        + " your courses.",
                                "請僅在私人手機上使用。能解鎖手機的人也可能存取你的課程。"),
                        13,
                        560,
                        0xff875200));
        a.space(p, 14);
        TextView save =
                a.add(
                        p,
                        a.button(
                                signIn
                                        ? t("Save and sign in", "儲存並登入")
                                        : t("Save on this phone", "儲存在此手機"),
                                true,
                                () -> {
                                    if (a.dialog != sheet || !a.sync.enabled() || saving != 0)
                                        return;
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
                                    save(name, password, signIn);
                                }));
        save.setFilterTouchesWhenObscured(true);
        pass.setOnEditorActionListener(
                (field, action, event) ->
                        action == EditorInfo.IME_ACTION_DONE && save.performClick());
        a.add(p, a.linkButton(t("Cancel", "取消"), a::closeSheet));
    }

    private void save(String user, char[] password, boolean signIn) {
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
                                        .putString(SLOT, slot)
                                        .putString(OWNER, id)
                                        .putBoolean(PENDING, signIn)
                                        .apply();
                                if (signIn) a.sync.login(slot);
                                else
                                    a.toast(
                                            t(
                                                    "Login saved for the next time COOL expires.",
                                                    "已儲存帳密，將於 COOL 登入過期時使用。"));
                            });
                });
    }
}
