package app.ntucool.companion;

import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.DefaultHandler;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.parsers.SAXParserFactory;

/** Text only. Read selected OOXML parts in memory, without extracting paths or opening links. */
final class NativeOffice {
    private static final String PREFIX = "application/vnd.openxmlformats-officedocument.";
    private static final String DOC = PREFIX + "wordprocessingml.document",
            PPT = PREFIX + "presentationml.presentation",
            XLS = PREFIX + "spreadsheetml.sheet";
    private static final String TYPES = "[Content_Types].xml",
            WORD = "word/document.xml",
            DECK = "ppt/presentation.xml",
            BOOK = "xl/workbook.xml",
            STRINGS = "xl/sharedStrings.xml";
    private static final String NS = "http://schemas.openxmlformats.org/",
            W = NS + "wordprocessingml/2006/main",
            P = NS + "presentationml/2006/main",
            A = NS + "drawingml/2006/main",
            S = NS + "spreadsheetml/2006/main",
            R = NS + "officeDocument/2006/relationships";
    private final boolean slides, workbook;
    private final String main, type;
    private final Map<String, byte[]> parts = new HashMap<>();
    private final ArrayList<String> order = new ArrayList<>();
    private final Map<String, String> targets = new HashMap<>();
    private final Map<String, String> sheetNames = new HashMap<>();
    private final List<String> strings = new ArrayList<>();
    private final Map<String, String> captions = new HashMap<>();
    private final List<MailLink> links = new ArrayList<>();
    private final StringBuilder text = new StringBuilder();
    private final long start = System.nanoTime();
    private int events;
    private boolean declared;

    static String format(String name, String type) {
        String lower = name.toLowerCase(Locale.ROOT);
        boolean generic = "application/octet-stream".equals(type);
        if (lower.endsWith(".docx") && (generic || DOC.equals(type))) return "DOCX";
        if (lower.endsWith(".pptx") && (generic || PPT.equals(type))) return "PPTX";
        if (lower.endsWith(".xlsx") && (generic || XLS.equals(type))) return "XLSX";
        return "";
    }

    static String preview(String name, String type, byte[] data) {
        return preview(name, type, data, null);
    }

    static String preview(String name, String type, byte[] data, List<MailLink> links) {
        if (name == null || data == null || data.length < 22 || data.length > 6 * 1024 * 1024)
            return null;
        String format = format(name, type);
        if (format.isEmpty()) return null;
        try {
            NativeOffice document = new NativeOffice(format);
            String value = document.read(data);
            if (links != null) for (MailLink link : document.links) MailLink.add(links, link);
            return value;
        } catch (Exception | LinkageError invalid) {
            return null;
        }
    }

    private NativeOffice(String format) {
        slides = format.equals("PPTX");
        workbook = format.equals("XLSX");
        main = workbook ? BOOK : slides ? DECK : WORD;
        type = workbook ? XLS : slides ? PPT : DOC;
    }

    private static String relations(String path) {
        int i = path.lastIndexOf('/') + 1;
        return path.substring(0, i) + "_rels/" + path.substring(i) + ".rels";
    }

    private boolean needed(String path) {
        if (path.equals(TYPES) || path.equals(main) || path.equals(relations(main))) return true;
        if (workbook && path.equals(STRINGS)) return true;
        if (!slides && !workbook) return false;
        String prefix = workbook ? "xl/worksheets/" : "ppt/slides/";
        String item = (workbook ? "sheet" : "slide") + "[1-9][0-9]{0,6}\\.xml";
        return path.matches(prefix + item) || path.matches(prefix + "_rels/" + item + "\\.rels");
    }

    private void check(boolean ok) throws IOException {
        if (!ok
                || Thread.currentThread().isInterrupted()
                || System.nanoTime() - start > 2500000000L) throw new IOException();
    }

    private static int u16(byte[] data, int offset) {
        return (data[offset] & 255) | ((data[offset + 1] & 255) << 8);
    }

    private static int u32(byte[] data, int offset) {
        return u16(data, offset) | (u16(data, offset + 2) << 16);
    }

    // ZipInputStream checks local CRCs but accepts a missing central directory.
    // Require a complete, single-disk archive and matching central entries too.
    private void unpack(byte[] data) throws IOException {
        int end = data.length - 22;
        check(
                u32(data, 0) == 0x04034b50
                        && u32(data, end) == 0x06054b50
                        && u16(data, end + 20) == 0
                        && u32(data, end + 4) == 0
                        && u16(data, end + 8) == u16(data, end + 10));
        int count = u16(data, end + 10), central = u32(data, end + 16);
        check(
                count > 0
                        && count <= 512
                        && central > 0
                        && central < end
                        && u32(data, end + 12) == end - central);
        int decoded = 0, kept = 0;
        Map<String, ZipEntry> seen = new HashMap<>();
        byte[] buffer = new byte[8192];
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(data))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String path = entry.getName();
                check(
                        seen.size() < count
                                && path.length() <= 300
                                && !path.isEmpty()
                                && !path.startsWith("/")
                                && !path.contains("\\")
                                && !path.contains("..")
                                && !path.contains(":")
                                && !path.contains("//")
                                && path.indexOf('\0') < 0
                                && seen.put(path, entry) == null
                                && !path.toLowerCase(Locale.ROOT).endsWith("vbaproject.bin"));
                boolean keep = needed(path);
                ByteArrayOutputStream part = keep ? new ByteArrayOutputStream() : null;
                for (int n; (n = zip.read(buffer)) != -1; ) {
                    decoded += n;
                    check(decoded <= 16 * 1024 * 1024);
                    if (keep) {
                        kept += n;
                        check(kept <= 4 * 1024 * 1024 && part.size() + n <= 1536 * 1024);
                        part.write(buffer, 0, n);
                    }
                }
                if (keep) parts.put(path, part.toByteArray());
            }
        }
        check(seen.size() == count);
        for (int i = 0; i < count; i++) {
            check(
                    central + 46 <= end
                            && u32(data, central) == 0x02014b50
                            && (u16(data, central + 8) & 1) == 0);
            int len = u16(data, central + 28), at = u32(data, central + 42);
            check(
                    len <= 1200
                            && central + 46 + len <= end
                            && at >= 0
                            && at < data.length - 30
                            && u32(data, at) == 0x04034b50);
            ZipEntry entry =
                    seen.remove(new String(data, central + 46, len, StandardCharsets.UTF_8));
            check(
                    entry != null
                            && entry.getSize() == u32(data, central + 24)
                            && entry.getCompressedSize() == u32(data, central + 20)
                            && (int) entry.getCrc() == u32(data, central + 16)
                            && entry.getMethod() == u16(data, central + 10));
            central += 46 + len + u16(data, central + 30) + u16(data, central + 32);
        }
        check(central == end);
    }

    private String read(byte[] data) throws Exception {
        unpack(data);
        parse(TYPES);
        check(declared);
        if (main.equals(WORD)) content(WORD);
        else {
            parse(main);
            parse(relations(main));
            if (workbook && parts.containsKey(STRINGS)) parse(STRINGS);
            check(!order.isEmpty() && order.size() <= 200);
            Set<String> done = new HashSet<>();
            for (String id : order) {
                String target = targets.get(id);
                check(target != null && done.add(target));
                if (text.length() > 0) text.append('\n');
                if (workbook) text.append(sheetNames.get(id)).append('\n');
                content(target);
            }
        }
        String result = text.toString().trim();
        check(!result.isEmpty() && result.length() <= 32000);
        return result;
    }

    private void content(String path) throws Exception {
        // Relationship IDs are scoped to one part. Ignore unused, embedded and internal
        // targets. An external hyperlink is only returned as text for user review.
        captions.clear();
        parse(path);
        String rels = relations(path);
        if (!captions.isEmpty() && parts.containsKey(rels)) parse(rels);
    }

    private void parse(String part) throws Exception {
        byte[] raw = parts.remove(part);
        check(raw != null);
        // Decode once, strictly, and pass a character stream. Android 8's SAX parser
        // does not implement every vendor-specific disallow-doctype switch.
        String xml = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(raw)).toString();
        if (xml.startsWith("\ufeff")) xml = xml.substring(1);
        check(xml.indexOf('\0') < 0 && !xml.contains("<!DOCTYPE") && !xml.contains("<!ENTITY"));
        SAXParserFactory factory = SAXParserFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setValidating(false);
        XMLReader parser = factory.newSAXParser().getXMLReader();
        Handler handler = new Handler(part);
        parser.setEntityResolver(handler);
        parser.setContentHandler(handler);
        parser.setErrorHandler(handler);
        parser.parse(new InputSource(new StringReader(xml)));
        check(true);
    }

    private final class Handler extends DefaultHandler {
        final String part;
        int depth, collecting, list;
        int linkStart, linkDepth;
        String linkId;
        final Sheet sheet;

        Handler(String part) {
            this.part = part;
            sheet =
                    workbook && (part.equals(STRINGS) || part.startsWith("xl/worksheets/sheet"))
                            ? new Sheet(part.equals(STRINGS))
                            : null;
        }

        @Override
        public InputSource resolveEntity(String publicId, String systemId) throws SAXException {
            throw new SAXException("External entity");
        }

        private void limit(boolean ok) throws SAXException {
            if (!ok
                    || ++events > 125000
                    || text.length() > 32000
                    || Thread.currentThread().isInterrupted()
                    || System.nanoTime() - start > 2500000000L)
                throw new SAXException("Preview unavailable");
        }

        @Override
        public void startElement(String ns, String local, String qualified, Attributes attrs)
                throws SAXException {
            limit(++depth <= 80 && attrs.getLength() <= 128);
            if (part.equals(TYPES)) {
                if (depth == 1)
                    limit("Types".equals(local) && (NS + "package/2006/content-types").equals(ns));
                if ("Override".equals(local) && ("/" + main).equals(attrs.getValue("PartName"))) {
                    limit(!declared && (type + ".main+xml").equals(attrs.getValue("ContentType")));
                    declared = true;
                }
            } else if (part.equals(DECK)) {
                if (depth == 1) limit(P.equals(ns) && local.equals("presentation"));
                if (P.equals(ns) && local.equals("sldIdLst")) list = depth;
                if (list > 0 && depth == list + 1 && P.equals(ns) && local.equals("sldId")) {
                    String id = attrs.getValue(R, "id");
                    limit(id != null && id.length() <= 100 && order.size() < 200);
                    order.add(id);
                }
            } else if (part.equals(BOOK)) {
                if (depth == 1) limit(S.equals(ns) && local.equals("workbook"));
                if (S.equals(ns) && local.equals("sheets")) list = depth;
                if (list > 0 && depth == list + 1 && S.equals(ns) && local.equals("sheet")) {
                    String state = attrs.getValue("state");
                    if (state != null && !state.equals("visible")) return;
                    String id = attrs.getValue(R, "id"), name = attrs.getValue("name");
                    limit(
                            id != null
                                    && id.length() <= 100
                                    && order.size() < 200
                                    && name != null
                                    && name.length() <= 100
                                    && sheetNames.put(id, name) == null);
                    order.add(id);
                }
            } else if (part.endsWith(".rels")) {
                limit((NS + "package/2006/relationships").equals(ns));
                if (depth == 1) limit(local.equals("Relationships"));
                if (depth == 2 && local.equals("Relationship")) relationship(attrs);
            } else if (sheet != null) {
                sheet.start(ns, local, attrs);
            } else {
                if (depth == 1)
                    limit(
                            slides
                                    ? P.equals(ns) && local.equals("sld")
                                    : W.equals(ns) && local.equals("document"));
                if ((W.equals(ns) && local.equals("hyperlink"))
                        || (A.equals(ns) && local.equals("hlinkClick"))) {
                    linkId = attrs.getValue(R, "id");
                    linkDepth = depth;
                    linkStart = text.length();
                }
                if ((slides ? A : W).equals(ns)) {
                    if (local.equals("t")) collecting = depth;
                    else if (local.equals("br") || local.equals("cr")) text.append('\n');
                    else if (local.equals("tab")) text.append('\t');
                }
            }
        }

        private void relationship(Attributes attrs) throws SAXException {
            String id = attrs.getValue("Id"),
                    target = attrs.getValue("Target"),
                    kind = attrs.getValue("Type"),
                    mode = attrs.getValue("TargetMode");
            if ((slides || workbook) && part.equals(relations(main))) {
                if (!(R + (workbook ? "/worksheet" : "/slide")).equals(kind)) return;
                limit(
                        id != null
                                && id.length() <= 100
                                && target != null
                                && (mode == null || mode.equals("Internal")));
                String base = workbook ? "xl/" : "ppt/";
                String path = target.startsWith("/") ? target.substring(1) : base + target;
                limit(
                        path.matches(
                                        (workbook ? "xl/worksheets/sheet" : "ppt/slides/slide")
                                                + "[1-9][0-9]{0,6}\\.xml")
                                && targets.put(id, path) == null);
            } else if ((R + "/hyperlink").equals(kind)
                    && "External".equals(mode)
                    && captions.containsKey(id)
                    && links.size() < MailLink.LIMIT) {
                MailLink.add(links, MailLink.parse(target, captions.remove(id)));
            }
        }

        private void reference(String id, String caption) {
            if (id != null && id.length() <= 100 && captions.size() < 100)
                captions.put(id, caption);
        }

        /**
         * Preview visible Excel values. Never evaluate formulas, follow data connections or
         * substitute potentially stale formula markup for a missing cached result.
         */
        private final class Sheet {
            final boolean shared;
            final StringBuilder value = new StringBuilder();
            final Map<String, String> cells = new HashMap<>();
            final java.util.BitSet hiddenColumns = new java.util.BitSet();
            String ref, kind;
            boolean hiddenRow, inRow, hasValue, phonetic;

            Sheet(boolean shared) {
                this.shared = shared;
            }

            private boolean hidden(Attributes attrs) {
                return "1".equals(attrs.getValue("hidden"))
                        || "true".equals(attrs.getValue("hidden"));
            }

            void start(String ns, String name, Attributes attrs) throws SAXException {
                if (depth == 1) limit(S.equals(ns) && name.equals(shared ? "sst" : "worksheet"));
                if (!S.equals(ns)) return;
                if (name.equals("rPh")) phonetic = true;
                if (shared) {
                    if (name.equals("si")) value.setLength(0);
                    if (name.equals("t") && !phonetic) collecting = depth;
                } else if (name.equals("col") && hidden(attrs)) {
                    int min = Integer.parseInt(attrs.getValue("min")),
                            max = Integer.parseInt(attrs.getValue("max"));
                    limit(min > 0 && min <= max && max <= 16384);
                    hiddenColumns.set(min, max + 1);
                } else if (name.equals("row")) {
                    hiddenRow = hidden(attrs);
                    inRow = true;
                    hasValue = false;
                } else if (name.equals("c") && inRow && !hiddenRow) {
                    ref = attrs.getValue("r");
                    limit(ref != null && ref.matches("[A-Z]{1,3}[1-9][0-9]{0,6}"));
                    int col = 0;
                    for (int i = 0; ref.charAt(i) >= 'A'; i++)
                        col = col * 26 + ref.charAt(i) - 'A' + 1;
                    limit(col <= 16384);
                    if (hiddenColumns.get(col)) ref = null;
                    kind = attrs.getValue("t");
                    value.setLength(0);
                } else if (ref != null
                        && (name.equals("v")
                                || name.equals("t") && "inlineStr".equals(kind) && !phonetic))
                    collecting = depth;
                else if (name.equals("hyperlink")) {
                    String caption = cells.get(attrs.getValue("ref"));
                    if (caption != null) reference(attrs.getValue(R, "id"), caption);
                }
            }

            void end(String name) throws SAXException {
                if (name.equals("rPh")) phonetic = false;
                if (shared) {
                    if (name.equals("si")) {
                        limit(strings.size() < 20000);
                        strings.add(value.toString());
                    }
                } else if (name.equals("c") && ref != null) {
                    String cell = value.toString().trim();
                    if (!cell.isEmpty() && "s".equals(kind)) {
                        int i = Integer.parseInt(cell);
                        limit(i >= 0 && i < strings.size());
                        cell = strings.get(i).trim();
                    } else if ("b".equals(kind) && !cell.isEmpty())
                        cell = cell.equals("1") ? "TRUE" : "FALSE";
                    if (!cell.isEmpty()) {
                        if (hasValue) text.append("   ·   ");
                        text.append(ref).append("  ").append(cell);
                        cells.put(ref, cell);
                        hasValue = true;
                    }
                    ref = null;
                } else if (name.equals("row")) {
                    if (hasValue) text.append('\n');
                    inRow = false;
                }
            }
        }

        @Override
        public void characters(char[] data, int offset, int len) throws SAXException {
            if (collecting != 0 && collecting == depth) {
                if (sheet != null) {
                    limit(len <= 32000 - sheet.value.length());
                    sheet.value.append(data, offset, len);
                    return;
                }
                limit(len <= 32000 - text.length());
                text.append(data, offset, len);
            }
        }

        @Override
        public void endElement(String ns, String local, String qualified) throws SAXException {
            if (sheet != null && S.equals(ns)) sheet.end(local);
            if (depth == linkDepth) {
                reference(
                        linkId,
                        text.substring(linkStart, Math.min(linkStart + 100, text.length())));
                linkDepth = 0;
            }
            if (depth == collecting) collecting = 0;
            if (depth == list) list = 0;
            if (!workbook && local.equals("p") && (slides ? A : W).equals(ns)) text.append('\n');
            depth--;
            limit(depth >= 0);
        }
    }
}
