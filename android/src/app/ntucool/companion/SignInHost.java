package app.ntucool.companion;

import android.os.Build;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

/** Only an active, focused university authentication surface may start a saved login. */
abstract class SignInHost extends Design {
    static final String DOCUMENT_READY =
            "window === window.top && window.isSecureContext && document.readyState ==="
                    + " 'complete' && document.visibilityState === 'visible' &&"
                    + " document.hasFocus()";

    abstract boolean active(WebView view);

    abstract boolean canSignIn(WebView view);

    abstract void signInUnavailable();

    private ScrollView progress;
    private LinearLayout panel;
    private View content;
    private int accessibility;
    private Runnable cancel;
    private boolean waiting;
    private final Runnable timeout = this::signInTimeout;

    void signInTimeout() {
        signInUnavailable();
    }

    final boolean covered() {
        return progress != null;
    }

    // The official form must be attached to a real foreground window for the existing
    // one-shot adapter. Keep an opaque, accessible native surface above the whole browser
    // (including its controls) until the destination is verified or the user asks to type.
    final void checking(String service, String explanation, Runnable onCancel) {
        if (waiting) return; // Redirects must not extend the time limit.
        if (!covered()) {
            content = shell.getChildAt(0);
            accessibility = content.getImportantForAccessibility();
            content.setImportantForAccessibility(
                    View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            progress = place(shell, new ScrollView(this), MATCH, MATCH, Gravity.CENTER, 0, 0);
            progress.setBackgroundColor(bg(FAINT));
            progress.setFillViewport(true);
            progress.setClickable(true);
            progress.setSaveEnabled(false);
            if (Build.VERSION.SDK_INT >= 28) progress.setAccessibilityPaneTitle(service);
            LinearLayout center = column();
            center.setGravity(Gravity.CENTER);
            progress.addView(center, new FrameLayout.LayoutParams(MATCH, WRAP));
            int side = Math.max(gutter(), (width() - 480) / 2);
            panel = add(pad(center, side, 24), pad(card(), 21, 22));
            panel.setGravity(Gravity.CENTER);
            InputMethodManager keyboard = getSystemService(InputMethodManager.class);
            if (keyboard != null && shell.getWindowToken() != null)
                keyboard.hideSoftInputFromWindow(shell.getWindowToken(), 0);
        }
        waiting = true;
        cancel = onCancel;
        panel.removeAllViews();
        add(panel, round(pad(icon("LockKeyhole", BLUE), 12, 12), LIGHT, 23, 0), 46, 46);
        message(t("Signing in to ", "正在登入 ") + service + "…", explanation);
        ProgressBar bar =
                add(
                        panel,
                        new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal),
                        MATCH,
                        4);
        bar.setIndeterminate(true);
        space(panel, 10);
        add(panel, linkButton(t("Cancel", "取消"), cancel));
        shell.postDelayed(timeout, 24000);
    }

    private void message(String heading, String detail) {
        space(panel, 16);
        TextView status = add(panel, title(heading, 19));
        status.setGravity(Gravity.CENTER);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        space(panel, 9);
        add(panel, note(detail)).setGravity(Gravity.CENTER);
        space(panel, 16);
    }

    final void offerManual(String host, Runnable continueSignIn) {
        if (!waiting || isFinishing() || isDestroyed()) return;
        waiting = false;
        shell.removeCallbacks(timeout);
        panel.removeAllViews();
        add(panel, icon("LockKeyhole", BLUE), 27, 27);
        message(
                t("Finish signing in", "完成登入"),
                t(
                                "NTU needs your input. Continue on the official sign-in page.",
                                "臺大需要您進一步確認，請在校方登入頁面完成驗證。")
                        + "\n"
                        + host);
        TextView manual =
                add(panel, button(t("Continue to NTU sign-in", "前往臺大登入"), true, continueSignIn));
        manual.setFilterTouchesWhenObscured(true);
        space(panel, 6);
        add(panel, linkButton(t("Cancel", "取消"), cancel));
    }

    final void uncover() {
        if (!covered()) return;
        shell.removeCallbacks(timeout);
        waiting = false;
        content.setImportantForAccessibility(accessibility);
        shell.removeView(progress);
        progress = null;
        panel = null;
        content = null;
        cancel = null;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (covered() && !event.isSystem() && !progress.hasFocus()) {
            // A hardware keyboard must never type into a covered password field.
            if (event.getAction() == KeyEvent.ACTION_DOWN)
                panel.getChildAt(panel.getChildCount() - 1).requestFocus();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    // A site must not create its own dialog above the native sign-in or a detached reader.
    class SignInChrome extends WebChromeClient {
        private boolean suppress(WebView view, JsResult result) {
            if (!covered() && view.isAttachedToWindow()) return false;
            result.cancel();
            return true;
        }

        @Override
        public boolean onJsAlert(WebView view, String url, String message, JsResult result) {
            return suppress(view, result);
        }

        @Override
        public boolean onJsConfirm(WebView view, String url, String message, JsResult result) {
            return suppress(view, result);
        }

        @Override
        public boolean onJsPrompt(
                WebView view,
                String url,
                String message,
                String placeholder,
                JsPromptResult result) {
            return suppress(view, result);
        }

        @Override
        public boolean onJsBeforeUnload(WebView view, String url, String message, JsResult result) {
            return suppress(view, result);
        }
    }

    @Override
    protected void onDestroy() {
        uncover();
        super.onDestroy();
    }
}
