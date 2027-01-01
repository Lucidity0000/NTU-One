package app.ntucool.companion;

import static app.ntucool.companion.Design.*;

import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.List;

/** Row handles for native lists in a sheet or the main scroll view. */
final class DragRows {
    interface Move {
        void fromTo(int from, int to);
    }

    private final Design a;
    private final Move move;
    private final List<View> rows = new ArrayList<>();
    private int from = -1, to = -1;
    private ScrollView scroll;
    private float downY, lastY;
    private int initial;
    private boolean moving;
    private final int[] location = new int[2];

    DragRows(Design a, Move move) {
        this.a = a;
        this.move = move;
    }

    void add(LinearLayout line, String label) {
        add(line, line, label);
    }

    void add(View line, LinearLayout controls, String label) {
        int i = rows.size();
        rows.add(line);
        View handle =
                a.fit(
                        controls,
                        a.tool(
                                "GripVertical",
                                a.t("Move ", "移動 ") + label,
                                MUTED,
                                19,
                                44,
                                () -> menu(i)));
        handle.setOnTouchListener(
                (view, event) -> {
                    switch (event.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            if (rows.size() < 2) return false;
                            downY = lastY = event.getRawY();
                            from = to = i;
                            scroll = ancestor(line);
                            initial = scroll == null ? 0 : scroll.getScrollY();
                            moving = false;
                            view.getParent().requestDisallowInterceptTouchEvent(true);
                            view.setPressed(true);
                            return true;
                        case MotionEvent.ACTION_MOVE:
                            if (from != i) return false;
                            lastY = event.getRawY();
                            if (!moving
                                    && Math.abs(lastY - downY)
                                            > ViewConfiguration.get(a).getScaledTouchSlop()) {
                                moving = true;
                                line.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                                line.setTranslationZ(a.dp(7));
                                line.setAlpha(.8f);
                                if (scroll != null) scroll.postOnAnimation(pan);
                            }
                            if (moving) place();
                            return true;
                        case MotionEvent.ACTION_CANCEL:
                        case MotionEvent.ACTION_UP:
                            if (from != i) return false;
                            view.setPressed(false);
                            view.getParent().requestDisallowInterceptTouchEvent(false);
                            boolean drop = event.getActionMasked() == MotionEvent.ACTION_UP;
                            if (scroll != null) scroll.removeCallbacks(pan);
                            for (View row : rows) {
                                row.setTranslationY(0);
                                row.setAlpha(1);
                                row.setTranslationZ(0);
                            }
                            int target = to;
                            boolean dragged = moving;
                            moving = false;
                            from = to = -1;
                            scroll = null;
                            if (drop && !dragged) view.performClick();
                            else if (drop && i != target) move.fromTo(i, target);
                            return true;
                        default:
                            return from == i;
                    }
                });
    }

    static ScrollView ancestor(View row) {
        for (ViewParent parent = row.getParent(); parent != null; parent = parent.getParent())
            if (parent instanceof ScrollView) return (ScrollView) parent;
        return null;
    }

    private final Runnable pan =
            new Runnable() {
                public void run() {
                    if (!moving || scroll == null || !scroll.isAttachedToWindow()) return;
                    scroll.getLocationOnScreen(location);
                    float y = lastY - location[1];
                    int edge = a.dp(58);
                    int step = y < edge ? -1 : y > scroll.getHeight() - edge ? 1 : 0;
                    if (step != 0) {
                        scroll.scrollBy(0, step * a.dp(6));
                        place();
                    }
                    scroll.postOnAnimation(this);
                }
            };

    private void place() {
        View line = rows.get(from);
        float dy = lastY - downY + (scroll == null ? 0 : scroll.getScrollY() - initial);
        float shift =
                Math.max(
                        rows.get(0).getTop() - line.getTop(),
                        Math.min(dy, rows.get(rows.size() - 1).getBottom() - line.getBottom()));
        float top = line.getTop() + shift;
        float bottom = line.getBottom() + shift;
        int next = from;
        for (int i = 0; i < rows.size(); i++) {
            View row = rows.get(i);
            float middle = (row.getTop() + row.getBottom()) / 2f;
            if (i < from && top <= middle) next = Math.min(next, i);
            if (i > from && bottom >= middle) next = Math.max(next, i);
        }
        to = next;
        for (int i = 0; i < rows.size(); i++)
            rows.get(i)
                    .setTranslationY(
                            i == from
                                    ? shift
                                    : i > from && i <= to
                                            ? -line.getHeight()
                                            : i < from && i >= to ? line.getHeight() : 0);
    }

    private void menu(int i) {
        if (rows.size() < 2) return;
        PopupMenu menu = new PopupMenu(a, rows.get(i));
        if (i > 0)
            menu.getMenu()
                    .add(a.t("Move up", "上移"))
                    .setOnMenuItemClickListener(
                            item -> {
                                move.fromTo(i, i - 1);
                                return true;
                            });
        if (i + 1 < rows.size())
            menu.getMenu()
                    .add(a.t("Move down", "下移"))
                    .setOnMenuItemClickListener(
                            item -> {
                                move.fromTo(i, i + 1);
                                return true;
                            });
        menu.show();
    }
}
