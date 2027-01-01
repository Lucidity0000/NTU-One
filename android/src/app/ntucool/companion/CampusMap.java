package app.ntucool.companion;

import static app.ntucool.companion.Design.*;
import static app.ntucool.companion.MapLayers.Campus;

import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Native building directory with NTU's road map and building boundaries. */
final class CampusMap {
    private static final ExecutorService layers = Executors.newSingleThreadExecutor();
    private static final ExecutorService directory = Executors.newSingleThreadExecutor();
    private final StudentActivity a;
    private final Dialog dialog;
    private final MapLayers files;
    private final LinearLayout results, place;
    private final EditText search;
    private final Surface map;
    private final ScrollView scroll;
    private final TextView status;
    private final boolean zh;
    private CampusBuildings data;
    private Campus campus;
    private boolean initial = true, cached;

    static void show(StudentActivity a, String room) {
        new CampusMap(a, room);
    }

    private String t(String en, String tw) {
        return zh ? tw : en;
    }

    private CampusMap(StudentActivity a, String room) {
        this.a = a;
        zh = a.zh;
        files = new MapLayers(a);
        LinearLayout body =
                a.previewSheet(
                        t("Campus map", "校園地圖"),
                        a.tool(
                                "ExternalLink",
                                t("Open map.ntu.edu.tw", "開啟臺大校園地圖網站"),
                                BLUE,
                                18,
                                42,
                                () -> a.university(MyNtuSites.find("map").url)));
        dialog = a.dialog;
        LinearLayout find = a.add(body, a.pad(a.column(), 12, 7, 12, 0));
        search = a.directorySearch(find, t("Find a building or classroom", "搜尋建築物或教室"));
        search.setText(CampusBuildings.room(room));
        search.setSelection(search.length());
        FrameLayout frame = a.add(body, new FrameLayout(a), MATCH, 0, 1.75f);
        map = a.place(frame, new Surface(), MATCH, MATCH, Gravity.CENTER, 0, 0);
        LinearLayout buttons =
                a.place(
                        frame,
                        a.round(a.column(), WHITE, 12, LINE),
                        42,
                        WRAP,
                        Gravity.END | Gravity.CENTER_VERTICAL,
                        8,
                        0);
        for (String label : new String[] {"+", "−"}) {
            boolean plus = "+".equals(label);
            TextView button =
                    a.add(
                            buttons,
                            a.linkButton(
                                    label,
                                    () ->
                                            map.zoom(
                                                    plus ? 1.55f : 1 / 1.55f,
                                                    map.getWidth() / 2f,
                                                    map.getHeight() / 2f)),
                            42,
                            42);
            button.setTextSize(20);
            button.setContentDescription(plus ? t("Zoom in", "放大") : t("Zoom out", "縮小"));
        }
        a.fit(
                buttons,
                a.tool("RotateCcw", t("Reset map", "重設地圖"), BLUE, 17, 42, () -> center(campus)));
        TextView credit =
                a.place(
                        frame,
                        a.round(a.pad(a.text("map.ntu.edu.tw", 10, 600, MUTED), 6, 2), WHITE, 6, 0),
                        WRAP,
                        WRAP,
                        Gravity.START | Gravity.BOTTOM,
                        6,
                        5);
        credit.setContentDescription(
                t("Map data from National Taiwan University", "地圖資料來源：國立臺灣大學"));
        place = a.add(body, a.pad(a.column(), 14, 0));
        LinearLayout controls = a.add(body, a.pad(a.row(), 12, 0));
        status = a.fill(controls, a.truncate(a.text("", 12, 600, MUTED), 2));
        a.fit(controls, a.linkButton(t("Main", "校總區"), () -> center(Campus.MAIN)));
        a.space(controls, 7);
        a.fit(controls, a.linkButton(t("Medicine", "醫學院"), () -> center(Campus.MEDICAL)));
        a.fit(
                controls,
                a.tool(
                        "RefreshCw",
                        t("Refresh map", "更新地圖"),
                        BLUE,
                        16,
                        40,
                        () -> {
                            load(true);
                            background(campus, true);
                        }));
        a.rule(body);
        scroll = a.add(body, new ScrollView(a), MATCH, 0, 1);
        results = a.column();
        scroll.addView(results, new FrameLayout.LayoutParams(MATCH, WRAP));
        search.addTextChangedListener(
                new TextWatcher() {
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    public void onTextChanged(CharSequence s, int start, int before, int count) {}

                    public void afterTextChanged(Editable s) {
                        initial = false;
                        list(15);
                    }
                });
        search.setOnEditorActionListener(
                (v, action, event) -> {
                    if (data != null) {
                        List<CampusBuildings.Building> hits =
                                data.search(search.getText().toString(), zh);
                        if (!hits.isEmpty()) select(hits.get(0));
                    }
                    return true;
                });
        center(Campus.MAIN);
        load(false);
    }

    private boolean alive() {
        return a.dialog == dialog && !a.isDestroyed() && !a.isFinishing();
    }

    private void load(boolean refresh) {
        status.setText(t("Loading buildings…", "正在載入建築物…"));
        directory.execute(
                () -> {
                    boolean local = false;
                    if (!refresh) {
                        try {
                            CampusBuildings saved = files.buildings(true);
                            local = true;
                            boolean stale = files.stale("buildings");
                            a.runOnUiThread(() -> bind(saved, stale));
                            if (!stale) return;
                        } catch (Exception ignored) {
                        }
                    }
                    try {
                        CampusBuildings loaded = files.buildings(false);
                        a.runOnUiThread(() -> bind(loaded, false));
                    } catch (Exception unavailable) {
                        if (!local)
                            a.runOnUiThread(
                                    () -> {
                                        if (!alive()) return;
                                        status.setText(
                                                t("Offline · tap refresh to retry", "離線，請點選更新"));
                                        if (data == null) {
                                            results.removeAllViews();
                                            a.add(
                                                    results,
                                                    a.pad(
                                                            a.note(
                                                                    t(
                                                                            "Connect once to load"
                                                                                + " the building"
                                                                                + " directory. You"
                                                                                + " can also open"
                                                                                + " the full map"
                                                                                + " above.",
                                                                            "首次載入建築物清單需要網路。也可點選上方連結開啟完整地圖。")),
                                                            16,
                                                            10));
                                        }
                                    });
                    }
                });
    }

    private void bind(CampusBuildings info, boolean saved) {
        if (!alive()) return;
        data = info;
        cached = saved;
        map.setData(info);
        list(15);
    }

    private void center(Campus target) {
        map.chosen = null;
        place.removeAllViews();
        map.focusX = target == Campus.MAIN ? 80 : target.world.centerX();
        map.focusY = target == Campus.MAIN ? 0 : target.world.centerY();
        map.initialWidth = target == Campus.MAIN ? 1410 : 960;
        map.scale = 0;
        if (target != campus) background(target, false);
        map.invalidate();
    }

    private void background(Campus target, boolean refresh) {
        if (campus != target) map.bitmap = null;
        campus = target;
        layers.execute(
                () -> {
                    if (!refresh) {
                        try {
                            Bitmap saved = files.image(target, zh, true);
                            a.runOnUiThread(() -> set(target, saved));
                            if (!files.stale(files.key(target, zh))) return;
                        } catch (Exception ignored) {
                        }
                    }
                    try {
                        Bitmap layer = files.image(target, zh, false);
                        a.runOnUiThread(() -> set(target, layer));
                    } catch (Exception ignored) {
                        /* Polygons and directory work independently. */
                    }
                });
    }

    private void set(Campus target, Bitmap image) {
        if (!alive() || campus != target) return;
        map.bitmap = image;
        map.invalidate();
    }

    private void list(int limit) {
        if (data == null) return;
        results.removeAllViews();
        String query = search.getText().toString();
        List<CampusBuildings.Building> found = data.search(query, zh);
        status.setText(
                (cached ? t("Saved · ", "已儲存 · ") : "")
                        + t(
                                found.size() == 1 ? "1 building" : found.size() + " buildings",
                                found.size() + " 棟建築物"));
        if (limit == 15) scroll.scrollTo(0, 0);
        if (found.isEmpty())
            a.add(
                    results,
                    a.pad(a.note(t("No match. Try a shorter name.", "找不到結果，請試試較短的名稱。")), 14, 9));
        for (CampusBuildings.Building building : found.subList(0, Math.min(found.size(), limit))) {
            String alt = building.name(!zh);
            a.menu(
                    results,
                    "MapPin",
                    building.name(zh),
                    alt.equals(building.name(zh)) ? null : alt,
                    () -> select(building));
        }
        if (found.size() > limit)
            a.add(results, a.linkButton(t("Show more", "顯示更多"), () -> list(limit + 25)));
        if (initial && !query.trim().isEmpty() && !found.isEmpty()) {
            initial = false;
            select(found.get(0));
        }
    }

    private void select(CampusBuildings.Building b) {
        InputMethodManager ime = a.getSystemService(InputMethodManager.class);
        if (ime != null) ime.hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.clearFocus();
        place.removeAllViews();
        LinearLayout line = a.add(place, a.row());
        a.add(line, a.icon("MapPin", BLUE), 18, 18);
        a.space(line, 7);
        a.fill(line, a.truncate(a.text(b.name(zh), 15, 720, INK), 2));
        a.fit(
                line,
                a.tool(
                        "X",
                        t("Clear selection", "取消選取"),
                        MUTED,
                        17,
                        40,
                        () -> {
                            map.chosen = null;
                            place.removeAllViews();
                            map.invalidate();
                        }));
        Campus target =
                Campus.MEDICAL.world.contains(b.cx(), b.cy()) ? Campus.MEDICAL : Campus.MAIN;
        if (campus != target) background(target, false);
        map.chosen = b;
        map.focusX = b.cx();
        map.focusY = b.cy();
        map.initialWidth = Math.max(360, Math.max(b.east - b.west, b.south - b.north) * 3.6f);
        map.scale = 0;
        map.invalidate();
        map.announceForAccessibility(b.name(zh));
    }

    private final class Surface extends View {
        final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG),
                poster = new Paint(Paint.FILTER_BITMAP_FLAG);
        final Map<CampusBuildings.Building, Path> paths = new HashMap<>();
        final GestureDetector gestures;
        final ScaleGestureDetector pinch;
        Bitmap bitmap;
        float focusX, focusY, scale, initialWidth;
        CampusBuildings.Building chosen;
        boolean multi;

        Surface() {
            super(CampusMap.this.a);
            setContentDescription(
                    t(
                            "Campus map. Drag to move, pinch to zoom or choose a building from the"
                                    + " list.",
                            "校園地圖。拖曳移動，雙指縮放，也可從清單選取建築物。"));
            if (a.dark)
                poster.setColorFilter(
                        new ColorMatrixColorFilter(
                                new float[] {
                                    -.78f, 0, 0, 0, 246, 0, -.73f, 0, 0, 245, 0, 0, -.68f, 0, 240,
                                    0, 0, 0, 1, 0
                                }));
            ink.setTypeface(a.font(650));
            pinch =
                    new ScaleGestureDetector(
                            a,
                            new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                                public boolean onScale(ScaleGestureDetector e) {
                                    zoom(e.getScaleFactor(), e.getFocusX(), e.getFocusY());
                                    return true;
                                }
                            });
            gestures =
                    new GestureDetector(
                            a,
                            new GestureDetector.SimpleOnGestureListener() {
                                public boolean onDown(MotionEvent e) {
                                    return true;
                                }

                                public boolean onScroll(
                                        MotionEvent start, MotionEvent end, float dx, float dy) {
                                    if (!multi && scale > 0) {
                                        focusX += dx / scale;
                                        focusY += dy / scale;
                                        bound();
                                        invalidate();
                                    }
                                    return true;
                                }

                                public boolean onDoubleTap(MotionEvent e) {
                                    zoom(1.7f, e.getX(), e.getY());
                                    return true;
                                }

                                public boolean onSingleTapConfirmed(MotionEvent e) {
                                    if (!alive() || data == null || scale <= 0) return true;
                                    float x = focusX + (e.getX() - getWidth() / 2f) / scale;
                                    float y = focusY + (e.getY() - getHeight() / 2f) / scale;
                                    CampusBuildings.Building near = null;
                                    double shortest = a.dp(16);
                                    for (CampusBuildings.Building b : data.all) {
                                        if (b.contains(x, y)) {
                                            near = b;
                                            break;
                                        }
                                        double distance =
                                                Math.hypot(b.cx() - x, b.cy() - y) * scale;
                                        if (distance < shortest) {
                                            near = b;
                                            shortest = distance;
                                        }
                                    }
                                    if (near != null) select(near);
                                    return true;
                                }
                            });
        }

        void setData(CampusBuildings buildings) {
            paths.clear();
            for (CampusBuildings.Building b : buildings.all) {
                Path path = new Path();
                path.setFillType(Path.FillType.EVEN_ODD);
                for (float[] ring : b.rings) {
                    path.moveTo(ring[0], ring[1]);
                    for (int i = 2; i < ring.length; i += 2) path.lineTo(ring[i], ring[i + 1]);
                    path.close();
                }
                paths.put(b, path);
                if (chosen != null && chosen.zh.equals(b.zh) && Math.abs(chosen.cx() - b.cx()) < 10)
                    chosen = b;
            }
            invalidate();
        }

        private void bound() {
            RectF area = campus.world;
            if (chosen != null && !area.contains(chosen.cx(), chosen.cy())) return;
            focusX = Math.min(area.right, Math.max(area.left, focusX));
            focusY = Math.min(area.bottom, Math.max(area.top, focusY));
        }

        void zoom(float factor, float x, float y) {
            if (scale <= 0 || getWidth() <= 0) return;
            float next = Math.min(getWidth() / 95f, Math.max(getWidth() / 2600f, scale * factor));
            focusX += (x - getWidth() / 2f) * (1 / scale - 1 / next);
            focusY += (y - getHeight() / 2f) * (1 / scale - 1 / next);
            scale = next;
            bound();
            invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) multi = false;
            if (event.getPointerCount() > 1) multi = true;
            getParent().requestDisallowInterceptTouchEvent(true);
            pinch.onTouchEvent(event);
            gestures.onTouchEvent(event);
            return true;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (getWidth() <= 0 || campus == null) return;
            if (scale == 0) scale = getWidth() / initialWidth;
            float left = getWidth() / 2f - focusX * scale, top = getHeight() / 2f - focusY * scale;
            canvas.drawColor(a.dark ? 0xff101e2e : 0xfff3f7fa);
            canvas.save();
            canvas.translate(left, top);
            canvas.scale(scale, scale);
            if (bitmap != null) canvas.drawBitmap(bitmap, null, campus.world, poster);
            if (data == null) {
                canvas.restore();
                return;
            }
            List<CampusBuildings.Building> visible = new ArrayList<>();
            for (CampusBuildings.Building b : data.all) {
                if (left + b.west * scale > getWidth()
                        || left + b.east * scale < 0
                        || top + b.north * scale > getHeight()
                        || top + b.south * scale < 0) continue;
                Path path = paths.get(b);
                ink.setStyle(Paint.Style.FILL);
                ink.setColor(b == chosen ? 0xff255eda : a.dark ? 0xff385778 : 0xffbdd0e5);
                canvas.drawPath(path, ink);
                ink.setStyle(Paint.Style.STROKE);
                ink.setStrokeWidth((b == chosen ? a.dp(2) : 1f) / scale);
                ink.setColor(b == chosen ? 0xffffffff : a.dark ? 0xff6f8faf : 0xff88a6c5);
                canvas.drawPath(path, ink);
                visible.add(b);
            }
            canvas.restore();
            visible.sort(
                    (b, c) ->
                            Float.compare(
                                    (c.east - c.west) * (c.south - c.north),
                                    (b.east - b.west) * (b.south - b.north)));
            if (chosen != null && visible.remove(chosen)) visible.add(0, chosen);
            List<RectF> occupied = new ArrayList<>();
            ink.setTextAlign(Paint.Align.CENTER);
            ink.setTextSize(a.dp(11));
            int max = a.dp(118);
            for (CampusBuildings.Building b : visible) {
                float x = left + b.cx() * scale, y = top + b.cy() * scale;
                boolean selected = b == chosen;
                String name = b.name(zh).split("[/(（]")[0].trim();
                if (name.isEmpty()) continue;
                int chars = ink.breakText(name, true, max, null);
                if (chars < name.length()) name = name.substring(0, Math.max(1, chars - 1)) + "…";
                float half = ink.measureText(name) / 2 + a.dp(4);
                if (selected) y -= a.dp(18);
                RectF box = new RectF(x - half, y - a.dp(9), x + half, y + a.dp(9));
                if (!selected) {
                    if (box.left < 0
                            || box.right > getWidth() - a.dp(36)
                            || box.bottom > getHeight() - a.dp(14)
                            || box.top < 0) continue;
                    boolean collision = false;
                    for (RectF old : occupied)
                        if (RectF.intersects(box, old)) {
                            collision = true;
                            break;
                        }
                    if (collision) continue;
                }
                ink.setStyle(Paint.Style.FILL);
                ink.setColor(selected ? 0xff2052c1 : a.dark ? 0xe5172236 : 0xeaffffff);
                canvas.drawRoundRect(box, a.dp(6), a.dp(6), ink);
                ink.setColor(selected ? 0xffffffff : a.fg(INK));
                canvas.drawText(name, x, y - (ink.ascent() + ink.descent()) / 2, ink);
                box.inset(-a.dp(6), -a.dp(5));
                occupied.add(box);
                if (occupied.size() >= 18) break;
            }
        }
    }
}
