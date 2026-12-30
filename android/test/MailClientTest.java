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
        String traditional =
                "Subject: =?Big5?B?vdK1e7Nxqr4=?=\r\n"
                        + "Content-Type: text/plain; charset=Big5\r\n"
                        + "Content-Transfer-Encoding: base64\r\n\r\nqfqk0aRXvdI=\r\n";
        MimeMessage notice =
                new MimeMessage(
                        Session.getInstance(new Properties()),
                        new ByteArrayInputStream(traditional.getBytes(StandardCharsets.US_ASCII)));
        equal("課程通知", MailClient.header(notice, 5).subject);
        equal("明天上課", MailClient.body(notice).plain);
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
                "PASS  mail validation, recipient checks, Big5 and UTF-8, reply headers, HTML"
                    + " isolation, size limits, logout");
    }

    public static void main(String[] args) throws Exception {
        validation();
        if (args.length == 0) return;
        // This suite must never address NTU. Both ports are random and bind only to loopback.
        check(MailClient.STUDENTS.equals("localhost") && MailClient.SEND.equals("localhost"));
        check(MailClient.RECEIVE_PORT > 1024 && MailClient.SEND_PORT > 1024);
        try (MailClient student = new MailClient("fixture", "test-only".toCharArray(), 0)) {
            MailClient.Batch batch = student.recent(0);
            equal(17, batch.total);
            equal(15, batch.letters.size());
            for (int i = 0; i < 15; i++) equal(17 - i, batch.letters.get(i).number);
            MailClient.Letter newest = batch.letters.get(0);
            equal(17, newest.number);
            equal("台大課程", newest.subject);
            equal("Lab Team", newest.from);
            equal("team@example.org", newest.address);
            equal("office@example.org", newest.reply);
            MailClient.Batch older = student.recent(batch.letters.get(14).number);
            equal(2, older.letters.size());
            equal(2, older.letters.get(0).number);
            equal(1, older.letters.get(1).number);
            check(student.recent(1).letters.isEmpty());
            try {
                student.read(batch.letters.get(1));
                fail("Large message downloaded");
            } catch (MailClient.Large expected) {
            }
            MailClient.Body body = student.read(newest);
            equal("第一行\r\n.Thank you!", body.plain);
            check(body.attachments && body.html.contains("example.invalid"));
            try {
                student.read(new MailClient.Letter(1, "wrong", "a", "x", "", "d", 0));
                fail("Wrong message identity");
            } catch (MailClient.RefreshNeeded expected) {
            }
            try {
                student.send("rejected@example.org", "Test", "Body", "");
                fail("Server rejection reported as success");
            } catch (javax.mail.SendFailedException expected) {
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
                        + " MIME, reply, rejected recipient and rejected login");
    }
}
