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

    @Test
    public void anOldWebViewSendsTheSiteToTheBrowser() {
        final NavigationHandler old = new NavigationHandler(actions, memory, ModelHosts.DEFAULT, false);
        assertTrue(old.handle(RetryMemory.RETRY_LINK, true));
        assertEquals(Arrays.asList("browser " + RetryMemory.RETRY_LINK), actions.calls);
    }

    private static final String ORDER = "https://raptcards.com/order-status/";

    /** Pages on the site's own host move around that host as they like. */
    @Test
    public void theSitesOwnOrderStatusNavigationsAreNotRewrittenOrRefused() {
        for (String url : new String[] {
            ORDER + "?session_id=bad&next=x#top",
            ORDER + "?email=a%40example.com",
            ORDER + "extra",
            "https://raptcards.com/order-status?session_id=cs_test_A",
        }) {
            assertFalse(url, handler.handle(url, true));
        }
        didNothing();
    }

    @Test
    public void aViewerFallbackToTheOrderStatusPageIsRebuilt() {
        actions.viewerInstalled = false;
        final String link = SceneViewerLinkTest.GOOD.replace(";end;", ";S.browser_fallback_url=https%3A%2F%2Fraptcards.com%2Forder-status%2F%3Fnext%3Dx;end;");
        assertTrue(handler.handle(link, true));
        assertEquals(Arrays.asList("viewer com.google.ar.core", "app " + ORDER), actions.calls);
    }
}
