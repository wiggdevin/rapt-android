package com.zerosum.raptcards;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.webkit.WebView;

/** The Android side of {@link NavigationHandler}. Nothing here logs a link. */
final class ShellActions implements NavigationHandler.Actions {

    private final Activity activity;
    private final WebView webView;

    ShellActions(Activity activity, WebView webView) {
        this.activity = activity;
        this.webView = webView;
    }

    @Override
    public String currentUrl() {
        return webView.getUrl();
    }

    @Override
    public void loadInApp(String url) {
        // Posted: loading from inside a navigation callback is not allowed.
        webView.post(() -> webView.loadUrl(url));
    }

    @Override
    public void openBrowser(String url) {
        start(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
    }

    @Override
    public boolean openSceneViewer(SceneViewerLink link) {
        // A new intent built only from validated values. Nothing else from the page is copied.
        return start(new Intent(Intent.ACTION_VIEW, Uri.parse(link.dataUrl)).setPackage(link.targetPackage));
    }

    private boolean start(Intent intent) {
        try {
            activity.startActivity(intent.addCategory(Intent.CATEGORY_BROWSABLE));
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }
}
