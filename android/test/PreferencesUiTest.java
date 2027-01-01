package app.ntucool.companion;

import static app.ntucool.companion.GoogleDates.*;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

public final class PreferencesUiTest extends NativeUiTest<StudentActivity> {
    private void query(String text) throws Exception {
        await(() -> find(null) != null);
        ui(
                () -> {
                    ((EditText) find(null)).setText(text);
                    return null;
                });
    }

    private void drag(String label, int dy) throws Exception {
        stage("Drag " + label);
        await(() -> find("Move " + label) != null && find("Move " + label).getHeight() > 0);
        ui(
                () -> {
                    View handle = find("Move " + label);
                    long start = SystemClock.uptimeMillis();
                    for (int action :
                            new int[] {
                                MotionEvent.ACTION_DOWN,
                                MotionEvent.ACTION_MOVE,
                                MotionEvent.ACTION_UP
                            }) {
                        MotionEvent event =
                                MotionEvent.obtain(
                                        start,
                                        start + action,
                                        action,
                                        1,
                                        action == MotionEvent.ACTION_DOWN ? 0 : a.dp(dy),
                                        0);
                        require(handle.dispatchTouchEvent(event));
                        event.recycle();
                    }
                    return null;
                });
        waitForIdleSync();
    }

    private int visibleText(View root, String label) {
        if (root.getVisibility() != View.VISIBLE) return 0;
        int n =
                root instanceof android.widget.TextView
                                && label.contentEquals(((android.widget.TextView) root).getText())
                        ? 1
                        : 0;
        if (root instanceof android.view.ViewGroup) {
            android.view.ViewGroup parent = (android.view.ViewGroup) root;
            for (int i = 0; i < parent.getChildCount(); i++)
                n += visibleText(parent.getChildAt(i), label);
        }
        return n;
    }

    private void official() throws Exception {
        stage("One title plus the official status before expansion");
        ui(
                () -> {
                    AcademicRecords data =
                            AcademicRecords.parse(
                                    "grades",
                                    "{kind:'grades',actions:[],groups:[{name:'Course"
                                        + " grades',keys:['Course name','Course"
                                        + " code','Grade','Grade status','Credits'],rows:[['Data"
                                        + " Structures / 資料結構','Data"
                                        + " Structures','A+','Published','3'],['Linear"
                                        + " Algebra','Linear"
                                        + " Algebra','','Pending','3'],['Calculus','Calculus','Not"
                                        + " yet released','','3'],"
                                        + "['Writing','Writing','','','2']]}]}");
                    new AcademicPanel(a, a.sheet("Grades & Rank"), data, null);
                    return null;
                });
        await(
                () ->
                        find("Data Structures") != null
                                && find("A+") != null
                                && find("Published") != null
                                && find("Pending") != null
                                && find("Not yet released") != null
                                && find("Unavailable") != null);
        require(ui(() -> visibleText(a.dialog.getWindow().getDecorView(), "Data Structures") == 1));
        click("Data Structures");
        await(
                () ->
                        find("Credits  3") != null
                                && find("Course code  Data Structures") == null
                                && find("Published") != null);
        click("Close");
        await(() -> a.dialog == null);
    }

    private void home() throws Exception {
        stage("dark Home with persistent new mail");
        await(
                () ->
                        find("New mail") != null
                                && find("Refresh new mail") != null
                                && find("Customize Home") != null);
        require(ui(() -> a.dark && find("News") == null && find(a.main, "Grades") == null));
        click("Customize Home");
        click("Announcements");
        click("Add shortcut  (0/3)");
        click("News");
        click("Add shortcut  (1/3)");
        query("Ｎｅｗｓ");
        await(() -> find("News") == null && find("Clear search") != null);
        click("Clear search");
        await(() -> find("Add task") != null);
        query("Library work");
        click("Library workshops");
        click("Add shortcut  (2/3)");
        click("Grades");
        require(ui(() -> find("Add shortcut  (3/3)") == null));
        drag("Grades", -1000);
        drag("Shortcuts", 1000);
        click("Save layout");
        await(() -> a.dialog == null && find("Library workshops") != null);
        require(
                ui(
                        () -> {
                            HomeLayout layout = a.homeSettings.read();
                            return layout.links.equals(
                                            Arrays.asList("GRADES", "NEWS", "site.ntu442"))
                                    && layout.order.get(layout.order.size() - 1)
                                            == HomeLayout.Section.SHORTCUTS
                                    && find("Announcements") == null
                                    && find(a.main, "Grades") != null
                                    && !a.myNtu
                                            .options()
                                            .services
                                            .contains(MyNtuSites.find("ntu442"));
                        }));
        click("Customize Home");
        drag("Shortcuts", -1000);
        click("Save layout");
        await(
                () ->
                        a.dialog == null
                                && a.homeSettings.read().order.get(0)
                                        == HomeLayout.Section.SHORTCUTS);
        click("Customize Home");
        click("Library workshops");
        click("Rename");
        query("Workshops");
        click("Use name");
        await(() -> find("Workshops") != null);
        click("Remove News");
        click("Add shortcut  (2/3)");
        click("Add event");
        click("Save layout");
        await(() -> find("Add event") != null && find("News") == null && find("Workshops") != null);
        click("Customize Home");
        click("Workshops");
        query("Academic calen");
        click("Academic calendar");
        click("Save layout");
        await(() -> a.dialog == null && a.homeSettings.read().links.contains("site.calendar"));
        click("Academic calendar");
        await(() -> find("NTU Office of Academic Affairs") != null);
        click("Close");
        await(() -> a.dialog == null);
        click("Customize Home");
        click("Reset defaults");
        click("Save layout");
        await(
                () ->
                        find("Announcements") != null
                                && find("Workshops") == null
                                && find("Library workshops") == null
                                && find("Add event") == null);
    }

    private void directory() throws Exception {
        click("myNTU");
        await(
                () ->
                        find("Course registration 1") != null
                                && find("Course registration 2") != null
                                && find("Course registration results") != null
                                && find("Tuition payment and receipts") != null);
        require(ui(() -> !a.myNtu.options().services.contains(MyNtuSites.find("records"))));
        require(
                ui(
                        () ->
                                find("Campus map") != null
                                        && a.myNtu.options().others().get(0).id.equals("map")));
        int registration = ui(() -> a.myNtu.options().others().indexOf(MyNtuSites.find("ntu428")));
        require(registration >= 1);
        drag("Course registration 1", 73);
        require(
                ui(
                        () -> {
                            List<MyNtuSites.Site> services = a.myNtu.options().others();
                            return services.get(0).id.equals("map")
                                    && services.get(registration).id.equals("ntu429")
                                    && services.get(registration + 1).id.equals("ntu428");
                        }));
        click("Add or remove services");
        // Keep the typed query distinct from the row the test taps.
        query("workshops library");
        await(() -> find("Library workshops") != null && find("Done") != null);
        click("Library workshops");
        click("Done");
        await(() -> a.myNtu.options().services.contains(MyNtuSites.find("ntu442")));
        click("Close");
        await(() -> a.dialog == null);
    }

    private void display() throws Exception {
        click("Profile");
        click("Dark mode");
        await(() -> !a.dark && !Appearance.dark(a) && a.sections.inProfile());
        click("Dark mode");
        await(() -> a.dark && Appearance.dark(a) && a.sections.inProfile());
        click("Calendar view");
        click("One week");
        await(() -> a.sections.inProfile() && a.sections.weeks() == 1);
        click("Calendar view");
        click("Two weeks");
        await(() -> a.sections.inProfile() && a.sections.weeks() == 2);
        click("Academic calendar");
        await(
                () ->
                        find("NTU Office of Academic Affairs") != null
                                && find("Refresh academic calendar") != null);
        click("Next month");
        click("Previous month");
        click("Close");
        await(() -> a.sections.inProfile());
        click("Google Calendar");
        require(ui(() -> find("Choose Google calendar") == null));
        click("Close");
        await(() -> a.sections.inProfile());
        click("Close");
        await(() -> a.dialog == null);
    }

    private static final class Fake extends GoogleStore {
        volatile int uploads, reads;
        volatile boolean allowed = true;
        volatile boolean empty;

        Fake(Context context) {
            super(context);
        }

        @Override
        boolean permission() {
            return allowed;
        }

        @Override
        List<Target> targets() {
            return empty
                    ? Collections.emptyList()
                    : Collections.singletonList(
                            new Target(15, "fixture@invalid.example", "private", "My test dates"));
        }

        @Override
        int publish(
                Target target,
                String prefix,
                Map<String, Entry> wanted,
                LocalDate today,
                BooleanSupplier live) {
            require(
                    live.getAsBoolean()
                            && target.calendar == 15
                            && prefix.startsWith("NTU One · ")
                            && !wanted.isEmpty());
            require(wanted.values().stream().allMatch(e -> e.title.startsWith("Due · ")));
            uploads++;
            return 0;
        }

        @Override
        Map<LocalDate, List<Entry>> read(
                Target target, String prefix, LocalDate first, int count, LocalDate today) {
            reads++;
            long time = midnight(today, false) + 3600000L;
            return Collections.singletonMap(
                    today,
                    Collections.singletonList(
                            new Entry("Off campus visit", time, time + 3600000L, false, "")));
        }
    }

    private void calendars() throws Exception {
        stage("synthetic Google picker, permission and sync state");
        Fake source = new Fake(a);
        ui(
                () -> {
                    Board sample = a.board;
                    a.workspace(false);
                    a.board = sample;
                    a.save();
                    a.google.pause();
                    a.google = new GoogleCalendar(a, source);
                    a.google.resume();
                    a.render(false);
                    return null;
                });
        click("Profile");
        click("Google Calendar");
        source.empty = true;
        click("Choose Google calendar");
        await(() -> find("Try again") != null);
        source.empty = false;
        click("Try again");
        click("My test dates");
        click("Planner events and classes");
        require(source.uploads == 0 && source.reads == 0);
        click("Connect and sync");
        await(
                () ->
                        source.uploads == 1
                                && source.reads == 1
                                && find("Sync now") != null
                                && find(a.main, "Off campus visit") != null);
        click("Sync now");
        await(() -> source.uploads == 2 && source.reads == 2);
        source.empty = true;
        click("Sync now");
        await(
                () ->
                        find(a.main, "Off campus visit") == null
                                && a.google.summary().startsWith("Sync paused"));
        source.empty = false;
        click("Sync now");
        await(() -> source.uploads == 3 && find(a.main, "Off campus visit") != null);
        source.allowed = false;
        ui(
                () -> {
                    a.google.resume();
                    return null;
                });
        await(
                () ->
                        find(a.main, "Off campus visit") == null
                                && a.google.summary().equals("Permission needed"));
        source.allowed = true;
        ui(
                () -> {
                    a.google.resume();
                    return null;
                });
        await(() -> find(a.main, "Off campus visit") != null);
        click("Close");
        await(() -> a.sections.inProfile());
        click("Close");
        click("Calendar");
        await(() -> find("Off campus visit") != null);
        click("Home");
        click("Profile");
        click("Google Calendar");
        click("Disconnect");
        await(() -> a.sections.inProfile());
        click("Close");
        await(
                () ->
                        a.dialog == null
                                && find("Off campus visit") == null
                                && !a.getSharedPreferences("google-calendar", 0)
                                        .contains("target"));
        require(
                a.board.list("events").stream()
                        .noneMatch(e -> Board.str(e, "title").equals("Off campus visit")));
    }

    @Override
    public void onStart() {
        Bundle result = new Bundle();
        int status = Activity.RESULT_CANCELED;
        try {
            Context context = getTargetContext();
            require(context.getPackageName().equals("app.ntucool.synccheck"));
            for (String permission :
                    new String[] {
                        Manifest.permission.INTERNET,
                        Manifest.permission.READ_CALENDAR,
                        Manifest.permission.WRITE_CALENDAR
                    }) require(context.checkSelfPermission(permission) != 0);
            context.getSharedPreferences("planner-v2", 0)
                    .edit()
                    .clear()
                    .putBoolean("demo", true)
                    .putBoolean("zh", false)
                    .commit();
            context.getSharedPreferences("google-calendar", 0).edit().clear().commit();
            context.getSharedPreferences("myntu-services", 0).edit().clear().commit();
            Appearance.setDark(context, true);
            stage("Open");
            a =
                    (StudentActivity)
                            startActivitySync(
                                    new Intent(context, StudentActivity.class)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            await(() -> a.hasWindowFocus() && find("Customize Home") != null);
            official();
            result.putString("Grade status", "PASS");
            home();
            result.putString("Home", "PASS");
            directory();
            result.putString("myNTU", "PASS");
            display();
            result.putString("Appearance and dates", "PASS");
            calendars();
            result.putString("Calendar opt-in", "PASS");
            status = Activity.RESULT_OK;
        } catch (Throwable failure) {
            result.putString(
                    "stream", stage + " · " + android.util.Log.getStackTraceString(failure));
        }
        finish(status, result);
    }
}
