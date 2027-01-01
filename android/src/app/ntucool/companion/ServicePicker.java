package app.ntucool.companion;

import static app.ntucool.companion.Design.*;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Search both languages. Rows are created a page at a time, with no network requests. */
final class ServicePicker {
    final StudentActivity a;
    final MyNtuOptions choices;
    final LinearLayout chips, results;
    final EditText search;
    final TextView count;
    String category = "";
    int limit = 25;
    boolean included;

    ServicePicker(StudentActivity a, MyNtuOptions choices) {
        this.a = a;
        this.choices = choices;
        LinearLayout p = a.sheet(a.t("Add or remove services", "新增或移除服務"));
        LinearLayout fixed = a.pinnedHeader(p);
        LinearLayout header = a.add(fixed, a.row());
        count = a.fill(header, a.text("", 14, 660, INK));
        a.fit(header, a.linkButton(a.t("Done", "完成"), a.myNtu::show));
        search = a.directorySearch(fixed, a.t("Search services", "搜尋服務"));
        chips = a.row();
        a.add(fixed, a.strip(chips));
        chip(a.t("All", "全部"), "", false);
        chip(a.t("Added", "已加入"), "", true);
        Set<String> labels = new LinkedHashSet<>();
        for (MyNtuSites.Site site : MyNtuSites.ALL) labels.add(site.category(a.zh));
        for (String label : labels) chip(label, label, false);
        a.space(p, 11);
        results = a.add(p, a.column());
        search.addTextChangedListener(
                new TextWatcher() {
                    public void afterTextChanged(Editable s) {
                        limit = 25;
                        draw();
                    }

                    public void onTextChanged(CharSequence s, int start, int before, int count) {}

                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}
                });
        draw();
    }

    private void chip(String name, String group, boolean selected) {
        if (chips.getChildCount() > 0) a.space(chips, 6);
        TextView button =
                a.fit(
                        chips,
                        a.pad(
                                a.linkButton(
                                        name,
                                        () -> {
                                            limit = 25;
                                            category = group;
                                            included = selected;
                                            draw();
                                        }),
                                14,
                                8));
        button.setTag(selected ? "*" : group);
    }

    private void total(int matches) {
        if (search.length() > 0) {
            String label = matches == 1 ? "1 match" : matches + " matches";
            count.setText(
                    a.t(label, "符合 " + matches + " 項")
                            + "  ·  "
                            + choices.services.size()
                            + a.t(" added", " 項已加入"));
            return;
        }
        count.setText(
                choices.services.size()
                        + a.t(" added  ·  ", " 項已加入  ·  ")
                        + MyNtuSites.ALL.length
                        + a.t(" available", " 項服務"));
    }

    private void draw() {
        for (int i = 0; i < chips.getChildCount(); i++) {
            View item = chips.getChildAt(i);
            if (!(item instanceof TextView)) continue;
            boolean selected = (included ? "*" : category).equals(item.getTag());
            a.round(item, selected ? BLUE : FAINT, 12, selected ? 0 : LINE);
            ((TextView) item).setTextColor(a.fg(selected ? WHITE : INK));
            item.setSelected(selected);
        }
        results.removeAllViews();
        List<MyNtuSites.Site> matches =
                MyNtuOptions.matches(search.getText().toString(), category, a.zh);
        if (included) matches.retainAll(choices.services);
        total(matches.size());
        if (limit == 25)
            ((android.widget.ScrollView) results.getParent().getParent()).scrollTo(0, 0);
        if (matches.isEmpty()) {
            a.add(
                    results,
                    a.note(
                            a.t(
                                    "No matching services. Try another name or category.",
                                    "找不到符合的服務，請嘗試其他名稱或類別。")));
            return;
        }
        LinearLayout card = a.add(results, a.card());
        for (int i = 0; i < Math.min(limit, matches.size()); i++) {
            MyNtuSites.Site item = matches.get(i);
            if (i > 0) a.rule(card);
            LinearLayout line = a.add(card, a.pad(a.row(), 13, 9, 7, 9));
            LinearLayout labels = a.fill(line, a.column());
            a.add(labels, a.text(item.label(a.zh), 15, 660, INK));
            String host =
                    item.id.equals("ntu365")
                            ? "secretariat@ntu.edu.tw"
                            : PortalRoute.authority(item.url);
            a.space(labels, 3);
            a.add(labels, a.text(item.category(a.zh) + "  ·  " + host, 12, 500, MUTED));
            CheckBox box = new CheckBox(a);
            box.setChecked(choices.services.contains(item));
            box.setContentDescription(item.label(a.zh));
            box.setFilterTouchesWhenObscured(true);
            a.add(line, box, 44, 44);
            a.hit(labels, null, box::toggle);
            box.setOnCheckedChangeListener(
                    (button, on) -> {
                        choices.include(item, on);
                        a.myNtu.saveMembership(choices);
                        if (included) draw();
                        else total(matches.size());
                    });
        }
        if (matches.size() > limit) {
            int remaining = matches.size() - limit;
            a.add(
                    results,
                    a.linkButton(
                            a.t("Show more", "顯示更多") + "  (" + remaining + ")",
                            () -> {
                                limit += 25;
                                draw();
                            }));
        }
    }
}
