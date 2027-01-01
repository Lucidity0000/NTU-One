package app.ntucool.companion;

import android.os.Bundle;
import android.os.Messenger;
import android.os.ParcelFileDescriptor;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;

/** A verified part can exceed Binder's transaction limit. Only its bytes and display type cross. */
final class WebmailPipe {
    private WebmailPipe() {}

    static boolean send(Messenger receiver, MailClient.Attachment file) {
        try {
            ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
            try (OutputStream out = new ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])) {
                try (ParcelFileDescriptor reader = pipe[0]) {
                    Bundle data = new Bundle();
                    data.putParcelable("pipe", reader);
                    data.putString("type", file.type);
                    data.putString("charset", file.charset.name());
                    data.putInt("length", file.data.length);
                    if (!WebmailService.reply(receiver, WebmailSnapshot.FILE, data)) return false;
                }
                out.write(file.data);
            }
            return true;
        } catch (IOException | RuntimeException closed) {
            return false;
        }
    }

    @SuppressWarnings("deprecation")
    static ParcelFileDescriptor descriptor(Bundle data) {
        return data == null ? null : data.getParcelable("pipe");
    }

    static MailClient.Attachment read(ParcelFileDescriptor reader, Bundle data, String name) {
        try (DataInputStream in =
                new DataInputStream(new ParcelFileDescriptor.AutoCloseInputStream(reader))) {
            int size = data.getInt("length");
            if (size <= 0 || size > MailClient.MAX_MESSAGE) return null;
            byte[] bytes = new byte[size];
            in.readFully(bytes);
            if (in.read() != -1) return null;
            return new MailClient.Attachment(
                    name,
                    data.getString("type"),
                    bytes,
                    Charset.forName(data.getString("charset")));
        } catch (IOException | RuntimeException | OutOfMemoryError invalid) {
            return null;
        }
    }
}
