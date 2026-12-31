package app.ntucool.companion;

import static app.ntucool.companion.Campus.*;
import static app.ntucool.companion.Design.*;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * No WebView, remote content, extracted archives or external viewers. Only an explicit Save issues
 * a document request. The user chooses the destination in Android's file picker.
 */
final class MailAttachments {
    private static final int SAVE = 879;
    private static final int MAX_TEXT = 32000;
    private final StudentActivity a;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile int generation, rendering;
    private Dialog dialog;
    private MailClient.Attachment pending;
    private boolean picking, writing;

    MailAttachments(StudentActivity activity) {
        a = activity;
    }

    private String t(String en, String zh) {
        return a.t(en, zh);
    }

    private static boolean available(MailClient.Attachment file) {
        return file.data != null && file.data.length <= MailClient.MAX_MESSAGE;
    }

    private static String name(MailClient.Attachment file) {
        String clean = file.name.replaceAll("[\\p{C}/\\\\:*?\"<>|]", "_").trim();
        if (clean.isEmpty() || clean.equals(".") || clean.equals("..")) return "attachment";
        return clean.length() <= 140 ? clean : clean.substring(0, 140);
    }

    private String detail(MailClient.Attachment file) {
        if (!available(file)) return t("Open in Webmail", "請至網頁信箱查看");
        int n = file.data.length;
        String size =
                n >= 1048576
                        ? String.format(Locale.US, "%.1f MB", n / 1048576d)
                        : n >= 1024 ? ((n + 1023) / 1024) + " KB" : n + " B";
        String type = file.type.toLowerCase(Locale.ROOT);
        String format = NativeOffice.format(file.name, type);
        if (!format.isEmpty()) return format + "  ·  " + size;
        return (type.equals("application/pdf")
                        ? "PDF"
                        : type.startsWith("image/")
                                ? t("Image", "圖片")
                                : type.equals("text/plain")
                                        ? t("Plain text", "純文字")
                                        : t("File", "檔案"))
                + "  ·  "
                + size;
    }

    void add(LinearLayout entries, MailClient.Attachment file, Runnable web) {
        a.menu(
                entries,
                "Paperclip",
                name(file),
                detail(file),
                available(file) ? () -> show(file) : web);
    }

    private void show(MailClient.Attachment file) {
        if (worker.isShutdown()) return;
        LinearLayout panel = a.sheet(t("Attachment", "附件"));
        Dialog owner = dialog = a.dialog;
        owner.setOnDismissListener(
                ignored -> {
                    if (a.dialog == owner) a.dialog = null;
                    if (dialog == owner) {
                        rendering++;
                        dialog = null;
                    }
                });
        a.add(panel, a.truncate(a.text(name(file), 16, 680, INK), 3));
        a.space(panel, 5);
        a.add(panel, a.note(detail(file)));
        a.space(panel, 12);
        TextView save =
                a.add(
                        panel,
                        a.button(
                                t("Save a copy", "儲存副本"),
                                false,
                                () -> {
                                    if (dialog == owner) save(file);
                                }));
        save.setFilterTouchesWhenObscured(true);
        a.space(panel, 12);
        render(a.add(panel, a.column()), file, 0, owner);
    }

    private static final class Preview {
        Bitmap image;
        String plain;
        int pages;
    }

    private void render(LinearLayout area, MailClient.Attachment file, int page, Dialog owner) {
        int request = ++rendering;
        area.removeAllViews();
        LinearLayout line = a.add(area, a.row());
        a.add(line, new ProgressBar(a), 22, 22);
        a.space(line, 10);
        a.fill(line, a.note(t("Preparing preview…", "正在準備預覽…")));
        worker.execute(
                () -> {
                    if (request != rendering) return;
                    Preview result = new Preview();
                    try {
                        String type = file.type.toLowerCase(Locale.ROOT);
                        if (type.equals("application/pdf")) pdf(file.data, page, result);
                        else if (type.equals("image/jpeg")
                                || type.equals("image/png")
                                || type.equals("image/webp")
                                || type.equals("image/gif")) result.image = image(file.data);
                        else if (type.equals("text/plain") || type.equals("text/csv")) {
                            String text = file.text();
                            if (text != null)
                                result.plain = text.substring(0, Math.min(text.length(), MAX_TEXT));
                        } else result.plain = NativeOffice.preview(file.name, type, file.data);
                    } catch (Exception | LinkageError | OutOfMemoryError unavailable) {
                        // Malformed, protected and unsupported files fall back to Save.
                    }
                    a.runOnUiThread(
                            () -> {
                                if (request != rendering
                                        || owner != dialog
                                        || !owner.isShowing()
                                        || a.isDestroyed()
                                        || a.isFinishing()) {
                                    if (result.image != null) result.image.recycle();
                                    return;
                                }
                                area.removeAllViews();
                                if (result.image != null) {
                                    if (result.pages > 1) {
                                        LinearLayout bar = a.add(area, a.row());
                                        View back =
                                                a.fit(
                                                        bar,
                                                        a.tool(
                                                                "ArrowLeft",
                                                                t("Previous page", "上一頁"),
                                                                TEAL,
                                                                20,
                                                                46,
                                                                () ->
                                                                        render(
                                                                                area, file,
                                                                                page - 1, owner)));
                                        back.setEnabled(page > 0);
                                        back.setAlpha(back.isEnabled() ? 1f : .35f);
                                        a.fill(
                                                        bar,
                                                        a.text(
                                                                (page + 1) + " / " + result.pages,
                                                                14,
                                                                640,
                                                                INK))
                                                .setGravity(Gravity.CENTER);
                                        View next =
                                                a.fit(
                                                        bar,
                                                        a.tool(
                                                                "ArrowRight",
                                                                t("Next page", "下一頁"),
                                                                TEAL,
                                                                20,
                                                                46,
                                                                () ->
                                                                        render(
                                                                                area, file,
                                                                                page + 1, owner)));
                                        next.setEnabled(page + 1 < result.pages);
                                        next.setAlpha(next.isEnabled() ? 1f : .35f);
                                    }
                                    previewImage(area, result.image, name(file));
                                } else if (result.plain != null && !result.plain.isEmpty()) {
                                    if (!NativeOffice.format(file.name, file.type).isEmpty()) {
                                        a.add(
                                                area,
                                                a.note(
                                                        t(
                                                                "Text only. Images and formatting"
                                                                    + " are omitted.",
                                                                "僅預覽文字，不顯示圖片與排版。")));
                                        a.space(area, 10);
                                    }
                                    if (result.plain.length() == MAX_TEXT)
                                        a.add(
                                                area,
                                                a.note(
                                                        t(
                                                                "Showing the first 32,000"
                                                                        + " characters.",
                                                                "僅顯示前 32,000 個字元。")));
                                    TextView text = a.add(area, a.text(result.plain, 15, 460, INK));
                                    text.setTextIsSelectable(true);
                                    text.setSaveEnabled(false);
                                } else {
                                    a.add(
                                            area,
                                            a.note(
                                                    t(
                                                            "Preview unavailable. Only save"
                                                                + " attachments from senders you"
                                                                + " trust.",
                                                            "無法預覽。請只儲存來自可信寄件者的附件。")));
                                }
                            });
                });
    }

    private void previewImage(LinearLayout area, Bitmap bitmap, String label) {
        HorizontalScrollView pan = a.add(area, new HorizontalScrollView(a));
        ImageView picture = new ImageView(a);
        picture.setImageBitmap(bitmap);
        picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
        picture.setContentDescription(label);
        // HorizontalScrollView measures its direct child with unbounded width. Constrain
        // the bitmap inside a wrapping frame so FIT_CENTER uses the actual zoom width.
        FrameLayout page = new FrameLayout(a);
        page.addView(picture, new FrameLayout.LayoutParams(1, 1));
        pan.addView(page, new FrameLayout.LayoutParams(WRAP, WRAP));
        TextView zoom = a.add(area, a.linkButton(t("Enlarge", "放大"), () -> {}));
        Runnable size =
                () -> {
                    int base = pan.getWidth();
                    if (base <= 0) return;
                    int width = base * (zoom.isSelected() ? 2 : 1);
                    int height =
                            Math.min(
                                    4 * base,
                                    Math.max(
                                            1,
                                            (int)
                                                    ((long) bitmap.getHeight()
                                                            * width
                                                            / bitmap.getWidth())));
                    picture.setLayoutParams(new FrameLayout.LayoutParams(width, height));
                    if (!zoom.isSelected()) pan.scrollTo(0, 0);
                    zoom.setText(
                            zoom.isSelected() ? t("Fit to width", "符合寬度") : t("Enlarge", "放大"));
                    zoom.setContentDescription(zoom.getText());
                };
        pan.addOnLayoutChangeListener(
                (v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
                    if (r - l != oldR - oldL) size.run();
                });
        zoom.setOnClickListener(
                v -> {
                    zoom.setSelected(!zoom.isSelected());
                    size.run();
                });
    }

    private static Bitmap image(byte[] data) {
        BitmapFactory.Options opt = new BitmapFactory.Options();
        opt.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, opt);
        int w = opt.outWidth, h = opt.outHeight;
        if (w <= 0 || h <= 0 || w > 16384 || h > 16384 || (long) w * h > 50000000L) return null;
        opt.inSampleSize = 1;
        while (Math.max(w, h) / opt.inSampleSize > 1800) opt.inSampleSize *= 2;
        opt.inJustDecodeBounds = false;
        opt.inScaled = false;
        return BitmapFactory.decodeByteArray(data, 0, data.length, opt);
    }

    private void pdf(byte[] data, int index, Preview result) throws IOException {
        if (data.length < 5
                || data[0] != '%'
                || data[1] != 'P'
                || data[2] != 'D'
                || data[3] != 'F'
                || data[4] != '-') return;
        // PdfRenderer requires a seekable descriptor. Unlink the empty file before writing
        // any account data, so even a process death cannot leave a readable copy behind.
        File empty = File.createTempFile("preview-", ".tmp", a.getCacheDir());
        try (FileOutputStream out = new FileOutputStream(empty);
                ParcelFileDescriptor fd =
                        ParcelFileDescriptor.open(empty, ParcelFileDescriptor.MODE_READ_ONLY)) {
            if (!empty.delete()) return;
            out.write(data);
            try (PdfRenderer document = new PdfRenderer(fd)) {
                int pages = document.getPageCount();
                if (index < 0 || index >= pages || pages > 2000) return;
                try (PdfRenderer.Page page = document.openPage(index)) {
                    int w = page.getWidth(), h = page.getHeight();
                    if (w <= 0 || h <= 0 || w > 20000 || h > 20000) return;
                    float scale = Math.min(3f, 1800f / Math.max(w, h));
                    Bitmap raster =
                            Bitmap.createBitmap(
                                    Math.max(1, Math.round(w * scale)),
                                    Math.max(1, Math.round(h * scale)),
                                    Bitmap.Config.ARGB_8888);
                    raster.eraseColor(WHITE);
                    page.render(raster, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    result.pages = pages;
                    result.image = raster;
                }
            }
        } finally {
            if (empty.exists()) empty.delete();
        }
    }

    private void save(MailClient.Attachment file) {
        if (picking || writing) {
            a.toast(t("A save is already in progress.", "正在儲存附件。"));
            return;
        }
        Intent pick =
                new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType(
                                file.type.matches("[a-zA-Z0-9.+-]+/[a-zA-Z0-9.+-]+")
                                        ? file.type
                                        : "application/octet-stream")
                        .putExtra(Intent.EXTRA_TITLE, name(file));
        pending = file;
        picking = true;
        try {
            a.startActivityForResult(pick, SAVE);
        } catch (RuntimeException failure) {
            pending = null;
            picking = false;
            a.toast(t("Android’s file picker is unavailable.", "無法開啟 Android 檔案選擇器。"));
        }
    }

    boolean result(int request, int result, Intent data) {
        if (request != SAVE) return false;
        picking = false;
        MailClient.Attachment file = pending;
        pending = null;
        if (file == null || result != Activity.RESULT_OK || data == null || worker.isShutdown())
            return true;
        Uri uri = data.getData();
        if (uri == null
                || !"content".equals(uri.getScheme())
                || uri.getAuthority() == null
                || uri.getAuthority().contains(a.getPackageName())
                || (data.getFlags() & Intent.FLAG_GRANT_WRITE_URI_PERMISSION) == 0) {
            a.toast(t("Choose a document location.", "請選擇文件儲存位置。"));
            return true;
        }
        int ticket = generation;
        writing = true;
        worker.execute(
                () -> {
                    boolean saved = false;
                    if (generation != ticket) return;
                    try (OutputStream out = a.getContentResolver().openOutputStream(uri, "wt")) {
                        if (out == null) throw new IOException();
                        for (int i = 0; i < file.data.length; i += 65536) {
                            if (ticket != generation) return;
                            out.write(file.data, i, Math.min(65536, file.data.length - i));
                        }
                        out.flush();
                        saved = true;
                    } catch (Exception e) {
                        saved = false;
                    }
                    boolean ok = saved;
                    a.runOnUiThread(
                            () -> {
                                if (ticket != generation || a.isDestroyed() || a.isFinishing())
                                    return;
                                writing = false;
                                a.toast(
                                        ok
                                                ? t("Attachment saved", "已儲存附件")
                                                : t("Couldn’t save the attachment.", "無法儲存附件。"));
                            });
                });
        return true;
    }

    void dismiss() {
        rendering++;
        pending = null;
        if (dialog != null) {
            if (dialog == a.dialog) a.closeSheet();
            else dialog.dismiss();
            dialog = null;
        }
    }

    // Returning to the message does not interrupt a user-approved export.
    // Signing out, expiry or an account change invalidates all outstanding work.
    void reset() {
        generation++;
        writing = false;
        dismiss();
    }

    void close() {
        reset();
        worker.shutdownNow();
    }
}
