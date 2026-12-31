package com.zerosum.raptcards;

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
        lockDown(bridge.getWebView());
    }

    static void lockDown(WebView webView) {
        for (String name : REMOVED_INTERFACES) {
            webView.removeJavascriptInterface(name);
        }
        final WebSettings settings = webView.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setGeolocationEnabled(false);
    }
}
