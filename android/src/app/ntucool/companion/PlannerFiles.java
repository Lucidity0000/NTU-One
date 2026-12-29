package app.ntucool.companion;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.widget.Toast;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Android's system picker grants access to exactly the document the student selects. */
final class PlannerFiles {
    private static final int OPEN = 100;
    private static final int CREATE = 101;
    private static final int MAX_EXPORT_CHARS = 20_000_000;
    private final Activity activity;
    private final ExecutorService writer = Executors.newSingleThreadExecutor();
    private ValueCallback<Uri[]> selection;
    private String pendingContent;

    PlannerFiles(Activity activity) {
        this.activity = activity;
    }

    boolean choose(ValueCallback<Uri[]> callback, WebChromeClient.FileChooserParams params) {
        if (selection != null || pendingContent != null) {
            callback.onReceiveValue(null);
            return true;
        }
        boolean json = false;
        for (String type : params.getAcceptTypes()) {
            if (type != null && type.contains("json")) json = true;
        }
        String[] types = json
                ? new String[]{"application/json", "text/json", "text/plain", "application/octet-stream"}
                : new String[]{"text/calendar", "application/ics", "text/x-vcalendar",
                        "application/icalendar", "text/plain", "application/octet-stream"};
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, types)
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false);
        selection = callback;
        if (!start(intent, OPEN)) finishSelection(null);
        return true;
    }

    void save(String message) {
        if (selection != null || pendingContent != null || message == null) return;
        int newline = message.indexOf('\n');
        if (newline <= 0 || newline > 64 || message.length() > MAX_EXPORT_CHARS) {
            show(activity, R.string.save_failed);
            return;
        }
        String name = message.substring(0, newline);
        String type;
        if ("NTU-COOL.ics".equals(name)) type = "text/calendar";
        else if (name.matches("NTU-COOL-[0-9]{4}-[0-9]{2}-[0-9]{2}[.]json")) type = "application/json";
        else return;
        pendingContent = message.substring(newline + 1);
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(type)
                .putExtra(Intent.EXTRA_TITLE, name);
        if (!start(intent, CREATE)) pendingContent = null;
    }

    private boolean start(Intent intent, int request) {
        try {
            activity.startActivityForResult(intent, request);
            return true;
        } catch (ActivityNotFoundException | SecurityException ex) {
            show(activity, R.string.no_picker);
            return false;
        }
    }

    void result(int request, int code, Intent data) {
        Uri uri = code == Activity.RESULT_OK && data != null ? data.getData() : null;
        boolean valid = uri != null && ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())
                && uri.getAuthority() != null;
        if (request == OPEN) {
            if (code == Activity.RESULT_OK && !valid) show(activity, R.string.choose_document);
            finishSelection(valid ? new Uri[]{uri} : null);
        } else if (request == CREATE) {
            String text = pendingContent;
            pendingContent = null;
            if (code != Activity.RESULT_OK) return;
            if (!valid || text == null) {
                show(activity, R.string.save_failed);
                return;
            }
            Context context = activity.getApplicationContext();
            writer.execute(() -> write(context, uri, text));
        }
    }

    private void finishSelection(Uri[] files) {
        ValueCallback<Uri[]> callback = selection;
        selection = null;
        if (callback != null) callback.onReceiveValue(files);
    }

    private static void write(Context context, Uri uri, String text) {
        try (OutputStream out = context.getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) throw new IOException("No document stream");
            out.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException ex) {
            show(context, R.string.save_failed);
            return;
        }
        show(context, R.string.file_saved);
    }

    private static void show(Context context, int message) {
        new Handler(Looper.getMainLooper()).post(() ->
                Toast.makeText(context.getApplicationContext(), message, Toast.LENGTH_SHORT).show());
    }

    void close() {
        finishSelection(null);
        pendingContent = null;
        writer.shutdown();
    }
}
