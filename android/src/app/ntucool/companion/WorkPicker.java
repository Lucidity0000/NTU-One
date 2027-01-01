package app.ntucool.companion;

import android.content.ClipData;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.net.Uri;
import android.os.CancellationSignal;
import android.provider.OpenableColumns;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Snapshot only explicitly selected content documents. Never persist URI grants. */
final class WorkPicker {
    static final class WrongType extends IOException {}

    static final class Duplicate extends IOException {}

    private final CourseActivity a;
    private final CancellationSignal signal = new CancellationSignal();
    private volatile InputStream active;

    WorkPicker(CourseActivity a) {
        this.a = a;
    }

    void cancel() {
        new Thread(
                        () -> {
                            signal.cancel();
                            InputStream in = active;
                            if (in != null)
                                try {
                                    in.close();
                                } catch (IOException ignored) {
                                }
                        },
                        "Cancel file selection")
                .start();
    }

    private WorkFile read(Uri uri, Homework.Page page, Set<String> names, int available)
            throws IOException {
        if (!CourseDownload.document(a, uri)) throw new Homework.Invalid();
        ContentResolver resolver = a.getContentResolver();
        String[] fields = {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        String name;
        long size = -1;
        try (Cursor row = resolver.query(uri, fields, null, null, null, signal)) {
            if (row == null || !row.moveToFirst()) throw new IOException();
            name = row.getString(row.getColumnIndexOrThrow(fields[0]));
            int index = row.getColumnIndex(fields[1]);
            if (index >= 0 && !row.isNull(index)) size = row.getLong(index);
        }
        if (!page.accepts(name)) throw new WrongType();
        if (!names.add(name.toLowerCase(Locale.ROOT))) throw new Duplicate();
        if (size > Math.min(available, WorkFile.PER_FILE)) throw new CoolApi.TooLarge();
        String type = resolver.getType(uri);
        WorkFile file = null;
        try (AssetFileDescriptor data = resolver.openAssetFileDescriptor(uri, "r", signal)) {
            if (data == null) throw new IOException();
            try (InputStream in = data.createInputStream()) {
                active = in;
                signal.throwIfCanceled();
                file = WorkFile.stage(a.getCacheDir(), name, type, size, in, available);
            }
        } catch (IOException | RuntimeException failure) {
            if (file != null) file.close();
            throw failure;
        } finally {
            active = null;
        }
        return file;
    }

    List<WorkFile> open(Intent data, Homework.Page page, List<WorkFile> existing)
            throws IOException {
        if ((data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) == 0)
            throw new Homework.Invalid();
        ClipData clip = data.getClipData();
        int count = clip != null ? clip.getItemCount() : 1;
        if (count < 1 || count + existing.size() > WorkFile.MAX_FILES) throw new CoolApi.TooLarge();
        int available = WorkFile.TOTAL;
        Set<String> names = new HashSet<>();
        for (WorkFile f : existing) {
            names.add(f.name.toLowerCase(Locale.ROOT));
            available -= f.size;
        }
        List<WorkFile> added = new ArrayList<>();
        try {
            for (int i = 0; i < count; i++) {
                signal.throwIfCanceled();
                Uri file = clip == null ? data.getData() : clip.getItemAt(i).getUri();
                WorkFile f = read(file, page, names, available);
                added.add(f);
                available -= f.size;
            }
            return added;
        } catch (IOException | RuntimeException failure) {
            for (WorkFile f : added) f.close();
            throw failure;
        }
    }

    WorkFile example(CourseDemo sample) throws IOException {
        byte[] file = sample.work(true);
        return WorkFile.stage(
                a.getCacheDir(),
                sample.filename(true),
                sample.zip() ? "application/zip" : "application/pdf",
                file.length,
                new ByteArrayInputStream(file),
                WorkFile.PER_FILE);
    }
}
