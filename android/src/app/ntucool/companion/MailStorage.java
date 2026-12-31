package app.ntucool.companion;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.io.File;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/** The Android-only key and directory for device folders. Separate from login records. */
final class MailStorage extends MailFolders {
    private static final String STORE = "AndroidKeyStore", ALIAS = "ntu-device-mail-v1";

    MailStorage(Context context) {
        super(directory(context));
    }

    private static Path directory(Context context) {
        File base = context.getNoBackupFilesDir();
        return base == null ? null : base.toPath().resolve("mail-folders");
    }

    @Override
    SecretKey key(boolean create) throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance(STORE);
        store.load(null);
        if (store.containsAlias(ALIAS)) {
            SecretKey existing = (SecretKey) store.getKey(ALIAS, null);
            if (existing == null) throw new GeneralSecurityException();
            return existing;
        }
        if (!create) throw new GeneralSecurityException();
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE);
        generator.init(
                new KeyGenParameterSpec.Builder(
                                ALIAS,
                                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .setRandomizedEncryptionRequired(true)
                        .build());
        return generator.generateKey();
    }

    /** Only for an explicit clear-all request, after canceling active clients. */
    static boolean clearAll(Context context) {
        synchronized (LOCK) {
            boolean deleted = false;
            try {
                Path dir = directory(context);
                if (dir != null) {
                    if (!Files.notExists(dir)) {
                        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir)) {
                            for (Path file : files) Files.deleteIfExists(file);
                        }
                        Files.deleteIfExists(dir);
                    }
                    deleted = Files.notExists(dir);
                }
            } catch (IOException | RuntimeException failure) {
                // Still discard the only key capable of decrypting these snapshots.
            }
            try {
                KeyStore store = KeyStore.getInstance(STORE);
                store.load(null);
                store.deleteEntry(ALIAS);
                if (!store.containsAlias(ALIAS)) return true;
            } catch (GeneralSecurityException | IOException | RuntimeException failure) {
                // Deleting the snapshots also removes all local messages.
            }
            return deleted;
        }
    }
}
