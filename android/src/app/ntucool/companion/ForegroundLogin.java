package app.ntucool.companion;

/** One COOL attempt per foreground visit. Idle time alone never triggers a request. */
final class ForegroundLogin {
    static final long TIMEOUT_MS = 10 * 60_000L;
    private long pausedAt = -1;
    private boolean foreground, pending = true;

    void resume(long now) {
        if (pausedAt >= 0 && now - pausedAt >= TIMEOUT_MS) pending = true;
        pausedAt = -1;
        foreground = true;
    }

    void pause(long now) {
        pausedAt = now;
        foreground = false;
    }

    void request() {
        pending = true;
    }

    void consumed() {
        pending = false;
    }

    boolean claim(boolean connected, boolean allowed, boolean available) {
        if (!foreground || !pending || !connected || !allowed || !available) return false;
        pending = false;
        return true;
    }

    // A foreground visit can refresh an existing session. Reauthentication always
    // starts from an explicit sign-in action, even with opted-in saved credentials.
    static boolean allowed(boolean enabled, boolean expired) {
        return enabled && !expired;
    }

    static boolean fresh(long previous, long now, boolean partial) {
        return !partial && previous > 0 && now >= previous && now - previous < 90000L;
    }
}
