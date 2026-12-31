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
    /** The order-status address loaded in place of a link, until a page shows. */
    private String rewriting;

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
        return handle(url, mainFrame, false);
    }

    /** @param redirect true when this is, or may be, the site redirecting a load */
    boolean handle(String url, boolean mainFrame, boolean redirect) {
        if (mainFrame) {
            // The order-status page first: the same rule as for a link from another app.
            final String order = DeepLinkRouter.orderStatus(url);
            if (order != null) {
                return handleOrderStatus(url, order, redirect);
            }
            if (DeepLinkRouter.imitatesOrderStatus(url)) {
                return true;
            }
        }
        switch (NavigationPolicy.decide(url, mainFrame, modelHosts)) {
            case IN_APP:
                return mainFrame && handleSitePage(url);
            case BROWSER:
                actions.openBrowser(url);
                return true;
            case SCENE_VIEWER:
                final SceneViewerLink link = SceneViewerLink.parse(url, modelHosts);
                if (!actions.openSceneViewer(link) && link.fallbackUrl != null) {
                    loadFallback(link.fallbackUrl);
                }
                return true;
            case BLOCK:
            default:
                return true;
        }
    }

    /** A page the app is showing: a redirect from here on is a new one. */
    void onPageShown() {
        rewriting = null;
    }

    private boolean handleOrderStatus(String url, String page, boolean redirect) {
        if (!webViewSupported) {
            actions.openBrowser(page);
            return true;
        }
        // The address just loaded in place of a link has led the site to redirect back to another
        // spelling of itself. Replacing it again would loop, so the site's redirect stands.
        final boolean bounced = redirect && page.equals(rewriting);
        rewriting = null;
        if (bounced || page.equals(url)) {
            return false;
        }
        rewriting = page;
        actions.loadInApp(page);
        return true;
    }

    private void loadFallback(String url) {
        final String order = DeepLinkRouter.orderStatus(url);
        if (order != null) {
            actions.loadInApp(order);
        } else if (!DeepLinkRouter.imitatesOrderStatus(url)) {
            actions.loadInApp(url);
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
