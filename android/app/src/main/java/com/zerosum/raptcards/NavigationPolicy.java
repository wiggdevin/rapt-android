package com.zerosum.raptcards;

import java.net.URI;
import java.net.URISyntaxException;

/**
 * What the shell does with a navigation the page asks for (a link tap, a script redirect or a
 * server redirect of the main frame).
 */
public final class NavigationPolicy {

    public enum Decision {
        /** A page on the Rapt site: load it in the WebView. */
        IN_APP,
        /** Another https site: hand it to the device browser. */
        BROWSER,
        /** A Scene Viewer intent link: validate it with {@link SceneViewerLink}. */
        SCENE_VIEWER,
        /** Anything else (custom schemes, data:, blob:, file:, javascript:, http:): do nothing. */
        BLOCK,
    }

    private NavigationPolicy() {}

    public static Decision decide(String url) {
        if (!SiteUrl.isPlain(url)) {
            return Decision.BLOCK;
        }
        if (SiteUrl.isSite(url)) {
            return Decision.IN_APP;
        }
        if (url.startsWith(SceneViewerLink.PREFIX)) {
            return SceneViewerLink.parse(url) != null ? Decision.SCENE_VIEWER : Decision.BLOCK;
        }
        if (!url.startsWith("https://") || url.length() > 4096) {
            return Decision.BLOCK;
        }
        try {
            final URI uri = new URI(url);
            if (uri.getHost() == null || uri.getHost().isEmpty() || uri.getRawUserInfo() != null) {
                return Decision.BLOCK;
            }
        } catch (URISyntaxException e) {
            return Decision.BLOCK;
        }
        return Decision.BROWSER;
    }
}
