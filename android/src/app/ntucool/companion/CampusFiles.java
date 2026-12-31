package app.ntucool.companion;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.webkit.CookieManager;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.widget.LinearLayout;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import javax.net.ssl.HttpsURLConnection;

/** Access only user-selected content URIs. Never send an authenticated URL to another app. */
final class CampusFiles {
    private static final int PICK = 431, SAVE = 432;
    private static final long MAX = 100L * 1024 * 1024;
    private final CampusActivity a;
    private final MailAttachments attachments;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private WebView owner;
    private volatile WebView reading;
    private ValueCallback<Uri[]> selected;
    private String file, origin;
    private volatile HttpsURLConnection transfer;
    private volatile boolean stopped;

    CampusFiles(CampusActivity activity) {
        a = activity;
        attachments = new MailAttachments(a);
    }

    boolean choose(
            WebView view, ValueCallback<Uri[]> answer, WebChromeClient.FileChooserParams params) {
        if (owner != null || stopped) {
            answer.onReceiveValue(null);
            return true;
        }
        selected = answer;
        owner = view;
        origin = CampusUrls.host(view.getUrl());
        Intent picker =
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*")
                        .putExtra(
                                Intent.EXTRA_ALLOW_MULTIPLE,
                                params.getMode()
                                        == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE);
        ArrayList<String> types = new ArrayList<>();
        for (String type : params.getAcceptTypes()) {
            if (type != null && type.matches("[a-zA-Z0-9.+-]+/[a-zA-Z0-9.*+-]+")) types.add(type);
        }
        if (!types.isEmpty())
            picker.putExtra(Intent.EXTRA_MIME_TYPES, types.toArray(new String[0]));
        try {
            a.startActivityForResult(picker, PICK);
        } catch (RuntimeException error) {
            clearPending();
            a.toast(a.getString(R.string.no_picker));
        }
        return true;
    }

    private boolean document(Uri uri) {
        return uri != null && "content".equals(uri.getScheme()) && uri.getAuthority() != null;
    }

    void download(WebView view, String url, String disposition, String mime, long length) {
        if (owner != null || reading != null || stopped || transfer != null) {
            a.toast(a.t("Finish the current file first.", "請先完成目前的檔案操作。"));
            return;
        }
        if (!a.active(view) || !CampusUrls.canDownload(view.getUrl(), url)) {
            a.toast(
                    a.t(
                            "Only files from this NTU service can be saved here.",
                            "在此僅能儲存目前臺大服務提供的檔案。"));
            return;
        }
        String type =
                mime != null && mime.matches("[a-zA-Z0-9.+-]+/[a-zA-Z0-9.+-]+")
                        ? mime
                        : "application/octet-stream";
        String name =
                URLUtil.guessFileName(url, disposition, type)
                        .replaceAll("[\\p{Cc}\\p{Cf}/\\\\]", "_");
        if (name.startsWith(".") || name.length() > 150 || name.contains("?"))
            name = "NTU-document";
        if ("application/vnd.android.package-archive".equals(type)
                || name.toLowerCase(Locale.ROOT).endsWith(".apk")) {
            a.unsupported();
            return;
        }
        final String safe = name;
        Runnable chooseLocation =
                () -> {
                    if (!a.active(view)
                            || !CampusUrls.canDownload(view.getUrl(), url)
                            || owner != null
                            || transfer != null
                            || stopped) return;
                    file = url;
                    owner = view;
                    origin = CampusUrls.host(view.getUrl());
                    Intent save =
                            new Intent(Intent.ACTION_CREATE_DOCUMENT)
                                    .addCategory(Intent.CATEGORY_OPENABLE)
                                    .setType(type)
                                    .putExtra(Intent.EXTRA_TITLE, safe);
                    try {
                        a.startActivityForResult(save, SAVE);
                    } catch (RuntimeException error) {
                        clearPending();
                        a.toast(a.getString(R.string.no_picker));
                    }
                };
        String course = CourseApi.webCourse(view.getUrl());
        String id = CourseApi.fileId(course, url);
        boolean video = CourseTransfer.video(safe, type);
        if (!id.isEmpty()
                && (video || CourseTransfer.pdf(safe, type))
                && length <= (video ? CourseTransfer.VIDEO_LIMIT : CourseTransfer.PDF_LIMIT)) {
            LinearLayout prompt = a.sheet(a.t("Course file", "課程檔案"));
            a.add(prompt, a.title(safe, 17));
            a.space(prompt, 6);
            a.add(prompt, a.note(CourseApi.join("NTU COOL", CourseApi.bytes(length))));
            a.space(prompt, 16);
            a.add(
                    prompt,
                    a.button(
                            video ? a.t("Watch video", "播放影片") : a.t("Preview PDF", "預覽 PDF"),
                            true,
                            () -> {
                                a.closeSheet();
                                if (!a.active(view)
                                        || !course.equals(CourseApi.webCourse(view.getUrl()))
                                        || stopped) return;
                                a.startActivity(
                                        new Intent(a, CourseActivity.class)
                                                .putExtra("course", course)
                                                .putExtra("previewFile", id)
                                                .putExtra("owner", "")
                                                .putExtra("title", safe)
                                                .putExtra("zh", a.zh));
                            }));
            if (length <= MAX)
                a.add(
                        prompt,
                        a.linkButton(
                                a.t("Save a copy", "另存副本"),
                                () -> {
                                    a.closeSheet();
                                    chooseLocation.run();
                                }));
        } else if (CampusUrls.mail(view.getUrl()) && length <= MailClient.MAX_MESSAGE) {
            String page = view.getUrl();
            LinearLayout prompt = a.sheet(a.t("Mail attachment", "郵件附件"));
            a.add(prompt, a.title(safe, 17));
            a.space(prompt, 8);
            a.add(prompt, a.note(CourseApi.join(CampusUrls.host(url), CourseApi.bytes(length))));
            a.space(prompt, 16);
            a.add(
                    prompt,
                    a.button(
                            a.t("Preview", "預覽"),
                            true,
                            () -> {
                                a.closeSheet();
                                if (!page.equals(view.getUrl())) return;
                                a.toast(a.t("Loading attachment…", "正在載入附件…"));
                                previewMail(
                                        view,
                                        url,
                                        safe,
                                        ok -> {
                                            if (!ok && a.active(view))
                                                a.toast(
                                                        a.t(
                                                                "Preview unavailable. Try saving a"
                                                                    + " copy.",
                                                                "無法預覽，請嘗試儲存副本。"));
                                        });
                            }));
            a.add(
                    prompt,
                    a.linkButton(
                            a.t("Save a copy", "儲存副本"),
                            () -> {
                                a.closeSheet();
                                if (page.equals(view.getUrl())) chooseLocation.run();
                            }));
        } else if (length > MAX) {
            a.toast(a.t("Choose a file smaller than 100 MB.", "請選擇小於 100 MB 的檔案。"));
        } else {
            a.confirm(
                    a.t("Save this file?", "儲存檔案？"),
                    safe + "\n" + CampusUrls.host(url),
                    a.t("Choose location", "選擇儲存位置"),
                    false,
                    chooseLocation);
        }
    }

    void result(int request, int code, Intent data) {
        if (attachments.result(request, code, data)) return;
        if (request != PICK && request != SAVE) return;
        if (owner == null
                || !a.active(owner)
                || !origin.equals(CampusUrls.host(owner.getUrl()))
                || code != Activity.RESULT_OK
                || data == null) {
            clearPending();
            return;
        }
        if (request == PICK && selected != null && CampusUrls.uploadAllowed(owner.getUrl())) {
            ArrayList<Uri> list = new ArrayList<>();
            ClipData clip = data.getClipData();
            if (clip != null) {
                for (int i = 0; i < clip.getItemCount() && i < 50; i++) {
                    Uri uri = clip.getItemAt(i).getUri();
                    if (document(uri)) list.add(uri);
                }
            } else if (document(data.getData())) list.add(data.getData());
            ValueCallback<Uri[]> reply = selected;
            selected = null;
            clearPending();
            reply.onReceiveValue(list.isEmpty() ? null : list.toArray(new Uri[0]));
        } else if (request == SAVE
                && document(data.getData())
                && CampusUrls.canDownload(owner.getUrl(), file)) {
            String source = file;
            Uri dest = data.getData();
            clearPending();
            a.toast(a.t("Saving file…", "正在儲存檔案…"));
            io.execute(() -> save(source, dest));
        } else clearPending();
    }

    /**
     * Only after a verified part selection or an explicit Webmail download confirmation. No remote
     * address or session data crosses into the native inbox or a document viewer.
     */
    void previewMail(WebView view, String url, String name, Consumer<Boolean> done) {
        String page = view.getUrl();
        if (stopped
                || owner != null
                || transfer != null
                || reading != null
                || !a.active(view)
                || view.getCertificate() == null
                || !CampusUrls.mail(page)
                || !CampusUrls.canDownload(page, url)
                || name.toLowerCase(Locale.ROOT).endsWith(".apk")) {
            done.accept(false);
            return;
        }
        reading = view;
        io.execute(
                () -> {
                    MailClient.Attachment result = readMail(view, url, name);
                    a.runOnUiThread(
                            () -> {
                                if (stopped || a.isDestroyed() || a.isFinishing()) return;
                                boolean current =
                                        reading == view
                                                && a.active(view)
                                                && page.equals(view.getUrl());
                                if (reading == view) reading = null;
                                if (result == null || !current || a.dialog != null)
                                    done.accept(false);
                                else attachments.show(result, () -> done.accept(true));
                            });
                });
    }

    private void configure(HttpsURLConnection c, String url, boolean requireSession)
            throws IOException {
        transfer = c;
        c.setConnectTimeout(15000);
        c.setReadTimeout(25000);
        c.setUseCaches(false);
        c.setInstanceFollowRedirects(false);
        // Only the approved origin receives its own cookies. Never forward them on a redirect.
        String session = CookieManager.getInstance().getCookie(url);
        if (session != null && !session.isEmpty()) c.setRequestProperty("Cookie", session);
        else if (requireSession) throw new IOException();
    }

    private MailClient.Attachment readMail(WebView view, String url, String name) {
        HttpsURLConnection c = null;
        try {
            if (stopped || reading != view) return null;
            long deadline = android.os.SystemClock.elapsedRealtime() + 45000;
            c = (HttpsURLConnection) new URL(url).openConnection();
            configure(c, url, true);
            c.setRequestProperty("Accept-Encoding", "identity");
            if (stopped || reading != view || c.getResponseCode() != 200) return null;
            long size = c.getContentLengthLong();
            if (size > MailClient.MAX_MESSAGE) return null;
            try (InputStream in = c.getInputStream()) {
                return MailFile.download(
                        name,
                        c.getContentType(),
                        c.getHeaderField("Content-Disposition"),
                        size,
                        in,
                        () ->
                                stopped
                                        || reading != view
                                        || android.os.SystemClock.elapsedRealtime() > deadline);
            }
        } catch (Exception | OutOfMemoryError unavailable) {
            return null;
        } finally {
            if (c != null) c.disconnect();
            transfer = null;
        }
    }

    private void save(String url, Uri uri) {
        boolean success = false;
        HttpsURLConnection c = null;
        try {
            if (stopped) return;
            c = (HttpsURLConnection) new URL(url).openConnection();
            configure(c, url, false);
            if (stopped || c.getResponseCode() != 200 || c.getContentLengthLong() > MAX)
                throw new IOException();
            String type = c.getContentType();
            if (type != null
                    && (type.toLowerCase(Locale.ROOT).startsWith("text/html")
                            || type.startsWith("application/vnd.android.package-archive")))
                throw new IOException();
            long n = 0;
            try (InputStream in = c.getInputStream();
                    OutputStream out = a.getContentResolver().openOutputStream(uri, "wt")) {
                if (out == null) throw new IOException();
                byte[] buf = new byte[16384];
                for (int r; (r = in.read(buf)) != -1; ) {
                    n += r;
                    if (n > MAX || stopped) throw new IOException();
                    out.write(buf, 0, r);
                }
            }
            success = n > 0 && (c.getContentLengthLong() < 0 || n == c.getContentLengthLong());
        } catch (IOException | RuntimeException error) {
            // Never reveal request URLs or response contents in logs or error messages.
        } finally {
            if (c != null) c.disconnect();
            transfer = null;
        }
        final boolean ok = success;
        a.runOnUiThread(
                () -> {
                    if (!a.isDestroyed() && !a.isFinishing() && !stopped)
                        a.toast(
                                ok
                                        ? a.getString(R.string.file_saved)
                                        : a.t(
                                                "Download failed. Discard any incomplete file and"
                                                        + " check your sign-in.",
                                                "下載失敗，請刪除未完成的檔案並確認登入狀態。"));
                });
    }

    private void clearPending() {
        ValueCallback<Uri[]> pending = selected;
        selected = null;
        file = null;
        owner = null;
        origin = null;
        if (pending != null) pending.onReceiveValue(null);
    }

    void detach(WebView view) {
        if (owner == view) clearPending();
        if (reading == view) {
            reading = null;
            HttpsURLConnection c = transfer;
            if (c != null) c.disconnect();
        }
    }

    void cancel() {
        stopped = true;
        attachments.reset();
        clearPending();
        HttpsURLConnection c = transfer;
        if (c != null) c.disconnect();
    }

    void close() {
        cancel();
        attachments.close();
        io.shutdownNow();
    }
}
