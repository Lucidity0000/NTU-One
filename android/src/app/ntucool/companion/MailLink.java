package app.ntucool.companion;

import java.net.IDN;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parse destinations locally. No DNS request, HTML fetch, intent parsing or URL resolution. */
final class MailLink {
    static final int LIMIT = 24;
    private static final Pattern URL =
            Pattern.compile(
                    "(?i)(?<![a-z0-9_@./+:-])(?:(?:https?://|www\\.|mailto:)[^\\p{Z}\\p{Cc}<>\"“”「」『』（）【】〈〉《》，。；、！？]+"
                        + "|([a-z0-9_.+!-]{1,64}@[a-z0-9.-]{1,189}\\.[a-z]{2,63})(?![a-z0-9_@+-]))");
    private static final Pattern INVALID =
            Pattern.compile("[\\\\\\p{Cc}\\p{Cf}\\p{Z}]|(?i)%(?:0[ad]|00)");
    final String url, host, label;
    final boolean email, secure;

    private MailLink(String url, String host, String label, boolean email, boolean secure) {
        this.url = url;
        this.host = host;
        this.label = label;
        this.email = email;
        this.secure = secure;
    }

    static MailLink parse(String raw, String caption) {
        if (raw == null || raw.length() > 2048 || INVALID.matcher(raw).find()) return null;
        String name =
                caption == null ? "" : caption.replaceAll("[\\p{Cc}\\p{Cf}\\p{Z}]+", " ").trim();
        if (name.length() > 100)
            name = name.substring(0, Character.isHighSurrogate(name.charAt(99)) ? 99 : 100);
        if (raw.regionMatches(true, 0, "mailto:", 0, 7)) {
            // Import just one literal recipient, never a subject, Bcc list or body supplied by a
            // URL.
            String address = raw.substring(7).split("\\?", 2)[0];
            if (address.length() > 254
                    || !address.matches("[a-zA-Z0-9_.+!-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,63}"))
                return null;
            return new MailLink("mailto:" + address, address, name, true, false);
        }
        try {
            if (raw.regionMatches(true, 0, "www.", 0, 4)) raw = "https://" + raw;
            URI uri = URI.create(raw);
            boolean secure = "https".equalsIgnoreCase(uri.getScheme());
            if (!secure && !"http".equalsIgnoreCase(uri.getScheme())) return null;
            String authority = uri.getRawAuthority();
            if (authority == null || authority.indexOf('@') >= 0 || authority.indexOf('%') >= 0)
                return null;
            String[] parts = authority.split(":", -1);
            if (parts.length > 2) return null;
            String host = IDN.toASCII(parts[0], IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
            // Authenticated Webmail routes stay in the original session, even when a
            // download URL appears verbatim in a plain-text alternative.
            if (host.equals("wmail1.cc.ntu.edu.tw")) return null;
            if (host.length() > 253
                    || !host.contains(".")
                    || host.endsWith(".")
                    || !host.matches(".*\\.[a-z][a-z0-9-]*")) return null;
            if (parts.length == 2) {
                if (!parts[1].matches("[1-9][0-9]{0,4}") || Integer.parseInt(parts[1]) > 65535)
                    return null;
                host += ":" + parts[1];
            }
            String url =
                    (secure ? "https://" : "http://")
                            + host
                            + raw.substring(uri.getScheme().length() + 3 + authority.length());
            URI normalized = URI.create(url);
            if (normalized.getHost() == null || normalized.getUserInfo() != null) return null;
            String ascii = normalized.toASCIIString();
            if (ascii.length() > 4096) return null;
            return new MailLink(ascii, host, name, false, secure);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    static int add(List<MailLink> links, MailLink link) {
        if (link == null) return -1;
        for (int i = 0; i < links.size(); i++) if (links.get(i).url.equals(link.url)) return i;
        if (links.size() >= LIMIT) return -1;
        links.add(link);
        return links.size() - 1;
    }

    interface Found {
        void link(int start, int end, MailLink target);
    }

    static void find(CharSequence text, Found found) {
        Matcher matcher = URL.matcher(text);
        for (int n = 0; n < 96 && matcher.find(); n++) {
            if (matcher.end() - matcher.start() > 2048) continue;
            String raw = matcher.group();
            int end = raw.length();
            // Keep parentheses inside a URL, but drop any surrounding prose punctuation.
            int parens = 0;
            for (int i = 0; i < end; i++) {
                if (raw.charAt(i) == '(') parens++;
                else if (raw.charAt(i) == ')') parens--;
            }
            while (end > 0) {
                char last = raw.charAt(end - 1);
                if (".,;!?'’".indexOf(last) < 0
                        && !(last == ')' && parens < 0)
                        && !(last == ']' && raw.indexOf('[') < 0)
                        && !(last == '}' && raw.indexOf('{') < 0)) break;
                if (last == ')') parens++;
                end--;
            }
            MailLink link =
                    parse((matcher.group(1) == null ? "" : "mailto:") + raw.substring(0, end), "");
            if (link != null) found.link(matcher.start(), matcher.start() + end, link);
        }
    }
}
