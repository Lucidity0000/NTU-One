package app.ntucool.companion;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;

/** One on-demand page lookup. Its lifetime is independent of an active text search. */
final class PdfLinks implements ServiceConnection {
    private final Design a;
    private final MailLinks links;
    private final Design.Overlay dialog;
    private final LinearLayout content;
    private final ParcelFileDescriptor file;
    private final int page, count;
    private final Handler ui = new Handler(Looper.getMainLooper(), this::receive);
    private final Messenger reply = new Messenger(ui);
    private Messenger service;
    private boolean bound, finished;

    PdfLinks(
            Design activity,
            PdfPreview viewer,
            MailLinks links,
            ParcelFileDescriptor file,
            int page,
            int count) {
        a = activity;
        this.links = links;
        this.file = file;
        this.page = page;
        this.count = count;
        dialog =
                a
                .new Overlay(
                        viewer, a.zh ? "第 " + (page + 1) + " 頁的連結" : "Links on page " + (page + 1));
        content = dialog.content;
        dialog.onDismiss = this::release;
        a.add(content, a.note(a.t("Finding links…", "正在尋找連結…")));
    }

    Design.Overlay show() {
        ui.postDelayed(this::failed, 60000);
        try {
            bound =
                    file != null
                            && a.bindService(
                                    new Intent(a, PdfSearchService.class),
                                    this,
                                    Context.BIND_AUTO_CREATE);
            if (!bound) failed();
        } catch (RuntimeException unavailable) {
            failed();
        }
        return dialog;
    }

    @Override
    public void onServiceConnected(ComponentName name, IBinder binder) {
        if (!bound) return;
        service = new Messenger(binder);
        Message msg = Message.obtain(null, PdfSearchService.LINKS, 0, count);
        msg.replyTo = reply;
        msg.getData().putParcelable("file", file);
        msg.getData().putInt("page", page);
        try {
            service.send(msg);
        } catch (RemoteException | RuntimeException unavailable) {
            failed();
        }
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {
        failed();
    }

    @Override
    public void onBindingDied(ComponentName name) {
        failed();
    }

    @Override
    public void onNullBinding(ComponentName name) {
        failed();
    }

    private boolean receive(Message msg) {
        if (finished || !dialog.isShowing()) return true;
        List<String> urls = msg.getData().getStringArrayList("urls");
        if (msg.what != PdfSearchService.LINKS || urls == null || urls.size() > MailLink.LIMIT) {
            failed();
            return true;
        }
        release();
        List<MailLink> safe = new ArrayList<>();
        for (String url : urls) MailLink.add(safe, MailLink.parse(url, ""));
        content.removeAllViews();
        if (safe.isEmpty())
            a.add(content, a.note(a.t("No supported links on this page.", "本頁沒有可預覽的連結。")));
        else links.list(content, safe);
        return true;
    }

    private void failed() {
        if (finished || !dialog.isShowing()) return;
        release();
        content.removeAllViews();
        a.add(content, a.note(a.t("Couldn’t read links on this page.", "無法讀取本頁的連結。")));
    }

    private void release() {
        if (finished) return;
        finished = true;
        ui.removeCallbacksAndMessages(null);
        if (service != null) {
            Message cancel = Message.obtain(null, PdfSearchService.CANCEL);
            cancel.replyTo = reply;
            try {
                service.send(cancel);
            } catch (RemoteException ignored) {
            }
        }
        if (bound) {
            bound = false;
            a.unbindService(this);
        }
    }
}
