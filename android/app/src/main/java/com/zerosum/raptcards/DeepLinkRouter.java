package com.zerosum.raptcards;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/**
 * Decides which incoming links the shell loads inside its WebView.
 *
 * <p>Pure Java on purpose (no Android classes) so the rules run as plain JVM unit tests. The same
 * rules are declared to Android in the manifest's verified App Links intent filter; this class is
 * the second, in-process check so a crafted intent can never steer the WebView off raptcards.com.
 */
public final class DeepLinkRouter {

    public static final String HOST = "raptcards.com";

    /** Card scan links and entitlement links. Must match the manifest intent filter. */
    static final String[] PATH_PREFIXES = { "/c/", "/e/" };

    private DeepLinkRouter() {}

    /**
     * @return the exact URL to load in the WebView, or {@code null} when the link is not a Rapt
     *     card or entitlement link.
     */
    public static String resolve(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty() || rawUrl.length() > 2048) {
            return null;
        }
        final URI uri;
        try {
            uri = new URI(rawUrl);
        } catch (URISyntaxException e) {
            return null;
        }
        if (uri.isOpaque() || uri.getScheme() == null || uri.getHost() == null) {
            return null;
        }
        if (!"https".equals(uri.getScheme().toLowerCase(Locale.ROOT))) {
            return null;
        }
        if (!HOST.equals(uri.getHost().toLowerCase(Locale.ROOT))) {
            return null;
        }
        if (uri.getRawUserInfo() != null) {
            return null;
        }
        if (uri.getPort() != -1 && uri.getPort() != 443) {
            return null;
        }
        final String path = uri.normalize().getRawPath();
        if (path == null || !path.equals(uri.getRawPath())) {
            // Reject dot segments such as /c/../admin instead of guessing what they mean.
            return null;
        }
        for (String prefix : PATH_PREFIXES) {
            if (path.startsWith(prefix) && path.length() > prefix.length()) {
                return rebuild(uri, path);
            }
        }
        return null;
    }

    private static String rebuild(URI uri, String path) {
        StringBuilder out = new StringBuilder("https://").append(HOST).append(path);
        if (uri.getRawQuery() != null) {
            out.append('?').append(uri.getRawQuery());
        }
        if (uri.getRawFragment() != null) {
            out.append('#').append(uri.getRawFragment());
        }
        return out.toString();
    }
}
