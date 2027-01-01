package app.ntucool.companion;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.Objects;

/** A manual widget refresh may reuse an existing session. Never launch a site or submit work. */
public final class WidgetRefresh extends JobService {
    private static final int JOB = 0x4e5455;
    private static WeakReference<StudentActivity> current = new WeakReference<>(null);
    private static volatile boolean refreshing;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Thread worker;

    static void attach(StudentActivity activity) {
        current = new WeakReference<>(activity);
    }

    static void detach(StudentActivity activity) {
        if (current.get() == activity) current.clear();
    }

    static boolean running() {
        return refreshing;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("planner-v2", MODE_PRIVATE);
    }

    private static boolean connected(SharedPreferences prefs) {
        return prefs.getBoolean("connected", false)
                && !prefs.getBoolean("demo", false)
                && prefs.contains(CoolSync.SCHOOL)
                && CoolApi.validId(prefs.getString("coolOwner", ""));
    }

    private static void notify(Context c, String en, String tw) {
        Toast.makeText(
                        c,
                        prefs(c).getBoolean(
                                                "zh",
                                                "zh"
                                                        .equals(
                                                                java.util.Locale.getDefault()
                                                                        .getLanguage()))
                                ? tw
                                : en,
                        Toast.LENGTH_SHORT)
                .show();
    }

    static void request(Context context) {
        if (!connected(prefs(context))) {
            notify(context, "To-do list refreshed", "已更新待辦清單");
            return;
        }
        try {
            JobScheduler scheduler = context.getSystemService(JobScheduler.class);
            if (scheduler != null
                    && (scheduler.getPendingJob(JOB) != null
                            || scheduler.schedule(
                                            new JobInfo.Builder(
                                                            JOB,
                                                            new ComponentName(
                                                                    context, WidgetRefresh.class))
                                                    .setOverrideDeadline(0)
                                                    .build())
                                    == JobScheduler.RESULT_SUCCESS)) return;
        } catch (RuntimeException unavailable) {
            /* Local data still refreshes. */
        }
        notify(context, "Showing saved to-dos. Open NTU One to sync.", "顯示已儲存的待辦。請開啟 NTU One 同步。");
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        SharedPreferences prefs = prefs(this);
        if (worker != null || !connected(prefs)) return false;
        String owner = prefs.getString("coolOwner", "");
        String original = prefs.getString(CoolSync.SCHOOL, null);
        refreshing = true;
        NextWidget.changed(this);
        worker =
                new Thread(
                        () -> {
                            Thread job = Thread.currentThread();
                            try (InputStream input =
                                    getContentResolver()
                                            .openInputStream(CoolProvider.active(owner))) {
                                JSONObject response =
                                        new JSONObject(Board.text(input, CoolApi.LIMIT));
                                if (response.has("error")
                                        || !owner.equals(response.optString("account"))) {
                                    main.post(
                                            () ->
                                                    finishRefresh(
                                                            params,
                                                            job,
                                                            "signin"
                                                                            .equals(
                                                                                    response
                                                                                            .optString(
                                                                                                    "error"))
                                                                    ? 2
                                                                    : 0));
                                    return;
                                }
                                Board next = Board.read(original, false);
                                CoolRecords.merge(next, response);
                                String merged = next.json(false);
                                main.post(
                                        () -> {
                                            if (worker != job) return;
                                            StudentActivity app = current.get();
                                            // Serialize with planner edits on the UI thread. Never
                                            // replace a newer
                                            // board, switch accounts or invalidate an editor while
                                            // the app is paused.
                                            if (!connected(prefs)
                                                    || !owner.equals(
                                                            prefs.getString("coolOwner", ""))
                                                    || !Objects.equals(
                                                            original,
                                                            prefs.getString(CoolSync.SCHOOL, null))
                                                    || app != null
                                                            && (!app.connected
                                                                    || app.localReadError
                                                                    || app.dialog != null
                                                                    || app.homework != null
                                                                    || app.sync.busy()
                                                                    || app.hasWindowFocus())) {
                                                finishRefresh(params, job, 0);
                                                return;
                                            }
                                            prefs.edit()
                                                    .putString(CoolSync.SCHOOL, merged)
                                                    .putLong(
                                                            "coolFreshAt",
                                                            System.currentTimeMillis())
                                                    .putBoolean(
                                                            "coolPartial",
                                                            response.optBoolean("partial"))
                                                    .putString(
                                                            "coolWhen", Board.minute(Board.now()))
                                                    .remove("coolNeedsLogin")
                                                    .apply();
                                            if (app != null
                                                    && !app.isFinishing()
                                                    && !app.isDestroyed()) {
                                                app.board = next;
                                                app.render(true);
                                            }
                                            finishRefresh(
                                                    params,
                                                    job,
                                                    response.optBoolean("partial") ? 3 : 1);
                                        });
                            } catch (Exception failed) {
                                main.post(() -> finishRefresh(params, job, 0));
                            }
                        },
                        "widget-refresh");
        worker.start();
        return true;
    }

    private void finishRefresh(JobParameters params, Thread job, int result) {
        if (worker != job) return;
        worker = null;
        refreshing = false;
        NextWidget.changed(this);
        if (result == 1) notify(this, "To-dos refreshed from COOL", "已從 COOL 更新待辦");
        else if (result == 2)
            notify(this, "Sign in to COOL in NTU One to refresh.", "請在 NTU One 登入 COOL 以更新。");
        else if (result == 3) notify(this, "Some courses could not be refreshed.", "部分課程無法更新。");
        else notify(this, "Showing saved to-dos. Try again later.", "顯示已儲存的待辦，請稍後重試。");
        jobFinished(params, false);
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        if (worker != null) worker.interrupt();
        worker = null;
        refreshing = false;
        NextWidget.changed(this);
        return false;
    }
}
