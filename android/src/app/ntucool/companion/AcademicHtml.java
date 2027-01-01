package app.ntucool.companion;

import org.json.JSONArray;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Local HTML-to-records conversion. No networking or script execution in the parser. Only GET links
 * in the currently selected academic service become native navigation actions.
 */
final class AcademicHtml {
    private static final Pattern GRADE =
            Pattern.compile(
                    "成績|學年|學期|課程名稱|學分|積分|平均績|名次|排名|歷年|grade|credit|rank|semester|term|transcript|gpa",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern PORTFOLIO =
            Pattern.compile(
                    "個人資訊|經歷|成果|足跡|競賽|社團|服務|教師|學習|學分|課程|導師|學籍|歷程|活動|修課|競賽|服務學習|社團|基本資料|學術|畢業|credit|advisor|course|learning|activit|club|competition|achievement|basic"
                        + " info|graduation",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern BLOCK =
            Pattern.compile(
                    "登出|登入|刪除|送出|編輯|修改|取消|報名|下載|申請|列印|問卷|login|logout|sign.out|delete|remove|save|enroll|withdraw|insert|update|cancel|apply|register|submit|(?<!cr)edit|print|export|download|survey|token|ticket|password|session|javascript:|[?&](?:action|do|cmd)=",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern SPACE = Pattern.compile("[\\s\\p{Cc}\\p{Cf}\\u00a0]+");
    private static final String HEADING =
            "h1,h2,h3,h4,h5,h6,strong,legend,.card-header,.title,.section-title,.block-title,.box-title";
    private static final String FIELDS =
            "dt,[data-i18n],.label,.info-label,.field-label,.stat-label,.item-title,label";
    private static final String ITEMS =
            ".activity-item,.course-item,.timeline-item,.record,.list-group-item,.portfolio-item,[role=listitem]";
    private static final Pattern PROFILE_KEY =
            Pattern.compile(
                    "^(basic-info|teacher-info|graduate|learning-footprint|club|competition|academic-achievement|service|course-overview)-.+");
    private static final Pattern SECTION = Pattern.compile("^menu-(?:[123]-[1-4]|4-1)$");
    private static final Pattern HEADER =
            Pattern.compile(
                    "(?i)課程名稱|科目名稱|課名|課號|course (?:name|title|code)|activity"
                        + " name|學年期|學期別|科目代號|社團名稱|活動名稱|導師姓名|職稱|服務學習名稱|club name|advisor name|學年度");
    final AcademicRecords records;
    final List<String> destinations;
    final String address;
    final boolean interactive;

    private AcademicHtml(
            AcademicRecords records, List<String> links, String address, boolean interactive) {
        this.records = records;
        this.destinations = links;
        this.address = address;
        this.interactive = interactive;
    }

    static boolean safe(String kind, String url) {
        if (!("grades".equals(kind) || "portfolio".equals(kind))
                || !kind.equals(AcademicRecords.service(url))) return false;
        URI u = URI.create(url);
        return u.getRawFragment() == null
                && u.getRawUserInfo() == null
                && url.length() <= 2000
                && !BLOCK.matcher(url).find()
                && !u.getRawPath()
                        .toLowerCase(Locale.ROOT)
                        .matches(".*\\.(?:pdf|xlsx?|zip|csv|docx?)$");
    }

    private static String label(Element el, int limit) {
        if (el == null) return "";
        String value = SPACE.matcher(el.text()).replaceAll(" ").trim();
        return value.substring(0, Math.min(limit, value.length()));
    }

    private static String heading(Element table) {
        String text = label(table.selectFirst("caption"), 96);
        if (!text.isEmpty()) return text;
        Element cursor = table;
        for (int i = 0; i < 4 && cursor != null; i++, cursor = cursor.parent()) {
            Element before = cursor.previousElementSibling();
            for (int k = 0;
                    k < 3 && before != null;
                    k++, before = before.previousElementSibling()) {
                if (before.is("table")) break;
                if (before.is(ITEMS + ",li,.card-body")) continue;
                text = label(before.is(HEADING) ? before : before.selectFirst(HEADING), 96);
                if (!text.isEmpty()) return text;
            }
        }
        return "";
    }

    // A field can be a sibling, a wrapped label or text following a span. Never
    // use the next label, an entire neighbouring record or an edit control as a value.
    private static String fieldValue(Element key) {
        Element next = key.nextElementSibling(), parent = key.parent();
        if (next == null && parent != null && parent.childrenSize() == 1) {
            String inline =
                    SPACE.matcher(parent.ownText())
                            .replaceAll(" ")
                            .trim()
                            .replaceFirst("^[：:]\\s*", "");
            if (!inline.isEmpty()) return inline;
            if (!parent.is("p,li,dt,dd,h1,h2,h3,h4,h5,section,article,main") && !parent.is(ITEMS))
                next = parent.nextElementSibling();
        }
        if (next == null
                || next.is("form,table,button,nav,aside,header,section,article,ul,ol," + FIELDS)
                || next.is(ITEMS)
                || next.selectFirst("table,form,dt,label,li,[data-i18n],.field-label,.info-label")
                        != null) return "";
        return label(next, 351);
    }

    private static int span(Element cell, String attribute, int max) {
        if (!cell.hasAttr(attribute)) return 1;
        try {
            return Math.min(max, Math.max(1, Integer.parseInt(cell.attr(attribute))));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    // Carry row headings into the following rows, e.g. a term spanning several entries.
    private static final class Grid {
        final int[] left = new int[20];
        final String[] carry = new String[20];
        boolean overflow;

        JSONArray row(Elements cells) {
            JSONArray values = new JSONArray();
            int at = 0;
            for (Element cell : cells) {
                while (at < 20 && left[at] > 0) {
                    left[at]--;
                    values.put(carry[at++]);
                }
                if (at >= 20) {
                    overflow = true;
                    break;
                }
                String text = label(cell, 361);
                if (text.length() > 360) {
                    overflow = true;
                    text = text.substring(0, 360);
                }
                int width = span(cell, "colspan", 20);
                if (at + width > 20) overflow = true;
                for (int j = 0; at < 20 && j < width; j++, at++) {
                    String value = j == 0 ? text : "";
                    values.put(value);
                    left[at] = span(cell, "rowspan", 380) - 1;
                    carry[at] = value;
                }
            }
            while (at < 20 && left[at] > 0) {
                left[at]--;
                values.put(carry[at++]);
            }
            return values;
        }
    }

    private static JSONObject group(String title, JSONArray keys, JSONArray rows) throws Exception {
        return new JSONObject().put("name", title).put("keys", keys).put("rows", rows);
    }

    static AcademicHtml parse(String kind, String address, String html) throws Exception {
        if (!safe(kind, address) || html == null || html.length() > 3000000) return null;
        Document d = Jsoup.parse(html, address);
        if (d.selectFirst(
                        "input[type=password],input[autocomplete=one-time-code],.login-section,iframe[src*=captcha],form#login-form")
                != null) return null;
        boolean portfolio = kind.equals("portfolio");
        Pattern relevant = portfolio ? PORTFOLIO : GRADE;
        boolean dynamic = false;
        for (Element select : d.select("select:not([disabled])")) {
            String name = select.id() + " " + select.attr("name") + " " + select.attr("aria-label");
            if (name.toLowerCase(Locale.ROOT).matches(".*(year|sem|term|學期|學年).*")) dynamic = true;
        }
        if (portfolio
                && d.selectFirst(
                                "[aria-busy=true], [data-i18n]:empty, .loading, .skeleton,"
                                    + " .customize-grade, .dataTables_wrapper")
                        != null) dynamic = true;
        d.select(
                        "script,style,noscript,template,object,embed,iframe,footer,textarea,button,select,input,[hidden],[aria-hidden=true],.modal,.overlay,[role=dialog],.d-none,.hidden,.sr-only,.visually-hidden")
                .remove();
        for (Element el : d.select("[style]")) {
            String style = el.attr("style").toLowerCase(Locale.ROOT).replace(" ", "");
            if (style.contains("display:none") || style.contains("visibility:hidden")) el.remove();
        }
        List<String> links = new ArrayList<>();
        Set<String> titles = new HashSet<>();
        JSONArray actions = new JSONArray();
        for (Element link : d.select("a[href]:not([download])")) {
            if (links.size() >= 80) break;
            String url = link.absUrl("href"), title = label(link, 72);
            Element item = link.hasAttr("data-i18n") ? link : link.selectFirst("[data-i18n]");
            boolean menu =
                    portfolio && item != null && SECTION.matcher(item.attr("data-i18n")).matches();
            if (!safe(kind, url)
                    || url.equals(address)
                    || title.isEmpty()
                    || BLOCK.matcher(title).find()
                    || (!menu && !relevant.matcher(title).find())
                    || !titles.add(title)) continue;
            links.add(url);
            actions.put(title);
        }
        d.select(
                        "header,nav,aside,.sidebar,.menu,[role=navigation],.pagination,.breadcrumb,[data-i18n^=menu-]")
                .remove();
        JSONArray groups = new JSONArray(), facts = new JSONArray();
        Set<String> seen = new HashSet<>();
        Set<Element> captured = new HashSet<>();
        for (Element key : d.select(FIELDS)) {
            if (key.closest("table,form,a,[role=table],[role=grid]") != null) continue;
            if (portfolio && key.closest(ITEMS) != null) continue;
            String k = label(key, 76).replaceFirst("[：:]$", "").trim();
            if (k.isEmpty()
                    || (!key.is("dt")
                            && !relevant.matcher(k).find()
                            && !PROFILE_KEY.matcher(key.attr("data-i18n")).matches()
                            && !k.matches(
                                    "(?i)平均|總計|科系|學系|院系|系所|年級|類別|狀態|average|department|status")))
                continue;
            String value = fieldValue(key);
            if (value.isEmpty() || value.length() > 350 || k.equals(value)) continue;
            if (seen.add(k + "\n" + value)) facts.put(new JSONArray().put(k).put(value));
            Element card = key.closest(".card-body,li");
            if (card != null) captured.add(card);
            if (facts.length() >= 60) break;
        }
        for (Element el : d.select("p,li,.summary,.stat,span,strong")) {
            if (facts.length() >= 60) break;
            if (el.closest("table,a,form,[role=table],[role=grid]") != null
                    || el.childrenSize() > 3
                    || (portfolio && el.closest(ITEMS) != null)) continue;
            String[] pair = label(el, 120).split("[:：]", 2);
            if (pair.length == 2
                    && pair[0].length() <= 42
                    && relevant.matcher(pair[0]).find()
                    && !pair[1].trim().isEmpty()
                    && (portfolio || pair[1].trim().matches(".*[0-9A-F].*"))
                    && seen.add(pair[0].trim() + "\n" + pair[1].trim()))
                facts.put(new JSONArray().put(pair[0].trim()).put(pair[1].trim()));
        }
        if (facts.length() > 0) groups.put(group("", new JSONArray(), facts));
        int total = facts.length();
        boolean cut = false;
        for (Element table : d.select("table,[role=table],[role=grid]")) {
            if (table.children().select("table,[role=grid]").size() > 0) continue;
            if (!portfolio
                    && !relevant.matcher(
                                    heading(table) + " " + d.title() + " " + label(table, 1000))
                            .find()) continue;
            if (groups.length() >= 40 || total >= 380) {
                cut = true;
                break;
            }
            JSONArray keys = new JSONArray(), rows = new JSONArray();
            Grid grid = new Grid();
            for (Element row : table.select("tr,[role=row]")) {
                if (total >= 380) {
                    cut = true;
                    break;
                }
                Elements cells =
                        row.select(
                                "td,th,[role=cell],[role=columnheader],[role=rowheader],[role=gridcell]");
                if (cells.isEmpty()) continue;
                JSONArray fields = grid.row(cells);
                cut |= grid.overflow;
                boolean header = true,
                        paired = cells.size() % 2 == 0 && fields.length() == cells.size(),
                        hasText = false;
                for (int j = 0; j < cells.size() && j < 20; j++) {
                    Element c = cells.get(j);
                    boolean h = c.is("th,[role=columnheader]") && !c.is("[scope=row]");
                    header &= h;
                    paired &= (h || c.is("[scope=row],[role=rowheader]")) == (j % 2 == 0);
                }
                for (int j = 0; j < fields.length(); j++) hasText |= !fields.getString(j).isEmpty();
                if (!hasText) continue;
                if (header
                        || row.closest("thead") != null
                        || (keys.length() == 0
                                && rows.length() == 0
                                && fields.length() > 1
                                && HEADER.matcher(row.text()).find()
                                && !row.text().matches(".*[0-9].*"))) {
                    if (rows.length() > 0 && !keys.toString().equals(fields.toString())) {
                        if (groups.length() >= 39) {
                            cut = true;
                            break;
                        }
                        groups.put(group(heading(table), keys, rows));
                        rows = new JSONArray();
                    }
                    keys = fields;
                    continue;
                }
                if (keys.length() == 0
                        && !paired
                        && cells.select("[data-label],[data-title]").size() > 0) {
                    for (Element cell : cells)
                        keys.put(
                                cell.hasAttr("data-label")
                                        ? cell.attr("data-label")
                                        : cell.attr("data-title"));
                }
                if (paired && keys.length() == 0) {
                    for (int j = 1; j < fields.length(); j += 2) {
                        if (total >= 380) {
                            cut = true;
                            break;
                        }
                        rows.put(
                                new JSONArray()
                                        .put(fields.getString(j - 1))
                                        .put(fields.getString(j)));
                        total++;
                    }
                } else {
                    rows.put(fields);
                    total++;
                }
            }
            if (rows.length() > 0) groups.put(group(heading(table), keys, rows));
        }
        java.util.Map<String, JSONArray> sections = new java.util.LinkedHashMap<>();
        for (Element item : d.select(ITEMS + ",.card-body,main li,article li,section li")) {
            if (total >= 380 || groups.length() + sections.size() >= 40) {
                cut = true;
                break;
            }
            if (item.closest("form,table,[role=grid],[role=table]") != null
                    || captured.contains(item)
                    || !item.children().select("table,li," + ITEMS).isEmpty()) continue;
            if (item.parent() != null && item.parent().closest(ITEMS) != null && !item.is(ITEMS))
                continue;
            if (!portfolio && item.selectFirst("a") != null) continue;
            String name = heading(item);
            Element area = item.closest("section,article,main,[role=main],.card");
            if (name.isEmpty() && area != null)
                name = label(area.selectFirst("h1,h2,h3,h4,.card-header,.title"), 80);
            String value = label(item, 360);
            if (value.isEmpty()
                    || BLOCK.matcher(value).find()
                    || (!portfolio && !relevant.matcher(value).find())
                    || !seen.add(name + "\n" + value)) continue;
            JSONArray record = new JSONArray();
            if (portfolio) {
                Element title =
                        item.selectFirst(
                                ".item-title,.record-title,.card-title,.title,h3,h4,h5,h6,strong");
                if (title != null) {
                    String first = label(title, 160);
                    if (!first.isEmpty() && value.startsWith(first)) {
                        record.put(first);
                        value = value.substring(first.length()).trim();
                    }
                }
            }
            if (!value.isEmpty()) record.put(value);
            sections.computeIfAbsent(name, k -> new JSONArray()).put(record);
            total++;
        }
        for (java.util.Map.Entry<String, JSONArray> entry : sections.entrySet())
            groups.put(group(entry.getKey(), new JSONArray(), entry.getValue()));
        if (total == 0 && links.isEmpty()) return null;
        String payload =
                new JSONObject()
                        .put("kind", kind)
                        .put("groups", groups)
                        .put("cut", cut)
                        .put("actions", actions)
                        .toString();
        AcademicRecords result = AcademicRecords.parse(kind, payload);
        return result == null ? null : new AcademicHtml(result, links, address, dynamic);
    }
}
