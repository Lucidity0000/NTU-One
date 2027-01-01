package app.ntucool.companion;

import android.Manifest;
import android.app.Activity;
import android.app.Instrumentation;
import android.content.ClipData;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.provider.OpenableColumns;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

/** Permissionless demo. The document picker is intercepted and never touches user storage. */
public final class HomeworkUiTest extends Instrumentation {
    private CourseActivity a;
    private String stage;
    private static final Uri DOCUMENT = Uri.parse("content://app.ntucool.testdocs/1");

    private static final Uri SECOND = Uri.parse("content://app.ntucool.testdocs/2");

    private static final Uri CHECKLIST = Uri.parse("content://app.ntucool.testdocs/3");

    public static final class Documents extends ContentProvider {
        public boolean onCreate() {
            return true;
        }

        private File doc() {
            return getContext().getFileStreamPath("sample.pdf");
        }

        public String getType(Uri u) {
            return CHECKLIST.equals(u) ? "text/plain" : "application/pdf";
        }

        public Cursor query(Uri u, String[] columns, String where, String[] args, String order) {
            MatrixCursor row =
                    new MatrixCursor(
                            new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
            row.addRow(
                    new Object[] {SECOND.equals(u) ? "Notes.pdf" : "Sample.pdf", doc().length()});
            return row;
        }

        public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
            if (CHECKLIST.equals(uri))
                return ParcelFileDescriptor.open(
                        getContext().getFileStreamPath("checklist.txt"),
                        ParcelFileDescriptor.parseMode(mode));
            if (!DOCUMENT.equals(uri) && !SECOND.equals(uri)) throw new FileNotFoundException();
            return ParcelFileDescriptor.open(doc(), ParcelFileDescriptor.parseMode(mode));
        }

        public int delete(Uri u, String w, String[] s) {
            return 0;
        }

        public int update(Uri u, ContentValues v, String w, String[] s) {
            return 0;
        }

        public Uri insert(Uri u, ContentValues v) {
            return null;
        }
    }

    private static void require(boolean value) {
        if (!value) throw new AssertionError();
    }

    private <T> T ui(Callable<T> fn) throws Exception {
        FutureTask<T> task = new FutureTask<>(fn);
        runOnMainSync(task);
        return task.get();
    }

    private void stage(String name) {
        stage = name;
        Bundle update = new Bundle();
        update.putString("stage", name);
        sendStatus(1, update);
    }

    private void await(Callable<Boolean> check) throws Exception {
        long stop = SystemClock.uptimeMillis() + 40000;
        while (!ui(check)) {
            if (SystemClock.uptimeMillis() >= stop)
                throw new AssertionError("Timed out at " + stage);
            SystemClock.sleep(80);
        }
        waitForIdleSync();
    }

    private View find(View root, String label) {
        if (root == null || root.getVisibility() != View.VISIBLE) return null;
        if (label == null && root instanceof EditText) return root;
        if (label != null
                && (label.contentEquals(String.valueOf(root.getContentDescription()))
                        || root instanceof TextView
                                && label.contentEquals(((TextView) root).getText()))) return root;
        if (root instanceof ViewGroup) {
            ViewGroup children = (ViewGroup) root;
            for (int i = 0; i < children.getChildCount(); i++) {
                View v = find(children.getChildAt(i), label);
                if (v != null) return v;
            }
        }
        return null;
    }

    private View find(String label) {
        return find(a.dialog == null ? a.shell : a.dialog.getWindow().getDecorView(), label);
    }

    private void click(String label) throws Exception {
        stage(label);
        await(() -> find(label) != null && find(label).hasWindowFocus());
        ui(
                () -> {
                    View v = find(label);
                    while (!v.isClickable()) v = (View) v.getParent();
                    require(v.performClick());
                    return null;
                });
    }

    private void launch(boolean zh, String tab) {
        Intent intent =
                new Intent(getTargetContext(), CourseActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra("course", "1")
                        .putExtra("owner", "1")
                        .putExtra("demo", true)
                        .putExtra("zh", zh)
                        .putExtra("title", zh ? "資料結構" : "Data Structures");
        if (tab == null) intent.putExtra("assignment", "71");
        else intent.putExtra("tab", tab);
        a = (CourseActivity) startActivitySync(intent);
    }

    private void save(String action) throws Exception {
        File file = a.getFileStreamPath("sample.pdf");
        long previous = file.lastModified();
        IntentFilter filter = new IntentFilter(Intent.ACTION_CREATE_DOCUMENT);
        filter.addCategory(Intent.CATEGORY_OPENABLE);
        filter.addDataType("*/*");
        ActivityMonitor monitor =
                addMonitor(
                        filter,
                        new ActivityResult(
                                Activity.RESULT_OK,
                                new Intent()
                                        .setData(DOCUMENT)
                                        .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)),
                        true);
        click(action);
        stage("save original PDF");
        await(
                () ->
                        monitor.getHits() == 1
                                && file.lastModified() != previous
                                && file.length() > 50);
        removeMonitor(monitor);
        try (FileInputStream in = new FileInputStream(file)) {
            require(in.read() == '%' && in.read() == 'P' && in.read() == 'D' && in.read() == 'F');
        }
    }

    private void saveChecklist() throws Exception {
        String expected =
                "1. State your research question.\n"
                        + "2. Give one worked example.\n"
                        + "3. Check that the PDF opens.";
        File target = a.getFileStreamPath("checklist.txt");
        IntentFilter filter = new IntentFilter(Intent.ACTION_CREATE_DOCUMENT);
        filter.addCategory(Intent.CATEGORY_OPENABLE);
        filter.addDataType("*/*");
        Intent output =
                new Intent().setData(CHECKLIST).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        ActivityMonitor save =
                addMonitor(filter, new ActivityResult(Activity.RESULT_OK, output), true);
        click("Proposal checklist.txt");
        await(() -> find(expected) != null);
        click("Save a copy");
        await(() -> save.getHits() == 1 && target.length() == expected.length());
        removeMonitor(save);
        require(
                new String(
                                java.nio.file.Files.readAllBytes(target.toPath()),
                                java.nio.charset.StandardCharsets.UTF_8)
                        .equals(expected));
        ui(
                () -> {
                    a.closeSheet();
                    return null;
                });
    }

    private void submitForm() throws Exception {
        stage("regular form with synthetic COOL responses");
        HomeworkTest.prepareForm((int) getTargetContext().getFileStreamPath("sample.pdf").length());
        Intent request =
                new Intent(getTargetContext(), CourseActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra("course", "42")
                        .putExtra("owner", "9")
                        .putExtra("title", "Course fixture")
                        .putExtra("assignment", "7");
        a = (CourseActivity) startActivitySync(request);
        IntentFilter filter = new IntentFilter(Intent.ACTION_OPEN_DOCUMENT);
        filter.addCategory(Intent.CATEGORY_OPENABLE);
        filter.addDataType("*/*");
        ClipData items = ClipData.newRawUri("Sample", DOCUMENT);
        items.addItem(new ClipData.Item(SECOND));
        Intent chosen = new Intent().addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        chosen.setClipData(items);
        ActivityMonitor pick =
                addMonitor(filter, new ActivityResult(Activity.RESULT_OK, chosen), true);
        click("Choose files");
        await(() -> pick.getHits() == 1 && find("Sample.pdf") != null && find("Notes.pdf") != null);
        removeMonitor(pick);
        click("Review submission");
        await(() -> find("Submit to COOL") != null && find("COOL account ID 9") != null);
        require(HomeworkTest.writes() == 0);
        click("Submit to COOL");
        await(
                () ->
                        find("Submission confirmed by COOL") != null
                                && find("Attempt 1") != null
                                && find("Download Sample.pdf") != null
                                && find("Download Notes.pdf") != null);
        require(HomeworkTest.writes() == 5);
        click("Start another attempt");
        click("Text");
        ui(
                () -> {
                    ((EditText) find((String) null)).setText("Revision");
                    return null;
                });
        click("Review submission");
        click("Submit to COOL");
        await(() -> find("Submission unconfirmed") != null && find("Submit to COOL") == null);
        require(HomeworkTest.writes() == 6);
        click("Check submission");
        await(
                () ->
                        find("Attempt 2") != null
                                && find("Revision") != null
                                && find("No attempts left.") != null);
        require(HomeworkTest.writes() == 6 && HomeworkTest.complete());
        ui(
                () -> {
                    a.finish();
                    return null;
                });
    }

    @Override
    public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    @Override
    public void onStart() {
        Bundle result = new Bundle();
        try {
            require(
                    getTargetContext().checkSelfPermission(Manifest.permission.INTERNET)
                            == PackageManager.PERMISSION_DENIED);
            stage("launch");
            launch(false, "MODULES");
            click("Project workshop");
            click("Project proposal");
            await(() -> find("Attempt 1") != null && find("Proposal draft.pdf") != null);
            save("Download Proposal draft.pdf");
            stage("read selected document");
            Homework.Page page =
                    new Homework(
                                    "1",
                                    "1",
                                    "71",
                                    false,
                                    new CourseDemo(false, "Course", "", "", true))
                            .load();
            Intent chosen = new Intent().setData(DOCUMENT);
            try {
                new WorkPicker(a).open(chosen, page, Collections.emptyList());
                throw new AssertionError("Missing read grant accepted");
            } catch (Homework.Invalid expected) {
            }
            chosen.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            List<WorkFile> picked = new WorkPicker(a).open(chosen, page, Collections.emptyList());
            require(picked.size() == 1 && picked.get(0).name.equals("Sample.pdf"));
            require(!CourseDownload.document(a, Uri.parse("file:///private/file")));
            for (WorkFile f : picked) f.close();
            ClipData documents = ClipData.newRawUri("Sample", DOCUMENT);
            documents.addItem(new ClipData.Item(SECOND));
            chosen.setClipData(documents);
            picked = new WorkPicker(a).open(chosen, page, Collections.emptyList());
            require(picked.size() == 2 && picked.get(1).name.equals("Notes.pdf"));
            for (WorkFile f : picked) f.close();
            documents.addItem(new ClipData.Item(DOCUMENT));
            try {
                new WorkPicker(a).open(chosen, page, Collections.emptyList());
                throw new AssertionError("Duplicate filename accepted");
            } catch (WorkPicker.Duplicate expected) {
            }
            result.putString("picker", "PASS");
            click("Try another attempt");
            click("Use sample PDF");
            await(() -> find("Proposal.pdf") != null);
            click("Remove Proposal.pdf");
            click("Use sample PDF");
            click("Review submission");
            await(() -> find("Practice submission") != null && find("Proposal.pdf") != null);
            click("Back to editing");
            await(() -> find("Attempt 1") != null && find("Proposal.pdf") != null);
            click("Review submission");
            click("Practice submission");
            stage("check file receipt");
            await(() -> find("Attempt 2") != null && find("Proposal.pdf") != null);
            click("Earlier attempts  ·  1");
            await(() -> find("Proposal draft.pdf") != null && find("Proposal.pdf") != null);
            result.putString("history", "PASS");
            click("Proposal draft.pdf");
            await(() -> find("1 / 1") != null && find("Download") != null);
            click("Back");
            click("Proposal.pdf");
            await(() -> find("1 / 1") != null);
            save("Download");
            click("Back");
            result.putString("preview", "PASS");
            click("Try another attempt");
            click("Text");
            ui(
                    () -> {
                        ((EditText) find((String) null)).setText("Week 2 <proposal>");
                        return null;
                    });
            click("Review submission");
            await(() -> find("This is your last available attempt.") != null);
            click("Practice submission");
            await(
                    () ->
                            find("Attempt 3") != null
                                    && find("Week 2 <proposal>") != null
                                    && find("No attempts left.") != null
                                    && find("Try another attempt") == null);
            result.putString("attempts", "PASS");
            ui(
                    () -> {
                        a.finish();
                        return null;
                    });
            stage("launch Chinese");
            launch(true, "MODULES");
            click("專題工作坊");
            click("專題提案");
            await(() -> find("再練習一次") != null && find("提案初稿.pdf") != null);
            click("再練習一次");
            click("網址");
            ui(
                    () -> {
                        ((EditText) find((String) null)).setText("https://example.org/report");
                        return null;
                    });
            click("檢查繳交內容");
            await(() -> find("模擬繳交") != null);
            click("模擬繳交");
            await(() -> find("第 2 次") != null && find("https://example.org/report") != null);
            result.putString("link", "PASS");
            ui(
                    () -> {
                        a.finish();
                        return null;
                    });
            stage("first submission");
            launch(false, null);
            await(
                    () ->
                            find("Not submitted") != null
                                    && find("Project proposal") != null
                                    && find("Proposal checklist.txt") != null);
            click("Use sample PDF");
            click("Review submission");
            await(() -> find("Practice submission") != null && find("Proposal.pdf") != null);
            click("Practice submission");
            await(
                    () ->
                            find("Attempt 1") != null
                                    && find("Download Proposal.pdf") != null
                                    && find("Earlier attempts  ·  1") == null);
            save("Download Proposal.pdf");
            result.putString("first", "PASS");
            ui(
                    () -> {
                        a.finish();
                        return null;
                    });
            stage("open content");
            launch(false, "MODULES");
            click("Project workshop");
            click("Project proposal");
            await(() -> find("Attempt 1") != null);
            saveChecklist();
            result.putString("document", "PASS");
            ui(
                    () -> {
                        a.onBackPressed();
                        return null;
                    });
            click("Files");
            await(() -> find("Course outline.pdf") != null);
            click("Course outline.pdf");
            await(() -> find("1 / 2") != null);
            save("Download");
            ui(
                    () -> {
                        a.finish();
                        return null;
                    });
            result.putString("downloads", "PASS");
            submitForm();
            result.putString("form", "PASS");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable error) {
            android.util.Log.e("HomeworkUiTest", stage, error);
            result.putString("error", stage + " " + error);
            finish(Activity.RESULT_CANCELED, result);
        }
    }
}
