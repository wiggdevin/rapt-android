package com.zerosum.raptcards;

import java.util.Collections;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decides which incoming links the shell loads inside its WebView.
 *
 * <p>Pure Java on purpose (no Android classes) so the rules run as plain JVM unit tests. The
 * manifest's verified App Links filter is the coarse rule; this is the exact one, so a crafted
 * intent can never steer the WebView anywhere but a card or entitlement page.
 */
public final class DeepLinkRouter {

    /**
     * The only accepted shape: {@code /c/<code>} or {@code /e/<code>}, one segment. Encoded bytes
     * (so no {@code %2e} dot segments), dots, extra segments and a trailing slash all fail. The
     * {@code /c/} and {@code /e/} prefixes must match the manifest intent filter.
     */
    static final Pattern LINK = Pattern.compile("^https://raptcards\\.com(?::443)?(/(?:c|e)/[A-Za-z0-9_-]{1,128})(?:\\?([^#]*))?(?:#.*)?$");

    /** Query keys carried into the WebView. Empty: the query is dropped. The fragment always is. */
    static final Set<String> ALLOWED_QUERY_KEYS = Collections.emptySet();

    private static final Pattern QUERY_VALUE = Pattern.compile("^[A-Za-z0-9._~-]{0,128}$");

    private DeepLinkRouter() {}

    /**
     * @return the exact URL to load in the WebView, or {@code null} when the link is not a Rapt
     *     card or entitlement link.
     */
    public static String resolve(String rawUrl) {
        return resolve(rawUrl, ALLOWED_QUERY_KEYS);
    }

    static String resolve(String rawUrl, Set<String> allowedQueryKeys) {
        if (!SiteUrl.isPlain(rawUrl) || rawUrl.length() > 2048) {
            return null;
        }
        final Matcher m = LINK.matcher(rawUrl);
        if (!m.matches()) {
            return null;
        }
        final StringBuilder out = new StringBuilder(SiteUrl.ORIGIN).append(m.group(1));
        final String query = keepAllowed(m.group(2), allowedQueryKeys);
        if (!query.isEmpty()) {
            out.append('?').append(query);
        }
        return out.toString();
    }

    private static String keepAllowed(String rawQuery, Set<String> allowedKeys) {
        if (rawQuery == null || rawQuery.isEmpty() || allowedKeys.isEmpty()) {
            return "";
        }
        final StringBuilder kept = new StringBuilder();
        for (String pair : rawQuery.split("&")) {
            final int eq = pair.indexOf('=');
            final String key = eq < 0 ? pair : pair.substring(0, eq);
            final String value = eq < 0 ? "" : pair.substring(eq + 1);
            if (allowedKeys.contains(key) && QUERY_VALUE.matcher(value).matches()) {
                if (kept.length() > 0) {
                    kept.append('&');
                }
                kept.append(key).append('=').append(value);
            }
        }
        return kept.toString();
    }
}
