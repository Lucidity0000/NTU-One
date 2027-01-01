package app.ntucool.companion;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.PixelFormat;
import android.net.http.SslCertificate;
import android.os.Bundle;
import android.view.View;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;

/**
 * Real Android activities, native controls and JS adapters. Every request is served from memory in
 * the disposable APK. This application has no Internet permission.
 */
public final class SignInUiTest extends NativeUiTest<SignInHost> {
    private static final String LOGIN = MyNtuSites.LOGIN_ORIGIN + "/p/s/login2/p1.php";
    private static final String MAIL = "https://wmail1.cc.ntu.edu.tw/rc/index.php";
    private static final String INBOX = "https://wmail1.cc.ntu.edu.tw/rc/?_task=mail";
    private static final String GRADES = MyNtuSites.find("grades").url;
    private static final String PORTAL = MyNtuSites.find("portal").url(false);
    private static final String SLOT = UUID.randomUUID().toString();
    private static volatile boolean challenge, signed, allowManual, exposed, wrong, stalled;
    private static volatile int submissions;
    private static Pages engine;
    private Results caller;

    public static final class Results extends Activity {
        private int status;

        @Override
        protected void onActivityResult(int request, int code, Intent result) {
            super.onActivityResult(request, code, result);
            status =
                    code == RESULT_OK && result != null ? result.getIntExtra("mailStatus", -1) : -1;
        }
    }

    static final class Pages extends WebView {
        private final SignInHost host;

        Pages(SignInHost host) {
            super(host);
            require(
                    host.checkSelfPermission(Manifest.permission.INTERNET)
                            == PackageManager.PERMISSION_DENIED);
            this.host = host;
            engine = this;
        }

        @Override
        public SslCertificate getCertificate() {
            return new SslCertificate(
                    "CN=fixture", "CN=fixture", new Date(0), new Date(Long.MAX_VALUE));
        }

        @Override
        public void loadUrl(String url) {
            if (!stalled) super.loadUrl(url);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            // Observe every paint, including the very first login and the redirect
            // back to an already authenticated mailbox after manual input.
            String url = getUrl();
            if (!host.isFinishing()
                    && !PORTAL.equals(url)
                    && !(allowManual && (MAIL.equals(url) || LOGIN.equals(url)))
                    && !shielded(host)) exposed = true;
            super.onDraw(canvas);
        }
    }

    private static boolean shielded(SignInHost host) {
        if (!host.covered() || host.shell.getChildCount() != 2) return false;
        View content = host.shell.getChildAt(0), cover = host.shell.getChildAt(1);
        return content.getImportantForAccessibility()
                        == View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                && cover.getBackground().getOpacity() == PixelFormat.OPAQUE
                && cover.getWidth() >= content.getWidth()
                && cover.getHeight() >= content.getHeight()
                && cover.isShown()
                && cover.isClickable();
    }

    private static String redirect(String url) {
        return "<script>location.replace('" + url + "')</script>";
    }

    static WebResourceResponse response(WebView view, WebResourceRequest request) {
        String url = request.getUrl().toString();
        String html = "";
        if (request.isForMainFrame()) {
            if (CampusUrls.STUDENT.equals(url)) html = redirect(signed ? INBOX : MAIL);
            else if (MAIL.equals(url))
                html =
                        challenge
                                ? "<form id='login-form'><input type='password'><input"
                                      + " autocomplete='one-time-code'></form><script>prompt('fixture');</script>"
                                : "<body class='task-login'><form id='login-form' name='login-form'"
                                        + " method='post' action='/rc/?_task=login'><input"
                                        + " type='hidden' name='_token' value='fixture-only'><input"
                                        + " type='hidden' name='_task' value='login'><input"
                                        + " type='hidden' name='_action' value='login'><input"
                                        + " type='hidden' name='_timezone' id='rcmlogintz'"
                                        + " value='Asia/Taipei'><input type='hidden' name='_url'"
                                        + " id='rcmloginurl' value=''><input name='_user'"
                                        + " id='rcmloginuser' class='form-control' required"
                                        + " type='text'><input name='_pass' id='rcmloginpwd'"
                                        + " class='form-control' required type='password'><button"
                                        + " type='submit' id='rcmloginsubmit'>Login</button></form>"
                                        + "<script>window.rcmail={env:{task:'login'}};</script>";
            else if ("POST".equals(request.getMethod())) {
                submissions++;
                signed = true;
                html =
                        redirect(
                                LOGIN.equals(url)
                                        ? ((Pages) view).host instanceof AcademicActivity
                                                ? GRADES
                                                : PORTAL
                                        : INBOX);
            } else if (INBOX.equals(url)) {
                String owner = wrong ? "other" : "fixture";
                html =
                        "<script>window.rcmail={env:{task:'mail',username:'"
                                + owner
                                + "@ntu.edu.tw'}};</script>";
            } else if (LOGIN.equals(url)) {
                html =
                        "<title>iNTU SSO</title><form name='p1' action='p1.php'"
                            + " method='post'><input type='text' name='user' class='form-control'"
                            + " id='exampleInputEmail1' placeholder='NTU ID'><input type='password'"
                            + " name='pass' class='form-control' id='exampleInputPassword1'"
                            + " placeholder='Password'><button type='submit' class='submitbutton"
                            + " btn btn-default'>確認送出 Submit</button><button type='reset'"
                            + " class='resetbutton btn btn-default'>清除重填 Reset</button></form>"
                                + (challenge ? "<input autocomplete='one-time-code'>" : "");
            } else if (GRADES.equals(url)) {
                html =
                        signed
                                ? "<table><thead><tr><th>Course"
                                        + " name</th><th>Grade</th></tr></thead><tr><td>Fixture"
                                        + " course</td><td>A-</td></tr></table>"
                                : redirect(LOGIN);
            } else if (MyNtuSites.signIn(false).equals(url))
                html = redirect(signed ? PORTAL : LOGIN);
            else if (PORTAL.equals(url)) html = "<h1>Requested service</h1>";
        }
        return new WebResourceResponse(
                "text/html",
                "UTF-8",
                new ByteArrayInputStream(
                        ("<!doctype html><meta charset='utf-8'>" + html)
                                .getBytes(StandardCharsets.UTF_8)));
    }

    private void open(Intent request) throws Exception {
        exposed = allowManual = false;
        submissions = 0;
        engine = null;
        caller.status = 0;
        ActivityMonitor monitor = addMonitor(request.getComponent().getClassName(), null, false);
        ui(
                () -> {
                    caller.startActivityForResult(request, 1);
                    return null;
                });
        a = (SignInHost) monitor.waitForActivityWithTimeout(30000);
        removeMonitor(monitor);
        require(a != null);
    }

    private void mail(boolean saved) throws Exception {
        String proof = UUID.randomUUID().toString();
        Intent request =
                CampusActivity.intent(caller, CampusUrls.STUDENT, false, 0, true)
                        .putExtra("serverFolder", "signin")
                        .putExtra("mailChallenge", proof)
                        .putExtra("mailBinding", WebmailSnapshot.binding(proof, "fixture"));
        if (saved) request.putExtra("studentMailSlot", SLOT);
        open(request);
    }

    private void returned(int status) throws Exception {
        await(() -> caller.hasWindowFocus() && caller.status != 0);
        require(caller.status == status && !exposed);
    }

    private void close() throws Exception {
        require(!exposed);
        ui(
                () -> {
                    a.finish();
                    return null;
                });
        await(() -> caller.hasWindowFocus());
    }

    @Override
    public void onStart() {
        Bundle result = new Bundle();
        CoolVault vault = null;
        try {
            require("app.ntucool.synccheck".equals(getTargetContext().getPackageName()));
            require(
                    getTargetContext().checkSelfPermission(Manifest.permission.INTERNET)
                            == PackageManager.PERMISSION_DENIED);
            vault = new CoolVault(getTargetContext());
            stage("offline login fixture");
            caller =
                    (Results)
                            startActivitySync(
                                    new Intent(getTargetContext(), Results.class)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            require(vault.save(SLOT, "fixture", "sample-only".toCharArray()));
            stage("cancel or time out without opening a website");
            stalled = true;
            mail(true);
            await(() -> shielded(a) && a.hasWindowFocus() && engine != null);
            click("Cancel");
            returned(WebmailSnapshot.CANCELLED);
            mail(false);
            await(() -> shielded(a));
            ui(
                    () -> {
                        a.signInTimeout();
                        return null;
                    });
            returned(WebmailSnapshot.TIMEOUT);
            stalled = false;
            result.putString("cancel", "PASS");

            stage("mail first sign-in");
            mail(true);
            returned(WebmailSnapshot.COMPLETE);
            require(submissions == 1);
            stage("existing session");
            mail(true);
            returned(WebmailSnapshot.COMPLETE);
            require(submissions == 0);
            wrong = true;
            mail(true);
            returned(WebmailSnapshot.ACCOUNT);
            wrong = false;
            result.putString("account", "PASS");

            stage("verification requires user choice");
            signed = false;
            challenge = true;
            mail(true);
            await(() -> find("Continue to NTU sign-in") != null && shielded(a));
            require(!exposed && submissions == 0);
            allowManual = true;
            click("Continue to NTU sign-in");
            await(() -> !a.covered());
            ui(
                    () -> {
                        engine.loadUrl(INBOX);
                        return null;
                    });
            returned(WebmailSnapshot.COMPLETE);
            mail(false);
            await(() -> find("Continue to NTU sign-in") != null && shielded(a));
            click("Cancel");
            returned(WebmailSnapshot.CANCELLED);
            result.putString("manual", "PASS");

            stage("myNTU without a saved login");
            open(CampusActivity.intent(caller, MyNtuSites.signIn(false), false, 0, false));
            await(() -> find("Continue to NTU sign-in") != null && shielded(a));
            require(!exposed && submissions == 0);
            close();
            stage("myNTU sign-in behind native progress");
            challenge = false;
            for (int i = 0; i < 2; i++) {
                open(
                        CampusActivity.intent(caller, MyNtuSites.signIn(false), false, 0, false)
                                .putExtra("portalSlot", SLOT));
                await(() -> !a.covered() && engine != null && PORTAL.equals(engine.getUrl()));
                require(submissions == (i == 0 ? 1 : 0));
                close();
            }
            result.putString("portal", "PASS");
            stage("first and repeat grades visits");
            signed = false;
            Intent academic =
                    new Intent(caller, AcademicActivity.class)
                            .putExtra("portalSlot", SLOT)
                            .putExtra("service", "grades");
            for (int i = 0; i < 2; i++) {
                open(academic);
                await(() -> find("Fixture course") != null && !a.covered());
                require(submissions == (i == 0 ? 1 : 0));
                close();
            }
            signed = false;
            challenge = true;
            open(academic);
            await(() -> find("Continue to NTU sign-in") != null && shielded(a));
            require(submissions == 0);
            close();
            result.putString("records", "PASS");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            android.util.Log.e("SignInUiTest", stage, failure);
            result.putString(
                    "error",
                    stage
                            + " "
                            + failure
                            + " result "
                            + (caller == null ? 0 : caller.status)
                            + " submissions "
                            + submissions
                            + " exposed "
                            + exposed);
            finish(Activity.RESULT_CANCELED, result);
        } finally {
            if (vault != null) vault.forget();
        }
    }
}
