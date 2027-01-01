package app.ntucool.companion;

import static app.ntucool.companion.Design.*;
import static app.ntucool.companion.WebmailSnapshot.*;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ResultReceiver;
import android.view.Gravity;
import android.webkit.WebView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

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
    private final int provider;
    private final String challenge, expected, uid;
    private final String part, filename;
    private final boolean official;
    private final ResultReceiver receiver;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<String, JSONObject> directory = new LinkedHashMap<>();
    private final Set<String> collected = new HashSet<>();
    private final Set<String> followed = new HashSet<>();
    private final Runnable timeout = () -> finish(PARTIAL);
    private String source, folder;
    private boolean stopped, partial, previewing;
    private int epoch, navigations, verifiedPage;
    private LinearLayout curtain;
    private TextView progress;

    @SuppressWarnings("deprecation")
    WebmailSync(CampusActivity activity, int provider) {
        a = activity;
        this.provider = provider;
        Intent intent = a.getIntent();
        official = "selected".equals(intent.getStringExtra("serverFolder"));
        challenge = intent.getStringExtra("mailChallenge");
        expected = intent.getStringExtra("mailBinding");
        receiver = intent.getParcelableExtra("mailReceiver");
        folder = intent.getStringExtra("mailFolder");
        uid = intent.getStringExtra("mailUid");
        part = intent.getStringExtra("mailPart");
        filename = intent.getStringExtra("mailName");
    }

    boolean cancel() {
        if (stopped) return false;
        finish(CANCELLED);
        return true;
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
        if (receiver != null) receiver.send(status, null);
        if (!a.isFinishing() && !a.isDestroyed()) a.webmailDone();
    }

    private void progress() {
        if (curtain == null) {
            ui.postDelayed(timeout, 75000);
            curtain =
                    a.place(a.shell, a.pad(a.column(), 28, 22), MATCH, MATCH, Gravity.CENTER, 0, 0);
            curtain.setBackgroundColor(WHITE);
            curtain.setClickable(true);
            curtain.setGravity(Gravity.CENTER);
            a.add(curtain, new ProgressBar(a), 36, 36);
            a.space(curtain, 18);
            a.fit(
                    curtain,
                    a.title(
                            part != null
                                    ? a.t("Opening attachment", "正在開啟附件")
                                    : uid.isEmpty()
                                            ? a.t("Syncing NTU folders", "正在同步臺大信件匣")
                                            : a.t("Opening message", "正在開啟郵件"),
                            20));
            a.space(curtain, 10);
            progress = a.fit(curtain, a.note(""));
            a.space(curtain, 22);
            a.fit(curtain, a.linkButton(a.t("Cancel", "取消"), this::cancel));
        }
        progress.setText(
                uid.isEmpty()
                        ? collected.size() + " / " + directory.size()
                        : "wmail1.cc.ntu.edu.tw");
    }

    void open(WebView view, String url) {
        if (stopped || previewing) return;
        if ((!official && receiver == null)
                || expected == null
                || expected.length() != 64
                || uid == null
                || folder == null
                || part != null
                        && (official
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
            try (InputStream in = a.getAssets().open("webmail-sync.js")) {
                source = Board.text(in, 24000);
            } catch (Exception e) {
                finish(DENIED);
                return;
            }
        int run = ++epoch;
        ui.postDelayed(() -> read(view, url, run, 0), 150);
    }

    private boolean valid(WebView v, String url, int run) {
        return run == epoch
                && !stopped
                && a.active(v)
                && url.equals(v.getUrl())
                && v.getCertificate() != null;
    }

    private void read(WebView v, String url, int run, int round) {
        if (!valid(v, url, run)) return;
        if (!a.hasWindowFocus() || !v.isShown() || a.dialog != null) {
            if (round < 35) ui.postDelayed(() -> read(v, url, run, round + 1), 300);
            else finish(CANCELLED);
            return;
        }
        try {
            // Check the owner before disclosing a private folder name or requested UID.
            boolean identify = verifiedPage != run && !folder.isEmpty();
            String config =
                    new JSONObject()
                            .put("provider", provider)
                            .put("identify", identify)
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
                                if (curtain != null) finish(PARTIAL);
                                return;
                            }
                            if ("identity".equals(status) || "wait".equals(status)) {
                                if (round < 10)
                                    ui.postDelayed(() -> read(v, url, run, round + 1), 380);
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
                                    progress();
                                    previewing = true;
                                    ui.removeCallbacks(timeout);
                                    a.previewMailPart(
                                            v,
                                            source,
                                            file.name,
                                            ok -> finish(ok ? COMPLETE : DENIED));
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
                            if (round < 2 && response.getJSONArray("rows").length() == 0) {
                                ui.postDelayed(() -> read(v, url, run, round + 1), 400);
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
        receiver.send(status, bundle);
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
                progress();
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
        } else progress();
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
