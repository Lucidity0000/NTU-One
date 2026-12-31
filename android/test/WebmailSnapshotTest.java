package app.ntucool.companion;

import org.json.JSONArray;
import org.json.JSONObject;

/** Only synthetic, displayable mailbox data crosses the IPC boundary. */
public final class WebmailSnapshotTest {
    private static int checks;

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("Check " + checks);
        checks++;
    }

    private static void refuse(JSONObject data) {
        try {
            new WebmailSnapshot(data);
            throw new AssertionError("Accepted invalid snapshot");
        } catch (IllegalArgumentException expected) {
            checks++;
        }
    }

    private static JSONObject row() throws Exception {
        return new JSONObject()
                .put("id", "915")
                .put("from", "Instructor")
                .put("subject", "下週的上課地點")
                .put("date", "10:40")
                .put("unread", true);
    }

    private static JSONObject folder() throws Exception {
        return new JSONObject()
                .put("id", "INBOX.讀書會")
                .put("name", "讀書會")
                .put("kind", "")
                .put("rows", new JSONArray().put(row()))
                .put("more", true);
    }

    public static void main(String[] args) throws Exception {
        String slot = "00000000-1234-4321-aaaa-000011112222";
        String proof = WebmailSnapshot.binding(slot, "Fixture");
        check(proof.matches("[a-f0-9]{64}"));
        check(proof.equals(WebmailSnapshot.binding(slot, "fixture")));
        check(!proof.equals(WebmailSnapshot.binding(slot, "another")));
        check(!proof.equals(WebmailSnapshot.binding("1" + slot.substring(1), "fixture")));
        check(WebmailSnapshot.binding("", "fixture").isEmpty());
        check(WebmailSnapshot.binding(slot, null).isEmpty());
        check(WebmailSnapshot.binding(slot, "fixture@invalid.test").isEmpty());
        WebmailSnapshot example = new WebmailSnapshot(new JSONObject(folder().toString()));
        check(example.label.equals("讀書會") && example.more && example.rows.size() == 1);
        check(example.rows.get(0).unread && example.rows.get(0).subject.equals("下週的上課地點"));
        check(example.rows.get(0).preview.isEmpty());
        JSONObject preview = row().put("preview", "明天上課");
        WebmailSnapshot withText =
                new WebmailSnapshot(folder().put("rows", new JSONArray().put(preview)));
        check(withText.rows.get(0).preview.equals("明天上課"));
        for (Object bad : new Object[] {"a".repeat(161), "line\nbreak", "\u202e", false})
            refuse(folder().put("rows", new JSONArray().put(row().put("preview", bad))));
        for (String standard : new String[] {"inbox", "drafts", "sent", "junk", "trash"}) {
            WebmailSnapshot box =
                    new WebmailSnapshot(
                            folder().put("kind", standard).put("rows", new JSONArray()));
            check(standard.equals(box.kind) && box.rows.isEmpty());
        }
        for (String bad :
                new String[] {
                    "", " trailing", "trailing ", "a\nb", "\u202eexample", "x".repeat(221)
                }) refuse(folder().put("id", bad));
        for (String bad : new String[] {"0", "-1", "19&delete", "19 ", "١٩", "1".repeat(17)})
            refuse(folder().put("rows", new JSONArray().put(row().put("id", bad))));
        refuse(folder().put("rows", new JSONArray().put(row().put("subject", "a".repeat(201)))));
        refuse(folder().put("kind", "unknown"));
        refuse(folder().put("rows", new JSONArray().put("row")));
        refuse(folder().put("name", false));
        refuse(folder().put("rows", JSONObject.NULL));
        JSONArray many = new JSONArray();
        for (int i = 0; i < WebmailSnapshot.MAX_ROWS; i++) many.put(row().put("id", ""));
        check(
                new WebmailSnapshot(folder().put("rows", many)).rows.size()
                        == WebmailSnapshot.MAX_ROWS);
        refuse(folder().put("rows", many.put(row())));
        String message =
                "https://wmail1.cc.ntu.edu.tw/rc/?_task=mail&_action=get&_mbox=INBOX"
                        + "&_uid=19&_part=2.1&_download=1&_token=private";
        check(WebmailMessage.download(0, message, "INBOX", "19", "2.1"));
        check(
                WebmailMessage.download(
                        0, message.replace("INBOX", "%E8%AA%B2+%E7%A8%8B"), "課 程", "19", "2.1"));
        for (String bad :
                new String[] {
                    message + "&_action=delete",
                    message + "&_uid=19",
                    message + "&_extra=1",
                    message + "&_part=2.1",
                    message + "#",
                    message.replace("INBOX", "Junk"),
                    message.replace("19", "20"),
                    message.replace("get", "send"),
                    message.replace("_part=2.1", "_part=2.2"),
                    message.replace("https:", "http:"),
                    message.replace("wmail1.", "wmail1.other."),
                    message.replace("wmail1.", "other@wmail1."),
                    message.replace("private", "x%0d%0a"),
                    message.replace("/rc/", "/imp/"),
                    message.replace("_download=1", "_download=0"),
                    message.replace("_task", "%5ftask")
                }) check(!WebmailMessage.download(0, bad, "INBOX", "19", "2.1"));
        String horde =
                "https://wmail1.cc.ntu.edu.tw/imp/view.php?actionID=download_attach&id=2&index=25&mailbox=Test";
        check(WebmailMessage.download(1, horde, "Test", "25", "2"));
        check(!WebmailMessage.download(1, horde + "&mbox=Test", "Test", "25", "2"));
        check(!WebmailMessage.download(0, horde, "Test", "25", "2"));
        check(!WebmailMessage.download(2, horde, "Test", "25", "2"));
        for (String invalid :
                new String[] {
                    "", "0", ".1", "1.", "1..1", "../3", "1.0", "12345678", "1.2.3.4.5.6.7.8.9"
                }) check(!WebmailMessage.validPart(invalid));
        JSONObject payload =
                new JSONObject()
                        .put("body", "Hello")
                        .put("download", message)
                        .put(
                                "links",
                                new JSONArray()
                                        .put(
                                                new JSONObject()
                                                        .put("url", "https://example.org/")
                                                        .put("label", "Syllabus"))
                                        .put(new JSONObject().put("url", message))
                                        .put(new JSONObject().put("url", "file:///bad.pdf")))
                        .put(
                                "files",
                                new JSONArray()
                                        .put(
                                                new JSONObject()
                                                        .put("part", "2.1")
                                                        .put("name", "課程.pdf")
                                                        .put("href", message))
                                        .put(
                                                new JSONObject()
                                                        .put("part", "2.1")
                                                        .put("name", "bad.txt"))
                                        .put(
                                                new JSONObject()
                                                        .put("part", "1..2")
                                                        .put("name", "bad.txt")));
        WebmailMessage opened = new WebmailMessage(payload);
        check(
                opened.body.equals("Hello")
                        && opened.files.size() == 1
                        && opened.get("2.1").name.equals("課程.pdf"));
        check(opened.links.size() == 1 && opened.links.get(0).label.equals("Syllabus"));
        check(!opened.snapshot().toString().contains("private"));
        check(new WebmailMessage(opened.snapshot()).get("2.1") != null);
        System.out.println("PASS  " + checks + " Webmail account, display and IPC bounds checks");
    }
}
