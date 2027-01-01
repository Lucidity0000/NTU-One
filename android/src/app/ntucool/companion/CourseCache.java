package app.ntucool.companion;

import static app.ntucool.companion.CourseApi.*;

import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Comparator;

/**
 * Private, bounded, write-through storage of previously opened course material. All access happens
 * in :campus. A sign-out invalidates even writers that were already in flight.
 */
final class CourseCache {
    static final long MAX_FILE = 32L << 20, LIMIT = 96L << 20, DAYS = 14L * 86400000;
    private static final int MAX_PAGE = 4 << 20, MAX_ENTRIES = 160;
    private static long generation;
    private static final Object LOCK = new Object();
    private final File directory;
    private final String prefix;
    private final boolean chinese;
    private final long version;

    static final class Saved {
        final File file;
        final String name, mime;

        Saved(File file, String name, String mime) {
            this.file = file;
            this.name = name;
            this.mime = mime;
        }
    }

    static File directory(File root) {
        return new File(root, "course-content-v1");
    }

    CourseCache(File root, String owner, String course, boolean zh) {
        if (!CoolApi.validId(owner) || !CoolApi.validId(course))
            throw new IllegalArgumentException();
        directory = directory(root);
        prefix = hash(owner + "/" + course) + "-";
        chinese = zh;
        synchronized (LOCK) {
            version = generation;
        }
    }

    private static String hash(String key) {
        try {
            byte[] bytes =
                    MessageDigest.getInstance("SHA-256")
                            .digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder();
            for (byte b : bytes) out.append(Integer.toHexString((b & 255) | 256).substring(1));
            return out.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private boolean ready() {
        return version == generation && (directory.isDirectory() || directory.mkdirs());
    }

    private File page(Entry item, int number) {
        if (!item.assignment.isEmpty() || item.locked || number < 1 || number > MAX_PAGES)
            return null;
        switch (item.kind) {
            case MODULES:
            case FILES:
            case DISCUSS:
            case MODULE:
            case TOPIC:
            case PAGE:
            case INFO:
                return new File(
                        directory,
                        prefix
                                + hash(item.kind + "/" + number + "/" + chinese + "/" + item.id)
                                + ".json");
            default:
                return null;
        }
    }

    private static boolean fresh(File file, long max) {
        long age = System.currentTimeMillis() - file.lastModified();
        return age >= -60000
                && age <= DAYS
                && file.isFile()
                && file.length() > 0
                && file.length() <= max;
    }

    private static void atomic(File target, byte[] bytes) throws IOException {
        File temporary = File.createTempFile("record-", ".part", target.getParentFile());
        try {
            Files.write(temporary.toPath(), bytes);
            move(temporary, target);
        } finally {
            temporary.delete();
        }
    }

    private static void move(File from, File to) throws IOException {
        Files.move(
                from.toPath(),
                to.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING);
    }

    Result read(Entry item, int number) {
        File source = page(item, number);
        if (source == null) return null;
        try {
            byte[] bytes;
            synchronized (LOCK) {
                if (!ready() || !fresh(source, MAX_PAGE)) return null;
                bytes = Files.readAllBytes(source.toPath());
            }
            return CourseData.decode(new JSONObject(new String(bytes, StandardCharsets.UTF_8)));
        } catch (Exception invalid) {
            return null;
        }
    }

    void save(Entry item, int number, Result content) {
        File target = page(item, number);
        if (target == null) return;
        try {
            byte[] data = CourseData.encode(content).toString().getBytes(StandardCharsets.UTF_8);
            if (data.length > MAX_PAGE) return;
            synchronized (LOCK) {
                if (!ready()) return;
                atomic(target, data);
                trim();
            }
        } catch (Exception noSpace) {
            // Reading material successfully must not depend on free space for a cached copy.
        }
    }

    private File binary(Entry item) {
        if (item.kind != Kind.FILE
                || !CoolApi.validId(item.id)
                || item.locked
                || !item.assignment.isEmpty()
                || item.size > MAX_FILE) return null;
        return new File(directory, prefix + hash("file/" + item.id) + ".bin");
    }

    private static File metadata(File binary) {
        return new File(binary.getPath() + ".meta");
    }

    // The caller still unlinks every non-cacheable transfer (particularly submitted work).
    File temporary(Entry item, long expected) {
        if (expected > MAX_FILE || binary(item) == null) return null;
        synchronized (LOCK) {
            try {
                if (!ready() || directory.getUsableSpace() < 2 * MAX_FILE) return null;
                return File.createTempFile("content-", ".part", directory);
            } catch (IOException unavailable) {
                return null;
            }
        }
    }

    void store(Entry item, File temporary, String name, String type, long expected) {
        File dest = binary(item);
        if (dest == null
                || !directory.equals(temporary.getParentFile())
                || !temporary.getName().endsWith(".part")
                || !fresh(temporary, MAX_FILE)
                || expected >= 0 && temporary.length() != expected) return;
        synchronized (LOCK) {
            if (!ready()) return;
            try {
                JSONObject info =
                        new JSONObject()
                                .put("name", WorkFile.safeName(name))
                                .put("mime", WorkFile.mimeType(type))
                                .put("size", temporary.length());
                File index = metadata(dest);
                if (index.exists() && !index.delete()) return;
                move(temporary, dest);
                atomic(index, info.toString().getBytes(StandardCharsets.UTF_8));
                trim();
            } catch (Exception failed) {
                /* A missing index is always a cache miss. */
            }
        }
    }

    Saved fallback(Entry item, Throwable failure) {
        if (failure instanceof CoolApi.AccountChanged || failure instanceof CoolApi.Denied) {
            revoke();
            return null;
        }
        if (!(failure instanceof IOException)
                || failure instanceof CourseTransfer.Unsupported
                || failure instanceof CoolApi.TooLarge) return null;
        return file(item);
    }

    Saved file(Entry item) {
        File data = binary(item);
        if (data == null) return null;
        synchronized (LOCK) {
            try {
                File index = metadata(data);
                if (!ready() || !fresh(data, MAX_FILE) || !fresh(index, 4096)) return null;
                JSONObject info =
                        new JSONObject(
                                new String(
                                        Files.readAllBytes(index.toPath()),
                                        StandardCharsets.UTF_8));
                if (data.length() != info.getLong("size")
                        || item.size >= 0 && item.size != data.length()) return null;
                return new Saved(
                        data,
                        WorkFile.safeName(info.getString("name")),
                        WorkFile.mimeType(info.getString("mime")));
            } catch (Exception invalid) {
                return null;
            }
        }
    }

    private void trim() {
        File[] files = directory.listFiles();
        if (files == null) return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
        long bytes = 0;
        int count = 0;
        for (File f : files) {
            String name = f.getName();
            if (name.endsWith(".part")) {
                if (System.currentTimeMillis() - f.lastModified() > 3600000L) f.delete();
                continue;
            }
            if (name.endsWith(".meta")) {
                if (!new File(directory, name.substring(0, name.length() - 5)).isFile()) f.delete();
                continue;
            }
            boolean binary = name.endsWith(".bin");
            if (!fresh(f, binary ? MAX_FILE : MAX_PAGE)
                    || binary && !metadata(f).isFile()
                    || count >= MAX_ENTRIES
                    || bytes + f.length() > LIMIT) {
                f.delete();
                if (binary) metadata(f).delete();
            } else {
                count++;
                bytes += f.length();
            }
        }
    }

    void revoke() {
        synchronized (LOCK) {
            File[] files = directory.listFiles();
            if (files != null)
                for (File file : files) if (file.getName().startsWith(prefix)) file.delete();
        }
    }

    static boolean clear(File root) {
        synchronized (LOCK) {
            generation++;
            File folder = directory(root);
            if (!folder.exists()) return true;
            File[] files = folder.listFiles();
            if (files == null) return false;
            boolean ok = true;
            for (File file : files) if (!file.delete() && file.exists()) ok = false;
            return ok;
        }
    }
}
