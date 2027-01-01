package app.ntucool.companion;

import static app.ntucool.companion.Design.*;
import static app.ntucool.companion.PdfSearchService.*;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Search controls for a single open viewer. No query text is written to saved view state. */
final class PdfSearch implements ServiceConnection {
    private final Design a;
    private final PdfPreview viewer;
    private final LinearLayout row;
    private final TextView status;
    private final EditText input;
    private final View previous, next;
    private final List<Hit> hits = new ArrayList<>();
    private final Handler ui = new Handler(Looper.getMainLooper(), this::receive);
    private final Messenger results = new Messenger(ui);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mapped = new RectF();
    private final Runnable submit = this::start;
    private final Runnable timeout = this::failed;
    private Messenger service;
    private boolean bound, running, limited, incomplete;
    private int ticket, selected, count;
    private ParcelFileDescriptor descriptor;
    private String query = "";

    private static final class Hit {
        final int page;
        final RectF bounds;

        Hit(int page, RectF bounds) {
            this.page = page;
            this.bounds = bounds;
        }
    }

    PdfSearch(Design a, PdfPreview viewer, LinearLayout panel, LinearLayout bar) {
        this.a = a;
        this.viewer = viewer;
        a.fit(bar, a.tool("Search", a.t("Find in PDF", "搜尋 PDF"), BLUE, 20, 44, this::toggle));
        row = a.add(panel, a.pad(a.row(), 12, 1, 5, 6));
        row.setBackgroundColor(a.bg(WHITE));
        row.setVisibility(View.GONE);
        input = a.fill(row, new EditText(a));
        input.setSingleLine(true);
        input.setTextColor(a.fg(INK));
        input.setTextSize(15);
        input.setHint(a.t("Find in PDF", "搜尋 PDF"));
        input.setHintTextColor(a.fg(MUTED));
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(
                EditorInfo.IME_ACTION_SEARCH
                        | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                        | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setSaveEnabled(false);
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(128)});
        a.round(a.pad(input, 10, 7), FAINT, 10, LINE);
        input.setMinimumHeight(a.dp(42));
        status = a.fit(row, a.pad(a.text("", 12, 640, MUTED), 6, 0));
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        previous =
                a.fit(
                        row,
                        a.tool(
                                "ArrowUp",
                                a.t("Previous match", "上一個結果"),
                                BLUE,
                                18,
                                42,
                                () -> move(-1)));
        next =
                a.fit(
                        row,
                        a.tool(
                                "ArrowDown",
                                a.t("Next match", "下一個結果"),
                                BLUE,
                                18,
                                42,
                                () -> move(1)));
        a.fit(row, a.tool("X", a.t("Close search", "關閉搜尋"), MUTED, 17, 42, this::close));
        input.setOnEditorActionListener(
                (v, action, event) -> {
                    if (action != EditorInfo.IME_ACTION_SEARCH
                            && (event == null || event.getKeyCode() != KeyEvent.KEYCODE_ENTER))
                        return false;
                    if (event != null && event.getAction() != KeyEvent.ACTION_DOWN) return true;
                    keyboard(false);
                    if (!hits.isEmpty()) move(0);
                    else if (!running) start();
                    return true;
                });
        input.addTextChangedListener(
                new TextWatcher() {
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    public void onTextChanged(CharSequence s, int start, int before, int count) {}

                    public void afterTextChanged(Editable s) {
                        reset();
                        if (s.length() != 0) ui.postDelayed(submit, 300);
                    }
                });
        refresh();
    }

    void ready(ParcelFileDescriptor file, int pages) {
        descriptor = file;
        count = pages;
    }

    private void toggle() {
        if (row.getVisibility() == View.VISIBLE) {
            close();
            return;
        }
        row.setVisibility(View.VISIBLE);
        input.requestFocus();
        input.post(
                () -> {
                    if (input.isShown()) keyboard(true);
                });
    }

    private void keyboard(boolean show) {
        InputMethodManager manager = a.getSystemService(InputMethodManager.class);
        if (manager == null) return;
        if (show) manager.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
        else manager.hideSoftInputFromWindow(input.getWindowToken(), 0);
    }

    private void start() {
        ui.removeCallbacks(submit);
        if (row.getVisibility() != View.VISIBLE || running) return;
        query = input.getText().toString().trim().replaceAll("[\\s\\p{Z}]+", " ");
        if (query.isEmpty()) return;
        running = true;
        limited = incomplete = false;
        refresh();
        ui.postDelayed(timeout, 60000);
        try {
            if (descriptor == null) failed();
            else if (service != null) request();
            else if (!bound) {
                bound =
                        a.bindService(
                                new Intent(a, PdfSearchService.class),
                                this,
                                Context.BIND_AUTO_CREATE);
                if (!bound) failed();
            }
        } catch (RuntimeException unavailable) {
            failed();
        }
    }

    @Override
    public void onServiceConnected(ComponentName name, IBinder binder) {
        if (!bound) return;
        service = new Messenger(binder);
        if (running) request();
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {
        if (bound) failed();
    }

    @Override
    public void onBindingDied(ComponentName name) {
        if (bound) failed();
    }

    @Override
    public void onNullBinding(ComponentName name) {
        if (bound) failed();
    }

    private void request() {
        Message msg = Message.obtain(null, FIND, ticket, count);
        msg.replyTo = results;
        msg.getData().putParcelable("file", descriptor);
        msg.getData().putString("query", query);
        try {
            service.send(msg);
        } catch (RemoteException | RuntimeException failure) {
            failed();
        }
    }

    @SuppressWarnings("deprecation")
    private boolean receive(Message msg) {
        if (!running || msg.arg1 != ticket) return true;
        ui.removeCallbacks(timeout);
        if (msg.what == PAGE) {
            ArrayList<RectF> boxes = msg.getData().getParcelableArrayList("bounds");
            if (msg.arg2 < 0
                    || msg.arg2 >= count
                    || boxes == null
                    || boxes.size() > MAX_RESULTS - hits.size()) {
                failed();
                return true;
            }
            boolean first = hits.isEmpty();
            for (RectF r : boxes) {
                if (r != null
                        && r.left >= 0
                        && r.top >= 0
                        && r.right <= 1
                        && r.bottom <= 1
                        && r.left < r.right
                        && r.top < r.bottom) hits.add(new Hit(msg.arg2, r));
            }
            if (first && !hits.isEmpty()) move(0);
            else if (!boxes.isEmpty()) viewer.redrawMatches();
            ui.postDelayed(timeout, 60000);
        } else {
            running = false;
            limited = msg.what == LIMITED;
            incomplete = !limited && msg.what != DONE;
        }
        refresh();
        return true;
    }

    private void move(int offset) {
        if (hits.isEmpty()) return;
        if (offset != 0) keyboard(false);
        selected = (selected + offset + hits.size()) % hits.size();
        Hit hit = hits.get(selected);
        viewer.jump(hit.page, hit.bounds);
        refresh();
    }

    private void refresh() {
        boolean any = !hits.isEmpty();
        String label = "";
        if (any)
            label =
                    (selected + 1)
                            + "/"
                            + hits.size()
                            + (running ? "…" : limited || incomplete ? "+" : "");
        else if (running) label = a.t("Finding…", "搜尋中…");
        else if (incomplete) label = a.t("Unavailable", "無法搜尋");
        else if (!query.isEmpty()) label = a.t("No matches", "找不到結果");
        if (!label.contentEquals(status.getText())) status.setText(label);
        status.setContentDescription(
                any
                        ? label
                                + a.t(" · Page ", " · 第 ")
                                + (hits.get(selected).page + 1)
                                + a.t("", " 頁")
                        : label);
        for (View v : new View[] {previous, next}) {
            v.setEnabled(any);
            v.setAlpha(any ? 1f : .35f);
        }
    }

    private void failed() {
        running = false;
        incomplete = true;
        ui.removeCallbacks(timeout);
        release();
        refresh();
    }

    private void reset() {
        ui.removeCallbacks(submit);
        ui.removeCallbacks(timeout);
        ticket++;
        if (running && service != null) {
            Message cancel = Message.obtain(null, CANCEL);
            cancel.replyTo = results;
            try {
                service.send(cancel);
            } catch (RemoteException ignored) {
                release();
            }
        }
        running = limited = incomplete = false;
        hits.clear();
        selected = 0;
        query = "";
        viewer.clearJump();
        refresh();
    }

    private void release() {
        service = null;
        if (bound) {
            bound = false;
            a.unbindService(this);
        }
    }

    void close() {
        if (row.getVisibility() == View.VISIBLE) {
            if (input.hasFocus()) keyboard(false);
            input.clearFocus();
            row.setVisibility(View.GONE);
            input.setText("");
        }
        release();
    }

    // Recalculate the highlight from normalized coordinates on every draw. A zoom,
    // rotation or recycled row never changes the source bitmap.
    void draw(Canvas canvas, ImageView image, int page) {
        Drawable drawable = image.getDrawable();
        if (hits.isEmpty() || drawable == null) return;
        for (int i = 0; i < hits.size(); i++) {
            Hit hit = hits.get(i);
            if (hit.page > page) break;
            if (hit.page != page) continue;
            mapped.set(hit.bounds);
            mapped.left *= drawable.getIntrinsicWidth();
            mapped.right *= drawable.getIntrinsicWidth();
            mapped.top *= drawable.getIntrinsicHeight();
            mapped.bottom *= drawable.getIntrinsicHeight();
            image.getImageMatrix().mapRect(mapped);
            float pad = a.dp(1);
            mapped.inset(-pad, -pad);
            paint.setColor(i == selected ? 0x99ff9f24 : 0x77ffe35e);
            canvas.drawRoundRect(mapped, pad, pad, paint);
        }
    }
}
