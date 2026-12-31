package com.zerosum.raptcards;

import android.Manifest;
import android.content.Context;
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
 */
public class RaptWebChromeClient extends BridgeWebChromeClient {

    private final Context context;
    /** A camera request or a capture input is waiting for the answer to Android's prompt. */
    private boolean prompting;

    public RaptWebChromeClient(Bridge bridge) {
        super(bridge);
        context = bridge.getContext();
    }

    @Override
    public void onPermissionRequest(final PermissionRequest request) {
        final String origin = request.getOrigin() == null ? null : request.getOrigin().toString();
        if (!CameraPolicy.mayGrant(origin, request.getResources())) {
            request.deny();
        } else if (holdsCamera()) {
            // Answered here: Capacitor remembers one request, so of two made together it would
            // answer the second twice and the first never.
            request.grant(request.getResources());
        } else if (prompting) {
            // Android cancels a second prompt with an empty answer, which Capacitor reads as a yes.
            request.deny();
        } else {
            prompting = true;
            // Capacitor shows the Android runtime prompt, then grants or denies this request.
            super.onPermissionRequest(new Prompted(request));
        }
    }

    /**
     * A file input that captures a photo or video asks for the camera permission too, through the
     * same single slot in Capacitor, so it takes its turn with the page's own requests.
     */
    @Override
    public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> files, FileChooserParams params) {
        // Capacitor's own condition for asking. Any other input opens the file picker without it.
        final List<String> types = Arrays.asList(params.getAcceptTypes());
        final boolean captures = params.isCaptureEnabled() && (types.contains("image/*") || types.contains("video/*"));
        if (!captures || holdsCamera()) {
            return super.onShowFileChooser(webView, files, params);
        }
        if (prompting) {
            files.onReceiveValue(null);
            return true;
        }
        prompting = true;
        return super.onShowFileChooser(
            webView,
            chosen -> {
                prompting = false;
                files.onReceiveValue(chosen);
            },
            params
        );
    }

    @Override
    public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
        callback.invoke(origin, false, false);
    }

    private boolean holdsCamera() {
        return context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    /** The request as Capacitor gets it, so that this client learns when the prompt is answered. */
    private final class Prompted extends PermissionRequest {

        private final PermissionRequest request;

        Prompted(PermissionRequest request) {
            this.request = request;
        }

        @Override
        public Uri getOrigin() {
            return request.getOrigin();
        }

        @Override
        public String[] getResources() {
            return request.getResources();
        }

        @Override
        public void grant(String[] resources) {
            prompting = false;
            // Capacitor also says yes when Android cancels its prompt, so ask Android itself.
            if (holdsCamera()) {
                request.grant(resources);
            } else {
                request.deny();
            }
        }

        @Override
        public void deny() {
            prompting = false;
            request.deny();
        }
    }
}
