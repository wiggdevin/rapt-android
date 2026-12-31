package com.zerosum.raptcards;

import android.content.Intent;
import android.os.Bundle;
import com.getcapacitor.BridgeActivity;
import com.getcapacitor.CapConfig;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONException;
import org.json.JSONObject;

public class MainActivity extends BridgeActivity {

    private static final String CONFIG_ASSET = "capacitor.config.json";

    private RetryMemory retryMemory;
    private OldWebViewScreen oldWebViewScreen;
    private RaptWebChromeClient chromeClient;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        // Validate the launch link and strip it from the intent before Capacitor or any plugin
        // can read the raw value.
        final String intentLink = takeLink(getIntent());
        // A recreated screen goes back to the page it was failing to show.
        final String launchLink = intentLink != null ? intentLink : (String) getLastCustomNonConfigurationInstance();
        if (launchLink != null) {
            // Start on the linked page itself: one page load, and no home page behind it in history.
            config = configStartingAt(launchLink);
        }

        // Local plugins must be registered before the bridge is created in super.onCreate().
        registerPlugin(RaptShellPlugin.class);
        registerPlugin(EmptyPlugins.NoWebView.class);
        registerPlugin(EmptyPlugins.NoCookies.class);
        registerPlugin(EmptyPlugins.NoHttp.class);
        super.onCreate(savedInstanceState);
        if (bridge == null || bridge.getWebView() == null) {
            return;
        }
        retryMemory = new RetryMemory(bridge.getErrorUrl());
        final ShellActions actions = new ShellActions(this, bridge.getWebView());
        oldWebViewScreen = new OldWebViewScreen(this, bridge.getWebView(), actions::openInBrowserOnly);
        final NavigationHandler navigation = new NavigationHandler(
            actions,
            retryMemory,
            ModelHosts.with(BuildConfig.MEDIA_HOST),
            bridge.isMinimumWebViewInstalled()
        );
        // Attached once the bridge exists. WebView callbacks arrive on this same thread, so none
        // can run before these are in place.
        bridge.setWebViewClient(new RaptWebViewClient(bridge, navigation, retryMemory));
        chromeClient = new RaptWebChromeClient(bridge);
        bridge.getWebView().setWebChromeClient(chromeClient);
        // Capacitor has loaded a start path already, except on a WebView below the minimum, where
        // it shows the error page whatever the path says.
        if (launchLink != null && (config == null || !bridge.isMinimumWebViewInstalled())) {
            openLink(launchLink);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        final String link = takeLink(intent);
        super.onNewIntent(intent);
        if (link != null) {
            openLink(link);
        }
    }

    /** The shell asks for the camera itself, so Capacitor is not given the replies to those prompts. */
    @Override
    @SuppressWarnings("deprecation")
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (chromeClient == null || !chromeClient.onPromptClosed(requestCode, grantResults.length == 0)) {
            super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        }
    }

    /**
     * Kept while the screen is recreated (a font size change, for example), in this process only: a
     * card link or a checkout session is never saved.
     *
     * @return the order the old WebView screen offers, else what "Try again" would open, else
     *     {@code null}
     */
    @Override
    @SuppressWarnings("deprecation")
    public Object onRetainCustomNonConfigurationInstance() {
        if (retryMemory == null) {
            return null;
        }
        final String offered = oldWebViewScreen.order();
        return offered != null ? offered : retryMemory.retryTarget(bridge.getWebView().getUrl(), RetryMemory.RETRY_LINK);
    }

    private void openLink(String link) {
        if (bridge == null || bridge.getWebView() == null) {
            return;
        }
        if (bridge.isMinimumWebViewInstalled()) {
            bridge.getWebView().loadUrl(link);
        } else {
            // Capacitor keeps the bundled error page up. The checkout return gets its own screen over
            // it; any other link takes that screen down.
            oldWebViewScreen.show(DeepLinkRouter.orderStatus(link));
        }
    }

    /**
     * Returns the validated App Link carried by the intent, if any, and always removes the raw data
     * from the intent.
     */
    private static String takeLink(Intent intent) {
        if (intent == null || intent.getData() == null) {
            return null;
        }
        final String raw = intent.getDataString();
        final boolean isView = Intent.ACTION_VIEW.equals(intent.getAction());
        intent.setData(null);
        return isView ? DeepLinkRouter.resolve(raw) : null;
    }

    /** Where the bundled Capacitor config is read from. A test makes this fail. */
    InputStream openConfig() throws IOException {
        return getAssets().open(CONFIG_ASSET);
    }

    /**
     * The bundled Capacitor config with its start path set to the link. Capacitor offers no setter
     * for this on a config read from assets, only this JSON constructor.
     *
     * @return the config, or {@code null} to let Capacitor read its default
     */
    @SuppressWarnings("deprecation")
    private CapConfig configStartingAt(String link) {
        try (InputStream in = openConfig()) {
            final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            final byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) != -1) {
                bytes.write(buffer, 0, read);
            }
            final JSONObject json = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            json.getJSONObject("server").put("appStartPath", link.substring(SiteUrl.ORIGIN.length()));
            return new CapConfig(getAssets(), json);
        } catch (IOException | JSONException e) {
            return null;
        }
    }
}
