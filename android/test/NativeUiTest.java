package app.ntucool.companion;

import android.app.Instrumentation;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Checkable;
import android.widget.EditText;
import android.widget.TextView;

import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

/** Controls the permissionless Android fixture via native View actions. */
abstract class NativeUiTest<T extends Design> extends Instrumentation {
    T a;
    String stage;

    @Override
    public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    static void require(boolean value) {
        if (!value) throw new AssertionError();
    }

    final <T> T ui(Callable<T> fn) throws Exception {
        FutureTask<T> task = new FutureTask<>(fn);
        runOnMainSync(task);
        return task.get();
    }

    final void stage(String name) {
        stage = name;
        Bundle update = new Bundle();
        update.putString("stage", name);
        sendStatus(1, update);
    }

    final void await(Callable<Boolean> check) throws Exception {
        long stop = SystemClock.uptimeMillis() + 40000;
        while (!ui(check)) {
            if (SystemClock.uptimeMillis() >= stop)
                throw new AssertionError("Timed out at " + stage);
            SystemClock.sleep(80);
        }
        waitForIdleSync();
    }

    final View find(View root, String label) {
        if (root == null || root.getVisibility() != View.VISIBLE) return null;
        if (label == null && root instanceof EditText) return root;
        if (label != null
                && (label.contentEquals(String.valueOf(root.getContentDescription()))
                        || root instanceof TextView
                                && label.contentEquals(((TextView) root).getText()))) return root;
        if (root instanceof ViewGroup) {
            ViewGroup children = (ViewGroup) root;
            for (int i = 0; i < children.getChildCount(); i++) {
                View v = find(children.getChildAt(i), label);
                if (v != null) return v;
            }
        }
        return null;
    }

    final View find(String label) {
        return find(a.dialog == null ? a.shell : a.dialog.getWindow().getDecorView(), label);
    }

    final void click(String label) throws Exception {
        stage(label);
        await(() -> find(label) != null && find(label).hasWindowFocus());
        ui(
                () -> {
                    View v = find(label);
                    while (!v.isClickable()) v = (View) v.getParent();
                    if (v instanceof Checkable) {
                        // CompoundButton toggles even when it has no separate OnClickListener.
                        boolean before = ((Checkable) v).isChecked();
                        v.performClick();
                        require(((Checkable) v).isChecked() != before);
                    } else require(v.performClick());
                    return null;
                });
    }
}
