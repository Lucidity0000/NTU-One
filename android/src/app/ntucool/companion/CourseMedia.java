package app.ntucool.companion;

import static app.ntucool.companion.Design.*;

import android.graphics.Color;
import android.media.MediaPlayer;
import android.os.ParcelFileDescriptor;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.webkit.CookieManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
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
    private boolean video;
    private String name, type;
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
        panel.setBackgroundColor(a.bg(WHITE));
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
        viewport.setBackgroundColor(a.bg(FAINT));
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
                        try {
                            open();
                        } catch (Exception failure) {
                            CourseCache.Saved copy =
                                    stopped || a.cache == null
                                            ? null
                                            : a.cache.fallback(item, failure);
                            if (copy == null
                                    || !CourseTransfer.pdf(copy.name, copy.mime)
                                            && !CourseTransfer.video(copy.name, copy.mime))
                                throw failure;
                            if (descriptor != null) descriptor.close();
                            descriptor =
                                    ParcelFileDescriptor.open(
                                            copy.file, ParcelFileDescriptor.MODE_READ_ONLY);
                            name = copy.name;
                            type = copy.mime;
                            video = CourseTransfer.video(name, type);
                            post(() -> a.toast(a.t("Opened saved copy", "已開啟儲存的副本")));
                        }
                        if (stopped) return;
                        post(this::downloadButton);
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
                            post(this::showPdf);
                        }
                    } catch (Exception | LinkageError | OutOfMemoryError failure) {
                        post(() -> problem(failure));
                    }
                });
    }

    private void downloadButton() {
        a.add(
                header,
                a.tool(
                        "Download",
                        a.t("Download", "下載"),
                        BLUE,
                        20,
                        46,
                        () -> a.savePreview(descriptor, name, type)),
                46,
                46);
    }

    private void open() throws Exception {
        CourseTransfer request = null;
        if (demo == null) {
            request = new CourseTransfer(CookieManager.getInstance()::getCookie);
            transfer = request;
            if (stopped) return;
        }
        JSONObject info =
                demo == null
                        ? CourseApi.resolve(course, owner, a.zh, request, item)
                        : demo.file(course, owner, item);
        name = Board.str(info, "display_name");
        if (name.isEmpty()) name = Board.str(info, "filename");
        if (name.isEmpty()) name = item.name;
        type = Board.str(info, "content-type");
        if (stopped) return;
        long expected = info.optLong("size", -1);
        File cached = a.cache == null ? null : a.cache.temporary(item, expected);
        File cache =
                cached != null ? cached : File.createTempFile("course-", ".tmp", a.getCacheDir());
        try (FileOutputStream out = new FileOutputStream(cache)) {
            descriptor = ParcelFileDescriptor.open(cache, ParcelFileDescriptor.MODE_READ_ONLY);
            if (cached == null && !cache.delete()) throw new IOException();
            if (demo != null) {
                demo.write(a, item.id, out);
                video = "52".equals(item.id);
            } else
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
            if (cached != null && !stopped) {
                out.flush();
                a.cache.store(item, cached, name, type, expected);
            }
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
        viewport.setBackgroundColor(a.bg(FAINT));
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
        if (!changed
                && !(failure instanceof CoolApi.Denied)
                && !(failure instanceof CoolApi.SignIn)) {
            a.add(card, a.button(a.t("Download file", "下載檔案"), true, () -> a.download(item)));
            a.space(card, 8);
        }
        if (visit != null && !changed)
            a.add(card, a.button(a.t("Open in COOL", "在 COOL 開啟"), false, () -> a.official(item)));
        a.add(
                card,
                a.linkButton(
                        item.web.isEmpty()
                                ? a.t("Back to COOL", "回到 COOL")
                                : a.t("Back to course", "回到課程"),
                        a::closeMedia));
    }

    private void showPdf() {
        viewport.removeAllViews();
        // Keep ownership until close(), even if the viewer never reaches the window.
        // PdfRenderer takes ownership of its own seekable descriptor on attachment.
        viewport.addView(
                new PdfPreview(
                        a,
                        item.name,
                        4000,
                        descriptor::dup,
                        () -> problem(new CourseTransfer.Unsupported())));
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
