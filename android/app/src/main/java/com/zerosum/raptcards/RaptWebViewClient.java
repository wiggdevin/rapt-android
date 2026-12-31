package com.zerosum.raptcards;

import android.graphics.Bitmap;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import com.getcapacitor.Bridge;
import com.getcapacitor.BridgeWebViewClient;

/**
 * Routes every navigation through {@link NavigationHandler}. Capacitor's own client treats an
 * embedded frame like the page itself, so it is not consulted for navigations.
 *
 * <p>Page starts and failures are recorded here and not through a Capacitor WebViewListener: the
 * bridge replaces its listener list after plugins load, which would drop one added by a plugin.
 */
public class RaptWebViewClient extends BridgeWebViewClient {

    private final NavigationHandler navigation;
    private final RetryMemory retryMemory;

    public RaptWebViewClient(Bridge bridge, NavigationHandler navigation, RetryMemory retryMemory) {
        super(bridge);
        this.navigation = navigation;
        this.retryMemory = retryMemory;
    }

    @Override
    public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
        return navigation.handle(String.valueOf(request.getUrl()), request.isForMainFrame());
    }

    /** Only called on Android 6, which reports main-frame navigations alone here. */
    @Override
    @SuppressWarnings("deprecation")
    public boolean shouldOverrideUrlLoading(WebView view, String url) {
        return navigation.handle(url, true);
    }

    @Override
    public void onPageStarted(WebView view, String url, Bitmap favicon) {
        retryMemory.onPageStarted(url);
        super.onPageStarted(view, url, favicon);
    }

    @Override
    public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
        rememberFailure(request);
        super.onReceivedError(view, request, error);
    }

    @Override
    public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
        rememberFailure(request);
        super.onReceivedHttpError(view, request, response);
    }

    /** A page can fail before it is reported as started. Capacitor opens the error page next. */
    private void rememberFailure(WebResourceRequest request) {
        if (request.isForMainFrame()) {
            retryMemory.onPageStarted(String.valueOf(request.getUrl()));
        }
    }
}
