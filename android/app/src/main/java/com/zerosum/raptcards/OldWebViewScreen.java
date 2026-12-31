package com.zerosum.raptcards;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;

/**
 * The plain screen shown when checkout returns the buyer and the WebView is older than the minimum:
 * the app cannot show the order, so it offers the browser. It lies over Capacitor's "did not load"
 * page. The address is held in memory only and never logged.
 */
final class OldWebViewScreen {

    /** Opens an address in a browser. */
    interface Browser {
        /** @return false when no browser could open it */
        boolean open(String url);
    }

    private final Activity activity;
    private final View webView;
    private final Browser browser;

    private View screen;
    private String order;

    OldWebViewScreen(Activity activity, View webView, Browser browser) {
        this.activity = activity;
        this.webView = webView;
        this.browser = browser;
    }

    /** @param address the order-status address to offer, or {@code null} to take the screen down */
    void show(String address) {
        if (screen != null) {
            ((ViewGroup) screen.getParent()).removeView(screen);
            screen = null;
        }
        order = address;
        // Out of sight, and out of a screen reader's way, while the screen is up.
        webView.setVisibility(address == null ? View.VISIBLE : View.INVISIBLE);
        if (address == null) {
            return;
        }
        final ViewGroup content = activity.findViewById(android.R.id.content);
        final View shown = activity.getLayoutInflater().inflate(R.layout.old_webview, content, false);
        shown.findViewById(R.id.old_webview_open).setOnClickListener(button ->
            shown.findViewById(R.id.old_webview_no_browser).setVisibility(browser.open(address) ? View.GONE : View.VISIBLE)
        );
        content.addView(shown);
        screen = shown;
    }

    /** @return the address on offer, or {@code null} when the screen is not up */
    String order() {
        return order;
    }
}
