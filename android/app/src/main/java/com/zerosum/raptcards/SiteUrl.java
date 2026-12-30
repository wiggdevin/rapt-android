package com.zerosum.raptcards;

import java.util.regex.Pattern;

/**
 * The one definition of "a page on the Rapt site" used by every native rule.
 *
 * <p>It is a strict textual match, not a URL parser, so there is no parser to disagree with the
 * WebView: printable ASCII only, no backslash, and the text must begin with exactly
 * {@code https://raptcards.com} or {@code https://raptcards.com:443} followed by the end of the
 * string or one of {@code / ? #}. That leaves no room for user info, another port, a subdomain, a
 * look-alike host or an upper-case spelling.
 */
public final class SiteUrl {

    public static final String HOST = "raptcards.com";
    public static final String ORIGIN = "https://" + HOST;

    private static final Pattern SITE = Pattern.compile("^https://raptcards\\.com(?::443)?(?:[/?#].*)?$");

    private SiteUrl() {}

    /** Printable ASCII without spaces, control bytes or a backslash. */
    public static boolean isPlain(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c < 0x21 || c > 0x7E || c == '\\') {
                return false;
            }
        }
        return true;
    }

    /** True for any https page on exactly raptcards.com. */
    public static boolean isSite(String url) {
        return isPlain(url) && url.length() <= 4096 && SITE.matcher(url).matches();
    }

    /** True for the web origin of the site, as the WebView reports it for a permission request. */
    public static boolean isSiteOrigin(String origin) {
        return ORIGIN.equals(origin) || (ORIGIN + "/").equals(origin);
    }
}
