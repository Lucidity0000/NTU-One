package app.ntucool.companion;

/** Foreground-only automatic COOL connection. Time is monotonic elapsed realtime. */
final class ForegroundLoginTest {
    private static void require(boolean condition) {
        if (!condition) throw new AssertionError();
    }

    public static void main(String[] args) {
        require(ForegroundLogin.allowed(true, true, true));
        require(!ForegroundLogin.allowed(true, true, false));
        require(!ForegroundLogin.allowed(false, true, true));
        require(ForegroundLogin.allowed(true, false, false));
        require(ForegroundLogin.fresh(1000, 5000, false));
        require(!ForegroundLogin.fresh(1000, 5000, true));
        require(!ForegroundLogin.fresh(5000, 1000, false));
        require(!ForegroundLogin.fresh(1000, 91000, false));
        ForegroundLogin visit = new ForegroundLogin();
        require(!visit.claim(true, true, true));
        visit.resume(100);
        // Off by default, no user workspace, or Mail/editor in front.
        require(!visit.claim(true, false, true));
        require(!visit.claim(false, true, true));
        require(!visit.claim(true, true, false));
        require(visit.claim(true, true, true));
        require(!visit.claim(true, true, true));
        require(visit.canResumeSso(true, true, true, 1000));
        require(!visit.canResumeSso(true, true, true, 5000));
        require(!visit.canResumeSso(true, false, true, 5));
        require(!visit.canResumeSso(false, true, true, 5));
        require(!visit.canResumeSso(true, true, false, 5));
        require(visit.canUseSaved(true, true, 5000));
        require(!visit.canUseSaved(true, true, 20000));
        require(!visit.canUseSaved(false, true, 500));
        require(!visit.canUseSaved(true, false, 500));
        visit.pause(150);
        require(!visit.canUseSaved(true, true, 500));
        require(!visit.canResumeSso(true, true, true, 100));
        visit.resume(150 + ForegroundLogin.TIMEOUT_MS - 1);
        require(!visit.claim(true, true, true));
        visit.pause(700000);
        require(!visit.claim(true, true, true));
        visit.resume(700000 + ForegroundLogin.TIMEOUT_MS);
        require(visit.claim(true, true, true));
        require(!visit.claim(true, true, true));
        // An explicit sign-in, refresh or opt-out consumes the pending start.
        visit.request();
        visit.consumed();
        require(!visit.claim(true, true, true));
        visit.request();
        require(visit.claim(true, true, true));
        System.out.println(
                "PASS  auto-login consent, foreground, focus, cooldown, cancellation and late SSO"
                        + " checks");
    }
}
