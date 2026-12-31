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
            PPT = PREFIX + "presentationml.presentation";
    private static final String TYPES = "[Content_Types].xml",
            WORD = "word/document.xml",
            DECK = "ppt/presentation.xml",
            RELS = "ppt/_rels/presentation.xml.rels";
    private static final String NS = "http://schemas.openxmlformats.org/",
            W = NS + "wordprocessingml/2006/main",
            P = NS + "presentationml/2006/main",
            A = NS + "drawingml/2006/main",
            R = NS + "officeDocument/2006/relationships";
    private final boolean slides;
    private final Map<String, byte[]> parts = new HashMap<>();
    private final ArrayList<String> order = new ArrayList<>();
    private final Map<String, String> targets = new HashMap<>();
    private final StringBuilder text = new StringBuilder();
    private final long start = System.nanoTime();
    private int events;
    private boolean declared;

    static String format(String name, String type) {
        String lower = name.toLowerCase(Locale.ROOT);
        boolean generic = "application/octet-stream".equals(type);
        if (lower.endsWith(".docx") && (generic || DOC.equals(type))) return "DOCX";
        if (lower.endsWith(".pptx") && (generic || PPT.equals(type))) return "PPTX";
        return "";
    }

    static String preview(String name, String type, byte[] data) {
        if (name == null || data == null || data.length < 22 || data.length > 6 * 1024 * 1024)
            return null;
        String format = format(name, type);
        if (format.isEmpty()) return null;
        try {
            return new NativeOffice(format.equals("PPTX")).read(data);
        } catch (Exception | LinkageError invalid) {
            return null;
        }
    }

    private NativeOffice(boolean slides) {
        this.slides = slides;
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
                boolean keep =
                        path.equals(TYPES)
                                || (slides
                                        ? path.equals(DECK)
                                                || path.equals(RELS)
                                                || path.matches(
                                                        "ppt/slides/slide[1-9][0-9]{0,6}\\.xml")
                                        : path.equals(WORD));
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
        if (!slides) parse(WORD);
        else {
            parse(DECK);
            parse(RELS);
            check(!order.isEmpty() && order.size() <= 200);
            Set<String> done = new HashSet<>();
            for (String id : order) {
                String target = targets.get(id);
                check(target != null && done.add(target));
                if (text.length() > 0) text.append('\n');
                parse(target);
            }
        }
        String result = text.toString().trim();
        check(!result.isEmpty() && result.length() <= 32000);
        return result;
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

        Handler(String part) {
            this.part = part;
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
                if ("Override".equals(local)
                        && ("/" + (slides ? DECK : WORD)).equals(attrs.getValue("PartName"))) {
                    limit(
                            !declared
                                    && ((slides ? PPT : DOC) + ".main+xml")
                                            .equals(attrs.getValue("ContentType")));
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
            } else if (part.equals(RELS)) {
                limit((NS + "package/2006/relationships").equals(ns));
                if (depth == 1) limit(local.equals("Relationships"));
                if (local.equals("Relationship") && (R + "/slide").equals(attrs.getValue("Type"))) {
                    String id = attrs.getValue("Id"), target = attrs.getValue("Target");
                    limit(
                            id != null
                                    && id.length() <= 100
                                    && target != null
                                    && attrs.getValue("TargetMode") == null
                                    && target.matches("slides/slide[1-9][0-9]{0,6}\\.xml")
                                    && targets.put(id, "ppt/" + target) == null);
                }
            } else {
                if (depth == 1)
                    limit(
                            slides
                                    ? P.equals(ns) && local.equals("sld")
                                    : W.equals(ns) && local.equals("document"));
                if ((slides ? A : W).equals(ns)) {
                    if (local.equals("t")) collecting = depth;
                    else if (local.equals("br") || local.equals("cr")) text.append('\n');
                    else if (local.equals("tab")) text.append('\t');
                }
            }
        }

        @Override
        public void characters(char[] data, int offset, int len) throws SAXException {
            if (collecting != 0 && collecting == depth) {
                limit(len <= 32000 - text.length());
                text.append(data, offset, len);
            }
        }

        @Override
        public void endElement(String ns, String local, String qualified) throws SAXException {
            if (depth == collecting) collecting = 0;
            if (depth == list) list = 0;
            if (local.equals("p") && (slides ? A : W).equals(ns)) text.append('\n');
            depth--;
            limit(depth >= 0);
        }
    }
}
