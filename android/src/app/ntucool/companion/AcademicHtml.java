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
                    "學習|學分|課程|導師|學籍|歷程|活動|修課|競賽|服務學習|社團|基本資料|學術|畢業|credit|advisor|course|learning|activit|club|competition|achievement|basic"
                        + " info|graduation",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern BLOCK =
            Pattern.compile(
                    "登出|登入|刪除|送出|編輯|修改|取消|報名|下載|申請|列印|問卷|login|logout|sign.out|delete|remove|save|enroll|withdraw|insert|update|cancel|apply|register|submit|(?<!cr)edit|print|export|download|survey|token|ticket|password|session|javascript:|[?&](?:action|do|cmd)=",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern SPACE = Pattern.compile("[\\s\\p{Cc}\\p{Cf}\\u00a0]+");
    private static final String HEADING =
            "h1,h2,h3,h4,h5,h6,strong,legend,.card-header,.title,.section-title";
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
                text = label(before.is(HEADING) ? before : before.selectFirst(HEADING), 96);
                if (!text.isEmpty()) return text;
            }
        }
        return "";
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
        d.select(
                        "script,style,noscript,template,object,embed,iframe,footer,textarea,button,select,input,[hidden],[aria-hidden=true],.modal,.d-none,.hidden")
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
            Element item = link.selectFirst("[data-i18n]");
            boolean menu =
                    portfolio && item != null && item.attr("data-i18n").matches("menu-[123]-[1-4]");
            if (!safe(kind, url)
                    || url.equals(address)
                    || title.isEmpty()
                    || BLOCK.matcher(title).find()
                    || (!menu && !relevant.matcher(title).find())
                    || !titles.add(title)) continue;
            links.add(url);
            actions.put(title);
        }
        d.select("header,nav,aside").remove();
        JSONArray groups = new JSONArray(), facts = new JSONArray();
        Set<String> seen = new HashSet<>();
        for (Element key :
                d.select(
                        "dt,[data-i18n],.label,.info-label,.field-label,.stat-label,.item-title,label")) {
            if (key.closest("table,form,a") != null) continue;
            String k = label(key, 76);
            if (k.isEmpty()
                    || (!key.is("dt")
                            && !relevant.matcher(k).find()
                            && !key.attr("data-i18n")
                                    .matches(
                                            "^(basic-info|teacher-info|graduate|learning-footprint)-.*")))
                continue;
            Element val = key.nextElementSibling();
            if (val == null && key.parent() != null && key.parent().childrenSize() == 1)
                val = key.parent().nextElementSibling();
            if (val == null
                    || val.is("dt,label,a,form,table")
                    || val.selectFirst("table,form") != null) continue;
            String value = label(val, 351);
            if (!value.isEmpty()
                    && !k.equals(value)
                    && value.length() <= 350
                    && seen.add(k + "\n" + value)) facts.put(new JSONArray().put(k).put(value));
            if (facts.length() >= 60) break;
        }
        for (Element el : d.select("p,li,.summary,.stat,span,strong")) {
            if (facts.length() >= 60) break;
            if (el.closest("table,a,form") != null || el.childrenSize() > 3) continue;
            String[] pair = label(el, 120).split("[:：]", 2);
            if (pair.length == 2
                    && pair[0].length() <= 42
                    && relevant.matcher(pair[0]).find()
                    && pair[1].trim().matches(".*[0-9A-F].*")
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
            for (Element row : table.select("tr,[role=row]")) {
                if (total >= 380) {
                    cut = true;
                    break;
                }
                Elements cells =
                        row.select("td,th,[role=cell],[role=columnheader],[role=gridcell]");
                if (cells.isEmpty()) continue;
                JSONArray fields = new JSONArray();
                boolean header = true, paired = cells.size() % 2 == 0, hasText = false;
                for (int j = 0; j < cells.size(); j++) {
                    if (j == 20) {
                        cut = true;
                        break;
                    }
                    Element c = cells.get(j);
                    boolean h = c.is("th,[role=columnheader]");
                    header &= h;
                    paired &= h == (j % 2 == 0);
                    String v = label(c, 361);
                    if (v.length() > 360) {
                        cut = true;
                        v = v.substring(0, 360);
                    }
                    hasText |= !v.isEmpty();
                    fields.put(v);
                }
                if (!hasText) continue;
                if (header
                        || row.closest("thead") != null
                        || (keys.length() == 0
                                && rows.length() == 0
                                && fields.length() > 1
                                && row.text()
                                        .matches(
                                                "(?i).*(課程名稱|科目名稱|course (name|title)|activity"
                                                    + " name|學期別|科目代號).*")
                                && !row.text().matches(".*[0-9].*"))) {
                    keys = fields;
                    continue;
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
        JSONArray cards = new JSONArray();
        for (Element item :
                d.select(
                        ".card-body,.record,.list-group-item,.activity-item,.course-item,main"
                            + " li,article li,section li")) {
            if (total >= 380 || groups.length() >= 40) {
                cut = true;
                break;
            }
            if (item.closest("form,table") != null || item.selectFirst("a,li,table") != null)
                continue;
            String value = label(item, 360);
            if (value.isEmpty()
                    || (!portfolio && !relevant.matcher(value).find())
                    || !seen.add(value)) continue;
            cards.put(new JSONArray().put(value));
            total++;
        }
        if (cards.length() > 0)
            groups.put(
                    group(
                            label(d.selectFirst("main h1,article h1,section h2"), 80),
                            new JSONArray(),
                            cards));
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
