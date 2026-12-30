package com.zerosum.raptcards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

public class DeepLinkRouterTest {

    private static void accepted(String expected, String raw) {
        assertEquals(raw, expected, DeepLinkRouter.resolve(raw));
    }

    private static void rejected(String... raws) {
        for (String raw : raws) {
            assertNull(String.valueOf(raw), DeepLinkRouter.resolve(raw));
        }
    }

    @Test
    public void acceptsOneSegmentCardAndEntitlementLinks() {
        accepted("https://raptcards.com/c/abc123", "https://raptcards.com/c/abc123");
        accepted("https://raptcards.com/e/tok-9_Z", "https://raptcards.com/e/tok-9_Z");
        accepted("https://raptcards.com/c/a", "https://raptcards.com/c/a");
        accepted("https://raptcards.com/e/abc", "https://raptcards.com:443/e/abc");
        accepted("https://raptcards.com/c/" + "a".repeat(128), "https://raptcards.com/c/" + "a".repeat(128));
    }

    @Test
    public void dropsQueryAndFragment() {
        accepted("https://raptcards.com/c/abc", "https://raptcards.com/c/abc?src=nfc&v=2#play");
        accepted("https://raptcards.com/c/abc", "https://raptcards.com/c/abc#play");
        accepted("https://raptcards.com/c/abc", "https://raptcards.com/c/abc?");
        accepted("https://raptcards.com/c/abc", "https://raptcards.com/c/abc?next=https://evil.example/");
    }

    @Test
    public void keepsOnlyAllowListedQueryKeysWithPlainValues() {
        final Set<String> allowed = new HashSet<>(Arrays.asList("src", "v"));
        assertEquals("https://raptcards.com/c/abc?src=nfc&v=2", DeepLinkRouter.resolve("https://raptcards.com/c/abc?src=nfc&x=1&v=2#f", allowed));
        assertEquals("https://raptcards.com/c/abc", DeepLinkRouter.resolve("https://raptcards.com/c/abc?src=a%2Fb&next=1", allowed));
        assertEquals("https://raptcards.com/c/abc?src=", DeepLinkRouter.resolve("https://raptcards.com/c/abc?src", allowed));
        assertEquals(0, DeepLinkRouter.ALLOWED_QUERY_KEYS.size());
    }

    @Test
    public void rejectsEncodedAndPlainDotSegments() {
        rejected(
            "https://raptcards.com/c/%2e%2e/account",
            "https://raptcards.com/c/%2E%2E/account",
            "https://raptcards.com/c/.%2e/account",
            "https://raptcards.com/c/%2e./account",
            "https://raptcards.com/c/%2e/account",
            "https://raptcards.com/c/%2e%2e",
            "https://raptcards.com/c/../admin",
            "https://raptcards.com/c/./x/../../admin",
            "https://raptcards.com/c/..",
            "https://raptcards.com/c/.",
            "https://raptcards.com/c/a.b",
            "https://raptcards.com/c/%61bc"
        );
    }

    @Test
    public void rejectsOtherPathShapes() {
        rejected(
            "https://raptcards.com/",
            "https://raptcards.com",
            "https://raptcards.com/c",
            "https://raptcards.com/c/",
            "https://raptcards.com/e/",
            "https://raptcards.com/c/abc/",
            "https://raptcards.com/c/abc/deeper",
            "https://raptcards.com/c//abc",
            "https://raptcards.com//c/abc",
            "https://raptcards.com/checkout/abc",
            "https://raptcards.com/C/abc",
            "https://raptcards.com/admin/c/abc",
            "https://raptcards.com/c/abc;x=1",
            "https://raptcards.com/c/" + "a".repeat(129)
        );
    }

    @Test
    public void rejectsOtherAuthorities() {
        rejected(
            "https://raptcards.com:/c/abc",
            "https://raptcards.com:0443/c/abc",
            "https://raptcards.com:8443/c/abc",
            "https://raptcards.com:80/c/abc",
            "https://raptcards.com./c/abc",
            "https://.raptcards.com/c/abc",
            "https://www.raptcards.com/c/abc",
            "https://evil.example/c/abc",
            "https://raptcards.com.evil.example/c/abc",
            "https://evilraptcards.com/c/abc",
            "https://raptcards.com@evil.example/c/abc",
            "https://evil.example@raptcards.com/c/abc",
            "https://user:pw@raptcards.com/c/abc",
            "https://evil.example\\@raptcards.com/c/abc",
            "https://raptcards.com\\@evil.example/c/abc",
            "https://RaptCards.com/c/abc",
            "HTTPS://raptcards.com/c/abc"
        );
    }

    @Test
    public void rejectsOtherSchemes() {
        rejected(
            "http://raptcards.com/c/abc",
            "javascript:alert(1)",
            "intent://raptcards.com/c/abc#Intent;scheme=https;end",
            "file:///c/abc",
            "data:text/html,https://raptcards.com/c/abc",
            "//raptcards.com/c/abc",
            "raptcards.com/c/abc"
        );
    }

    @Test
    public void rejectsControlBytesNonAsciiAndMalformedInput() {
        rejected(
            "https://raptcards.com/c/abc%00",
            "https://raptcards.com/c/abc%0d%0aSet-Cookie:x",
            "https://raptcards.com/c/abc\u0000",
            "https://raptcards.com/c/abc\r\n",
            "https://raptcards.com/c/abc\n",
            "https://raptcards.com/c/a b",
            " https://raptcards.com/c/abc",
            "https://raptcards.com/c/abc ",
            "https://raptcards.com/c/caf\u00e9",
            "https://raptcards.com/c/abc\u202e",
            "https://raptcards.com/c/\u0430bc",
            "https://r\u0430ptcards.com/c/abc",
            "https://raptcards.com/c/abc?x=\u202e",
            "",
            null,
            "https://raptcards.com/c/abc?" + "a".repeat(2100)
        );
    }
}
