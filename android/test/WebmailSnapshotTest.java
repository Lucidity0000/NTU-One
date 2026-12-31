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
        System.out.println("PASS  " + checks + " Webmail account, display and IPC bounds checks");
    }
}
