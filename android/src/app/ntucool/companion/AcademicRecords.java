package app.ntucool.companion;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** A bounded, read-only snapshot. Never part of a planner backup or a saved instance state. */
final class AcademicRecords {
    final String kind;
    final boolean cut;
    final List<Group> groups = new ArrayList<>();
    final List<String> actions = new ArrayList<>();
    private static final Pattern COURSE_TITLE =
            Pattern.compile(
                    "(?:課程|科目)\\s*(?:[（(]?(?:中文|英文|中|英)[)）]?)?\\s*(?:名稱|名)|中文課名|英文課名|課名"
                        + "|^(?:課程|科目)(?:[（(].*[)）])?$|(?:course|subject)\\s*(?:(?:english|chinese)\\s*)?(?:title|name)"
                        + "|^(?:course|subject)(?:\\s*[(].*[)])?$",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern TITLE =
            Pattern.compile(
                    "活動名稱|服務學習名稱|社團名稱|競賽名稱|^項目$|^名稱$|導師姓名|學期|學年|semester|term|(?:activity|club|advisor|competition)"
                        + " name|^title$|^name$|^event$",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern GRADE =
            Pattern.compile(
                    "成績|等第|分數|grade(?! points)|^score$|^gpa$|名次|排名|^rank",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern PUBLICATION =
            Pattern.compile(
                    "(?:成績|等第)(?:狀態|進度|註記|確認|繳交情形|送交情形)|(?:公布|公告)情形|是否(?:正式|公布|公告|確認|送交|繳交)|^正式$"
                        + "|(?:grade|score|official)\\s+status|^official[?]?$"
                        + "|publication|(?:released|posted|published)(?!\\s+(?:grade|score)\\b)",
                    Pattern.CASE_INSENSITIVE);

    static String service(String url) {
        if (!CampusUrls.myNtu(url)) return "";
        URI uri = URI.create(url);
        String host = CampusUrls.host(url);
        String id = MyNtuSites.route(host, uri.getRawPath());
        if (id.equals("grades") && host.equals("if190.aca.ntu.edu.tw")
                || id.equals("portfolio") && host.equals("portal.aca.ntu.edu.tw")) return id;
        return "";
    }

    static final class Group {
        String name;
        final List<String> keys = new ArrayList<>();
        final List<List<String>> rows = new ArrayList<>();

        int primary(List<String> values) {
            return primary(values, false);
        }

        int primary(List<String> values, boolean zh) {
            int best = -1, priority = -1;
            for (int i = 0; i < values.size(); i++) {
                if (values.get(i).isEmpty()) continue;
                String key = i < keys.size() ? keys.get(i) : "";
                int score = 0;
                if (COURSE_TITLE.matcher(key).find()) {
                    boolean english = key.matches("(?i).*(英文|english|\\ben\\b).*");
                    boolean chinese = key.matches("(?i).*(中文|chinese|\\bzh\\b).*");
                    score = (zh && chinese || !zh && english) ? 5 : (english || chinese) ? 3 : 4;
                } else if (TITLE.matcher(key).find()) {
                    score = key.matches("(?i).*(學期|學年|semester|term).*") ? 1 : 2;
                }
                if (score > priority) {
                    best = i;
                    priority = score;
                }
            }
            return Math.max(0, best);
        }

        boolean courseName(int index) {
            return index >= 0
                    && index < keys.size()
                    && COURSE_TITLE.matcher(keys.get(index)).find();
        }

        String title(List<String> fields, int index) {
            String value = fields.get(index);
            // Some responsive reports include desktop and mobile labels in the same cell.
            if (courseName(index) && value.length() >= 4) {
                int mid = value.length() / 2;
                String first = value.substring(0, mid).trim();
                if (first.length() >= 2
                        && Character.isWhitespace(value.charAt(mid))
                        && first.equals(value.substring(mid).trim())) return first;
            }
            return value;
        }

        boolean repeated(List<String> fields, int primary, int index) {
            if (index == primary || fields.get(index).isEmpty()) return true;
            if (!courseName(primary)) return false;
            if (courseName(index)) return true;
            String other = normalized(fields.get(index));
            String original = title(fields, primary);
            return other.equals(normalized(original))
                    || other.equals(normalized(Board.displayTitle(original, true)))
                    || other.equals(normalized(Board.displayTitle(original, false)));
        }

        boolean pending(List<String> values) {
            int primary = primary(values);
            if (keys.isEmpty())
                return values.size() == 2
                        && GRADE.matcher(values.get(0)).find()
                        && waiting(values.get(1));
            for (int i = 0; i < keys.size(); i++) {
                if (i == primary
                        || statusKey(keys.get(i))
                        || !GRADE.matcher(keys.get(i)).find()
                        || keys.get(i).matches("(?i).*(?:grading|方式|進度|weight|狀態|status).*"))
                    continue;
                return i >= values.size() || waiting(values.get(i));
            }
            return false;
        }

        private static boolean waiting(String value) {
            return value.trim()
                    .matches(
                            "(?i)^(?:—+|–+|-+|[＊*]+|n/?a|not (?:yet"
                                + " )?(?:available|released|posted|graded|published|submitted)"
                                + "|unavailable|pending|withheld|unpublished|(?:尚)?未(?:公布|公告|登錄|送交|上傳|繳交|評分|開放)|尚無成績|待公布)?$");
        }

        private static boolean statusKey(String key) {
            return PUBLICATION.matcher(key).find() || key.matches("(?i).*(?:狀態|^註記$|status).*");
        }

        int status(List<String> values, int primary) {
            int fallback = -1;
            for (int i = 0; i < Math.min(keys.size(), values.size()); i++) {
                String key = keys.get(i);
                if (!statusKey(key) || repeated(values, primary, i)) continue;
                if (PUBLICATION.matcher(key).find()) return i;
                if (fallback < 0
                        && key.matches(
                                "(?i)^(?:狀態|註記|status|.*(?:成績|等第).*狀態|(?:grade|score).*status)$"))
                    fallback = i;
            }
            if (fallback >= 0) return fallback;
            // Some reports place the publication status in the grade cell itself.
            int grade = highlight(values, primary);
            if (grade >= 0
                    && waiting(values.get(grade))
                    && !values.get(grade).trim().matches("(?:—+|–+|-+|[＊*]+|(?i:n/?a))"))
                return grade;
            return -1;
        }

        String statusText(List<String> values, int index) {
            String value = values.get(index);
            // An isolated yes/no is ambiguous. Preserve the university's label for flags.
            return value.matches("(?i)^(?:yes|no|true|false|[yn01是否已未✓✔✗×])$")
                    ? detail(values, index)
                    : value;
        }

        int highlight(List<String> values, int primary) {
            if (keys.isEmpty() && values.size() == 2 && values.get(1).length() <= 18) return 1;
            for (int i = 0; i < keys.size() && i < values.size(); i++)
                if (i != primary
                        && !statusKey(keys.get(i))
                        && !keys.get(i).matches("(?i).*(?:grading|方式|進度|weight).*")
                        && GRADE.matcher(keys.get(i)).find()
                        && !values.get(i).isEmpty()) return i;
            return -1;
        }

        String detail(List<String> row, int i) {
            return (i < keys.size() && !keys.get(i).isEmpty() ? keys.get(i) + "  " : "")
                    + row.get(i);
        }
    }

    // Match exact normalized titles or course codes. Never infer an official grade
    // from a COOL total, a similarly named course or a private calculation.
    private static String normalized(String text) {
        return java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKC)
                .toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[\\s_–—-]+", "");
    }

    java.util.Set<String> listedCourses() {
        java.util.Set<String> listed = new java.util.HashSet<>();
        for (Group g : groups) {
            for (int i = 0; i < g.keys.size(); i++) {
                if (!g.courseName(i)
                        && !g.keys.get(i)
                                .matches(
                                        "(?i).*(課程名稱|科目名稱|課號|科目代號|課程編號|課名|科目名|course( name| code|"
                                                + " title)?|subject).*")) continue;
                for (List<String> row : g.rows)
                    if (i < row.size() && !row.get(i).isEmpty()) {
                        String name = g.title(row, i);
                        listed.add(normalized(name));
                        if (g.courseName(i)) {
                            listed.add(normalized(Board.displayTitle(name, true)));
                            listed.add(normalized(Board.displayTitle(name, false)));
                        }
                    }
            }
        }
        return listed;
    }

    static boolean listed(java.util.Set<String> listed, String title, String code) {
        return listed.contains(normalized(title))
                || listed.contains(normalized(Board.displayTitle(title, true)))
                || listed.contains(normalized(Board.displayTitle(title, false)))
                || !code.isEmpty() && listed.contains(normalized(code));
    }

    private static String plain(Object obj, int limit) {
        if (!(obj instanceof String)) return "";
        String s = ((String) obj).replaceAll("[\\p{Cntrl}\\p{Cf}]", " ").trim();
        return s.substring(0, Math.min(limit, s.length()));
    }

    private AcademicRecords(String kind, JSONObject data) throws Exception {
        this.kind = kind;
        cut = data.optBoolean("cut", false);
        JSONArray choices = data.getJSONArray("actions"), blocks = data.getJSONArray("groups");
        if (choices.length() > 80 || blocks.length() > 40) throw new IllegalArgumentException();
        for (int i = 0; i < choices.length(); i++) actions.add(plain(choices.opt(i), 72));
        int total = 0;
        for (int i = 0; i < blocks.length(); i++) {
            JSONObject raw = blocks.getJSONObject(i);
            Group g = new Group();
            g.name = plain(raw.opt("name"), 100);
            JSONArray labels = raw.getJSONArray("keys"), rows = raw.getJSONArray("rows");
            for (int j = 0; j < Math.min(labels.length(), 20); j++)
                g.keys.add(plain(labels.opt(j), 160));
            if ((total += rows.length()) > 380) throw new IllegalArgumentException();
            for (int j = 0; j < rows.length(); j++) {
                List<String> row = new ArrayList<>();
                JSONArray fields = rows.getJSONArray(j);
                boolean content = false;
                for (int k = 0; k < Math.min(fields.length(), 20); k++) {
                    String text = plain(fields.opt(k), 360);
                    if (!text.isEmpty()) content = true;
                    row.add(text);
                }
                if (content) g.rows.add(row);
            }
            // Desktop and mobile tables can coexist. Keep retakes in distinct terms.
            boolean duplicate = false;
            for (Group old : groups)
                if (old.name.equals(g.name) && old.keys.equals(g.keys) && old.rows.equals(g.rows)) {
                    duplicate = true;
                    break;
                }
            if (!g.rows.isEmpty() && !duplicate) groups.add(g);
        }
    }

    static AcademicRecords parse(String kind, String payload) {
        if (!("grades".equals(kind) || "portfolio".equals(kind))
                || payload == null
                || payload.length() > 300000) return null;
        try {
            JSONObject data = new JSONObject(payload);
            if (!kind.equals(data.getString("kind"))) return null;
            AcademicRecords result = new AcademicRecords(kind, data);
            return result.groups.isEmpty() && result.actions.isEmpty() ? null : result;
        } catch (Exception invalid) {
            return null;
        }
    }

    static AcademicRecords example(String kind, boolean zh) {
        String blocks;
        if ("grades".equals(kind)) {
            blocks =
                    zh
                            ? "[{name:'114 學年度 · 第一學期',keys:[],rows:[['平均績點','4.00'],['系排名','12 /"
                                  + " 104'],['修得學分','12']]},{name:'課程成績',keys:['課程名稱','學分','成績','成績狀態'],rows:[['資料結構','3','A+','已公布'],['線性代數','3','A','已公布'],['微觀經濟學','3','A','已公布'],['學術英文','3','A-','已公布'],['自然語言處理','3','','尚未公布']]}]"
                            : "[{name:'Fall 2025 · 114-1',keys:[],rows:[['Semester"
                                  + " GPA','4.00'],['Department rank','12 / 104'],['Credits"
                                  + " earned','12']]},{name:'Course grades',keys:['Course"
                                  + " name','Credits','Grade','Grade status'],rows:[['Data"
                                  + " Structures','3','A+','Published'],['Linear"
                                  + " Algebra','3','A','Published'],['Microeconomics','3','A','Published'],['Academic"
                                  + " English','3','A-','Published'],['Natural Language"
                                  + " Processing','3','','Not yet released']]}]";
        } else {
            blocks =
                    zh
                            ? "[{name:'修課進度',keys:[],rows:[['主修','資訊工程學系'],['學分','78 /"
                                  + " 128'],['年級','三年級']]},{name:'活動紀錄',keys:['活動名稱','日期','類別'],rows:[['校園導覽','2025.11','服務學習'],['機器人社','2025.09','社團經歷'],['專題海報展','2025.06','學術成果']]},{name:'學習歷程',keys:['課程名稱','學期'],rows:[['演算法','114-1'],['資料庫系統','114-1']]}]"
                            : "[{name:'Degree progress',keys:[],rows:[['Major','Computer"
                                  + " Science'],['Credits','78 /"
                                  + " 128'],['Year','Junior']]},{name:'Activities',keys:['Activity"
                                  + " name','Date','Type'],rows:[['Campus guide','Nov"
                                  + " 2025','Service learning'],['Robotics Club','Sep 2025','Club"
                                  + " experience'],['Research showcase','Jun"
                                  + " 2025','Achievement']]},{name:'Learning history',keys:['Course"
                                  + " name','Term'],rows:[['Algorithms','114-1'],['Database"
                                  + " Systems','114-1']]}]";
        }
        return parse(kind, "{kind:'" + kind + "',actions:[],groups:" + blocks + "}");
    }
}
