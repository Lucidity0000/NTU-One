package app.ntucool.companion;

import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;

/**
 * Vertical drag from the top only. Horizontal course strips and the calendar retain their gestures.
 */
final class PullScroll extends ScrollView {
    private final StudentActivity a;
    private final int slop;
    private float startX, startY;
    private boolean candidate, pulling, armed;
    private final View indicator;
    private final int threshold;

    PullScroll(StudentActivity student, View indicator) {
        super(student);
        a = student;
        this.indicator = indicator;
        slop = ViewConfiguration.get(a).getScaledTouchSlop();
        threshold = a.dp(82);
    }

    private boolean swipeCandidate, swiping;
    private float downX, downY;

    // A horizontal strip owns the gesture all the way to its edge. Nested fields and
    // WebViews must retain text selection, scrolling and pinch gestures too.
    private static boolean reserved(View view, float x, float y) {
        if (view instanceof EditText
                || view instanceof android.webkit.WebView
                || view instanceof android.widget.SeekBar) return true;
        if (view instanceof HorizontalScrollView
                && (view.canScrollHorizontally(-1) || view.canScrollHorizontally(1))) return true;
        if (!(view instanceof ViewGroup)) return false;
        ViewGroup group = (ViewGroup) view;
        for (int i = group.getChildCount() - 1; i >= 0; i--) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != VISIBLE) continue;
            float cx = x + group.getScrollX() - child.getX();
            float cy = y + group.getScrollY() - child.getY();
            if (cx >= 0
                    && cy >= 0
                    && cx < child.getWidth()
                    && cy < child.getHeight()
                    && reserved(child, cx, cy)) return true;
        }
        return false;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            swiping = false;
            downX = e.getX();
            downY = e.getY();
            swipeCandidate =
                    downX > a.dp(21)
                            && downX < getWidth() - a.dp(21)
                            && !reserved(this, downX, downY);
        }
        float dx = e.getX() - downX, dy = Math.abs(e.getY() - downY);
        int direction = dx < 0 ? 1 : -1;
        if (e.getPointerCount() > 1 || pulling || action == MotionEvent.ACTION_CANCEL)
            swipeCandidate = false;
        if (!swiping && swipeCandidate && action == MotionEvent.ACTION_MOVE) {
            if (e.getEventTime() - e.getDownTime() >= ViewConfiguration.getLongPressTimeout()
                    || (dy > slop && dy * 1.6f >= Math.abs(dx))) swipeCandidate = false;
            else if (Math.abs(dx) > 2 * slop
                    && Math.abs(dx) > dy * 1.8f
                    && !a.navigation.adjacent(direction).isEmpty()) {
                MotionEvent cancel = MotionEvent.obtain(e);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
                swiping = true;
            }
        }
        if (!swiping) return super.dispatchTouchEvent(e);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            swiping = false;
            if (swipeCandidate
                    && Math.abs(dx) >= Math.max(a.dp(58), Math.min(a.dp(115), getWidth() * .20f))
                    && Math.abs(dx) > dy * 1.7f
                    && a.scroll == this) a.navigation.swipe(direction);
        }
        return true;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                candidate = a.canPull() && !canScrollVertically(-1);
                pulling = false;
                startX = e.getX();
                startY = e.getY();
                break;
            case MotionEvent.ACTION_MOVE:
                if (begin(e)) return true;
                break;
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_UP:
                candidate = false;
                break;
        }
        return super.onInterceptTouchEvent(e);
    }

    private boolean begin(MotionEvent e) {
        if (!candidate) return false;
        float dx = Math.abs(e.getX() - startX), dy = e.getY() - startY;
        if (e.getPointerCount() != 1
                || dy < -slop
                || dx > slop && dx > dy
                || canScrollVertically(-1)) candidate = false;
        else if (dy > slop && dy > dx * 1.5f) {
            pulling = true;
            armed = false;
            indicator.animate().cancel();
            indicator.setVisibility(VISIBLE);
            move(dy);
            return true;
        }
        return false;
    }

    private void move(float dy) {
        if (dy >= threshold && !armed)
            performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
        armed = dy >= threshold;
        float pct = Math.max(0f, Math.min(1.35f, dy / threshold));
        indicator.setAlpha(Math.min(1, pct * 1.5f));
        indicator.setTranslationY(a.dp(-44 + 56 * pct));
        indicator.setRotation(270 * pct);
        getChildAt(0).setTranslationY(a.dp(43 * pct));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        // On blank space the ScrollView itself receives DOWN, with no child to intercept.
        if (!pulling && e.getActionMasked() == MotionEvent.ACTION_MOVE && begin(e)) {
            MotionEvent cancel = MotionEvent.obtain(e);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.onTouchEvent(cancel);
            cancel.recycle();
        }
        if (!pulling) return super.onTouchEvent(e);
        int action = e.getActionMasked();
        float dy = e.getY() - startY;
        if (action == MotionEvent.ACTION_MOVE && e.getPointerCount() == 1) move(dy);
        else if (action == MotionEvent.ACTION_UP
                || action == MotionEvent.ACTION_CANCEL
                || e.getPointerCount() > 1) {
            pulling = candidate = false;
            getChildAt(0).animate().translationY(0).setDuration(160).start();
            indicator
                    .animate()
                    .alpha(0)
                    .translationY(-a.dp(48))
                    .setDuration(145)
                    .withEndAction(() -> indicator.setVisibility(INVISIBLE))
                    .start();
            if (action == MotionEvent.ACTION_UP && dy >= threshold && a.canPull()) a.pull();
        }
        return true;
    }
}
