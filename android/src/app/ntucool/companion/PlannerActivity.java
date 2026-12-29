package app.ntucool.companion;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebMessage;
import android.webkit.WebMessagePort;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;

public final class PlannerActivity extends Activity {
    private static final String BACK = "(() => {const d = document.querySelector('dialog[open]');"
            + "if(!d)return false;d.dispatchEvent(new Event('cancel',{cancelable:true}));return true})()";
    private FrameLayout root;
    private WebView web;
    private WebMessagePort exports;
    private PlannerFiles files;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.WHITE);
        setContentView(root);
        insetSystemBars();
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
        }
        files = new PlannerFiles(this);
        try {
            PackageInfo provider = WebView.getCurrentWebViewPackage();
            if (provider == null || Integer.parseInt(provider.versionName.split("[.]")[0]) < 96) {
                showRecovery();
                return;
            }
            web = new WebView(this);
        } catch (RuntimeException ex) {
            showRecovery();
            return;
        }
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setBlockNetworkLoads(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSupportMultipleWindows(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setGeolocationEnabled(false);
        settings.setMediaPlaybackRequiresUserGesture(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        web.setBackgroundColor(Color.WHITE);
        web.setWebViewClient(new Client(getAssets()));
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                    FileChooserParams params) {
                return files.choose(callback, params);
            }
        });
        String url = saved != null ? saved.getString("location") : null;
        web.loadUrl(url != null && PlannerContent.isPlanner(Uri.parse(url)) ? url : PlannerContent.HOME);
    }

    @SuppressWarnings("deprecation")
    private void insetSystemBars() {
        Window window = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
            window.setNavigationBarContrastEnforced(false);
            window.setStatusBarColor(Color.TRANSPARENT);
            window.setNavigationBarColor(Color.TRANSPARENT);
            int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) controller.setSystemBarsAppearance(light, light);
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                Insets edges = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(edges.left, edges.top, edges.right, edges.bottom);
                return WindowInsets.CONSUMED;
            });
            root.requestApplyInsets();
        } else {
            window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
    }

    private final class Client extends WebViewClient {
        private final PlannerContent content;

        Client(android.content.res.AssetManager assets) {
            content = new PlannerContent(assets);
        }

        @Override public WebResourceResponse shouldInterceptRequest(WebView view,
                WebResourceRequest request) {
            return content.respond(request);
        }

        @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri uri = request.getUrl();
            if (!request.isForMainFrame()) return true;
            if (PlannerContent.isPlanner(uri)) return false;
            if (request.hasGesture() && PlannerContent.isExternal(uri)) openExternal(uri);
            return true;
        }

        @Override public void onPageFinished(WebView view, String url) {
            if (view != web || !PlannerContent.isPlanner(Uri.parse(url)) || exports != null) return;
            // Only the bundled page gets the export port. No Java object is exposed to JavaScript.
            WebMessagePort[] ports = view.createWebMessageChannel();
            exports = ports[0];
            exports.setWebMessageCallback(new WebMessagePort.WebMessageCallback() {
                @Override public void onMessage(WebMessagePort port, WebMessage message) {
                    if (port == exports && web != null) files.save(message.getData());
                }
            });
            view.postWebMessage(new WebMessage("NTU_COOL_EXPORT_V1", new WebMessagePort[]{ports[1]}),
                    Uri.parse(PlannerContent.ORIGIN));
        }

        @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail details) {
            if (view == web) {
                disposeWebView();
                showRecovery();
            }
            return true;
        }
    }

    private void openExternal(Uri uri) {
        String action = "mailto".equals(uri.getScheme()) ? Intent.ACTION_SENDTO : Intent.ACTION_VIEW;
        try {
            startActivity(new Intent(action, uri));
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.no_browser, Toast.LENGTH_LONG).show();
        }
    }

    private void showRecovery() {
        LinearLayout panel = new LinearLayout(this);
        panel.setGravity(Gravity.CENTER);
        panel.setOrientation(LinearLayout.VERTICAL);
        int pad = (int)(32 * getResources().getDisplayMetrics().density);
        panel.setPadding(pad, pad, pad, pad);
        TextView message = new TextView(this);
        message.setText(R.string.missing_webview);
        message.setTextSize(17);
        message.setGravity(Gravity.CENTER);
        panel.addView(message);
        Button retry = new Button(this);
        retry.setText(R.string.retry);
        retry.setOnClickListener(view -> recreate());
        panel.addView(retry);
        Button open = new Button(this);
        open.setText(R.string.open_portal);
        open.setOnClickListener(view -> openExternal(Uri.parse("https://cool.ntu.edu.tw/")));
        panel.addView(open);
        Button main = new Button(this);
        main.setText(R.string.native_planner);
        main.setOnClickListener(view -> finish());
        panel.addView(main);
        root.addView(panel, new FrameLayout.LayoutParams(-1, -1));
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        files.result(request, result, data);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        if (web != null) out.putString("location", web.getUrl());
        super.onSaveInstanceState(out);
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() { back(); }

    private void back() {
        if (web == null) {
            finish();
            return;
        }
        web.evaluateJavascript(BACK, handled -> {
            if ("true".equals(handled) || web == null) return;
            String url = web.getUrl();
            String route = url == null ? null : Uri.parse(url).getFragment();
            if (route == null || route.isEmpty() || "/dashboard".equals(route)) finish();
            else if (web.canGoBack()) web.goBack();
            else web.evaluateJavascript("location.hash='/dashboard'", null);
        });
    }

    private void disposeWebView() {
        if (exports != null) {
            exports.close();
            exports = null;
        }
        if (web != null) {
            root.removeView(web);
            web.destroy();
            web = null;
        }
    }

    @Override protected void onDestroy() {
        files.close();
        disposeWebView();
        super.onDestroy();
    }
}
