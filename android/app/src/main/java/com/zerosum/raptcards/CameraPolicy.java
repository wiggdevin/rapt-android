package com.zerosum.raptcards;

/** Which web origins may use the camera through the WebView. */
public final class CameraPolicy {

    /** Value of {@code android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE}. */
    static final String VIDEO_CAPTURE = "android.webkit.resource.VIDEO_CAPTURE";

    private CameraPolicy() {}

    /**
     * Video capture only, and only for the top-level Rapt origin. An embedded frame from another
     * origin, a subdomain, and any request that also asks for the microphone or another resource
     * are all denied.
     */
    public static boolean mayGrant(String origin, String[] resources) {
        if (!SiteUrl.isSiteOrigin(origin) || resources == null || resources.length != 1) {
            return false;
        }
        return VIDEO_CAPTURE.equals(resources[0]);
    }
}
