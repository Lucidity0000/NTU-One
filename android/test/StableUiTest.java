package app.ntucool.companion;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.RemoteViews;

import java.io.File;
import java.io.FileOutputStream;
import java.time.LocalDate;

/** Runs without network, students, shared calendars or launcher permissions. */
public final class StableUiTest extends NativeUiTest<StudentActivity> {
    void swipe(boolean left, boolean vertical) throws Exception {
        ui(
                () -> {
                    View target = a.scroll;
                    int width = target.getWidth(), height = target.getHeight();
                    long start = SystemClock.uptimeMillis();
                    require(width > 0 && height > 0);
                    for (int i = 0; i <= 5; i++) {
                        int action =
                                i == 0
                                        ? MotionEvent.ACTION_DOWN
                                        : i == 5 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE;
                        float delta = width * (.70f - i * .085f);
                        float x = vertical ? width * .50f : left ? delta : width - delta;
                        float y = vertical ? height * (.72f - i * .082f) : height * .24f;
                        MotionEvent e = MotionEvent.obtain(start, start + i * 35, action, x, y, 0);
                        target.dispatchTouchEvent(e);
                        e.recycle();
                    }
                    return null;
                });
        waitForIdleSync();
    }

    private void home() throws Exception {
        click("Customize Home");
        click("Show more rows for New mail");
        click("Show fewer rows for To-do list");
        click("Save layout");
        await(
                () ->
                        a.dialog == null
                                && a.homeSettings.read().mailRows == 4
                                && a.homeSettings.read().taskRows == 4);
        click("Customize Home");
        click("Reset defaults");
        click("Save layout");
        await(
                () ->
                        a.dialog == null
                                && a.homeSettings.read().mailRows == 3
                                && a.homeSettings.read().taskRows == 5);
        stage("vertical drag stays on Home");
        swipe(false, true);
        require(ui(() -> a.page.equals(StudentActivity.HOME)));
        ui(
                () -> {
                    a.scroll.scrollTo(0, 0);
                    return null;
                });
        stage("horizontal swipe to Courses");
        swipe(true, false);
        await(() -> a.page.equals(StudentActivity.COURSES));
        stage("swipe back");
        swipe(false, false);
        await(() -> a.page.equals(StudentActivity.HOME));
    }

    private void course() throws Exception {
        int before =
                ui(
                        () -> {
                            Board.put(a.board.find("courses", "ds"), "code", "115-1 CSIE1212");
                            a.course("ds");
                            return a.board.size("events");
                        });
        await(() -> find("Dates") != null && a.scroll.isLaidOut());
        stage("swipe through course tabs");
        swipe(true, false);
        await(() -> a.filter.equals(StudentActivity.NEWS));
        click("Dates");
        await(() -> find("Import class dates") != null && find("Deadlines") != null);
        require(ui(() -> a.board.size("events") == before));
        click("Import class dates");
        click("Check dates");
        click("Cancel");
        require(ui(() -> a.board.size("events") == before));
        click("Import class dates");
        click("Check dates");
        click("Import 15 events");
        await(() -> a.dialog == null && a.board.size("events") == before + 15);
        click("Import class dates");
        click("Check dates");
        require(ui(() -> a.board.size("events") == before + 15 && find("Check dates") != null));
        click("Cancel");
    }

    private void map() throws Exception {
        stage("cached bilingual campus directory");
        String json =
                "{type:'FeatureCollection',features:[{properties:{name_ch:'新生教學館',name_en:'Xinsheng"
                    + " Lecture Building'},"
                    + "geometry:{type:'MultiPolygon',coordinates:[[[[121.53,25.02],[121.54,25.02],[121.54,25.01],[121.53,25.01]]]]}}]}";
        try (FileOutputStream out =
                new FileOutputStream(new File(a.getCacheDir(), "ntu-map-buildings"))) {
            out.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        click("Find on campus map 新505  新生教學館");
        await(() -> find("Clear selection") != null);
        click("Zoom in");
        click("Zoom out");
        click("Medicine");
        click("Main");
        click("Clear search");
        await(() -> find("Xinsheng Lecture Building") != null);
        click("Xinsheng Lecture Building");
        click("Close");
        await(() -> a.dialog == null && a.page.equals(StudentActivity.SINGLE));
    }

    // Measuring a TextView alone can miss text scrolled outside the cell by
    // single-line layout. Render one unselected cell and check the glyphs.
    private static void checkInk(View cell) {
        Bitmap bitmap =
                Bitmap.createBitmap(cell.getWidth(), cell.getHeight(), Bitmap.Config.ARGB_8888);
        cell.draw(new Canvas(bitmap));
        int ink = 0;
        for (int y = 0; y < bitmap.getHeight(); y++)
            for (int x = 0; x < bitmap.getWidth(); x++)
                if ((bitmap.getPixel(x, y) >>> 24) > 100) ink++;
        require(ink > 3 && ink < bitmap.getWidth() * bitmap.getHeight() / 2);
    }

    private void widget() throws Exception {
        click("Profile");
        click("Home screen widget");
        await(() -> find("Add calendar widget") != null);
        stage("first calendar tap after pinning with widget setup still open");
        LocalDate date = LocalDate.of(2027, 5, 3);
        ui(
                () -> {
                    for (int span : new int[] {1, 2, 0}) {
                        TaskCalendar data =
                                new TaskCalendar(a.board, date, span, "", date.atStartOfDay());
                        RemoteViews views =
                                CalendarWidget.view(
                                        a,
                                        7,
                                        false,
                                        data,
                                        a.academicCalendar.data(),
                                        date,
                                        date,
                                        span,
                                        span == 0 ? 230 : 172);
                        View widget = views.apply(a, new FrameLayout(a));
                        int width = a.dp(330), height = a.dp(span == 0 ? 230 : 172);
                        widget.measure(
                                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
                        widget.layout(0, 0, width, height);
                        ViewGroup grid = widget.findViewById(R.id.cal_grid);
                        require(grid.getChildCount() == data.weeks);
                        ViewGroup first = (ViewGroup) grid.getChildAt(0);
                        require(
                                first.getChildCount() == 7
                                        && first.getChildAt(0).getWidth() > 0
                                        && first.getChildAt(0).getHeight() > 0
                                        && first.getChildAt(6).getWidth() > 0);
                        checkInk(first.getChildAt(1));
                        checkInk(widget.findViewById(R.id.cal_today));
                        if (span == 2) require(first.getChildAt(1).performClick());
                    }
                    return null;
                });
        await(
                () ->
                        a.page.equals(StudentActivity.TASKS)
                                && a.selected.equals(date.plusDays(1))
                                && a.sections.daySelected
                                && a.dialog == null);
    }

    @Override
    public void onStart() {
        Bundle result = new Bundle();
        int status = Activity.RESULT_CANCELED;
        try {
            Context c = getTargetContext();
            require(c.getPackageName().equals("app.ntucool.synccheck"));
            require(c.checkSelfPermission(android.Manifest.permission.INTERNET) != 0);
            c.getSharedPreferences("planner-v2", 0)
                    .edit()
                    .clear()
                    .putBoolean("demo", true)
                    .putBoolean("zh", false)
                    .commit();
            c.getSharedPreferences("google-calendar", 0).edit().clear().commit();
            Appearance.setDark(c, true);
            stage("Home");
            a =
                    (StudentActivity)
                            startActivitySync(
                                    new Intent(c, StudentActivity.class)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            await(() -> a.hasWindowFocus() && find("Customize Home") != null);
            home();
            result.putString("Home limits and swipe", "PASS");
            course();
            result.putString("Dates and confirmation", "PASS");
            map();
            result.putString("Map", "PASS");
            widget();
            result.putString("Widget", "PASS");
            status = Activity.RESULT_OK;
        } catch (Throwable e) {
            result.putString("stream", stage + " · " + android.util.Log.getStackTraceString(e));
        }
        finish(status, result);
    }
}
