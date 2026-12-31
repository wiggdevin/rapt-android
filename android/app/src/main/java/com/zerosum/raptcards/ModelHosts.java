package com.zerosum.raptcards;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Hosts a 3D model may be served from: the site, plus at most one media host set at build time
 * ({@code RAPT_MEDIA_HOST}, see docs/RELEASE.md). Exact names only.
 */
public final class ModelHosts {

    /** The site alone: the default when no media host is configured. */
    public static final Set<String> DEFAULT = Collections.singleton(SiteUrl.HOST);

    private static final Pattern HOST = Pattern.compile("^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}$");

    private ModelHosts() {}

    /** @throws IllegalArgumentException when the configured value is not one exact host name */
    public static Set<String> with(String mediaHost) {
        if (mediaHost == null || mediaHost.isEmpty()) {
            return DEFAULT;
        }
        if (mediaHost.length() > 253 || !HOST.matcher(mediaHost).matches()) {
            throw new IllegalArgumentException("RAPT_MEDIA_HOST must be one lowercase host name");
        }
        return Collections.unmodifiableSet(new HashSet<>(Arrays.asList(SiteUrl.HOST, mediaHost)));
    }
}
