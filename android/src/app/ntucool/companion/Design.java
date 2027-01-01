package app.ntucool.companion;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/** Shared visual primitives for the Android screens. No browser or UI libraries required. */
abstract class Design extends Activity {
    static final int MATCH = -1,
            WRAP = -2,
            INK = 0xff17233d,
            MUTED = 0xff576980,
            BLUE = 0xff205de3,
            LIGHT = 0xffedf3ff,
            FAINT = 0xfff5f7fb,
            WHITE = 0xffffffff,
            LINE = 0xffdfe6f0,
            RED = 0xffce352b,
            GREEN = 0xff087768,
            CLEAR = 0,
            NAVY = 0xff152f51;
    final Map<String, Bitmap> images = new HashMap<>();
    final Map<Integer, Typeface> fonts = new HashMap<>();
    boolean zh, dark;

    @Override
    protected void onCreate(android.os.Bundle state) {
        dark = Appearance.dark(this);
        if (!dark) setTheme(R.style.PlannerLight);
        super.onCreate(state);
    }

    int fg(int c) {
        return dark ? Appearance.foreground(c) : c;
    }

    int bg(int c) {
        return dark ? Appearance.background(c) : c;
    }

    void changeAppearance(boolean night) {
        if (!Appearance.setDark(this, night)) {
            toast(t("Could not save appearance", "無法儲存外觀設定"));
            return;
        }
        dark = night;
        setTheme(dark ? R.style.Theme_Planner : R.style.PlannerLight);
        systemColors();
    }

    FrameLayout shell;
    Dialog dialog;
    HomeworkView homework;

    String t(String en, String tw) {
        return zh ? tw : en;
    }

    int dp(float n) {
        return Math.round(getResources().getDisplayMetrics().density * n);
    }

    int size(int n) {
        return n < 0 ? n : dp(n);
    }

    int width() {
        return getResources().getConfiguration().screenWidthDp;
    }

    int contentWidth() {
        return Math.min(820, width());
    }

    int gutter() {
        return contentWidth() < 350 ? 13 : contentWidth() >= 580 ? 24 : 17;
    }

    int typeSize(int base) {
        return width() < 345 ? base - 1 : base;
    }

    @SuppressWarnings("deprecation")
    void setupWindow() {
        shell = new FrameLayout(this);
        setContentView(shell);
        systemColors();
    }

    @SuppressWarnings("deprecation")
    private void systemColors() {
        shell.setBackgroundColor(bg(WHITE));
        Window w = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            w.setNavigationBarContrastEnforced(false);
            int style =
                    WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            WindowInsetsController c = w.getInsetsController();
            if (c != null) c.setSystemBarsAppearance(dark ? 0 : style, style);
            shell.setOnApplyWindowInsetsListener(
                    (v, insets) -> {
                        Insets edges =
                                insets.getInsets(
                                        WindowInsets.Type.systemBars()
                                                | WindowInsets.Type.displayCutout()
                                                | WindowInsets.Type.ime());
                        v.setPadding(edges.left, edges.top, edges.right, edges.bottom);
                        return WindowInsets.CONSUMED;
                    });
            shell.requestApplyInsets();
        } else {
            w.setNavigationBarColor(bg(WHITE));
            w.setStatusBarColor(bg(WHITE));
            w.getDecorView()
                    .setSystemUiVisibility(
                            dark
                                    ? 0
                                    : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                                            | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
    }

    Typeface font(int weight) {
        if (!fonts.containsKey(weight)) {
            Typeface f;
            try {
                f =
                        new Typeface.Builder(getAssets(), "mobile/DM-Sans.ttf")
                                .setFontVariationSettings("'wght' " + weight)
                                .setWeight(weight)
                                .build();
            } catch (RuntimeException missing) {
                f = null;
            }
            if (f == null)
                f = Typeface.create("sans-serif", weight >= 620 ? Typeface.BOLD : Typeface.NORMAL);
            fonts.put(weight, f);
        }
        return fonts.get(weight);
    }

    Bitmap bitmap(String key) {
        if (!images.containsKey(key)) {
            String path = "mobile/" + key + ".png";
            try (InputStream stream = getAssets().open(path)) {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inScaled = false;
                Bitmap bitmap = BitmapFactory.decodeStream(stream, null, opts);
                if (bitmap != null) bitmap.setDensity(Bitmap.DENSITY_NONE);
                images.put(key, bitmap);
            } catch (IOException missing) {
                return null;
            }
        }
        return images.get(key);
    }

    ImageView picture(String asset) {
        ImageView v = new ImageView(this);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setImageBitmap(bitmap(asset));
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

    ImageView icon(String name, int color) {
        ImageView v = picture(name);
        v.setColorFilter(fg(color));
        return v;
    }

    TextView text(String value, float sp, int weight, int color) {
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextColor(fg(color));
        v.setTypeface(font(weight));
        v.setIncludeFontPadding(false);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        v.setGravity(Gravity.CENTER_VERTICAL);
        if (sp >= 18) v.setLetterSpacing(-0.025f);
        v.setLineSpacing(dp(1), 1.03f);
        return v;
    }

    TextView title(String label, int sp) {
        TextView v = text(label, sp, 750, INK);
        if (Build.VERSION.SDK_INT >= 28) v.setAccessibilityHeading(true);
        return v;
    }

    TextView note(String label) {
        TextView v = text(label, 14, 480, MUTED);
        v.setLineSpacing(dp(3), 1.08f);
        return v;
    }

    TextView truncate(TextView v, int lines) {
        v.setMaxLines(lines);
        v.setEllipsize(TextUtils.TruncateAt.END);
        return v;
    }

    <T extends View> T pad(T v, int l, int top, int r, int b) {
        v.setPadding(dp(l), dp(top), dp(r), dp(b));
        return v;
    }

    <T extends View> T pad(T v, int horizontal, int vertical) {
        return pad(v, horizontal, vertical, horizontal, vertical);
    }

    GradientDrawable shape(int color, int radius, int border) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(bg(color));
        d.setCornerRadius(dp(radius));
        if (border != 0) d.setStroke(Math.max(1, dp(0.8f)), bg(border));
        return d;
    }

    <T extends View> T round(T v, int color, int radius, int border) {
        v.setBackground(shape(color, radius, border));
        if (radius > 0) v.setClipToOutline(true);
        return v;
    }

    <T extends View> T hit(T v, String desc, Runnable action) {
        if (desc != null && !desc.isEmpty()) v.setContentDescription(desc);
        v.setClickable(true);
        v.setFocusable(true);
        v.setForeground(
                new RippleDrawable(
                        ColorStateList.valueOf(dark ? 0x3088adfb : 0x16205de3),
                        null,
                        shape(WHITE, 9, 0)));
        v.setOnClickListener(
                view -> {
                    if (homework == null || !homework.leaveFor(view, action)) action.run();
                });
        return v;
    }

    LinearLayout column() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }

    LinearLayout row() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.HORIZONTAL);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setBaselineAligned(false);
        return v;
    }

    LinearLayout card() {
        return round(column(), WHITE, 16, LINE);
    }

    <T extends View> T add(LinearLayout parent, T v, int w, int h, float weight) {
        parent.addView(v, new LinearLayout.LayoutParams(size(w), size(h), weight));
        return v;
    }

    <T extends View> T add(LinearLayout parent, T v, int w, int h) {
        return add(parent, v, w, h, 0);
    }

    <T extends View> T add(LinearLayout parent, T v) {
        return add(parent, v, MATCH, WRAP);
    }

    <T extends View> T fit(LinearLayout parent, T v) {
        return add(parent, v, WRAP, WRAP);
    }

    <T extends View> T fill(LinearLayout parent, T v) {
        return add(parent, v, 0, WRAP, 1);
    }

    <T extends View> T place(FrameLayout parent, T v, int w, int h, int gravity, int x, int y) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size(w), size(h), gravity);
        if ((gravity & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.RIGHT) lp.rightMargin = dp(x);
        else lp.leftMargin = dp(x);
        if ((gravity & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.BOTTOM) lp.bottomMargin = dp(y);
        else lp.topMargin = dp(y);
        parent.addView(v, lp);
        return v;
    }

    View space(LinearLayout parent, int length) {
        boolean horizontal = parent.getOrientation() == LinearLayout.HORIZONTAL;
        return add(parent, new View(this), horizontal ? length : 1, horizontal ? 1 : length);
    }

    void rule(LinearLayout parent) {
        View v = new View(this);
        v.setBackgroundColor(bg(LINE));
        parent.addView(v, new LinearLayout.LayoutParams(-1, Math.max(1, dp(0.7f))));
    }

    TextView pill(String value, int color, int background) {
        return round(pad(text(value, 11, 700, color), 8, 4), background, 7, 0);
    }

    FrameLayout tool(
            String iconName, String label, int color, int glyph, int target, Runnable action) {
        FrameLayout f = new FrameLayout(this);
        f.setMinimumWidth(dp(target));
        f.setMinimumHeight(dp(target));
        place(f, icon(iconName, color), glyph, glyph, Gravity.CENTER, 0, 0);
        return hit(f, label, action);
    }

    TextView button(String label, boolean primary, Runnable action) {
        TextView v = text(label, 14, 700, primary ? WHITE : BLUE);
        v.setGravity(Gravity.CENTER);
        v.setMinHeight(dp(47));
        pad(v, 14, 11);
        round(v, primary ? BLUE : LIGHT, 12, 0);
        return hit(v, label, action);
    }

    TextView linkButton(String label, Runnable action) {
        TextView v = pad(text(label, 13, 670, BLUE), 4, 8);
        v.setMinHeight(dp(40));
        v.setGravity(Gravity.CENTER);
        return hit(v, label, action);
    }

    CheckBox loginCheck(LinearLayout parent, String label, boolean enabled, int color) {
        CheckBox box = add(parent, new CheckBox(this));
        box.setText(label);
        box.setTextSize(14);
        box.setTextColor(fg(INK));
        box.setTypeface(font(640));
        box.setMinHeight(dp(48));
        box.setButtonTintList(ColorStateList.valueOf(fg(color)));
        box.setSaveEnabled(false);
        box.setFilterTouchesWhenObscured(true);
        box.setChecked(enabled);
        return box;
    }

    View rowButton(String iconName, String label, String sub, int color, Runnable click) {
        LinearLayout r = pad(row(), 15, 12);
        r.setMinimumHeight(dp(52));
        add(r, icon(iconName, color), 20, 20);
        space(r, 13);
        LinearLayout content = fill(r, column());
        add(content, text(label, 15, 640, color == RED ? RED : INK));
        if (sub != null && !sub.isEmpty()) {
            space(content, 4);
            add(content, text(sub, 12.5f, 470, MUTED));
        }
        space(r, 9);
        add(r, icon("ChevronRight", MUTED), 15, 15);
        return hit(r, null, click);
    }

    void courseFileRow(LinearLayout group, CourseApi.Entry file, Runnable open, Runnable download) {
        if (file.locked) {
            menu(group, "LockKeyhole", file.name, t("Locked", "尚未開放"), open);
            return;
        }
        if (group.getChildCount() > 0) rule(group);
        LinearLayout line = add(group, pad(row(), 0, 0, 4, 0));
        LinearLayout left = fill(line, pad(row(), 14, 13, 3, 13));
        left.setMinimumHeight(dp(58));
        add(left, icon(file.video() ? "PanelsTopLeft" : "FileText", BLUE), 20, 20);
        space(left, 11);
        LinearLayout info = fill(left, column());
        String label = file.name.isEmpty() ? t("Attachment", "附件") : file.name;
        add(info, text(label, 15, 660, INK));
        if (!file.sub.isEmpty()) {
            space(info, 3);
            add(info, text(file.sub, 12, 510, MUTED));
        }
        hit(left, null, open);
        add(line, tool("Download", t("Download ", "下載 ") + label, BLUE, 20, 48, download), 48, 48);
    }

    void menu(LinearLayout list, String glyph, String label, String line, Runnable action) {
        if (list.getChildCount() > 0) rule(list);
        add(list, rowButton(glyph, label, line, BLUE, action));
    }

    void menu(LinearLayout list, String glyph, String label, Runnable action) {
        menu(list, glyph, label, null, action);
    }

    LinearLayout section(LinearLayout parent, String label, View action) {
        LinearLayout r = add(parent, row());
        r.setMinimumHeight(dp(41));
        fill(r, title(label, 19));
        if (action != null) fit(r, action);
        space(parent, 7);
        return r;
    }

    FrameLayout plus(String label, Runnable action) {
        FrameLayout f = tool("Plus", label, INK, 18, 40, action);
        f.setForegroundGravity(Gravity.CENTER);
        View base = round(new View(this), WHITE, 9, LINE);
        f.addView(base, 0, new FrameLayout.LayoutParams(dp(33), dp(33), Gravity.CENTER));
        return f;
    }

    HorizontalScrollView strip(LinearLayout content) {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.addView(content, new FrameLayout.LayoutParams(WRAP, WRAP));
        return scroll;
    }

    void closeSheet() {
        if (dialog != null) {
            dialog.dismiss();
            dialog = null;
        }
    }

    /**
     * Keep nested reviews in the same window as their source. Back pops the top review. Closing the
     * whole window still detaches the underlying viewer once.
     */
    private final class SheetDialog extends Dialog {
        Overlay top;
        final LinearLayout body = column();

        SheetDialog() {
            super(
                    Design.this,
                    Design.this.dark
                            ? android.R.style.Theme_Material_Dialog_NoActionBar
                            : android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        }

        @Override
        public void dismiss() {
            boolean wasShowing = isShowing();
            super.dismiss();
            // Run after any custom OnDismissListener and any replacement sheet.
            if (wasShowing) Design.this.getWindow().getDecorView().post(Design.this::afterSheet);
        }

        @Override
        public void cancel() {
            if (top != null) top.dismiss();
            else super.cancel();
        }
    }

    final class Overlay implements View.OnAttachStateChangeListener {
        final LinearLayout body, content;
        private final SheetDialog owner;
        private final Overlay parent;
        private final View source;
        private final FrameLayout shade;
        private final LinearLayout below;
        private int accessibility, focusability;
        private boolean closed;
        Runnable onDismiss;

        Overlay(View source, String heading) {
            this.source = source;
            if (dialog instanceof SheetDialog
                    && dialog.isShowing()
                    && source.getWindowToken()
                            == dialog.getWindow().getDecorView().getWindowToken()) {
                owner = (SheetDialog) dialog;
                parent = owner.top;
                owner.top = this;
                below = parent == null ? owner.body : parent.body;
                accessibility = below.getImportantForAccessibility();
                focusability = below.getDescendantFocusability();
                below.setImportantForAccessibility(
                        View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                below.setDescendantFocusability(LinearLayout.FOCUS_BLOCK_DESCENDANTS);
                below.clearFocus();
                body = column();
                content = sheetBody(body, heading, null, this::dismiss);
                shade = sheetLayer(body, this::dismiss);
                shade.setBackgroundColor(0x59000000);
                owner.addContentView(shade, new FrameLayout.LayoutParams(MATCH, MATCH));
            } else {
                parent = null;
                below = null;
                shade = null;
                content = previewSheet(heading, null);
                owner = (SheetDialog) dialog;
                body = owner.body;
            }
            body.addOnAttachStateChangeListener(this);
            source.addOnAttachStateChangeListener(this);
        }

        boolean isShowing() {
            return !closed && owner.isShowing();
        }

        void dismiss() {
            if (!isShowing()) return;
            if (shade == null) owner.dismiss();
            else if (owner.top == this && shade.getParent() instanceof android.view.ViewGroup)
                ((android.view.ViewGroup) shade.getParent()).removeView(shade);
        }

        @Override
        public void onViewAttachedToWindow(View view) {}

        @Override
        public void onViewDetachedFromWindow(View view) {
            if (closed) return;
            if (view == source) {
                // Finish the current layout traversal before removing a standalone review.
                new android.os.Handler(android.os.Looper.getMainLooper()).post(this::dismiss);
                return;
            }
            closed = true;
            source.removeOnAttachStateChangeListener(this);
            body.removeOnAttachStateChangeListener(this);
            if (below != null) {
                owner.top = parent;
                below.setImportantForAccessibility(accessibility);
                below.setDescendantFocusability(focusability);
            }
            if (onDismiss != null) onDismiss.run();
        }
    }

    LinearLayout sheet(String heading) {
        return openSheet(heading, null);
    }

    // Documents supply their own scrolling surface and a persistent toolbar action.
    LinearLayout previewSheet(String heading, View documentAction) {
        return openSheet(heading, documentAction);
    }

    // Keep a stable window surface as rows expand, results filter or a preview loads.
    // Only the card inside this frame wraps its contents. Taps outside close the top card.
    private FrameLayout sheetLayer(LinearLayout body, Runnable close) {
        FrameLayout layer =
                new FrameLayout(this) {
                    @Override
                    protected void onMeasure(int w, int h) {
                        boolean narrow = MeasureSpec.getSize(w) < dp(590);
                        FrameLayout.LayoutParams p =
                                (FrameLayout.LayoutParams) body.getLayoutParams();
                        p.width = narrow ? MATCH : dp(510);
                        p.gravity = narrow ? Gravity.BOTTOM : Gravity.CENTER;
                        super.onMeasure(w, h);
                    }
                };
        layer.setOnClickListener(v -> close.run());
        layer.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        body.setClickable(true);
        body.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        layer.addView(body, new FrameLayout.LayoutParams(MATCH, WRAP));
        return layer;
    }

    private LinearLayout sheetBody(
            LinearLayout body, String heading, View documentAction, Runnable close) {
        boolean document = documentAction != null;
        GradientDrawable bg = shape(WHITE, document ? 0 : 22, 0);
        boolean narrow = !document && width() < 590;
        if (narrow) {
            float a = dp(22);
            bg.setCornerRadii(new float[] {a, a, a, a, 0, 0, 0, 0});
        }
        body.setBackground(bg);
        body.setClipToOutline(true);
        LinearLayout r = add(body, pad(row(), 20, 9, 10, 9));
        if (document) {
            fill(r, truncate(title(heading, 16), 2));
            space(r, 8);
            fit(r, documentAction);
        } else fill(r, title(heading, 19));
        fit(r, tool("X", t("Close", "關閉"), MUTED, 20, 42, close));
        rule(body);
        return document ? add(body, column(), MATCH, 0, 1) : sheetContent(body);
    }

    void beforeSheet() {}

    void afterSheet() {}

    private LinearLayout openSheet(String heading, View documentAction) {
        beforeSheet();
        closeSheet();
        SheetDialog d = new SheetDialog();
        dialog = d;
        boolean document = documentAction != null;
        LinearLayout inner = sheetBody(d.body, heading, documentAction, d::dismiss);
        d.setContentView(document ? d.body : sheetLayer(d.body, d::cancel));
        d.setOnDismissListener(
                di -> {
                    if (dialog == d) dialog = null;
                });
        Window w = d.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setDimAmount(0.35f);
        w.setLayout(MATCH, MATCH);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        d.setCanceledOnTouchOutside(true);
        d.show();
        return inner;
    }

    EditText directorySearch(LinearLayout fixed, String label) {
        LinearLayout box = add(fixed, round(pad(row(), 12, 0, 0, 0), FAINT, 12, LINE));
        add(box, icon("Search", MUTED), 19, 19);
        EditText search = fill(box, new EditText(this));
        search.setBackground(null);
        search.setSingleLine(true);
        search.setHint(label);
        search.setContentDescription(label);
        search.setTextSize(15);
        search.setTypeface(font(500));
        search.setTextColor(fg(INK));
        search.setHintTextColor(fg(MUTED));
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.setFilters(new InputFilter[] {new InputFilter.LengthFilter(90)});
        pad(search, 9, 9);
        fit(box, tool("X", t("Clear search", "清除搜尋"), MUTED, 16, 44, () -> search.setText("")));
        space(fixed, 6);
        search.setSaveEnabled(false);
        search.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        return search;
    }

    // Keep short controls visible above a sheet's scrolling result list.
    LinearLayout pinnedHeader(LinearLayout content) {
        ScrollView scroll = (ScrollView) content.getParent();
        LinearLayout body = (LinearLayout) scroll.getParent();
        LinearLayout header = pad(column(), 18, 9, 18, 1);
        body.addView(header, body.indexOfChild(scroll), new LinearLayout.LayoutParams(MATCH, WRAP));
        return header;
    }

    private LinearLayout sheetContent(LinearLayout body) {
        ScrollView scroll =
                new ScrollView(this) {
                    @Override
                    protected void onMeasure(int w, int h) {
                        int max =
                                dp(
                                        Math.max(
                                                130,
                                                getResources().getConfiguration().screenHeightDp
                                                        - 114));
                        super.onMeasure(
                                w,
                                MeasureSpec.makeMeasureSpec(
                                        Math.min(max, MeasureSpec.getSize(h)),
                                        MeasureSpec.AT_MOST));
                    }
                };
        add(body, scroll);
        LinearLayout inner = pad(column(), 19, 17, 19, 24);
        scroll.addView(inner, new FrameLayout.LayoutParams(MATCH, WRAP));
        return inner;
    }

    EditText field(
            LinearLayout parent,
            String label,
            String val,
            String hint,
            boolean multiline,
            int maxLen) {
        TextView l = add(parent, text(label, 13, 670, INK));
        space(parent, 6);
        EditText e = new EditText(this);
        e.setId(View.generateViewId());
        l.setLabelFor(e.getId());
        e.setTypeface(font(500));
        e.setTextSize(16);
        e.setTextColor(fg(INK));
        e.setHintTextColor(fg(0xff74849c));
        e.setSingleLine(!multiline);
        if (multiline) {
            e.setInputType(
                    InputType.TYPE_CLASS_TEXT
                            | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                            | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            e.setMinLines(3);
            e.setMaxLines(9);
            e.setGravity(Gravity.TOP | Gravity.START);
        }
        e.setMinHeight(dp(multiline ? 86 : 47));
        round(e, WHITE, 11, 0xffcbd6e5);
        pad(e, 12, 10);
        e.setHint(hint);
        e.setText(val);
        e.setFilters(
                new InputFilter[] {new InputFilter.LengthFilter(Math.max(maxLen, val.length()))});
        add(parent, e);
        space(parent, 15);
        return e;
    }

    void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    void confirm(String title, String explanation, String yes, boolean warning, Runnable accept) {
        LinearLayout content = sheet(title);
        add(content, note(explanation));
        space(content, 20);
        TextView ok =
                button(
                        yes,
                        true,
                        () -> {
                            closeSheet();
                            accept.run();
                        });
        if (warning) round(ok, RED, 12, 0);
        add(content, ok);
        space(content, 7);
        add(content, linkButton(t("Cancel", "取消"), this::closeSheet));
    }
}
