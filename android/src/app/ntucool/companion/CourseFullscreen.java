package app.ntucool.companion;

import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebChromeClient.CustomViewCallback;
import android.widget.FrameLayout;

/** Full-window playback for COOL embeds. Preserve Android navigation and a native exit control. */
final class CourseFullscreen {
    private final CampusActivity a;
    private FrameLayout overlay;
    private CustomViewCallback callback;

    CourseFullscreen(CampusActivity a) {
        this.a = a;
    }

    void show(View view, CustomViewCallback done) {
        if (overlay != null || view == null || view.getParent() != null) {
            done.onCustomViewHidden();
            return;
        }
        callback = done;
        overlay =
                a.place(
                        a.shell,
                        new FrameLayout(a),
                        Design.MATCH,
                        Design.MATCH,
                        Gravity.CENTER,
                        0,
                        0);
        overlay.setClickable(true);
        overlay.setKeepScreenOn(true);
        overlay.setBackgroundColor(Color.BLACK);
        a.place(overlay, view, Design.MATCH, Design.MATCH, Gravity.CENTER, 0, 0);
        FrameLayout close =
                a.tool("X", a.t("Exit fullscreen", "離開全螢幕"), Color.WHITE, 21, 44, this::hide);
        close.setBackgroundColor(0x88000000);
        a.place(overlay, close, 44, 44, Gravity.TOP | Gravity.START, 6, 6);
    }

    boolean hide() {
        if (overlay == null) return false;
        FrameLayout old = overlay;
        CustomViewCallback done = callback;
        overlay = null;
        callback = null;
        old.removeAllViews();
        a.shell.removeView(old);
        done.onCustomViewHidden();
        return true;
    }
}
