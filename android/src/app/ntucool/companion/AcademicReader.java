package app.ntucool.companion;

import static app.ntucool.companion.Design.*;

import android.view.Gravity;
import android.view.View;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import org.json.JSONObject;

import java.io.InputStream;

/**
 * A secure foreground reader for two Office of Academic Affairs services. Only the originating
 * WebView owns the login, cookies and browsing history. Navigation invalidates pending callbacks
 * before they can paint the wrong records.
 */
final class AcademicReader {
    final CampusActivity a;
    final FrameLayout viewport;
    final View bar;
    final String kind;
    private String source;
    private int generation;
    private ScrollView panel;
    private WebView underlying;
    private boolean website;

    AcademicReader(CampusActivity a, FrameLayout viewport, View bar, String kind) {
        this.a = a;
        this.viewport = viewport;
        this.bar = bar;
        this.kind = kind;
    }

    boolean visible() {
        return panel != null;
    }

    void reset() {
        ++generation;
        if (panel != null) viewport.removeView(panel);
        panel = null;
        if (underlying != null) {
            underlying.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
            underlying = null;
        }
        bar.setVisibility(View.VISIBLE);
    }

    private boolean valid(WebView view, String url, int token) {
        return token == generation
                && !website
                && a.active(view)
                && view.getCertificate() != null
                && url != null
                && url.equals(view.getUrl())
                && kind.equals(AcademicRecords.service(url));
    }

    void finished(WebView view, String url) {
        if (website || view == null || !kind.equals(AcademicRecords.service(url))) return;
        read(view, url, ++generation, 0, null);
    }

    void mode(WebView view) {
        a.closeSheet();
        website = visible();
        reset();
        if (!website && view != null) finished(view, view.getUrl());
    }

    private void read(WebView view, String url, int token, int round, String previous) {
        if (!valid(view, url, token)) return;
        try {
            if (source == null)
                try (InputStream in = a.getAssets().open("academic.js")) {
                    source = Board.text(in, 32000);
                }
            view.evaluateJavascript(
                    "(" + source + "\n)('" + kind + "')",
                    payload -> {
                        if (!valid(view, url, token)) return;
                        AcademicRecords data = AcademicRecords.parse(kind, payload);
                        // Wait for late tables or a stable render after the university's AJAX
                        // calls.
                        boolean stable = data != null && payload.equals(previous);
                        if (round < 5 && (!stable || (data.groups.isEmpty() && round < 3))) {
                            view.postDelayed(
                                    () -> read(view, url, token, round + 1, payload),
                                    round < 2 ? 300 : 950);
                            return;
                        }
                        if (data != null) render(view, url, token, data);
                    });
        } catch (Exception | LinkageError ignored) {
            // A changed site or a broken renderer leaves the official page usable.
        }
    }

    private void render(WebView view, String url, int token, AcademicRecords records) {
        if (!valid(view, url, token)) return;
        if (panel != null) viewport.removeView(panel);
        panel = a.place(viewport, new ScrollView(a), MATCH, MATCH, Gravity.CENTER, 0, 0);
        panel.setFillViewport(true);
        panel.setBackgroundColor(FAINT);
        underlying = view;
        view.clearFocus();
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        panel.setClickable(true);
        panel.setSaveEnabled(false);
        bar.setVisibility(View.GONE);
        int margin = Math.max(a.gutter(), (a.width() - 720) / 2);
        LinearLayout box = a.pad(a.column(), margin, 10, margin, 24);
        panel.addView(box, new FrameLayout.LayoutParams(MATCH, WRAP));
        LinearLayout tools = a.add(box, a.row());
        a.fit(tools, a.linkButton(a.t("Official page", "校方網頁"), () -> mode(view)));
        a.fill(tools, new View(a));
        if (view.canGoBack())
            a.fit(
                    tools,
                    a.tool("ArrowLeft", a.t("Previous page", "上一頁"), INK, 19, 44, view::goBack));
        a.fit(
                tools,
                a.tool(
                        "RefreshCw",
                        a.t("Refresh records", "重新整理紀錄"),
                        BLUE,
                        19,
                        44,
                        () -> {
                            reset();
                            view.reload();
                        }));
        a.space(box, 5);
        new AcademicPanel(
                a,
                box,
                records,
                index -> {
                    if (!valid(view, url, token)) return;
                    String label =
                            JSONObject.quote(records.actions.get(index))
                                    .replace("\u2028", "\\u2028")
                                    .replace("\u2029", "\\u2029");
                    int next = ++generation;
                    try {
                        view.evaluateJavascript(
                                "(" + source + "\n)('" + kind + "'," + index + "," + label + ")",
                                result -> {
                                    if (!valid(view, url, next)) return;
                                    reset();
                                    if ("true".equals(result)) {
                                        int post = generation;
                                        view.postDelayed(() -> read(view, url, post, 0, null), 500);
                                    } else
                                        a.toast(
                                                a.t(
                                                        "The page changed. Choose the section on"
                                                                + " the official page.",
                                                        "資料已更新，請在校方網頁選擇項目。"));
                                });
                    } catch (RuntimeException unavailable) {
                        reset();
                    }
                });
    }
}
