package app.ntucool.companion;

import static app.ntucool.companion.GoogleDates.*;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract.Attendees;
import android.provider.CalendarContract.Calendars;
import android.provider.CalendarContract.Events;
import android.provider.CalendarContract.Instances;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Access ordinary Google calendars through Android's installed calendar provider and sync adapter.
 */
class GoogleStore {
    static final class Target {
        final long calendar;
        final String account, name, display;

        Target(long calendar, String account, String name, String display) {
            this.calendar = calendar;
            this.account = account;
            this.name = name;
            this.display = display;
        }

        String key() {
            return id(account + "\n" + name + "\n" + calendar);
        }
    }

    private final ContentResolver resolver;
    private final Context context;

    GoogleStore(Context context) {
        this.context = context.getApplicationContext();
        resolver = this.context.getContentResolver();
    }

    boolean permission() {
        return context.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) == 0
                && context.checkSelfPermission(android.Manifest.permission.WRITE_CALENDAR) == 0;
    }

    private Cursor query(Uri uri, String[] fields, String where, String... args)
            throws IOException {
        Cursor rows = resolver.query(uri, fields, where, args, null);
        if (rows == null) throw new IOException();
        return rows;
    }

    private static String value(Cursor rows, int i) {
        return rows.isNull(i) ? "" : rows.getString(i);
    }

    List<Target> targets() throws IOException {
        List<Target> choices = new ArrayList<>();
        try (Cursor rows =
                query(
                        Calendars.CONTENT_URI,
                        new String[] {
                            Calendars._ID,
                            Calendars.ACCOUNT_NAME,
                            Calendars.NAME,
                            Calendars.CALENDAR_DISPLAY_NAME
                        },
                        Calendars.ACCOUNT_TYPE
                                + "=? AND "
                                + Calendars.VISIBLE
                                + "=1 AND "
                                + Calendars.SYNC_EVENTS
                                + "=1 AND "
                                + Calendars.CALENDAR_ACCESS_LEVEL
                                + ">=? AND "
                                + Calendars.DELETED
                                + "=0",
                        "com.google",
                        String.valueOf(Calendars.CAL_ACCESS_EDITOR))) {
            while (rows.moveToNext()) {
                String account = value(rows, 1), name = value(rows, 2), display = value(rows, 3);
                if (account.isEmpty() || name.isEmpty()) continue;
                choices.add(
                        new Target(
                                rows.getLong(0),
                                account,
                                name,
                                display.isEmpty() ? name : display));
            }
        }
        return choices;
    }

    static ContentValues values(Entry item) {
        ContentValues values = new ContentValues();
        values.put(Events.TITLE, item.title);
        values.put(Events.DTSTART, item.start);
        values.put(Events.ALL_DAY, item.allDay ? 1 : 0);
        values.put(Events.EVENT_TIMEZONE, item.allDay ? "UTC" : ZONE);
        if (item.rule.isEmpty()) {
            values.put(Events.DTEND, item.end);
            values.putNull(Events.DURATION);
            values.putNull(Events.RRULE);
        } else {
            values.putNull(Events.DTEND);
            long span = item.end - item.start;
            values.put(
                    Events.DURATION,
                    item.allDay ? "P" + (span / DAY) + "D" : "PT" + (span / 1000) + "S");
            values.put(Events.RRULE, item.rule);
        }
        return values;
    }

    private static final class Copy {
        long row;
        String marker;
        Entry entry;
        boolean changed;
    }

    private Map<String, Copy> copies(Target target, String prefix) throws IOException {
        Map<String, Copy> existing = new HashMap<>();
        try (Cursor rows =
                query(
                        Events.CONTENT_URI,
                        new String[] {
                            Events._ID,
                            Events.DESCRIPTION,
                            Events.TITLE,
                            Events.DTSTART,
                            Events.DTEND,
                            Events.ALL_DAY,
                            Events.RRULE,
                            Events.DURATION,
                            Events.EVENT_LOCATION,
                            Events.STATUS,
                            Events.EXDATE,
                            Events.RDATE,
                            Events.ORIGINAL_ID
                        },
                        Events.CALENDAR_ID
                                + "=? AND "
                                + Events.DELETED
                                + "=0 AND "
                                + Events.DESCRIPTION
                                + " LIKE ?",
                        String.valueOf(target.calendar),
                        prefix + "%")) {
            while (rows.moveToNext()) {
                Copy copy = new Copy();
                copy.row = rows.getLong(0);
                copy.marker = value(rows, 1);
                if (!copy.marker.startsWith(prefix)) continue;
                String key = copy.marker.substring(prefix.length());
                if (!key.matches("[0-9a-f]{32}")) continue;
                long start = rows.getLong(3), end = rows.getLong(4);
                String duration = value(rows, 7);
                if (!duration.isEmpty())
                    try {
                        end = Math.addExact(start, Duration.parse(duration).toMillis());
                    } catch (RuntimeException invalid) {
                        copy.changed = true;
                    }
                copy.entry =
                        new Entry(value(rows, 2), start, end, rows.getInt(5) != 0, value(rows, 6));
                copy.changed |=
                        !value(rows, 8).isEmpty()
                                || rows.getInt(9) == Events.STATUS_CANCELED
                                || !value(rows, 10).isEmpty()
                                || !value(rows, 11).isEmpty()
                                || !rows.isNull(12)
                                || existing.containsKey(key);
                existing.put(key, copy);
            }
        }
        return existing;
    }

    private boolean hasGuestsOrExceptions(Target target, Copy copy) throws IOException {
        try (Cursor guests =
                query(
                        Attendees.CONTENT_URI,
                        new String[] {Attendees.ATTENDEE_EMAIL},
                        Attendees.EVENT_ID + "=?",
                        String.valueOf(copy.row))) {
            while (guests.moveToNext())
                if (!target.account.equalsIgnoreCase(value(guests, 0))) return true;
        }
        if (copy.entry.rule.isEmpty()) return false;
        try (Cursor exceptions =
                query(
                        Events.CONTENT_URI,
                        new String[] {Events._ID},
                        Events.CALENDAR_ID + "=? AND " + Events.ORIGINAL_ID + "=?",
                        String.valueOf(target.calendar),
                        String.valueOf(copy.row))) {
            return exceptions.moveToFirst();
        }
    }

    /** Journal provider IDs and the last published values, never the user's calendar contents. */
    int publish(
            Target target,
            String prefix,
            Map<String, Entry> wanted,
            LocalDate today,
            BooleanSupplier live)
            throws IOException {
        SharedPreferences journal =
                context.getSharedPreferences("calendar-" + id(prefix), Context.MODE_PRIVATE);
        Map<String, Copy> existing = copies(target, prefix);
        Set<String> keys = new HashSet<>(wanted.keySet());
        keys.addAll(existing.keySet());
        int conflicts = 0;
        for (String key : keys) {
            if (!live.getAsBoolean()) throw new IOException();
            Copy copy = existing.get(key);
            String previous = journal.getString(key, "");
            Entry item = wanted.get(key);
            String stamp = previous.substring(previous.indexOf(':') + 1);
            Action action = action(item, copy == null ? null : copy.entry, stamp, today);
            if (action == Action.KEEP) continue;
            if (action == Action.CONFLICT
                    || (copy != null
                            && (copy.changed
                                    || !previous.startsWith(copy.row + ":")
                                    || hasGuestsOrExceptions(target, copy)))) {
                conflicts++;
                continue;
            }
            if (!live.getAsBoolean()) throw new IOException();
            long row;
            if (action == Action.CREATE) {
                ContentValues insert = values(item);
                insert.put(Events.CALENDAR_ID, target.calendar);
                insert.put(Events.DESCRIPTION, prefix + key);
                Uri result = resolver.insert(Events.CONTENT_URI, insert);
                if (result == null) throw new IOException();
                row = ContentUris.parseId(result);
            } else {
                row = copy.row;
                // Recheck the exact calendar, row, marker, title and start in the write itself.
                String where =
                        Events._ID
                                + "=? AND "
                                + Events.CALENDAR_ID
                                + "=? AND "
                                + Events.DESCRIPTION
                                + "=? AND "
                                + Events.TITLE
                                + "=? AND "
                                + Events.DTSTART
                                + "=? AND "
                                + Events.DELETED
                                + "=0";
                String[] args = {
                    String.valueOf(row),
                    String.valueOf(target.calendar),
                    copy.marker,
                    copy.entry.title,
                    String.valueOf(copy.entry.start)
                };
                if (action == Action.REMOVE) {
                    if (resolver.delete(Events.CONTENT_URI, where, args) != 1)
                        throw new IOException();
                    journal.edit().remove(key).apply();
                    continue;
                }
                if (resolver.update(Events.CONTENT_URI, values(item), where, args) != 1)
                    throw new IOException();
            }
            journal.edit().putString(key, row + ":" + item.stamp()).apply();
        }
        return conflicts;
    }

    private void queryInstances(
            Target target, String prefix, LocalDate first, LocalDate until, List<Entry> items)
            throws IOException {
        Uri.Builder uri = Instances.CONTENT_URI.buildUpon();
        // The provider stores all-day midnight as UTC. Include both edges before intersecting
        // locally.
        ContentUris.appendId(uri, midnight(first, false));
        ContentUris.appendId(uri, midnight(until, true));
        try (Cursor rows =
                query(
                        uri.build(),
                        new String[] {
                            Instances.TITLE,
                            Instances.BEGIN,
                            Instances.END,
                            Instances.ALL_DAY,
                            Instances.DESCRIPTION,
                            Instances.STATUS,
                            Instances.SELF_ATTENDEE_STATUS
                        },
                        Instances.CALENDAR_ID + "=?",
                        String.valueOf(target.calendar))) {
            while (rows.moveToNext()) {
                if (value(rows, 4).startsWith(prefix)
                        || rows.getInt(5) == Events.STATUS_CANCELED
                        || rows.getInt(6) == Attendees.ATTENDEE_STATUS_DECLINED) continue;
                items.add(
                        new Entry(
                                value(rows, 0),
                                rows.getLong(1),
                                rows.getLong(2),
                                rows.getInt(3) != 0,
                                ""));
            }
        }
    }

    Map<LocalDate, List<Entry>> read(
            Target target, String prefix, LocalDate first, int count, LocalDate today)
            throws IOException {
        List<Entry> items = new ArrayList<>();
        LocalDate until = first.plusDays(count);
        queryInstances(target, prefix, first, until, items);
        Map<LocalDate, List<Entry>> result = incoming(items, first, count, today);
        if (today.isBefore(first) || !today.isBefore(until)) {
            items.clear();
            queryInstances(target, prefix, today, today.plusDays(1), items);
            result.remove(today);
            result.putAll(incoming(items, today, 1, today));
        }
        return result;
    }
}
