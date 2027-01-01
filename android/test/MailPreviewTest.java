package app.ntucool.companion;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Layout;
import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.text.style.ImageSpan;
import android.text.style.URLSpan;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

/** Disposable, permission-free mail viewer. Intercept every external launch in the host. */
public final class MailPreviewTest extends Instrumentation {
    public static final class Host extends Design {
        private MailAttachments preview;
        private MailLinks links;
        private Intent external;
        private String recipient;

        public void onCreate(Bundle state) {
            super.onCreate(state);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            setupWindow();
            links = new MailLinks(this, address -> recipient = address);
            preview = new MailAttachments(this, links);
        }

        @Override
        public void startActivity(Intent intent) {
            external = intent;
        }

        @Override
        protected void onDestroy() {
            preview.close();
            super.onDestroy();
        }
    }

    private Host host;
    private String stage = "startup";

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        start();
    }

    @Override
    public void onStart() {
        Bundle result = new Bundle();
        try {
            host =
                    (Host)
                            startActivitySync(
                                    new Intent(getTargetContext(), Host.class)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            exercise();
            result.putString("attachments", "PASS");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable error) {
            result.putString("attachments", "FAILED " + stage + " " + error);
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private <T> T ui(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        runOnMainSync(task);
        return task.get();
    }

    private void await(String label, Callable<Boolean> ready) throws Exception {
        stage = label;
        Bundle progress = new Bundle();
        progress.putString("checking", stage);
        sendStatus(1, progress);
        long end = SystemClock.elapsedRealtime() + 30000;
        while (!ui(ready)) {
            if (SystemClock.elapsedRealtime() > end) throw new AssertionError("timeout");
            SystemClock.sleep(60);
        }
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private Design.Overlay review() throws Exception {
        Field active = MailLinks.class.getDeclaredField("active");
        active.setAccessible(true);
        return (Design.Overlay) active.get(host.links);
    }

    private static TextView text(View v, String start) {
        if (v instanceof TextView && ((TextView) v).getText().toString().startsWith(start))
            return (TextView) v;
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = text(group.getChildAt(i), start);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static ImageView picture(View v) {
        if (v instanceof ImageView
                && ((ImageView) v).getDrawable() != null
                && "map.png".equals(v.getContentDescription())) return (ImageView) v;
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) {
                ImageView image = picture(group.getChildAt(i));
                if (image != null) return image;
            }
        }
        return null;
    }

    private View root() {
        return host.dialog.getWindow().getDecorView();
    }

    private View details() throws Exception {
        return review().body;
    }

    private void open(String name, String type, byte[] data) throws Exception {
        ui(
                () -> {
                    host.preview.show(
                            new MailClient.Attachment(name, type, data, StandardCharsets.UTF_8));
                    return null;
                });
    }

    private void link(String prefix, String destination) throws Exception {
        await(
                "visible " + prefix,
                () ->
                        text(root(), prefix) != null
                                && text(root(), prefix).isAttachedToWindow()
                                && text(root(), prefix).getHeight() > 0
                                && text(root(), prefix).getLayout() != null);
        int before = ui(() -> root().getHeight());
        ui(
                () -> {
                    TextView content = text(root(), prefix);
                    Spanned body = (Spanned) content.getText();
                    ClickableSpan[] links = body.getSpans(0, body.length(), ClickableSpan.class);
                    check(
                            links.length == 1
                                    && !(links[0] instanceof URLSpan)
                                    && !content.isSaveEnabled());
                    check(body.getSpans(0, body.length(), ImageSpan.class).length == 0);
                    check(
                            !body.toString().contains("tracker")
                                    && !body.toString().contains("secret"));
                    // Drive a real tap on the text. Calling the span directly would also
                    // pass if selection or the movement method swallowed touch events.
                    Layout layout = content.getLayout();
                    int start = body.getSpanStart(links[0]);
                    int line = layout.getLineForOffset(start);
                    float x =
                            content.getTotalPaddingLeft() + layout.getPrimaryHorizontal(start) + 1;
                    float y =
                            content.getTotalPaddingTop()
                                    + (layout.getLineTop(line) + layout.getLineBottom(line)) / 2f;
                    long now = SystemClock.uptimeMillis();
                    for (int action : new int[] {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
                        MotionEvent tap = MotionEvent.obtain(now, now, action, x, y, 0);
                        try {
                            check(content.dispatchTouchEvent(tap));
                        } finally {
                            tap.recycle();
                        }
                    }
                    return null;
                });
        await(
                "inspect " + destination,
                () ->
                        review() != null
                                && review().isShowing()
                                && details().getHeight() > 0
                                && details().getWindowToken() == root().getWindowToken()
                                && text(details(), destination) != null);
        ui(
                () -> {
                    check(
                            host.external == null
                                    && host.recipient == null
                                    && host.dialog.isShowing()
                                    && root().getHeight() == before
                                    && details().getHeight() <= before);
                    check(
                            host.dialog.getWindow().getAttributes().height
                                    == WindowManager.LayoutParams.MATCH_PARENT);
                    check(
                            (host.dialog.getWindow().getAttributes().flags
                                            & WindowManager.LayoutParams.FLAG_SECURE)
                                    != 0);
                    return null;
                });
    }

    @SuppressWarnings("deprecation")
    private void exercise() throws Exception {
        String html =
                "<h2>Workshop</h2><a href='https://example.org/slides?room=2&amp;day=3'>Open"
                    + " slides</a><a href='javascript:alert(1)'>Invalid</a><p hidden>secret</p><img"
                    + " src='https://tracker.invalid/track'><script>secret</script>";
        open("notice.html", "application/octet-stream", html.getBytes(StandardCharsets.UTF_8));
        link("Workshop", "example.org");
        ui(() -> ((View) details().getParent()).performClick());
        await(
                "outside tap returns to attachment",
                () ->
                        review() == null
                                && host.dialog.isShowing()
                                && text(root(), "Workshop") != null);
        // These are separate taps on selectable text. Android treats a second tap
        // at the same point within its double-tap window as word selection.
        SystemClock.sleep(ViewConfiguration.getDoubleTapTimeout() + 1);
        link("Workshop", "example.org");
        ui(() -> text(details(), "Open link").performClick());
        await("explicit HTTPS chooser", () -> host.external != null && review() == null);
        ui(
                () -> {
                    check(Intent.ACTION_CHOOSER.equals(host.external.getAction()));
                    Intent action = host.external.getParcelableExtra(Intent.EXTRA_INTENT);
                    check(
                            action.getAction().equals(Intent.ACTION_VIEW)
                                    && action.hasCategory(Intent.CATEGORY_BROWSABLE)
                                    && "https://example.org/slides?room=2&day=3"
                                            .equals(action.getDataString()));
                    check(host.dialog.isShowing() && text(root(), "Save a copy") != null);
                    host.external = null;
                    return null;
                });
        open(
                "map.url",
                "application/octet-stream",
                ("[InternetShortcut]\r\nURL=http://maps.example.org/room\r\n" + "IconFile=evil.exe")
                        .getBytes(StandardCharsets.UTF_8));
        link("http://maps.", "maps.example.org");
        ui(
                () -> {
                    check(text(details(), "Open link") == null && text(details(), "Copy") != null);
                    host.preview.dismiss();
                    return null;
                });
        await("closing parent dismisses review", () -> review() == null);
        open(
                "Office.txt",
                "text/plain",
                "Email mailto:staff@example.org?bcc=someone@example.org"
                        .getBytes(StandardCharsets.UTF_8));
        link("Email ", "staff@example.org");
        ui(() -> text(details(), "Compose").performClick());
        await(
                "single recipient",
                () -> "staff@example.org".equals(host.recipient) && host.external == null);
        Bitmap map = Bitmap.createBitmap(200, 80, Bitmap.Config.ARGB_8888);
        map.eraseColor(Color.BLUE);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        map.compress(Bitmap.CompressFormat.PNG, 100, bytes);
        map.recycle();
        open("map.png", "text/plain", bytes.toByteArray());
        await("detected PNG", () -> picture(root()) != null && picture(root()).getWidth() > 1);
        int before = ui(() -> picture(root()).getWidth());
        ui(() -> text(root(), "Enlarge").performClick());
        await("image zoom", () -> picture(root()).getWidth() == 2 * before);
        open("unreadable.jpg", "image/jpeg", new byte[8]);
        await(
                "broken attachment fallback",
                () ->
                        text(root(), "Preview unavailable") != null
                                && text(root(), "Save a copy") != null);
        ui(
                () -> {
                    host.zh = true;
                    return null;
                });
        open("note.txt", "text/plain", "下週上課地點".getBytes(StandardCharsets.UTF_8));
        await(
                "Traditional Chinese",
                () -> text(root(), "下週上課地點") != null && text(root(), "儲存副本") != null);
        ui(
                () -> {
                    host.preview.reset();
                    check(host.dialog == null);
                    return null;
                });
    }
}
