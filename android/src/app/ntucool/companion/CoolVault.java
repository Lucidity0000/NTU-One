package app.ntucool.companion;

import android.content.Context;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.regex.Pattern;

/**
 * The original COOL record also backs the optional shared NTU login. Never stores a web session.
 */
final class CoolVault {
    private static final Pattern UUID =
            Pattern.compile("[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}");
    private final LoginRecord record;

    CoolVault(Context context) {
        record = LoginRecord.cool(context);
    }

    static final class Login implements AutoCloseable {
        final String user;
        final char[] password;

        private Login(String user, char[] temporary) {
            this.user = user;
            password = temporary.clone();
        }

        @Override
        public void close() {
            Arrays.fill(password, '\0');
        }
    }

    // Each opt-in gets a new UUID. An old or different slot cannot unlock this record.
    private static byte[] binding(String slot) {
        if (slot == null || slot.length() != 36 || !UUID.matcher(slot).matches()) return null;
        return ("NTUC" + (char) LoginRecord.VERSION + slot).getBytes(StandardCharsets.US_ASCII);
    }

    // Caller wipes its own input in a finally block.
    boolean save(String slot, String username, char[] password) {
        return record.save(binding(slot), username, password);
    }

    /** Use try-with-resources and check that the sign-in is still authorized before using it. */
    Login restore(String slot) throws Exception {
        return record.restore(binding(slot), Login::new);
    }

    boolean forget() {
        return record.forget();
    }
}
