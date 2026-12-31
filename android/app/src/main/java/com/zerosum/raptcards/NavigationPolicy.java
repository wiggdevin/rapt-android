package com.zerosum.raptcards;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Set;

/**
 * What the shell does with a navigation the page asks for (a link tap, a script redirect or a
 * server redirect of the main frame).
 */
public final class NavigationPolicy {

    public enum Decision {
        /** A page on the Rapt site, or a blank page in an embedded frame: load it in place. */
        IN_APP,
        /** Another https site: hand it to the device browser. */
        BROWSER,
        /** A Scene Viewer intent link: validate it with {@link SceneViewerLink}. */
        SCENE_VIEWER,
        /** Anything else (custom schemes, data:, blob:, file:, javascript:, http:): do nothing. */
        BLOCK,
    }

    private NavigationPolicy() {}

    /**
     * @param mainFrame false for a navigation inside an embedded frame, which may never open
     *     another app or show another site. The WebView does not ask here about web pages in a
     *     frame, so {@link RaptWebViewClient} also applies {@link #isAllowedInFrame} to requests
     */
    public static Decision decide(String url, boolean mainFrame, Set<String> modelHosts) {
        if (!SiteUrl.isPlain(url)) {
            return Decision.BLOCK;
        }
        if (!mainFrame) {
            return isAllowedInFrame(url) ? Decision.IN_APP : Decision.BLOCK;
        }
        if (SiteUrl.isSite(url)) {
            return Decision.IN_APP;
        }
        if (url.startsWith(SceneViewerLink.PREFIX)) {
            return SceneViewerLink.parse(url, modelHosts) != null ? Decision.SCENE_VIEWER : Decision.BLOCK;
        }
        if (!url.startsWith("https://") || url.length() > 4096) {
            return Decision.BLOCK;
        }
        try {
            final URI uri = new URI(url);
            if (uri.getHost() == null || uri.getHost().isEmpty() || uri.getRawUserInfo() != null) {
                return Decision.BLOCK;
            }
            // Forms java.net.URI accepts but the browser's URL parser refuses.
            if (uri.getHost().indexOf('%') >= 0 || uri.getPort() == 0 || uri.getPort() > 65535 || uri.getRawAuthority().endsWith(":")) {
                return Decision.BLOCK;
            }
        } catch (URISyntaxException e) {
            return Decision.BLOCK;
        }
        return Decision.BROWSER;
    }

    /** What an embedded frame may show: the site itself and the browser's own blank pages. */
    public static boolean isAllowedInFrame(String url) {
        return SiteUrl.isSite(url) || "about:blank".equals(url) || "about:srcdoc".equals(url);
    }
}
