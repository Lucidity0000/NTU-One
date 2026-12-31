package app.ntucool.companion;

import com.sun.mail.pop3.POP3Folder;
import com.sun.mail.pop3.POP3Message;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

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
 * verified login. Messages and drafts stay in memory.
 */
final class MailClient implements AutoCloseable {
    static final String STUDENTS = "msa.ntu.edu.tw",
            OTHERS = "ccms.ntu.edu.tw",
            SEND = "smtps.ntu.edu.tw";
    static final int RECEIVE_PORT = 995, SEND_PORT = 465, BATCH = 15;
    static final int MAX_MESSAGE = 6 * 1024 * 1024, MAX_TEXT = 160000;
    final String user, address, server;
    private char[] password;
    private final Session session;
    private volatile boolean closed;

    static final class Letter {
        final String from, address, subject, key, reply, id;
        final int number;
        final long time;

        Letter(
                int number,
                String id,
                String from,
                String address,
                String reply,
                String subject,
                long time) {
            this.number = number;
            this.id = id;
            this.from = from;
            this.address = address;
            this.reply = reply;
            this.subject = subject;
            this.time = time;
            this.key = id.isEmpty() ? time + "\n" + from + "\n" + subject : id;
        }
    }

    static final class Batch {
        final int total;
        final List<Letter> letters = new ArrayList<>();

        Batch(int total) {
            this.total = total;
        }
    }

    static final class Body {
        String plain = "", html = "";
        int parts;
        boolean attachments, clipped;
    }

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

    private void check() throws IOException {
        if (closed || Thread.currentThread().isInterrupted()) throw new IOException();
    }

    @Override
    public synchronized void close() {
        closed = true;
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
            return action.run(inbox);
        } finally {
            if (inbox != null)
                try {
                    if (inbox.isOpen()) inbox.close(false);
                } catch (MessagingException ignored) {
                }
            try {
                store.close();
            } catch (MessagingException ignored) {
            }
        }
    }

    Batch recent(int before) throws MessagingException, IOException {
        return receive(
                inbox -> {
                    int total = inbox.getMessageCount();
                    if (before > total + 1) throw new RefreshNeeded();
                    int end = before <= 0 ? total : Math.min(before - 1, total);
                    Batch batch = new Batch(total);
                    for (int id = end; id > Math.max(0, end - BATCH); id--) {
                        check();
                        POP3Message remote = (POP3Message) inbox.getMessage(id);
                        // TOP fetches headers only. Never bulk-download message bodies or
                        // attachments.
                        try (InputStream top = remote.top(0)) {
                            if (top == null) throw new IOException();
                            batch.letters.add(header(new MimeMessage(session, top), id));
                        }
                    }
                    return batch;
                });
    }

    Body read(Letter letter) throws MessagingException, IOException {
        return receive(
                inbox -> {
                    if (letter.number < 1 || inbox.getMessageCount() < letter.number)
                        throw new RefreshNeeded();
                    POP3Message message = (POP3Message) inbox.getMessage(letter.number);
                    Letter actual = header(message, letter.number);
                    if (!actual.key.equals(letter.key)) throw new RefreshNeeded();
                    int size = message.getSize();
                    if (size < 0 || size > MAX_MESSAGE) throw new Large();
                    check();
                    return body(message);
                });
    }

    static Letter header(MimeMessage message, int number) throws MessagingException {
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
        Date when = message.getSentDate();
        return new Letter(
                number,
                clean(message.getMessageID(), 300),
                from.isEmpty() ? email : from,
                email,
                reply,
                clean(message.getSubject(), 500),
                when == null ? 0 : when.getTime());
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
        extract(message, result, 0);
        return result;
    }

    private static void extract(Part part, Body out, int depth)
            throws MessagingException, IOException {
        if (depth > 8 || ++out.parts > 48) {
            out.clipped = true;
            return;
        }
        if (Part.ATTACHMENT.equalsIgnoreCase(part.getDisposition()) || part.getFileName() != null) {
            out.attachments = true;
            return;
        }
        if (part.isMimeType("multipart/*") && part instanceof MimePart) {
            MimeMultipart children = new MimeMultipart(new MimePartDataSource((MimePart) part));
            int count = children.getCount();
            if (count > 48) out.clipped = true;
            for (int i = 0; i < Math.min(count, 48) && out.parts < 48; i++)
                extract(children.getBodyPart(i), out, depth + 1);
            return;
        }
        boolean plain = part.isMimeType("text/plain");
        if (!plain && !part.isMimeType("text/html")) {
            out.attachments = true;
            return;
        }
        if (plain ? !out.plain.isEmpty() : !out.html.isEmpty()) return;
        Charset charset = StandardCharsets.UTF_8;
        try {
            String declared = new ContentType(part.getContentType()).getParameter("charset");
            if (declared != null) charset = Charset.forName(MimeUtility.javaCharset(declared));
        } catch (RuntimeException | MessagingException unsupported) {
            /* Best effort with UTF-8. */
        }
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        try (InputStream in = part.getInputStream()) {
            byte[] bytes = new byte[8192];
            for (int n; (n = in.read(bytes)) != -1; ) {
                int length = Math.min(n, MAX_TEXT - data.size());
                data.write(bytes, 0, length);
                if (n != length) {
                    out.clipped = true;
                    break;
                }
            }
        }
        String text = new String(data.toByteArray(), charset).trim();
        if (plain) out.plain = text;
        else out.html = text;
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
        if (parent != null
                && parent.length() <= 250
                && parent.matches("<[^<>\\s\\p{Cntrl}]+@[^<>\\s\\p{Cntrl}]+>"))
            message.setHeader("In-Reply-To", parent);
        message.saveChanges();
        return message;
    }

    void send(String to, String subject, String text, String parent)
            throws MessagingException, IOException {
        check();
        MimeMessage message = compose(to, subject, text, parent);
        Transport transport = session.getTransport("smtps");
        try {
            transport.connect(SEND, SEND_PORT, user, forConnection());
            check();
            try {
                transport.sendMessage(message, message.getAllRecipients());
            } catch (javax.mail.SendFailedException rejected) {
                throw rejected;
            } catch (MessagingException failure) {
                throw new SendUncertain();
            }
        } finally {
            try {
                transport.close();
            } catch (MessagingException ignored) {
            }
        }
    }
}
