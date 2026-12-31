package app.ntucool.companion;

import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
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
