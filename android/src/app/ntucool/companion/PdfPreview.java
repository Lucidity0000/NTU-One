package app.ntucool.companion;

import static app.ntucool.companion.Design.*;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Continuous, width-fitted PDF pages for both private mail and COOL documents. */
final class PdfPreview extends FrameLayout {
    interface Source {
        ParcelFileDescriptor open() throws IOException;
    }

    // PdfRenderer allows only one open page. Opening, rendering and closing share one queue.
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private PdfRenderer document;
    private ParcelFileDescriptor searchFile;
    private final PdfSearch search;
    private Design.Overlay linkDialog;
    private int targetPage = -1;
    private RectF targetBounds;
    private volatile boolean closed;
    private final Design a;
    private final String label;
    private final ListView list;
    private final HorizontalScrollView pan;
    private final TextView counter, zoom;
    private final SeekBar seek;
    private final Pages pages = new Pages();
    private float[] ratios;
    private boolean rendering;
    private int width, current = -1;

    // Bound the cache by allocation size, not page count. Never recycle a bitmap that a
    // hardware display list may still reference.
    private final int budget = (int) Math.min(32L << 20, Runtime.getRuntime().maxMemory() / 5);
    private final LruCache<Integer, Bitmap> cache =
            new LruCache<Integer, Bitmap>(budget) {
                protected int sizeOf(Integer key, Bitmap image) {
                    return image.getAllocationByteCount();
                }
            };

    PdfPreview(Design activity, String label, int limit, Source source, Runnable unavailable) {
        this(activity, label, limit, source, unavailable, new MailLinks(activity, null));
    }

    PdfPreview(
            Design activity,
            String label,
            int limit,
            Source source,
            Runnable unavailable,
            MailLinks links) {
        super(activity);
        a = activity;
        this.label = label;
        setBackgroundColor(a.bg(FAINT));
        LinearLayout panel = a.place(this, a.column(), MATCH, MATCH, Gravity.CENTER, 0, 0);
        panel.setVisibility(INVISIBLE);
        ProgressBar loading = a.place(this, new ProgressBar(a), 32, 32, Gravity.CENTER, 0, 0);
        LinearLayout bar = a.add(panel, a.pad(a.row(), 15, 0, 10, 0));
        bar.setBackgroundColor(a.bg(WHITE));
        counter = a.fit(bar, a.text("", 14, 670, INK));
        seek = a.fill(bar, new SeekBar(a));
        seek.setContentDescription(a.t("Go to page", "跳至頁面"));
        seek.setSaveEnabled(false);
        seek.setMinimumHeight(a.dp(46));
        a.fit(
                bar,
                a.tool(
                        "Link2",
                        a.t("Links on this page", "本頁連結"),
                        BLUE,
                        20,
                        44,
                        () -> {
                            if (!closed
                                    && current >= 0
                                    && (linkDialog == null || !linkDialog.isShowing())) {
                                linkDialog =
                                        new PdfLinks(
                                                        a,
                                                        this,
                                                        links,
                                                        searchFile,
                                                        current,
                                                        ratios.length)
                                                .show();
                            }
                        }));
        search = new PdfSearch(a, this, panel, bar);
        zoom = a.fit(bar, a.linkButton(a.t("Enlarge", "放大"), this::toggleZoom));
        zoom.setMinHeight(a.dp(46));
        a.rule(panel);

        pan =
                a.add(
                        panel,
                        new HorizontalScrollView(a) {
                            @Override
                            protected void onSizeChanged(int w, int h, int oldw, int oldh) {
                                super.onSizeChanged(w, h, oldw, oldh);
                                // Read the old center before ListView lays out the new rows.
                                if (w != oldw) resize();
                            }
                        },
                        MATCH,
                        0,
                        1);
        // A horizontal scroller measures its direct child with unbounded width. Give
        // the list an explicit width inside the frame, even when enlarged.
        FrameLayout frame = new FrameLayout(a);
        pan.addView(frame, new LayoutParams(WRAP, MATCH));
        list = new ListView(a);
        frame.addView(list, new LayoutParams(1, MATCH));
        list.setDivider(new ColorDrawable(a.bg(LINE)));
        list.setDividerHeight(a.dp(8));
        list.setSaveEnabled(false);
        list.setSelector(new ColorDrawable(CLEAR));
        list.setRecyclerListener(v -> ((PageView) v).image.setImageDrawable(null));

        Runnable open =
                () -> {
                    try {
                        ParcelFileDescriptor fd = source.open();
                        try {
                            // Rendering remains available if no additional descriptor is available.
                            try {
                                searchFile = fd.dup();
                            } catch (IOException ignored) {
                            }
                            document = new PdfRenderer(fd);
                        } finally {
                            if (document == null) fd.close();
                        }
                        int count = document.getPageCount();
                        if (count < 1 || count > limit) throw new IOException();
                        if (closed) return;
                        Bitmap first = render(0);
                        if (first == null && count == 1) throw new IOException();
                        a.runOnUiThread(
                                () -> {
                                    if (closed) return;
                                    ratios = new float[count];
                                    remember(0, first);
                                    removeView(loading);
                                    panel.setVisibility(VISIBLE);
                                    show(count);
                                });
                    } catch (Exception | LinkageError | OutOfMemoryError failed) {
                        a.runOnUiThread(
                                () -> {
                                    if (closed) return;
                                    close();
                                    unavailable.run();
                                });
                    }
                };
        // A dialog can be dismissed before its first traversal. Defer the worker and
        // file until the view is attached, when a matching detach is guaranteed.
        post(
                () -> {
                    if (!closed) worker.execute(open);
                });
    }

    private void show(int count) {
        search.ready(searchFile, count);
        seek.setMax(count - 1);
        if (count < 3) seek.setVisibility(INVISIBLE);
        seek.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    public void onStartTrackingTouch(SeekBar bar) {}

                    public void onStopTrackingTouch(SeekBar bar) {}

                    public void onProgressChanged(SeekBar bar, int page, boolean fromUser) {
                        if (fromUser) {
                            targetPage = -1;
                            list.setSelectionFromTop(page, 0);
                        }
                    }
                });
        list.setOnScrollListener(
                new AbsListView.OnScrollListener() {
                    public void onScrollStateChanged(AbsListView view, int state) {
                        if (state == SCROLL_STATE_TOUCH_SCROLL) targetPage = -1;
                    }

                    public void onScroll(AbsListView view, int first, int visible, int total) {
                        if (visible < 1 || closed) return;
                        int index = list.pointToPosition(0, list.getHeight() / 2);
                        if (index < 0) index = first;
                        if (!list.canScrollVertically(-1)) index = 0;
                        else if (!list.canScrollVertically(1)) index = count - 1;
                        if (current != index) {
                            current = index;
                            counter.setText((index + 1) + " / " + count);
                            counter.setContentDescription(pageName(index));
                        }
                        if (!seek.isPressed() && seek.getProgress() != index)
                            seek.setProgress(index);
                        requestPages();
                    }
                });
        resize();
        list.setAdapter(pages);
    }

    private String pageName(int index) {
        return a.zh
                ? "第 " + (index + 1) + " 頁，共 " + ratios.length + " 頁"
                : "Page " + (index + 1) + " of " + ratios.length;
    }

    void redrawMatches() {
        for (int i = 0; i < list.getChildCount(); i++) list.getChildAt(i).invalidate();
    }

    void clearJump() {
        targetPage = -1;
        redrawMatches();
    }

    void jump(int page, RectF bounds) {
        if (closed || ratios == null) return;
        // Heights are learned lazily. Revisit the target once a placeholder has real dimensions.
        targetPage = ratios[page] == 0 ? page : -1;
        targetBounds = bounds;
        int y = Math.round(height(page) * bounds.centerY());
        list.setSelectionFromTop(page, list.getHeight() / 2 - y);
        pan.scrollTo(Math.round(width * bounds.centerX()) - pan.getWidth() / 2, 0);
        redrawMatches();
    }

    private void toggleZoom() {
        zoom.setSelected(!zoom.isSelected());
        zoom.setText(zoom.isSelected() ? a.t("Fit to width", "符合寬度") : a.t("Enlarge", "放大"));
        zoom.setContentDescription(zoom.getText());
        resize();
    }

    private void resize() {
        int next = pan.getWidth() * (zoom.isSelected() ? 2 : 1);
        if (next <= 0 || next == width) return;
        int index = current;
        View anchor = list.getChildAt(index - list.getFirstVisiblePosition());
        boolean atTop = !list.canScrollVertically(-1);
        int center = atTop ? 0 : list.getHeight() / 2;
        float fraction =
                anchor == null ? 0 : (float) (center - anchor.getTop()) / anchor.getHeight();
        width = next;
        list.setLayoutParams(new LayoutParams(width, MATCH));
        if (!zoom.isSelected()) pan.scrollTo(0, 0);
        if (anchor == null) return;

        // ListView restores the old absolute offset during a resize. Re-anchor the
        // same point on the page after it has measured the new rows, before drawing.
        pages.notifyDataSetChanged();
        ViewTreeObserver tree = list.getViewTreeObserver();
        tree.addOnPreDrawListener(
                new ViewTreeObserver.OnPreDrawListener() {
                    private boolean retried;

                    public boolean onPreDraw() {
                        // A size change during layout can take an extra pass to
                        // reach the list. Earlier offsets get overwritten by ListView.
                        if (!retried && !closed && width == next && list.getWidth() != next) {
                            retried = true;
                            list.requestLayout();
                            return false;
                        }
                        tree.removeOnPreDrawListener(this);
                        if (closed || width != next) return true;
                        int target = atTop ? 0 : list.getHeight() / 2;
                        list.setSelectionFromTop(
                                index, target - Math.round(fraction * height(index)));
                        return false;
                    }
                });
    }

    private int height(int index) {
        float ratio = ratios[index] == 0 ? ratios[0] : ratios[index];
        if (ratio < 0) return a.dp(96);
        return Math.max(a.dp(48), Math.min(8 * pan.getWidth(), Math.round(width * ratio)));
    }

    private Bitmap render(int index) {
        try (PdfRenderer.Page page = document.openPage(index)) {
            int w = page.getWidth(), h = page.getHeight();
            if (w < 1 || h < 1 || w > 20000 || h > 20000) return null;
            // Allow space for three typical pages, including on lower-memory phones.
            double scale = Math.min(3d, 1920d / Math.max(w, h));
            scale = Math.min(scale, Math.sqrt(budget / (12d * w * h)));
            Bitmap image =
                    Bitmap.createBitmap(
                            Math.max(1, (int) (w * scale)),
                            Math.max(1, (int) (h * scale)),
                            Bitmap.Config.ARGB_8888);
            image.eraseColor(WHITE);
            page.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            return image;
        } catch (Exception | LinkageError | OutOfMemoryError invalid) {
            return null;
        }
    }

    private void remember(int index, Bitmap image) {
        ratios[index] = image == null ? -1 : (float) image.getHeight() / image.getWidth();
        if (image != null) cache.put(index, image);
    }

    // Choose work from the current viewport after each render. A fast fling cannot build
    // a backlog. Render one additional page ahead once all visible pages are ready.
    private void requestPages() {
        if (closed || rendering || list.getChildCount() == 0) return;
        for (int n = 0; n <= list.getChildCount(); n++) {
            int index = list.getFirstVisiblePosition() + n;
            if (index >= ratios.length) return;
            PageView cell = (PageView) list.getChildAt(n);
            if (ratios[index] < 0 || (cell != null && cell.image.getDrawable() != null)) continue;
            Bitmap cached = cache.get(index);
            if (cached != null) {
                if (cell != null) cell.bind(index, cached);
                continue;
            }
            rendering = true;
            worker.execute(
                    () -> {
                        if (closed) return;
                        Bitmap image = render(index);
                        a.runOnUiThread(() -> display(index, image));
                    });
            return;
        }
    }

    private void display(int index, Bitmap image) {
        if (closed) return;
        rendering = false;
        remember(index, image);
        int first = list.getFirstVisiblePosition();
        PageView cell = (PageView) list.getChildAt(index - first);
        if (cell != null && cell.index == index) {
            // At the end ListView fills the viewport backwards. If an earlier placeholder
            // grows into a portrait page, keep it from pushing the last page off screen.
            int last = ratios.length - 1;
            boolean pinEnd =
                    index < last
                            && cell.getHeight() != height(index)
                            && list.canScrollVertically(-1)
                            && !list.canScrollVertically(1);
            cell.bind(index, image);
            if (pinEnd) list.setSelectionFromTop(last, 0);
        }
        if (targetPage == index) jump(index, targetBounds);
        requestPages();
    }

    private final class PageView extends FrameLayout {
        final ImageView image = new ImageView(a);
        final TextView status = a.note("");
        int index = -1;

        PageView() {
            super(a);
            setBackgroundColor(WHITE);
            addView(image, new LayoutParams(MATCH, MATCH));
            addView(status, new LayoutParams(WRAP, WRAP, Gravity.CENTER));
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            search.draw(canvas, image, index);
        }

        void bind(int position, Bitmap bitmap) {
            index = position;
            int h = height(position);
            if (getLayoutParams() == null || getLayoutParams().height != h)
                setLayoutParams(new AbsListView.LayoutParams(MATCH, h));
            // setImageBitmap(null) installs a non-null, empty BitmapDrawable.
            if (bitmap == null) image.setImageDrawable(null);
            else image.setImageBitmap(bitmap);
            String name = pageName(position);
            if (ratios[position] < 0) name += a.t(" · Preview unavailable", " · 無法預覽");
            status.setVisibility(bitmap == null ? VISIBLE : GONE);
            if (bitmap == null) status.setText(name);
            setContentDescription(label + " · " + name);
        }
    }

    private final class Pages extends BaseAdapter {
        public int getCount() {
            return ratios.length;
        }

        public Integer getItem(int index) {
            return index;
        }

        public long getItemId(int index) {
            return index;
        }

        public View getView(int index, View recycled, ViewGroup parent) {
            PageView cell = recycled == null ? new PageView() : (PageView) recycled;
            cell.bind(index, cache.get(index));
            return cell;
        }
    }

    private void close() {
        if (closed) return;
        closed = true;
        search.close();
        cache.evictAll();
        list.setAdapter(null);
        worker.execute(
                () -> {
                    if (searchFile != null) {
                        try {
                            searchFile.close();
                        } catch (IOException ignored) {
                        }
                    }
                    if (document != null) document.close();
                });
        worker.shutdown();
    }

    @Override
    protected void onDetachedFromWindow() {
        close();
        super.onDetachedFromWindow();
    }
}
