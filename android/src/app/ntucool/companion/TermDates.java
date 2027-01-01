package app.ntucool.companion;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.Month;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Read NTU's published semester entries only. Workbook notes and revision histories are not events.
 */
final class TermDates {
    static final String HOST = "www.aca.ntu.edu.tw";

    static String index(boolean zh) {
        return "https://" + HOST + (zh ? "/w/aca/calendar" : "/w/acaEN/Calendar");
    }

    static String asset(boolean zh) {
        return "academic-" + (zh ? "zh" : "en") + ".tsv";
    }

    static final class Edition {
        final int year;
        final LocalDate correction;
        final boolean zh;
        final String url;

        Edition(int year, LocalDate correction, boolean zh, String url) {
            this.year = year;
            this.correction = correction;
            this.zh = zh;
            this.url = url;
        }

        boolean newer(Edition known) {
            return known == null
                    || year > known.year
                    || (year == known.year
                            && correction != null
                            && (known.correction == null || correction.isAfter(known.correction)));
        }
    }

    static final class Item {
        final LocalDate day;
        final String name;

        Item(LocalDate day, String name) {
            this.day = day;
            this.name = name;
        }
    }

    final Edition edition;
    final List<Item> entries = new ArrayList<>();
    private final TreeMap<LocalDate, List<Item>> byDay = new TreeMap<>();

    private TermDates(Edition edition) {
        this.edition = edition;
    }

    // Keep an overlapping year available when NTU posts the next edition before August.
    private TermDates prior;

    TermDates prior() {
        return prior;
    }

    TermDates withPrior(TermDates older) {
        if (older != null
                && older.edition.zh == edition.zh
                && older.edition.year == edition.year - 1) {
            TermDates single = new TermDates(older.edition);
            single.entries.addAll(older.entries);
            single.byDay.putAll(older.byDay);
            prior = single;
        }
        return this;
    }

    LocalDate start() {
        return prior == null ? first() : prior.first();
    }

    TermDates forDay(LocalDate day) {
        return prior != null && day.isBefore(first()) ? prior : this;
    }

    List<Item> on(LocalDate day) {
        return forDay(day).byDay.getOrDefault(day, Collections.emptyList());
    }

    List<Item> all() {
        if (prior == null) return entries;
        List<Item> days = new ArrayList<>(prior.entries);
        days.addAll(entries);
        return days;
    }

    LocalDate first() {
        return LocalDate.of(edition.year, 8, 1);
    }

    private void add(LocalDate date, String title) throws IOException {
        title = clean(title);
        if (date.isBefore(first())
                || !date.isBefore(first().plusYears(1))
                || title.isEmpty()
                || title.length() > 1600
                || entries.size() >= 1000) throw new IOException("Invalid academic date");
        Item item = new Item(date, title);
        byDay.computeIfAbsent(date, d -> new ArrayList<>()).add(item);
        entries.add(item);
    }

    private TermDates checked() throws IOException {
        if (edition.year < 2020
                || edition.year > 2199
                || (edition.correction != null
                        && (edition.correction.getYear() < edition.year - 2
                                || edition.correction.getYear() > edition.year + 2))
                || entries.size() < 45
                || byDay.size() < 30
                || byDay.firstKey().getMonthValue() != 8
                || byDay.lastKey().getMonthValue() != 7)
            throw new IOException("Incomplete university calendar");
        entries.sort((a, b) -> a.day.compareTo(b.day));
        return this;
    }

    String save() {
        StringBuilder out = new StringBuilder();
        out.append(edition.year)
                .append('\t')
                .append(edition.correction == null ? "-" : edition.correction.toString())
                .append('\t')
                .append(edition.zh ? "zh" : "en")
                .append('\n');
        for (Item item : entries) out.append(item.day).append('\t').append(item.name).append('\n');
        return out.toString();
    }

    static TermDates parse(String text, boolean zh) throws IOException {
        try {
            String[] lines = text.split("\n");
            String[] head = lines[0].split("\t");
            if (head.length != 3 || !(zh ? "zh" : "en").equals(head[2])) throw new IOException();
            TermDates data =
                    new TermDates(
                            new Edition(
                                    Integer.parseInt(head[0]),
                                    "-".equals(head[1]) ? null : LocalDate.parse(head[1]),
                                    zh,
                                    ""));
            for (int i = 1; i < lines.length; i++) {
                String[] cells = lines[i].split("\t", 2);
                data.add(LocalDate.parse(cells[0]), cells[1]);
            }
            return data.checked();
        } catch (RuntimeException bad) {
            throw new IOException("Invalid calendar", bad);
        }
    }

    private static final Pattern ZH_YEAR = Pattern.compile("(\\d{3})\\s*學年度");
    private static final Pattern ZH_REV =
            Pattern.compile("(\\d{3})\\s*年\\s*(\\d{1,2})\\s*月\\s*(\\d{1,2})\\s*日\\s*(?:更正|修正|更新)");
    private static final Pattern EN_YEAR = Pattern.compile("(20\\d{2})\\s*[-–/]\\s*20\\d{2}");
    private static final Pattern EN_REV =
            Pattern.compile(
                    "(?i)(?:correction|updated|revised|corrected)(?:\\s+on)?\\s*:?\\s*([a-z]{3,9})\\s+(\\d{1,2}),?\\s+(20\\d{2})");

    static Edition latest(String html, boolean zh) throws IOException {
        Edition best = null;
        for (Element li : Jsoup.parse(html, index(zh)).select("li:has(a[href])")) {
            String href = "";
            for (Element link : li.select("a[href]")) {
                if (link.closest("li") != li) continue;
                String candidate = link.absUrl("href");
                if (validWorkbook(candidate)) {
                    href = candidate;
                    break;
                }
            }
            if (href.isEmpty()) continue;
            String label = clean(li.text());
            Matcher year = (zh ? ZH_YEAR : EN_YEAR).matcher(label),
                    date = (zh ? ZH_REV : EN_REV).matcher(label);
            if (!year.find()) continue;
            int y = Integer.parseInt(year.group(1)) + (zh ? 1911 : 0);
            if (y < 2020 || y > 2199) continue;
            LocalDate when = null;
            if (date.find())
                try {
                    when =
                            zh
                                    ? LocalDate.of(
                                            Integer.parseInt(date.group(1)) + 1911,
                                            Integer.parseInt(date.group(2)),
                                            Integer.parseInt(date.group(3)))
                                    : LocalDate.of(
                                            Integer.parseInt(date.group(3)),
                                            month(date.group(1)),
                                            Integer.parseInt(date.group(2)));
                    if (when.getYear() < y - 2 || when.getYear() > y + 2) continue;
                } catch (RuntimeException badRevision) {
                    continue;
                }
            Edition version =
                    new Edition(y, when, zh, URI.create(href.replace(" ", "%20")).toASCIIString());
            if (version.newer(best)) best = version;
        }
        if (best == null) throw new IOException("No dated publication");
        return best;
    }

    static boolean validWorkbook(String href) {
        try {
            URI u = URI.create(href.replace(" ", "%20"));
            return "https".equals(u.getScheme())
                    && HOST.equals(u.getRawAuthority())
                    && u.getFragment() == null
                    && u.getQuery() == null
                    && u.getPath().matches("(?i)/WebUPD/aca(?:EN)?/calendar/[^/\\\\]+\\.xlsx");
        } catch (RuntimeException invalid) {
            return false;
        }
    }

    interface Fetch {
        byte[] read(String url) throws IOException;
    }

    static TermDates update(TermDates previous, boolean zh, Fetch source) throws IOException {
        Edition found = latest(new String(source.read(index(zh)), StandardCharsets.UTF_8), zh);
        if (previous != null && !found.newer(previous.edition)) return previous;
        TermDates fresh = workbook(found, source.read(found.url));
        return fresh.withPrior(
                previous != null && found.year == previous.edition.year
                        ? previous.prior()
                        : previous);
    }

    static byte[] bytes(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int n; (n = in.read(buffer)) != -1; ) {
            if (n > limit - out.size()) throw new IOException("Calendar too large");
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }

    private static String clean(String s) {
        return s.replaceAll("[\\p{Z}\\p{Cntrl}\\p{Cf}]+", " ").trim();
    }

    private static int month(String m) {
        for (Month v : Month.values())
            if (v.name().startsWith(m.toUpperCase(Locale.ROOT))) return v.getValue();
        throw new IllegalArgumentException("Unknown month");
    }

    private static String text(Element cell) {
        StringBuilder result = new StringBuilder();
        for (Element run : cell.select("t")) result.append(run.wholeText());
        return clean(result.toString());
    }

    static TermDates workbook(Edition edition, byte[] file) throws IOException {
        Document sheet = null, strings = null;
        int left = 4000000, count = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(file))) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                if (++count > 128) throw new IOException("Invalid calendar package");
                byte[] data = bytes(zip, Math.min(left, 1800000));
                left -= data.length;
                String path = e.getName();
                boolean shared = "xl/sharedStrings.xml".equals(path);
                if (!shared && !"xl/worksheets/sheet1.xml".equals(path)) continue;
                Document part =
                        Jsoup.parse(
                                new String(data, StandardCharsets.UTF_8), "", Parser.xmlParser());
                if (shared) strings = part;
                else sheet = part;
            }
        }
        if (sheet == null) throw new IOException("Missing calendar worksheet");
        List<String> pool = new ArrayList<>();
        if (strings != null) for (Element part : strings.select("si")) pool.add(text(part));
        TermDates dates = new TermDates(edition);
        int month = 0;
        Pattern day =
                Pattern.compile(
                        edition.zh
                                ? "^(\\d{1,2})\\s*日\\s*(.+)$"
                                : "(?i)^[a-z]+day,?\\s*[a-z]+\\s+(\\d{1,2})\\s+(.+)$");
        for (Element row : sheet.select("sheetData > row")) {
            String label = "", event = "";
            for (Element cell : row.select("c[r]")) {
                String id = cell.attr("r");
                if (!id.matches("[BK]\\d+")) continue;
                Element value = cell.selectFirst("v");
                String s = value == null ? text(cell) : value.text();
                if ("s".equals(cell.attr("t"))) {
                    if (!s.matches("\\d{1,6}") || Integer.parseInt(s) >= pool.size())
                        throw new IOException("Invalid calendar cell");
                    s = pool.get(Integer.parseInt(s));
                }
                if (id.startsWith("B")) label = clean(s);
                else event = clean(s);
            }
            if (label.matches("\\d{1,2}\\s*月"))
                month = Integer.parseInt(label.replace("月", "").trim());
            else if (label.matches("(?i)jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec"))
                month = month(label);
            if (month == 0
                    || event.isEmpty()
                    || event.equals("辦理事項")
                    || event.equalsIgnoreCase("Event")) continue;
            Matcher match = day.matcher(event);
            if (!match.matches()) throw new IOException("Unexpected calendar row");
            dates.add(
                    LocalDate.of(
                            edition.year + (month < 8 ? 1 : 0),
                            month,
                            Integer.parseInt(match.group(1))),
                    match.group(2));
        }
        return dates.checked();
    }
}
