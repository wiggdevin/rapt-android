package com.zerosum.raptcards;

import android.graphics.Bitmap;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import com.getcapacitor.Bridge;
import com.getcapacitor.BridgeWebViewClient;
import java.io.ByteArrayInputStream;
import java.util.Collections;

/**
 * Routes every navigation through {@link NavigationHandler}. Capacitor's own client treats an
 * embedded frame like the page itself, so it is not consulted for navigations.
 *
 * <p>Page starts and failures are recorded here and not through a Capacitor WebViewListener: the
 * bridge replaces its listener list after plugins load, which would drop one added by a plugin.
 */
public class RaptWebViewClient extends BridgeWebViewClient {

    /** Capacitor's routes from a page to app files, content providers and its native HTTP client. */
    private static final String[] CAPACITOR_ROUTES = {
        Bridge.CAPACITOR_FILE_START,
        Bridge.CAPACITOR_CONTENT_START,
        Bridge.CAPACITOR_HTTP_INTERCEPTOR_START
    };

    private static final String PAGE_LOAD_HEADER = "Upgrade-Insecure-Requests";

    private final NavigationHandler navigation;
    private final RetryMemory retryMemory;

    public RaptWebViewClient(Bridge bridge, NavigationHandler navigation, RetryMemory retryMemory) {
        super(bridge);
        this.navigation = navigation;
        this.retryMemory = retryMemory;
    }

    @Override
    public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
        return navigation.handle(String.valueOf(request.getUrl()), request.isForMainFrame(), request.isRedirect());
    }

    /** Only called on Android 6, which reports main-frame navigations alone here. */
    @Override
    @SuppressWarnings("deprecation")
    public boolean shouldOverrideUrlLoading(WebView view, String url) {
        // Android 6 does not say whether this is a redirect.
        return navigation.handle(url, true, true);
    }

    @Override
    public void onPageCommitVisible(WebView view, String url) {
        super.onPageCommitVisible(view, url);
        navigation.onPageShown();
    }

    /**
     * Refuses two kinds of request:
     *
     * <ul>
     *   <li>Capacitor's internal routes, from any frame. They answer on the site's own origin, so
     *       without this a script on the page could read captured photos and other app files
     *       whatever WebSettings says.
     *   <li>A page from another site inside an embedded frame. The WebView never offers those to
     *       {@link #shouldOverrideUrlLoading}, so this is the only place the app sees them.
     * </ul>
     *
     * The answer is a 403 and not {@code null}, which would let the request go out.
     */
    @Override
    public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
        if (isCapacitorRoute(request.getUrl().getPath()) || isForeignFramePage(request)) {
            return new WebResourceResponse(
                "text/plain",
                "UTF-8",
                403,
                "Forbidden",
                Collections.singletonMap("Cache-Control", "no-store"),
                new ByteArrayInputStream(new byte[0])
            );
        }
        return super.shouldInterceptRequest(view, request);
    }

    private static boolean isCapacitorRoute(String path) {
        if (path != null) {
            for (String route : CAPACITOR_ROUTES) {
                if (path.startsWith(route)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Images, scripts, models and fetches from other hosts are not pages, and stay allowed. The
     * WebView does not say which kind a request is, but the browser itself adds this header to
     * every page load, GET or POST, and not to those.
     */
    private static boolean isForeignFramePage(WebResourceRequest request) {
        if (request.isForMainFrame() || request.getRequestHeaders() == null) {
            return false;
        }
        for (String header : request.getRequestHeaders().keySet()) {
            if (PAGE_LOAD_HEADER.equalsIgnoreCase(header)) {
                return !NavigationPolicy.isAllowedInFrame(String.valueOf(request.getUrl()));
            }
        }
        return false;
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
