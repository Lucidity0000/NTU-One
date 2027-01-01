package app.ntucool.companion;

import static app.ntucool.companion.Board.str;

import android.graphics.Canvas;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.DragEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** A local drag moves one course into a slot. Only a successful drop changes the planner. */
final class CourseGrid implements View.OnDragListener {
    private final StudentActivity a;
    private final Board board;
    private final ScrollView scroll;
    private final List<JSONObject> courses;
    private final List<View> cards = new ArrayList<>();
    private final List<Rect> slots = new ArrayList<>();
    private int from = -1, target = -1, step;
    private float x, y;

    CourseGrid(StudentActivity a, List<JSONObject> courses) {
        this.a = a;
        this.courses = courses;
        board = a.board;
        scroll = a.scroll;
        scroll.setOnDragListener(this);
    }

    private boolean active() {
        return a.board == board
                && a.scroll == scroll
                && a.dialog == null
                && !a.isFinishing()
                && scroll.isAttachedToWindow();
    }

    private boolean move(int source, int destination) {
        if (!active() || source < 0 || source >= cards.size()) return false;
        JSONObject course = courses.get(source);
        if (!board.moveCourse(str(course, "id"), destination)) return false;
        a.save();
        // Finish dispatching the drop before replacing the grid.
        scroll.post(
                () -> {
                    if (active()) {
                        a.render(true);
                        a.scroll.announceForAccessibility(
                                a.label(course)
                                        + a.t(" moved to position ", " 已移至第 ")
                                        + (destination + 1)
                                        + a.t("", " 位"));
                    }
                });
        return true;
    }

    void bind(LinearLayout row, View card) {
        int index = cards.size();
        cards.add(card);
        // Adjacent cards can slide between rows as the drop position changes.
        row.setClipChildren(false);
        card.setOnLongClickListener(v -> start(index));
        card.setAccessibilityDelegate(
                new View.AccessibilityDelegate() {
                    @Override
                    public void onInitializeAccessibilityNodeInfo(
                            View host, AccessibilityNodeInfo info) {
                        super.onInitializeAccessibilityNodeInfo(host, info);
                        if (index > 0)
                            info.addAction(
                                    new AccessibilityNodeInfo.AccessibilityAction(
                                            R.id.move_course_earlier,
                                            a.t("Move course earlier", "將課程往前移")));
                        if (index + 1 < courses.size())
                            info.addAction(
                                    new AccessibilityNodeInfo.AccessibilityAction(
                                            R.id.move_course_later,
                                            a.t("Move course later", "將課程往後移")));
                    }

                    @Override
                    public boolean performAccessibilityAction(View host, int action, Bundle args) {
                        if (action == R.id.move_course_earlier) return move(index, index - 1);
                        if (action == R.id.move_course_later) return move(index, index + 1);
                        return super.performAccessibilityAction(host, action, args);
                    }
                });
    }

    private boolean start(int index) {
        if (!active() || from >= 0 || cards.size() < 2) return false;
        int[] base = new int[2], loc = new int[2];
        scroll.getLocationInWindow(base);
        slots.clear();
        for (View card : cards) {
            card.getLocationInWindow(loc);
            int left = loc[0] - base[0], top = loc[1] - base[1] + scroll.getScrollY();
            slots.add(new Rect(left, top, left + card.getWidth(), top + card.getHeight()));
        }
        from = target = index;
        View card = cards.get(from);
        // No clip data, URI, global flag or course data crosses the app boundary.
        boolean started =
                card.startDragAndDrop(
                        null,
                        new View.DragShadowBuilder(card) {
                            @Override
                            public void onProvideShadowMetrics(Point size, Point touch) {
                                size.set(
                                        Math.round(card.getWidth() * .8f),
                                        Math.round(card.getHeight() * .8f));
                                touch.set(size.x / 2, size.y / 2);
                            }

                            @Override
                            public void onDrawShadow(Canvas canvas) {
                                canvas.scale(.8f, .8f);
                                super.onDrawShadow(canvas);
                            }
                        },
                        this,
                        0);
        if (started) card.setAlpha(.2f);
        else from = target = -1;
        return started;
    }

    private int nearest() {
        float top = y + scroll.getScrollY();
        if (top < slots.get(0).top - a.dp(12)
                || top > slots.get(slots.size() - 1).bottom + a.dp(12)) return -1;
        float distance = Float.MAX_VALUE;
        int closest = -1;
        for (int i = 0; i < slots.size(); i++) {
            Rect r = slots.get(i);
            float dx = r.centerX() - x, dy = r.centerY() - top;
            float d = dx * dx + dy * dy;
            if (d < distance) {
                distance = d;
                closest = i;
            }
        }
        return closest;
    }

    private void preview(int to) {
        if (target == to) return;
        target = to;
        for (int i = 0; i < cards.size(); i++) {
            int slot = i;
            if (i == from) slot = to;
            else if (i > from && i <= to) slot--;
            else if (i < from && i >= to) slot++;
            Rect start = slots.get(i), end = slots.get(slot);
            cards.get(i)
                    .animate()
                    .translationX(end.left - start.left)
                    .translationY(end.top - start.top)
                    .setDuration(120)
                    .start();
        }
    }

    private final Runnable autoScroll =
            new Runnable() {
                @Override
                public void run() {
                    if (from < 0 || !active() || step == 0 || !scroll.canScrollVertically(step))
                        return;
                    scroll.scrollBy(0, step);
                    int index = nearest();
                    if (index >= 0) preview(index);
                    scroll.postOnAnimation(this);
                }
            };

    private void scrollByEdge(int amount) {
        if (step == amount) return;
        step = amount;
        scroll.removeCallbacks(autoScroll);
        if (step != 0) scroll.postOnAnimation(autoScroll);
    }

    @Override
    public boolean onDrag(View view, DragEvent event) {
        if (event.getLocalState() != this || from < 0) return false;
        switch (event.getAction()) {
            case DragEvent.ACTION_DRAG_LOCATION:
            case DragEvent.ACTION_DROP:
                if (!active()) return false;
                x = event.getX();
                y = event.getY();
                int index = nearest();
                if (event.getAction() == DragEvent.ACTION_DROP) {
                    scrollByEdge(0);
                    return index >= 0 && move(from, index);
                }
                preview(index < 0 ? from : index);
                int edge = a.dp(54), speed = a.dp(7);
                scrollByEdge(y < edge ? -speed : y > scroll.getHeight() - edge ? speed : 0);
                break;
            case DragEvent.ACTION_DRAG_EXITED:
                scrollByEdge(0);
                preview(from);
                break;
            case DragEvent.ACTION_DRAG_ENDED:
                scrollByEdge(0);
                if (!event.getResult()) preview(from);
                cards.get(from).setAlpha(1f);
                from = target = -1;
                break;
        }
        return true;
    }
}
