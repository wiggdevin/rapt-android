package com.zerosum.raptcards;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decides which incoming links the shell loads inside its WebView.
 *
 * <p>Pure Java on purpose (no Android classes) so the rules run as plain JVM unit tests. The
 * manifest's verified App Links filter is the coarse rule; this is the exact one, so a crafted
 * intent can never steer the WebView anywhere but a card, entitlement or order-status page.
 */
public final class DeepLinkRouter {

    /**
     * The only accepted shape: {@code /c/<code>} or {@code /e/<code>}, one segment. Encoded bytes
     * (so no {@code %2e} dot segments), dots, extra segments and a trailing slash all fail. The
     * {@code /c/} and {@code /e/} prefixes must match the manifest intent filter.
     */
    static final Pattern LINK = Pattern.compile("^https://raptcards\\.com(?::443)?(/(?:c|e)/[A-Za-z0-9_-]{1,128})(?:\\?([^#]*))?(?:#.*)?$");

    /**
     * Where checkout sends the buyer back: {@code /order-status/}, with or without the last slash.
     * This is the address alone, matched as literal text. What follows {@code ?} or {@code #} is
     * only searched for a session id and is never passed on, so junk there cannot refuse the link.
     * The two paths must match the manifest intent filter.
     */
    static final Pattern ORDER_STATUS = Pattern.compile("^https://raptcards\\.com(?::443)?/order-status/?$");

    /** Without a session id the site offers "look up my order" here. */
    static final String ORDER_STATUS_PAGE = SiteUrl.ORIGIN + "/order-status/";

    /** The path of an address on the site, as written. */
    private static final Pattern SITE_PATH = Pattern.compile("^https://raptcards\\.com(?::443)?([^?#]*)");

    /** A first path segment a server could take for the order-status page. */
    private static final Pattern ORDER_STATUS_SEGMENT = Pattern.compile("^order-status(?![a-z0-9_-]).*", Pattern.DOTALL);

    /** A Stripe Checkout session id: the value of {@code session_id}, the one query value kept. */
    private static final Pattern SESSION_ID = Pattern.compile("^cs_(test|live)_[A-Za-z0-9]+$");

    /** Stripe object ids are at most this long. */
    private static final int MAX_SESSION_ID = 255;

    /** Query keys carried into a card or entitlement page. Empty: the query is dropped. The fragment always is. */
    static final Set<String> ALLOWED_QUERY_KEYS = Collections.emptySet();

    private static final Pattern QUERY_VALUE = Pattern.compile("^[A-Za-z0-9._~-]{0,128}$");

    private static final int MAX_LENGTH = 2048;

    private DeepLinkRouter() {}

    /**
     * @return the exact URL to load in the WebView, or {@code null} when the link is not a Rapt
     *     card, entitlement or order-status link.
     */
    public static String resolve(String rawUrl) {
        return resolve(rawUrl, ALLOWED_QUERY_KEYS);
    }

    static String resolve(String rawUrl, Set<String> allowedQueryKeys) {
        // Order status first: a bad link to it is never refused, it opens without a session. So
        // neither the plain-text rule nor the length cap below applies to what follows its address.
        final String order = orderStatus(rawUrl);
        if (order != null) {
            return order;
        }
        if (!SiteUrl.isPlain(rawUrl) || rawUrl.length() > MAX_LENGTH) {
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

    /**
     * The one rule for the order-status page, whoever asks for it: another app, a link followed in
     * the page, a Scene Viewer fallback or Try again.
     *
     * @return the only address the app loads for this link, or {@code null} when the link is not to
     *     the order-status page in one of its accepted spellings
     */
    static String orderStatus(String url) {
        if (url == null) {
            return null;
        }
        final int hash = url.indexOf('#');
        final String page = hash < 0 ? url : url.substring(0, hash);
        final int mark = page.indexOf('?');
        if (!ORDER_STATUS.matcher(mark < 0 ? page : page.substring(0, mark)).matches()) {
            return null;
        }
        final String session = mark < 0 ? null : sessionId(page.substring(mark + 1));
        return session == null ? ORDER_STATUS_PAGE : ORDER_STATUS_PAGE + "?session_id=" + session;
    }

    /**
     * The other half of the rule: an address on the site that only imitates the order-status page
     * (encoded, a doubled or extra segment, a suffix, another letter case). The app loads none.
     */
    static boolean imitatesOrderStatus(String url) {
        if (!SiteUrl.isSite(url) || orderStatus(url) != null) {
            return false;
        }
        final Matcher path = SITE_PATH.matcher(url);
        if (!path.find()) {
            return false;
        }
        // Read it as a forgiving server would, both as written and with dot segments applied.
        String written = null;
        final Deque<String> resolved = new ArrayDeque<>();
        for (String segment : decodeLeniently(path.group(1)).toLowerCase(Locale.ROOT).split("[/\\\\]")) {
            if (segment.isEmpty() || ".".equals(segment)) {
                continue;
            }
            if (written == null) {
                written = segment;
            }
            if ("..".equals(segment)) {
                resolved.pollLast();
            } else {
                resolved.addLast(segment);
            }
        }
        return isOrderStatusSegment(written) || isOrderStatusSegment(resolved.peekFirst());
    }

    private static boolean isOrderStatusSegment(String segment) {
        return segment != null && ORDER_STATUS_SEGMENT.matcher(segment).matches();
    }

    /** Decodes every well formed {@code %XX} and leaves the rest, only to recognise a path. */
    private static String decodeLeniently(String text) {
        final StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c == '%' && i + 2 < text.length()) {
                final int high = Character.digit(text.charAt(i + 1), 16);
                final int low = Character.digit(text.charAt(i + 2), 16);
                if (high >= 0 && low >= 0) {
                    out.append((char) ((high << 4) | low));
                    i += 2;
                    continue;
                }
            }
            out.append(c);
        }
        return out.toString();
    }

    /**
     * @return the session id when the query names {@code session_id} once and it is well formed,
     *     otherwise {@code null}. Nothing is decoded: a real id needs no encoding.
     */
    private static String sessionId(String rawQuery) {
        if (rawQuery == null) {
            return null;
        }
        String only = null;
        for (String pair : rawQuery.split("&")) {
            final int eq = pair.indexOf('=');
            if (!"session_id".equals(eq < 0 ? pair : pair.substring(0, eq))) {
                continue;
            }
            if (only != null) {
                // Named twice: do not choose between them.
                return null;
            }
            only = eq < 0 ? "" : pair.substring(eq + 1);
        }
        return only != null && only.length() <= MAX_SESSION_ID && SESSION_ID.matcher(only).matches() ? only : null;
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
