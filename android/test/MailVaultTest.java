package app.ntucool.companion;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Looper;
import android.os.Process;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.KeyStore;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import javax.crypto.Cipher;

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
                cool(target, store);
            } finally {
                store.forget();
            }
            report.putString("vault", "PASS");
            report.putString("savedMail", "PASS");
            report.putString("coolVault", "PASS");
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

    // A no-permissions test process verifies a synthetic record locally. Only a success bit
    // and the process ID come back. There is no operation to return the account or password.
    public static final class CampusReader extends ContentProvider {
        @Override
        public boolean onCreate() {
            return true;
        }

        @Override
        public Bundle call(String method, String slot, Bundle unused) {
            if (Binder.getCallingUid() != Process.myUid()
                    || !"verify".equals(method)
                    || !"app.ntucool.vaultcheck".equals(getContext().getPackageName()))
                throw new SecurityException();
            Bundle result = new Bundle();
            result.putInt("pid", Process.myPid());
            try (CoolVault.Login login = new CoolVault(getContext()).restore(slot)) {
                result.putBoolean(
                        "matches",
                        "Fixture_ID.2-a".equals(login.user)
                                && Arrays.equals(login.password, fixture()));
            } catch (Exception unavailable) {
                result.putBoolean("matches", false);
            }
            return result;
        }

        @Override
        public Cursor query(Uri uri, String[] fields, String where, String[] args, String order) {
            return null;
        }

        @Override
        public String getType(Uri uri) {
            return null;
        }

        @Override
        public Uri insert(Uri uri, ContentValues values) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int delete(Uri uri, String where, String[] args) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int update(Uri uri, ContentValues values, String where, String[] args) {
            throw new UnsupportedOperationException();
        }
    }

    private static char[] fixture() {
        return new char[] {'A', ' ', '測', '試', '\ud83d', '\udce7', '!'};
    }

    private static void crossProcess(Context context, String slot, boolean expected) {
        Bundle result =
                context.getContentResolver()
                        .call(
                                Uri.parse("content://app.ntucool.vaultcheck.reader"),
                                "verify",
                                slot,
                                null);
        require(
                result != null
                        && result.getInt("pid") > 0
                        && result.getInt("pid") != Process.myPid());
        require(result.containsKey("matches") && result.getBoolean("matches") == expected);
    }

    private static void rejected(CoolVault vault, String slot) {
        try (CoolVault.Login unexpected = vault.restore(slot)) {
            throw new AssertionError();
        } catch (Exception expected) {
            // A missing, malformed or mismatched slot never releases a login.
        }
    }

    private void cool(Context context, MailVault mail) throws Exception {
        CoolVault vault = new CoolVault(context);
        String slot = UUID.randomUUID().toString(), other = UUID.randomUUID().toString();
        Path path = context.getNoBackupFilesDir().toPath().resolve("native-cool.bin");
        Path mailPath = path.resolveSibling("native-mail.bin");
        Path pending = path.resolveSibling("native-cool.pending");
        char[] sample = fixture(), maximum = new char[512];
        Arrays.fill(maximum, 'x');
        try {
            stage = "COOL validation";
            require(vault.forget());
            rejected(vault, slot);
            for (String bad :
                    new String[] {null, "", "abc", "aaaaaaaa-iiii-cccc-dddd-eeeeeeeeeeee"}) {
                require(!vault.save(bad, "fixture", sample));
                rejected(vault, bad);
            }
            for (String bad :
                    new String[] {
                        null,
                        "",
                        "_bad",
                        "a@ntu.edu.tw",
                        " bad",
                        "bad ",
                        "全",
                        "bad\n",
                        "bad/path",
                        "12345678901234567890123456789012345678901234567890123456789012345"
                    }) require(!vault.save(slot, bad, sample));
            for (char[] bad :
                    new char[][] {
                        null,
                        new char[0],
                        new char[513],
                        new char[] {'\n'},
                        new char[] {'\r'},
                        new char[] {'\0'}
                    }) require(!vault.save(slot, "fixture", bad));
            require(!Files.exists(path));

            stage = "COOL round trip";
            require(mail.save(0, "fixture.mail", maximum));
            byte[] originalMail = Files.readAllBytes(mailPath);
            require(vault.save(slot, "Fixture_ID.2-a", sample));
            require(Arrays.equals(sample, fixture()) && !Files.exists(pending));
            require(
                    Files.getPosixFilePermissions(path)
                            .equals(PosixFilePermissions.fromString("rw-------")));
            byte[] first = Files.readAllBytes(path);
            CoolVault.Login result = new CoolVault(context).restore(slot);
            try {
                require(
                        "Fixture_ID.2-a".equals(result.user)
                                && Arrays.equals(result.password, sample));
            } finally {
                result.close();
            }
            require(Arrays.equals(result.password, new char[sample.length]));
            rejected(vault, other);

            stage = "COOL campus process";
            crossProcess(context, slot, true);
            crossProcess(context, other, false);

            stage = "separate mail and COOL records";
            require(Arrays.equals(originalMail, Files.readAllBytes(mailPath)));
            KeyStore keys = KeyStore.getInstance("AndroidKeyStore");
            keys.load(null);
            require(
                    keys.containsAlias("ntu-native-mail-v1")
                            && keys.containsAlias("ntu-native-cool-v1"));
            Files.write(path, originalMail);
            rejected(vault, slot);
            Files.write(path, first);
            require(mail.forget());
            crossProcess(context, slot, true);

            stage = "COOL rotation and deletion";
            require(vault.save(slot, "Fixture_ID.2-a", sample));
            byte[] second = Files.readAllBytes(path);
            require(
                    !Arrays.equals(
                            Arrays.copyOfRange(first, 1, 13), Arrays.copyOfRange(second, 1, 13)));
            second[second.length - 1] ^= 1;
            Files.write(path, second);
            rejected(vault, slot);
            require(vault.save(other, "b", maximum));
            rejected(vault, slot);
            try (CoolVault.Login fresh = vault.restore(other)) {
                require("b".equals(fresh.user) && Arrays.equals(maximum, fresh.password));
            }
            require(mail.save(1, "fixture.staff", sample));
            Files.write(pending, first);
            require(vault.forget() && !Files.exists(path) && !Files.exists(pending));
            require(!keys.containsAlias("ntu-native-cool-v1"));
            check(mail, 1, "fixture.staff", sample);
            Files.write(path, first);
            rejected(vault, slot);
            require(vault.forget());
        } finally {
            Arrays.fill(sample, '\0');
            Arrays.fill(maximum, '\0');
            vault.forget();
        }
    }

    // Reproduce the 1.4.0 mail record layout independently using a synthetic test account.
    private static void legacyMail(Path file, char[] secret) throws Exception {
        KeyStore keys = KeyStore.getInstance("AndroidKeyStore");
        keys.load(null);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, keys.getKey("ntu-native-mail-v1", null));
        cipher.updateAAD(new byte[] {'N', 'T', 'U', 'M', 1, 0});
        ByteBuffer clear = ByteBuffer.allocate(1 + 64 + 2 + 1024);
        try {
            byte[] name = "fixture.student".getBytes(StandardCharsets.US_ASCII);
            clear.put((byte) name.length).put(name);
            clear.position(65);
            clear.putShort((short) secret.length);
            for (char c : secret) clear.putChar(c);
            ByteBuffer record = ByteBuffer.allocate(1120);
            record.put((byte) 1).put(cipher.getIV()).put(cipher.doFinal(clear.array()));
            require(!record.hasRemaining());
            Files.write(file, record.array());
        } finally {
            Arrays.fill(clear.array(), (byte) 0);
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
            stage = "1.4.0 mail compatibility";
            legacyMail(file, sample);
            check(second, 0, "fixture.student", sample);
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
