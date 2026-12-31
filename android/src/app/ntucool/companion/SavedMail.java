package app.ntucool.companion;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * One ordered queue for Keystore work across activity recreation, independent of POP/SMTP. The
 * on/off switch is separate from the encrypted file so interrupted writes fail closed. All
 * decisions and callbacks run on the main thread.
 */
final class SavedMail {
    private static final ExecutorService STORAGE = Executors.newSingleThreadExecutor();
    private static final String PROVIDER = "enabledProvider";
    private static volatile int generation;
    private static boolean saving;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final MailVault vault;
    private final SharedPreferences settings;

    SavedMail(Context context) {
        vault = new MailVault(context);
        settings = context.getSharedPreferences("mail-login", Context.MODE_PRIVATE);
    }

    boolean enabled(int provider) {
        return (provider == 0 || provider == 1) && settings.getInt(PROVIDER, -1) == provider;
    }

    boolean saving() {
        return saving;
    }

    void remember(MailClient client, int provider, Consumer<Boolean> done) {
        String user = client.user;
        char[] secret = client.copyForStorage();
        final int job = ++generation;
        saving = true;
        STORAGE.execute(
                () -> {
                    boolean stored;
                    try {
                        stored = job == generation && vault.save(provider, user, secret);
                    } catch (LinkageError unsupported) {
                        stored = false;
                    } finally {
                        Arrays.fill(secret, '\0');
                    }
                    boolean success = stored;
                    main.post(
                            () -> {
                                if (job != generation) return;
                                saving = false;
                                if (success) settings.edit().putInt(PROVIDER, provider).apply();
                                else forget(ignored -> {});
                                done.accept(success);
                            });
                });
    }

    void restore(int provider, Consumer<MailClient> done) {
        final int job = generation;
        STORAGE.execute(
                () -> {
                    MailClient restored;
                    try {
                        restored = job == generation ? vault.restore(provider) : null;
                    } catch (Exception | LinkageError unavailable) {
                        restored = null;
                    }
                    MailClient result = restored;
                    main.post(
                            () -> {
                                if (job != generation || !enabled(provider)) {
                                    if (result != null) result.close();
                                    return;
                                }
                                done.accept(result);
                            });
                });
    }

    void forget(Consumer<Boolean> done) {
        ++generation;
        saving = false;
        settings.edit().remove(PROVIDER).apply();
        STORAGE.execute(
                () -> {
                    boolean removed = vault.forget();
                    main.post(() -> done.accept(removed));
                });
    }
}
