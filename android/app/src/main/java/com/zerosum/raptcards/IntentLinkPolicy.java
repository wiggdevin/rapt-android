package com.zerosum.raptcards;

import java.util.Locale;

/**
 * Rules for {@code intent://} links raised by the web player.
 *
 * <p>Android WebView has no WebXR, so the web player's AR button falls back to Google Scene Viewer
 * (ARCore) through an {@code intent://arvr.google.com/scene-viewer/...} link. A WebView does not
 * follow {@code intent:} links by itself; the shell launches them, and only these.
 */
public final class IntentLinkPolicy {

    static final String SCENE_VIEWER_HOST = "arvr.google.com";
    static final String SCENE_VIEWER_PATH = "/scene-viewer";
    static final String PACKAGE_GOOGLE_APP = "com.google.android.googlequicksearchbox";
    static final String PACKAGE_ARCORE = "com.google.ar.core";

    private IntentLinkPolicy() {}

    /** True when the intent link opens Scene Viewer in the Google app or ARCore, and nothing else. */
    public static boolean isSceneViewer(String host, String path, String targetPackage) {
        if (host == null || path == null) {
            return false;
        }
        if (!SCENE_VIEWER_HOST.equals(host.toLowerCase(Locale.ROOT))) {
            return false;
        }
        if (!(path.equals(SCENE_VIEWER_PATH) || path.startsWith(SCENE_VIEWER_PATH + "/"))) {
            return false;
        }
        return targetPackage == null || PACKAGE_GOOGLE_APP.equals(targetPackage) || PACKAGE_ARCORE.equals(targetPackage);
    }

    /** True when a fallback URL stays on the Rapt site and can load inside the WebView. */
    public static boolean isInAppUrl(String scheme, String host) {
        if (scheme == null || host == null) {
            return false;
        }
        final String h = host.toLowerCase(Locale.ROOT);
        return "https".equals(scheme.toLowerCase(Locale.ROOT)) && (h.equals(DeepLinkRouter.HOST) || h.endsWith("." + DeepLinkRouter.HOST));
    }

    /** True when a fallback URL may be handed to the device browser. */
    public static boolean isBrowsableUrl(String scheme, String host) {
        return scheme != null && host != null && !host.isEmpty() && "https".equals(scheme.toLowerCase(Locale.ROOT));
    }
}
