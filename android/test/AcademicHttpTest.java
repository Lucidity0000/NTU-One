package app.ntucool.companion;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import javax.net.ssl.HttpsURLConnection;

/**
 * Host-only. Every HTTPS URL in this JVM must match a prearranged response. Nothing here has a
 * socket, real cookie or an Android runtime dependency.
 */
public final class AcademicHttpTest {
    static final String ROOT = "https://if190.aca.ntu.edu.tw/graderanking/";
    static final String PROFILE = "https://portal.aca.ntu.edu.tw/eportfolio/basic-info";
    static final String REPORT =
            "<title>Grades</title><table><tr><th>GPA</th><td>3.80</td></tr></table>";
    static final ArrayDeque<Response> expected = new ArrayDeque<>();
    static int closed;
    static String session = "initial";

    static void require(boolean pass) {
        if (!pass) throw new AssertionError();
    }

    static final class Response extends HttpsURLConnection {
        final int status;
        final String target;
        final String body;

        Response(String address, int status, String target, String body) throws Exception {
            super(java.net.URI.create(address).toURL());
            this.status = status;
            this.target = target;
            this.body = body;
            expected.add(this);
        }

        @Override
        public String getCipherSuite() {
            throw new AssertionError();
        }

        @Override
        public Certificate[] getLocalCertificates() {
            throw new AssertionError();
        }

        @Override
        public Certificate[] getServerCertificates() {
            throw new AssertionError();
        }

        @Override
        public void connect() {
            throw new AssertionError();
        }

        @Override
        public boolean usingProxy() {
            return false;
        }

        @Override
        public void disconnect() {
            closed++;
        }

        @Override
        public String getHeaderField(String name) {
            if ("Location".equalsIgnoreCase(name)) return target;
            return null;
        }

        @Override
        public Map<String, List<String>> getHeaderFields() {
            if (status == 302 && target.equals("term"))
                return Collections.singletonMap("set-cookie", Collections.singletonList("updated"));
            return Collections.emptyMap();
        }

        @Override
        public int getResponseCode() {
            require(
                    "GET".equals(getRequestMethod())
                            && !getDoOutput()
                            && !getInstanceFollowRedirects());
            require(!getUseCaches() && getReadTimeout() > 0 && getConnectTimeout() > 0);
            require(
                    session.equals(getRequestProperty("Cookie"))
                            && getRequestProperty("Authorization") == null);
            require(
                    getRequestProperty("Accept-Language")
                            .startsWith(url.toString().equals(PROFILE) ? "en" : "zh-TW"));
            return status;
        }

        @Override
        public String getContentType() {
            return "text/html; charset=utf-8";
        }

        @Override
        public InputStream getInputStream() {
            require(status == 200);
            return new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8));
        }
    }

    public static void main(String[] args) throws Exception {
        URL.setURLStreamHandlerFactory(
                protocol -> {
                    if (!"https".equals(protocol) && !"http".equals(protocol)) return null;
                    return new URLStreamHandler() {
                        @Override
                        protected HttpsURLConnection openConnection(URL url) {
                            Response next = expected.remove();
                            require(next.getURL().toString().equals(url.toString()));
                            return next;
                        }
                    };
                });
        AcademicHttp transport =
                new AcademicHttp(
                        new AcademicHttp.Cookies() {
                            public String cookie(String url) {
                                require(url.equals(expected.getFirst().getURL().toString()));
                                return session;
                            }

                            public void save(String url, String value) {
                                require(url.equals(ROOT + "index") && value.equals("updated"));
                                session = value;
                            }
                        });
        new Response(ROOT + "index", 302, "term", null);
        new Response(ROOT + "term", 200, null, REPORT);
        AcademicHtml result = transport.read("grades", ROOT + "index", true);
        require(
                session.equals("updated")
                        && result.records.groups.get(0).rows.get(0).get(1).equals("3.80"));
        session = "profile";
        new Response(PROFILE, 200, null, "<dl><dt>Major</dt><dd>Biology</dd></dl>");
        require(
                transport
                        .read("portfolio", PROFILE, false)
                        .records
                        .groups
                        .get(0)
                        .rows
                        .get(0)
                        .get(1)
                        .equals("Biology"));
        session = "grades";
        for (String redirect :
                new String[] {
                    PROFILE,
                    "https://web2.cc.ntu.edu.tw/p/s/login2/p1.php",
                    "https://outside.invalid/",
                    "/graderanking/delete",
                    "//other.invalid/"
                }) {
            new Response(ROOT + "index", 302, redirect, null);
            require(transport.read("grades", ROOT + "index", true) == null && expected.isEmpty());
        }
        for (int code : new int[] {401, 403}) {
            new Response(ROOT + "index", code, null, null);
            require(transport.read("grades", ROOT + "index", true) == null);
        }
        new Response(ROOT + "index", 200, null, REPORT + " ".repeat(3000001));
        try {
            transport.read("grades", ROOT + "index", true);
            throw new AssertionError("Oversize");
        } catch (IOException ok) {
        }
        require(expected.isEmpty() && closed == 11);
        System.out.println(
                "PASS  native academic HTTPS client, session continuity, report parsing, redirect"
                    + " boundaries, authorization and size limits");
    }
}
