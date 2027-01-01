package app.ntucool.companion;

import static app.ntucool.companion.GoogleDates.*;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.CalendarContract;
import android.provider.CalendarContract.Calendars;
import android.provider.CalendarContract.Events;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Emulator-only fixture. Every write is confined to a new, non-synced LOCAL calendar. */
public final class CalendarProviderTest extends Instrumentation {
    private ContentResolver resolver;
    private GoogleStore store;
    private GoogleStore.Target target;
    private final String account = "test-" + UUID.randomUUID() + "@invalid.example";
    private final String prefix = "NTU One · " + UUID.randomUUID() + "/";
    private final LocalDate day = LocalDate.now(Board.TAIPEI);
    private String stage;

    private Uri local(Uri uri) {
        return uri.buildUpon()
                .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
                .appendQueryParameter(Calendars.ACCOUNT_NAME, account)
                .appendQueryParameter(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
                .build();
    }

    private static void require(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    @Override
    public void onCreate(Bundle input) {
        super.onCreate(input);
        start();
    }

    @Override
    public void onStart() {
        Bundle result = new Bundle();
        int status = Activity.RESULT_CANCELED;
        try {
            stage = "create temporary calendar";
            Context context = getTargetContext();
            require("app.ntucool.calcheck".equals(context.getPackageName()));
            resolver = context.getContentResolver();
            store = new GoogleStore(context);
            require(store.permission());
            ContentValues c = new ContentValues();
            c.put(Calendars.ACCOUNT_NAME, account);
            c.put(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL);
            c.put(Calendars.NAME, account);
            c.put(Calendars.CALENDAR_DISPLAY_NAME, "Temporary local tests");
            c.put(Calendars.CALENDAR_COLOR, 0xff2266aa);
            c.put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_OWNER);
            c.put(Calendars.OWNER_ACCOUNT, account);
            c.put(Calendars.CALENDAR_TIME_ZONE, ZONE);
            c.put(Calendars.VISIBLE, 1);
            c.put(Calendars.SYNC_EVENTS, 1);
            Uri uri = resolver.insert(local(Calendars.CONTENT_URI), c);
            require(uri != null);
            try {
                target =
                        new GoogleStore.Target(
                                ContentUris.parseId(uri), account, account, "Temporary calendar");
                stage = "filter non-Google calendars";
                for (GoogleStore.Target listed : store.targets())
                    require(listed.calendar != target.calendar);
                exercise();
            } finally {
                require(resolver.delete(local(uri), null, null) == 1);
            }
            result.putString(
                    "stream",
                    "Passed Android CalendarContract isolation, create, read, update, recurrence,"
                        + " deduplication, external edits, deletion and cleanup.");
            status = Activity.RESULT_OK;
        } catch (Throwable failure) {
            result.putString(
                    "stream", stage + " · " + android.util.Log.getStackTraceString(failure));
        }
        finish(status, result);
    }

    private int count() {
        try (Cursor rows =
                resolver.query(
                        Events.CONTENT_URI,
                        new String[] {Events._ID},
                        Events.CALENDAR_ID + "=? AND " + Events.DELETED + "=0",
                        new String[] {String.valueOf(target.calendar)},
                        null)) {
            return rows.getCount();
        }
    }

    private void exercise() throws Exception {
        long begin = midnight(day, false) + 8 * 3600000L;
        Entry appointment = new Entry("Private in Google", begin, begin + 3600000L, false, "");
        ContentValues fields = GoogleStore.values(appointment);
        fields.put(Events.CALENDAR_ID, target.calendar);
        require(resolver.insert(Events.CONTENT_URI, fields) != null);
        Map<String, Entry> out = new LinkedHashMap<>();
        String one = id("task"), two = id("event"), three = id("class");
        out.put(one, new Entry("First task", begin, begin + 900000, false, ""));
        out.put(
                two,
                new Entry(
                        "Holiday", midnight(day, true), midnight(day.plusDays(2), true), true, ""));
        out.put(
                three,
                new Entry("Morning class", begin, begin + 1800000, false, "FREQ=WEEKLY;COUNT=4"));
        stage = "publish";
        require(store.publish(target, prefix, out, day, () -> true) == 0 && count() == 4);
        stage = "repeat";
        require(store.publish(target, prefix, out, day, () -> true) == 0 && count() == 4);
        stage = "read incoming and omit own copies";
        Map<LocalDate, List<Entry>> incoming = store.read(target, prefix, day, 14, day);
        require(
                incoming.size() == 1
                        && incoming.get(day).size() == 1
                        && incoming.get(day).contains(appointment));
        stage = "all-day and recurring instances";
        Map<LocalDate, List<Entry>> all = store.read(target, "other prefix", day, 14, day);
        require(
                all.get(day).size() == 4
                        && all.get(day.plusDays(1)).size() == 1
                        && all.get(day.plusWeeks(1)).size() == 1);
        stage = "change source title, deadline, recurrence";
        out.put(one, new Entry("Renamed", begin + 900000L, begin + 1800000L, false, ""));
        out.put(
                three,
                new Entry(
                        "New class time",
                        begin + 60000,
                        begin + 1920000,
                        false,
                        "FREQ=WEEKLY;COUNT=5"));
        require(store.publish(target, prefix, out, day, () -> true) == 0 && count() == 4);
        require(store.read(target, "other prefix", day, 14, day).get(day).contains(out.get(one)));
        stage = "respect external edits";
        ContentValues edit = new ContentValues();
        edit.put(Events.TITLE, "Edited in Google");
        require(
                resolver.update(
                                Events.CONTENT_URI,
                                edit,
                                Events.CALENDAR_ID + "=? AND " + Events.DESCRIPTION + "=?",
                                new String[] {String.valueOf(target.calendar), prefix + one})
                        == 1);
        require(store.publish(target, prefix, out, day, () -> true) == 1);
        stage = "remove own future copies only";
        require(
                store.publish(target, prefix, new HashMap<>(), day, () -> true) == 1
                        && count() == 2);
        require(store.read(target, prefix, day, 14, day).get(day).contains(appointment));
    }
}
