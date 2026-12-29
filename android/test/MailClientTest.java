package app.ntucool.companion;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

import javax.mail.AuthenticationFailedException;
import javax.mail.Message;
import javax.mail.Session;
import javax.mail.internet.MimeMessage;

/** The integration test is compiled only against a temporary localhost version of the client. */
final class MailClientTest {
    static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    static void equal(Object expected, Object got) {
        if (!expected.equals(got)) throw new AssertionError(expected + " != " + got);
    }

    static void fail(String message) {
        throw new AssertionError(message);
    }

    static void validation() throws Exception {
        equal("b01234567", MailClient.userName("  B01234567@ntu.edu.tw "));
        equal("researcher", MailClient.userName("researcher"));
        for (String name :
                new String[] {
                    "your@university.invalid",
                    "other@ntu.edu.tw.x",
                    "../user",
                    "name\nother",
                    "",
                    "@ntu.edu.tw"
                }) equal("", MailClient.userName(name));
        for (String name :
                new String[] {
                    "x",
                    "a@bad",
                    "x@b.xyz,b@c.de",
                    "x@y.edu\r\nBcc: a@ntu.edu.tw",
                    "A <a@example.org>"
                }) check(!MailClient.recipient(name));
        check(MailClient.recipient("test+tag@sub.example.org"));
        Properties cfg = MailClient.configuration();
        for (String type : new String[] {"pop3s", "smtps"}) {
            equal("true", cfg.getProperty("mail." + type + ".ssl.enable"));
            equal("true", cfg.getProperty("mail." + type + ".ssl.checkserveridentity"));
            String enabled = cfg.getProperty("mail." + type + ".ssl.protocols");
            check(enabled.equals("TLSv1.3 TLSv1.2") || enabled.equals("TLSv1.2"));
            check(cfg.getProperty("mail." + type + ".ssl.trust") == null);
        }
        try {
            new MailClient("test", "mock".toCharArray(), 2);
            fail("Exchange routed to POP3");
        } catch (IllegalArgumentException expected) {
        }
        try {
            new MailClient("test", "bad\r\ninput".toCharArray(), 0);
            fail("Unsafe login");
        } catch (IllegalArgumentException expected) {
        }
        MailClient sample = new MailClient("fixture", "mock".toCharArray(), 0);
        try {
            sample.compose("test@example.org", "Title\nBcc: who@example.org", "x", "");
            fail("Header injection");
        } catch (IllegalArgumentException expected) {
        }
        MimeMessage mail =
                sample.compose("test@example.org", "研究會公告", "Hi!\r\n\r\n第二行", "<m@example.org>");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        mail.writeTo(bytes);
        MimeMessage roundTrip =
                new MimeMessage(
                        Session.getInstance(new Properties()),
                        new ByteArrayInputStream(bytes.toByteArray()));
        equal("研究會公告", roundTrip.getSubject());
        equal("fixture@ntu.edu.tw", roundTrip.getFrom()[0].toString());
        equal("test@example.org", roundTrip.getRecipients(Message.RecipientType.TO)[0].toString());
        equal("<m@example.org>", roundTrip.getHeader("In-Reply-To", null));
        check(MailClient.body(roundTrip).plain.contains("第二行"));
        String raw =
                "From: person@example.org\r\n"
                        + "Subject: HTML document\r\n"
                        + "MIME-Version: 1.0\r\n"
                        + "Content-Type: text/html; charset=UTF-8\r\n\r\n"
                        + "<b>Sample</b>";
        MailClient.Body body =
                MailClient.body(
                        new MimeMessage(
                                Session.getInstance(new Properties()),
                                new ByteArrayInputStream(raw.getBytes(StandardCharsets.UTF_8))));
        check(body.plain.isEmpty() && body.html.contains("<b>Sample</b>"));
        String big = "Content-Type: text/plain\r\n\r\n" + "x".repeat(175000);
        body =
                MailClient.body(
                        new MimeMessage(
                                Session.getInstance(new Properties()),
                                new ByteArrayInputStream(big.getBytes(StandardCharsets.UTF_8))));
        check(body.clipped && body.plain.length() == MailClient.MAX_TEXT);
        sample.close();
        try {
            sample.recent(0);
            fail("Closed client made a request");
        } catch (IOException expected) {
        }
        System.out.println(
                "PASS  mail validation, recipient checks, UTF-8, reply headers, HTML isolation,"
                        + " size limits, logout");
    }

    public static void main(String[] args) throws Exception {
        validation();
        if (args.length == 0) return;
        // This suite must never address NTU. Both ports are random and bind only to loopback.
        check(MailClient.STUDENTS.equals("localhost") && MailClient.SEND.equals("localhost"));
        check(MailClient.RECEIVE_PORT > 1024 && MailClient.SEND_PORT > 1024);
        try (MailClient student = new MailClient("fixture", "test-only".toCharArray(), 0)) {
            MailClient.Batch batch = student.recent(0);
            equal(2, batch.total);
            equal(2, batch.letters.size());
            MailClient.Letter newest = batch.letters.get(0);
            equal(2, newest.number);
            equal("台大課程", newest.subject);
            equal("Lab Team", newest.from);
            equal("team@example.org", newest.address);
            equal("office@example.org", newest.reply);
            equal(1, student.recent(2).letters.size());
            MailClient.Body body = student.read(newest);
            equal("第一行\r\n.Thank you!", body.plain);
            check(body.attachments && body.html.contains("example.invalid"));
            try {
                student.read(new MailClient.Letter(1, "wrong", "a", "x", "", "d", 0));
                fail("Wrong message identity");
            } catch (MailClient.RefreshNeeded expected) {
            }
            student.send("office@example.org", "Re: 台大課程", "Thanks!\r\n.hello\r\n謝謝", newest.id);
        }
        try (MailClient invalid = new MailClient("fixture", "wrong-fixture".toCharArray(), 0)) {
            try {
                invalid.recent(0);
                fail("Bad password accepted");
            } catch (AuthenticationFailedException expected) {
            }
        }
        try (MailClient mismatch = new MailClient("fixture", "test-only".toCharArray(), 1)) {
            check(MailClient.OTHERS.equals("127.0.0.1"));
            try {
                mismatch.recent(0);
                fail("Certificate hostname mismatch accepted");
            } catch (javax.mail.MessagingException expected) {
            }
        }
        System.out.println(
                "PASS  isolated POP3S/SMTPS server, TLS verification, message order, pagination,"
                        + " MIME, reply and rejected login");
    }
}
