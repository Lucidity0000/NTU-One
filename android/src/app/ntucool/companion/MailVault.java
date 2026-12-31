package app.ntucool.companion;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Arrays;
import java.util.EnumSet;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * One optional, device-local native mail sign-in. Called by the launcher process only. The session,
 * mailbox contents and website credentials never enter this store.
 */
final class MailVault {
    private static final Object LOCK = new Object();
    private static final String STORE = "AndroidKeyStore";
    private static final String ALIAS = "ntu-native-mail-v1";
    private static final String CIPHER = "AES/GCM/NoPadding";
    private static final byte VERSION = 1;
    private static final int IV = 12, TAG = 16, USER = 64, SECRET = 512;
    // A fixed-size record avoids exposing the lengths of the account and password.
    private static final int PLAINTEXT = 1 + USER + 2 + 2 * SECRET;
    private static final int HEADER = 1 + IV, RECORD = HEADER + PLAINTEXT + TAG;
    private final File file;

    MailVault(Context context) {
        File dir = context.getNoBackupFilesDir();
        file = dir == null ? null : new File(dir, "native-mail.bin");
    }

    // A UI hint only. Never wait on the Keystore, a worker's lock or a read of the record.
    boolean present() {
        return file != null && file.isFile();
    }

    private static SecretKey key(boolean create) throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance(STORE);
        store.load(null);
        if (store.containsAlias(ALIAS)) {
            SecretKey existing = (SecretKey) store.getKey(ALIAS, null);
            if (existing != null) return existing;
        }
        if (!create) throw new GeneralSecurityException();
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE);
        generator.init(
                new KeyGenParameterSpec.Builder(
                                ALIAS,
                                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                        .setKeySize(256)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setRandomizedEncryptionRequired(true)
                        .build());
        return generator.generateKey();
    }

    private static byte[] binding(int provider) throws GeneralSecurityException {
        if (provider != 0 && provider != 1) throw new GeneralSecurityException();
        return new byte[] {'N', 'T', 'U', 'M', VERSION, (byte) provider};
    }

    // Caller retains ownership of password and clears it in a finally block.
    boolean save(int provider, String user, char[] password) {
        synchronized (LOCK) {
            byte[] plain = new byte[PLAINTEXT];
            try {
                if (file == null
                        || password == null
                        || password.length == 0
                        || password.length > SECRET) return false;
                byte[] aad = binding(provider);
                String name = MailClient.userName(user);
                if (name.isEmpty() || name.length() > USER) return false;
                ByteBuffer payload = ByteBuffer.wrap(plain);
                payload.put((byte) name.length());
                // MailClient limits normalized usernames to ASCII. Copy password code units
                // directly without creating a String or passing them to a text encoder.
                for (int i = 0; i < name.length(); i++) payload.put((byte) name.charAt(i));
                payload.position(1 + USER);
                payload.putShort((short) password.length);
                for (char c : password) {
                    if (c == 0 || c == '\n' || c == '\r') return false;
                    payload.putChar(c);
                }
                Cipher cipher = Cipher.getInstance(CIPHER);
                // Android Keystore generates a new random nonce on each encryption.
                cipher.init(Cipher.ENCRYPT_MODE, key(true));
                cipher.updateAAD(aad);
                byte[] iv = cipher.getIV();
                if (iv == null || iv.length != IV) return false;
                byte[] record = new byte[RECORD];
                record[0] = VERSION;
                System.arraycopy(iv, 0, record, 1, IV);
                if (cipher.doFinal(plain, 0, PLAINTEXT, record, HEADER) != PLAINTEXT + TAG)
                    return false;
                publish(record);
                return true;
            } catch (Exception failure) {
                return false;
            } finally {
                Arrays.fill(plain, (byte) 0);
            }
        }
    }

    private Path pending() {
        return file.toPath().resolveSibling("native-mail.pending");
    }

    private void publish(byte[] record) throws IOException {
        Path tmp = pending();
        Files.deleteIfExists(tmp);
        try {
            // Owner-only mode, including the staging file. Both paths stay in no_backup.
            try (FileChannel channel =
                    FileChannel.open(
                            tmp,
                            EnumSet.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE),
                            PosixFilePermissions.asFileAttribute(
                                    PosixFilePermissions.fromString("rw-------")))) {
                ByteBuffer bytes = ByteBuffer.wrap(record);
                while (bytes.hasRemaining()) channel.write(bytes);
                channel.force(true);
            }
            Files.move(
                    tmp,
                    file.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException failed) {
            Files.deleteIfExists(tmp);
            throw failed;
        }
    }

    /** Verifies the record locally. The caller decides whether to contact the mail service. */
    MailClient restore(int provider) throws Exception {
        synchronized (LOCK) {
            byte[] aad = binding(provider);
            if (file == null) throw new IOException();
            byte[] record = new byte[RECORD];
            try (DataInputStream in = new DataInputStream(Files.newInputStream(file.toPath()))) {
                in.readFully(record);
                if (in.read() != -1 || record[0] != VERSION) throw new IOException();
            }
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(
                    Cipher.DECRYPT_MODE, key(false), new GCMParameterSpec(TAG * 8, record, 1, IV));
            cipher.updateAAD(aad);
            byte[] plain = cipher.doFinal(record, HEADER, RECORD - HEADER);
            char[] password = null;
            try {
                if (plain.length != PLAINTEXT) throw new IOException();
                int count = plain[0] & 255;
                if (count < 1 || count > USER) throw new IOException();
                String name = new String(plain, 1, count, StandardCharsets.US_ASCII);
                if (!name.equals(MailClient.userName(name))) throw new IOException();
                ByteBuffer payload = ByteBuffer.wrap(plain);
                payload.position(1 + USER);
                int length = payload.getShort();
                if (length < 1 || length > SECRET) throw new IOException();
                password = new char[length];
                payload.asCharBuffer().get(password);
                // MailClient clones the supplied array and validates the password and provider.
                return new MailClient(name, password, provider);
            } finally {
                Arrays.fill(plain, (byte) 0);
                if (password != null) Arrays.fill(password, '\0');
            }
        }
    }

    /** Try both deletions even if one fails. Losing either component prevents restoration. */
    boolean forget() {
        synchronized (LOCK) {
            boolean erased = false;
            if (file != null) {
                try {
                    Files.deleteIfExists(file.toPath());
                    Files.deleteIfExists(pending());
                    erased = true;
                } catch (IOException | RuntimeException ignored) {
                    // Still attempt to remove the only key capable of decrypting either file.
                }
            }
            try {
                KeyStore store = KeyStore.getInstance(STORE);
                store.load(null);
                store.deleteEntry(ALIAS);
                if (!store.containsAlias(ALIAS)) return true;
            } catch (GeneralSecurityException | IOException | RuntimeException ignored) {
                // If storage was cleared, there is no record to decrypt even with the key.
            }
            return erased;
        }
    }
}
