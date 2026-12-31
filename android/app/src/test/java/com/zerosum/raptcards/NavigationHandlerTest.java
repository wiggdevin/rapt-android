package com.zerosum.raptcards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class NavigationHandlerTest {

    private static final String ERROR = "https://localhost/offline.html";
    private static final String CARD = "https://raptcards.com/c/abc123";
    private static final String BLOCKED = "intent://evil.example/#Intent;scheme=https;S.browser_fallback_url=https%3A%2F%2Fraptcards.com%2F;end;";
    private static final String VIEWER_WITH_FALLBACK = SceneViewerLinkTest.GOOD.replace(";end;", ";S.browser_fallback_url=https%3A%2F%2Fraptcards.com%2Fhelp;end;");

    /** Records every side effect. */
    private static final class Recorder implements NavigationHandler.Actions {

        final List<String> calls = new ArrayList<>();
        String current = CARD;
        boolean viewerInstalled = true;

        @Override
        public String currentUrl() {
            return current;
        }

        @Override
        public void loadInApp(String url) {
            calls.add("app " + url);
        }

        @Override
        public void openBrowser(String url) {
            calls.add("browser " + url);
        }

        @Override
        public boolean openSceneViewer(SceneViewerLink link) {
            calls.add("viewer " + link.targetPackage);
            return viewerInstalled;
        }
    }

    private final Recorder actions = new Recorder();
    private final RetryMemory memory = new RetryMemory(ERROR);
    private final NavigationHandler handler = new NavigationHandler(actions, memory, ModelHosts.DEFAULT, true);

    private void didNothing() {
        assertEquals(Collections.emptyList(), actions.calls);
    }

    @Test
    public void sitePagesLoadInPlace() {
        assertFalse(handler.handle("https://raptcards.com/shop", true));
        didNothing();
    }

    @Test
    public void aRefusedLinkIsConsumedWithNoSideEffect() {
        for (String url : new String[] { BLOCKED, "data:text/html,x", "tel:+15555550100", "http://raptcards.com/", "", null }) {
            assertTrue(String.valueOf(url), handler.handle(url, true));
        }
        didNothing();
    }

    @Test
    public void otherSitesOpenInTheBrowser() {
        assertTrue(handler.handle("https://example.com/pay", true));
        assertEquals(Arrays.asList("browser https://example.com/pay"), actions.calls);
    }

    @Test
    public void framesNeverLaunchAnything() {
        assertFalse(handler.handle("https://raptcards.com/frame", false));
        assertTrue(handler.handle("https://example.com/", false));
        assertTrue(handler.handle(VIEWER_WITH_FALLBACK, false));
        assertTrue(handler.handle(BLOCKED, false));
        // Not even the retry link, which only the main frame may use.
        memory.onPageStarted(CARD);
        actions.current = ERROR;
        assertFalse(handler.handle(RetryMemory.RETRY_LINK, false));
        didNothing();
    }

    @Test
    public void theFallbackLoadsInTheAppAndOnlyWhenTheViewerIsMissing() {
        assertTrue(handler.handle(VIEWER_WITH_FALLBACK, true));
        assertEquals(Arrays.asList("viewer com.google.ar.core"), actions.calls);

        actions.calls.clear();
        actions.viewerInstalled = false;
        assertTrue(handler.handle(VIEWER_WITH_FALLBACK, true));
        assertEquals(Arrays.asList("viewer com.google.ar.core", "app https://raptcards.com/help"), actions.calls);

        actions.calls.clear();
        assertTrue(handler.handle(SceneViewerLinkTest.GOOD, true));
        assertEquals(Arrays.asList("viewer com.google.ar.core"), actions.calls);
    }

    @Test
    public void tryAgainReopensTheCard() {
        memory.onPageStarted(CARD);
        actions.current = ERROR;
        assertTrue(handler.handle(RetryMemory.RETRY_LINK, true));
        assertEquals(Arrays.asList("app " + CARD), actions.calls);
    }

    private static final String ORDER = "https://raptcards.com/order-status/";
    private static final String PAID = ORDER + "?session_id=cs_test_A";

    /** The page asks for {@code link}; the app must consume it and load {@code loaded} instead. */
    private void replaced(String link, String loaded) {
        actions.calls.clear();
        handler.onPageShown();
        assertTrue(link, handler.handle(link, true));
        assertEquals(link, Arrays.asList("app " + loaded), actions.calls);
    }

    @Test
    public void anOrderStatusLinkInThePageLosesItsExtraValues() {
        replaced(PAID + "&other=B#bar", PAID);
        replaced(ORDER + "?next=x&session_id=cs_test_A", PAID);
        replaced("https://raptcards.com/order-status?session_id=cs_test_A", PAID);
        replaced(PAID + "#top", PAID);
        replaced(ORDER + "?utm_source=mail", ORDER);
    }

    @Test
    public void anOrderStatusLinkWithDuplicateOrInvalidIdsOpensTheLookup() {
        replaced(PAID + "&session_id=cs_live_B", ORDER);
        replaced(PAID + "&session_id=cs_test_A", ORDER);
        replaced(ORDER + "?session_id=bad&next=x#top", ORDER);
        replaced(ORDER + "?session_id=", ORDER);
    }

    @Test
    public void anOrderStatusLinkThatAlreadyKeepsTheRuleLoadsInPlace() {
        for (String url : new String[] { ORDER, PAID }) {
            assertFalse(url, handler.handle(url, true));
            assertFalse(url, handler.handle(url, true, true));
        }
        didNothing();
    }

    @Test
    public void anImitationOfTheOrderStatusPageLoadsNothing() {
        for (String url : new String[] {
            "https://raptcards.com/order-status%2F",
            "https://raptcards.com/order-status/extra",
            "https://raptcards.com/order%2Dstatus/?session_id=cs_test_A",
            "https://raptcards.com//order-status/",
        }) {
            assertTrue(url, handler.handle(url, true));
            assertTrue(url, handler.handle(url, true, true));
        }
        didNothing();
    }

    /** A site that drops the slash answers the rebuilt address with a redirect to another spelling. */
    @Test
    public void aSiteRedirectBackToTheSamePageCannotLoop() {
        final String unslashed = "https://raptcards.com/order-status?session_id=cs_test_A";
        assertTrue(handler.handle(unslashed, true, true));
        assertEquals(Arrays.asList("app " + PAID), actions.calls);
        actions.calls.clear();
        // Loading it redirects again: that one is left alone.
        assertFalse(handler.handle(unslashed, true, true));
        didNothing();
        // Once a page shows, a redirect is a new one.
        handler.onPageShown();
        assertTrue(handler.handle(unslashed, true, true));
        handler.onPageShown();
        actions.calls.clear();
        assertTrue(handler.handle(unslashed, true, true));
        assertEquals(Arrays.asList("app " + PAID), actions.calls);
    }

    @Test
    public void aTapIsAlwaysReplacedEvenBeforeThePageShows() {
        for (int tap = 0; tap < 3; tap++) {
            assertTrue(handler.handle(PAID + "&x=1", true));
        }
        assertEquals(Arrays.asList("app " + PAID, "app " + PAID, "app " + PAID), actions.calls);
    }

    @Test
    public void tryAgainReopensOnlyWhatTheRuleKeeps() {
        memory.onPageStarted(PAID + "&next=x#top");
        memory.onPageStarted(ERROR);
        actions.current = ERROR;
        assertTrue(handler.handle(RetryMemory.RETRY_LINK, true));
        assertEquals(Arrays.asList("app " + PAID), actions.calls);
    }

    @Test
    public void aViewerFallbackFollowsTheSameRule() {
        actions.viewerInstalled = false;
        final String noisy = SceneViewerLinkTest.GOOD.replace(";end;", ";S.browser_fallback_url=https%3A%2F%2Fraptcards.com%2Forder-status%2F%3Fnext%3Dx;end;");
        assertTrue(handler.handle(noisy, true));
        assertEquals(Arrays.asList("viewer com.google.ar.core", "app " + ORDER), actions.calls);

        actions.calls.clear();
        final String imitation = SceneViewerLinkTest.GOOD.replace(";end;", ";S.browser_fallback_url=https%3A%2F%2Fraptcards.com%2Forder-status%2Fextra;end;");
        assertTrue(handler.handle(imitation, true));
        assertEquals(Arrays.asList("viewer com.google.ar.core"), actions.calls);
    }

    @Test
    public void framesAreNotThePage() {
        assertFalse(handler.handle(PAID + "&x=1", false));
        assertFalse(handler.handle("https://raptcards.com/order-status/extra", false));
        didNothing();
    }

    @Test
    public void anOldWebViewGetsTheRebuiltAddressInTheBrowser() {
        final NavigationHandler old = new NavigationHandler(actions, memory, ModelHosts.DEFAULT, false);
        assertTrue(old.handle(PAID + "&x=1", true));
        assertEquals(Arrays.asList("browser " + PAID), actions.calls);
    }

    @Test
    public void anOldWebViewSendsTheSiteToTheBrowser() {
        final NavigationHandler old = new NavigationHandler(actions, memory, ModelHosts.DEFAULT, false);
        assertTrue(old.handle(RetryMemory.RETRY_LINK, true));
        assertEquals(Arrays.asList("browser " + RetryMemory.RETRY_LINK), actions.calls);
    }
}
