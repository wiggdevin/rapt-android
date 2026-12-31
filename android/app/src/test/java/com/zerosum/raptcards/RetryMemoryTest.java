package com.zerosum.raptcards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RetryMemoryTest {

    private static final String ERROR = "https://localhost/offline.html";
    private static final String CARD = "https://raptcards.com/c/abc123";

    @Test
    public void retryReturnsToTheCardThatFailed() {
        RetryMemory memory = new RetryMemory(ERROR);
        memory.onPageStarted(CARD);
        memory.onPageStarted(ERROR);
        assertEquals(CARD, memory.retryTarget(ERROR, RetryMemory.RETRY_LINK));
        // A second failure and retry still goes to the card.
        memory.onPageStarted(CARD);
        memory.onPageStarted(ERROR + "?x=1");
        assertEquals(CARD, memory.retryTarget(ERROR + "?x=1", RetryMemory.RETRY_LINK));
    }

    @Test
    public void onlyTheErrorPageRetryLinkIsRedirected() {
        RetryMemory memory = new RetryMemory(ERROR);
        memory.onPageStarted(CARD);
        assertNull(memory.retryTarget(CARD, RetryMemory.RETRY_LINK));
        assertNull(memory.retryTarget("https://raptcards.com/shop", RetryMemory.RETRY_LINK));
        assertNull(memory.retryTarget(ERROR, "https://raptcards.com/shop"));
        assertNull(memory.retryTarget(ERROR, "https://evil.example/"));
        assertNull(memory.retryTarget(null, RetryMemory.RETRY_LINK));
        assertNull(memory.retryTarget("https://localhost/offline.html.evil", RetryMemory.RETRY_LINK));
    }

    @Test
    public void nothingRememberedMeansTheLinkLoadsNormally() {
        RetryMemory memory = new RetryMemory(ERROR);
        assertNull(memory.retryTarget(ERROR, RetryMemory.RETRY_LINK));
        memory.onPageStarted(RetryMemory.RETRY_LINK);
        memory.onPageStarted(ERROR);
        assertNull(memory.retryTarget(ERROR, RetryMemory.RETRY_LINK));
    }

    @Test
    public void onlyRaptPagesAreRemembered() {
        RetryMemory memory = new RetryMemory(ERROR);
        memory.onPageStarted(CARD);
        memory.onPageStarted("https://evil.example/c/abc");
        memory.onPageStarted(ERROR);
        assertNull(memory.retryTarget(ERROR, RetryMemory.RETRY_LINK));

        assertTrue(RetryMemory.isRaptPage("https://raptcards.com/e/tok?x=1"));
        assertFalse(RetryMemory.isRaptPage("https://shop.raptcards.com/"));
        assertFalse(RetryMemory.isRaptPage("https://.raptcards.com/"));
        assertFalse(RetryMemory.isRaptPage("https://evil.example\\@raptcards.com/c/abc"));
        assertFalse(RetryMemory.isRaptPage("http://raptcards.com/c/abc"));
        assertFalse(RetryMemory.isRaptPage("https://user@raptcards.com/c/abc"));
        assertFalse(RetryMemory.isRaptPage("https://raptcards.com.evil.example/"));
        assertFalse(RetryMemory.isRaptPage("about:blank"));
        assertFalse(RetryMemory.isRaptPage("not a url"));
    }

    /** What the app reloads by itself goes through the router, as a link from another app does. */
    @Test
    public void anOrderStatusAddressIsRebuiltBeforeItIsReplayed() {
        final String order = "https://raptcards.com/order-status/";
        final RetryMemory memory = new RetryMemory(ERROR);
        memory.onPageStarted(order + "?session_id=bad&next=x#top");
        assertEquals(order, memory.retryTarget(ERROR, RetryMemory.RETRY_LINK));
        memory.onPageStarted("https://raptcards.com/order-status?lang=en&session_id=cs_test_A#top");
        assertEquals(order + "?session_id=cs_test_A", memory.retryTarget(ERROR, RetryMemory.RETRY_LINK));
        memory.onPageStarted(order + "?session_id=cs_test_A&session_id=cs_live_B");
        assertEquals(order, memory.retryTarget(ERROR, RetryMemory.RETRY_LINK));
        // A card page is replayed as it was.
        memory.onPageStarted("https://raptcards.com/c/SAMPLE_1?src=nfc#play");
        assertEquals("https://raptcards.com/c/SAMPLE_1?src=nfc#play", memory.retryTarget(ERROR, RetryMemory.RETRY_LINK));
    }

    @Test
    public void worksWithoutAnErrorPage() {
        RetryMemory memory = new RetryMemory(null);
        memory.onPageStarted(CARD);
        assertFalse(memory.isErrorPage(CARD));
        assertNull(memory.retryTarget(CARD, RetryMemory.RETRY_LINK));
    }

    @Test
    public void theLatestCardWins() {
        RetryMemory memory = new RetryMemory(ERROR);
        memory.onPageStarted(CARD);
        memory.onPageStarted("https://raptcards.com/c/second");
        memory.onPageStarted(null);
        memory.onPageStarted(ERROR + "#top");
        assertEquals("https://raptcards.com/c/second", memory.retryTarget(ERROR + "#top", RetryMemory.RETRY_LINK));
    }
}
