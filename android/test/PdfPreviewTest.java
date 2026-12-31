package app.ntucool.companion;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.pdf.PdfDocument;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

/**
 * Offline test of the real attachment dialog and shared renderer. No files or accounts required.
 */
public final class PdfPreviewTest extends Instrumentation {
    private static final int COUNT = 40;
    private Host host;
    private String stage;

    public static final class Host extends Design {
        private MailAttachments attachments;

        @Override
        public void onCreate(Bundle state) {
            super.onCreate(state);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            setupWindow();
            attachments = new MailAttachments(this);
        }

        void open(byte[] data) {
            LinearLayout entries = column();
            MailClient.Attachment attachment =
                    new MailClient.Attachment(
                            "Test.pdf", "application/pdf", data, StandardCharsets.UTF_8);
            attachments.add(
                    entries,
                    attachment,
                    () -> {
                        throw new AssertionError();
                    });
            entries.getChildAt(0).performClick();
        }

        @Override
        protected void onDestroy() {
            attachments.close();
            super.onDestroy();
        }
    }

    @Override
    public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    @Override
    public void onStart() {
        Bundle report = new Bundle();
        try {
            stage = "start";
            host =
                    (Host)
                            startActivitySync(
                                    new Intent(getTargetContext(), Host.class)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            byte[] pdf = sample(COUNT);
            ui(
                    () -> {
                        host.open(pdf);
                        return null;
                    });
            exercise();
            ui(
                    () -> {
                        host.attachments.reset();
                        host.open(pdf);
                        host.attachments.dismiss(); // Close before the background render returns.
                        host.open("%PDF-invalid".getBytes(StandardCharsets.US_ASCII));
                        return null;
                    });
            await(
                    "bad file with Save still available",
                    () ->
                            text(root(), "Preview unavailable") != null
                                    && text(root(), "Save a copy") != null);
            byte[] single = sample(1);
            ui(
                    () -> {
                        host.open(single);
                        return null;
                    });
            await(
                    "single page",
                    () ->
                            text(root(), "1 / 1") != null
                                    && !find(root(), SeekBar.class).isShown()
                                    && rendered(0));
            report.putString("pdf", "PASS");
            finish(Activity.RESULT_OK, report);
        } catch (Throwable failure) {
            report.putString("pdf", "FAILED " + stage + " " + failure);
            finish(Activity.RESULT_CANCELED, report);
        }
    }

    private static byte[] sample(int count) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        PdfDocument doc = new PdfDocument();
        try {
            for (int i = 0; i < count; i++) {
                int height = i % 3 == 2 ? 540 : 180;
                PdfDocument.Page page =
                        doc.startPage(
                                new PdfDocument.PageInfo.Builder(360, height, i + 1).create());
                page.getCanvas().drawColor(Color.rgb(30 + 5 * i, 100, 210));
                doc.finishPage(page);
            }
            doc.writeTo(bytes);
        } finally {
            doc.close();
        }
        return bytes.toByteArray();
    }

    private <T> T ui(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        runOnMainSync(task);
        return task.get();
    }

    private void await(String label, Callable<Boolean> check) throws Exception {
        stage = label;
        long deadline = SystemClock.elapsedRealtime() + 30000;
        while (!ui(check)) {
            if (SystemClock.elapsedRealtime() > deadline)
                throw new AssertionError(
                        ui(
                                () -> {
                                    ListView list = find(root(), ListView.class);
                                    if (list == null) return "no page list";
                                    return "visible pages "
                                            + (list.getFirstVisiblePosition() + 1)
                                            + "–"
                                            + (list.getLastVisiblePosition() + 1);
                                }));
            SystemClock.sleep(50);
        }
    }

    private View root() {
        return host.dialog.getWindow().getDecorView();
    }

    private static <T extends View> T find(View view, Class<T> type) {
        if (type.isInstance(view)) return type.cast(view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                T match = find(group.getChildAt(i), type);
                if (match != null) return match;
            }
        }
        return null;
    }

    private static TextView text(View view, String prefix) {
        if (view instanceof TextView && ((TextView) view).getText().toString().startsWith(prefix))
            return (TextView) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView match = text(group.getChildAt(i), prefix);
                if (match != null) return match;
            }
        }
        return null;
    }

    // A non-null drawable alone doesn't prove the page rendered. Verify the page-specific ink.
    private boolean rendered(int index) {
        ListView list = find(root(), ListView.class);
        if (list == null) return false;
        ImageView image =
                find(list.getChildAt(index - list.getFirstVisiblePosition()), ImageView.class);
        if (image == null || !(image.getDrawable() instanceof BitmapDrawable)) return false;
        Bitmap bitmap = ((BitmapDrawable) image.getDrawable()).getBitmap();
        return bitmap != null
                && Math.abs(Color.red(bitmap.getPixel(10, 10)) - (30 + 5 * index)) < 3;
    }

    private void seek(int index) {
        SeekBar bar = find(root(), SeekBar.class);
        int track = bar.getWidth() - bar.getPaddingLeft() - bar.getPaddingRight();
        float x = bar.getPaddingLeft() + (float) index * track / bar.getMax();
        long now = SystemClock.uptimeMillis();
        for (int action : new int[] {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent touch = MotionEvent.obtain(now, now, action, x, bar.getHeight() / 2f, 0);
            try {
                if (!bar.dispatchTouchEvent(touch)) throw new AssertionError("page slider");
            } finally {
                touch.recycle();
            }
        }
    }

    private float position(ListView list, int index) {
        View page = list.getChildAt(index - list.getFirstVisiblePosition());
        if (page == null) return Float.NaN;
        return (list.getHeight() / 2f - page.getTop()) / page.getHeight();
    }

    private void resize(ListView list, int index) throws Exception {
        waitForIdleSync();
        PdfPreview viewer = ui(() -> find(root(), PdfPreview.class));
        int width = ui(viewer::getWidth);
        int height = ui(viewer::getHeight);
        float center = ui(() -> position(list, index));
        for (boolean shrink : new boolean[] {true, false}) {
            int newWidth = shrink ? width * 3 / 4 : width;
            int newHeight = shrink ? height * 2 / 3 : height;
            ui(
                    () -> {
                        viewer.setLayoutParams(new LinearLayout.LayoutParams(newWidth, newHeight));
                        return null;
                    });
            await(
                    "reading position after resize",
                    () ->
                            list.getWidth() == newWidth
                                    && rendered(index)
                                    && Math.abs(position(list, index) - center) < .01f);
        }
    }

    private void exercise() throws Exception {
        await("first two pages", () -> rendered(0) && rendered(1));
        ListView list = ui(() -> find(root(), ListView.class));
        HorizontalScrollView pan = ui(() -> find(root(), HorizontalScrollView.class));
        ui(
                () -> {
                    int flags = host.dialog.getWindow().getAttributes().flags;
                    if ((flags & WindowManager.LayoutParams.FLAG_SECURE) == 0
                            || list.getWidth() != pan.getWidth()
                            || text(root(), "Save a copy") == null
                            || find(root(), SeekBar.class).getMax() != COUNT - 1)
                        throw new AssertionError("privacy or fit");
                    list.scrollListBy(list.getChildAt(0).getHeight() + 30);
                    return null;
                });
        await("continuous scroll", () -> list.getFirstVisiblePosition() == 1 && rendered(2));
        ui(
                () -> {
                    seek(20);
                    return null;
                });
        await("jump and recycle", () -> rendered(20) && text(root(), "21 / 40") != null);
        ui(() -> text(root(), "Enlarge").performClick());
        await(
                "zoom anchor",
                () ->
                        list.getWidth() == 2 * pan.getWidth()
                                && rendered(20)
                                && text(root(), "21 / 40") != null);
        ui(
                () -> {
                    pan.scrollTo(100, 0);
                    return text(root(), "Fit to width").performClick();
                });
        await(
                "fit and reset pan",
                () -> list.getWidth() == pan.getWidth() && pan.getScrollX() == 0 && rendered(20));
        resize(list, 20);
        // Visit enough tall pages to force bitmap eviction before returning to page one.
        for (int index : new int[] {5, 11, 17, 23, 29, 35, COUNT - 1}) {
            ui(
                    () -> {
                        seek(index);
                        return null;
                    });
            await("scroll to page " + (index + 1), () -> rendered(index));
        }
        ui(
                () -> {
                    seek(0);
                    return null;
                });
        await("return to start", () -> rendered(0) && rendered(1));
    }
}
