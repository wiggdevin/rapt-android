package com.zerosum.raptcards;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.webkit.WebView;
import com.getcapacitor.Logger;
import com.getcapacitor.Plugin;
import com.getcapacitor.WebViewListener;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.net.URISyntaxException;

/**
 * Native glue for the thin shell. It exposes no methods to JavaScript.
 *
 * <ul>
 *   <li>App Links: a verified {@code https://raptcards.com/c/*} or {@code /e/*} link opens that
 *       exact page in the WebView, on cold start and when the app is already running.
 *   <li>Retry: "Try again" on the bundled error page reopens the page that failed, so a scanned
 *       card is not lost when the connection drops.
 *   <li>AR fallback: Scene Viewer {@code intent://} links from the web player are launched
 *       natively; every other {@code intent:} link is refused.
 * </ul>
 */
@CapacitorPlugin(name = "RaptShell")
public class RaptShellPlugin extends Plugin {

    private static final String TAG = "RaptShell";
    private static final String EXTRA_FALLBACK_URL = "browser_fallback_url";

    private RetryMemory retryMemory;

    @Override
    public void load() {
        retryMemory = new RetryMemory(bridge.getErrorUrl());
        bridge.addWebViewListener(
            new WebViewListener() {
                @Override
                public void onPageStarted(WebView webView) {
                    retryMemory.onPageStarted(webView.getUrl());
                }
            }
        );
    }

    @Override
    protected void handleOnNewIntent(Intent intent) {
        super.handleOnNewIntent(intent);
        if (intent == null || !Intent.ACTION_VIEW.equals(intent.getAction()) || intent.getData() == null) {
            return;
        }
        final String target = DeepLinkRouter.resolve(intent.getData().toString());
        if (target == null) {
            return;
        }
        loadInWebView(target);
    }

    @Override
    public Boolean shouldOverrideLoad(Uri url) {
        if (url == null) {
            return null;
        }
        if (!"intent".equalsIgnoreCase(url.getScheme())) {
            final String retry = retryTarget(url);
            if (retry != null) {
                loadInWebView(retry);
                return true;
            }
            // Not ours: let Capacitor apply its normal allowNavigation rules.
            return null;
        }
        final Intent intent;
        try {
            intent = Intent.parseUri(url.toString(), Intent.URI_INTENT_SCHEME);
        } catch (URISyntaxException e) {
            Logger.warn(TAG, "Refused a malformed intent link");
            return true;
        }
        final Uri data = intent.getData();
        final String fallback = intent.getStringExtra(EXTRA_FALLBACK_URL);
        final boolean sceneViewer =
            data != null && IntentLinkPolicy.isSceneViewer(data.getHost(), data.getPath(), intent.getPackage());

        if (sceneViewer) {
            // Never let a web page pick an arbitrary component or smuggle a second intent.
            intent.addCategory(Intent.CATEGORY_BROWSABLE);
            intent.setComponent(null);
            intent.setSelector(null);
            try {
                getActivity().startActivity(intent);
                return true;
            } catch (ActivityNotFoundException | SecurityException e) {
                Logger.warn(TAG, "Scene Viewer is not available on this device");
            }
        } else {
            Logger.warn(TAG, "Refused an intent link that is not Scene Viewer");
        }
        openFallback(fallback);
        return true;
    }

    private String retryTarget(Uri requested) {
        if (retryMemory == null || bridge == null || bridge.getWebView() == null) {
            return null;
        }
        return retryMemory.retryTarget(bridge.getWebView().getUrl(), requested.toString());
    }

    private void openFallback(String fallback) {
        if (fallback == null || fallback.isEmpty()) {
            return;
        }
        final Uri uri = Uri.parse(fallback);
        if (IntentLinkPolicy.isInAppUrl(uri.getScheme(), uri.getHost())) {
            loadInWebView(uri.toString());
            return;
        }
        if (!IntentLinkPolicy.isBrowsableUrl(uri.getScheme(), uri.getHost())) {
            return;
        }
        try {
            Intent browse = new Intent(Intent.ACTION_VIEW, uri);
            browse.addCategory(Intent.CATEGORY_BROWSABLE);
            getActivity().startActivity(browse);
        } catch (ActivityNotFoundException | SecurityException e) {
            Logger.warn(TAG, "No browser could open the fallback link");
        }
    }

    private void loadInWebView(final String url) {
        if (bridge == null || bridge.getWebView() == null) {
            return;
        }
        bridge.getWebView().post(() -> bridge.getWebView().loadUrl(url));
    }
}
