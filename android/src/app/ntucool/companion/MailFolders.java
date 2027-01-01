package app.ntucool.companion;

import app.ntucool.companion.MailClient.Batch;
import app.ntucool.companion.MailClient.Body;
import app.ntucool.companion.MailClient.Box;
import app.ntucool.companion.MailClient.Letter;
import app.ntucool.companion.MailClient.RefreshNeeded;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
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
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Device-only folders for the two POP accounts. Drafts and Sent hold plain-text messages. Junk and
 * Trash can also hold header-only references to server mail: restoring one removes the reference
 * without writing to the POP mailbox.
 *
 * <p>One atomic authenticated snapshot per account, under the app's no-backup directory. Never
 * replace an unreadable snapshot or silently evict messages.
 */
abstract class MailFolders {
    static final Object LOCK = new Object();
    private static final int LIMIT = 4 * 1024 * 1024, ROWS = 2000, IV = 12, TAG = 16;
    private static final String CIPHER = "AES/GCM/NoPadding";
    final Path directory;

    MailFolders(Path directory) {
        this.directory = directory;
    }

    abstract SecretKey key(boolean create) throws GeneralSecurityException, IOException;

    private static final class Entry {
        Letter letter;
        final String text, parent;

        Entry(Letter letter, String text, String parent) {
            this.letter = letter;
            this.text = text;
            this.parent = parent;
        }
    }

    Set<String> hidden(MailClient client) throws IOException {
        synchronized (LOCK) {
            Set<String> set = new HashSet<>();
            for (Entry item : load(client))
                if (item.letter.original == Box.INBOX) set.add(item.letter.key);
            return set;
        }
    }

    Batch list(MailClient client, Box box, int before, boolean previews) throws IOException {
        synchronized (LOCK) {
            List<Entry> matching = new ArrayList<>();
            for (Entry item : load(client)) if (item.letter.box == box) matching.add(item);
            int count = matching.size();
            if (before > count + 1) throw new RefreshNeeded();
            int start = before <= 0 ? 0 : count - before + 1;
            Batch result = new Batch(count);
            for (int i = start; i < count && result.letters.size() < MailClient.BATCH; i++) {
                Entry entry = matching.get(i);
                Letter item = entry.letter;
                // Preserve the POP number for locating server originals.
                if (item.original != Box.INBOX) {
                    item = item.in(count - i, box);
                    if (previews) item.preview = MailClient.snippet(entry.text);
                }
                result.letters.add(item);
            }
            int left = count - start - result.letters.size();
            result.nextBefore = left == 0 ? 0 : left + 1;
            return result;
        }
    }

    private static Entry find(List<Entry> items, MailClient client, Letter item)
            throws RefreshNeeded {
        if (client.owner.equals(item.owner)) {
            for (Entry row : items)
                if (row.letter.box == item.box
                        && row.letter.original == item.original
                        && row.letter.key.equals(item.key)) return row;
        }
        throw new RefreshNeeded();
    }

    Body read(MailClient client, Letter item) throws IOException {
        synchronized (LOCK) {
            Entry row = find(load(client), client, item);
            Body body = new Body();
            body.plain = row.text;
            body.parent = row.parent;
            return body;
        }
    }

    void save(
            MailClient client,
            Box box,
            String to,
            String subject,
            String text,
            String parent,
            Letter prior)
            throws IOException {
        synchronized (LOCK) {
            List<Entry> items = load(client);
            if (prior != null) {
                // Replace just the edited revision. The archive and removal of the
                // source draft must succeed in the same atomic write.
                if ((box != Box.DRAFTS && box != Box.SENT)
                        || prior.box != Box.DRAFTS
                        || prior.original != Box.DRAFTS) throw new RefreshNeeded();
                items.remove(find(items, client, prior));
            }
            // A fresh revision prevents a stale editor from replacing a newer draft.
            Letter item =
                    new Letter(
                            0,
                            "",
                            client.address,
                            client.address,
                            "",
                            subject,
                            System.currentTimeMillis(),
                            to,
                            client.owner,
                            UUID.randomUUID().toString(),
                            box,
                            box);
            items.add(0, new Entry(item, text, parent));
            publish(client, items);
        }
    }

    void move(MailClient client, Letter item, Box destination) throws IOException {
        synchronized (LOCK) {
            if (item == null || !client.owner.equals(item.owner)) throw new RefreshNeeded();
            List<Entry> items = load(client);
            Entry row;
            if (item.box == Box.INBOX) {
                for (Entry entry : items)
                    if (entry.letter.key.equals(item.key)) throw new RefreshNeeded();
                row = new Entry(item, "", "");
            } else {
                row = find(items, client, item);
                items.remove(row);
            }
            if (destination == Box.INBOX) destination = item.original;
            if (destination != Box.JUNK && destination != Box.TRASH && destination != item.original)
                throw new RefreshNeeded();
            if (destination != Box.INBOX) {
                row.letter = row.letter.in(row.letter.number, destination);
                items.add(0, row);
            }
            publish(client, items);
        }
    }

    void remove(MailClient client, Letter item) throws IOException {
        synchronized (LOCK) {
            if (item.box != Box.TRASH || (item.original != Box.DRAFTS && item.original != Box.SENT))
                throw new RefreshNeeded();
            List<Entry> items = load(client);
            items.remove(find(items, client, item));
            publish(client, items);
        }
    }

    private static byte[] binding(MailClient client) {
        return ("ntu-device-mail-v1|" + client.owner).getBytes(StandardCharsets.UTF_8);
    }

    private Path path(byte[] aad) throws GeneralSecurityException, IOException {
        if (directory == null) throw new IOException();
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(aad);
        StringBuilder name = new StringBuilder();
        for (byte b : digest) name.append(Integer.toHexString(256 + (b & 255)), 1, 3);
        return directory.resolve(name + ".bin");
    }

    private List<Entry> load(MailClient client) throws IOException {
        client.check();
        try {
            byte[] aad = binding(client);
            Path file = path(aad);
            if (Files.notExists(file)) return new ArrayList<>();
            long size = Files.size(file);
            if (size < IV + TAG || size > LIMIT + IV + TAG) throw new IOException();
            byte[] record = new byte[(int) size];
            try (DataInputStream in = new DataInputStream(Files.newInputStream(file))) {
                in.readFully(record);
                if (in.read() != -1) throw new IOException();
            }
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(
                    Cipher.DECRYPT_MODE, key(false), new GCMParameterSpec(TAG * 8, record, 0, IV));
            cipher.updateAAD(aad);
            byte[] bytes = cipher.doFinal(record, IV, record.length - IV);
            try {
                client.check();
                return decode(client.owner, bytes);
            } finally {
                Arrays.fill(bytes, (byte) 0);
            }
        } catch (GeneralSecurityException | RuntimeException failed) {
            throw new IOException(failed);
        }
    }

    private static List<Entry> decode(String owner, byte[] bytes) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
        List<Entry> items = new ArrayList<>();
        int count = in.readInt();
        if (count < 0 || count > ROWS) throw new IOException();
        for (int i = 0; i < count; i++) {
            Letter row =
                    new Letter(
                            in.readInt(),
                            in.readUTF(),
                            in.readUTF(),
                            in.readUTF(),
                            in.readUTF(),
                            in.readUTF(),
                            in.readLong(),
                            in.readUTF(),
                            owner,
                            in.readUTF(),
                            Box.valueOf(in.readUTF()),
                            Box.valueOf(in.readUTF()));
            String parent = in.readUTF();
            int size = in.readInt();
            if (size < 0 || size > 4 * 48000 || size > in.available()) throw new IOException();
            byte[] body = new byte[size];
            in.readFully(body);
            items.add(new Entry(row, new String(body, StandardCharsets.UTF_8), parent));
        }
        if (in.read() != -1) throw new IOException();
        return items;
    }

    private static byte[] encode(List<Entry> items) throws IOException {
        if (items.size() > ROWS) throw new MailClient.FolderFull();
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(buffer);
        out.writeInt(items.size());
        for (Entry item : items) {
            Letter row = item.letter;
            out.writeInt(row.number);
            out.writeUTF(row.id);
            out.writeUTF(row.from);
            out.writeUTF(row.address);
            out.writeUTF(row.reply);
            out.writeUTF(row.subject);
            out.writeLong(row.time);
            out.writeUTF(row.to);
            out.writeUTF(row.uid);
            out.writeUTF(row.box.name());
            out.writeUTF(row.original.name());
            out.writeUTF(item.parent);
            byte[] body = item.text.getBytes(StandardCharsets.UTF_8);
            out.writeInt(body.length);
            out.write(body);
            if (buffer.size() > LIMIT) throw new MailClient.FolderFull();
        }
        return buffer.toByteArray();
    }

    private void publish(MailClient client, List<Entry> items) throws IOException {
        client.check();
        byte[] plain = encode(items);
        try {
            byte[] aad = binding(client);
            Path target = path(aad);
            Files.createDirectories(directory);
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.ENCRYPT_MODE, key(true));
            cipher.updateAAD(aad);
            byte[] iv = cipher.getIV();
            if (iv == null || iv.length != IV) throw new IOException();
            byte[] encrypted = cipher.doFinal(plain);
            Path temp = directory.resolve("folders.pending");
            Files.deleteIfExists(temp);
            try {
                try (FileChannel out =
                        FileChannel.open(
                                temp,
                                EnumSet.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE),
                                PosixFilePermissions.asFileAttribute(
                                        PosixFilePermissions.fromString("rw-------")))) {
                    for (byte[] block : new byte[][] {iv, encrypted}) {
                        ByteBuffer remaining = ByteBuffer.wrap(block);
                        while (remaining.hasRemaining()) out.write(remaining);
                    }
                    out.force(true);
                }
                client.check();
                Files.move(
                        temp,
                        target,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException | RuntimeException failed) {
                Files.deleteIfExists(temp);
                throw failed;
            }
        } catch (GeneralSecurityException | RuntimeException failed) {
            throw new IOException(failed);
        } finally {
            Arrays.fill(plain, (byte) 0);
        }
    }
}
