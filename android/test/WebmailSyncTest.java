package app.ntucool.companion;

import static app.ntucool.companion.WebmailSnapshot.*;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.net.http.SslCertificate;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.widget.CheckBox;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

/**
 * Offline, two-process integration test. No Internet permission. A monitor guards against opening a
 * website.
 */
public final class WebmailSyncTest extends Instrumentation {
    private StudentActivity a;
    private Mailbox mail;
    private WebmailInbox inbox;
    private String stage = "launch";
    private static final int NORMAL = 0, LOGIN = 1, WRONG = 2, STALL = 3, PROMPT = 4;

    private static void offline(Context context) {
        require("app.ntucool.synccheck".equals(context.getPackageName()));
        require(context.checkSelfPermission("android.permission.INTERNET") != 0);
    }

    static final class Pages extends WebView {
        private volatile int mode;

        Pages(Context context) {
            super(context);
            offline(context);
        }

        @Override
        public SslCertificate getCertificate() {
            return new SslCertificate(
                    "CN=fixture", "CN=fixture", new Date(0), new Date(Long.MAX_VALUE));
        }

        @Override
        public void loadUrl(String url) {
            require(getParent() == null && !isAttachedToWindow());
            try (FileInputStream file = getContext().openFileInput("case")) {
                mode = file.read();
            } catch (Exception e) {
                throw new AssertionError(e);
            }
            if (mode != STALL) super.loadUrl(url);
        }

        // Called on WebView's request thread, after the production origin and method checks.
        // loadDataWithBaseURL instead triggers a data: request on some WebView versions.
        WebResourceResponse response(WebResourceRequest request) {
            String url = request.getUrl().toString();
            if (!request.isForMainFrame()) return html("");
            String base = "/rc/?_task=mail&amp;_mbox=INBOX";
            String owner = mode == WRONG ? "other" : "fixture";
            String page =
                    "<script>window.rcmail={env:{task:'mail',mailbox:'INBOX',messagecount:1,"
                            + "username:'"
                            + owner
                            + "@ntu.edu.tw'}};</script>";
            if (mode == LOGIN) page = "<form id='login-form'><input type='password'></form>";
            else if (mode == PROMPT) page = "<script>prompt('Fixture prompt')</script>";
            else if (url.contains("_action=show"))
                page +=
                        "<div id='messagebody'>Meeting at noon. <a"
                                + " href='https://example.org/room'>Room map</a></div><div"
                                + " id='attachment-list'><a href='"
                                + base
                                + "&amp;_uid=19&amp;_action=get&amp;_part=2'>Notes.txt</a></div>";
            else
                page +=
                        "<ul id='mailboxlist'><li><a href='"
                                + base
                                + "'>Inbox</a></li></ul><table id='messagelist'><tr"
                                + " class='unread'><td class='fromto'>Teaching Team</td><td"
                                + " class='subject'><span class='subject'><a href='"
                                + base
                                + "&amp;_uid=19&amp;_action=show'>Office hours</a></span></td><td"
                                + " class='date'>Today</td></tr></table>";
            return html("<!doctype html><meta charset='utf-8'>" + page);
        }

        private static WebResourceResponse html(String page) {
            return new WebResourceResponse(
                    "text/html",
                    "UTF-8",
                    new ByteArrayInputStream(page.getBytes(StandardCharsets.UTF_8)));
        }
    }

    static MailClient.Attachment fixtureFile(String url, String name) {
        require(url.contains("_uid=19") && url.contains("_part=2") && name.equals("Notes.txt"));
        byte[] bytes =
                new byte[1200000]; // Verify transport of a payload larger than the Binder limit.
        java.util.Arrays.fill(bytes, (byte) ' ');
        byte[] title = "Offline lecture notes".getBytes(StandardCharsets.UTF_8);
        System.arraycopy(title, 0, bytes, 0, title.length);
        return new MailClient.Attachment(name, "text/plain", bytes, StandardCharsets.UTF_8);
    }

    private void mode(int value) throws Exception {
        try (FileOutputStream file = a.openFileOutput("case", 0)) {
            file.write(value);
        }
    }

    private static void require(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static Field field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static Object get(Object o, String name) throws Exception {
        return field(o, name).get(o);
    }

    private static TextView find(View view, String text) {
        if (view instanceof TextView
                && ((TextView) view).getText().toString().startsWith(text)
                && (!"Open".equals(text) || text.contentEquals(((TextView) view).getText())))
            return (TextView) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView match = find(group.getChildAt(i), text);
                if (match != null) return match;
            }
        }
        return null;
    }

    private TextView dialog(String text) {
        return a.dialog == null ? null : find(a.dialog.getWindow().getDecorView(), text);
    }

    private TextView status(String text) {
        require(a.dialog == null);
        return find(a.shell, text);
    }

    private static void click(View view) {
        require(view != null);
        while (!view.isClickable()) view = (View) view.getParent();
        if (view instanceof CheckBox) {
            CheckBox box = (CheckBox) view;
            boolean before = box.isChecked();
            box.performClick();
            require(box.isChecked() != before);
        } else require(view.performClick());
    }

    private <T> T ui(Callable<T> fn) throws Exception {
        FutureTask<T> task = new FutureTask<>(fn);
        runOnMainSync(task);
        return task.get();
    }

    private void await(Callable<Boolean> condition) throws Exception {
        // Wait past the client deadline so a renderer failure reports the actual result.
        long until = SystemClock.uptimeMillis() + 75000;
        while (!ui(condition)) {
            if (SystemClock.uptimeMillis() > until)
                throw new AssertionError("Timed out, status " + ui(() -> get(inbox, "problem")));
            SystemClock.sleep(100);
        }
        waitForIdleSync();
    }

    private void stage(String name) {
        stage = name;
        Bundle update = new Bundle();
        update.putString("stage", name);
        sendStatus(1, update);
    }

    @SuppressWarnings("unchecked")
    private void seed() throws Exception {
        JSONObject row =
                new JSONObject()
                        .put("from", "Teaching Team")
                        .put("subject", "Office hours")
                        .put("date", "Today")
                        .put("id", "19")
                        .put("unread", true);
        WebmailSnapshot folder =
                new WebmailSnapshot(
                        new JSONObject()
                                .put("id", "INBOX")
                                .put("name", "Inbox")
                                .put("kind", "inbox")
                                .put("rows", new JSONArray().put(row)));
        ((Map<String, WebmailSnapshot>) get(inbox, "folders")).put("INBOX", folder);
        field(inbox, "selected").set(inbox, "INBOX");
        a.render(false);
    }

    @Override
    public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    @Override
    public void onStart() {
        Bundle result = new Bundle();
        try {
            offline(getTargetContext());
            ActivityMonitor browser = addMonitor(CampusActivity.class.getName(), null, true);
            a =
                    (StudentActivity)
                            startActivitySync(
                                    new Intent(getTargetContext(), StudentActivity.class)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            mail = a.mailbox;
            inbox = (WebmailInbox) get(mail, "server");
            ui(
                    () -> {
                        a.zh = false;
                        a.prefs.edit().remove("mailAskBeforeRead").apply();
                        field(mail, "signedIn").set(mail, true);
                        field(mail, "connection")
                                .set(mail, new MailClient("fixture", "test-only".toCharArray(), 0));
                        a.go(StudentActivity.MAIL);
                        seed();
                        return null;
                    });
            waitForIdleSync();
            stage("warning cancellation");
            ui(
                    () -> {
                        click(find(a.main, "Office hours"));
                        require(dialog("Open unread message?") != null);
                        click(dialog("Don’t ask again"));
                        click(dialog("Cancel"));
                        require(a.prefs.getBoolean("mailAskBeforeRead", true));
                        mail.options();
                        CheckBox ask = (CheckBox) dialog("Ask before opening unread mail");
                        require(ask.isChecked());
                        click(ask);
                        require(!a.prefs.getBoolean("mailAskBeforeRead", true));
                        a.closeSheet();
                        // An unread, uncached row must go straight to the reader with
                        // alerts disabled. Cancel before the service binds.
                        View scroll = a.scroll;
                        click(find(a.main, "Office hours"));
                        require(inbox.running() && status("Opening message") != null);
                        click(status("Cancel"));
                        require(!inbox.running() && !inbox.reading() && scroll == a.scroll);
                        inbox.sync();
                        require(inbox.running() && status("Syncing NTU folders") != null);
                        click(find(a.main, "Office hours"));
                        require(inbox.running() && status("Opening message") != null);
                        require(mail.back() && !inbox.running() && scroll == a.scroll);
                        a.zh = true;
                        mail.options();
                        CheckBox restore = (CheckBox) dialog("開啟未讀郵件前先詢問");
                        require(!restore.isChecked());
                        click(restore);
                        a.closeSheet();
                        a.zh = false;
                        click(find(a.main, "Office hours"));
                        require(dialog("Open unread message?") != null);
                        click(dialog("Cancel"));
                        return null;
                    });
            waitForIdleSync();
            result.putString("readOptions", "PASS");
            stage("nonblocking inbox refresh");
            mode(STALL);
            ui(
                    () -> {
                        inbox.leave();
                        a.render(false);
                        View scroll = a.scroll;
                        java.lang.reflect.Method start =
                                WebmailInbox.class.getDeclaredMethod(
                                        "start", WebmailSnapshot.Row.class, boolean.class);
                        start.setAccessible(true);
                        start.invoke(inbox, null, true);
                        require(inbox.running() && mail.canRefresh() && a.dialog == null);
                        require(find(a.main, "Syncing NTU folders") != null);
                        click(find(a.main, "Cancel"));
                        require(!inbox.running() && mail.canRefresh() && a.scroll == scroll);
                        require(find(a.main, "NTU server folders") != null);
                        inbox.sync();
                        require(status("Syncing NTU folders") != null);
                        require(find(a.main, "NTU server folders") == null);
                        click(status("Cancel"));
                        require(a.scroll == scroll && find(a.main, "NTU server folders") != null);
                        seed();
                        return null;
                    });
            result.putString("background", "PASS");
            stage("sign-in required");
            mode(LOGIN);
            ui(
                    () -> {
                        inbox.sync();
                        require(status("Syncing NTU folders") != null);
                        return null;
                    });
            await(() -> !inbox.running());
            int code = ui(() -> (int) get(inbox, "problem"));
            stage += " (result " + code + ")";
            if (code == ENGINE) {
                android.content.pm.PackageInfo provider = WebView.getCurrentWebViewPackage();
                require(
                        provider == null
                                || Integer.parseInt(provider.versionName.split("[.]")[0]) < 96);
                ui(
                        () -> {
                            require(status("Update Android System WebView") != null);
                            click(status("Dismiss"));
                            require(status("Retry") == null && inbox.selected());
                            return null;
                        });
                result.putString("sync", "PASS unsupported engine returned to Mail");
            } else {
                require(code == SIGN_IN && ui(() -> status("Sign in and retry") != null));
                result.putString("loginRequired", "PASS");
                stage("sync");
                mode(NORMAL);
                ui(
                        () -> {
                            a.closeSheet();
                            // A verified sign-in result should retry the interrupted request once.
                            Intent intent = new Intent().putExtra("serverFolder", "signin");
                            require(mail.attachWebmail(intent));
                            require(!intent.hasExtra("mailUid") && !intent.hasExtra("mailName"));
                            mail.webmailResult(COMPLETE);
                            inbox.resume();
                            require(inbox.running());
                            return null;
                        });
                await(() -> !inbox.running());
                require(
                        ui(
                                () ->
                                        (int) get(inbox, "problem") == COMPLETE
                                                && find(a.main, "Office hours") != null));
                stage("read and remember");
                ui(
                        () -> {
                            click(find(a.main, "Office hours"));
                            click(dialog("Don’t ask again"));
                            click(dialog("Open"));
                            require(!a.prefs.getBoolean("mailAskBeforeRead", true));
                            return null;
                        });
                await(() -> !inbox.running());
                require(ui(() -> inbox.reading() && find(a.main, "Room map") != null));
                stage("reopen");
                mode(STALL);
                ui(
                        () -> {
                            require(inbox.back());
                            click(find(a.main, "Office hours"));
                            require(inbox.reading() && !inbox.running() && a.dialog == null);
                            return null;
                        });
                result.putString("cache", "PASS");
                stage("expired attachment session");
                mode(LOGIN);
                ui(
                        () -> {
                            click(find(a.main, "Notes.txt"));
                            return null;
                        });
                await(() -> !inbox.running());
                ui(
                        () -> {
                            require(inbox.reading() && status("Sign in and retry") != null);
                            a.closeSheet();
                            Intent intent = new Intent().putExtra("serverFolder", "signin");
                            require(mail.attachWebmail(intent));
                            require(!intent.hasExtra("mailPart") && !intent.hasExtra("mailName"));
                            mail.webmailResult(UNAVAILABLE);
                            inbox.resume();
                            require(inbox.reading() && !inbox.running());
                            require(status("Sign in and retry") != null);
                            return null;
                        });
                stage("verified attachment");
                mode(NORMAL);
                ui(
                        () -> {
                            require(
                                    mail.attachWebmail(
                                            new Intent().putExtra("serverFolder", "signin")));
                            mail.webmailResult(COMPLETE);
                            inbox.resume();
                            require(inbox.running());
                            return null;
                        });
                await(() -> dialog("Offline lecture notes") != null);
                result.putString("attachment", "PASS");
                stage("cancel and timeout");
                mode(STALL);
                ui(
                        () -> {
                            a.closeSheet();
                            require(inbox.back());
                            inbox.sync();
                            click(status("Cancel"));
                            require(!inbox.running() && a.dialog == null);
                            inbox.sync();
                            return null;
                        });
                await(() -> !inbox.running());
                require(ui(() -> (int) get(inbox, "problem") == TIMEOUT && inbox.selected()));
                result.putString("timeout", "PASS");
                stage("blocked website prompt");
                mode(PROMPT);
                ui(
                        () -> {
                            click(status("Retry"));
                            return null;
                        });
                await(() -> !inbox.running());
                require(ui(() -> (int) get(inbox, "problem") == DENIED && inbox.selected()));
                result.putString("blockedPrompt", "PASS");
                stage("wrong account");
                mode(WRONG);
                ui(
                        () -> {
                            click(status("Retry"));
                            return null;
                        });
                await(() -> !inbox.running());
                require(
                        ui(
                                () ->
                                        (int) get(inbox, "problem") == ACCOUNT
                                                && !inbox.selected()
                                                && ((Map<?, ?>) get(inbox, "recent")).isEmpty()));
                result.putString("sync", "PASS");
            }
            stage("sign-out");
            ui(
                    () -> {
                        a.closeSheet();
                        inbox.sync();
                        require(inbox.running());
                        mail.signOut();
                        require(!inbox.running() && !inbox.selected() && !inbox.reading());
                        return null;
                    });
            require(browser.getHits() == 0);
            removeMonitor(browser);
            finish(Activity.RESULT_OK, result);
        } catch (Throwable t) {
            android.util.Log.e("WebmailSyncTest", stage, t);
            result.putString("failure", stage + " " + t);
            finish(Activity.RESULT_CANCELED, result);
        }
    }
}
