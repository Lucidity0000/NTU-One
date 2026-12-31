package app.ntucool.companion;

import static app.ntucool.companion.Design.*;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.media.MediaPlayer;
import android.os.ParcelFileDescriptor;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.webkit.CookieManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A temporary authenticated course preview. Only an unlinked descriptor reaches Android's local
 * decoders. Neither the platform player nor a third-party service gets a session cookie.
 */
final class CourseMedia {
    private final CourseActivity a;
    private final String course, owner;
    private final CourseDemo demo;
    private final CourseApi.Entry item;
    private final LinearLayout panel;
    private final LinearLayout header;
    private final FrameLayout viewport;
    private View visit;
    private View exit, expand;
    private TextView loaded;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private volatile boolean stopped;
    private volatile CourseTransfer transfer;
    private ParcelFileDescriptor descriptor;
    private PdfRenderer document;
    private boolean video;
    private Player player;

    CourseMedia(
            CourseActivity activity,
            String course,
            String owner,
            CourseDemo demo,
            CourseApi.Entry item) {
        a = activity;
        this.course = course;
        this.owner = owner;
        this.item = item;
        this.demo = demo;
        panel = a.place(a.shell, a.column(), MATCH, MATCH, Gravity.CENTER, 0, 0);
        panel.setBackgroundColor(WHITE);
        header = a.add(panel, a.pad(a.row(), 5, 4));
        a.add(header, a.tool("ArrowLeft", a.t("Back", "返回"), INK, 21, 46, a::closeMedia), 46, 46);
        a.fill(header, a.truncate(a.title(item.name, 16), 2));
        if (demo != null) a.fit(header, a.pill(a.t("DEMO", "範例"), BLUE, LIGHT));
        else if (!item.web.isEmpty())
            visit =
                    a.add(
                            header,
                            a.tool(
                                    "ArrowUpRight",
                                    a.t("Open in COOL", "在 COOL 開啟"),
                                    BLUE,
                                    20,
                                    46,
                                    () -> a.official(item)),
                            46,
                            46);
        a.rule(panel);
        viewport = a.add(panel, new FrameLayout(a), MATCH, 0, 1);
        viewport.setBackgroundColor(FAINT);
    }

    private void post(Runnable r) {
        a.runOnUiThread(
                () -> {
                    if (!stopped && !a.isFinishing() && !a.isDestroyed()) r.run();
                });
    }

    private void pending(String text) {
        viewport.removeAllViews();
        LinearLayout center =
                a.place(viewport, a.pad(a.column(), 22, 20), MATCH, WRAP, Gravity.CENTER, 0, 0);
        center.setGravity(Gravity.CENTER);
        a.add(center, new ProgressBar(a), 30, 30);
        a.space(center, 12);
        a.fit(center, a.note(text));
        loaded = a.fit(center, a.note(""));
        if (visit != null) {
            a.space(center, 10);
            a.fit(center, a.linkButton(a.t("Open in COOL", "在 COOL 開啟"), () -> a.official(item)));
        }
    }

    void start() {
        pending(a.t("Preparing preview…", "正在準備預覽…"));
        io.execute(
                () -> {
                    try {
                        if (stopped) return;
                        open();
                        if (stopped) return;
                        if (video) {
                            post(
                                    () -> {
                                        try {
                                            player = new Player();
                                            player.prepare();
                                        } catch (RuntimeException | IOException fail) {
                                            problem(fail);
                                        }
                                    });
                        } else {
                            document = new PdfRenderer(descriptor);
                            descriptor = null; // PdfRenderer now owns this descriptor.
                            int pages = document.getPageCount();
                            if (pages < 1 || pages > 4000) throw new CourseTransfer.Unsupported();
                            draw(0);
                        }
                    } catch (Exception | LinkageError | OutOfMemoryError failure) {
                        post(() -> problem(failure));
                    }
                });
    }

    private void open() throws Exception {
        CourseTransfer request = null;
        JSONObject info = null;
        if (demo == null) {
            request = new CourseTransfer(CookieManager.getInstance()::getCookie);
            transfer = request;
            if (stopped) return;
            info = new CourseApi(course, owner, a.zh, request).metadata(item.id);
        }
        if (stopped) return;
        File cache = File.createTempFile("course-", ".tmp", a.getCacheDir());
        try (FileOutputStream out = new FileOutputStream(cache)) {
            descriptor = ParcelFileDescriptor.open(cache, ParcelFileDescriptor.MODE_READ_ONLY);
            if (!cache.delete()) throw new IOException();
            if (demo != null && "52".equals(item.id)) {
                video = true;
                try (InputStream clip = a.getAssets().open("grade-example.mp4")) {
                    byte[] buffer = new byte[16384];
                    int read;
                    while (!stopped && (read = clip.read(buffer)) != -1) out.write(buffer, 0, read);
                }
            } else if (demo != null) demo.pdf(out);
            else
                video =
                        request.copy(
                                course,
                                item.id,
                                info,
                                out,
                                (bytes, total) ->
                                        post(
                                                () -> {
                                                    loaded.setText(
                                                            CourseApi.bytes(bytes)
                                                                    + (total > 0
                                                                            ? " / "
                                                                                    + CourseApi
                                                                                            .bytes(
                                                                                                    total)
                                                                            : ""));
                                                }));
        } finally {
            transfer = null;
            if (cache.exists()) cache.delete();
        }
    }

    private void problem(Throwable failure) {
        if (stopped) return;
        exitFullscreen();
        if (expand != null) expand.setVisibility(View.GONE);
        if (failure instanceof CoolApi.SignIn && a.expired()) return;
        if (player != null) {
            player.release();
            player = null;
        }
        viewport.removeAllViews();
        viewport.setBackgroundColor(FAINT);
        LinearLayout host =
                a.place(viewport, a.pad(a.column(), 20, 15), MATCH, WRAP, Gravity.CENTER, 0, 0);
        LinearLayout card = a.add(host, a.pad(a.card(), 17, 16));
        a.add(card, a.title(a.t("Preview unavailable", "暫時無法預覽"), 18));
        a.space(card, 9);
        boolean changed = failure instanceof CoolApi.AccountChanged;
        if (changed && visit != null) visit.setVisibility(View.GONE);
        String text =
                changed
                        ? a.t("Sign back into your original COOL account.", "請重新登入原本的 COOL 帳號。")
                        : failure instanceof CoolApi.SignIn
                                ? a.t(
                                        "Your COOL session expired. Sign in again to open this"
                                                + " file.",
                                        "COOL 登入已過期，請重新登入後開啟檔案。")
                                : failure instanceof CoolApi.TooLarge
                                        ? a.t(
                                                "Larger files are available in the COOL viewer.",
                                                "請在 COOL 檢視較大的檔案。")
                                        : failure instanceof CoolApi.Denied
                                                ? a.t(
                                                        "Access may be restricted by the"
                                                                + " instructor.",
                                                        "教師可能已限制檔案權限。")
                                                : failure instanceof CourseTransfer.Unsupported
                                                        ? a.t(
                                                                "This file’s format or storage"
                                                                    + " location requires the COOL"
                                                                    + " viewer.",
                                                                "此檔案的格式或儲存位置需要使用 COOL 檢視器。")
                                                        : a.t(
                                                                "Check your connection or use the"
                                                                        + " course’s own viewer.",
                                                                "請確認網路連線，或使用課程原有的檢視器。");
        a.add(card, a.note(text));
        a.space(card, 12);
        if (visit != null && !changed)
            a.add(card, a.button(a.t("Open in COOL", "在 COOL 開啟"), true, () -> a.official(item)));
        a.add(
                card,
                a.linkButton(
                        item.web.isEmpty()
                                ? a.t("Back to COOL", "回到 COOL")
                                : a.t("Back to course", "回到課程"),
                        a::closeMedia));
    }

    // All PdfRenderer operations, including disposal, run serially.
    private void draw(int index) {
        if (stopped) return;
        try (PdfRenderer.Page page = document.openPage(index)) {
            int w = page.getWidth(), h = page.getHeight(), pages = document.getPageCount();
            if (w < 1 || h < 1 || w > 20000 || h > 20000) throw new CourseTransfer.Unsupported();
            float scale = Math.min(3f, 1920f / Math.max(w, h));
            Bitmap image =
                    Bitmap.createBitmap(
                            Math.max(1, Math.round(w * scale)),
                            Math.max(1, Math.round(h * scale)),
                            Bitmap.Config.ARGB_8888);
            image.eraseColor(WHITE);
            page.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            if (!stopped) post(() -> display(image, index, pages));
        } catch (Exception | LinkageError | OutOfMemoryError failure) {
            post(() -> problem(failure));
        }
    }

    private void show(int page) {
        if (stopped) return;
        pending(a.t("Opening page…", "正在開啟頁面…"));
        io.execute(() -> draw(page));
    }

    private void display(Bitmap image, int index, int pages) {
        viewport.removeAllViews();
        LinearLayout layout = a.place(viewport, a.column(), MATCH, MATCH, Gravity.CENTER, 0, 0);
        LinearLayout controls = a.add(layout, a.pad(a.row(), 5, 2));
        controls.setBackgroundColor(WHITE);
        View previous =
                a.add(
                        controls,
                        a.tool(
                                "ArrowLeft",
                                a.t("Previous page", "上一頁"),
                                BLUE,
                                20,
                                46,
                                () -> show(index - 1)),
                        46,
                        46);
        previous.setEnabled(index > 0);
        if (!previous.isEnabled()) previous.setAlpha(.32f);
        a.fit(controls, a.text((index + 1) + " / " + pages, 14, 670, INK));
        View next =
                a.add(
                        controls,
                        a.tool(
                                "ArrowRight",
                                a.t("Next page", "下一頁"),
                                BLUE,
                                20,
                                46,
                                () -> show(index + 1)),
                        46,
                        46);
        next.setEnabled(index + 1 < pages);
        if (!next.isEnabled()) next.setAlpha(.32f);
        TextView zoom = a.fill(controls, a.linkButton(a.t("Enlarge", "放大"), () -> {}));
        zoom.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        a.rule(layout);
        ScrollView vertical = a.add(layout, new ScrollView(a), MATCH, 0, 1);
        HorizontalScrollView horizontal = new HorizontalScrollView(a);
        vertical.addView(horizontal, new FrameLayout.LayoutParams(MATCH, WRAP));
        FrameLayout page = new FrameLayout(a);
        horizontal.addView(page, new FrameLayout.LayoutParams(WRAP, WRAP));
        ImageView picture =
                a.place(page, new ImageView(a), 1, 1, Gravity.TOP | Gravity.START, 0, 0);
        picture.setImageBitmap(image);
        picture.setContentDescription(item.name + " · " + (index + 1));
        Runnable size =
                () -> {
                    int base = horizontal.getWidth();
                    if (base <= 0) return;
                    int width = base * (zoom.isSelected() ? 2 : 1);
                    int height =
                            (int)
                                    Math.max(
                                            1L,
                                            Math.min(
                                                    8L * base,
                                                    (long) image.getHeight()
                                                            * width
                                                            / image.getWidth()));
                    picture.setLayoutParams(new FrameLayout.LayoutParams(width, height));
                    if (!zoom.isSelected()) horizontal.scrollTo(0, 0);
                };
        horizontal.addOnLayoutChangeListener(
                (v, l, t, r, b, ol, ot, or, ob) -> {
                    if (r - l != or - ol) size.run();
                });
        zoom.setOnClickListener(
                v -> {
                    zoom.setSelected(!zoom.isSelected());
                    zoom.setText(
                            zoom.isSelected() ? a.t("Fit to width", "符合寬度") : a.t("Enlarge", "放大"));
                    zoom.setContentDescription(zoom.getText());
                    size.run();
                });
    }

    void close() {
        if (stopped) return;
        stopped = true;
        CourseTransfer active = transfer;
        if (active != null) active.cancel();
        if (player != null) player.release();
        a.shell.removeView(panel);
        io.execute(
                () -> {
                    if (document != null) document.close();
                    if (descriptor != null)
                        try {
                            descriptor.close();
                        } catch (IOException ignored) {
                        }
                });
        io.shutdown();
    }

    void pause() {
        if (player != null) player.pause();
    }

    boolean exitFullscreen() {
        if (exit == null) return false;
        viewport.removeView(exit);
        exit = null;
        header.setVisibility(View.VISIBLE);
        return true;
    }

    /** Built-in Android controls for a course video stored in the unlinked file. */
    private final class Player
            implements SurfaceHolder.Callback, MediaController.MediaPlayerControl {
        final MediaPlayer mp = new MediaPlayer();
        final SurfaceView image = new SurfaceView(a);
        final MediaController controls = new MediaController(a);
        boolean ready, released;

        void prepare() throws IOException {
            viewport.removeAllViews();
            viewport.setBackgroundColor(Color.BLACK);
            a.place(viewport, image, MATCH, MATCH, Gravity.CENTER, 0, 0);
            image.getHolder().addCallback(this);
            a.place(viewport, new ProgressBar(a), 32, 32, Gravity.CENTER, 0, 0);
            controls.setAnchorView(viewport);
            controls.setMediaPlayer(this);
            controls.setEnabled(false);
            viewport.setOnClickListener(
                    v -> {
                        if (!ready) return;
                        if (controls.isShowing()) controls.hide();
                        else controls.show();
                    });
            viewport.setContentDescription(a.t("Video controls", "影片控制"));
            viewport.addOnLayoutChangeListener(
                    (v, l, t, r, b, ol, ot, or, ob) -> {
                        if ((r - l != or - ol || b - t != ob - ot) && ready) fit();
                    });
            mp.setOnErrorListener(
                    (v, what, extra) -> {
                        if (!released) problem(new IOException());
                        return true;
                    });
            mp.setOnCompletionListener(
                    v -> {
                        if (ready) controls.show(0);
                    });
            mp.setOnPreparedListener(
                    v -> {
                        if (released) return;
                        ready = true;
                        viewport.removeViewAt(1);
                        fit();
                        controls.setEnabled(true);
                        expand =
                                a.fit(
                                        header,
                                        a.linkButton(
                                                a.t("Fullscreen", "全螢幕"),
                                                () -> {
                                                    header.setVisibility(View.GONE);
                                                    exit =
                                                            a.place(
                                                                    viewport,
                                                                    a.tool(
                                                                            "X",
                                                                            a.t(
                                                                                    "Exit fullscreen",
                                                                                    "離開全螢幕"),
                                                                            WHITE,
                                                                            21,
                                                                            44,
                                                                            CourseMedia.this
                                                                                    ::exitFullscreen),
                                                                    44,
                                                                    44,
                                                                    Gravity.TOP | Gravity.START,
                                                                    6,
                                                                    6);
                                                    exit.setBackgroundColor(0x88000000);
                                                }));
                        if (a.hasWindowFocus()) controls.show(0);
                    });
            mp.setDataSource(descriptor.getFileDescriptor());
            mp.prepareAsync();
        }

        private void fit() {
            int w = mp.getVideoWidth(), h = mp.getVideoHeight();
            if (w < 1 || h < 1 || viewport.getWidth() <= 0 || viewport.getHeight() <= 0) return;
            float fit = Math.min((float) viewport.getWidth() / w, (float) viewport.getHeight() / h);
            image.setLayoutParams(
                    new FrameLayout.LayoutParams(
                            Math.max(1, Math.round(w * fit)),
                            Math.max(1, Math.round(h * fit)),
                            Gravity.CENTER));
        }

        public void surfaceCreated(SurfaceHolder holder) {
            if (!released) mp.setDisplay(holder);
        }

        public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) {}

        public void surfaceDestroyed(SurfaceHolder holder) {
            if (!released) {
                pause();
                mp.setDisplay(null);
            }
        }

        public void start() {
            if (ready) {
                mp.setScreenOnWhilePlaying(true);
                mp.start();
            }
        }

        public void pause() {
            if (isPlaying()) mp.pause();
        }

        public boolean isPlaying() {
            return ready && mp.isPlaying();
        }

        public int getDuration() {
            return ready ? mp.getDuration() : 0;
        }

        public int getCurrentPosition() {
            return ready ? mp.getCurrentPosition() : 0;
        }

        public void seekTo(int pos) {
            if (ready) mp.seekTo(pos);
        }

        public int getBufferPercentage() {
            return 100;
        }

        public int getAudioSessionId() {
            return ready ? mp.getAudioSessionId() : 0;
        }

        public boolean canPause() {
            return true;
        }

        public boolean canSeekBackward() {
            return true;
        }

        public boolean canSeekForward() {
            return true;
        }

        void release() {
            if (released) return;
            released = true;
            ready = false;
            controls.hide();
            image.getHolder().removeCallback(this);
            mp.release();
        }
    }
}
