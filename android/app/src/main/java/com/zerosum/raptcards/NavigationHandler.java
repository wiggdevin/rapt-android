package com.zerosum.raptcards;

import java.util.Set;

/**
 * Carries out {@link NavigationPolicy}: the only place that turns a link in the page into an
 * action. Pure Java, with the Android side behind {@link Actions}, so every branch is unit tested.
 */
public final class NavigationHandler {

    /** What the shell can do. Implemented by {@link ShellActions}. */
    public interface Actions {
        /** Address of the page now shown. */
        String currentUrl();

        void loadInApp(String url);

        void openBrowser(String url);

        /** @return false when no app could open the link */
        boolean openSceneViewer(SceneViewerLink link);
    }

    private final Actions actions;
    private final RetryMemory retryMemory;
    private final Set<String> modelHosts;
    private final boolean webViewSupported;

    /**
     * @param webViewSupported false when the system WebView is older than the configured minimum.
     *     The site then opens in the browser, because an old WebView cannot limit the native
     *     bridge to one origin.
     */
    public NavigationHandler(Actions actions, RetryMemory retryMemory, Set<String> modelHosts, boolean webViewSupported) {
        this.actions = actions;
        this.retryMemory = retryMemory;
        this.modelHosts = modelHosts;
        this.webViewSupported = webViewSupported;
    }

    /** @return true when the WebView must not load the link itself */
    public boolean handle(String url, boolean mainFrame) {
        switch (NavigationPolicy.decide(url, mainFrame, modelHosts)) {
            case IN_APP:
                return mainFrame && handleSitePage(url);
            case BROWSER:
                actions.openBrowser(url);
                return true;
            case SCENE_VIEWER:
                final SceneViewerLink link = SceneViewerLink.parse(url, modelHosts);
                if (!actions.openSceneViewer(link) && link.fallbackUrl != null) {
                    // The app starts this load itself, so an order-status address is rebuilt first.
                    final String order = DeepLinkRouter.orderStatus(link.fallbackUrl);
                    actions.loadInApp(order != null ? order : link.fallbackUrl);
                }
                return true;
            case BLOCK:
            default:
                return true;
        }
    }

    private boolean handleSitePage(String url) {
        if (!webViewSupported) {
            actions.openBrowser(url);
            return true;
        }
        final String retry = retryMemory.retryTarget(actions.currentUrl(), url);
        if (retry == null) {
            return false;
        }
        actions.loadInApp(retry);
        return true;
    }
}
