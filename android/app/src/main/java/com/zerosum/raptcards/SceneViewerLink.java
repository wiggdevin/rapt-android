package com.zerosum.raptcards;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Parses the one kind of {@code intent://} link the shell will act on: Google Scene Viewer.
 *
 * <p>Android WebView has no WebXR, so the web player's AR button falls back to
 * {@code intent://arvr.google.com/scene-viewer/...#Intent;...;end;}. The page's text is parsed here
 * in pure Java and never handed to {@code Intent.parseUri}. The shell then builds a brand-new
 * intent from the three validated values below, so nothing else the page wrote (extras, flags,
 * type, component, selector) can reach {@code startActivity}.
 */
public final class SceneViewerLink {

    static final String PREFIX = "intent://";
    static final String MARKER = "#Intent;";
    static final String HOST = "arvr.google.com";
    static final Pattern PATH = Pattern.compile("^/scene-viewer(?:/[0-9]+(?:\\.[0-9]+)*)?$");

    static final Set<String> PACKAGES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList("com.google.android.googlequicksearchbox", "com.google.ar.core")));

    /** Hosts a 3D model may be served from. */
    static final Set<String> MODEL_FILE_HOSTS = Collections.singleton(SiteUrl.HOST);

    /** Clean {@code https://arvr.google.com/scene-viewer...} URL to open. */
    public final String dataUrl;

    /** The Google app or ARCore. */
    public final String targetPackage;

    /** A page on the Rapt site to show when Scene Viewer is missing, or {@code null}. */
    public final String fallbackUrl;

    private SceneViewerLink(String dataUrl, String targetPackage, String fallbackUrl) {
        this.dataUrl = dataUrl;
        this.targetPackage = targetPackage;
        this.fallbackUrl = fallbackUrl;
    }

    /** @return the validated link, or {@code null} when the text is anything else. */
    public static SceneViewerLink parse(String raw) {
        if (!SiteUrl.isPlain(raw) || raw.length() > 8192 || !raw.startsWith(PREFIX)) {
            return null;
        }
        final int marker = raw.indexOf(MARKER);
        if (marker < 0 || raw.indexOf('#') != marker || raw.lastIndexOf('#') != marker) {
            return null;
        }
        final String head = raw.substring(PREFIX.length(), marker);
        String tail = raw.substring(marker + MARKER.length());
        if (tail.endsWith(";")) {
            tail = tail.substring(0, tail.length() - 1);
        }
        if (!tail.equals("end") && !tail.endsWith(";end")) {
            return null;
        }

        String scheme = null;
        String targetPackage = null;
        String fallback = null;
        final Set<String> seen = new HashSet<>();
        final String[] parts = tail.split(";", -1);
        for (int i = 0; i < parts.length - 1; i++) {
            final int eq = parts[i].indexOf('=');
            if (eq <= 0) {
                return null;
            }
            final String key = parts[i].substring(0, eq);
            final String value = parts[i].substring(eq + 1);
            if (!seen.add(key)) {
                return null;
            }
            switch (key) {
                case "scheme":
                    scheme = value;
                    break;
                case "package":
                    targetPackage = value;
                    break;
                case "action":
                    if (!"android.intent.action.VIEW".equals(value)) {
                        return null;
                    }
                    break;
                case "category":
                    if (!"android.intent.category.BROWSABLE".equals(value)) {
                        return null;
                    }
                    break;
                case "S.browser_fallback_url":
                    fallback = decode(value);
                    break;
                default:
                    // component, SEL, type, launchFlags, any other extra: refuse the whole link.
                    return null;
            }
        }
        if (!"https".equals(scheme) || targetPackage == null || !PACKAGES.contains(targetPackage)) {
            return null;
        }

        final URI data;
        try {
            data = new URI("https://" + head);
        } catch (URISyntaxException e) {
            return null;
        }
        if (!HOST.equals(data.getRawAuthority()) || data.getRawPath() == null || !PATH.matcher(data.getRawPath()).matches()) {
            return null;
        }
        final String query = data.getRawQuery();
        if (query == null || data.getRawFragment() != null) {
            return null;
        }
        String file = null;
        for (String pair : query.split("&")) {
            if (pair.startsWith("file=")) {
                if (file != null) {
                    return null;
                }
                file = decode(pair.substring("file=".length()));
            }
        }
        if (!isAllowedModelFile(file)) {
            return null;
        }
        return new SceneViewerLink("https://" + HOST + data.getRawPath() + "?" + query, targetPackage, SiteUrl.isSite(fallback) ? fallback : null);
    }

    static boolean isAllowedModelFile(String url) {
        if (!SiteUrl.isPlain(url)) {
            return false;
        }
        for (String host : MODEL_FILE_HOSTS) {
            final String origin = "https://" + host;
            if (url.startsWith(origin + "/") || url.startsWith(origin + ":443/")) {
                return true;
            }
        }
        return false;
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, "UTF-8");
        } catch (IllegalArgumentException | UnsupportedEncodingException e) {
            return null;
        }
    }
}
