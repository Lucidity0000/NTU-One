package app.ntucool.companion;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.pdf.PdfDocument;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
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
            search();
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
            pageLinks();
            report.putString("pdf", "PASS");
            finish(Activity.RESULT_OK, report);
        } catch (Throwable failure) {
            report.putString("pdf", "FAILED " + stage + " " + failure);
            finish(Activity.RESULT_CANCELED, report);
        }
    }

    // PdfDocument does not generate annotations. Build a small, ordinary PDF with
    // separate printed and embedded addresses and an unsupported URI action.
    private static byte[] linked() {
        String text =
                "BT /F1 14 Tf 20 250 Td (Workshop slides) Tj 0 -50 Td"
                        + " (https://notes.example.org/agenda) Tj ET\n";
        String[] objects = {
            "<< /Type /Catalog /Pages 2 0 R >>",
            "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 360 360] /Resources << /Font << /F1 4 0 R"
                    + " >> >> /Contents 5 0 R /Annots [6 0 R 7 0 R] >>",
            "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
            "<< /Length " + text.length() + " >>\nstream\n" + text + "endstream",
            "<< /Type /Annot /Subtype /Link /Rect [20 248 130 266] /A << /S /URI /URI"
                    + " (https://slides.example.org/room) >> >>",
            "<< /Type /Annot /Subtype /Link /Rect [20 80 200 95] /A << /S /URI /URI"
                    + " (file:///not-a-link) >> >>"
        };
        StringBuilder pdf = new StringBuilder("%PDF-1.4\n");
        StringBuilder xref = new StringBuilder("xref\n0 8\n0000000000 65535 f \n");
        for (int i = 0; i < objects.length; i++) {
            xref.append(String.format(Locale.ROOT, "%010d 00000 n \n", pdf.length()));
            pdf.append(i + 1).append(" 0 obj\n").append(objects[i]).append("\nendobj\n");
        }
        int start = pdf.length();
        pdf.append(xref)
                .append("trailer\n<< /Size 8 /Root 1 0 R >>\nstartxref\n")
                .append(start)
                .append("\n%%EOF\n");
        return pdf.toString().getBytes(StandardCharsets.US_ASCII);
    }

    private void pageLinks() throws Exception {
        byte[] file = linked();
        ui(
                () -> {
                    host.open(file);
                    return null;
                });
        await("linked PDF", () -> text(root(), "1 / 1") != null);
        Design.Overlay links =
                ui(
                        () -> {
                            control(root(), "Links on this page").performClick();
                            Field dialog = PdfPreview.class.getDeclaredField("linkDialog");
                            dialog.setAccessible(true);
                            return (Design.Overlay) dialog.get(find(root(), PdfPreview.class));
                        });
        await(
                "embedded and printed addresses",
                () -> {
                    View content = links.body;
                    return links.isShowing()
                            && links.body.getHeight() > 0
                            && links.body.getWindowToken() == root().getWindowToken()
                            && text(content, "slides.example.org") != null
                            && text(content, "notes.example.org") != null
                            && text(content, "file:") == null;
                });
        ui(
                () -> {
                    View row = text(links.body, "slides.example.org");
                    while (!row.isClickable()) row = (View) row.getParent();
                    return row.performClick();
                });
        await(
                "PDF destination review",
                () ->
                        text(root(), "Open link") != null
                                && text(root(), "Open link").getHeight() > 0);
        ui(
                () -> {
                    host.dialog.cancel();
                    return null;
                });
        await(
                "back to links",
                () ->
                        links.isShowing()
                                && text(root(), "Open link") == null
                                && text(root(), "Links on page 1") != null
                                && text(root(), "Save a copy") != null);
        ui(
                () -> {
                    host.attachments.dismiss();
                    return null;
                });
        await("dismiss PDF link list", () -> !links.isShowing());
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
                if (i == 5 || i == 20 || i == 35) {
                    Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
                    ink.setTextSize(16);
                    ink.setColor(Color.WHITE);
                    page.getCanvas().drawText("Graph [2] workshop", 180, 395, ink);
                    if (i == 20) page.getCanvas().drawText("臺大課程", 50, 115, ink);
                }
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
        Bundle progress = new Bundle();
        progress.putString("checking", stage);
        sendStatus(1, progress);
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

    private static View control(View view, String label) {
        if (label.equals(view.getContentDescription())) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View match = control(group.getChildAt(i), label);
                if (match != null) return match;
            }
        }
        return null;
    }

    private void search() throws Exception {
        stage = "open search";
        EditText entry =
                ui(
                        () -> {
                            control(root(), "Find in PDF").performClick();
                            EditText input = find(root(), EditText.class);
                            if (input.isSaveEnabled()) throw new AssertionError("private query");
                            input.setText("replace this search");
                            input.setText("gRAPh [2]");
                            return input;
                        });
        await("first search result", () -> text(root(), "1/3") != null && rendered(5));
        await("visible highlight", () -> highlighted(5, 180, 395));
        ui(() -> control(root(), "Next match").performClick());
        await("second search result", () -> text(root(), "2/3") != null && rendered(20));
        ui(() -> control(root(), "Previous match").performClick());
        await("previous match", () -> text(root(), "1/3") != null && rendered(5));
        ui(() -> control(root(), "Previous match").performClick());
        await("wrap around", () -> text(root(), "3/3") != null && rendered(35));
        ui(
                () -> {
                    entry.setText("課程");
                    return null;
                });
        await("Traditional Chinese search", () -> text(root(), "1/1") != null && rendered(20));
        await("Chinese highlight", () -> highlighted(20, 82, 115));
        ui(
                () -> {
                    entry.setText("no such text");
                    return null;
                });
        await("no search results", () -> text(root(), "No matches") != null);
        ui(
                () -> {
                    entry.setText("workshop");
                    control(root(), "Close search").performClick();
                    return null;
                });
        await("clear search", () -> !entry.isShown() && entry.length() == 0 && rendered(20));
        if (ui(() -> highlighted(20, 82, 115))) throw new AssertionError("stale highlight");
    }

    // The fixture has a blue background and white text. Only the selected highlight has
    // more red than blue. Verify the overlay over the actual match, including a recycled row.
    private boolean highlighted(int index, int x, int y) {
        ListView list = find(root(), ListView.class);
        View page = list.getChildAt(index - list.getFirstVisiblePosition());
        if (page == null || page.getWidth() < 1 || page.getHeight() < 1) return false;
        Bitmap sample = Bitmap.createBitmap(30, 24, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(sample);
            canvas.translate(-x, 18 - y);
            canvas.scale(360f / page.getWidth(), 540f / page.getHeight());
            page.draw(canvas);
            int warm = 0;
            for (int i = 0; i < sample.getWidth(); i++)
                for (int j = 0; j < sample.getHeight(); j++) {
                    int c = sample.getPixel(i, j);
                    if (Color.red(c) > Color.blue(c) + 35) warm++;
                }
            return warm > 80;
        } finally {
            sample.recycle();
        }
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
        // Bitmap assignment can precede the first layout traversal. Only attempt the
        // scroll once the visible rows use the actual viewport and divider dimensions.
        waitForIdleSync();
        await(
                "first layout",
                () ->
                        list.hasWindowFocus()
                                && list.getWidth() == pan.getWidth()
                                && list.getChildCount() >= 2
                                && list.getChildAt(0).getHeight() > 1
                                && !list.isLayoutRequested());
        int[] gesture =
                ui(
                        () -> {
                            int flags = host.dialog.getWindow().getAttributes().flags;
                            if ((flags & WindowManager.LayoutParams.FLAG_SECURE) == 0
                                    || list.getWidth() != pan.getWidth()
                                    || text(root(), "Save a copy") == null
                                    || find(root(), SeekBar.class).getMax() != COUNT - 1)
                                throw new AssertionError("privacy or fit");
                            int[] at = new int[2];
                            list.getLocationOnScreen(at);
                            int distance =
                                    list.getChildAt(0).getHeight()
                                            + list.getDividerHeight()
                                            + 3 * ViewConfiguration.get(host).getScaledTouchSlop();
                            return new int[] {
                                at[0] + list.getWidth() / 2,
                                at[1] + list.getHeight() - 40,
                                Math.min(distance, list.getHeight() - 80)
                            };
                        });
        // A programmatic scroll in keyboard mode can leave ListView anchored to its selected
        // row. Send the same vertical gesture a reader makes, stopping without a fling.
        long start = SystemClock.uptimeMillis();
        for (int i = 0; i <= 6; i++) {
            int action =
                    i == 0
                            ? MotionEvent.ACTION_DOWN
                            : i == 6 ? MotionEvent.ACTION_CANCEL : MotionEvent.ACTION_MOVE;
            MotionEvent e =
                    MotionEvent.obtain(
                            start,
                            SystemClock.uptimeMillis(),
                            action,
                            gesture[0],
                            gesture[1] - Math.min(i, 5) * gesture[2] / 5f,
                            0);
            try {
                sendPointerSync(e);
            } finally {
                e.recycle();
            }
        }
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
