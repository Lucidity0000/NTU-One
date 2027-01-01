package app.ntucool.companion;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.ParcelFileDescriptor;
import android.os.Process;
import android.os.SystemClock;
import android.webkit.CookieManager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.net.ssl.HttpsURLConnection;

/**
 * Private pipe between the app's NTU session and planner. No session headers or passwords cross the
 * pipe.
 */
public final class CoolProvider extends ContentProvider {
    static final Uri ACTIVE = Uri.parse("content://app.ntucool.companion.cool/active");
    private final AtomicBoolean running = new AtomicBoolean();
    private static final java.util.concurrent.atomic.AtomicInteger generation =
            new java.util.concurrent.atomic.AtomicInteger();

    // The initial sign-in has no saved owner. A refresh must use an exact, private owner route.
    static Uri active(String expectedOwner) {
        if ("".equals(expectedOwner)) return ACTIVE;
        if (!CoolApi.validId(expectedOwner)) throw new IllegalArgumentException("Invalid owner");
        return Uri.withAppendedPath(ACTIVE, expectedOwner);
    }

    static Uri course(String owner, String cid) {
        if (!CoolApi.validId(owner) || !CoolApi.validId(cid)) throw new IllegalArgumentException();
        return active(owner).buildUpon().appendPath("course").appendPath(cid).build();
    }

    static Uri schedule(String owner, String cid) {
        if (!CoolApi.validId(owner) || !CoolApi.validId(cid)) throw new IllegalArgumentException();
        return active(owner).buildUpon().appendPath("dates").appendPath(cid).build();
    }

    private static String owner(Uri uri) {
        if (uri == null) return null;
        if (ACTIVE.equals(uri)) return "";
        List<String> parts = uri.getPathSegments();
        if (parts.size() != 2 && parts.size() != 4) return null;
        String id = parts.get(1);
        if (!CoolApi.validId(id)) return null;
        if (parts.size() == 2) return active(id).equals(uri) ? id : null;
        String cid = parts.get(3);
        return CoolApi.validId(cid)
                        && (course(id, cid).equals(uri) || schedule(id, cid).equals(uri))
                ? id
                : null;
    }

    static void endSession() {
        generation.incrementAndGet();
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public android.os.Bundle call(String method, String arg, android.os.Bundle extras) {
        if (Binder.getCallingUid() != Process.myUid()) return null;
        if ("clearCourseCache".equals(method) && getContext() != null)
            return CourseCache.clear(getContext().getCacheDir()) ? android.os.Bundle.EMPTY : null;
        if (HomeworkChannel.METHOD.equals(method)) return HomeworkChannel.accept(extras);
        return null;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (Binder.getCallingUid() != Process.myUid() || !"r".equals(mode))
            throw new FileNotFoundException();
        String expectedOwner = owner(uri);
        if (expectedOwner == null) throw new FileNotFoundException();
        String cid = uri.getPathSegments().size() == 4 ? uri.getLastPathSegment() : "";
        return openPipeHelper(
                uri,
                "application/json",
                null,
                null,
                (pipe, target, mime, options, args) -> {
                    try (OutputStream out = new ParcelFileDescriptor.AutoCloseOutputStream(pipe)) {
                        if (!running.compareAndSet(false, true)) {
                            out.write(error("busy"));
                            return;
                        }
                        try {
                            out.write(
                                    read(
                                            expectedOwner,
                                            cid,
                                            !cid.isEmpty()
                                                    && "dates"
                                                            .equals(uri.getPathSegments().get(2))));
                        } finally {
                            running.set(false);
                        }
                    } catch (IOException closed) {
                        /* The foreground request was discarded. */
                    }
                });
    }

    private byte[] error(String code) {
        return ("{\"error\":\"" + code + "\"}").getBytes(StandardCharsets.UTF_8);
    }

    private byte[] read(String expectedOwner, String onlyCourse, boolean dates) {
        try {
            final int started = generation.get();
            final long deadline = SystemClock.elapsedRealtime() + 100_000L;
            // This session stays inside :campus for the lifetime of the same-origin request.
            // Never read the SSO provider, forward a redirect or persist request headers.
            String session = CookieManager.getInstance().getCookie(CoolApi.ROOT);
            if (session == null || session.isEmpty()) return error("signin");
            CoolApi service =
                    new CoolApi(
                            new CoolApi.Transport() {
                                private void valid() throws IOException {
                                    if (generation.get() != started) throw new CoolApi.SignIn();
                                    if (Thread.currentThread().isInterrupted()
                                            || SystemClock.elapsedRealtime() > deadline)
                                        throw new IOException();
                                }

                                public CoolApi.Response get(String address) throws IOException {
                                    valid();
                                    return CoolProvider.this.get(address, session, deadline);
                                }

                                private boolean successfulPage;

                                private void verifySession(String accountId) throws IOException {
                                    valid();
                                    String active =
                                            CookieManager.getInstance().getCookie(CoolApi.ROOT);
                                    if (active == null || active.isEmpty())
                                        throw new CoolApi.SignIn();
                                    String profile =
                                            CoolProvider.this
                                                    .get(
                                                            CoolApi.ROOT + "users/self/profile",
                                                            active,
                                                            deadline)
                                                    .body
                                                    .trim();
                                    if (profile.startsWith("while(1);"))
                                        profile = profile.substring(9).trim();
                                    try {
                                        if (!accountId.equals(
                                                Board.str(new JSONObject(profile), "id")))
                                            throw new CoolApi.AccountChanged();
                                    } catch (JSONException bad) {
                                        throw new IOException();
                                    }
                                    valid();
                                }

                                public JSONArray renderedGrades(
                                        String cid, List<String> known, String accountId)
                                        throws IOException {
                                    if (!successfulPage
                                            || !cid.equals(onlyCourse)
                                            || !expectedOwner.equals(accountId))
                                        return new JSONArray();
                                    // The renderer shares WebView's live jar. Check it separately
                                    // on both sides of rendering, including after cookie rotation.
                                    verifySession(accountId);
                                    String html =
                                            CoolRenderedGrades.read(
                                                    getContext(),
                                                    cid,
                                                    accountId,
                                                    () ->
                                                            generation.get() == started
                                                                    && SystemClock.elapsedRealtime()
                                                                            < deadline);
                                    if (html.isEmpty()) return new JSONArray();
                                    verifySession(accountId);
                                    try {
                                        return CoolGradePage.parse(cid, accountId, html, known);
                                    } catch (JSONException | IllegalArgumentException bad) {
                                        throw new IOException();
                                    }
                                }

                                public JSONArray gradePage(
                                        String cid, List<String> known, String accountId)
                                        throws IOException {
                                    valid();
                                    if (!CoolApi.validId(cid)
                                            || !CoolApi.validId(accountId)
                                            || !expectedOwner.isEmpty()
                                                    && !expectedOwner.equals(accountId))
                                        throw new CoolApi.AccountChanged();
                                    String address = CampusUrls.COOL + "courses/" + cid + "/grades";
                                    for (int step = 0; step < 2; step++) {
                                        valid();
                                        HttpsURLConnection connection =
                                                (HttpsURLConnection)
                                                        new URL(address).openConnection();
                                        try {
                                            connection.setUseCaches(false);
                                            connection.setRequestMethod("GET");
                                            connection.setInstanceFollowRedirects(false);
                                            connection.setConnectTimeout(6500);
                                            connection.setReadTimeout(9000);
                                            connection.setRequestProperty("Accept", "text/html");
                                            connection.setRequestProperty("Cookie", session);
                                            int status = connection.getResponseCode();
                                            if (status == 429) throw new CoolApi.Busy();
                                            if (status == 401) throw new CoolApi.SignIn();
                                            // Follow one redirect to a canonical self grade page
                                            // only.
                                            if (step == 0 && status >= 300 && status < 400) {
                                                String location =
                                                        connection.getHeaderField("Location");
                                                String next =
                                                        location == null
                                                                ? ""
                                                                : new URL(
                                                                                connection.getURL(),
                                                                                location)
                                                                        .toString();
                                                if (!address.equals(next)
                                                        && GradeRefresh.page(
                                                                cid, accountId, next)) {
                                                    address = next;
                                                    continue;
                                                }
                                            }
                                            String type = connection.getContentType();
                                            if (status != 200
                                                    || type == null
                                                    || !type.toLowerCase(Locale.ROOT)
                                                            .contains("text/html")
                                                    || connection.getContentLengthLong()
                                                            > CoolGradePage.LIMIT)
                                                return new JSONArray();
                                            String html =
                                                    Board.text(
                                                            connection.getInputStream(),
                                                            CoolGradePage.LIMIT);
                                            valid();
                                            if (cid.equals(onlyCourse)) successfulPage = true;
                                            return CoolGradePage.parse(cid, accountId, html, known);
                                        } catch (JSONException
                                                | IllegalArgumentException malformed) {
                                            throw new IOException();
                                        } finally {
                                            connection.disconnect();
                                        }
                                    }
                                    return new JSONArray();
                                }
                            },
                            Board.now().toLocalDate());
            JSONObject result =
                    dates
                            ? service.readSchedule(expectedOwner, onlyCourse)
                            : onlyCourse.isEmpty()
                                    ? service.read(expectedOwner)
                                    : service.readCourse(expectedOwner, onlyCourse);
            if (generation.get() != started) return error("signin");
            byte[] bytes = result.toString().getBytes(StandardCharsets.UTF_8);
            return bytes.length > CoolApi.LIMIT ? error("size") : bytes;
        } catch (CoolApi.AccountChanged e) {
            return error("account");
        } catch (CoolApi.SignIn e) {
            return error("signin");
        } catch (CoolApi.Denied | JSONException e) {
            return error("denied");
        } catch (CoolApi.Busy e) {
            return error("busy");
        } catch (CoolApi.TooLarge e) {
            return error("size");
        } catch (IOException e) {
            return error("offline");
        } catch (RuntimeException | LinkageError e) {
            return error("engine");
        }
    }

    private CoolApi.Response get(String address, String session, long deadline) throws IOException {
        if (!address.startsWith(CoolApi.ROOT) || !CampusUrls.allowed(address))
            throw new CoolApi.Denied();
        if (SystemClock.elapsedRealtime() > deadline) throw new IOException();
        HttpsURLConnection c = (HttpsURLConnection) new URL(address).openConnection();
        try {
            c.setConnectTimeout(10000);
            c.setReadTimeout(14000);
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setRequestMethod("GET");
            c.setRequestProperty("Accept", "application/json+canvas-string-ids, application/json");
            c.setRequestProperty("Cookie", session);
            int status = c.getResponseCode();
            if (status == 401 || status >= 300 && status < 400) throw new CoolApi.SignIn();
            if (status == 429) throw new CoolApi.Busy();
            if (status >= 400 && status < 500) throw new CoolApi.Denied(status);
            if (status != 200) throw new IOException();
            if (c.getContentLengthLong() > CoolApi.LIMIT) throw new CoolApi.TooLarge();
            String type = c.getContentType();
            if (type == null || !type.toLowerCase(Locale.ROOT).contains("json"))
                throw new CoolApi.SignIn();
            return new CoolApi.Response(
                    Board.text(c.getInputStream(), CoolApi.LIMIT), c.getHeaderField("Link"));
        } finally {
            c.disconnect();
        }
    }

    @Override
    public String getType(Uri u) {
        return Binder.getCallingUid() == Process.myUid() && owner(u) != null
                ? "application/json"
                : null;
    }

    @Override
    public Cursor query(Uri u, String[] p, String s, String[] args, String order) {
        return null;
    }

    @Override
    public Uri insert(Uri u, ContentValues v) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri u, String s, String[] args) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri u, ContentValues v, String s, String[] args) {
        throw new UnsupportedOperationException();
    }
}
