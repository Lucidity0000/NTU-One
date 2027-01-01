package app.ntucool.companion;

import static app.ntucool.companion.WebmailSnapshot.*;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.webkit.WebView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Runs entirely inside :campus. The only navigations come from displayed mailbox links. Opening an
 * individual message requires a separate user request.
 */
final class WebmailSync {
    private final CampusActivity a;
    private final WebmailService service;
    private final Context context;
    private final int provider;
    private final String challenge, expected, uid;
    private final String part, filename;
    private final boolean official, signIn;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<String, JSONObject> directory = new LinkedHashMap<>();
    private final Set<String> collected = new HashSet<>();
    private final Set<String> followed = new HashSet<>();
    private String source, folder;
    private boolean stopped, partial, previewing;
    private int epoch, navigations, verifiedPage;

    WebmailSync(CampusActivity activity, int provider) {
        this(activity, null, provider, activity.getIntent().getExtras());
    }

    WebmailSync(WebmailService service, int provider, Bundle request) {
        this(null, service, provider, request);
    }

    private WebmailSync(
            CampusActivity activity, WebmailService service, int provider, Bundle request) {
        a = activity;
        this.service = service;
        context = service != null ? service : activity;
        this.provider = provider;
        official = activity != null && "selected".equals(request.getString("serverFolder"));
        signIn = activity != null && !official;
        challenge = request.getString("mailChallenge");
        expected = request.getString("mailBinding");
        folder = request.getString("mailFolder", "");
        uid = request.getString("mailUid", "");
        part = request.getString("mailPart");
        filename = request.getString("mailName");
    }

    boolean cancel() {
        if (stopped) return false;
        finish(CANCELLED);
        return true;
    }

    void end(int status) {
        finish(status == TIMEOUT && !collected.isEmpty() ? PARTIAL : status);
    }

    void navigating() {
        ++epoch;
        if (previewing) finish(DENIED);
    }

    private void finish(int status) {
        if (stopped) return;
        stopped = true;
        ui.removeCallbacksAndMessages(null);
        if (official) {
            if (status != COMPLETE && !a.isFinishing() && !a.isDestroyed())
                a.toast(
                        status == ACCOUNT
                                ? a.t("Check your Webmail account.", "請確認網頁信箱帳號。")
                                : a.t("Choose this folder in NTU Webmail.", "請在臺大網頁信箱選取此資料夾。"));
            return;
        }
        if (signIn) {
            a.webmailDone(status);
            return;
        }
        if (status != FILE) service.send(status, null);
        service.finished(this);
    }

    void open(WebView view, String url) {
        if (stopped || previewing) return;
        if (expected == null
                || expected.length() != 64
                || uid == null
                || folder == null
                || part != null
                        && (service == null
                                || uid.isEmpty()
                                || !WebmailMessage.validPart(part)
                                || filename == null
                                || filename.isEmpty()
                                || filename.length() > 140)
                || (official && !validFolder(folder))
                || (!uid.isEmpty() && (!validFolder(folder) || !validUid(uid)))) {
            finish(DENIED);
            return;
        }
        if (!"wmail1.cc.ntu.edu.tw".equals(CampusUrls.host(url))) return;
        String path = Uri.parse(url).getEncodedPath();
        if (path == null || !path.startsWith(provider == 0 ? "/rc/" : "/imp/")) return;
        if (source == null)
            try (InputStream in = context.getAssets().open("webmail-sync.js")) {
                source = Board.text(in, 24000);
            } catch (Exception e) {
                finish(DENIED);
                return;
            }
        int run = ++epoch;
        ui.post(() -> read(view, url, run, 0));
    }

    private boolean valid(WebView v, String url, int run) {
        return run == epoch
                && !stopped
                && (service != null ? service.active(this, v) : a.active(v))
                && url.equals(v.getUrl())
                && v.getCertificate() != null;
    }

    private void read(WebView v, String url, int run, int round) {
        if (!valid(v, url, run)) return;
        if (a != null && (!a.hasWindowFocus() || !v.isShown() || a.dialog != null)) {
            if (round < 35) ui.postDelayed(() -> read(v, url, run, round + 1), 300);
            else finish(CANCELLED);
            return;
        }
        try {
            // Check the owner before disclosing a private folder name or requested UID.
            boolean identify = signIn || verifiedPage != run && !folder.isEmpty();
            String config =
                    new JSONObject()
                            .put("provider", provider)
                            .put("identify", identify)
                            .put("signIn", signIn)
                            .put("folder", identify ? "" : folder)
                            .put("uid", identify ? "" : uid)
                            .put("part", identify || part == null ? "" : part)
                            .toString()
                            .replace("\u2028", "\\u2028")
                            .replace("\u2029", "\\u2029");
            v.evaluateJavascript(
                    "(" + source + "\n)(" + config + ")",
                    payload -> {
                        if (!valid(v, url, run)) return;
                        try {
                            if (payload == null || payload.length() > MAX_CHARS)
                                throw new IllegalArgumentException();
                            JSONObject response = new JSONObject(payload);
                            String status = response.optString("status");
                            if ("unsupported".equals(status)) {
                                finish(DENIED);
                                return;
                            }
                            if ("login".equals(status)) {
                                if (service != null) finish(SIGN_IN);
                                else if (signIn) a.webmailForm(v, url);
                                return;
                            }
                            if ("identity".equals(status) || "wait".equals(status)) {
                                if (round < 18)
                                    ui.postDelayed(
                                            () -> read(v, url, run, round + 1),
                                            round == 0 ? 100 : 380);
                                else if (!uid.isEmpty()
                                        || directory.isEmpty()
                                        || "identity".equals(status)) finish(DENIED);
                                else skip(v);
                                return;
                            }
                            if (!expected.equals(binding(challenge, response.optString("owner")))) {
                                finish(ACCOUNT);
                                return;
                            }
                            if (identify) {
                                if (!"verified".equals(status)) {
                                    finish(DENIED);
                                    return;
                                }
                                if (signIn) {
                                    finish(COMPLETE);
                                    return;
                                }
                                verifiedPage = run;
                                read(v, url, run, 0);
                                return;
                            }
                            if ("message".equals(status)
                                    && !uid.isEmpty()
                                    && uid.equals(response.optString("uid"))
                                    && folder.equals(response.optString("folder"))) {
                                if (official) {
                                    finish(COMPLETE);
                                    return;
                                }
                                WebmailMessage message = new WebmailMessage(response);
                                if (part != null) {
                                    WebmailMessage.File file = message.get(part);
                                    String source = response.optString("download");
                                    if (file == null
                                            || !filename.equals(file.name)
                                            || !WebmailMessage.download(
                                                    provider, source, folder, uid, part))
                                        throw new IllegalArgumentException();
                                    previewing = true;
                                    service.preview(this, v, source, file.name);
                                    return;
                                }
                                send(MESSAGE, message.snapshot());
                                finish(COMPLETE);
                                return;
                            }
                            if ("missing".equals(status)) {
                                if (uid.isEmpty()) skip(v);
                                else finish(MISSING);
                                return;
                            }
                            if ("navigate".equals(status)) {
                                jump(v, response.optString("next"));
                                return;
                            }
                            if (!"folder".equals(status) || !uid.isEmpty())
                                throw new IllegalArgumentException();
                            if (official) {
                                finish(
                                        folder.equals(response.optString("current"))
                                                ? COMPLETE
                                                : DENIED);
                                return;
                            }
                            if (round < 2
                                    && !response.optBoolean("empty")
                                    && response.getJSONArray("rows").length() == 0) {
                                ui.postDelayed(() -> read(v, url, run, round + 1), 250);
                                return;
                            }
                            if (directory.isEmpty()) {
                                JSONArray items = response.getJSONArray("folders");
                                if (items.length() == 0 || items.length() > MAX_FOLDERS)
                                    throw new IllegalArgumentException();
                                for (int i = 0; i < items.length(); i++) {
                                    JSONObject entry = items.getJSONObject(i);
                                    String id = entry.getString("id");
                                    if (!validFolder(id) || directory.put(id, entry) != null)
                                        throw new IllegalArgumentException();
                                }
                                partial = response.optBoolean("partial");
                            }
                            String current = response.getString("current");
                            if (!folder.isEmpty() && !folder.equals(current))
                                throw new IllegalArgumentException();
                            JSONObject meta = directory.get(current);
                            if (meta == null || !collected.add(current))
                                throw new IllegalArgumentException();
                            JSONObject data =
                                    new JSONObject()
                                            .put("id", current)
                                            .put("kind", meta.getString("kind"))
                                            .put("name", meta.getString("name"))
                                            .put("more", response.optBoolean("more"))
                                            .put("rows", response.getJSONArray("rows"));
                            new WebmailSnapshot(data);
                            send(FOLDER, data);
                            next(v);
                        } catch (Exception e) {
                            finish(DENIED);
                        }
                    });
        } catch (Exception e) {
            finish(DENIED);
        }
    }

    private void send(int status, JSONObject data) {
        Bundle bundle = new Bundle();
        bundle.putString("snapshot", data.toString());
        service.send(status, bundle);
    }

    private void skip(WebView v) {
        if (folder.isEmpty() || !directory.containsKey(folder)) {
            finish(PARTIAL);
            return;
        }
        partial = true;
        collected.add(folder);
        next(v);
    }

    private void next(WebView v) {
        for (String id : directory.keySet())
            if (!collected.contains(id)) {
                folder = id;
                String url = v.getUrl();
                int token = ++epoch;
                ui.post(() -> read(v, url, token, 0));
                return;
            }
        finish(partial ? PARTIAL : COMPLETE);
    }

    private void jump(WebView view, String url) {
        if (++navigations > MAX_FOLDERS + 3 || !trustedLink(url) || !followed.add(url)) {
            finish(DENIED);
            return;
        }
        if (official) {
            // If the native reader was showing a message, follow its verified link too.
            if (uid.isEmpty()
                    || Uri.parse(url).getQueryParameter(provider == 0 ? "_uid" : "index") != null)
                finish(COMPLETE);
        }
        if (service != null) service.followingLink();
        ++epoch;
        view.loadUrl(url);
    }

    private boolean trustedLink(String url) {
        if (url.length() > 2400 || !"wmail1.cc.ntu.edu.tw".equals(CampusUrls.host(url)))
            return false;
        Uri u = Uri.parse(url);
        if (u.getFragment() != null) return false;
        boolean student = provider == 0;
        String path = u.getEncodedPath();
        if (path == null
                || !(student
                        ? path.matches("/rc/(index\\.php)?")
                        : path.matches("/imp/(mailbox|index|message)\\.php"))) return false;
        boolean reading = false;
        for (String k : u.getQueryParameterNames()) {
            if (u.getQueryParameters(k).size() != 1) return false;
            if (student) {
                if (!k.matches("_task|_mbox|_action|_uid")) return false;
                if ("_uid".equals(k)) reading = true;
            } else {
                if (!k.matches("mailbox|mbox|page|index")) return false;
                if ("index".equals(k)) reading = true;
            }
        }
        if (student) {
            if (!"mail".equals(u.getQueryParameter("_task"))
                    || !folder.equals(u.getQueryParameter("_mbox"))) return false;
            String action = u.getQueryParameter("_action");
            if (!reading) return action == null || "list".equals(action);
            return "show".equals(action)
                    && !uid.isEmpty()
                    && uid.equals(u.getQueryParameter("_uid"));
        }
        String id = u.getQueryParameter("mailbox");
        if ((id == null) == (u.getQueryParameter("mbox") == null)) return false;
        String page = u.getQueryParameter("page");
        if (page != null && !page.matches("[1-9][0-9]{0,6}")) return false;
        if (id == null) id = u.getQueryParameter("mbox");
        if (!folder.equals(id)) return false;
        if (reading)
            return !uid.isEmpty()
                    && uid.equals(u.getQueryParameter("index"))
                    && path.endsWith("/message.php");
        return !path.endsWith("/message.php");
    }
}
