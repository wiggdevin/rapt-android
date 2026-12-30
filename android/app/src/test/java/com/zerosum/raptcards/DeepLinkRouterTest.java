package com.zerosum.raptcards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class DeepLinkRouterTest {

    @Test
    public void acceptsCardAndEntitlementLinks() {
        assertEquals("https://raptcards.com/c/abc123", DeepLinkRouter.resolve("https://raptcards.com/c/abc123"));
        assertEquals("https://raptcards.com/e/tok-9_Z", DeepLinkRouter.resolve("https://raptcards.com/e/tok-9_Z"));
        assertEquals("https://raptcards.com/c/abc/deeper", DeepLinkRouter.resolve("https://raptcards.com/c/abc/deeper"));
    }

    @Test
    public void keepsQueryAndFragment() {
        assertEquals("https://raptcards.com/c/abc?src=nfc&v=2#play", DeepLinkRouter.resolve("https://raptcards.com/c/abc?src=nfc&v=2#play"));
    }

    @Test
    public void normalisesSchemeHostCaseAndDefaultPort() {
        assertEquals("https://raptcards.com/c/abc", DeepLinkRouter.resolve("HTTPS://RaptCards.COM/c/abc"));
        assertEquals("https://raptcards.com/e/abc", DeepLinkRouter.resolve("https://raptcards.com:443/e/abc"));
    }

    @Test
    public void rejectsOtherPaths() {
        assertNull(DeepLinkRouter.resolve("https://raptcards.com/"));
        assertNull(DeepLinkRouter.resolve("https://raptcards.com"));
        assertNull(DeepLinkRouter.resolve("https://raptcards.com/c"));
        assertNull(DeepLinkRouter.resolve("https://raptcards.com/c/"));
        assertNull(DeepLinkRouter.resolve("https://raptcards.com/e/"));
        assertNull(DeepLinkRouter.resolve("https://raptcards.com/checkout/abc"));
        assertNull(DeepLinkRouter.resolve("https://raptcards.com/C/abc"));
        assertNull(DeepLinkRouter.resolve("https://raptcards.com/admin/c/abc"));
    }

    @Test
    public void rejectsOtherSchemesHostsPortsAndUserInfo() {
        assertNull(DeepLinkRouter.resolve("http://raptcards.com/c/abc"));
        assertNull(DeepLinkRouter.resolve("https://evil.example/c/abc"));
        assertNull(DeepLinkRouter.resolve("https://raptcards.com.evil.example/c/abc"));
        assertNull(DeepLinkRouter.resolve("https://evilraptcards.com/c/abc"));
        assertNull(DeepLinkRouter.resolve("https://www.raptcards.com/c/abc"));
        assertNull(DeepLinkRouter.resolve("https://raptcards.com:8443/c/abc"));
        assertNull(DeepLinkRouter.resolve("https://raptcards.com@evil.example/c/abc"));
        assertNull(DeepLinkRouter.resolve("https://user:pw@raptcards.com/c/abc"));
        assertNull(DeepLinkRouter.resolve("javascript:alert(1)"));
        assertNull(DeepLinkRouter.resolve("intent://raptcards.com/c/abc#Intent;scheme=https;end"));
        assertNull(DeepLinkRouter.resolve("file:///c/abc"));
    }

    @Test
    public void rejectsTraversalAndMalformedInput() {
        assertNull(DeepLinkRouter.resolve("https://raptcards.com/c/../admin"));
        assertNull(DeepLinkRouter.resolve("https://raptcards.com/c/./x/../../admin"));
        assertNull(DeepLinkRouter.resolve("https://raptcards.com/c/a b"));
        assertNull(DeepLinkRouter.resolve("https://raptcards.com\\@evil.example/c/abc"));
        assertNull(DeepLinkRouter.resolve(""));
        assertNull(DeepLinkRouter.resolve(null));
        assertNull(DeepLinkRouter.resolve("https://raptcards.com/c/" + "a".repeat(2100)));
    }
}
