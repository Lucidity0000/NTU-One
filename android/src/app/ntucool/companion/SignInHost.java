package app.ntucool.companion;

import android.webkit.WebView;

/** Only an active, focused university authentication surface may start a saved login. */
abstract class SignInHost extends Design {
    abstract boolean active(WebView view);

    abstract boolean canSignIn(WebView view);
}
