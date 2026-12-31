package app.ntucool.companion;

import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.function.Function;

import javax.net.ssl.HttpsURLConnection;

/** Session scoped to one foreground operation. Redirects are never followed by the HTTP stack. */
final class CourseTransfer implements CoolApi.Transport {
    private static final int MB = 1024 * 1024;
    static final int PDF_LIMIT = 40 * MB, VIDEO_LIMIT = 160 * MB;
    private final Function<String, String> cookies;
    private final String session;
    private final long start = System.nanoTime();
    private volatile boolean cancelled;
    private volatile HttpsURLConnection active;

    CourseTransfer(Function<String, String> cookies) throws IOException {
        this.cookies = cookies;
        session = cookies.apply(CoolApi.ROOT);
        if (session == null || session.trim().isEmpty()) throw new CoolApi.SignIn();
    }

    void cancel() {
        cancelled = true;
        HttpsURLConnection c = active;
        if (c != null) new Thread(c::disconnect, "stop-course-transfer").start();
    }

    void check() throws IOException {
        if (cancelled || Thread.currentThread().isInterrupted()) throw new IOException();
        if (!session.equals(cookies.apply(CoolApi.ROOT))) throw new CoolApi.SignIn();
    }

    private void deadline(int seconds) throws IOException {
        if (cancelled
                || Thread.currentThread().isInterrupted()
                || System.nanoTime() - start > seconds * 1_000_000_000L) throw new IOException();
    }

    private HttpsURLConnection open(String url, String type) throws IOException {
        if (!url.startsWith(CampusUrls.COOL) || !"cool.ntu.edu.tw".equals(CampusUrls.host(url)))
            throw new CoolApi.Denied();
        // Observe the cookie path as well as the origin. The API session is an identity check,
        // not a header to forward to arbitrary file URLs.
        String scoped = cookies.apply(url);
        if (scoped == null || scoped.trim().isEmpty()) throw new CoolApi.SignIn();
        check();
        HttpsURLConnection c = (HttpsURLConnection) new URL(url).openConnection();
        active = c;
        c.setRequestMethod("GET");
        c.setConnectTimeout(10000);
        c.setReadTimeout(16000);
        c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        c.setRequestProperty("Accept", type);
        c.setRequestProperty("Cookie", scoped);
        return c;
    }

    private static void requireSuccess(int status) throws IOException {
        if (status == 401 || status >= 300 && status < 400) throw new CoolApi.SignIn();
        if (status == 429) throw new CoolApi.Busy();
        if (status >= 400 && status < 500) throw new CoolApi.Denied(status);
        if (status != 200) throw new IOException();
    }

    @Override
    public CoolApi.Response get(String url) throws IOException {
        deadline(55);
        if (!url.startsWith(CoolApi.ROOT)) throw new CoolApi.Denied();
        HttpsURLConnection c = open(url, "application/json+canvas-string-ids, application/json");
        try {
            requireSuccess(c.getResponseCode());
            if (c.getContentLengthLong() > CoolApi.LIMIT) throw new CoolApi.TooLarge();
            String type = c.getContentType();
            if (type == null || !type.toLowerCase(Locale.ROOT).contains("json"))
                throw new CoolApi.SignIn();
            String s = Board.text(c.getInputStream(), CoolApi.LIMIT);
            check();
            return new CoolApi.Response(s, c.getHeaderField("Link"));
        } finally {
            active = null;
            c.disconnect();
        }
    }

    static String download(String course, String id, String raw) {
        if (!CoolApi.validId(id) || !CoolApi.validId(course) || raw == null || raw.length() > 4096)
            return "";
        if (raw.startsWith("/") && !raw.startsWith("//")) raw = CampusUrls.COOL + raw.substring(1);
        if (!raw.startsWith(CampusUrls.COOL) || !id.equals(CourseApi.fileId(course, raw)))
            return "";
        URI link = URI.create(raw);
        if (link.getRawFragment() != null || !link.getRawPath().endsWith("/download")) return "";
        return raw;
    }

    static boolean pdf(String name, String type) {
        return "application/pdf".equalsIgnoreCase(type)
                || name.toLowerCase(Locale.ROOT).endsWith(".pdf");
    }

    static boolean video(String name, String type) {
        return type.toLowerCase(Locale.ROOT).startsWith("video/")
                || name.toLowerCase(Locale.ROOT).matches(".*[.](mp4|webm|m4v|mov|ogv)");
    }

    static boolean validHeader(byte[] header, boolean video) {
        if (header.length < 12) return false;
        String sig = new String(header, 0, 12, StandardCharsets.ISO_8859_1);
        if (!video) return sig.startsWith("%PDF-");
        return sig.startsWith("ftyp", 4)
                || sig.startsWith("OggS")
                || (header[0] & 255) == 0x1a
                        && (header[1] & 255) == 0x45
                        && (header[2] & 255) == 0xdf
                        && (header[3] & 255) == 0xa3;
    }

    static final class Unsupported extends IOException {}

    interface Progress {
        void update(int bytes, long length);
    }

    /** Use only Canvas-controlled file paths, never a caller-provided download URL. */
    boolean copy(String course, String id, JSONObject metadata, OutputStream out, Progress progress)
            throws IOException {
        if (!CoolApi.validId(course)
                || !CoolApi.validId(id)
                || !id.equals(Board.str(metadata, "id"))) throw new CoolApi.Denied();
        String name = Board.str(metadata, "display_name");
        if (name.isEmpty()) name = Board.str(metadata, "filename");
        String type = Board.str(metadata, "content-type");
        boolean video = video(name, type);
        if (!video && !pdf(name, type)) throw new Unsupported();
        int limit = video ? VIDEO_LIMIT : PDF_LIMIT;
        if (metadata.optLong("size", -1) > limit) throw new CoolApi.TooLarge();
        String url = download(course, id, Board.str(metadata, "url"));
        if (url.isEmpty())
            url =
                    CampusUrls.COOL
                            + "courses/"
                            + course
                            + "/files/"
                            + id
                            + "/download?download_frd=1";
        for (int hop = 0; hop < 3; hop++) {
            deadline(90);
            HttpsURLConnection c =
                    open(
                            url,
                            video
                                    ? "video/*, application/octet-stream"
                                    : "application/pdf, application/octet-stream");
            try {
                int status = c.getResponseCode();
                if (status >= 300 && status < 400) {
                    // Some installations canonicalize the path first. Never send the campus
                    // cookie to a storage provider, alternate site, SSO redirect, or another file.
                    String target = c.getHeaderField("Location");
                    if (target != null && target.startsWith("/login")) throw new CoolApi.SignIn();
                    url = download(course, id, target);
                    if (url.isEmpty()) throw new Unsupported();
                    continue;
                }
                requireSuccess(status);
                long length = c.getContentLengthLong();
                if (length > limit) throw new CoolApi.TooLarge();
                String response = c.getContentType();
                if (response == null) throw new Unsupported();
                String mime = response.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
                if (mime.equals("text/html")) throw new CoolApi.SignIn();
                if (!mime.equals("application/octet-stream")
                        && !(video ? mime.startsWith("video/") : mime.equals("application/pdf")))
                    throw new Unsupported();
                try (InputStream in = c.getInputStream()) {
                    byte[] buf = new byte[32768];
                    byte[] prefix = new byte[12];
                    int count = 0;
                    long previous = System.nanoTime();
                    for (int n; (n = in.read(buf)) != -1; ) {
                        deadline(160);
                        if (n > limit - count) throw new CoolApi.TooLarge();
                        if (count < prefix.length) {
                            System.arraycopy(
                                    buf, 0, prefix, count, Math.min(n, prefix.length - count));
                            if (n + count >= prefix.length && !validHeader(prefix, video))
                                throw new Unsupported();
                        }
                        out.write(buf, 0, n);
                        count += n;
                        long now = System.nanoTime();
                        if (now - previous > 350_000_000L) {
                            progress.update(count, length);
                            previous = now;
                        }
                    }
                    if (count < prefix.length || length >= 0 && length != count)
                        throw new IOException();
                }
                check();
                return video;
            } finally {
                active = null;
                c.disconnect();
            }
        }
        throw new Unsupported();
    }
}
