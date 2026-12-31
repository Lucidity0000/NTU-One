package app.ntucool.companion;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class NativeOfficeTest {
    private static final String NS = "http://schemas.openxmlformats.org/";
    private static final String R = NS + "officeDocument/2006/relationships";
    private static final String WORD = "word/document.xml",
            TYPES = "[Content_Types].xml",
            DECK = "ppt/presentation.xml";

    private static byte[] zip(String... pairs) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            for (int i = 0; i < pairs.length; i += 2) {
                z.putNextEntry(new ZipEntry(pairs[i]));
                z.write(pairs[i + 1].getBytes(StandardCharsets.UTF_8));
                z.closeEntry();
            }
        }
        return out.toByteArray();
    }

    private static String types(boolean slides) {
        return "<Types xmlns='"
                + NS
                + "package/2006/content-types'><Override PartName='/"
                + (slides ? DECK : WORD)
                + "' ContentType='application/vnd.openxmlformats-officedocument."
                + (slides ? "presentationml.presentation" : "wordprocessingml.document")
                + ".main+xml'/></Types>";
    }

    private static String read(byte[] bytes, boolean slides) {
        return NativeOffice.preview(
                slides ? "a.pptx" : "a.docx", "application/octet-stream", bytes);
    }

    private static void check(boolean good) {
        if (!good) throw new AssertionError();
    }

    private static String slide(String text) {
        return "<p:sld xmlns:p='"
                + NS
                + "presentationml/2006/main' xmlns:a='"
                + NS
                + "drawingml/2006/main'>"
                + "<a:p><a:r><a:t>"
                + text
                + "</a:t></a:r></a:p></p:sld>";
    }

    private static String hyperlinks() {
        return "<Relationships xmlns='"
                + NS
                + "package/2006/relationships'>"
                + "<Relationship Id='use' Type='"
                + R
                + "/hyperlink' TargetMode='External'"
                + " Target='https://example.org/room?x=1&amp;y=2'/><Relationship Id='unused' Type='"
                + R
                + "/hyperlink' TargetMode='External' Target='https://unused.example.org/'/>"
                + "<Relationship Id='bad' Type='"
                + R
                + "/hyperlink' TargetMode='External' Target='file:///bad'/></Relationships>";
    }

    private static void spreadsheet() throws Exception {
        String ns = NS + "spreadsheetml/2006/main";
        String[] book = {
            TYPES,
            types(false)
                    .replace(WORD, "xl/workbook.xml")
                    .replace("wordprocessingml.document", "spreadsheetml.sheet"),
            "xl/workbook.xml",
            "<workbook xmlns='"
                    + ns
                    + "' xmlns:r='"
                    + R
                    + "'><sheets><sheet name='Schedule' r:id='a'/><sheet name='Private' r:id='b'"
                    + " state='veryHidden'/></sheets></workbook>",
            "xl/_rels/workbook.xml.rels",
            "<Relationships xmlns='"
                    + NS
                    + "package/2006/relationships'>"
                    + "<Relationship Id='a' Type='"
                    + R
                    + "/worksheet' Target='/xl/worksheets/sheet1.xml'/>"
                    + "<Relationship Id='b' Type='"
                    + R
                    + "/worksheet' Target='worksheets/sheet2.xml'/></Relationships>",
            "xl/sharedStrings.xml",
            "<sst xmlns='"
                    + ns
                    + "'><si><r><t>圖書</t></r><r><t>館</t></r><rPh><t>phonetic</t></rPh></si></sst>",
            "xl/worksheets/sheet1.xml",
            "<worksheet xmlns='"
                    + ns
                    + "' xmlns:r='"
                    + R
                    + "'><cols><col min='3' max='3' hidden='1'/></cols><sheetData><row><c r='A1'"
                    + " t='s'><v>0</v></c><c r='B1' t='inlineStr'><is><t>Map</t></is></c><c"
                    + " r='C1'><v>100</v></c></row><row hidden='true'><c"
                    + " r='A2'><v>52</v></c></row><row><c r='A3'><f>SUM(1,2)</f><v>3</v></c><c"
                    + " r='B3'><f>Ignored()</f></c></row></sheetData><hyperlinks><hyperlink"
                    + " ref='B1' r:id='use'/><hyperlink ref='A2' r:id='unused'/><hyperlink ref='A1'"
                    + " r:id='bad'/></hyperlinks></worksheet>",
            "xl/worksheets/_rels/sheet1.xml.rels",
            hyperlinks()
        };
        ArrayList<MailLink> links = new ArrayList<>();
        String text =
                NativeOffice.preview("schedule.xlsx", "application/octet-stream", zip(book), links);
        check("Schedule\nA1  圖書館   ·   B1  Map\nA3  3".equals(text));
        check(
                links.size() == 1
                        && links.get(0).label.equals("Map")
                        && links.get(0).url.equals("https://example.org/room?x=1&y=2"));
        links.clear();
        book[9] = book[9].replace("<v>0</v>", "<v>19</v>");
        check(
                NativeOffice.preview("schedule.xlsx", "application/octet-stream", zip(book), links)
                                == null
                        && links.isEmpty());
        book[9] = book[9].replace("<v>19</v>", "<v>0</v>");
        book[5] = book[5].replace("/xl/worksheets/sheet1.xml", "https://example.org/worksheet.xml");
        check(
                NativeOffice.preview("schedule.xlsx", "application/octet-stream", zip(book), links)
                                == null
                        && links.isEmpty());
    }

    public static void main(String[] args) throws Exception {
        String word =
                "<w:document xmlns:w='"
                        + NS
                        + "wordprocessingml/2006/main'><w:body><w:p><w:r><w:t>臺大</w:t><w:tab/><w:t>A"
                        + " &amp;"
                        + " B</w:t></w:r></w:p><w:p><w:r><w:t>Next</w:t></w:r></w:p></w:body></w:document>";
        byte[] doc = zip(TYPES, types(false), WORD, word);
        check("臺大\tA & B\nNext".equals(read(doc, false)));
        ArrayList<MailLink> links = new ArrayList<>();
        byte[] linked =
                zip(
                        TYPES,
                        types(false),
                        WORD,
                        word.replace(
                                "<w:t>Next</w:t>",
                                "<w:hyperlink xmlns:r='"
                                        + R
                                        + "' r:id='use'><w:t>Next</w:t></w:hyperlink>"),
                        "word/_rels/document.xml.rels",
                        hyperlinks());
        check(
                NativeOffice.preview("handout.docx", "application/octet-stream", linked, links)
                        .endsWith("Next"));
        check(links.size() == 1 && "Next".equals(links.get(0).label));
        check(read(doc, true) == null);
        check(read(Arrays.copyOf(doc, doc.length - 1), false) == null);
        check(
                read(
                                zip(
                                        TYPES,
                                        types(false),
                                        WORD,
                                        "<!DOCTYPE document SYSTEM 'urn:invalid'>" + word),
                                false)
                        == null);
        check(read(zip(TYPES, types(false), WORD, word + "<"), false) == null);
        check(read(zip(TYPES, types(false), WORD, word, "../bad", "a"), false) == null);
        check(
                read(
                                zip(
                                        TYPES,
                                        types(false),
                                        WORD,
                                        word.replace(
                                                "Next",
                                                new String(new char[33000]).replace('\0', 'a'))),
                                false)
                        == null);
        check(
                read(zip(TYPES, types(false), WORD, word, "word/vbaProject.bin", "demo"), false)
                        == null);
        String deck =
                "<p:presentation xmlns:p='"
                        + NS
                        + "presentationml/2006/main' xmlns:r='"
                        + R
                        + "'><p:sldIdLst>"
                        + "<p:sldId r:id='b'/><p:sldId r:id='a'/></p:sldIdLst></p:presentation>";
        String rels =
                "<Relationships xmlns='"
                        + NS
                        + "package/2006/relationships'>"
                        + "<Relationship Id='a' Type='"
                        + R
                        + "/slide' Target='slides/slide1.xml'/>"
                        + "<Relationship Id='b' Type='"
                        + R
                        + "/slide' Target='slides/slide2.xml'/></Relationships>";
        String[] parts = {
            TYPES,
            types(true),
            DECK,
            deck,
            "ppt/_rels/presentation.xml.rels",
            rels,
            "ppt/slides/slide1.xml",
            slide("Second"),
            "ppt/slides/slide2.xml",
            slide("First")
        };
        check("First\n\nSecond".equals(read(zip(parts), true)));
        String[] linkedSlides = Arrays.copyOf(parts, parts.length + 2);
        linkedSlides[9] =
                slide("First")
                        .replace(
                                "<a:t>First",
                                "<a:hlinkClick xmlns:r='" + R + "' r:id='use'/><a:t>First");
        linkedSlides[10] = "ppt/slides/_rels/slide2.xml.rels";
        linkedSlides[11] = hyperlinks();
        links.clear();
        check(
                "First\n\nSecond"
                        .equals(
                                NativeOffice.preview(
                                        "slides.pptx",
                                        "application/octet-stream",
                                        zip(linkedSlides),
                                        links)));
        check(links.size() == 1 && "example.org".equals(links.get(0).host));
        parts[5] = rels.replace("slides/slide1", "https://example.invalid/slide1");
        check(read(zip(parts), true) == null);
        spreadsheet();
        System.out.println(
                "PASS  DOCX, PPTX and XLSX text, scoped hyperlinks, hidden cells and unsafe archive"
                    + " rejection");
    }
}
