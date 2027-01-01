package app.ntucool.companion;

import java.io.Closeable;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.Locale;

/**
 * Private immutable copy of a picker selection. Remove the directory entry before writing anything,
 * so cancelling, leaving the assignment or losing the process leaves no file behind.
 */
final class WorkFile implements Closeable {
    static final int MAX_FILES = 10, PER_FILE = 100 * 1024 * 1024, TOTAL = 200 * 1024 * 1024;
    final String name, mime;
    final int size;
    private final Closeable data;
    private final FileChannel channel;

    private WorkFile(String name, String mime, int size, RandomAccessFile data) {
        this.name = name;
        this.mime = mime;
        this.size = size;
        this.data = data;
        this.channel = data.getChannel();
    }

    /** Borrow the exact unlinked picker copy in :campus without staging a second copy. */
    WorkFile(String name, String type, int size, FileInputStream input) throws IOException {
        if (!validName(name) || size < 1 || size > PER_FILE || input.getChannel().size() != size)
            throw new IOException();
        this.name = name;
        this.mime = mimeType(type);
        this.size = size;
        data = input;
        channel = input.getChannel();
    }

    FileDescriptor descriptor() throws IOException {
        return ((RandomAccessFile) data).getFD();
    }

    static boolean validName(String name) {
        return name != null
                && name.length() <= 220
                && !name.trim().isEmpty()
                && name.equals(name.trim())
                && !name.equals(".")
                && !name.equals("..")
                && !name.matches("(?s).*[\\\\/\"\\p{Cc}\\p{Cf}].*");
    }

    static String safeName(String name) {
        String clean = name == null ? "" : name.replaceAll("[\\\\/\"\\p{Cc}\\p{Cf}]", "_").trim();
        if (clean.length() > 220) clean = clean.substring(clean.length() - 220);
        return validName(clean) ? clean : "NTU-COOL-file";
    }

    static String mimeType(String value) {
        if (value == null
                || value.length() > 120
                || !value.matches("[A-Za-z0-9.+_-]+/[A-Za-z0-9.+_-]+"))
            return "application/octet-stream";
        return value.toLowerCase(Locale.ROOT);
    }

    static WorkFile stage(
            File folder, String name, String type, long expected, InputStream input, int available)
            throws IOException {
        if (!validName(name) || input == null) throw new IOException();
        int limit = Math.min(available, PER_FILE);
        if (expected > limit) throw new CoolApi.TooLarge();
        File temp = File.createTempFile("assignment-", ".tmp", folder);
        RandomAccessFile data = new RandomAccessFile(temp, "rw");
        boolean ready = false;
        try {
            if (!temp.delete()) throw new IOException();
            int size = 0;
            byte[] bytes = new byte[65536];
            for (int n; (n = input.read(bytes)) != -1; ) {
                if (Thread.currentThread().isInterrupted()) throw new IOException();
                if (n > limit - size) throw new CoolApi.TooLarge();
                data.write(bytes, 0, n);
                size += n;
            }
            if (size == 0 || expected >= 0 && size != expected) throw new IOException();
            WorkFile file = new WorkFile(name, mimeType(type), size, data);
            ready = true;
            return file;
        } finally {
            if (!ready) data.close();
        }
    }

    synchronized void writeTo(OutputStream out, CourseTransfer.Progress progress)
            throws IOException {

        byte[] block = new byte[65536];
        int count = 0;
        while (count < size) {
            if (Thread.currentThread().isInterrupted()) throw new IOException();
            int n =
                    channel.read(
                            ByteBuffer.wrap(block, 0, Math.min(size - count, block.length)), count);
            if (n <= 0) throw new IOException();
            out.write(block, 0, n);
            count += n;
            progress.update(count, size);
        }
    }

    @Override
    public void close() {
        try {
            data.close();
        } catch (IOException ignored) {
            // There is no named copy to clean up.
        }
    }
}
