package com.zerosum.raptcards;

import android.webkit.GeolocationPermissions;
import android.webkit.PermissionRequest;
import com.getcapacitor.Bridge;
import com.getcapacitor.BridgeWebChromeClient;

/**
 * Capacitor's default grants the camera to whichever origin asks once the app holds the
 * permission. This narrows it to the Rapt origin and turns location off entirely.
 */
public class RaptWebChromeClient extends BridgeWebChromeClient {

    public RaptWebChromeClient(Bridge bridge) {
        super(bridge);
    }

    @Override
    public void onPermissionRequest(final PermissionRequest request) {
        final String origin = request.getOrigin() == null ? null : request.getOrigin().toString();
        if (!CameraPolicy.mayGrant(origin, request.getResources())) {
            request.deny();
            return;
        }
        // Capacitor shows the Android runtime prompt, then grants or denies this request.
        super.onPermissionRequest(request);
    }

    @Override
    public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
        callback.invoke(origin, false, false);
    }
}
