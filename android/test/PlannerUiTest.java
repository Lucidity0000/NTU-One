package app.ntucool.companion;

import android.Manifest;
import android.app.Activity;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.View;

import org.json.JSONObject;

/** Task entry points and the avatar menu in the actual planner. Uses no personal data. */
public final class PlannerUiTest extends NativeUiTest<Design> {
    private static final String TREES = "HW 3 – Binary Trees";
    private StudentActivity student;

    private void assignment(String label, String action) throws Exception {
        ActivityMonitor opened = addMonitor(CourseActivity.class.getName(), null, false);
        click(label);
        checkAssignment(opened, label, action);
    }

    private void checkAssignment(ActivityMonitor opened, String label, String action)
            throws Exception {
        a = (CourseActivity) opened.waitForActivityWithTimeout(30000);
        removeMonitor(opened);
        require(a != null && ui(() -> student.dialog == null));
        await(() -> find(label) != null && find(action) != null);
        require(ui(() -> find("Submit or review work") == null && find("My notes") == null));
    }

    private void widget() throws Exception {
        click("Profile");
        stage("first widget tap after pinning from Profile");
        PendingIntent next = NextWidget.summary(student, student.boardKey(), "", "hw3");
        ActivityMonitor opened = addMonitor(CourseActivity.class.getName(), null, false);
        next.send();
        checkAssignment(opened, TREES, "Use sample ZIP");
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
        opened = addMonitor(CourseActivity.class.getName(), null, false);
        next.send();
        student = (StudentActivity) started.waitForActivityWithTimeout(30000);
        removeMonitor(started);
        require(student != null);
        checkAssignment(opened, TREES, "Use sample ZIP");
        back();
        require(StudentActivity.TASKS.equals(student.page));
        click("Home");
    }

    private void back() throws Exception {
        click("Back");
        a = student;
        await(() -> a.hasWindowFocus() && a.dialog == null);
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
                                        && find("Grades") != null
                                        && find("Mail") == null
                                        && find("NTU COOL website") == null));
        click("繁體中文");
        click("個人選單");
        require(ui(() -> find("設定") == null && find("自動登入") != null && find("自訂 myNTU") != null));
        click("English");
        click("Profile");
        click("myNTU");
        await(() -> student.dialog == null && StudentActivity.MYNTU.equals(student.page));
        click("Home");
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
        click("Set due date for " + TREES);
        click("Restore original date");
        require(!task.has("sourceDue") && original.equals(Board.str(task, "due")));
        click("Change due date for Problem Set 4");
        click("No due date");
        click("Save planner date");
        click("Set due date for Problem Set 4");
        click("Save planner date");
        JSONObject ps = student.board.find("tasks", "ps4");
        require(Board.str(ps, "due").equals(student.today() + "T23:59"));
        // The agenda uses this same task. Restoring follows the official date into
        // the next day and both views see the same completion status.
        click("Calendar");
        await(() -> find("Change due date for Problem Set 4") != null);
        assignment("Problem Set 4", "Use sample PDF");
        require(a.getIntent().hasExtra("plannerDue"));
        back();
        click("Change due date for Problem Set 4");
        click("Restore original date");
        require(!ps.has("sourceDue"));
        require(student.selected.toString().equals(Board.day(Board.str(ps, "due"))));
        click("Complete Problem Set 4");
        click("Tasks");
        require(ui(() -> find("Problem Set 4") == null));
        click("Done");
        click("Mark incomplete Problem Set 4");
        click("To do");
        require(ui(() -> find("Problem Set 4") != null));
        click("Calendar");
        click("Today");
        require(ui(() -> find("Problem Set 4") == null && find(TREES) != null));
        click("Tasks");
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
        require(a.getIntent().hasExtra("plannerDue"));
        require(
                !a.getIntent().getExtras().containsKey("memo")
                        && !a.getIntent().hasExtra("demoBody"));
        require(HomeworkTest.writes() == 0);
        back();
        require(!linked.optBoolean("done"));
        click("Notes and grades for Lab report");
        require(ui(() -> find("private note") != null));
        click("Mark complete");
        require(linked.optBoolean("done") && HomeworkTest.writes() == 0);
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
            profile();
            result.putString("profile", "PASS");
            courses();
            result.putString("courses", "PASS");
            widget();
            result.putString("widget", "PASS");
            assignment(TREES, "Use sample ZIP");
            click("Use sample ZIP");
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
            result.putString("agenda", "PASS");
            click("Done");
            assignment("HW 2 – Linked Lists", "Attempt 1");
            back();
            click("Calendar");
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
