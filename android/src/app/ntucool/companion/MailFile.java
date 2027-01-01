package app.ntucool.companion;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.mail.internet.ContentType;
import javax.mail.internet.ParseException;

/** Consistent, local-only file recognition for MIME parts and verified Webmail downloads. */
final class MailFile {
    static final String BINARY = "application/octet-stream";
    static final String PDF = "application/pdf";

    private MailFile() {}

    // Never show an incomplete download, a sign-in page or an app installer as a document.
    // A chunked transfer must obey the same limit as one with a Content-Length header.
    static MailClient.Attachment download(
            String name,
            String type,
            String disposition,
            long size,
            InputStream in,
            BooleanSupplier cancelled)
            throws IOException, ParseException {
        if (size > MailClient.MAX_MESSAGE || size == 0 || cancelled.getAsBoolean()) return null;
        String file = name.toLowerCase(Locale.ROOT);
        if (file.endsWith(".apk")) return null;
        Charset charset = StandardCharsets.UTF_8;
        if (type != null) {
            ContentType parsed = new ContentType(type);
            type = parsed.getBaseType().toLowerCase(Locale.ROOT);
            String encoding = parsed.getParameter("charset");
            if (encoding != null && Charset.isSupported(encoding))
                charset = Charset.forName(encoding);
            if (type.equals("application/vnd.android.package-archive")
                    || type.equals("application/xhtml+xml")) return null;
            if (type.equals("text/html")
                    && (!file.matches(".*\\.html?")
                            || disposition == null
                            || !"attachment".equalsIgnoreCase(disposition.split(";", 2)[0].trim())))
                return null;
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[16384];
        for (int n; (n = in.read(buffer)) != -1; ) {
            if (cancelled.getAsBoolean() || n > MailClient.MAX_MESSAGE - bytes.size()) return null;
            bytes.write(buffer, 0, n);
        }
        if (bytes.size() == 0 || size >= 0 && bytes.size() != size || cancelled.getAsBoolean())
            return null;
        return new MailClient.Attachment(name, type, bytes.toByteArray(), charset);
    }

    static boolean pdf(byte[] data) {
        if (data == null) return false;
        int i = utf8Bom(data) ? 3 : 0;
        while (i < Math.min(1024, data.length)
                && (data[i] == '\r' || data[i] == '\n' || data[i] == ' ' || data[i] == '\t')) i++;
        return data.length - i >= 5
                && data[i] == '%'
                && data[i + 1] == 'P'
                && data[i + 2] == 'D'
                && data[i + 3] == 'F'
                && data[i + 4] == '-';
    }

    private static boolean utf8Bom(byte[] data) {
        return data.length >= 3
                && data[0] == (byte) 0xef
                && data[1] == (byte) 0xbb
                && data[2] == (byte) 0xbf;
    }

    private static boolean utf16(byte[] data) {
        return data.length >= 2
                && (data[0] == -1 && data[1] == -2 || data[0] == -2 && data[1] == -1);
    }

    static String type(String name, String declared, byte[] data) {
        String type =
                declared == null
                        ? BINARY
                        : declared.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        if (!type.matches("[a-z0-9.+_-]{1,40}/[a-z0-9.+_-]{1,96}")) type = BINARY;
        if (data == null) return type;
        // A filename alone never selects a PDF or image decoder. Schools and gateways also use
        // force-download and text/plain for binary content, so check signatures before MIME.
        if (pdf(data)) return PDF;
        String header = new String(data, 0, Math.min(data.length, 16), StandardCharsets.ISO_8859_1);
        if (header.startsWith("\u0089PNG\r\n\032\n")) return "image/png";
        if (header.startsWith("\u00ff\u00d8\u00ff")) return "image/jpeg";
        if (header.startsWith("GIF89a") || header.startsWith("GIF87a")) return "image/gif";
        if (header.startsWith("RIFF") && header.startsWith("WEBP", 8)) return "image/webp";
        if (header.startsWith("BM") && data.length > 26 && data[6] == 0 && data[7] == 0)
            return "image/bmp";
        if (header.startsWith("ftyp", 4)) {
            if (header.startsWith("avif", 8)) return "image/avif";
            if (header.startsWith("heic", 8) || header.startsWith("mif1", 8)) return "image/heif";
        }
        if ("application/x-pdf".equals(type)) return PDF;
        if ("image/jpg".equals(type)) return "image/jpeg";
        boolean generic =
                type.equals(BINARY)
                        || type.equals("application/force-download")
                        || type.equals("application/download")
                        || type.equals("binary/octet-stream")
                        || type.equals("application/x-download");
        String lower = name.toLowerCase(Locale.ROOT);
        if (header.startsWith("PK\003\004")
                && (generic
                        || type.equals("application/zip")
                        || type.equals("text/plain")
                        || type.equals("application/vnd.ms-excel") && lower.endsWith(".xlsx")))
            return BINARY;
        if (generic
                || type.startsWith("text/")
                || type.equals("application/vnd.ms-excel")
                || type.equals("application/x-mswinurl")
                || type.equals("application/internet-shortcut")
                || type.equals("application/csv")
                || type.equals("application/json")
                || type.equals("application/xhtml+xml")) {
            if (!utf16(data)) {
                for (int i = 0; i < Math.min(data.length, 8192); i++)
                    if (data[i] == 0) return BINARY;
            }
            if (lower.endsWith(".url")
                    || lower.endsWith(".webloc")
                    || type.equals("application/x-mswinurl")
                    || type.equals("application/internet-shortcut")) return "text/uri-list";
            if (lower.endsWith(".html")
                    || lower.endsWith(".htm")
                    || type.equals("application/xhtml+xml")) return "text/html";
            if (lower.endsWith(".csv") || type.equals("application/csv")) return "text/csv";
            if (lower.endsWith(".tsv")) return "text/tab-separated-values";
            if (lower.endsWith(".ics")) return "text/calendar";
            if (lower.endsWith(".vcf") || type.equals("text/x-vcard")) return "text/vcard";
            if (lower.matches(".*\\.(txt|log|md|markdown|json|xml|srt|vtt|yaml|yml)")
                    || type.equals("application/json")) return "text/plain";
        }
        return generic ? BINARY : type;
    }

    static String text(byte[] data, Charset charset, int limit) {
        if (data == null) return "";
        int offset = utf8Bom(data) ? 3 : 0;
        if (utf16(data)) charset = StandardCharsets.UTF_16;
        else if (offset != 0 || charset == null) charset = StandardCharsets.UTF_8;
        String text = new String(data, offset, Math.min(data.length - offset, limit), charset);
        return text.replaceAll("[\\p{Cf}\\x00-\\x08\\x0b\\x0c\\x0e-\\x1f\\x7f]", " ");
    }

    private static final Pattern ZONE = Pattern.compile("(?i);TZID=\"?([^;\"\\r\\n]{1,64})");
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss", Locale.ROOT)
                    .withResolverStyle(ResolverStyle.STRICT);

    private static String time(String property, String value) {
        try {
            if (value.length() == 8)
                return LocalDate.parse(value, DateTimeFormatter.BASIC_ISO_DATE).toString();
            boolean utc = value.endsWith("Z");
            String raw = utc ? value.substring(0, value.length() - 1) : value;
            Matcher zone = ZONE.matcher(property);
            String suffix = utc ? " UTC" : zone.find() ? " " + zone.group(1) : "";
            return LocalDateTime.parse(raw.length() == 13 ? raw + "00" : raw, TIME)
                            .toString()
                            .replace('T', ' ')
                    + suffix;
        } catch (java.time.DateTimeException unknown) {
            return value;
        }
    }

    // Show only human-readable fields. Never load an embedded photo, execute an alarm,
    // send an RSVP or write to the user's contacts or calendar.
    static String card(String text, boolean contact, boolean zh) {
        StringBuilder body = new StringBuilder();
        int level = 0;
        for (String line : text.replaceAll("\\r?\\n[ \\t]", "").split("[\\r\\n]+")) {
            if (body.length() > 32000) break;
            int split = line.indexOf(':');
            if (split <= 0 || split > 512) continue;
            String property = line.substring(0, split),
                    key = property.split(";", 2)[0].toUpperCase(Locale.ROOT);
            String value = line.substring(split + 1).trim();
            if (!contact && key.equals("METHOD") && value.equalsIgnoreCase("CANCEL"))
                body.append(zh ? "活動已取消\n" : "Event cancelled\n");
            if (key.equals("BEGIN")) {
                if (level > 0) level++;
                else if (contact
                        ? value.equalsIgnoreCase("VCARD")
                        : value.equalsIgnoreCase("VEVENT") || value.equalsIgnoreCase("VTODO")) {
                    level = 1;
                    if (body.length() > 0) body.append('\n');
                }
                continue;
            }
            if (key.equals("END")) {
                if (level > 0) level--;
                continue;
            }
            if (level != 1
                    || value.isEmpty()
                    || property.toUpperCase(Locale.ROOT).contains("ENCODING=")) continue;
            String label;
            switch (key.substring(key.lastIndexOf('.') + 1)) {
                case "FN":
                case "SUMMARY":
                    label = "";
                    break;
                case "ORG":
                    label = zh ? "單位" : "Organization";
                    break;
                case "TEL":
                    label = zh ? "電話" : "Phone";
                    break;
                case "EMAIL":
                    label = zh ? "信箱" : "Email";
                    break;
                case "URL":
                    label = zh ? "連結" : "Link";
                    break;
                case "LOCATION":
                    label = zh ? "地點" : "Location";
                    break;
                case "ORGANIZER":
                    label = zh ? "主辦人" : "Organizer";
                    break;
                case "DTSTART":
                    label = zh ? "開始" : "Starts";
                    value = time(property, value);
                    break;
                case "DTEND":
                    label = zh ? "結束" : "Ends";
                    value = time(property, value);
                    break;
                case "DUE":
                    label = zh ? "截止" : "Due";
                    value = time(property, value);
                    break;
                case "STATUS":
                    label = zh ? "狀態" : "Status";
                    break;
                case "DESCRIPTION":
                case "NOTE":
                    label = "";
                    break;
                default:
                    continue;
            }
            if (!label.isEmpty()) body.append(label).append("  ");
            body.append(
                            value.replace("\\n", "\n")
                                    .replace("\\N", "\n")
                                    .replace("\\,", ",")
                                    .replace("\\;", ";")
                                    .replace("\\\\", "\\"))
                    .append('\n');
        }
        return body.toString().trim();
    }

    // Never interpret a shortcut as an OS command. Only its single explicit URL is displayed.
    static MailLink shortcut(String name, String text) {
        if (text.length() > 16384) return null;
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".webloc")) {
            Element key =
                    Jsoup.parse(text, "", Parser.xmlParser()).selectFirst("plist > dict > key");
            for (; key != null; key = key.nextElementSibling()) {
                if (!key.tagName().equals("key") || !"URL".equals(key.text())) continue;
                Element value = key.nextElementSibling();
                return value != null && "string".equals(value.tagName())
                        ? MailLink.parse(value.text(), "")
                        : null;
            }
            return null;
        }
        boolean ini =
                lower.endsWith(".url")
                        || text.trim().regionMatches(true, 0, "[InternetShortcut]", 0, 18);
        boolean shortcut = false;
        for (String item : text.split("[\\r\\n]+")) {
            String line = item.trim();
            if (line.startsWith("[")) shortcut = line.equalsIgnoreCase("[InternetShortcut]");
            else if (ini && shortcut && line.regionMatches(true, 0, "URL=", 0, 4))
                return MailLink.parse(line.substring(4).trim(), "");
            else if (!ini && !line.isEmpty() && !line.startsWith("#"))
                return MailLink.parse(line, "");
        }
        return null;
    }
}
