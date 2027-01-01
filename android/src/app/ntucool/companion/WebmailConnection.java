package app.ntucool.companion;

import static app.ntucool.companion.WebmailSnapshot.*;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.ParcelFileDescriptor;
import android.os.Process;
import android.os.RemoteException;

import java.io.IOException;

/** One foreground Mail request. The client deadline includes binding and cold renderer startup. */
final class WebmailConnection implements ServiceConnection {
    interface Listener {
        void result(int code, Bundle data, MailClient.Attachment file);
    }

    private final Context context;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Bundle request;
    private final Runnable deadline = () -> deliver(TIMEOUT, null, null);
    private final Runnable startupDeadline = () -> deliver(TIMEOUT, null, null);
    private final Runnable bindingDeadline = () -> deliver(UNAVAILABLE, null, null);
    private Listener listener;
    private Messenger service;
    private ParcelFileDescriptor reading;
    private boolean bound;

    WebmailConnection(Context context, Bundle request, Listener listener) {
        this.context = context;
        this.request = request;
        this.listener = listener;
    }

    void start() {
        boolean folders = request.getString("mailUid", "").isEmpty();
        ui.postDelayed(bindingDeadline, 10000);
        ui.postDelayed(deadline, folders || request.containsKey("mailPart") ? 65000 : 30000);
        try {
            bound =
                    context.bindService(
                            new Intent(context, WebmailService.class),
                            this,
                            Context.BIND_AUTO_CREATE);
        } catch (RuntimeException ignored) {
            bound = false;
        }
        if (!bound) deliver(UNAVAILABLE, null, null);
    }

    @Override
    public void onServiceConnected(ComponentName name, IBinder binder) {
        if (!bound || listener == null || service != null) return;
        ui.removeCallbacks(bindingDeadline);
        // WebView construction is synchronous on the other process's main thread.
        // Its own page timeout cannot recover a hung renderer startup.
        ui.postDelayed(startupDeadline, 20000);
        service = new Messenger(binder);
        try {
            Message read = Message.obtain(null, WebmailService.READ);
            // Only framework parcelables cross processes. A ResultReceiver subclass
            // in a Messenger payload cannot be loaded by older Android system loaders.
            read.replyTo =
                    new Messenger(
                            new Handler(
                                    Looper.getMainLooper(),
                                    reply -> {
                                        if (reply.sendingUid != Process.myUid()) return true;
                                        if (reply.what == WebmailService.READY)
                                            ui.removeCallbacks(startupDeadline);
                                        else if (reply.what == FILE) receiveFile(reply.getData());
                                        else deliver(reply.what, reply.peekData(), null);
                                        return true;
                                    }));
            read.setData(request);
            service.send(read);
        } catch (RemoteException | RuntimeException interrupted) {
            deliver(UNAVAILABLE, null, null);
        }
    }

    private void deliver(int code, Bundle data, MailClient.Attachment file) {
        if (listener != null) listener.result(code, data, file);
    }

    private void receiveFile(Bundle data) {
        ParcelFileDescriptor pipe = WebmailPipe.descriptor(data);
        String name = request.getString("mailName");
        if (listener == null || reading != null || pipe == null || name == null) {
            closePipe(pipe);
            deliver(DENIED, null, null);
            return;
        }
        reading = pipe;
        new Thread(
                        () -> {
                            MailClient.Attachment file = WebmailPipe.read(pipe, data, name);
                            ui.post(
                                    () -> {
                                        if (reading != pipe) return;
                                        reading = null;
                                        deliver(file != null ? COMPLETE : DENIED, null, file);
                                    });
                        },
                        "Webmail attachment")
                .start();
    }

    private static void closePipe(ParcelFileDescriptor pipe) {
        if (pipe != null)
            try {
                pipe.close();
            } catch (IOException ignored) {
            }
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {
        // The remote process died, distinct from a failed HTTP request.
        deliver(ENGINE, null, null);
    }

    @Override
    public void onBindingDied(ComponentName name) {
        deliver(UNAVAILABLE, null, null);
    }

    @Override
    public void onNullBinding(ComponentName name) {
        deliver(UNAVAILABLE, null, null);
    }

    void close() {
        listener = null;
        ui.removeCallbacks(deadline);
        ui.removeCallbacks(bindingDeadline);
        ui.removeCallbacks(startupDeadline);
        closePipe(reading);
        reading = null;
        if (service != null) {
            Message cancel = Message.obtain(null, WebmailService.STOP);
            cancel.getData().putString("mailChallenge", request.getString("mailChallenge"));
            try {
                service.send(cancel);
            } catch (RemoteException | RuntimeException ignored) {
                // The remote process has already stopped.
            }
            service = null;
        }
        if (bound) {
            bound = false;
            context.unbindService(this);
        }
    }
}
