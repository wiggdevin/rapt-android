package com.zerosum.raptcards;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Parses the one kind of {@code intent://} link the shell will act on: Google Scene Viewer.
 *
 * <p>Android WebView has no WebXR, so the web player's AR button falls back to
 * {@code intent://arvr.google.com/scene-viewer/...#Intent;...;end;}. The page's text is parsed here
 * in pure Java and never handed to {@code Intent.parseUri}. The shell then builds a brand-new
 * intent from the validated values below, so nothing else the page wrote (extras, flags, type,
 * component, selector, or an unknown query parameter) can reach {@code startActivity}.
 */
public final class SceneViewerLink {

    static final String PREFIX = "intent://";
    static final String MARKER = "#Intent;";
    static final String HOST = "arvr.google.com";
    static final Pattern PATH = Pattern.compile("^/scene-viewer(?:/[0-9]+(?:\\.[0-9]+)*)?$");

    static final Set<String> PACKAGES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList("com.google.android.googlequicksearchbox", "com.google.ar.core")));

    /** Longest link considered. */
    static final int MAX_LENGTH = 8192;

    private static final Set<String> MODES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList("3d_preferred", "3d_only", "ar_preferred", "ar_only")));

    /** Letters, digits, spaces and light punctuation: no slash or colon, so a title cannot carry a link. */
    private static final Pattern TITLE = Pattern.compile("^[\\p{L}\\p{M}\\p{N} .,!?'&()-]{1,80}$");

    /** Plain path segments ending in a model file name. No escapes, dot segments, query or fragment. */
    private static final Pattern MODEL_PATH = Pattern.compile("^(?:/[A-Za-z0-9_+~-][A-Za-z0-9._+~-]*)+\\.(?:glb|gltf)$");

    /** Card and entitlement links, in any letter case. These must never leave the app. */
    private static final Pattern CARD_PATH = Pattern.compile("^/[ceCE]/.*$");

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
    public static SceneViewerLink parse(String raw, Set<String> modelHosts) {
        if (!SiteUrl.isPlain(raw) || raw.length() > MAX_LENGTH || !raw.startsWith(PREFIX)) {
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
                    fallback = PercentCoding.decode(value);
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
        final String cleanQuery = rebuildQuery(query, modelHosts);
        if (cleanQuery == null) {
            return null;
        }
        return new SceneViewerLink("https://" + HOST + data.getRawPath() + "?" + cleanQuery, targetPackage, SiteUrl.isSite(fallback) ? fallback : null);
    }

    /**
     * Parses every pair and writes a new query from the parsed values. One unknown, repeated,
     * encoded or differently cased key, or one bad value, refuses the whole link.
     */
    private static String rebuildQuery(String query, Set<String> modelHosts) {
        final Map<String, String> values = new LinkedHashMap<>();
        for (String pair : query.split("&", -1)) {
            final int eq = pair.indexOf('=');
            if (eq <= 0) {
                return null;
            }
            final String key = pair.substring(0, eq);
            final String value = PercentCoding.decode(pair.substring(eq + 1));
            final String clean = value == null ? null : cleanValue(key, value, modelHosts);
            if (clean == null || values.put(key, clean) != null) {
                return null;
            }
        }
        if (!values.containsKey("file")) {
            return null;
        }
        final StringBuilder out = new StringBuilder();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            out.append(out.length() == 0 ? "" : "&").append(entry.getKey()).append('=').append(PercentCoding.encode(entry.getValue()));
        }
        return out.toString();
    }

    private static String cleanValue(String key, String value, Set<String> modelHosts) {
        switch (key) {
            case "file":
                return cleanModelFile(value, modelHosts);
            case "mode":
                return MODES.contains(value) ? value : null;
            case "resizable":
            case "enable_vertical_placement":
                return "true".equals(value) || "false".equals(value) ? value : null;
            case "title":
                return TITLE.matcher(value).matches() ? value : null;
            default:
                // link, sound and anything else would hand another URL to the viewer.
                return null;
        }
    }

    /** @return the model URL without a default port, or {@code null} when it is not allowed. */
    static String cleanModelFile(String url, Set<String> modelHosts) {
        for (String host : modelHosts) {
            final String origin = "https://" + host;
            for (String prefix : new String[] { origin + "/", origin + ":443/" }) {
                if (url.startsWith(prefix)) {
                    final String path = url.substring(prefix.length() - 1);
                    return MODEL_PATH.matcher(path).matches() && !CARD_PATH.matcher(path).matches() ? origin + path : null;
                }
            }
        }
        return null;
    }
}
