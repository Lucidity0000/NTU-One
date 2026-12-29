package app.ntucool.companion;

import android.content.res.AssetManager;
import android.net.Uri;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/** App-private origin for resources in the signed APK. There is no network fallback. */
final class PlannerContent {
    static final String ORIGIN = "https://appassets.androidplatform.net";
    static final String HOME = ORIGIN + "/";
    private static final String POLICY = "default-src 'none'; script-src 'self'; "
            + "style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self'; "
            + "worker-src 'self'; manifest-src 'self'; base-uri 'none'; form-action 'none'; "
            + "frame-src 'none'; object-src 'none'; connect-src 'none'";
    private final AssetManager assets;

    PlannerContent(AssetManager assets) {
        this.assets = assets;
    }

    static boolean isLocal(Uri uri) {
        return "https".equals(uri.getScheme())
                && "appassets.androidplatform.net".equals(uri.getEncodedAuthority());
    }

    static boolean isPlanner(Uri uri) {
        return isLocal(uri) && "/".equals(uri.getEncodedPath()) && uri.getQuery() == null;
    }

    static boolean isExternal(Uri uri) {
        if ("mailto:ntucool@ntu.edu.tw".equals(uri.toString())) return true;
        if (!"https".equals(uri.getScheme())) return false;
        String host = uri.getEncodedAuthority();
        return "cool.ntu.edu.tw".equals(host) || "www.dlc.ntu.edu.tw".equals(host);
    }

    WebResourceResponse respond(WebResourceRequest request) {
        Uri uri = request.getUrl();
        if (!"GET".equals(request.getMethod()) || !isLocal(uri)) return missing();
        String path = uri.getEncodedPath();
        if ("/".equals(path)) path = "/index.html";
        if (path == null || !path.matches("/(?:assets/|covers/)?[A-Za-z0-9_.-]+")
                || path.contains("..")) return missing();
        String type = mimeType(path);
        if (type == null) return missing();
        try {
            InputStream stream = assets.open("planner" + path, AssetManager.ACCESS_STREAMING);
            Map<String, String> headers = new HashMap<>();
            headers.put("Content-Security-Policy", POLICY);
            headers.put("X-Content-Type-Options", "nosniff");
            headers.put("Referrer-Policy", "no-referrer");
            headers.put("Cache-Control", "no-store");
            String encoding = type.equals("image/png") || type.equals("font/woff2") ? null : "UTF-8";
            return new WebResourceResponse(type, encoding, 200, "OK", headers, stream);
        } catch (IOException e) {
            return missing();
        }
    }

    private static String mimeType(String path) {
        if ("/index.html".equals(path)) return "text/html";
        if (path.endsWith(".css")) return "text/css";
        if (path.endsWith(".js")) return "text/javascript";
        if (path.endsWith(".png")) return "image/png";
        if (path.endsWith(".svg")) return "image/svg+xml";
        if (path.endsWith(".woff2")) return "font/woff2";
        if (path.endsWith(".webmanifest")) return "application/manifest+json";
        if (path.endsWith(".txt")) return "text/plain";
        return null;
    }

    private static WebResourceResponse missing() {
        return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found",
                null, new ByteArrayInputStream(new byte[0]));
    }
}
