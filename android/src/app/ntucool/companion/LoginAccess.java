package app.ntucool.companion;

import java.util.Map;

/**
 * One snapshot of the opt-ins for the current offline planner. A handle identifies an authenticated
 * Keystore record, never the NTU ID or password. Separate web sign-ins, Exchange, and the
 * independent Mail vault are outside this policy.
 */
final class LoginAccess {
    static final String SLOT = "slot",
            OWNER = "owner",
            PENDING = "pending",
            MAIL_PROVIDER = "sharedMailProvider",
            MYNTU = "shareMyNtu";
    private final String handle;
    private final int provider;
    final String cool, portal;

    LoginAccess(Map<String, ?> record, String owner, boolean allowCool, int activeMailbox) {
        Object key = record.get(SLOT);
        Object pending = record.get(PENDING);
        boolean matches =
                owner != null
                        && !owner.isEmpty()
                        && owner.equals(record.get(OWNER))
                        && (pending == null || Boolean.FALSE.equals(pending));
        handle = matches && key instanceof String ? (String) key : "";
        // A missing opt-in means off, including for all 1.6.0 upgrades.
        cool = allowCool ? handle : "";
        portal = Boolean.TRUE.equals(record.get(MYNTU)) ? handle : "";
        provider =
                (activeMailbox == 0 || activeMailbox == 1)
                                && Integer.valueOf(activeMailbox).equals(record.get(MAIL_PROVIDER))
                        ? activeMailbox
                        : -1;
    }

    boolean stored() {
        return !handle.isEmpty();
    }

    String mail(int selected) {
        return selected >= 0 && selected == provider ? handle : "";
    }
}
