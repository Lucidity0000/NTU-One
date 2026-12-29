package app.ntucool.companion;

import android.app.Application;
import android.os.Build;
import android.webkit.WebView;

/** Set a separate web storage directory before any campus-process WebView is initialized. */
public final class CompanionApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= 28 && getProcessName().equals(getPackageName() + ":campus")) {
            WebView.setDataDirectorySuffix("campus");
        }
    }
}
