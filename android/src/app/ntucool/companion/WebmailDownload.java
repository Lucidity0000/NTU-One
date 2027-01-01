package app.ntucool.companion;

import android.os.SystemClock;
import android.webkit.CookieManager;

import java.io.InputStream;
import java.net.URL;
import java.util.Locale;

import javax.net.ssl.HttpsURLConnection;

/**
 * One matched attachment in the private campus process. No redirect, disk cache or exported URL.
 */
final class WebmailDownload {
    private volatile HttpsURLConnection transfer;
    private volatile boolean closed;

    MailClient.Attachment read(String page, String url, String name) {
        HttpsURLConnection c = null;
        try {
            if (closed
                    || !CampusUrls.mail(page)
                    || !CampusUrls.canDownload(page, url)
                    || name.toLowerCase(Locale.ROOT).endsWith(".apk")) return null;
            long deadline = SystemClock.elapsedRealtime() + 45000;
            String session = CookieManager.getInstance().getCookie(url);
            if (closed || session == null || session.isEmpty()) return null;
            transfer = c = (HttpsURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(25000);
            c.setUseCaches(false);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("Cookie", session);
            c.setRequestProperty("Accept-Encoding", "identity");
            if (closed || c.getResponseCode() != 200) return null;
            long size = c.getContentLengthLong();
            if (size > MailClient.MAX_MESSAGE) return null;
            try (InputStream in = c.getInputStream()) {
                return MailFile.download(
                        name,
                        c.getContentType(),
                        c.getHeaderField("Content-Disposition"),
                        size,
                        in,
                        () -> closed || SystemClock.elapsedRealtime() > deadline);
            }
        } catch (Exception | OutOfMemoryError unavailable) {
            return null;
        } finally {
            if (c != null) c.disconnect();
            transfer = null;
        }
    }

    void cancel() {
        closed = true;
        HttpsURLConnection c = transfer;
        if (c != null) c.disconnect();
    }
}
