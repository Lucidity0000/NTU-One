package app.ntucool.companion;

import static app.ntucool.companion.LoginAccess.*;

import java.util.HashMap;
import java.util.Map;

final class LoginAccessTest {
    private static void check(boolean value) {
        if (!value) throw new AssertionError("unexpected sign-in permission");
    }

    private static void denied(LoginAccess login) {
        check(!login.stored() && login.cool.isEmpty() && login.portal.isEmpty());
        for (int n = -1; n <= 2; n++) check(login.mail(n).isEmpty());
    }

    public static void main(String[] args) {
        String id = "64";
        String slot = "553687f3-57f7-44dd-b80d-bcf9dea55dfc";
        Map<String, Object> m = new HashMap<>();
        denied(new LoginAccess(m, id, true, 0));
        m.put(OWNER, id);
        m.put(SLOT, slot);
        // Prior versions only authorized COOL.
        LoginAccess old = new LoginAccess(m, id, true, 0);
        check(old.cool.equals(slot) && old.portal.isEmpty() && old.mail(0).isEmpty());
        for (boolean cool : new boolean[] {false, true})
            for (boolean portal : new boolean[] {false, true})
                for (int provider = -1; provider <= 2; provider++)
                    for (int current = 0; current <= 2; current++) {
                        m.put(MYNTU, portal);
                        m.put(MAIL_PROVIDER, provider);
                        m.put(PENDING, true);
                        denied(new LoginAccess(m, id, cool, current));
                        m.put(PENDING, false);
                        denied(new LoginAccess(m, "", cool, current));
                        denied(new LoginAccess(m, "different", cool, current));
                        LoginAccess access = new LoginAccess(m, id, cool, current);
                        check(access.stored());
                        check(access.cool.equals(cool ? slot : ""));
                        check(access.portal.equals(portal ? slot : ""));
                        for (int request = -1; request <= 2; request++)
                            check(
                                    access.mail(request)
                                            .equals(
                                                    request == current
                                                                    && current < 2
                                                                    && current == provider
                                                            ? slot
                                                            : ""));
                    }
        m.put(MAIL_PROVIDER, "0");
        m.put(MYNTU, "yes");
        LoginAccess invalid = new LoginAccess(m, id, false, 0);
        check(invalid.cool.isEmpty() && invalid.portal.isEmpty() && invalid.mail(0).isEmpty());
        m.put(PENDING, "no");
        denied(new LoginAccess(m, id, true, 0));
        m.clear();
        denied(new LoginAccess(m, id, true, 0));
        System.out.println(
                "PASS  one NTU login, opt-ins, upgrade consent, account and mailbox boundaries");
    }
}
