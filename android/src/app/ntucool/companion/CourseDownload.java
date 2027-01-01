package app.ntucool.companion;

import static app.ntucool.companion.Board.str;
import static app.ntucool.companion.Design.*;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.system.Os;
import android.view.Gravity;
import android.view.View;
import android.webkit.CookieManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/** Download into private, unlinked storage before creating a user-visible destination. */
final class CourseDownload {
    static final int SAVE = 7312;
    private final CourseActivity a;
    private final FrameLayout overlay;
    private final TextView status;
    private final ProgressBar progress;
    private final TextView cancel;
    private volatile boolean stopped;
    private volatile CourseTransfer request;
    private Thread worker;
    private ParcelFileDescriptor ready;
    private CourseApi.Entry item;
    private boolean official;
    private boolean writing;
    private long last;

    CourseDownload(CourseActivity a, String title) {
        this.a = a;
        overlay = a.place(a.shell, new FrameLayout(a), MATCH, MATCH, Gravity.CENTER, 0, 0);
        overlay.setBackgroundColor(0x6617233d);
        overlay.setClickable(true);
        LinearLayout box =
                a.place(
                        overlay,
                        a.pad(a.card(), 20, 18),
                        Math.min(460, a.width() - 2 * a.gutter()),
                        WRAP,
                        Gravity.CENTER,
                        0,
                        0);
        a.add(box, a.truncate(a.title(title, 17), 3));
        a.space(box, 13);
        progress = a.add(box, new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal));
        progress.setIndeterminate(true);
        progress.setMax(1000);
        a.space(box, 6);
        status = a.add(box, a.note(a.t("Downloading…", "正在下載…")));
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        a.space(box, 12);
        cancel = a.add(box, a.linkButton(a.t("Cancel", "取消"), this::close));
    }

    private void update(int bytes, long total) {
        long now = System.nanoTime();
        if (now - last < 300_000_000L && bytes != total) return;
        last = now;
        a.runOnUiThread(
                () -> {
                    if (stopped) return;
                    if (total > 0) {
                        progress.setIndeterminate(false);
                        progress.setProgress((int) (1000L * bytes / total));
                    }
                    status.setText(
                            (writing ? a.t("Saving", "正在儲存") : a.t("Downloading", "正在下載"))
                                    + "  ·  "
                                    + CourseApi.bytes(bytes)
                                    + (total > 0 ? " / " + CourseApi.bytes(total) : ""));
                });
    }

    void start(
            CourseApi.Entry entry, String course, String owner, CourseDemo demo, boolean preview) {
        item = entry;
        official = demo == null && !entry.web.isEmpty();
        worker =
                new Thread(
                        () -> {
                            ParcelFileDescriptor buffer = null;
                            try {
                                JSONObject data;
                                if (demo == null) {
                                    request =
                                            new CourseTransfer(
                                                    CookieManager.getInstance()::getCookie);
                                    if (stopped) return;
                                    data = CourseApi.resolve(course, owner, a.zh, request, entry);
                                } else data = demo.file(course, owner, entry);
                                if (stopped) return;
                                String label = str(data, "display_name");
                                if (label.isEmpty()) label = str(data, "filename");
                                final String name = label.isEmpty() ? entry.name : label;
                                String mime = str(data, "content-type");
                                if (preview
                                        && (CourseTransfer.pdf(name, mime)
                                                || CourseTransfer.video(name, mime))) {
                                    a.runOnUiThread(
                                            () -> {
                                                if (stopped) return;
                                                close();
                                                a.previewMedia(entry);
                                            });
                                    return;
                                }
                                if (preview && data.optLong("size", -1) > MailClient.MAX_MESSAGE) {
                                    a.runOnUiThread(
                                            () -> {
                                                if (stopped) return;
                                                close();
                                                a.offerDownload(entry);
                                            });
                                    return;
                                }
                                long expected = data.optLong("size", -1);
                                File cached =
                                        a.cache == null ? null : a.cache.temporary(entry, expected);
                                File path =
                                        cached != null
                                                ? cached
                                                : File.createTempFile(
                                                        "download-", ".tmp", a.getCacheDir());
                                try (FileOutputStream out = new FileOutputStream(path)) {
                                    buffer =
                                            ParcelFileDescriptor.open(
                                                    path, ParcelFileDescriptor.MODE_READ_ONLY);
                                    if (cached == null && !path.delete()) throw new IOException();
                                    if (demo != null) demo.write(a, entry.id, out);
                                    else
                                        request.save(
                                                course,
                                                entry.id,
                                                data,
                                                out,
                                                this::update,
                                                preview
                                                        ? MailClient.MAX_MESSAGE
                                                        : CourseTransfer.DOWNLOAD_LIMIT);
                                    if (cached != null && !stopped) {
                                        out.flush();
                                        a.cache.store(entry, cached, name, mime, expected);
                                    }
                                } finally {
                                    if (path.exists()) path.delete();
                                }
                                if (deliver(buffer, name, mime, preview)) buffer = null;
                            } catch (Exception | LinkageError error) {
                                CourseCache.Saved copy =
                                        stopped || a.cache == null
                                                ? null
                                                : a.cache.fallback(entry, error);
                                if (copy != null && !stopped) {
                                    dispose(buffer);
                                    buffer = null;
                                    try {
                                        if (preview
                                                && (CourseTransfer.pdf(copy.name, copy.mime)
                                                        || CourseTransfer.video(
                                                                copy.name, copy.mime))) {
                                            a.runOnUiThread(
                                                    () -> {
                                                        if (stopped) return;
                                                        close();
                                                        a.previewMedia(entry);
                                                    });
                                            return;
                                        }
                                        buffer =
                                                ParcelFileDescriptor.open(
                                                        copy.file,
                                                        ParcelFileDescriptor.MODE_READ_ONLY);
                                        if (deliver(buffer, copy.name, copy.mime, preview))
                                            buffer = null;
                                        a.runOnUiThread(
                                                () -> a.toast(a.t("Using saved copy", "使用儲存的副本")));
                                        return;
                                    } catch (Exception cannotRead) {
                                        /* Report the original transfer failure. */
                                    }
                                }
                                a.runOnUiThread(
                                        () -> {
                                            if (stopped) return;
                                            if (preview && error instanceof CoolApi.TooLarge) {
                                                close();
                                                a.offerDownload(entry);
                                            } else failure(error);
                                        });
                            } finally {
                                dispose(buffer);
                                request = null;
                            }
                        },
                        "COOL download");
        worker.start();
    }

    // Return true when the system file picker takes ownership of the descriptor.
    private boolean deliver(ParcelFileDescriptor buffer, String name, String mime, boolean preview)
            throws Exception {
        long length = buffer.getStatSize();
        if (preview) {
            if (length <= 0 || length > MailClient.MAX_MESSAGE) throw new CoolApi.TooLarge();
            byte[] bytes = new byte[(int) length];
            for (int pos = 0; pos < bytes.length; ) {
                if (stopped) return false;
                int n = Os.pread(buffer.getFileDescriptor(), bytes, pos, bytes.length - pos, pos);
                if (n <= 0) throw new IOException();
                pos += n;
            }
            MailClient.Attachment attachment =
                    new MailClient.Attachment(WorkFile.safeName(name), mime, bytes, null);
            a.runOnUiThread(
                    () -> {
                        if (stopped) return;
                        close();
                        a.documentPreview(attachment);
                    });
            return false;
        }
        ParcelFileDescriptor result = buffer;
        a.runOnUiThread(() -> choose(result, name, mime));

        return true;
    }

    // A completed preview can be saved without making a second network request.
    void preview(ParcelFileDescriptor descriptor, String name, String mime) {
        try {
            choose(descriptor.dup(), name, mime);
        } catch (IOException e) {
            failure(e);
        }
    }

    private void choose(ParcelFileDescriptor file, String name, String mime) {
        if (stopped || a.isFinishing() || a.isDestroyed()) {
            dispose(file);
            return;
        }
        ready = file;
        status.setText(a.t("Choose where to save the file.", "選擇檔案儲存位置。"));
        Intent save =
                new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType(WorkFile.mimeType(mime))
                        .putExtra(Intent.EXTRA_TITLE, WorkFile.safeName(name));
        try {
            a.startActivityForResult(save, SAVE);
        } catch (RuntimeException unavailable) {
            close();
            a.toast(a.getString(R.string.no_picker));
        }
    }

    static boolean document(Design activity, Uri uri) {
        return uri != null
                && "content".equals(uri.getScheme())
                && uri.getAuthority() != null
                && !uri.getAuthority().isEmpty()
                && uri.getUserInfo() == null
                && !uri.getAuthority().equals(activity.getPackageName() + ".cool");
    }

    void result(int code, Intent data) {
        if (stopped || ready == null || writing) return;
        Uri target = data == null ? null : data.getData();
        if (code != Activity.RESULT_OK) {
            close();
            return;
        }
        if (!document(a, target)
                || (data.getFlags() & Intent.FLAG_GRANT_WRITE_URI_PERMISSION) == 0) {
            close();
            a.toast(a.t("Choose a writable document location.", "請選擇可寫入的文件位置。"));
            return;
        }
        writing = true;
        status.setText(a.t("Saving…", "正在儲存…"));
        progress.setIndeterminate(true);
        cancel.setVisibility(View.GONE);
        ParcelFileDescriptor source = ready;
        ready = null;
        worker =
                new Thread(
                        () -> {
                            try (ParcelFileDescriptor file = source) {
                                long size = file.getStatSize();
                                if (size <= 0 || size > CourseTransfer.DOWNLOAD_LIMIT)
                                    throw new IOException();
                                try (OutputStream out =
                                        a.getContentResolver().openOutputStream(target, "wt")) {
                                    if (out == null) throw new IOException();
                                    byte[] buf = new byte[65536];
                                    int copied = 0;
                                    while (copied < size) {
                                        if (stopped) throw new IOException();
                                        // A duplicated descriptor shares its position with the
                                        // active PDF/video.
                                        int n =
                                                Os.pread(
                                                        file.getFileDescriptor(),
                                                        buf,
                                                        0,
                                                        (int) Math.min(size - copied, buf.length),
                                                        copied);
                                        if (n <= 0) throw new IOException();
                                        out.write(buf, 0, n);
                                        copied += n;
                                        update(copied, size);
                                    }
                                }
                                a.runOnUiThread(
                                        () -> {
                                            if (stopped) return;
                                            close();
                                            a.toast(a.t("File saved", "已儲存檔案"));
                                        });
                            } catch (Exception failure) {
                                a.runOnUiThread(() -> failure(failure));
                            }
                        },
                        "Save course file");
        worker.start();
    }

    private void failure(Throwable e) {
        if (stopped) return;
        close();
        String notice;
        if (writing) notice = a.t("Save failed. Discard any incomplete copy.", "儲存失敗，請捨棄未完成的副本。");
        else if (e instanceof CoolApi.AccountChanged)
            notice = a.t("Sign in to the original COOL account.", "請用原本的 COOL 帳號登入。");
        else if (e instanceof CoolApi.SignIn)
            notice = a.t("Sign in to COOL again to download.", "請重新登入 COOL 後下載。");
        else if (e instanceof CoolApi.TooLarge)
            notice = a.t("Downloads are limited to 256 MiB.", "單次下載上限為 256 MiB。");
        else if (e instanceof CoolApi.Denied || e instanceof CourseTransfer.Unsupported)
            notice =
                    a.t(
                            "This file may be restricted or stored outside COOL.",
                            "此檔案可能有存取限制或儲存在 COOL 以外的位置。");
        else
            notice = a.t("Download failed. Check your connection and storage.", "下載失敗，請檢查網路和儲存空間。");
        if (official
                && !writing
                && (e instanceof CoolApi.TooLarge
                        || e instanceof CoolApi.Denied
                        || e instanceof CourseTransfer.Unsupported)) {
            a.confirm(
                    a.t("Download unavailable", "無法下載"),
                    notice,
                    a.t("Open in COOL", "在 COOL 開啟"),
                    false,
                    () -> a.official(item));
        } else a.toast(notice);
    }

    private static void dispose(ParcelFileDescriptor file) {
        if (file != null)
            try {
                file.close();
            } catch (IOException ignored) {
            }
    }

    void back() {
        if (!writing) close();
        else a.toast(a.t("Finishing the save…", "正在完成儲存…"));
    }

    void close() {
        if (stopped) return;
        stopped = true;
        if (worker != null) worker.interrupt();
        CourseTransfer current = request;
        if (current != null) current.cancel();
        dispose(ready);
        ready = null;
        a.shell.removeView(overlay);
        a.downloadFinished(this);
    }
}
