package com.zerosum.raptcards;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.webkit.WebView;
import com.getcapacitor.Logger;
import com.getcapacitor.Plugin;
import com.getcapacitor.WebViewListener;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * Decides every navigation the page asks for. It exposes no methods to JavaScript.
 *
 * <ul>
 *   <li>Pages on raptcards.com load in the WebView.
 *   <li>Other https links open in the device browser.
 *   <li>A Scene Viewer {@code intent://} link (the AR fallback, as Android WebView has no WebXR)
 *       is rebuilt from validated parts and launched.
 *   <li>Everything else is refused, and a refused link triggers nothing: no fallback, no browser.
 *   <li>"Try again" on the bundled error page reopens the page that failed.
 * </ul>
 *
 * The decisions live in pure-Java classes ({@link NavigationPolicy}, {@link SceneViewerLink},
 * {@link RetryMemory}) so they are unit tested on the JVM.
 */
@CapacitorPlugin(name = "RaptShell")
public class RaptShellPlugin extends Plugin {

    private static final String TAG = "RaptShell";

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
    public Boolean shouldOverrideLoad(Uri url) {
        if (url == null) {
            return Boolean.TRUE;
        }
        final String requested = url.toString();
        switch (NavigationPolicy.decide(requested)) {
            case IN_APP:
                final String retry = retryTarget(requested);
                if (retry != null) {
                    loadInWebView(retry);
                    return Boolean.TRUE;
                }
                return Boolean.FALSE;
            case BROWSER:
                openInBrowser(requested);
                return Boolean.TRUE;
            case SCENE_VIEWER:
                openSceneViewer(SceneViewerLink.parse(requested));
                return Boolean.TRUE;
            case BLOCK:
            default:
                // Never log the link itself: a card link contains the card code.
                Logger.warn(TAG, "Refused a navigation");
                return Boolean.TRUE;
        }
    }

    private String retryTarget(String requested) {
        if (retryMemory == null || bridge == null || bridge.getWebView() == null) {
            return null;
        }
        return retryMemory.retryTarget(bridge.getWebView().getUrl(), requested);
    }

    private void openSceneViewer(SceneViewerLink link) {
        if (link == null) {
            return;
        }
        // A new intent built only from validated values. Nothing else from the page is copied.
        final Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(link.dataUrl));
        view.setPackage(link.targetPackage);
        view.addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            getActivity().startActivity(view);
        } catch (ActivityNotFoundException | SecurityException e) {
            Logger.warn(TAG, "Scene Viewer is not available on this device");
            if (link.fallbackUrl != null) {
                loadInWebView(link.fallbackUrl);
            }
        }
    }

    private void openInBrowser(String url) {
        final Intent browse = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        browse.addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            getActivity().startActivity(browse);
        } catch (ActivityNotFoundException | SecurityException e) {
            Logger.warn(TAG, "No browser could open an external link");
        }
    }

    private void loadInWebView(final String url) {
        if (bridge == null || bridge.getWebView() == null) {
            return;
        }
        bridge.getWebView().post(() -> bridge.getWebView().loadUrl(url));
    }
}
