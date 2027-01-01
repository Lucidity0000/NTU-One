package app.ntucool.companion;

import com.sun.mail.pop3.POP3Folder;
import com.sun.mail.pop3.POP3Message;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;
import org.jsoup.safety.Cleaner;
import org.jsoup.safety.Safelist;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import javax.mail.Address;
import javax.mail.Folder;
import javax.mail.Message;
import javax.mail.MessagingException;
import javax.mail.Part;
import javax.mail.Session;
import javax.mail.Store;
import javax.mail.Transport;
import javax.mail.internet.ContentType;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;
import javax.mail.internet.MimeMultipart;
import javax.mail.internet.MimePart;
import javax.mail.internet.MimePartDataSource;
import javax.mail.internet.MimeUtility;

/**
 * Direct, user-initiated client for the POP3S and SMTPS services published by NTU. No network
 * endpoint comes from the UI. Only an explicit opt-in permits the separate mail vault to remember a
 * verified login. POP has no remote folders. Native folder changes are device-only, in a separate
 * encrypted file, and never issue delete or expunge commands.
 */
final class MailClient implements AutoCloseable {
    static final String STUDENTS = "msa.ntu.edu.tw",
            OTHERS = "ccms.ntu.edu.tw",
            SEND = "smtps.ntu.edu.tw";
    static final int HOME_LIMIT = 30;
    static final int RECEIVE_PORT = 995, SEND_PORT = 465, BATCH = 15;
    static final int MAX_MESSAGE = 6 * 1024 * 1024, MAX_TEXT = 160000;
    static final int PREVIEW_LINES = 32, PREVIEW_CHARS = 160;
    private static final int PREVIEW_BYTES = 16384;
    final String user, address, server;
    private char[] password;
    private final Session session;
    private volatile boolean closed, verified;
    private volatile MailFolders folders;
    // Display data only, scoped to this verified connection. A POP message number is
    // never a cache key. Servers without a stable UIDL always get a fresh TOP request.
    private static final int BULK_UID_LIMIT = 2000;
    private final Map<String, Letter> summaries = cache();
    // A header can satisfy Home but never an inbox request for a body preview.
    private final Map<String, Letter> homeSummaries = cache();

    private static Map<String, Letter> cache() {
        return new LinkedHashMap<String, Letter>(64, .75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Letter> oldest) {
                return size() > 4 * BATCH;
            }
        };
    }

    private boolean cachedPreviews;
    final String owner;

    enum Box {
        INBOX,
        DRAFTS,
        SENT,
        JUNK,
        TRASH
    }

    static boolean supportsFolders(int provider) {
        return provider == 0 || provider == 1;
    }

    void enableFolders(MailFolders storage) {
        folders = storage;
    }

    private MailFolders local() throws IOException {
        check();
        if (!verified || folders == null) throw new NoFolder();
        return folders;
    }

    static final class Letter {
        final String from, address, subject, key, reply, id, to, owner, uid;
        final Box box, original;
        final int number;
        final long time, received;
        // Display only. Never include body text in message identity or encrypted POP references.
        String preview = "";

        Letter(
                int number,
                String id,
                String from,
                String address,
                String reply,
                String subject,
                long time) {
            this(number, id, from, address, reply, subject, time, "", "", "", Box.INBOX, Box.INBOX);
        }

        Letter(
                int number,
                String id,
                String from,
                String address,
                String reply,
                String subject,
                long time,
                String to,
                String owner,
                String uid,
                Box box,
                Box original) {
            this(
                    number, id, from, address, reply, subject, time, to, owner, uid, box, original,
                    time);
        }

        private Letter(
                int number,
                String id,
                String from,
                String address,
                String reply,
                String subject,
                long time,
                String to,
                String owner,
                String uid,
                Box box,
                Box original,
                long received) {
            this.received = received;
            this.to = to;
            this.owner = owner;
            this.uid = uid;
            this.box = box;
            this.original = original;
            this.number = number;
            this.id = id;
            this.from = from;
            this.address = address;
            this.reply = reply;
            this.subject = subject;
            this.time = time;
            this.key =
                    uid + "\n" + id + "\n" + time + "\n" + address + "\n" + from + "\n" + subject;
        }

        Letter in(int number, Box box) {
            return new Letter(
                    number, id, from, address, reply, subject, time, to, owner, uid, box, original,
                    received);
        }
    }

    static final class Batch {
        final int total;
        int nextBefore;
        boolean storageUnavailable;
        final List<Letter> letters = new ArrayList<>();

        Batch(int total) {
            this.total = total;
        }

        List<Letter> since(long cutoff, long now, String owner) {
            List<Letter> rows = new ArrayList<>();
            if (cutoff <= 0 || cutoff > now) return rows;
            for (Letter item : letters) {
                if (item.box != Box.INBOX
                        || !owner.equals(item.owner)
                        || item.received <= cutoff
                        || item.received > now) continue;
                rows.add(item);
            }
            rows.sort((a, b) -> Long.compare(b.received, a.received));
            return rows.subList(0, Math.min(rows.size(), HOME_LIMIT));
        }
    }

    static final class Attachment {
        final String name, type;
        final byte[] data;
        final Charset charset;

        Attachment(String name, String type, byte[] data, Charset charset) {
            this.name = name;
            this.type = MailFile.type(name, type, data);
            this.data = data;
            this.charset = charset;
        }

        String text() {
            return MailFile.text(data, charset, MAX_TEXT);
        }
    }

    static final class Body {
        final List<Attachment> files = new ArrayList<>();
        private int bytes;
        String plain = "", html = "", parent = "";
        int parts;
        boolean attachments, clipped;

        int cacheBytes() {
            // Budget room for metadata as well as decoded text and attachment buffers.
            return 128 * 1024 + bytes + 2 * (plain.length() + html.length());
        }
    }

    static final class NoFolder extends IOException {}

    static final class FolderFull extends IOException {}

    static final class RefreshNeeded extends IOException {}

    static final class Large extends IOException {}

    static final class SendUncertain extends IOException {}

    static String userName(String input) {
        if (input == null) return "";
        String name = input.trim().toLowerCase(Locale.ROOT);
        if (name.endsWith("@ntu.edu.tw")) name = name.substring(0, name.length() - 11);
        return name.matches("[a-z0-9][a-z0-9_.-]{0,63}") ? name : "";
    }

    static boolean recipient(String to) {
        if (to == null
                || to.length() > 254
                || !to.matches("[a-zA-Z0-9.!#$%&'*+/=?^_{}|~-]+@[a-zA-Z0-9.-]+[.][a-zA-Z]{2,63}"))
            return false;
        try {
            InternetAddress address = new InternetAddress(to, true);
            address.validate();
            return !address.isGroup() && to.equals(address.getAddress());
        } catch (MessagingException invalid) {
            return false;
        }
    }

    static Properties configuration() {
        Properties cfg = new Properties();
        cfg.setProperty("mail.debug", "false");
        String protocols = "TLSv1.2";
        try {
            String[] enabled =
                    javax.net.ssl.SSLContext.getDefault().getDefaultSSLParameters().getProtocols();
            if (Arrays.asList(enabled).contains("TLSv1.3")) protocols = "TLSv1.3 TLSv1.2";
        } catch (java.security.NoSuchAlgorithmException unavailable) {
            // Android 8 supports TLS 1.2 even if a provider doesn't enumerate its protocols.
        }
        for (String prefix : new String[] {"mail.pop3s.", "mail.smtps."}) {
            cfg.setProperty(prefix + "ssl.enable", "true");
            cfg.setProperty(prefix + "ssl.checkserveridentity", "true");
            cfg.setProperty(prefix + "ssl.protocols", protocols);
            cfg.setProperty(prefix + "connectiontimeout", "14000");
            cfg.setProperty(prefix + "timeout", "18000");
            cfg.setProperty(prefix + "writetimeout", "18000");
            cfg.setProperty(prefix + "ssl.socketFactory.fallback", "false");
        }
        cfg.setProperty("mail.pop3s.auth.mechanisms", "LOGIN");
        cfg.setProperty("mail.pop3s.filecache.enable", "false");
        cfg.setProperty("mail.smtps.auth", "true");
        cfg.setProperty("mail.smtps.auth.mechanisms", "PLAIN LOGIN");
        cfg.setProperty("mail.smtps.sendpartial", "false");
        cfg.setProperty("mail.smtps.quitwait", "false");
        cfg.setProperty("mail.smtps.localhost", "[127.0.0.1]");
        return cfg;
    }

    MailClient(String login, char[] secret, int provider) {
        user = userName(login);
        if (user.isEmpty()
                || secret == null
                || secret.length < 1
                || secret.length > 512
                || (provider != 0 && provider != 1)) throw new IllegalArgumentException();
        for (char c : secret)
            if (c == '\r' || c == '\n' || c == 0) throw new IllegalArgumentException();
        server = provider == 0 ? STUDENTS : OTHERS;
        address = user + "@ntu.edu.tw";
        owner = server + "|" + user;
        password = secret.clone();
        Properties properties = configuration();
        properties.setProperty("mail.from", address);
        properties.setProperty("mail.user", user);
        session = Session.getInstance(properties);
    }

    private synchronized String forConnection() throws IOException {
        if (closed || password == null) throw new IOException();
        return new String(password);
    }

    /** The opt-in storage job must wipe its private copy, including on cancellation. */
    synchronized char[] copyForStorage() {
        if (closed || password == null) throw new IllegalStateException();
        return password.clone();
    }

    void check() throws IOException {
        if (closed || Thread.currentThread().isInterrupted()) throw new IOException();
    }

    @Override
    public synchronized void close() {
        closed = true;
        summaries.clear();
        homeSummaries.clear();
        if (password != null) Arrays.fill(password, '\0');
        password = null;
    }

    private interface Read<T> {
        T run(POP3Folder inbox) throws MessagingException, IOException;
    }

    private <T> T receive(Read<T> action) throws IOException, MessagingException {
        check();
        Store store = session.getStore("pop3s");
        POP3Folder inbox = null;
        try {
            store.connect(server, RECEIVE_PORT, user, forConnection());
            check();
            inbox = (POP3Folder) store.getFolder("INBOX");
            inbox.open(Folder.READ_ONLY);
            check();
            verified = true;
            return action.run(inbox);
        } finally {
            if (inbox != null)
                try {
                    // POP3Folder.isOpen() sends a blocking NOOP. Close directly, including
                    // when a dropped connection has already closed the folder.
                    inbox.close(false);
                } catch (MessagingException | IllegalStateException ignored) {
                }
            try {
                store.close();
            } catch (MessagingException ignored) {
            }
        }
    }

    Batch recent(int before) throws MessagingException, IOException {
        return recent(Box.INBOX, before);
    }

    Batch recent(Box box, int before) throws MessagingException, IOException {
        return recent(box, before, true);
    }

    Batch recent(Box box, int before, boolean previews) throws MessagingException, IOException {
        return recent(box, before, previews, null, () -> false);
    }

    Batch recent(
            Box box,
            int before,
            boolean previews,
            Consumer<Batch> initial,
            BooleanSupplier interrupted)
            throws MessagingException, IOException {
        return recent(box, before, previews, initial, interrupted, -1);
    }

    // Home only needs the newest headers. Do not purge the inbox preview cache or
    // populate it with incomplete entries, even if message previews are enabled.
    Batch homeHeaders(long cutoff, BooleanSupplier interrupted)
            throws MessagingException, IOException {
        return homeHeaders(cutoff, null, interrupted);
    }

    Batch homeHeaders(long cutoff, Consumer<Batch> initial, BooleanSupplier interrupted)
            throws MessagingException, IOException {
        return recent(Box.INBOX, 0, false, initial, interrupted, Math.max(0, cutoff));
    }

    private Batch recent(
            Box box,
            int before,
            boolean previews,
            Consumer<Batch> initial,
            BooleanSupplier interrupted,
            long homeSince)
            throws MessagingException, IOException {
        boolean home = homeSince >= 0;
        check();
        if (box != Box.INBOX) return local().list(this, box, before, previews);
        return receive(
                inbox -> {
                    int total = inbox.getMessageCount();
                    if (before > total + 1) throw new RefreshNeeded();
                    int end = before <= 0 ? total : Math.min(before - 1, total);
                    Batch batch = new Batch(total);
                    if (!home)
                        synchronized (this) {
                            if (cachedPreviews != previews) summaries.clear();
                            cachedPreviews = previews;
                        }
                    // JavaMail's UID fetch reads the whole UID list. Avoid doing that
                    // for very large inboxes or for a single remaining message.
                    if (folders != null && end > 1 && total <= BULK_UID_LIMIT) fetchUids(inbox);
                    Set<String> hidden = new HashSet<>();
                    if (folders != null) {
                        try {
                            hidden = local().hidden(this);
                        } catch (IOException unavailable) {
                            check();
                            batch.storageUnavailable = true;
                        }
                    }
                    // TOP returns headers plus at most the requested number of body lines.
                    // Never use RETR or open a message to fill in a missing preview.
                    boolean prefixes = previews;
                    int id = end;
                    boolean published = false;
                    int limit = home ? HOME_LIMIT : BATCH;
                    while (id > 0 && batch.letters.size() < limit && end - id < 3 * BATCH) {
                        check();
                        // Allow for out-of-order deliveries while avoiding a long sequence of
                        // header requests on a quiet day.
                        if (home && homeSince > 0 && batch.letters.size() >= 5) {
                            int n = batch.letters.size();
                            if (batch.letters.get(n - 1).received <= homeSince
                                    && batch.letters.get(n - 2).received <= homeSince
                                    && batch.letters.get(n - 3).received <= homeSince) break;
                        }
                        if (initial != null && !published && batch.letters.size() >= 3) {
                            // Send a stable slice. The caller may choose to open one of these
                            // messages immediately instead of waiting for the rest of the list.
                            Batch slice = new Batch(total);
                            slice.letters.addAll(batch.letters);
                            slice.nextBefore = id + 1;
                            slice.storageUnavailable = batch.storageUnavailable;
                            published = true;
                            initial.accept(slice);
                        }
                        if ((home || published) && interrupted.getAsBoolean()) break;
                        POP3Message remote = (POP3Message) inbox.getMessage(id);
                        String uid = uid(inbox, remote);
                        Letter prior = cached(uid, home);
                        if (prior != null) {
                            if (!hidden.contains(prior.key)) {
                                Letter row = prior.in(id, Box.INBOX);
                                if (!home) row.preview = prior.preview;
                                batch.letters.add(row);
                            }
                            id--;
                            continue;
                        }
                        InputStream prefix = prefixes ? remote.top(PREVIEW_LINES) : null;
                        if (prefix == null) prefixes = false; // Some servers allow only TOP 0.
                        try (InputStream top = prefixes ? prefix : remote.top(0)) {
                            if (top == null) throw new IOException();
                            MimeMessage message = new MimeMessage(session, top);
                            Letter row = header(message, id, owner, uid);
                            if (!hidden.contains(row.key)) {
                                if (prefixes) row.preview = preview(message);
                                if (home || !previews || prefixes) remember(row, home);
                                batch.letters.add(row);
                            }
                        }
                        id--;
                    }
                    batch.nextBefore = id == 0 ? 0 : id + 1;
                    return batch;
                });
    }

    private synchronized Letter cached(String uid, boolean home) {
        if (uid.isEmpty()) return null;
        Letter recent = summaries.get(uid);
        return recent == null && home ? homeSummaries.get(uid) : recent;
    }

    private synchronized void remember(Letter row, boolean home) {
        // Only cache RFC 1939 unique IDs. Never hold onto a result after close().
        if (!closed && row.uid.matches("[!-~]{1,70}"))
            (home ? homeSummaries : summaries).put(row.uid, row);
    }

    private static void fetchUids(POP3Folder inbox) throws MessagingException {
        javax.mail.FetchProfile fp = new javax.mail.FetchProfile();
        fp.add(javax.mail.UIDFolder.FetchProfileItem.UID);
        inbox.fetch(new Message[] {inbox.getMessage(1)}, fp);
    }

    private String uid(POP3Folder inbox, POP3Message remote) throws MessagingException {
        // POP message numbers can change between connections. UIDL is optional.
        return folders == null ? "" : clean(inbox.getUID(remote), 128);
    }

    Body read(Letter letter) throws MessagingException, IOException {
        check();
        if (!owner.equals(letter.owner)) throw new RefreshNeeded();
        if (letter.original != Box.INBOX) return local().read(this, letter);
        return receive(
                inbox -> {
                    POP3Message message = locate(inbox, letter);
                    Letter actual =
                            header(message, message.getMessageNumber(), owner, uid(inbox, message));
                    if (!actual.key.equals(letter.key)) throw new RefreshNeeded();
                    int size = message.getSize();
                    if (size < 0 || size > MAX_MESSAGE) throw new Large();
                    check();
                    return body(message);
                });
    }

    private POP3Message locate(POP3Folder inbox, Letter item)
            throws IOException, MessagingException {
        int count = inbox.getMessageCount();
        if (item.number >= 1 && item.number <= count) {
            POP3Message m = (POP3Message) inbox.getMessage(item.number);
            if (item.uid.isEmpty() || item.uid.equals(uid(inbox, m))) return m;
        }
        if (!item.uid.isEmpty() && count > 0 && count <= 50000) {
            // A server-side deletion renumbered an item marked locally. Fetch the
            // UID list once, without downloading unrelated headers or content.
            fetchUids(inbox);
            for (int i = count; i > 0; i--) {
                check();
                POP3Message candidate = (POP3Message) inbox.getMessage(i);
                if (item.uid.equals(uid(inbox, candidate))) return candidate;
            }
        }
        throw new RefreshNeeded();
    }

    void remove(Letter item) throws IOException {
        local().remove(this, item);
    }

    void move(Letter item, Box destination) throws IOException {
        local().move(this, item, destination);
    }

    void saveDraft(String to, String subject, String text, String parent) throws IOException {
        saveDraft(to, subject, text, parent, null);
    }

    void saveDraft(String to, String subject, String text, String parent, Letter prior)
            throws IOException {
        if (to == null
                || (!to.isEmpty() && !recipient(to))
                || subject == null
                || !subject.equals(clean(subject, 250))
                || text == null
                || text.length() > 48000
                || (to.isEmpty() && subject.isEmpty() && text.trim().isEmpty()))
            throw new IllegalArgumentException();
        local().save(this, Box.DRAFTS, to, subject, text, replyId(parent), prior);
    }

    static Letter header(MimeMessage message, int number) throws MessagingException {
        return header(message, number, "", "");
    }

    private static Letter header(MimeMessage message, int number, String owner, String uid)
            throws MessagingException {
        InternetAddress sender = null, target = null;
        try {
            sender = first(message.getFrom());
            target = first(message.getReplyTo());
        } catch (javax.mail.internet.AddressException malformed) {
            // Keep the rest of the inbox readable. No Reply action for an invalid destination.
        }
        String from =
                sender == null
                        ? clean(message.getHeader("From", null), 130)
                        : clean(sender.getPersonal(), 130);
        String email = sender == null ? "" : clean(sender.getAddress(), 254);
        String reply = target != null && recipient(target.getAddress()) ? target.getAddress() : "";
        String to = "";
        try {
            Address[] recipients = message.getRecipients(Message.RecipientType.TO);
            InternetAddress single = first(recipients);
            if (single != null && recipients.length == 1 && recipient(single.getAddress()))
                to = single.getAddress();
        } catch (javax.mail.internet.AddressException malformed) {
            // A malformed To header must not hide an otherwise readable message.
        }
        Date when = message.getSentDate();
        return new Letter(
                number,
                clean(message.getMessageID(), 300),
                from.isEmpty() ? email : from,
                email,
                reply,
                clean(message.getSubject(), 500),
                when == null ? 0 : when.getTime(),
                to,
                owner,
                uid,
                Box.INBOX,
                Box.INBOX,
                received(message, when));
    }

    // The first Received trace is the final delivery hop. The sender's Date may
    // be hours earlier. Keep Date in the existing key used by saved POP folders.
    private static long received(MimeMessage message, Date fallback) throws MessagingException {
        String[] traces = message.getHeader("Received");
        if (traces != null) {
            javax.mail.internet.MailDateFormat format = new javax.mail.internet.MailDateFormat();
            for (int i = 0; i < Math.min(8, traces.length); i++) {
                String line = traces[i];
                int split = line.lastIndexOf(';');
                if (split < 0 || line.length() - split > 256) continue;
                try {
                    Date arrival = format.parse(line.substring(split + 1).trim());
                    if (arrival != null) return arrival.getTime();
                } catch (java.text.ParseException | IllegalArgumentException ignored) {
                    // Malformed transit stamps must not break the inbox.
                }
            }
        }
        return fallback == null ? 0 : fallback.getTime();
    }

    private static InternetAddress first(Address[] list) {
        return list != null && list.length > 0 && list[0] instanceof InternetAddress
                ? (InternetAddress) list[0]
                : null;
    }

    static String clean(String value, int max) {
        if (value == null) return "";
        String text = value.replaceAll("[\\p{Cc}\\p{Cf}]+", " ").trim();
        return text.substring(0, Math.min(text.length(), max));
    }

    static Body body(MimeMessage message) throws MessagingException, IOException {
        Body result = new Body();
        extract(message, result, 0, false);
        return result;
    }

    static String snippet(String text) {
        String line = text.replaceAll("[\\p{Z}\\p{Cc}\\p{Cf}]+", " ").trim();
        if (line.length() <= PREVIEW_CHARS) return line;
        int end = PREVIEW_CHARS - 1;
        if (Character.isHighSurrogate(line.charAt(end - 1))) end--;
        return line.substring(0, end).trim() + "…";
    }

    // A TOP response often ends halfway through a multipart message. A malformed or
    // incomplete text part must never prevent the rest of the inbox from loading.
    static String preview(MimeMessage message) {
        Body prefix = new Body();
        try {
            // TOP is line-limited, but some senders generate exceptionally long lines.
            if (message.getSize() > 64 * 1024) return "";
            extract(message, prefix, 0, true);
            String plain = snippet(prefix.plain);
            if (!plain.isEmpty() || prefix.html.isEmpty()) return plain;
            return snippet(visibleHtml(prefix.html).body().text());
        } catch (MessagingException | IOException | RuntimeException malformed) {
            return "";
        }
    }

    private static Document visibleHtml(String html) {
        Document parsed = Jsoup.parseBodyFragment(html);
        Element body = parsed.body();
        body.select(
                        "head,title,script,style,noscript,template,form,iframe,object,svg,[hidden],[aria-hidden=true]")
                .remove();
        for (Element e : body.select("[style]")) {
            String style = e.attr("style").toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
            if (style.contains("display:none") || style.contains("visibility:hidden")) e.remove();
        }
        // Preserve useful descriptions in image-only notices without loading any image.
        for (Element image : body.select("img[alt]")) {
            String alt = snippet(image.attr("alt"));
            if (!alt.isEmpty()) image.replaceWith(new TextNode(" " + alt + " "));
        }
        return parsed;
    }

    static String formattedText(String html) {
        return formattedText(html, null);
    }

    // Only generated indices reach the HTML converter. Sender-supplied attributes, including
    // link destinations, stay out of Android's automatic URL handling.
    static String formattedText(String html, List<MailLink> links) {
        if (html.isEmpty()) return "";
        Document parsed = visibleHtml(html);
        Element body = parsed.body();
        if (body.getAllElements().size() > 2000) return new Element("p").text(body.text()).html();
        for (Element cell : body.select("td,th")) cell.appendText(" ");
        body.select("tr").tagName("div");
        Safelist textOnly =
                Safelist.none()
                        .addTags("p", "div", "br", "blockquote", "ul", "li")
                        .addTags("b", "strong", "i", "em", "u", "s", "tt")
                        .addTags("h1", "h2", "h3", "h4", "h5", "h6");
        if (links != null) {
            for (Element anchor : body.select("a")) {
                MailLink target = MailLink.parse(anchor.attr("href").trim(), anchor.text());
                int id = MailLink.add(links, target);
                if (id < 0) anchor.removeAttr("href");
                else {
                    anchor.attr("href", "#" + id);
                    if (anchor.text().isEmpty()) anchor.text(target.host);
                }
            }
            textOnly.addTags("a").addAttributes("a", "href");
        }
        Document safe = new Cleaner(textOnly).clean(parsed);
        safe.outputSettings().prettyPrint(false);
        return safe.body().html();
    }

    private static void extract(Part part, Body out, int depth, boolean preview)
            throws MessagingException, IOException {
        if (depth > 8 || ++out.parts > 48) {
            out.clipped = true;
            return;
        }
        String filename;
        try {
            filename = part.getFileName();
        } catch (MessagingException | RuntimeException malformed) {
            filename = "";
        }
        boolean file =
                Part.ATTACHMENT.equalsIgnoreCase(part.getDisposition())
                        || filename != null && !filename.trim().isEmpty();
        if (!file && part.isMimeType("multipart/*") && part instanceof MimePart) {
            MimeMultipart children = new MimeMultipart(new MimePartDataSource((MimePart) part));
            int count = children.getCount();
            for (int i = 0; i < count; i++) {
                if (out.parts >= 48) {
                    out.clipped = true;
                    break;
                }
                extract(children.getBodyPart(i), out, depth + 1, preview);
                if (preview && !out.plain.isEmpty()) break;
            }
            return;
        }
        boolean plain = part.isMimeType("text/plain");
        if (file || (!plain && !part.isMimeType("text/html"))) {
            if (!preview) attachment(part, filename, out);
            return;
        }
        if (plain ? !out.plain.isEmpty() : !out.html.isEmpty()) return;
        byte[] bytes = content(part, preview ? PREVIEW_BYTES : MAX_TEXT, out, true);
        String text = new String(bytes, charset(part)).trim();
        if (plain) out.plain = text;
        else out.html = text;
    }

    private static Charset charset(Part part) {
        try {
            String declared = new ContentType(part.getContentType()).getParameter("charset");
            if (declared != null) return Charset.forName(MimeUtility.javaCharset(declared));
        } catch (RuntimeException | MessagingException unsupported) {
            // Unknown character set, use UTF-8.
        }
        return StandardCharsets.UTF_8;
    }

    private static void attachment(Part part, String filename, Body out) {
        out.attachments = true;
        if (out.files.size() >= 24) {
            out.clipped = true;
            return;
        }
        String type = "application/octet-stream";
        try {
            String base =
                    new ContentType(part.getContentType()).getBaseType().toLowerCase(Locale.ROOT);
            if (base.matches("[a-z0-9.+_-]{1,40}/[a-z0-9.+_-]{1,96}")) type = base;
        } catch (MessagingException | RuntimeException ignored) {
            // Treat malformed or missing media types as arbitrary binary data.
        }
        if (filename != null) {
            try {
                filename = MimeUtility.decodeText(filename);
            } catch (IOException | RuntimeException ignored) {
                // Keep an undecodable label only after normalizing it.
            }
        }
        // A MIME filename is display text only, never a path or an implicit launch request.
        String name =
                clean(filename, 140).replaceAll("[\\\\/:*?\"<>|]", "_").replaceFirst("^[. ]+", "");
        if (name.isEmpty()) name = "attachment-" + (out.files.size() + 1);
        byte[] data = null;
        try {
            data = content(part, MAX_MESSAGE - out.bytes, out, false);
            if (data != null) out.bytes += data.length;
        } catch (IOException | MessagingException | RuntimeException malformed) {
            out.clipped = true;
        }
        out.files.add(new Attachment(name, type, data, charset(part)));
    }

    private static byte[] content(Part part, int max, Body out, boolean allowPrefix)
            throws IOException, MessagingException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        try (InputStream in = part.getInputStream()) {
            byte[] bytes = new byte[8192];
            for (int n; (n = in.read(bytes)) != -1; ) {
                int length = Math.min(n, max - data.size());
                data.write(bytes, 0, length);
                if (n != length) {
                    out.clipped = true;
                    if (!allowPrefix) return null;
                    break;
                }
            }
        }
        return data.toByteArray();
    }

    private static String replyId(String parent) {
        return parent != null
                        && parent.length() <= 250
                        && parent.matches("<[^<>\\s\\p{Cntrl}]+@[^<>\\s\\p{Cntrl}]+>")
                ? parent
                : "";
    }

    MimeMessage compose(String target, String subject, String text, String parent)
            throws MessagingException {
        if (!recipient(target)
                || subject == null
                || !subject.equals(clean(subject, 250))
                || subject.isEmpty()
                || text == null
                || text.trim().isEmpty()
                || text.length() > 48000) throw new IllegalArgumentException();
        MimeMessage message = new MimeMessage(session);
        message.setFrom(new InternetAddress(address, true));
        message.setRecipient(Message.RecipientType.TO, new InternetAddress(target, true));
        message.setSubject(subject, "UTF-8");
        message.setSentDate(new Date());
        message.setText(text, "UTF-8");
        if (!replyId(parent).isEmpty()) message.setHeader("In-Reply-To", parent);
        message.saveChanges();
        return message;
    }

    /**
     * True only if the server accepted delivery and the local Sent copy was saved. Once SMTP
     * accepts a message, no storage error can trigger a retry.
     */
    boolean send(String to, String subject, String text, String parent)
            throws MessagingException, IOException {
        return send(to, subject, text, parent, null);
    }

    boolean send(String to, String subject, String text, String parent, Letter prior)
            throws MessagingException, IOException {
        check();
        // Check that a persistent draft still belongs to this account and revision before SMTP.
        if (prior != null) {
            if (prior.box != Box.DRAFTS || prior.original != Box.DRAFTS) throw new RefreshNeeded();
            local().read(this, prior);
        }
        MimeMessage message = compose(to, subject, text, parent);
        Transport transport = session.getTransport("smtps");
        try {
            transport.connect(SEND, SEND_PORT, user, forConnection());
            check();
            try {
                transport.sendMessage(message, message.getAllRecipients());
            } catch (com.sun.mail.smtp.SMTPSendFailedException response) {
                // JavaMail also uses this subtype for EOF after the final DATA dot.
                // Only an explicit 4xx or 5xx is a known rejection.
                int code = response.getReturnCode();
                if (code >= 400 && code < 600) throw response;
                throw new SendUncertain();
            } catch (javax.mail.SendFailedException rejected) {
                Address[] delivered = rejected.getValidSentAddresses();
                if (delivered != null && delivered.length > 0) throw new SendUncertain();
                throw rejected;
            } catch (MessagingException | RuntimeException failure) {
                throw new SendUncertain();
            }
        } finally {
            try {
                transport.close();
            } catch (MessagingException | RuntimeException ignored) {
            }
        }
        try {
            local().save(this, Box.SENT, to, subject, text, replyId(parent), prior);
            return true;
        } catch (IOException | RuntimeException | LinkageError localFailure) {
            return false;
        }
    }
}
