package com.zerosum.raptcards;

import android.content.Context;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import com.getcapacitor.Plugin;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * Locks the WebView down. It is a plugin only for its timing: Capacitor loads it after its built-in
 * plugins and before the first page. It exposes no methods to JavaScript.
 */
@CapacitorPlugin(name = "RaptShell")
public class RaptShellPlugin extends Plugin {

    /**
     * Objects Capacitor's built-in cookie and HTTP plugins always add to the page. Android exposes
     * them to every origin and frame, and the site uses neither.
     */
    static final String[] REMOVED_INTERFACES = { "CapacitorCookiesAndroidInterface", "CapacitorHttpAndroidInterface" };

    @Override
    public void load() {
        forgetSavedWebFolder(getContext());
        lockDown(bridge.getWebView());
    }

    /**
     * Capacitor lets a folder saved by an earlier run replace the bundled pages, the error page
     * among them. It reads the setting after plugins load and before the first page.
     */
    private static void forgetSavedWebFolder(Context context) {
        context
            .getSharedPreferences(com.getcapacitor.plugin.WebView.WEBVIEW_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(com.getcapacitor.plugin.WebView.CAP_SERVER_PATH)
            .apply();
    }

    static void lockDown(WebView webView) {
        for (String name : REMOVED_INTERFACES) {
            webView.removeJavascriptInterface(name);
        }
        final WebSettings settings = webView.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setGeolocationEnabled(false);
        // Capacitor's Cordova layer switches them on. Checkout runs in the browser and no other
        // site's page loads here, so nothing needs them.
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false);
    }
}
