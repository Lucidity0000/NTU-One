package app.ntucool.companion;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;

/**
 * Fetch one registered report using its own NTU session. No password or sign-in redirect is handled
 * here. The university manages SSO in a separate, foreground authentication step.
 */
final class AcademicHttp {
    private static final Pattern CHARSET =
            Pattern.compile("charset=[ \"']*([a-zA-Z0-9_-]+)", Pattern.CASE_INSENSITIVE);

    interface Cookies {
        String cookie(String url);

        void save(String url, String value);
    }

    private final Cookies cookies;
    private volatile HttpsURLConnection pending;
    private volatile boolean stopped;

    AcademicHttp(Cookies cookies) {
        this.cookies = cookies;
    }

    void cancel() {
        stopped = true;
        HttpsURLConnection conn = pending;
        if (conn != null) new Thread(conn::disconnect, "cancel-academic-read").start();
    }

    static String decode(byte[] bytes, String type) {
        Matcher m =
                CHARSET.matcher(
                        type
                                + " "
                                + new String(
                                        bytes,
                                        0,
                                        Math.min(bytes.length, 1500),
                                        StandardCharsets.ISO_8859_1));
        Charset charset = StandardCharsets.UTF_8;
        if (m.find()) {
            String name = m.group(1);
            if (name.equalsIgnoreCase("big5")
                    || name.equalsIgnoreCase("big5-hkscs")
                    || name.equalsIgnoreCase("ms950"))
                try {
                    charset = Charset.forName(name);
                } catch (IllegalArgumentException ignored) {
                }
        }
        return new String(bytes, charset);
    }

    AcademicHtml read(String kind, String url, boolean chinese) throws Exception {
        for (int hop = 0; hop < 4 && !stopped; hop++) {
            if (!AcademicHtml.safe(kind, url)) return null;
            String session = cookies.cookie(url);
            if (session == null || session.isEmpty()) return null;
            URI current = URI.create(url);
            HttpsURLConnection request = (HttpsURLConnection) current.toURL().openConnection();
            pending = request;
            try {
                if (stopped) return null;
                request.setConnectTimeout(10000);
                request.setReadTimeout(12500);
                request.setUseCaches(false);
                request.setInstanceFollowRedirects(false);
                request.setRequestMethod("GET");
                request.setRequestProperty("Accept", "text/html,application/xhtml+xml");
                request.setRequestProperty(
                        "Accept-Language", chinese ? "zh-TW,en;q=0.7" : "en,zh-TW;q=0.8");
                request.setRequestProperty("Cookie", session);
                int code = request.getResponseCode();
                if (stopped) return null;
                for (Map.Entry<String, List<String>> h : request.getHeaderFields().entrySet()) {
                    if ("Set-Cookie".equalsIgnoreCase(h.getKey()))
                        for (String value : h.getValue()) cookies.save(url, value);
                }
                if (code >= 300 && code < 400) {
                    String redirect = request.getHeaderField("Location");
                    if (redirect == null) return null;
                    url = current.resolve(redirect).toString();
                    continue;
                }
                if (code == 401 || code == 403) return null;
                if (code != 200) throw new IOException();
                String type = request.getContentType();
                if (type == null || !type.toLowerCase(java.util.Locale.ROOT).contains("html"))
                    return null;
                try (InputStream in = request.getInputStream();
                        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                    byte[] chunk = new byte[8192];
                    int n;
                    while ((n = in.read(chunk)) != -1) {
                        if (stopped || out.size() + n > 3000000) throw new IOException();
                        out.write(chunk, 0, n);
                    }
                    return AcademicHtml.parse(kind, url, decode(out.toByteArray(), type));
                }
            } finally {
                request.disconnect();
                pending = null;
            }
        }
        return null;
    }
}
