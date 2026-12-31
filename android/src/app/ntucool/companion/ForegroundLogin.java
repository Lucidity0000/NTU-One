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

    boolean canUseSaved(boolean focused, boolean plannerVisible, long elapsed) {
        return foreground && focused && plannerVisible && elapsed >= 0 && elapsed < 20000L;
    }

    boolean canResumeSso(boolean allowed, boolean home, boolean idle, long elapsed) {
        // Never interrupt another screen or steal focus after a long network wait.
        return foreground && allowed && home && idle && elapsed >= 0 && elapsed < 5000L;
    }
}
