package app.ntucool.companion;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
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

    public static void main(String[] args) throws Exception {
        String word =
                "<w:document xmlns:w='"
                        + NS
                        + "wordprocessingml/2006/main'><w:body><w:p><w:r><w:t>臺大</w:t><w:tab/><w:t>A"
                        + " &amp;"
                        + " B</w:t></w:r></w:p><w:p><w:r><w:t>Next</w:t></w:r></w:p></w:body></w:document>";
        byte[] doc = zip(TYPES, types(false), WORD, word);
        check("臺大\tA & B\nNext".equals(read(doc, false)));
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
        parts[5] = rels.replace("slides/slide1", "https://example.invalid/slide1");
        check(read(zip(parts), true) == null);
        System.out.println("PASS  DOCX paragraphs, PPTX slide order and unsafe archive rejection");
    }
}
