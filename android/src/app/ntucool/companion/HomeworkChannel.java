package app.ntucool.companion;

import android.content.ContentProviderClient;
import android.content.Context;
import android.os.Binder;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.Process;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructTimeval;
import android.webkit.CookieManager;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.concurrent.CancellationException;

/**
 * A single, non-retrying assignment request across the app's private provider. The planner receives
 * native display fields, never session headers or file URLs. A socket carries progress and the
 * receipt outside Binder's size limit. No draft is written to a named file.
 */
final class HomeworkChannel {
    static final String METHOD = "assignment";
    private static final int UPDATE = 0,
            SIGN_IN = -1,
            WRONG_OWNER = -2,
            CHANGED = -3,
            UNSUPPORTED = -4,
            DENIED = -5,
            BUSY = -6,
            UNCLEAR = -7,
            FAILED = -8;
    private volatile ParcelFileDescriptor active;
    private volatile boolean stopped;

    void cancel() {
        stopped = true;
        ParcelFileDescriptor channel = active;
        if (channel == null) return;
        try {
            Os.shutdown(channel.getFileDescriptor(), OsConstants.SHUT_RDWR);
        } catch (Exception alreadyClosed) {
            // The worker owns the descriptor and may have already read the result.
        }
    }

    Homework.Page request(
            Context context,
            String owner,
            String course,
            String id,
            boolean zh,
            Homework.Page reviewed,
            Homework.Draft draft,
            CourseTransfer.Progress progress)
            throws Exception {
        Bundle args = new Bundle();
        args.putString("owner", owner);
        args.putString("course", course);
        args.putString("id", id);
        args.putBoolean("zh", zh);
        ArrayList<ParcelFileDescriptor> copies = new ArrayList<>();
        try (ContentProviderClient client =
                context.getContentResolver().acquireContentProviderClient(CoolProvider.ACTIVE)) {
            if (client == null) throw new IOException();
            if (draft != null) {
                String checks = HomeworkData.encode(reviewed, true);
                if (checks.length() > 80000 || !draft.valid(reviewed)) throw new Homework.Invalid();
                args.putString("reviewed", checks);
                args.putString("mode", draft.mode.name());
                args.putString("answer", draft.answer);
                for (WorkFile file : draft.files) {
                    int i = copies.size();
                    args.putString("name" + i, file.name);
                    args.putString("type" + i, file.mime);
                    args.putInt("size" + i, file.size);
                    copies.add(ParcelFileDescriptor.dup(file.descriptor()));
                }
                args.putParcelableArrayList("files", copies);
            }
            ParcelFileDescriptor[] ends = ParcelFileDescriptor.createSocketPair();
            try (ParcelFileDescriptor local = ends[0]) {
                active = local;
                try (ParcelFileDescriptor remote = ends[1]) {
                    if (stopped) throw new IOException();
                    args.putParcelable("channel", remote);
                    // ContentProviderClient.call is deliberately issued once, even on binder death.
                    if (client.call(METHOD, null, args) == null) throw new IOException();
                }
                DataInputStream input =
                        new DataInputStream(new FileInputStream(local.getFileDescriptor()));
                DataOutputStream reply =
                        new DataOutputStream(new FileOutputStream(local.getFileDescriptor()));
                while (!stopped) {
                    int message = input.readInt();
                    switch (message) {
                        case UPDATE:
                            int count = input.readInt();
                            long total = input.readLong();
                            progress.update(count, total);
                            if (total == -1 && !stopped) reply.writeByte(1);
                            break;
                        case SIGN_IN:
                            throw new CoolApi.SignIn();
                        case WRONG_OWNER:
                            throw new CoolApi.AccountChanged();
                        case CHANGED:
                            throw new Homework.Changed();
                        case UNSUPPORTED:
                            throw new CourseTransfer.Unsupported();
                        case DENIED:
                            throw new CoolApi.Denied();
                        case BUSY:
                            throw new CoolApi.Busy();
                        case UNCLEAR:
                            throw new Homework.Unconfirmed(new IOException());
                        default:
                            if (message < 1 || message > Board.MAX_BYTES) throw new IOException();
                            byte[] body = new byte[message];
                            input.readFully(body);
                            Homework.Page page =
                                    HomeworkData.decode(
                                            new String(body, StandardCharsets.UTF_8), false);
                            if (!id.equals(page.id)
                                    || !course.equals(page.course)
                                    || !owner.equals(page.owner))
                                throw new CoolApi.AccountChanged();
                            return page;
                    }
                }
                throw new IOException();
            }
        } finally {
            active = null;
            for (ParcelFileDescriptor file : copies) close(file);
        }
    }

    private static void close(ParcelFileDescriptor descriptor) {
        try {
            descriptor.close();
        } catch (IOException ignored) {
        }
    }

    // Fixtures can use a provider in the same process. Binder only duplicates remote descriptors.
    private static ParcelFileDescriptor owned(ParcelFileDescriptor descriptor) throws IOException {
        if (descriptor == null) throw new IOException();
        return Binder.getCallingPid() == Process.myPid() ? descriptor.dup() : descriptor;
    }

    @SuppressWarnings("deprecation")
    static Bundle accept(Bundle args) {
        if (args == null || Binder.getCallingUid() != Process.myUid()) return null;
        ArrayList<ParcelFileDescriptor> received = new ArrayList<>();
        try {
            ParcelFileDescriptor channel = owned(args.getParcelable("channel"));
            received.add(channel);
            ArrayList<ParcelFileDescriptor> input = args.getParcelableArrayList("files");
            if (input != null) for (ParcelFileDescriptor file : input) received.add(owned(file));
            if (received.size() > WorkFile.MAX_FILES + 1) throw new IOException();
            new Thread(
                            () -> {
                                ArrayList<WorkFile> files = new ArrayList<>();
                                try {
                                    DataOutputStream out =
                                            new DataOutputStream(
                                                    new FileOutputStream(
                                                            channel.getFileDescriptor()));
                                    try {
                                        for (int i = 0; i < received.size() - 1; i++)
                                            files.add(
                                                    new WorkFile(
                                                            args.getString("name" + i),
                                                            args.getString("type" + i),
                                                            args.getInt("size" + i),
                                                            new ParcelFileDescriptor
                                                                    .AutoCloseInputStream(
                                                                    received.get(i + 1))));
                                        run(args, channel, out, files);
                                    } catch (Exception | LinkageError problem) {
                                        out.writeInt(error(problem));
                                    }
                                } catch (IOException disconnected) {
                                    // A collapsed dropdown cannot authorize a new submission.
                                } finally {
                                    for (WorkFile file : files) file.close();
                                    for (ParcelFileDescriptor file : received) close(file);
                                }
                            },
                            "campus-assignment")
                    .start();
            return Bundle.EMPTY;
        } catch (Exception bad) {
            for (ParcelFileDescriptor file : received) close(file);
            return null;
        }
    }

    private static int error(Throwable problem) {
        if (problem instanceof CoolApi.SignIn) return SIGN_IN;
        if (problem instanceof CoolApi.AccountChanged) return WRONG_OWNER;
        if (problem instanceof Homework.Changed) return CHANGED;
        if (problem instanceof CourseTransfer.Unsupported) return UNSUPPORTED;
        if (problem instanceof CoolApi.Denied) return DENIED;
        if (problem instanceof CoolApi.Busy) return BUSY;
        if (problem instanceof Homework.Unconfirmed) return UNCLEAR;
        return FAILED;
    }

    private static void run(
            Bundle args,
            ParcelFileDescriptor channel,
            DataOutputStream out,
            ArrayList<WorkFile> files)
            throws Exception {
        String owner = args.getString("owner"),
                course = args.getString("course"),
                id = args.getString("id");
        boolean sending = args.containsKey("mode");
        CourseTransfer transfer =
                new CourseTransfer(CookieManager.getInstance()::getCookie, sending);
        Homework api =
                new Homework(
                        course,
                        owner,
                        id,
                        args.getBoolean("zh"),
                        new HomeworkHttp(transfer, course, id));
        Homework.Page page;
        if (!sending) page = api.load();
        else {
            Homework.Page reviewed = HomeworkData.decode(args.getString("reviewed"), true);
            Homework.Draft draft =
                    new Homework.Draft(
                            Homework.Mode.valueOf(args.getString("mode")),
                            files,
                            args.getString("answer"));
            DataInputStream ack =
                    new DataInputStream(new FileInputStream(channel.getFileDescriptor()));
            Os.setsockoptTimeval(
                    channel.getFileDescriptor(),
                    OsConstants.SOL_SOCKET,
                    OsConstants.SO_RCVTIMEO,
                    StructTimeval.fromMillis(15000));
            page =
                    api.submit(
                            reviewed,
                            draft,
                            (count, total) -> {
                                try {
                                    out.writeInt(UPDATE);
                                    out.writeInt(count);
                                    out.writeLong(total);
                                    // Only the foreground Job can win the cancel/submit race. If it
                                    // has gone
                                    // away, the final HTTP request must never start.
                                    if (total == -1 && ack.read() != 1) throw new IOException();
                                } catch (IOException disconnected) {
                                    transfer.cancel();
                                    throw new CancellationException();
                                }
                            });
        }
        transfer.check();
        byte[] data = HomeworkData.encode(page, false).getBytes(StandardCharsets.UTF_8);
        if (data.length > Board.MAX_BYTES) throw new CoolApi.TooLarge();
        out.writeInt(data.length);
        out.write(data);
    }
}
