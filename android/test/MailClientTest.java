package app.ntucool.companion;

import app.ntucool.companion.MailClient.Box;
import app.ntucool.companion.MailClient.Letter;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Properties;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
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

    private static MimeMessage part(String source) throws Exception {
        return new MimeMessage(
                Session.getInstance(new Properties()),
                new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
    }

    private static void homeMail() throws Exception {
        String date =
                "Date: Tue, 29 Dec 2026 00:00:00 +0800\r\n"
                        + "From: Example <sender@example.org>\r\n"
                        + "Subject: Notice\r\n\r\n";
        String received =
                "Received: by inbox.example.org;\r\n Wed, 30 Dec 2026 17:12:00 +0800 (CST)\r\n"
                        + "Received: by relay.example.org; Wed, 30 Dec 2026 15:01:02 +0800\r\n";
        Letter delivered = MailClient.header(part(received + date), 2);
        long time = java.time.Instant.parse("2026-12-30T09:12:00Z").toEpochMilli();
        equal(time, delivered.received);
        equal(time, delivered.in(7, Box.INBOX).received);
        Letter sent = MailClient.header(part(date), 1);
        equal(sent.key, delivered.key);
        equal(
                sent.time,
                MailClient.header(part("Received: invalid; unknown\r\n" + date), 1).received);
        equal(sent.time, sent.received);
        MailClient.Batch mail = new MailClient.Batch(8);
        mail.letters.add(sent);
        mail.letters.add(delivered);
        mail.letters.add(delivered.in(2, Box.TRASH));
        equal(1, mail.since(time - 1, time, "").size());
        equal(0, mail.since(time, time + 5000, "").size());
        equal(0, mail.since(time - 1, time, "other").size());
        equal(0, mail.since(0, time, "").size());
        equal(0, mail.since(time - 2, time - 1, "").size());
        for (int i = 0; i < 5; i++)
            mail.letters.add(new Letter(i + 3, "id" + i, "a", "a", "", "notice", time + i + 1));
        equal(6, mail.since(time - 1, time + 100, "").size());
        equal(time + 5, mail.since(time - 1, time + 100, "").get(0).received);
        System.out.println(
                "PASS  Home mail delivery time, account, folder and last-exit boundaries");
    }

    private static void previews() throws Exception {
        String plain = "Content-Type: text/plain; charset=UTF-8\r\n\r\n";
        String html = "Content-Type: text/html; charset=UTF-8\r\n\r\n";
        String mixed = "Content-Type: multipart/mixed; boundary=parts\r\n\r\n--parts\r\n";
        String boundary = "\r\n--parts\r\n";
        String file = "Content-Disposition: attachment; filename=note.txt\r\n" + plain;
        equal("明天上課 Room 12", MailClient.preview(part(plain + " 明天上課\r\n\tRoom\u00a012\u202e")));
        equal(
                "Hello & welcome 校園",
                MailClient.preview(
                        part(
                                html
                                        + "<style>bad</style><script>bad()</script><form>secret</form><p>Hello"
                                        + " &amp; welcome</p><img"
                                        + " src='https://example.invalid/pixel'><div"
                                        + " hidden>hidden</div><div style='display:"
                                        + " none'>invisible</div><p>校園</p>")));
        equal(
                "明天上課",
                MailClient.preview(
                        part(
                                "Content-Type: text/plain; charset=Big5\r\n"
                                        + "Content-Transfer-Encoding: base64\r\n\r\n"
                                        + "qfqk0aRXvdI=\r\n")));
        equal(
                "第一行",
                MailClient.preview(
                        part(
                                "Content-Type: text/plain; charset=UTF-8\r\n"
                                        + "Content-Transfer-Encoding: quoted-printable\r\n\r\n"
                                        + "=E7=AC=AC=E4=B8=80=E8=A1=8C")));
        equal("", MailClient.preview(part(plain + "x".repeat(70000))));
        equal("", MailClient.preview(part(file + "private")));
        equal("", MailClient.preview(part("Content-Type: application/pdf\r\n\r\n%PDF-1.7")));
        equal("", MailClient.preview(part("Content-Type: multipart/mixed; boundary=bad\r\n\r\n")));
        equal(
                "Visible prefix",
                MailClient.preview(
                        part(mixed + file + "private" + boundary + plain + "Visible prefix")));
        equal(
                "Plain first",
                MailClient.preview(
                        part(
                                mixed
                                        + html
                                        + "<p>html</p>"
                                        + boundary
                                        + plain
                                        + "Plain first\r\n--parts--\r\n")));
        String clipped =
                MailClient.preview(part(plain + "x".repeat(158) + "📅" + "y".repeat(30000)));
        check(clipped.length() <= MailClient.PREVIEW_CHARS && clipped.endsWith("x…"));
        String notice =
                "<h2 style='color: red'>Study group</h2><div"
                        + " hidden>private</div><style>body{display:none}</style><iframe"
                        + " src='https://example.invalid'>ignore</iframe><p><b"
                        + " onclick='bad()'>Tomorrow</b> <a href='javascript:bad()'>room"
                        + " 204</a></p><form>password</form><script>bad()</script><img alt='校園公告'"
                        + " src='https://example.invalid/tracker'>"
                        + "<table><tr><td>Start</td><td>10am</td></tr></table>";
        String formatted = MailClient.formattedText(notice);
        check(formatted.contains("<h2>Study group</h2>") && formatted.contains("<b>Tomorrow</b>"));
        check(
                formatted.contains("room 204")
                        && formatted.contains("校園公告")
                        && formatted.contains("Start 10am"));
        for (String forbidden :
                new String[] {
                    "private",
                    "style",
                    "iframe",
                    "ignore",
                    "onclick",
                    "bad()",
                    "<a ",
                    "form",
                    "password",
                    "script",
                    "<img",
                    "example.invalid"
                }) check(!formatted.contains(forbidden));
        equal(
                "Study group Tomorrow room 204 校園公告 Start 10am",
                MailClient.preview(part(html + notice)));
        String complex = "<p>&lt;img src=x&gt;</p>" + "<b>字</b>".repeat(2100);
        check(!MailClient.formattedText(complex).contains("<"));
        System.out.println(
                "PASS  plain and HTML previews, encodings, truncated MIME, attachment exclusion and"
                        + " bounds");
    }

    private static void attachments() throws Exception {
        String generic =
                "Content-Type: application/octet-stream\r\n"
                        + "Content-Disposition: attachment; filename=slides.pdf\r\n\r\n";
        equal("application/pdf", MailClient.body(part(generic + "%PDF-1.7")).files.get(0).type);
        equal(
                "application/octet-stream",
                MailClient.body(part(generic + "a file without a PDF header")).files.get(0).type);
        String base = "MIME-Version: 1.0\r\nContent-Type: multipart/mixed; boundary=items\r\n\r\n";
        String text =
                "--items\r\n"
                        + "Content-Type: text/plain; charset=Big5\r\n"
                        + "Content-Disposition: attachment;"
                        + " filename=\"=?UTF-8?B?Li4v5a245YiGLnR4dA==?=\"\r\n"
                        + "Content-Transfer-Encoding: base64\r\n\r\n"
                        + "qfqk0aRXvdI=\r\n";
        String image =
                "--items\r\nContent-Type: image/png\r\nContent-Disposition: inline\r\n"
                        + "Content-Transfer-Encoding: base64\r\n\r\niVBORw==\r\n";
        String end = "--items--\r\n";
        MailClient.Body doc = MailClient.body(part(base + text + image + end));
        check(doc.attachments && !doc.clipped && doc.plain.isEmpty());
        equal(2, doc.files.size());
        MailClient.Attachment note = doc.files.get(0);
        equal("text/plain", note.type);
        check(
                note.name.endsWith("學分.txt")
                        && !note.name.contains("/")
                        && !note.name.contains(".."));
        equal("明天上課", note.text());
        equal("image/png", doc.files.get(1).type);
        check(Arrays.equals(new byte[] {(byte) 0x89, 0x50, 0x4e, 0x47}, doc.files.get(1).data));
        doc = MailClient.body(part(base + image.repeat(30) + end));
        check(doc.clipped && doc.files.size() == 24);
        doc =
                MailClient.body(
                        part(
                                "Content-Disposition: attachment; filename=\"x.txt\"\r\n"
                                        + "Content-Type: text/plain; charset=UTF-8\r\n\r\n"
                                        + "safe\u202e\u0001"
                                        + "x".repeat(MailClient.MAX_TEXT)));
        String bounded = doc.files.get(0).text();
        check(
                bounded.length() <= MailClient.MAX_TEXT
                        && !bounded.contains("\u202e")
                        && !bounded.contains("\u0001"));
        doc =
                MailClient.body(
                        part(
                                "Content-Type: application/octet-stream\r\n\r\n"
                                        + "x".repeat(MailClient.MAX_MESSAGE + 1)));
        check(doc.clipped && doc.files.get(0).data == null);
        equal("", MailClient.header(part("To: a@example.org, b@example.org\r\n\r\n"), 4).to);
        System.out.println(
                "PASS  MIME attachments, inline data, Big5, display names, byte and count limits");
    }

    private static void linksAndFiles() throws Exception {
        java.util.List<MailLink> targets = new java.util.ArrayList<>();
        String markup =
                MailClient.formattedText(
                        "<a href='https://example.org/slides?a=1&amp;b=2'><b>Review</b></a><a"
                            + " href='mailto:staff@example.org?bcc=other@example.org'>Office</a><a"
                            + " href='https://example.org/slides?a=1&amp;b=2'>Slides</a><a"
                            + " href='javascript:bad()'>bad</a><a hidden"
                            + " href='https://hidden.invalid/'>hidden</a><img"
                            + " src='https://tracker.invalid/' alt='logo'>",
                        targets);
        check(
                markup.contains("href=\"#0\"")
                        && markup.contains("href=\"#1\"")
                        && !markup.contains("javascript")
                        && !markup.contains("https:")
                        && !markup.contains("mailto:"));
        equal(2, targets.size());
        equal("https://example.org/slides?a=1&b=2", targets.get(0).url);
        equal("mailto:staff@example.org", targets.get(1).url);
        equal("Review", targets.get(0).label);
        check(targets.get(0).secure && targets.get(1).email);
        check(!MailLink.parse("http://example.org", "").secure);
        equal("example.org", MailLink.parse("HTTPS://EXAMPLE.ORG/課程", "").host);
        check(MailLink.parse("https://測試.tw/課程", "").host.startsWith("xn--"));
        for (String bad :
                new String[] {
                    "javascript:bad()",
                    "file:///tmp/a",
                    "intent://example.org",
                    "data:text/html,test",
                    "//example.org",
                    "https://user@example.org",
                    "https://example.org\\@fake.invalid/",
                    "https://example.org/%0d%0a",
                    "https://example.org/\u202ex",
                    "https://a.%00tw/",
                    "mailto:x@example.org,evil@example.org",
                    "https://WMAIL1.cc.ntu.edu.tw:443/rc/?_token=abcd",
                    "https://127.0.0.1/",
                    "https://example.org:80000",
                    "http:///example.org",
                    "https://a.com/" + "x".repeat(2100)
                }) check(MailLink.parse(bad, "") == null);
        String text = "詳見 https://example.org/課程。 (https://example.org/test) or www.example.org.";
        targets.clear();
        MailLink.find(text, (start, end, link) -> targets.add(link));
        equal(3, targets.size());
        equal("https://example.org/test", targets.get(1).url);
        equal("https://www.example.org", targets.get(2).url);
        targets.clear();
        MailLink.find(
                "選課（https://example.org/course）與【www.example.org】 (https://example.org/a_(b)).",
                (start, end, link) -> targets.add(link));
        equal(3, targets.size());
        equal("https://example.org/course", targets.get(0).url);
        equal("https://www.example.org", targets.get(1).url);
        equal("https://example.org/a_(b)", targets.get(2).url);
        targets.clear();
        MailLink.find(
                "Email  office+courses@example.org. Or https://example.org/?x=a@b.org",
                (start, end, link) -> targets.add(link));
        equal(2, targets.size());
        equal("mailto:office+courses@example.org", targets.get(0).url);
        equal(
                "https://example.org/slides.pdf",
                MailFile.shortcut(
                                "notes.URL",
                                "[InternetShortcut]\r\n"
                                        + "URL=https://example.org/slides.pdf\r\n"
                                        + "IconFile=bad.exe")
                        .url);
        check(MailFile.shortcut("notes.url", "[InternetShortcut]\nURL=file:///bad") == null);
        equal(
                "https://example.org",
                MailFile.shortcut(
                                "notes.webloc",
                                "<plist><dict><key>URL</key><string>https://example.org</string></dict></plist>")
                        .url);
        String base =
                "Content-Disposition: attachment; filename=slides.PDF\r\n"
                        + "Content-Type: application/force-download\r\n\r\n";
        equal("application/pdf", MailClient.body(part(base + " \n%PDF-1.7")).files.get(0).type);
        equal("image/jpeg", MailFile.type("slides.txt", "text/plain", new byte[] {-1, -40, -1, 2}));
        equal(
                "text/csv",
                MailFile.type("grades.CSV", "application/vnd.ms-excel", new byte[] {65, 66}));
        equal(
                "text/html",
                MailFile.type("mail.htm", "application/octet-stream", new byte[] {65, 66}));
        equal(
                "application/octet-stream",
                MailFile.type("notes.txt", "application/octet-stream", new byte[] {3, 0, 7}));
        byte[] encoded = "圖書館借閱".getBytes(StandardCharsets.UTF_16);
        equal(
                "圖書館借閱",
                new MailClient.Attachment(
                                "通知.txt",
                                "application/octet-stream",
                                encoded,
                                StandardCharsets.UTF_8)
                        .text());
        String event =
                MailFile.card(
                        "BEGIN:VCALENDAR\r\n"
                                + "BEGIN:VEVENT\r\n"
                                + "SUMMARY:Course work\r\n"
                                + " shop\r\n"
                                + "DTSTART;TZID=Asia/Taipei:20270101T100000\r\n"
                                + "DTEND:20270101T033000Z\r\n"
                                + "LOCATION:Lab\\, 2\r\n"
                                + "URL:https://example.org/lab\r\n"
                                + "BEGIN:VALARM\r\n"
                                + "DESCRIPTION:Alarm hidden\r\n"
                                + "END:VALARM\r\n"
                                + "END:VEVENT\r\n"
                                + "END:VCALENDAR",
                        false,
                        false);
        check(
                event.contains("Course workshop")
                        && event.contains("2027-01-01 10:00 Asia/Taipei")
                        && event.contains("2027-01-01 03:30 UTC")
                        && event.contains("Lab, 2")
                        && event.contains("https://example.org/lab")
                        && !event.contains("Alarm"));
        String person =
                MailFile.card(
                        "BEGIN:VCARD\n"
                                + "FN:圖書館\n"
                                + "item1.EMAIL:desk@example.org\n"
                                + "PHOTO;ENCODING=b:xyz\n"
                                + "URL:https://example.org/library\n"
                                + "END:VCARD",
                        true,
                        true);
        check(
                person.contains("信箱  desk@example.org")
                        && person.contains("圖書館")
                        && person.contains("https://example.org/library")
                        && !person.contains("xyz"));
        byte[] pdf = "%PDF-1.4".getBytes(StandardCharsets.US_ASCII);
        equal(
                "application/pdf",
                MailFile.download(
                                "lecture",
                                null,
                                null,
                                -1,
                                new ByteArrayInputStream(pdf),
                                () -> false)
                        .type);
        equal(
                "text/html",
                MailFile.download(
                                "notice.htm",
                                "text/html; charset=UTF-8",
                                "attachment; filename=notice.htm",
                                3,
                                new ByteArrayInputStream(new byte[] {65, 66, 67}),
                                () -> false)
                        .type);
        byte[] big5 = "課程".getBytes("Big5");
        equal(
                "課程",
                MailFile.download(
                                "notice.txt",
                                "text/plain; charset=Big5",
                                null,
                                big5.length,
                                new ByteArrayInputStream(big5),
                                () -> false)
                        .text());
        check(
                MailFile.download(
                                "file.pdf",
                                "text/html",
                                null,
                                -1,
                                new ByteArrayInputStream(pdf),
                                () -> false)
                        == null);
        check(
                MailFile.download(
                                "file.htm",
                                "text/html",
                                "inline",
                                -1,
                                new ByteArrayInputStream(pdf),
                                () -> false)
                        == null);
        check(
                MailFile.download(
                                "file.apk",
                                "application/octet-stream",
                                null,
                                -1,
                                new ByteArrayInputStream(pdf),
                                () -> false)
                        == null);
        check(
                MailFile.download(
                                "file.pdf",
                                null,
                                null,
                                pdf.length + 1,
                                new ByteArrayInputStream(pdf),
                                () -> false)
                        == null);
        check(
                MailFile.download(
                                "file.pdf",
                                null,
                                null,
                                -1,
                                new ByteArrayInputStream(pdf),
                                () -> true)
                        == null);
        check(
                MailFile.download(
                                "file.pdf",
                                null,
                                null,
                                -1,
                                new ByteArrayInputStream(new byte[MailClient.MAX_MESSAGE + 1]),
                                () -> false)
                        == null);
        System.out.println(
                "PASS  Webmail file response types, encodings, sign-in fallback, cancellation and"
                        + " size limits");
        System.out.println(
                "PASS  attachment signatures, Unicode names, link captions, URL validation and"
                        + " shortcuts");
    }

    /** Replaces only the Android-specific key provider and private file location. */
    private static final class TestFolders extends MailFolders {
        final SecretKey aes;

        TestFolders(Path dir) throws Exception {
            super(dir);
            KeyGenerator generator = KeyGenerator.getInstance("AES");
            generator.init(256);
            aes = generator.generateKey();
        }

        SecretKey key(boolean create) {
            return aes;
        }
    }

    private static void deviceFolders(MailClient student, Letter newest, TestFolders storage)
            throws Exception {
        student.saveDraft("", "Storage fixture", "private device draft", "<message@example.org>");
        Letter draft = student.recent(Box.DRAFTS, 0).letters.get(0);
        equal("private device draft", draft.preview);
        equal("", student.recent(Box.DRAFTS, 0, false).letters.get(0).preview);
        equal("private device draft", student.read(draft).plain);
        equal("<message@example.org>", student.read(draft).parent);
        equal(Box.DRAFTS, draft.original);
        Path file;
        try (java.util.stream.Stream<Path> paths = Files.list(storage.directory)) {
            file = paths.findFirst().orElseThrow();
        }
        byte[] original = Files.readAllBytes(file);
        String encoded = new String(original, StandardCharsets.ISO_8859_1);
        check(!encoded.contains("private device draft") && !encoded.contains("Storage fixture"));
        check(!file.getFileName().toString().contains("fixture"));
        student.saveDraft("friend@example.org", "更新", "草稿內容", "", draft);
        check(!Arrays.equals(original, Files.readAllBytes(file)));
        try {
            student.saveDraft("", "stale", "old", "", draft);
            fail("Overwrote a changed draft");
        } catch (MailClient.RefreshNeeded expected) {
        }
        MailClient.Batch revised = student.recent(Box.DRAFTS, 0);
        equal(1, revised.total);
        draft = revised.letters.get(0);
        equal("friend@example.org", draft.to);
        equal("草稿內容", student.read(draft).plain);
        try {
            student.saveDraft("user@example.org\r\nBcc: bad@example.org", "subject", "x", "");
            fail("Header injection in draft");
        } catch (IllegalArgumentException expected) {
        }
        try {
            student.remove(draft);
            fail("Removed a draft outside Trash");
        } catch (MailClient.RefreshNeeded expected) {
        }
        student.move(draft, Box.TRASH);
        equal(0, student.recent(Box.DRAFTS, 0).total);
        Letter trash = student.recent(Box.TRASH, 0).letters.get(0);
        equal("草稿內容", student.read(trash).plain);
        student.move(trash, Box.INBOX);
        draft = student.recent(Box.DRAFTS, 0).letters.get(0);
        equal("更新", draft.subject);
        student.move(draft, Box.TRASH);
        student.remove(student.recent(Box.TRASH, 0).letters.get(0));
        equal(0, student.recent(Box.TRASH, 0).total);

        student.move(newest, Box.JUNK);
        Letter junk = student.recent(Box.JUNK, 0).letters.get(0);
        equal(Box.INBOX, junk.original);
        equal("", junk.preview); // Moving a POP reference must never store the excerpt.
        // Shift the POP number. A matching UID and headers must identify the original.
        equal("第一行\r\n.Thank you!", student.read(junk.in(1, Box.JUNK)).plain);
        MailClient.Batch filtered = student.recent(Box.INBOX, 0);
        equal(16, filtered.letters.get(0).number);
        equal(15, filtered.letters.size());
        equal(1, student.recent(Box.INBOX, filtered.nextBefore).letters.size());
        student.move(junk, Box.TRASH);
        Letter hidden = student.recent(Box.TRASH, 0).letters.get(0);
        try {
            student.remove(hidden);
            fail("Deleted a POP message");
        } catch (MailClient.RefreshNeeded expected) {
        }
        student.move(hidden, Box.INBOX);
        equal(0, student.recent(Box.TRASH, 0).total);
        equal(newest.key, student.recent(Box.INBOX, 0).letters.get(0).key);

        for (int i = 0; i < 17; i++) student.saveDraft("", "sample " + i, "", "");
        MailClient.Batch first = student.recent(Box.DRAFTS, 0);
        equal(15, first.letters.size());
        equal(17, first.total);
        MailClient.Batch rest = student.recent(Box.DRAFTS, first.nextBefore);
        equal(2, rest.letters.size());
        equal(0, rest.nextBefore);
        equal("sample 0", rest.letters.get(1).subject);

        // Re-open with the same provider and identity. A different identity cannot
        // read a stale row, even if its account file is replaced with the first file.
        try (MailClient reload = new MailClient("fixture", "test-only".toCharArray(), 0);
                MailClient second = new MailClient("second", "test-only".toCharArray(), 0)) {
            reload.enableFolders(storage);
            second.enableFolders(storage);
            reload.recent(1);
            second.recent(1);
            equal(17, reload.recent(Box.DRAFTS, 0).total);
            equal(0, second.recent(Box.DRAFTS, 0).total);
            try {
                second.read(first.letters.get(0));
                fail("Cross-account access");
            } catch (MailClient.RefreshNeeded expected) {
            }
            second.saveDraft("", "other", "not shared", "");
            Path other;
            try (java.util.stream.Stream<Path> paths = Files.list(storage.directory)) {
                other = paths.filter(p -> !file.equals(p)).findFirst().orElseThrow();
            }
            byte[] copy = Files.readAllBytes(file);
            Files.write(other, copy);
            try {
                second.recent(Box.DRAFTS, 0);
                fail("Accepted a snapshot copied from a different account");
            } catch (IOException expected) {
            }
            check(second.recent(Box.INBOX, 1).storageUnavailable);
            try {
                second.saveDraft("", "do not overwrite", "x", "");
                fail("Replaced unreadable snapshot");
            } catch (IOException expected) {
            }
            check(Arrays.equals(copy, Files.readAllBytes(other)));
        }
        System.out.println(
                "PASS  authenticated encrypted folders, stale edits, local moves, restore,"
                        + " pagination, account isolation and corruption handling");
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
        homeMail();
        previews();
        attachments();
        linksAndFiles();
        if (args.length == 0) return;
        // This suite must never address NTU. Both ports are random and bind only to loopback.
        check(MailClient.STUDENTS.equals("localhost") && MailClient.SEND.equals("localhost"));
        check(MailClient.RECEIVE_PORT > 1024 && MailClient.SEND_PORT > 1024);
        try (MailClient student = new MailClient("fixture", "test-only".toCharArray(), 0)) {
            TestFolders storage = new TestFolders(Path.of(args[1]));
            student.enableFolders(storage);
            try {
                student.recent(Box.DRAFTS, 0);
                fail("Local access before server authentication");
            } catch (MailClient.NoFolder expected) {
            }
            java.util.List<MailClient.Batch> slices = new java.util.ArrayList<>();
            MailClient.Batch batch = student.recent(Box.INBOX, 0, true, slices::add, () -> false);
            equal(1, slices.size());
            equal(3, slices.get(0).letters.size());
            equal(15, slices.get(0).nextBefore);
            check(slices.get(0).letters.get(0) == batch.letters.get(0));
            equal(17, batch.total);
            equal(15, batch.letters.size());
            for (int i = 0; i < 15; i++) equal(17 - i, batch.letters.get(i).number);
            MailClient.Letter newest = batch.letters.get(0);
            equal(17, newest.number);
            equal("fake-uid-17", newest.uid);
            equal("fixture@example.org", newest.to);
            equal("台大課程", newest.subject);
            equal("Lab Team", newest.from);
            equal("team@example.org", newest.address);
            equal("office@example.org", newest.reply);
            equal("第一行 .Thank you!", newest.preview);
            equal("第一行 .Thank you!", batch.letters.get(2).preview);
            MailClient.Batch unchanged = student.recent(0);
            equal(15, unchanged.letters.size());
            equal(newest.preview, unchanged.letters.get(0).preview);
            check(unchanged.letters.get(0) != newest);
            MailClient.Batch stopped = student.recent(Box.INBOX, 0, true, slices::add, () -> true);
            equal(3, stopped.letters.size());
            equal(15, stopped.nextBefore);
            equal(14, student.recent(stopped.nextBefore).letters.get(0).number);
            MailClient.Batch headers = student.recent(Box.INBOX, 0, false);
            equal("", headers.letters.get(0).preview);
            equal(newest.key, headers.letters.get(0).key);
            MailClient.Batch older = student.recent(batch.letters.get(14).number);
            equal("", older.letters.get(0).preview);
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
            equal("private.bin", body.files.get(0).name);
            equal("not displayed", new String(body.files.get(0).data, StandardCharsets.UTF_8));
            deviceFolders(student, newest, storage);
            try {
                student.read(new MailClient.Letter(1, "wrong", "a", "x", "", "d", 0));
                fail("Wrong message identity");
            } catch (MailClient.RefreshNeeded expected) {
            }
            int before = student.recent(Box.DRAFTS, 0).total;
            student.saveDraft("office@example.org", "Re: 台大課程", "Before delivery", newest.id);
            Letter outgoing = student.recent(Box.DRAFTS, 0).letters.get(0);
            try {
                student.send("rejected@example.org", "Test", "Body", "", outgoing);
                fail("Server rejection reported as success");
            } catch (javax.mail.SendFailedException expected) {
            }
            equal(0, student.recent(Box.SENT, 0).total);
            try {
                student.send(
                        "uncertain@example.org", "test uncertainty", "not confirmed", "", outgoing);
                fail("Disconnect mistaken for confirmed delivery");
            } catch (MailClient.SendUncertain expected) {
            }
            equal(0, student.recent(Box.SENT, 0).total);
            equal(before + 1, student.recent(Box.DRAFTS, 0).total);
            equal("Before delivery", student.read(outgoing).plain);
            check(
                    student.send(
                            "office@example.org",
                            "Re: 台大課程",
                            "Thanks!\r\n.hello\r\n謝謝",
                            newest.id,
                            outgoing));
            equal(before, student.recent(Box.DRAFTS, 0).total);
            try {
                student.send("office@example.org", "Stale send", "No duplicate", "", outgoing);
                fail("Sent a stale draft");
            } catch (MailClient.RefreshNeeded expected) {
            }
            MailClient.Batch copies = student.recent(Box.SENT, 0);
            equal(1, copies.total);
            Letter sent = copies.letters.get(0);
            equal("office@example.org", sent.to);
            equal("Thanks! .hello 謝謝", sent.preview);
            equal("Thanks!\r\n.hello\r\n謝謝", student.read(sent).plain);
            student.move(sent, Box.TRASH);
            student.move(student.recent(Box.TRASH, 0).letters.get(0), Box.SENT);
            equal(1, student.recent(Box.SENT, 0).total);
            student.enableFolders(new TestFolders(storage.directory)); // Wrong key
            check(!student.send("archive-failure@example.org", "delivered", "not saved", ""));
            student.enableFolders(storage);
            equal(1, student.recent(Box.SENT, 0).total);
        }
        try (MailClient account = new MailClient("home", "test-only".toCharArray(), 0)) {
            account.enableFolders(new TestFolders(Path.of(args[1], "home")));
            int[] slice = {0};
            MailClient.Batch preview =
                    account.homeHeaders(
                            0,
                            rows -> {
                                slice[0]++;
                                equal(3, rows.letters.size());
                                check(
                                        rows.letters.stream()
                                                .allMatch(message -> message.preview.isEmpty()));
                                check(
                                        rows.since(
                                                        System.currentTimeMillis(),
                                                        System.currentTimeMillis(),
                                                        account.owner)
                                                .isEmpty());
                            },
                            () -> false);
            equal(1, slice[0]);
            equal(5, preview.letters.size());
            equal("", preview.letters.get(0).preview);
            equal(
                    preview.letters.get(0).key,
                    account.homeHeaders(0, () -> false).letters.get(0).key);
            MailClient.Batch inbox = account.recent(0);
            equal(5, inbox.letters.size());
            check(!inbox.letters.get(0).preview.isEmpty());
            equal(preview.letters.get(0).key, inbox.letters.get(0).key);
            equal("", account.homeHeaders(0, () -> false).letters.get(0).preview);
            equal(inbox.letters.get(0).preview, account.recent(0).letters.get(0).preview);
        }
        for (String scenario : new String[] {"delta", "uidless", "single", "priority", "large"}) {
            try (MailClient account = new MailClient(scenario, "test-only".toCharArray(), 0)) {
                account.enableFolders(new TestFolders(Path.of(args[1], scenario)));
                if (scenario.equals("priority")) {
                    MailClient.Batch interrupted =
                            account.recent(
                                    Box.INBOX,
                                    0,
                                    true,
                                    rows -> equal(3, rows.letters.size()),
                                    () -> true);
                    equal(3, interrupted.letters.size());
                    equal(15, interrupted.nextBefore);
                    continue;
                }
                MailClient.Batch first = account.recent(0);
                if (scenario.equals("large")) {
                    equal(2001, first.total);
                    equal(15, first.letters.size());
                    equal(2001, first.letters.get(0).number);
                    equal(1987, first.nextBefore);
                    equal("台大課程", first.letters.get(0).subject);
                    MailClient.Batch refreshed = account.recent(0);
                    equal(first.letters.get(14).key, refreshed.letters.get(14).key);
                    continue;
                }
                equal(5, first.total);
                equal("台大課程", first.letters.get(0).subject);
                equal(scenario.equals("uidless") ? "" : "fake-uid-17", first.letters.get(0).uid);
                MailClient.Batch fresh = account.recent(0);
                int position = scenario.equals("delta") ? 1 : 0;
                if (position == 1) equal("Notice 10", fresh.letters.get(0).subject);
                equal(first.letters.get(0).key, fresh.letters.get(position).key);
                equal(5 - position, fresh.letters.get(position).number);
            }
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
