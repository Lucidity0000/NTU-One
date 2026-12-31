package app.ntucool.companion;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.os.Looper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.KeyStore;
import java.util.Arrays;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Runs only in the disposable offline package created by build_vault_test.py. */
public final class MailVaultTest extends Instrumentation {
    private String stage = "startup";

    @Override
    public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    @Override
    public void onStart() {
        Bundle report = new Bundle();
        try {
            Context target = getTargetContext();
            require("app.ntucool.vaultcheck".equals(target.getPackageName()));
            MailVault store = new MailVault(target);
            try {
                exercise(target, store);
                preference(target, store);
            } finally {
                store.forget();
            }
            report.putString("vault", "PASS");
            report.putString("savedMail", "PASS");
            finish(Activity.RESULT_OK, report);
        } catch (Throwable failure) {
            report.putString("vault", "FAILED " + stage + " " + failure.getClass().getName());
            finish(Activity.RESULT_CANCELED, report);
        }
    }

    private static void require(boolean condition) {
        if (!condition) throw new AssertionError();
    }

    private static void rejected(MailVault vault, int provider) {
        try (MailClient unexpected = vault.restore(provider)) {
            throw new AssertionError();
        } catch (Exception expected) {
            // Invalid record, invalid key or wrong provider.
        }
    }

    private static void check(MailVault vault, int provider, String normalized, char[] expected)
            throws Exception {
        try (MailClient client = vault.restore(provider)) {
            require(normalized.equals(client.user));
            require(client.server.equals(provider == 0 ? MailClient.STUDENTS : MailClient.OTHERS));
            char[] actual = client.copyForStorage();
            try {
                require(Arrays.equals(actual, expected));
            } finally {
                Arrays.fill(actual, '\0');
            }
        }
    }

    // Capture exceptions on the instrumentation thread instead of crashing Android's main loop.
    private <T> T ui(Callable<T> action) throws Exception {
        require(Looper.myLooper() != Looper.getMainLooper());
        FutureTask<T> task = new FutureTask<>(action);
        runOnMainSync(task);
        return task.get();
    }

    private static <T> Consumer<T> callback(CompletableFuture<T> done) {
        return result -> {
            if (Looper.myLooper() == Looper.getMainLooper()) done.complete(result);
            else done.completeExceptionally(new AssertionError());
        };
    }

    private void preference(Context context, MailVault vault) throws Exception {
        stage = "default off";
        SavedMail first = ui(() -> new SavedMail(context));
        require(
                ui(
                        () ->
                                !first.saving()
                                        && !first.enabled(0)
                                        && !first.enabled(1)
                                        && !first.enabled(2)));
        AtomicBoolean stale = new AtomicBoolean();
        Consumer<MailClient> unexpected =
                result -> {
                    stale.set(true);
                    if (result != null) result.close();
                };
        char[] secret = {'S', 'a', 'm', 'p', 'l', 'e', '中'};
        try (MailClient client = new MailClient("fixture", secret, 0)) {
            stage = "opt in";
            CompletableFuture<Boolean> saved = new CompletableFuture<>();
            require(
                    ui(
                            () -> {
                                first.remember(client, 0, callback(saved));
                                return first.saving() && !first.enabled(0);
                            }));
            require(saved.get(60, TimeUnit.SECONDS) && vault.present());
            SavedMail second = ui(() -> new SavedMail(context));
            require(
                    ui(
                            () ->
                                    !second.saving()
                                            && second.enabled(0)
                                            && !second.enabled(1)
                                            && !second.enabled(2)));

            stage = "restore opted-in provider only";
            CompletableFuture<MailClient> restored = new CompletableFuture<>();
            ui(
                    () -> {
                        first.restore(1, unexpected);
                        second.restore(0, callback(restored));
                        return null;
                    });
            // The successful second response is a barrier for preceding worker and UI callbacks.
            try (MailClient result = restored.get(60, TimeUnit.SECONDS)) {
                require(!stale.get() && result != null && result.user.equals(client.user));
                require(result.server.equals(MailClient.STUDENTS));
                char[] copy = result.copyForStorage();
                try {
                    require(Arrays.equals(copy, secret));
                } finally {
                    Arrays.fill(copy, '\0');
                }
            }

            stage = "forget before restore callback";
            CompletableFuture<Boolean> afterRestore = new CompletableFuture<>();
            require(
                    ui(
                            () -> {
                                // One main-loop turn ensures both jobs are enqueued before
                                // either completion can be delivered, even on a fast device.
                                second.restore(0, unexpected);
                                first.forget(callback(afterRestore));
                                return !second.enabled(0) && !second.saving();
                            }));
            require(afterRestore.get(60, TimeUnit.SECONDS));
            require(!stale.get() && !vault.present());

            stage = "forget before save callback";
            CompletableFuture<Boolean> afterSave = new CompletableFuture<>();
            require(
                    ui(
                            () -> {
                                first.remember(client, 0, ignored -> stale.set(true));
                                second.forget(callback(afterSave));
                                return !first.enabled(0) && !first.saving();
                            }));
            require(afterSave.get(60, TimeUnit.SECONDS));
            require(!stale.get() && !vault.present());
            require(
                    ui(
                            () -> {
                                SavedMail recreated = new SavedMail(context);
                                return !recreated.enabled(0)
                                        && !recreated.enabled(1)
                                        && !recreated.saving();
                            }));
            rejected(vault, 0);
        } finally {
            Arrays.fill(secret, '\0');
            CompletableFuture<Boolean> cleanup = new CompletableFuture<>();
            ui(
                    () -> {
                        first.forget(callback(cleanup));
                        return null;
                    });
            require(cleanup.get(60, TimeUnit.SECONDS));
        }
    }

    private void exercise(Context context, MailVault first) throws Exception {
        MailVault second = new MailVault(context);
        Path file = context.getNoBackupFilesDir().toPath().resolve("native-mail.bin");
        Path staging = file.resolveSibling("native-mail.pending");
        char[] sample = {'q', '測', ' ', '\u00e9', '\ud83c', '\udf31', '!'};
        char[] max = new char[512];
        Arrays.fill(max, 'z');
        try {
            stage = "empty";
            require(first.forget() && !second.present());
            rejected(second, 0);
            stage = "validation";
            require(!first.save(2, "fixture", sample));
            require(!first.save(0, "bad account", sample));
            require(!first.save(0, "fixture", new char[0]));
            require(!first.save(0, "fixture", new char[513]));
            require(!first.save(0, "fixture", new char[] {'a', '\n'}));
            require(!first.present());

            stage = "save";
            require(first.save(0, "Fixture.Student@ntu.edu.tw", sample));
            require(second.present() && !Files.exists(staging));
            stage = "file permissions";
            require(
                    Files.getPosixFilePermissions(file)
                            .equals(PosixFilePermissions.fromString("rw-------")));
            byte[] before = Files.readAllBytes(file);
            stage = "restore";
            check(second, 0, "fixture.student", sample);
            rejected(second, 1);
            rejected(second, 2);
            stage = "replace";
            require(second.save(0, "fixture.student", sample));
            byte[] record = Files.readAllBytes(file);
            require(before.length == record.length);
            require(
                    !Arrays.equals(
                            Arrays.copyOfRange(before, 1, 13), Arrays.copyOfRange(record, 1, 13)));

            stage = "invalid records";
            for (int index : new int[] {0, 1, 20, record.length - 1}) {
                byte[] changed = record.clone();
                changed[index] ^= 1;
                Files.write(file, changed);
                rejected(first, 0);
            }
            Files.write(file, Arrays.copyOf(record, record.length - 1));
            rejected(first, 0);
            Files.write(file, Arrays.copyOf(record, record.length + 1));
            rejected(first, 0);

            stage = "second provider";
            require(first.save(1, "fixture.staff", max));
            check(second, 1, "fixture.staff", max);
            rejected(first, 0);
            require(Files.size(file) == record.length);
            stage = "forget";
            Files.write(staging, record);
            require(second.forget() && !first.present() && !Files.exists(staging));
            KeyStore keys = KeyStore.getInstance("AndroidKeyStore");
            keys.load(null);
            require(!keys.containsAlias("ntu-native-mail-v1"));
            Files.write(file, record);
            rejected(first, 0);
            require(second.forget() && first.forget());
        } finally {
            Arrays.fill(sample, '\0');
            Arrays.fill(max, '\0');
        }
    }
}
