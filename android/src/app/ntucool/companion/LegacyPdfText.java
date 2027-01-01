package app.ntucool.companion;

import android.graphics.RectF;
import android.os.ParcelFileDescriptor;

import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDAction;
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI;
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import com.tom_roush.pdfbox.text.PDFTextStripper;
import com.tom_roush.pdfbox.text.TextPosition;

import java.io.IOException;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Text and glyph locations for Android 8–14. Only loaded in the isolated search process. */
final class LegacyPdfText extends PDFTextStripper {
    private final PdfSearchService.Scan scan;
    private final Pattern pattern;
    private final StringBuilder line = new StringBuilder();
    private final List<TextPosition> positions = new ArrayList<>();
    private int glyphs;

    static void find(ParcelFileDescriptor fd, String query, PdfSearchService.Scan scan)
            throws IOException {
        long bytes = Math.min(80L << 20, Runtime.getRuntime().maxMemory() / 2);
        try (ParcelFileDescriptor.AutoCloseInputStream stream =
                new ParcelFileDescriptor.AutoCloseInputStream(fd)) {
            stream.getChannel().position(0);
            try (PDDocument doc =
                    PDDocument.load(stream, MemoryUsageSetting.setupMainMemoryOnly(bytes))) {
                if (doc.isEncrypted() || doc.getNumberOfPages() != scan.count)
                    throw new IOException();
                scan.check();
                if (scan.linkPage >= 0) {
                    for (PDAnnotation item : doc.getPage(scan.linkPage).getAnnotations()) {
                        scan.check();
                        if (!(item instanceof PDAnnotationLink)
                                || item.isHidden()
                                || item.isInvisible()
                                || item.isNoView()) continue;
                        PDAction action = ((PDAnnotationLink) item).getAction();
                        if (action instanceof PDActionURI)
                            scan.address(((PDActionURI) action).getURI());
                    }
                }
                new LegacyPdfText(scan, query).writeText(doc, new StringWriter());
            }
        }
    }

    private LegacyPdfText(PdfSearchService.Scan scan, String query) throws IOException {
        this.scan = scan;
        pattern =
                Pattern.compile(
                        query, Pattern.LITERAL | Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        setSortByPosition(true);
        setShouldSeparateByBeads(false);
        if (scan.linkPage >= 0) {
            setStartPage(scan.linkPage + 1);
            setEndPage(scan.linkPage + 1);
        } else setEndPage(scan.count);
    }

    @Override
    protected void startPage(PDPage page) throws IOException {
        scan.check();
        glyphs = 0;
        line.setLength(0);
        positions.clear();
    }

    @Override
    protected void processTextPosition(TextPosition glyph) {
        // The superclass groups and sorts text. Bound that work before it builds a large page.
        if (++glyphs > 80000) throw new IllegalArgumentException();
        super.processTextPosition(glyph);
    }

    @Override
    protected void writeString(String text, List<TextPosition> glyphs) throws IOException {
        scan.check();
        for (TextPosition glyph : glyphs) {
            String value = glyph.getUnicode();
            if (value == null) continue;
            if (line.length() + value.length() > 160000) throw new IOException();
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                if (Character.isWhitespace(c) || Character.isSpaceChar(c)) writeWordSeparator();
                else {
                    line.append(c);
                    positions.add(glyph);
                }
            }
        }
    }

    @Override
    protected void writeLineSeparator() {
        writeWordSeparator();
    }

    @Override
    protected void writeWordSeparator() {
        if (line.length() != 0 && line.charAt(line.length() - 1) != ' ') {
            line.append(' ');
            positions.add(null);
        }
    }

    @Override
    protected void endPage(PDPage page) throws IOException {
        if (scan.linkPage >= 0) {
            scan.printed(line);
            return;
        }
        PDRectangle crop = page.getCropBox();
        boolean rotated = page.getRotation() % 180 != 0;
        float width = rotated ? crop.getHeight() : crop.getWidth();
        float height = rotated ? crop.getWidth() : crop.getHeight();
        Matcher matches = pattern.matcher(line);
        while (matches.find()) {
            RectF found = new RectF();
            for (int i = matches.start(); i < matches.end(); i++) {
                TextPosition glyph = positions.get(i);
                if (glyph == null) continue;
                float x = glyph.getX(), y = glyph.getY();
                float h = Math.max(1, glyph.getHeight());
                if (!found.isEmpty() && y - h > found.bottom) break;
                found.union(x, y - h * 1.2f, x + Math.max(1, glyph.getWidth()), y + h * .2f);
            }
            scan.add(
                    found.left / width,
                    found.top / height,
                    found.right / width,
                    found.bottom / height);
        }
        scan.page(getCurrentPageNo() - 1);
    }
}
