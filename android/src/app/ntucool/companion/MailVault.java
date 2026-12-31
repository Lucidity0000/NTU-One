package app.ntucool.companion;

import android.content.Context;

import java.io.IOException;

/** One optional, local native mail sign-in. Called by the launcher process only. */
final class MailVault {
    private final LoginRecord record;

    MailVault(Context context) {
        record = LoginRecord.mail(context);
    }

    boolean present() {
        return record.present();
    }

    // Mail v1 associated data must stay byte-for-byte compatible with version 1.4.0.
    private static byte[] binding(int provider) {
        if (provider != 0 && provider != 1) return null;
        return new byte[] {'N', 'T', 'U', 'M', LoginRecord.VERSION, (byte) provider};
    }

    boolean save(int provider, String user, char[] password) {
        return record.save(binding(provider), MailClient.userName(user), password);
    }

    /** Verifies the record locally. The caller decides whether to contact the mail service. */
    MailClient restore(int provider) throws Exception {
        return record.restore(
                binding(provider),
                (name, password) -> {
                    if (!name.equals(MailClient.userName(name))) throw new IOException();
                    return new MailClient(name, password, provider);
                });
    }

    boolean forget() {
        return record.forget();
    }
}
