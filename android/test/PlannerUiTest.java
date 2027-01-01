package app.ntucool.companion;

import android.Manifest;
import android.app.Activity;
import android.app.PendingIntent;
import android.content.ClipData;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;

import org.json.JSONObject;

/** Task entry points and the avatar menu in the actual planner. Uses no personal data. */
public final class PlannerUiTest extends NativeUiTest<Design> {
    private static final String TREES = "HW 3 – Binary Trees";
    private StudentActivity student;

    private void assignment(String label, String action) throws Exception {
        click(label);
        checkAssignment(label, action);
    }

    private void checkAssignment(String label, String action) throws Exception {
        a = student;
        await(() -> student.homework != null && find(label) != null && find(action) != null);
        require(
                ui(
                        () ->
                                student.dialog == null
                                        && find("Collapse submission") != null
                                        && find("Submit or review work") == null
                                        && find("My notes") == null));
        ordered(label, "Collapse submission");
    }

    private int position(String label) {
        int[] xy = new int[2];
        find(label).getLocationOnScreen(xy);
        return xy[1];
    }

    private void stableDropdown() throws Exception {
        stage("visible assignment stays put");
        await(() -> find(TREES) != null && find(TREES).isLaidOut());
        int y =
                ui(
                        () -> {
                            int[] xy = new int[2];
                            student.scroll.getLocationOnScreen(xy);
                            student.scroll.scrollBy(
                                    0, position(TREES) - xy[1] - student.scroll.getHeight() / 2);
                            return position(TREES);
                        });
        int scroll = ui(() -> student.scroll.getScrollY());
        require(
                scroll > 0
                        && ui(() -> find(TREES).getGlobalVisibleRect(new android.graphics.Rect())));
        assignment(TREES, "Use sample ZIP");
        require(ui(() -> student.scroll.getScrollY() == scroll && position(TREES) == y));
        stage("switch visible assignments without jumping");
        String second = "Problem Set 4";
        int rowY =
                ui(
                        () -> {
                            int[] xy = new int[2];
                            student.scroll.getLocationOnScreen(xy);
                            student.scroll.scrollBy(
                                    0, position(second) - xy[1] - student.scroll.getHeight() / 2);
                            return position(second);
                        });
        require(ui(() -> find(second).getGlobalVisibleRect(new android.graphics.Rect())));
        assignment(second, "Use sample PDF");
        require(ui(() -> position(second) == rowY));
        back();
        assignment(TREES, "Use sample ZIP");
    }

    private void layout() throws Exception {
        stage("compact Home and language-aware Grades");
        require(
                ui(
                        () ->
                                find("Announcements") != null
                                        && find("News") == null
                                        && find("Add event") == null
                                        && find("Grades") != null
                                        && find("Search") != null
                                        && find(student.main, "Grades") == null));
        click("Grades");
        JSONObject course = student.board.find("courses", "ds");
        await(() -> find(Board.courseTitle(course, false)) != null);
        require(ui(() -> find(Board.str(course, "code")) == null));
        click(Board.courseTitle(course, false));
        await(() -> find("Back") != null && find(Board.courseTitle(course, false)) != null);
        require(ui(() -> find(Board.str(course, "code")) == null));
        click("Back");
        click("Profile");
        click("繁體中文");
        click("關閉");
        await(() -> find(Board.courseTitle(course, true)) != null);
        require(ui(() -> find(Board.courseTitle(course, false)) == null));
        click("個人選單");
        click("English");
        click("Close");
        click("Home");
        click("Calendar");
        await(
                () ->
                        !student.sections.monthExpanded
                                && student.sections.weeks() == 2
                                && student.sections.daySelected
                                && StudentActivity.TASKS.equals(student.page)
                                && find("All dates") != null);
        click("All dates");
        ui(
                () -> {
                    student.sections.toggleMonth();
                    return null;
                });
        click("Next month");
        click("Previous month");
        ui(
                () -> {
                    student.sections.toggleMonth();
                    return null;
                });
        click("Next two weeks");
        click("Previous two weeks");
        click("Home");
    }

    private void widgetAppearance() {
        stage("widget theme and filter changes invalidate only that list");
        WidgetTasks.Options pref = new WidgetTasks.Options("");
        String key = student.boardKey();
        Intent dark = NextWidget.listIntent(student, 17, key, "", pref, false, true);
        Intent other = NextWidget.listIntent(student, 18, key, "", pref, false, true);
        require(dark.filterEquals(NextWidget.listIntent(student, 17, key, "", pref, false, true)));
        Intent light = NextWidget.listIntent(student, 17, key, "", pref, false, false);
        Intent back = NextWidget.listIntent(student, 17, key, "", pref, false, true);
        require(dark.getBooleanExtra(NextWidget.ROW_DARK, false));
        require(!light.getBooleanExtra(NextWidget.ROW_DARK, true));
        require(back.getBooleanExtra(NextWidget.ROW_DARK, false));
        require(!dark.filterEquals(light) && !back.filterEquals(dark) && !back.filterEquals(light));
        require(other.filterEquals(NextWidget.listIntent(student, 18, key, "", pref, false, true)));
        require(
                !back.filterEquals(
                        NextWidget.listIntent(student, 17, "another", "", pref, false, true)));
        pref.course = false;
        require(!back.filterEquals(NextWidget.listIntent(student, 17, key, "", pref, false, true)));
    }

    private void widget() throws Exception {
        widgetAppearance();
        click("Profile");
        click("Home screen widget");
        stage("first widget tap after pinning from Profile");
        PendingIntent next = NextWidget.summary(student, student.boardKey(), "", "hw3");
        NextWidget.template(student, 17, student.boardKey(), "")
                .send(student, 0, new Intent().putExtra("task", "hw3"));
        checkAssignment(TREES, "Use sample ZIP");
        back();
        require(StudentActivity.TASKS.equals(student.page));

        stage("widget starts a new planner");
        ui(
                () -> {
                    student.finish();
                    return null;
                });
        await(() -> student.isDestroyed());
        ActivityMonitor started = addMonitor(StudentActivity.class.getName(), null, false);
        next.send();
        student = (StudentActivity) started.waitForActivityWithTimeout(30000);
        removeMonitor(started);
        require(student != null);
        checkAssignment(TREES, "Use sample ZIP");
        back();
        require(StudentActivity.TASKS.equals(student.page));
        click("Home");
    }

    private void back() throws Exception {
        click("Collapse submission");
        a = student;
        await(() -> student.homework == null && a.hasWindowFocus() && a.dialog == null);
    }

    private void profile() throws Exception {
        click("Profile");
        require(
                ui(
                        () ->
                                student.dialog != null
                                        && find("Settings") == null
                                        && find("More tools") == null
                                        && find("Auto-login") != null
                                        && find("Choose a mailbox") != null
                                        && find("Bottom bar & start page") != null
                                        && find("Help and support") != null
                                        && find("Customize myNTU") != null
                                        && find("Restore backup") != null
                                        && find("Grades") == null
                                        && find("myNTU") == null
                                        && find("News") == null
                                        && find("Use personal planner") == null
                                        && find("Mail") == null
                                        && find("NTU COOL website") == null));
        ordered("Restore backup", "University accounts");
        ordered("University accounts", "Help and support");
        click("Help and support");
        await(() -> find("Using your own courses") != null);
        ui(
                () -> {
                    student.dialog.cancel();
                    return null;
                });
        await(() -> student.sections.inProfile());
        click("Bottom bar & start page");
        click("Save layout");
        await(() -> student.sections.inProfile());
        click("繁體中文");
        await(() -> find("設定") == null && find("自動登入") != null && find("自訂 myNTU") != null);
        click("English");
        await(() -> student.sections.inProfile() && find("Auto-login") != null);
        click("Close");
        await(() -> student.dialog == null && StudentActivity.HOME.equals(student.page));
        click("myNTU");
        await(() -> student.dialog != null);
        click("Close");
        await(() -> student.dialog == null);
    }

    private void ordered(String first, String second) throws Exception {
        await(
                () -> {
                    View top = find(first), bottom = find(second);
                    if (top == null || bottom == null || !top.isLaidOut() || !bottom.isLaidOut())
                        return false;
                    int[] from = new int[2], to = new int[2];
                    top.getLocationInWindow(from);
                    bottom.getLocationInWindow(to);
                    return from[1] < to[1];
                });
    }

    private void taskSort() throws Exception {
        String recent = "HW 2 – Linked Lists", older = "Problem Set 3";
        ordered(TREES, "Problem Set 4");
        click("Earliest first");
        ordered("Problem Set 4", TREES);
        click("Past");
        ordered(recent, older);
        require(ui(() -> find(TREES) == null));
        click("Latest first");
        ordered(older, recent);
        click("Overdue");
        require(ui(() -> find("Latest first") != null && find(recent) == null));
        click("Past");
        ordered(older, recent);
        click("Done");
        ordered(recent, older);
        click("To do");
        ordered("Problem Set 4", TREES);
        click("Latest first");
    }

    private View card(String title) {
        View card = find(title);
        while (card != null && !card.isLongClickable() && card.getParent() instanceof View)
            card = (View) card.getParent();
        return card;
    }

    private void courses() throws Exception {
        click("Courses");
        await(() -> find("Hold and drag to reorder") != null && card("Linear Algebra").isLaidOut());
        require(
                ui(
                        () ->
                                card("Linear Algebra")
                                        .performAccessibilityAction(
                                                R.id.move_course_earlier, null)));
        await(() -> find("Reset order") != null);
        require(ui(() -> "la".equals(student.board.courseCards().get(0).optString("id"))));
        click("Reset order");
        await(() -> find("Reset order") == null);
        require(ui(() -> "ds".equals(student.board.courseCards().get(0).optString("id"))));
        click("Home");
    }

    private void dates() throws Exception {
        JSONObject task = student.board.find("tasks", "hw3");
        String original = Board.str(task, "due");
        click("Change due date for " + TREES);
        click("No due date");
        click("Save planner date");
        require(Board.str(task, "due").isEmpty() && original.equals(Board.originalDue(task)));
        int events = student.board.size("events");
        require(
                ui(
                        () ->
                                find("Calendar files") != null
                                        && find("Problem Set 4") != null
                                        && find("HW 2 – Linked Lists") == null
                                        && find("Set due date for " + TREES) != null));
        click("Calendar files");
        require(ui(() -> find("Export to-dos (.ics)") != null && find("Import calendar") != null));
        click("Close");
        require(student.board.size("events") == events);
        click("Set due date for " + TREES);
        click("Restore original date");
        click("Today");
        click("All dates");
        require(!task.has("sourceDue") && original.equals(Board.str(task, "due")));
        click("Change due date for Problem Set 4");
        click("No due date");
        click("Save planner date");
        click("Set due date for Problem Set 4");
        click("Save planner date");
        JSONObject ps = student.board.find("tasks", "ps4");
        require(Board.str(ps, "due").equals(student.today() + "T23:59"));
        // The day view uses this same task. Restoring follows the official date into
        // the next day and both views see the same completion status.
        click("Today");
        await(() -> find("Change due date for Problem Set 4") != null);
        assignment("Problem Set 4", "Use sample PDF");
        require(student.homework.request.hasExtra("plannerDue"));
        back();
        click("Change due date for Problem Set 4");
        click("Restore original date");
        require(!ps.has("sourceDue"));
        require(student.selected.toString().equals(Board.day(Board.str(ps, "due"))));
        click("Complete Problem Set 4");
        click("All dates");
        require(ui(() -> find("Problem Set 4") == null));
        click("Done");
        click("Mark incomplete Problem Set 4");
        click("To do");
        require(ui(() -> find("Problem Set 4") != null));
        click("Today");
        require(ui(() -> find("Problem Set 4") == null && find(TREES) != null));
        click("All dates");
    }

    private void pinnedProfile() throws Exception {
        stage("migrated Profile start page");
        ui(
                () -> {
                    student.prefs
                            .edit()
                            .putString("navOrder", "home,settings,more,tasks,mail")
                            .putString("navStart", "more")
                            .apply();
                    student.navigation = new Navigation(student);
                    student.tab(student.navigation.start());
                    return null;
                });
        await(() -> StudentActivity.PROFILE.equals(student.page) && find("Auto-login") != null);
        require(ui(() -> student.dialog == null && find("Bottom bar & start page") != null));
        click("Home");
    }

    private void connected() throws Exception {
        stage("synthetic connected planner");
        HomeworkTest.prepareForm(1200);
        JSONObject linked =
                new JSONObject(
                        "{id:'linked',title:'Lab"
                            + " report',courseId:'lab',url:'https://cool.ntu.edu.tw/courses/42/assignments/7',memo:'private"
                            + " note'}");
        ui(
                () -> {
                    Board board = new Board();
                    board.add(
                            "courses",
                            new JSONObject(
                                    "{id:'lab',title:'Course"
                                        + " fixture',url:'https://cool.ntu.edu.tw/courses/42'}"));
                    board.add("tasks", linked);
                    board.add(
                            "tasks",
                            new JSONObject("{id:'local',title:'Personal task',courseId:'lab'}"));
                    student.prefs
                            .edit()
                            .putString("coolOwner", "9")
                            .putString(CoolSync.SCHOOL, board.json(false))
                            .apply();
                    student.demo = false;
                    student.connected = true;
                    student.board = board;
                    student.go(StudentActivity.TASKS);
                    return null;
                });
        stage("a stale widget and public shortcut only open Tasks");
        click("Home");
        NextWidget.summary(student, CoolSync.SCHOOL, "10", "linked").send();
        await(() -> StudentActivity.TASKS.equals(student.page) && student.hasWindowFocus());
        require(student.dialog == null);
        click("Home");
        student.startActivity(
                new Intent(student, StudentActivity.class)
                        .setAction(NextWidget.TASKS)
                        .putExtra("board", CoolSync.SCHOOL)
                        .putExtra("owner", "9")
                        .putExtra("task", "local"));
        await(() -> StudentActivity.TASKS.equals(student.page) && student.hasWindowFocus());
        require(student.dialog == null);
        click("Personal task");
        ui(
                () -> {
                    View notes = find("My notes");
                    student.onNewIntent(new Intent(NextWidget.CALENDAR));
                    require(notes != null && find("My notes") == notes);
                    student.closeSheet();
                    return null;
                });
        stage("widget opens an unlinked task locally");
        NextWidget.summary(student, CoolSync.SCHOOL, "9", "local").send();
        await(() -> student.dialog != null && find("My notes") != null);
        ui(
                () -> {
                    student.closeSheet();
                    return null;
                });
        click("Set due date for Lab report");
        click("Save planner date");
        require(Board.originalDue(linked).isEmpty() && !Board.str(linked, "due").isEmpty());
        assignment("Lab report", "Choose files");
        require(student.homework.request.hasExtra("plannerDue"));
        require(
                !student.homework.request.getExtras().containsKey("memo")
                        && !student.homework.request.hasExtra("demoBody"));
        require(HomeworkTest.writes() == 0 && !linked.optBoolean("done"));
        try (java.io.FileOutputStream out = getTargetContext().openFileOutput("sample.pdf", 0)) {
            out.write(new byte[1200]);
        }
        IntentFilter filter = new IntentFilter(Intent.ACTION_OPEN_DOCUMENT);
        filter.addCategory(Intent.CATEGORY_OPENABLE);
        filter.addDataType("*/*");
        ClipData files =
                ClipData.newRawUri("Sample", Uri.parse("content://app.ntucool.testdocs/1"));
        files.addItem(new ClipData.Item(Uri.parse("content://app.ntucool.testdocs/2")));
        Intent chosen = new Intent().addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        chosen.setClipData(files);
        ActivityMonitor pick =
                addMonitor(filter, new ActivityResult(Activity.RESULT_OK, chosen), true);
        click("Choose files");
        await(() -> pick.getHits() == 1 && find("Sample.pdf") != null && find("Notes.pdf") != null);
        removeMonitor(pick);
        click("Review submission");
        await(() -> find("Submit to COOL") != null);
        require(HomeworkTest.writes() == 0);
        click("Submit to COOL");
        await(
                () ->
                        find("Submission confirmed by COOL") != null
                                && find("Attempt 1") != null
                                && find("Download Sample.pdf") != null
                                && find("Download Notes.pdf") != null);
        require(linked.optBoolean("done") && HomeworkTest.writes() == 5);
        click("Start another attempt");
        click("Text");
        ui(
                () -> {
                    ((android.widget.EditText) find((String) null)).setText("Revision");
                    return null;
                });
        click("Review submission");
        click("Submit to COOL");
        await(() -> find("Submission unconfirmed") != null);
        click("Check submission");
        await(() -> find("Attempt 2") != null && find("Revision") != null);
        require(HomeworkTest.writes() == 6 && HomeworkTest.complete());
        // A fresh check is not proof that a lost response belonged to our draft.
        click("Collapse submission");
        click("Discard draft");
        await(() -> student.homework == null && student.dialog == null);
        click("Done");
        click("Notes and grades for Lab report");
        require(ui(() -> find("private note") != null));
        click("Mark incomplete");
        require(!linked.optBoolean("done") && HomeworkTest.writes() == 6);
    }

    @Override
    public void onStart() {
        Bundle result = new Bundle();
        try {
            require("app.ntucool.synccheck".equals(getTargetContext().getPackageName()));
            require(
                    getTargetContext().checkSelfPermission(Manifest.permission.INTERNET)
                            == PackageManager.PERMISSION_DENIED);
            stage("open fixture");
            getTargetContext()
                    .getSharedPreferences("planner-v2", 0)
                    .edit()
                    .clear()
                    .putBoolean("demo", true)
                    .putBoolean("zh", false)
                    .commit();
            a =
                    student =
                            (StudentActivity)
                                    startActivitySync(
                                            new Intent(getTargetContext(), StudentActivity.class)
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            layout();
            result.putString("layout", "PASS");
            profile();
            result.putString("profile", "PASS");
            courses();
            result.putString("courses", "PASS");
            widget();
            result.putString("widget", "PASS");
            stableDropdown();
            result.putString("scroll", "PASS");
            click(TREES);
            await(() -> student.homework == null && find("Collapse submission") == null);
            assignment(TREES, "Use sample ZIP");
            click("Use sample ZIP");
            await(() -> find(TREES + ".zip") != null);
            click("Tasks");
            await(() -> find("Discard this draft?") != null);
            click("Cancel");
            await(() -> find(TREES + ".zip") != null);
            click("Review submission");
            click("Practice submission");
            await(() -> find("Attempt 1") != null && find(TREES + ".zip") != null);
            back();
            require(!student.board.find("tasks", "hw3").optBoolean("done"));
            click("Notes and grades for " + TREES);
            require(ui(() -> find("My notes") != null && find("Edit task") != null));
            ui(
                    () -> {
                        student.closeSheet();
                        return null;
                    });
            click("Tasks");
            taskSort();
            result.putString("sort", "PASS");
            dates();
            result.putString("dates", "PASS");
            result.putString("combinedCalendar", "PASS");
            click("Done");
            assignment("HW 2 – Linked Lists", "Attempt 1");
            back();
            click("Today");
            assignment(TREES, "Use sample ZIP");
            back();
            click("Search");
            assignment("Problem Set 4", "Use sample PDF");
            back();
            ui(
                    () -> {
                        student.course("ds");
                        return null;
                    });
            assignment(TREES, "Use sample ZIP");
            back();
            result.putString("directHomework", "PASS");
            pinnedProfile();
            connected();
            result.putString("connectedHomework", "PASS");
            ui(
                    () -> {
                        student.finish();
                        return null;
                    });
            finish(Activity.RESULT_OK, result);
        } catch (Throwable error) {
            android.util.Log.e("PlannerUiTest", stage, error);
            result.putString("error", stage + " " + error);
            finish(Activity.RESULT_CANCELED, result);
        }
    }
}
