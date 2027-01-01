package app.ntucool.companion;

import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;

import java.util.Locale;

/** Each instance can show a different slice of the same list. Cancel leaves it untouched. */
public final class WidgetSettingsActivity extends Design {
    private int id;
    private WidgetTasks.Options options;

    static String range(WidgetTasks.Range range, boolean zh) {
        switch (range) {
            case WEEK:
                return zh ? "未來 7 天" : "Next 7 days";
            case LATE:
                return zh ? "已逾期" : "Overdue";
            case TODAY:
                return zh ? "今天" : "Today";
            case UNDATED:
                return zh ? "尚無日期" : "Undated";
            default:
                return zh ? "所有待辦" : "All to-dos";
        }
    }

    private String order(WidgetTasks.Order order) {
        switch (order) {
            case EARLY:
                return t("Earliest first", "最早優先");
            case LATEST:
                return t("Latest first", "最晚優先");
            default:
                return t("Upcoming first", "即將到期優先");
        }
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setResult(RESULT_CANCELED);
        id =
                getIntent()
                        .getIntExtra(
                                AppWidgetManager.EXTRA_APPWIDGET_ID,
                                AppWidgetManager.INVALID_APPWIDGET_ID);
        if (!NextWidget.valid(this, id)) {
            finish();
            return;
        }
        zh =
                getSharedPreferences("planner-v2", MODE_PRIVATE)
                        .getBoolean("zh", "zh".equals(Locale.getDefault().getLanguage()));
        options =
                state == null
                        ? NextWidget.settings(this, id)
                        : new WidgetTasks.Options(state.getString("choices", ""));
        setupWindow();
        LinearLayout root =
                place(shell, column(), width() > 570 ? 540 : MATCH, MATCH, Gravity.CENTER, 0, 0);
        LinearLayout head = add(root, pad(row(), 5, 4, 11, 4));
        add(head, tool("X", t("Cancel", "取消"), MUTED, 20, 46, this::finish), 46, 46);
        fill(head, title(t("To-do widget", "待辦小工具"), 18));
        fit(head, linkButton(t("Save", "儲存"), this::save));
        rule(root);
        ScrollView scroll = add(root, new ScrollView(this), MATCH, 0, 1);
        scroll.setBackgroundColor(bg(FAINT));
        LinearLayout body = pad(column(), gutter(), 16, gutter(), 24);
        scroll.addView(body, new FrameLayout.LayoutParams(MATCH, WRAP));
        add(body, title(t("Appearance", "外觀"), 16));
        space(body, 9);
        RadioGroup themes = add(add(body, card()), new RadioGroup(this));
        option(
                themes,
                t("Follow app", "跟隨 App"),
                "app".equals(options.theme),
                () -> options.theme = "app");
        option(themes, t("Dark", "深色"), "dark".equals(options.theme), () -> options.theme = "dark");
        option(
                themes,
                t("Light", "淺色"),
                "light".equals(options.theme),
                () -> options.theme = "light");
        space(body, 16);
        add(body, title(t("Show", "顯示範圍"), 16));
        space(body, 9);
        RadioGroup ranges = add(add(body, card()), new RadioGroup(this));
        for (WidgetTasks.Range value : WidgetTasks.Range.values())
            option(ranges, range(value, zh), options.range == value, () -> options.range = value);
        space(body, 16);
        add(body, title(t("Sort by deadline", "依截止時間排序"), 16));
        space(body, 9);
        RadioGroup orders = add(add(body, card()), new RadioGroup(this));
        for (WidgetTasks.Order value : WidgetTasks.Order.values())
            option(orders, order(value), options.order == value, () -> options.order = value);
        space(body, 16);
        LinearLayout details = add(body, pad(card(), 10, 1));
        CheckBox show = loginCheck(details, t("Show course names", "顯示課程名稱"), options.course, BLUE);
        show.setOnCheckedChangeListener((button, on) -> options.course = on);
        rule(details);
        CheckBox mail = loginCheck(details, t("Show Mail shortcut", "顯示信箱捷徑"), options.mail, BLUE);
        mail.setOnCheckedChangeListener((button, on) -> options.mail = on);
        space(body, 12);
        add(
                body,
                note(
                        t(
                                "Hide course names for one-line rows. An asterisk marks a personal"
                                        + " deadline.",
                                "隱藏課程名稱可使用單行排列。星號表示自訂期限。")));
    }

    private void option(RadioGroup group, String label, boolean checked, Runnable select) {
        RadioButton radio = new RadioButton(this);
        radio.setId(View.generateViewId());
        radio.setText(label);
        radio.setTextSize(15);
        radio.setTextColor(fg(INK));
        radio.setButtonTintList(ColorStateList.valueOf(fg(BLUE)));
        radio.setMinHeight(dp(44));
        radio.setSaveEnabled(false);
        radio.setOnCheckedChangeListener(
                (button, on) -> {
                    if (on) select.run();
                });
        RadioGroup.LayoutParams params = new RadioGroup.LayoutParams(MATCH, WRAP);
        params.setMargins(dp(10), 0, dp(10), 0);
        group.addView(radio, params);
        if (checked) group.check(radio.getId());
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        if (options != null) state.putString("choices", options.save());
        super.onSaveInstanceState(state);
    }

    private void save() {
        if (NextWidget.valid(this, id)) {
            NextWidget.options(this).edit().putString("widget." + id, options.save()).apply();
            NextWidget.changed(this);
            setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id));
        }
        finish();
    }
}
