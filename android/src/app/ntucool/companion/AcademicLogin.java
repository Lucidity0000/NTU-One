package app.ntucool.companion;

/**
 * Readiness of the academic reader's initially detached WebView. Loading a report or following an
 * SSO redirect does not consume the one foreground attempt. A delayed callback must belong to the
 * same attached form, even across same-URL navigations.
 */
final class AcademicLogin {
    static final long WAIT_MS = 10000;
    private int generation;
    private boolean interrupted, claimed;

    int attach() {
        return ++generation;
    }

    void detach() {
        generation++;
    }

    void interrupt() {
        interrupted = true;
        detach();
    }

    boolean waiting(int token, String page, long elapsed) {
        return !claimed
                && !interrupted
                && generation == token
                && token > 0
                && MyNtuSites.credentialPage(page)
                && elapsed >= 0
                && elapsed < WAIT_MS;
    }

    boolean claim(int token, String page, long elapsed, boolean focused, boolean visibleDocument) {
        if (!waiting(token, page, elapsed) || !focused || !visibleDocument) return false;
        claimed = true;
        return true;
    }
}
