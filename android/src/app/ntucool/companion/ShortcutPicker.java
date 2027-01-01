package app.ntucool.companion;

import static app.ntucool.companion.Design.*;

import android.app.Dialog;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.util.List;

/** The picker stores known IDs only, including services outside the user's myNTU list. */
final class ShortcutPicker {
    private final StudentActivity a;
    private final HomeLayout draft;
    private final int slot;
    private final Runnable done;
    private final LinearLayout list;
    private final EditText search;
    private int limit = 22;
    private boolean chosen;

    ShortcutPicker(StudentActivity a, HomeLayout draft, int slot, Runnable done) {
        this.a = a;
        this.draft = draft;
        this.slot = slot;
        this.done = done;
        list = a.sheet(a.t("Choose shortcut", "選擇捷徑"));
        returnOnDismiss(a.dialog);
        LinearLayout top = a.pinnedHeader(list);
        if (slot < draft.links.size()) {
            String id = draft.links.get(slot);
            LinearLayout current = a.add(top, a.row());
            a.fill(
                    current,
                    a.truncate(
                            a.text(
                                    draft.names.getOrDefault(id, a.homeSettings.label(id)),
                                    14,
                                    660,
                                    INK),
                            2));
            a.fit(current, a.linkButton(a.t("Rename", "重新命名"), () -> rename(id)));
        }
        search = a.directorySearch(top, a.t("App actions and myNTU", "App 功能與 myNTU 服務"));
        search.addTextChangedListener(
                new TextWatcher() {
                    public void onTextChanged(CharSequence s, int start, int before, int count) {}

                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    public void afterTextChanged(Editable s) {
                        limit = 22;
                        draw();
                    }
                });
        draw();
    }

    private void returnOnDismiss(Dialog current) {
        current.setOnDismissListener(
                d -> {
                    if (a.dialog == d) a.dialog = null;
                    if (!chosen && a.dialog == null && !a.isDestroyed() && !a.isFinishing())
                        done.run();
                });
    }

    private void rename(String id) {
        LinearLayout panel = a.sheet(a.t("Rename shortcut", "重新命名捷徑"));
        returnOnDismiss(a.dialog);
        String official = a.homeSettings.label(id);
        a.add(panel, a.note(official));
        EditText name =
                a.field(
                        panel,
                        a.t("Name on Home", "首頁名稱"),
                        draft.names.getOrDefault(id, ""),
                        official,
                        false,
                        36);
        name.setSaveEnabled(false);
        name.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        a.space(panel, 14);
        a.add(
                panel,
                a.button(
                        a.t("Use name", "使用名稱"),
                        true,
                        () -> {
                            chosen = true;
                            draft.rename(id, name.getText().toString());
                            done.run();
                        }));
        a.add(
                panel,
                a.linkButton(
                        a.t("Use original name", "使用原始名稱"),
                        () -> {
                            chosen = true;
                            draft.rename(id, "");
                            done.run();
                        }));
    }

    private void draw() {
        list.removeAllViews();
        if (limit == 22) ((ScrollView) list.getParent()).scrollTo(0, 0);
        String q = MyNtuOptions.fold(search.getText().toString());
        LinearLayout card = a.add(list, a.card());
        boolean assignedMatch = false;
        for (HomeLayout.Link link : HomeLayout.Link.values()) {
            if (!MyNtuOptions.fold(link.en + " " + link.zh).contains(q)) continue;
            if (slot >= draft.links.size() && draft.links.contains(link.name()))
                assignedMatch = true;
            else entry(card, link.name(), link.icon, a.t(link.en, link.zh));
        }
        List<MyNtuSites.Site> sites = MyNtuOptions.matches(q, "", a.zh);
        boolean matchingAssigned =
                slot >= draft.links.size()
                        && sites.removeIf(site -> draft.links.contains("site." + site.id));
        if (card.getChildCount() == 0) list.removeView(card);
        if (!sites.isEmpty()) {
            if (card.getChildCount() > 0) a.space(list, 13);
            a.section(list, "myNTU", null);
            LinearLayout campus = a.add(list, a.card());
            for (int i = 0; i < Math.min(limit, sites.size()); i++) {
                MyNtuSites.Site site = sites.get(i);
                entry(campus, "site." + site.id, site.icon, site.label(a.zh));
            }
            if (sites.size() > limit)
                a.add(
                        list,
                        a.linkButton(
                                a.t("Show more", "顯示更多"),
                                () -> {
                                    limit += 30;
                                    draw();
                                }));
        } else if (card.getChildCount() == 0) {
            boolean already = matchingAssigned || assignedMatch;
            a.add(
                    list,
                    a.note(
                            already
                                    ? a.t("Already on Home", "已加入首頁")
                                    : a.t("No matching shortcuts", "找不到符合的捷徑")));
        }
    }

    private void entry(LinearLayout group, String id, String icon, String label) {
        int index = draft.links.indexOf(id);
        a.menu(
                group,
                index == slot ? "CheckCircle2" : icon,
                label,
                index < 0 ? null : a.t("Shortcut ", "捷徑 ") + (index + 1),
                () -> {
                    chosen = true;
                    draft.assign(slot, id);
                    done.run();
                });
    }
}
