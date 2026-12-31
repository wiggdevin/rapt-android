package com.zerosum.raptcards;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.webkit.GeolocationPermissions;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebView;
import com.getcapacitor.Bridge;
import com.getcapacitor.BridgeWebChromeClient;
import java.util.Arrays;
import java.util.List;

/**
 * Capacitor's default grants the camera to whichever origin asks once the app holds the
 * permission. This narrows it to the Rapt origin and turns location off entirely.
 *
 * <p>It also asks Android for the camera itself. Capacitor remembers one waiting request, reads a
 * cancelled prompt as a yes and cannot tell whose answer arrived. So a prompt here belongs to one
 * request: it opens with a code of its own and closes when Android replies to that code
 * ({@link #onPromptClosed}). Until then nothing else that needs the camera is served.
 */
public class RaptWebChromeClient extends BridgeWebChromeClient {

    /** What to do with a prompt's answer. */
    private interface Reply {
        void give(boolean allowed);
    }

    /** Counted for the whole process, so a rebuilt screen never takes an old prompt's reply. */
    private static int lastPrompt;

    private final Activity activity;
    /** The code of the camera prompt that is up, or 0. */
    private int openPrompt;
    /** What the reply is for. {@code null} when nothing waits for it any more. */
    private Reply waiting;
    /** The page's request behind {@link #waiting}, or {@code null} for a file input. */
    private PermissionRequest asker;

    public RaptWebChromeClient(Bridge bridge) {
        super(bridge);
        activity = bridge.getActivity();
    }

    @Override
    public void onPermissionRequest(final PermissionRequest request) {
        final String origin = request.getOrigin() == null ? null : request.getOrigin().toString();
        if (!CameraPolicy.mayGrant(origin, request.getResources()) || openPrompt != 0) {
            request.deny();
        } else if (holdsCamera()) {
            request.grant(request.getResources());
        } else {
            prompt(request, allowed -> {
                if (allowed) {
                    request.grant(request.getResources());
                } else {
                    request.deny();
                }
            });
        }
    }

    /** The prompt stays up, but its answer no longer goes anywhere. */
    @Override
    public void onPermissionRequestCanceled(PermissionRequest request) {
        if (request == asker) {
            asker = null;
            waiting = null;
        }
    }

    /**
     * A file input that captures a photo or video needs the camera permission too, so it takes its
     * turn with the page's own requests. Capacitor gets it only once the app holds the permission.
     */
    @Override
    public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> files, FileChooserParams params) {
        // Capacitor's own condition for using the camera. Any other input opens the file picker.
        final List<String> types = Arrays.asList(params.getAcceptTypes());
        if (!params.isCaptureEnabled() || !(types.contains("image/*") || types.contains("video/*"))) {
            return super.onShowFileChooser(webView, files, params);
        }
        if (openPrompt != 0) {
            files.onReceiveValue(null);
        } else if (holdsCamera()) {
            super.onShowFileChooser(webView, files, params);
        } else {
            prompt(null, allowed -> {
                if (allowed) {
                    super.onShowFileChooser(webView, files, params);
                } else {
                    files.onReceiveValue(null);
                }
            });
        }
        return true;
    }

    @Override
    public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
        callback.invoke(origin, false, false);
    }

    /**
     * Takes every permission reply the screen gets. Android sends an empty one for a prompt it
     * cancelled, which is a no even if the app holds the camera by then. After any other reply,
     * whether the camera was allowed is asked of Android and not read from the reply.
     *
     * @return whether the reply was to this client's prompt
     */
    boolean onPromptClosed(int requestCode, boolean cancelled) {
        if (openPrompt == 0 || requestCode != openPrompt) {
            return false;
        }
        final Reply then = waiting;
        openPrompt = 0;
        waiting = null;
        asker = null;
        if (then != null) {
            then.give(!cancelled && holdsCamera());
        }
        return true;
    }

    private void prompt(PermissionRequest from, Reply then) {
        asker = from;
        waiting = then;
        // Set first: Android replies before this returns when another prompt is already up.
        openPrompt = ++lastPrompt;
        activity.requestPermissions(new String[] { Manifest.permission.CAMERA }, openPrompt);
    }

    private boolean holdsCamera() {
        return activity.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }
}
