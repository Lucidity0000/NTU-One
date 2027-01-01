package app.ntucool.companion;

import static app.ntucool.companion.Design.*;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.PersistableBundle;
import android.text.Html;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.URLSpan;
import android.view.View;
import android.view.textclassifier.TextClassifier;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Native link review. Only an explicit tap on a reviewed HTTPS destination can leave the app. */
final class MailLinks {
    private final Design a;
    private final Consumer<String> compose;

    MailLinks(Design a, Consumer<String> compose) {
        this.a = a;
        this.compose = compose;
    }

    private final class Link extends ClickableSpan {
        final MailLink target;

        Link(MailLink target) {
            this.target = target;
        }

        @Override
        public void onClick(View v) {
            review(v, target);
        }

        @Override
        public void updateDrawState(TextPaint paint) {
            paint.setColor(a.fg(BLUE));
            paint.setUnderlineText(true);
        }
    }

    // The converter sees only locally generated #indices. Remove every URLSpan before
    // publishing the text, including when the index is invalid.
    CharSequence html(String html, List<MailLink> targets) {
        if (html.isEmpty()) return "";
        try {
            String safe = MailClient.formattedText(html, targets);
            SpannableStringBuilder text =
                    new SpannableStringBuilder(Html.fromHtml(safe, Html.FROM_HTML_MODE_COMPACT));
            for (URLSpan span : text.getSpans(0, text.length(), URLSpan.class)) {
                int start = text.getSpanStart(span), end = text.getSpanEnd(span);
                text.removeSpan(span);
                String id = span.getURL();
                if (id != null && id.matches("#[0-9]{1,2}") && end > start) {
                    int n = Integer.parseInt(id.substring(1));
                    if (n < targets.size())
                        text.setSpan(
                                new Link(targets.get(n)),
                                start,
                                end,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
            return text.toString().trim().isEmpty() ? "" : text;
        } catch (RuntimeException | LinkageError invalid) {
            targets.clear();
            return "";
        }
    }

    void display(LinearLayout parent, CharSequence value, List<MailLink> targets) {
        SpannableStringBuilder text = new SpannableStringBuilder(value);
        List<MailLink> extra = new ArrayList<>(targets);
        MailLink.find(
                text,
                (start, end, target) -> {
                    if (text.getSpans(start, end, ClickableSpan.class).length == 0)
                        text.setSpan(
                                new Link(target), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                });
        Link[] inline = text.getSpans(0, text.length(), Link.class);
        for (Link link : inline) extra.removeIf(other -> other.url.equals(link.target.url));
        if (text.length() > 0) {
            TextView body = a.add(parent, a.text("", 15, 470, INK));
            body.setLineSpacing(a.dp(4), 1.1f);
            body.setSaveEnabled(false);
            body.setTextIsSelectable(true);
            body.setTextClassifier(TextClassifier.NO_OP);
            body.setText(text);
            if (inline.length > 0) body.setMovementMethod(LinkMovementMethod.getInstance());
        }
        // Keep labelled HTML destinations reachable in the plain alternative and in
        // synced Webmail text, where a character range cannot be matched reliably.
        if (extra.isEmpty()) return;
        a.space(parent, 12);
        a.add(parent, a.title(a.t("Links", "連結") + "  ·  " + extra.size(), 15));
        a.space(parent, 8);
        list(parent, extra);
    }

    void list(LinearLayout parent, List<MailLink> extra) {
        LinearLayout list = a.add(parent, a.card());
        for (MailLink link : extra) {
            if (list.getChildCount() > 0) a.rule(list);
            String subtitle = link.host;
            if (link.label.isEmpty()) {
                subtitle = link.email ? a.t("Email address", "電子郵件地址") : link.url;
                if (subtitle.length() > 100) subtitle = subtitle.substring(0, 100) + "…";
            }
            View row =
                    a.add(
                            list,
                            a.rowButton(
                                    link.email ? "Mail" : "Globe",
                                    link.label.isEmpty() ? link.host : link.label,
                                    subtitle,
                                    INK,
                                    () -> {}));
            row.setOnClickListener(v -> review(v, link));
        }
    }

    private Design.Overlay active;

    void review(View source, MailLink link) {
        if (!source.isAttachedToWindow() || a.isDestroyed() || a.isFinishing() || active != null)
            return;
        Design.Overlay review =
                a
                .new Overlay(
                        source,
                        link.email ? a.t("Email address", "電子郵件地址") : a.t("Link preview", "連結預覽"));
        active = review;
        review.onDismiss =
                () -> {
                    if (active == review) active = null;
                };
        LinearLayout content = review.content;
        LinearLayout identity = a.add(content, a.row());
        a.add(
                identity,
                a.icon(
                        link.email ? "Mail" : link.secure ? "Globe" : "CircleAlert",
                        link.email || link.secure ? BLUE : RED),
                21,
                21);
        a.space(identity, 9);
        TextView host = a.fill(identity, a.title(link.host, 17));
        host.setTextDirection(View.TEXT_DIRECTION_LTR);
        a.space(content, 12);
        if (!link.email) {
            TextView url =
                    a.add(
                            content,
                            a.round(
                                    a.pad(a.text(link.url, 14, 490, INK), 13, 12),
                                    FAINT,
                                    12,
                                    LINE));
            url.setTextDirection(View.TEXT_DIRECTION_LTR);
            url.setTextClassifier(TextClassifier.NO_OP);
            url.setSaveEnabled(false);
            url.setTextIsSelectable(true);
            a.space(content, 12);
            a.add(
                    content,
                    a.note(
                            link.secure
                                    ? a.t(
                                            "Check the address before opening it in another app.",
                                            "以其他應用程式開啟前，請確認網址。")
                                    : a.t(
                                            "This HTTP link is unencrypted. You can copy the"
                                                    + " address.",
                                            "此 HTTP 連結未加密。你可以複製網址。")));
            a.space(content, 14);
        }
        LinearLayout buttons = a.add(content, a.row());
        a.fill(
                        buttons,
                        a.button(
                                a.t("Copy", "複製"),
                                false,
                                () -> {
                                    copy(link.email ? link.host : link.url);
                                    review.dismiss();
                                }))
                .setFilterTouchesWhenObscured(true);
        if ((link.email && compose != null) || link.secure) {
            a.space(buttons, 10);
            String label = link.email ? a.t("Compose", "撰寫郵件") : a.t("Open link", "開啟連結");
            a.fill(
                            buttons,
                            a.button(
                                    label,
                                    true,
                                    () -> {
                                        review.dismiss();
                                        if (link.email) compose.accept(link.host);
                                        else open(link);
                                    }))
                    .setFilterTouchesWhenObscured(true);
        }
    }

    private void copy(String address) {
        ClipData clip = ClipData.newPlainText(a.t("Address", "網址或地址"), address);
        PersistableBundle privacy = new PersistableBundle();
        privacy.putBoolean("android.content.extra.IS_SENSITIVE", true);
        clip.getDescription().setExtras(privacy);
        a.getSystemService(ClipboardManager.class).setPrimaryClip(clip);
        if (android.os.Build.VERSION.SDK_INT < 33) a.toast(a.t("Copied", "已複製"));
    }

    private void open(MailLink link) {
        if (!link.secure || !link.url.startsWith("https://")) return;
        Intent browse =
                new Intent(Intent.ACTION_VIEW, Uri.parse(link.url))
                        .addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            a.startActivity(Intent.createChooser(browse, a.t("Open link", "開啟連結")));
        } catch (RuntimeException unavailable) {
            a.toast(
                    a.t(
                            "No app could open this link. Copy the address instead.",
                            "沒有可開啟此連結的應用程式，請複製網址。"));
        }
    }
}
