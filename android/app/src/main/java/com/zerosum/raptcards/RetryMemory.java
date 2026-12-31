package com.zerosum.raptcards;

/**
 * Remembers the last Rapt page the WebView tried to open, so "Try again" on the bundled error page
 * returns to that page (for example a scanned card) instead of the home page.
 *
 * <p>Held in memory only: never written to disk or logged, because a card link contains the card
 * code. Pure Java so the rules run as plain JVM unit tests.
 */
public final class RetryMemory {

    /** The link on the bundled error page. A tap on it is the retry request. */
    public static final String RETRY_LINK = SiteUrl.ORIGIN + "/";

    private final String errorPageUrl;
    private String destination;

    public RetryMemory(String errorPageUrl) {
        this.errorPageUrl = errorPageUrl;
    }

    /** Call for every page the main frame starts or fails to load. */
    public void onPageStarted(String url) {
        if (url == null || isErrorPage(url)) {
            // Showing the error page must not forget where the user was going.
            return;
        }
        destination = reopenable(url);
    }

    /** What may be opened again for a page: the order-status rule applies here too. */
    private static String reopenable(String url) {
        final String order = DeepLinkRouter.orderStatus(url);
        if (order != null) {
            return order;
        }
        return isRaptPage(url) && !DeepLinkRouter.imitatesOrderStatus(url) ? url : null;
    }

    public boolean isErrorPage(String url) {
        return errorPageUrl != null && url != null && (url.equals(errorPageUrl) || url.startsWith(errorPageUrl + "?") || url.startsWith(errorPageUrl + "#"));
    }

    /**
     * @param currentUrl the page the WebView is showing
     * @param requestedUrl the link that was tapped
     * @return the page to reload, or {@code null} when this navigation is not a retry or there is
     *     nothing better than the tapped link
     */
    public String retryTarget(String currentUrl, String requestedUrl) {
        if (!isErrorPage(currentUrl) || !RETRY_LINK.equals(requestedUrl)) {
            return null;
        }
        if (destination == null || destination.equals(RETRY_LINK)) {
            return null;
        }
        return destination;
    }

    static boolean isRaptPage(String url) {
        return SiteUrl.isSite(url);
    }
}
