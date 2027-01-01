package app.ntucool.companion;

import static app.ntucool.companion.Board.str;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

import java.io.IOException;
import java.net.URI;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One verified student's assignment. Only the explicit submit operation can write to COOL. */
final class Homework {
    private static final Pattern LINK =
            Pattern.compile(
                    "^https://cool[.]ntu[.]edu[.]tw/courses/([1-9][0-9]{0,15})/assignments/([1-9][0-9]{0,15})/?$");
    private static final String HISTORY = "submissions/self?include%5B%5D=submission_history";

    enum Mode {
        FILES("online_upload"),
        TEXT("online_text_entry"),
        URL("online_url");
        final String wire;

        Mode(String wire) {
            this.wire = wire;
        }
    }

    enum Reason {
        CLOSED,
        ATTEMPTS,
        EXCUSED,
        SPECIAL,
        UNAVAILABLE,
        READY
    }

    interface Writer extends CoolApi.Transport {
        String upload(String path, WorkFile file, CourseTransfer.Progress progress)
                throws IOException, JSONException;

        JSONObject submit(String path, Draft draft, List<String> ids, Runnable starting)
                throws IOException, JSONException;
    }

    // Never retry a write. A lost response may mean that the attempt already counted.
    static final class Unconfirmed extends IOException {
        Unconfirmed(Exception cause) {
            super(cause);
        }
    }

    static final class Changed extends IOException {}

    static final class Invalid extends IOException {}

    static String taskId(JSONObject task, String course) {
        Matcher m = LINK.matcher(str(task, "url"));
        if (!m.matches() || !course.equals(m.group(1))) return "";
        return m.group(2);
    }

    static String root(String course, String assignment) {
        if (!CoolApi.validId(course) || !CoolApi.validId(assignment))
            throw new IllegalArgumentException();
        return "courses/" + course + "/assignments/" + assignment;
    }

    static final class Draft {
        final Mode mode;
        final List<WorkFile> files;
        final String answer;

        Draft(Mode mode, Collection<WorkFile> files, String answer) {
            this.mode = mode;
            this.files = Collections.unmodifiableList(new ArrayList<>(files));
            this.answer = answer == null ? "" : answer.trim();
        }

        String html() {
            return "<p>"
                    + answer.replace("&", "&amp;")
                            .replace("<", "&lt;")
                            .replace(">", "&gt;")
                            .replace("\r\n", "\n")
                            .replace('\r', '\n')
                            .replace("\n", "<br>")
                    + "</p>";
        }

        int bytes() {
            int size = 0;
            for (WorkFile f : files) size += f.size;
            return size;
        }

        boolean valid(Page page) {
            if (!page.modes.contains(mode) || page.reason() != Reason.READY) return false;
            if (mode == Mode.FILES) {
                if (files.isEmpty() || files.size() > WorkFile.MAX_FILES || !answer.isEmpty())
                    return false;
                Set<String> names = new HashSet<>();
                for (WorkFile f : files) {
                    if (!page.accepts(f.name) || !names.add(f.name.toLowerCase(Locale.ROOT)))
                        return false;
                }
                return bytes() <= WorkFile.TOTAL;
            }
            if (!files.isEmpty() || answer.isEmpty() || answer.indexOf('\0') >= 0) return false;
            if (mode == Mode.TEXT) return answer.length() <= 50000;
            if (answer.length() > 2048 || answer.matches("(?s).*[\\p{Cc}\\p{Cf}].*")) return false;
            try {
                URI uri = URI.create(answer);
                return ("https".equalsIgnoreCase(uri.getScheme())
                                || "http".equalsIgnoreCase(uri.getScheme()))
                        && uri.getHost() != null
                        && uri.getRawUserInfo() == null
                        && uri.getPort() != 0
                        && uri.getPort() <= 65535;
            } catch (IllegalArgumentException invalid) {
                return false;
            }
        }
    }

    static final class Attempt {
        final int number;
        final String type, id, state, answer;
        final Instant when;
        final boolean late;
        final List<CourseApi.Entry> files = new ArrayList<>();

        Attempt(JSONObject json) {
            this(json, null);
        }

        Attempt(JSONObject json, String displayedAnswer) {
            number = Math.max(0, json.optInt("attempt", 0));
            state = str(json, "workflow_state");
            type = str(json, "submission_type");
            id = str(json, "id");
            when = instant(json, "submitted_at");
            late = json.optBoolean("late");
            if (displayedAnswer != null) answer = displayedAnswer;
            else if (Mode.TEXT.wire.equals(type) && str(json, "body").length() <= 320000) {
                Document doc = Jsoup.parseBodyFragment(str(json, "body"));
                doc.select("script,style,noscript,template,form,iframe,object,embed,[hidden]")
                        .remove();
                answer = CourseApi.visible(doc, 50000);
            } else if (Mode.URL.wire.equals(type)) answer = clean(str(json, "url"), 2048);
            else answer = "";
        }

        boolean submitted() {
            return number > 0
                    && when != null
                    && (state.equals("submitted")
                            || state.equals("graded")
                            || state.equals("pending_review"));
        }

        Set<String> ids() {
            Set<String> ids = new HashSet<>();
            for (CourseApi.Entry item : files) ids.add(item.id);
            return ids;
        }
    }

    static final class Page {
        final String course, id, owner, title, group, version;
        final Set<Mode> modes = new LinkedHashSet<>();
        final Set<String> extensions = new LinkedHashSet<>();
        final List<Attempt> previous = new ArrayList<>();
        final CourseApi.Result instructions;
        final Instant due, unlock, lock;
        final boolean excused, closed, special, permitted, recordUnavailable;
        final int limit;
        final Attempt current;
        boolean historyUnavailable;

        Page(
                String course,
                String id,
                String owner,
                JSONObject data,
                JSONObject sub,
                Attempt current,
                CourseApi.Result instructions)
                throws IOException {
            this.course = course;
            this.id = id;
            this.owner = owner;
            this.current = current;
            this.instructions = instructions;
            title = clean(str(data, "name"), 500);
            if (title.isEmpty()) throw new CoolApi.Denied();
            group = str(data, "group_category_id");
            version = str(data, "updated_at");
            due = instant(data, "due_at");
            unlock = instant(data, "unlock_at");
            lock = instant(data, "lock_at");
            recordUnavailable = sub == null;
            excused = sub != null && sub.optBoolean("excused");
            int allowed = data.optInt("allowed_attempts", -1);
            int extra = sub == null ? 0 : Math.max(0, sub.optInt("extra_attempts", 0));
            limit = allowed < 0 ? -1 : allowed + extra;
            closed =
                    CourseApi.locked(data)
                            || data.optBoolean("in_closed_grading_period")
                            || !data.isNull("unlock_at") && unlock == null
                            || !data.isNull("lock_at") && lock == null;
            permitted = !recordUnavailable && data.optBoolean("can_submit", true);
            special =
                    data.optBoolean("turnitin_enabled")
                            || data.optBoolean("vericite_enabled")
                            || data.optBoolean("require_lockdown_browser")
                            || data.optBoolean("requires_pledge")
                            || !data.isNull("quiz_id")
                            || !data.isNull("external_tool_tag_attributes")
                            || !data.isNull("turnitin_pledge")
                            || data.optBoolean("has_sub_assignments");
            JSONArray types = data.optJSONArray("submission_types");
            if (types != null)
                for (int i = 0; i < types.length(); i++) {
                    for (Mode m : Mode.values())
                        if (m.wire.equals(types.optString(i))) modes.add(m);
                }
            JSONArray allowedTypes = data.optJSONArray("allowed_extensions");
            if (!data.isNull("allowed_extensions") && allowedTypes == null)
                modes.remove(Mode.FILES);
            if (allowedTypes != null)
                for (int i = 0; i < allowedTypes.length(); i++) {
                    String ext =
                            allowedTypes
                                    .optString(i, "")
                                    .trim()
                                    .toLowerCase(Locale.ROOT)
                                    .replaceFirst("^[.]", "");
                    if (ext.matches("[a-z0-9][a-z0-9_.+-]{0,29}")) extensions.add(ext);
                    else if (!ext.isEmpty()) modes.remove(Mode.FILES);
                }
        }

        boolean accepts(String name) {
            if (!WorkFile.validName(name)) return false;
            if (extensions.isEmpty()) return true;
            for (String ext : extensions)
                if (name.toLowerCase(Locale.ROOT).endsWith("." + ext)) return true;
            return false;
        }

        Reason reason() {
            Instant now = Instant.now();
            if (excused) return Reason.EXCUSED;
            if (closed
                    || unlock != null && now.isBefore(unlock)
                    || lock != null && !now.isBefore(lock)) return Reason.CLOSED;
            if (special || modes.isEmpty()) return Reason.SPECIAL;
            if (limit >= 0 && current.number >= limit) return Reason.ATTEMPTS;
            if (!permitted
                    || !current.submitted() && !"unsubmitted".equals(current.state)
                    || current.number > 0 && !current.submitted()) return Reason.UNAVAILABLE;
            return Reason.READY;
        }

        boolean matches(Page prior) {
            return id.equals(prior.id)
                    && course.equals(prior.course)
                    && owner.equals(prior.owner)
                    && title.equals(prior.title)
                    && version.equals(prior.version)
                    && group.equals(prior.group)
                    && limit == prior.limit
                    && modes.equals(prior.modes)
                    && extensions.equals(prior.extensions)
                    && java.util.Objects.equals(due, prior.due)
                    && java.util.Objects.equals(lock, prior.lock)
                    && current.number == prior.current.number
                    && current.id.equals(prior.current.id)
                    && java.util.Objects.equals(current.when, prior.current.when)
                    && current.ids().equals(prior.current.ids());
        }
    }

    private static Instant instant(JSONObject json, String key) {
        try {
            return Instant.parse(str(json, key));
        } catch (DateTimeException invalid) {
            return null;
        }
    }

    private static String clean(String value, int limit) {
        if (value.length() > limit) value = value.substring(0, limit);
        return value.replaceAll("[\\p{Cc}\\p{Cf}]+", " ").trim();
    }

    private final String course, owner, id, path;
    private final CourseApi api;
    private final CoolApi.Transport transport;

    Homework(String course, String owner, String id, boolean zh, CoolApi.Transport transport) {
        if (!CoolApi.validId(owner)) throw new IllegalArgumentException();
        path = root(course, id);
        this.course = course;
        this.owner = owner;
        this.id = id;
        this.transport = transport;
        api = new CourseApi(course, owner, zh, transport);
    }

    private JSONObject get(String optional, String base) throws IOException, JSONException {
        try {
            return new JSONObject(api.request(path + optional));
        } catch (CoolApi.Denied denied) {
            if (!denied.invalidQuery) throw denied;
            return new JSONObject(api.request(path + base));
        }
    }

    private boolean belongs(JSONObject sub) {
        return owner.equals(str(sub, "user_id"))
                && id.equals(str(sub, "assignment_id"))
                && (!sub.has("course_id") || course.equals(str(sub, "course_id")));
    }

    private Attempt attempt(JSONObject sub) throws IOException {
        if (!belongs(sub)) throw new CoolApi.AccountChanged();
        Attempt result = new Attempt(sub);
        JSONArray files = sub.optJSONArray("attachments");
        if (result.submitted() && files != null) {
            if (files.length() > 100) throw new CoolApi.TooLarge();
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < files.length(); i++) {
                JSONObject raw = files.optJSONObject(i);
                String fid = str(raw, "id");
                if (!CoolApi.validId(fid) || !seen.add(fid)) throw new CoolApi.Denied();
                CourseApi.Entry entry = api.file(raw, fid);
                entry.assignment = id;
                entry.attempt = result.number;
                result.files.add(entry);
            }
        }
        return result;
    }

    private JSONObject ownSubmission() throws IOException, JSONException {
        JSONObject sub = get("/" + HISTORY, "/submissions/self");
        if (!belongs(sub)) throw new CoolApi.AccountChanged();
        return sub;
    }

    Page load() throws IOException, JSONException {
        api.authorize();
        JSONObject data = get("?include%5B%5D=can_submit", "");
        if (!course.equals(str(data, "course_id"))
                || !id.equals(str(data, "id"))
                || !data.optBoolean("published", true)
                || data.optBoolean("hidden_for_user")) throw new CoolApi.Denied();
        JSONObject sub;
        try {
            sub = ownSubmission();
        } catch (CoolApi.Denied denied) {
            // The student can read this assignment but may lack access to its
            // submission record. Keep instructions accessible without enabling a write.
            sub = null;
        }
        Attempt now = sub == null ? new Attempt(new JSONObject()) : attempt(sub);
        Page page =
                new Page(
                        course,
                        id,
                        owner,
                        data,
                        sub,
                        now,
                        CourseApi.locked(data) ? new CourseApi.Result() : api.instructions(data));
        if (sub == null) return page;
        JSONArray history = sub.optJSONArray("submission_history");
        Set<Integer> seen = new HashSet<>();
        if (history != null) {
            if (history.length() > 500) throw new CoolApi.TooLarge();
            for (int i = 0; i < history.length(); i++) {
                JSONObject prior = history.optJSONObject(i);
                if (!belongs(prior)) continue;
                int num = prior.optInt("attempt", 0);
                if (num < 1 || num >= now.number || seen.contains(num)) continue;
                try {
                    Attempt record = attempt(prior);
                    if (record.submitted()) {
                        seen.add(num);
                        page.previous.add(record);
                    }
                } catch (CoolApi.Denied | CoolApi.TooLarge invalid) {
                    // A redacted or malformed old attachment must not hide the current receipt.
                    // Missing attempts are reported below.
                }
            }
            page.previous.sort((first, second) -> Integer.compare(second.number, first.number));
        }
        page.historyUnavailable = now.number > 1 && page.previous.size() < now.number - 1;
        return page;
    }

    // No signed links enter the UI, activity arguments, logs or planner. Re-resolve the
    // exact file within the selected attempt before each preview or download.
    JSONObject file(CourseApi.Entry entry) throws IOException, JSONException {
        if (!entry.assignment.equals(id) || entry.attempt < 1 || !CoolApi.validId(entry.id))
            throw new CoolApi.Denied();
        api.authorize();
        JSONObject sub = ownSubmission();
        JSONArray history = sub.optJSONArray("submission_history");
        int length = history == null ? 0 : history.length();
        if (length > 500) throw new CoolApi.TooLarge();
        for (int i = -1; i < length; i++) {
            JSONObject row = i == -1 ? sub : history.optJSONObject(i);
            if (!belongs(row) || row.optInt("attempt", 0) != entry.attempt) continue;
            Attempt record = attempt(row);
            if (!record.submitted()) throw new CoolApi.Denied();
            JSONArray files = row.optJSONArray("attachments");
            for (int n = 0; n < record.files.size(); n++) {
                CourseApi.Entry found = record.files.get(n);
                if (!found.id.equals(entry.id)) continue;
                if (found.locked || !found.name.equals(entry.name) || found.size != entry.size)
                    throw new CoolApi.Denied();
                JSONObject metadata = files.getJSONObject(n);
                if (CourseTransfer.download(course, entry.id, str(metadata, "url")).isEmpty())
                    metadata.put("url", "/files/" + entry.id + "/download?download_frd=1");
                return metadata;
            }
            break;
        }
        throw new CoolApi.Denied();
    }

    private Page recheck(Page reviewed, Draft draft) throws IOException, JSONException {
        Page live = load();
        if (!live.matches(reviewed) || !draft.valid(live)) throw new Changed();
        return live;
    }

    Page submit(Page reviewed, Draft draft, CourseTransfer.Progress progress)
            throws IOException, JSONException {
        if (!(transport instanceof Writer) || !draft.valid(reviewed)) throw new Invalid();
        Writer writer = (Writer) transport;
        Page fresh = recheck(reviewed, draft);
        List<String> ids = new ArrayList<>();
        int total = draft.bytes();
        int done = 0;
        for (WorkFile file : draft.files) {
            int already = done;
            String fid =
                    writer.upload(
                            path + "/submissions/self/files",
                            file,
                            (count, size) -> progress.update(already + count, total));
            if (!CoolApi.validId(fid) || ids.contains(fid) || fresh.current.ids().contains(fid))
                throw new CoolApi.Denied();
            ids.add(fid);
            done += file.size;
        }
        if (!ids.isEmpty()) fresh = recheck(reviewed, draft);
        if (Thread.currentThread().isInterrupted()) throw new IOException();
        // Hand in the entire list once. Server preflight and upload responses are
        // never proof that the assignment was submitted.
        JSONObject response =
                writer.submit(path + "/submissions", draft, ids, () -> progress.update(0, -1));
        try {
            Attempt accepted = attempt(response);
            if (!accepted.submitted()
                    || accepted.number <= fresh.current.number
                    || !CoolApi.validId(accepted.id)
                    || !draft.mode.wire.equals(accepted.type)) throw new CoolApi.Denied();
            progress.update(0, -2);
            Page checked = load();
            Attempt stored = checked.current;
            if (!stored.submitted()
                    || stored.number != accepted.number
                    || !stored.id.equals(accepted.id)
                    || !stored.type.equals(accepted.type)
                    || !stored.when.equals(accepted.when)) throw new CoolApi.Denied();
            if (draft.mode == Mode.URL && !draft.answer.equals(stored.answer))
                throw new CoolApi.Denied();
            if (draft.mode == Mode.TEXT
                    && !CourseApi.visible(Jsoup.parseBodyFragment(draft.html()), 50000)
                            .equals(stored.answer)) throw new CoolApi.Denied();
            if (draft.mode == Mode.FILES) {
                if (!stored.ids().equals(new HashSet<>(ids))) throw new CoolApi.Denied();
                for (CourseApi.Entry entry : stored.files) {
                    WorkFile original = draft.files.get(ids.indexOf(entry.id));
                    if (entry.size >= 0 && original.size != entry.size) throw new CoolApi.Denied();
                }
            }
            return checked;
        } catch (Exception unclear) {
            throw new Unconfirmed(unclear);
        }
    }
}
