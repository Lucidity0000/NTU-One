package app.ntucool.companion;

import android.app.Service;
import android.content.Intent;
import android.graphics.RectF;
import android.graphics.pdf.PdfRenderer;
import android.graphics.pdf.content.PdfPageLinkContent;
import android.graphics.pdf.content.PdfPageTextContent;
import android.graphics.pdf.models.PageMatchBounds;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A bound, isolated process. It receives a read-only descriptor, never the document's path, a
 * mailbox session or any app permissions. Returns page numbers, match rectangles and, only on an
 * explicit request, reviewable addresses for one page.
 */
public final class PdfSearchService extends Service {
    static final int FIND = 1, CANCEL = 2, PAGE = 3, DONE = 4, LIMITED = 5, FAILED = 6, LINKS = 7;
    static final int MAX_RESULTS = 2000;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile Scan active, links;

    @Override
    public IBinder onBind(Intent intent) {
        return new Messenger(new Handler(Looper.getMainLooper(), this::receive)).getBinder();
    }

    @SuppressWarnings("deprecation")
    private boolean receive(Message request) {
        if (request.replyTo == null) return true;
        if (request.what == CANCEL) {
            if (active != null && request.replyTo.equals(active.client)) active = null;
            if (links != null && request.replyTo.equals(links.client)) links = null;
            return true;
        }
        if (request.what != FIND && request.what != LINKS) return true;
        Bundle data = request.getData();
        ParcelFileDescriptor file = data.getParcelable("file");
        Scan next =
                new Scan(
                        request.replyTo,
                        request.arg1,
                        request.arg2,
                        request.what == LINKS ? data.getInt("page", Integer.MAX_VALUE) : -1);
        if (request.what == LINKS) links = next;
        else active = next;
        String query = data.getString("query", "");
        worker.execute(() -> next.read(file, query));
        return true;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        active = links = null;
        return false;
    }

    @Override
    public void onDestroy() {
        active = links = null;
        worker.shutdown();
        super.onDestroy();
    }

    final class Scan {
        final Messenger client;
        final int ticket, count, linkPage;
        final List<MailLink> destinations = new ArrayList<>();
        private int total;
        private final ArrayList<RectF> boxes = new ArrayList<>();

        Scan(Messenger client, int ticket, int count, int linkPage) {
            this.client = client;
            this.ticket = ticket;
            this.count = count;
            this.linkPage = linkPage;
        }

        void check() throws InterruptedIOException {
            if ((linkPage >= 0 ? links : active) != this || Thread.currentThread().isInterrupted())
                throw new InterruptedIOException();
        }

        void address(String address) {
            if (destinations.size() < MailLink.LIMIT)
                MailLink.add(destinations, MailLink.parse(address, ""));
        }

        void printed(CharSequence text) {
            if (destinations.size() < MailLink.LIMIT && text.length() <= 160000)
                MailLink.find(text, (start, end, link) -> MailLink.add(destinations, link));
        }

        void add(float left, float top, float right, float bottom) {
            if (total >= MAX_RESULTS) return;
            RectF r = new RectF(left, top, right, bottom);
            if (!r.intersect(0, 0, 1, 1) || r.isEmpty()) return;
            boxes.add(r);
            total++;
        }

        void page(int index) throws IOException {
            check();
            if (index < 0 || index >= count) throw new IOException();
            if (!boxes.isEmpty() || index % 25 == 0) send(PAGE, index);
            if (total >= MAX_RESULTS) throw new InterruptedIOException();
        }

        private void send(int what, int page) {
            if ((linkPage >= 0 ? links : active) != this) return;
            Message result = Message.obtain(null, what, ticket, page);
            if (what == PAGE) result.getData().putParcelableArrayList("bounds", boxes);
            if (what == LINKS) {
                ArrayList<String> urls = new ArrayList<>();
                for (MailLink link : destinations) urls.add(link.url);
                result.getData().putStringArrayList("urls", urls);
            }
            try {
                client.send(result);
            } catch (RemoteException gone) {
                // The viewer has left the screen. Its binding will be released.
            }
            boxes.clear();
        }

        void read(ParcelFileDescriptor file, String query) {
            try (ParcelFileDescriptor fd = file) {
                check();
                if (fd == null
                        || linkPage >= count
                        || linkPage < 0 && query.isEmpty()
                        || query.length() > 128
                        || count < 1
                        || count > 4000
                        || fd.getStatSize() > (40L << 20)) throw new IOException();
                if (Build.VERSION.SDK_INT >= 35) Platform.find(fd, query, this);
                else {
                    // The text stripper reads its glyph tables in a static initializer.
                    PDFBoxResourceLoader.init(PdfSearchService.this);
                    LegacyPdfText.find(fd, query, this);
                }
                send(linkPage >= 0 ? LINKS : DONE, count);
            } catch (Exception | LinkageError | OutOfMemoryError | StackOverflowError error) {
                send(total >= MAX_RESULTS ? LIMITED : FAILED, 0);
            }
        }
    }

    /** Keep API 35-only symbols out of the class verified on older Android releases. */
    private static final class Platform {
        static void find(ParcelFileDescriptor fd, String query, Scan scan) throws IOException {
            try (PdfRenderer renderer = new PdfRenderer(fd)) {
                if (renderer.getPageCount() != scan.count) throw new IOException();
                if (scan.linkPage >= 0) {
                    try (PdfRenderer.Page page = renderer.openPage(scan.linkPage)) {
                        for (PdfPageLinkContent link : page.getLinkContents()) {
                            scan.check();
                            if (link.getUri() != null) scan.address(link.getUri().toString());
                        }
                        int remaining = 160000;
                        for (PdfPageTextContent item : page.getTextContents()) {
                            scan.check();
                            String value = item.getText();
                            if ((remaining -= value.length()) < 0) break;
                            scan.printed(value);
                        }
                    }
                    return;
                }
                for (int i = 0; i < scan.count; i++) {
                    scan.check();
                    try (PdfRenderer.Page page = renderer.openPage(i)) {
                        float w = page.getWidth(), h = page.getHeight();
                        for (PageMatchBounds match : page.searchText(query)) {
                            List<RectF> lines = match.getBounds();
                            // Use the first line for a wrapped phrase. A union across lines
                            // would paint unrelated text and make the jump ambiguous.
                            if (!lines.isEmpty()) {
                                RectF r = lines.get(0);
                                scan.add(r.left / w, r.top / h, r.right / w, r.bottom / h);
                            }
                            if (scan.total >= MAX_RESULTS) break;
                        }
                    }
                    scan.page(i);
                }
            }
        }
    }
}
