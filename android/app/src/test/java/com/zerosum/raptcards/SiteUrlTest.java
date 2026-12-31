package com.zerosum.raptcards;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SiteUrlTest {

    @Test
    public void acceptsPagesOnExactlyTheSite() {
        for (String url : new String[] {
            "https://raptcards.com",
            "https://raptcards.com/",
            "https://raptcards.com/shop/cart?x=1#top",
            "https://raptcards.com?x=1",
            "https://raptcards.com#top",
            "https://raptcards.com:443/",
            "https://raptcards.com:443",
            "https://raptcards.com/!~",
            "https://raptcards.com/" + "a".repeat(4096 - "https://raptcards.com/".length()),
        }) {
            assertTrue(url, SiteUrl.isSite(url));
        }
    }

    @Test
    public void rejectsEverythingElse() {
        for (String url : new String[] {
            "http://raptcards.com/",
            "https://.raptcards.com/",
            "https://www.raptcards.com/",
            "https://cdn.raptcards.com/",
            "https://raptcards.com.evil.example/",
            "https://evilraptcards.com/",
            "https://raptcards.comevil.example/",
            "https://raptcards.com@evil.example/",
            "https://evil.example@raptcards.com/",
            "https://evil.example\\@raptcards.com/",
            "https://raptcards.com\\@evil.example/",
            "https://raptcards.com\\.evil.example/",
            "https://raptcards.com:8443/",
            "https://raptcards.com:/",
            "https://raptcards.com:0443/",
            "https://raptcards.com:443x/",
            "https://raptcards.com./",
            "https://RAPTCARDS.com/",
            "HTTPS://raptcards.com/",
            "https://raptcards.com/a b",
            "https://raptcards.com/a\\b",
            "https://raptcards.com/?q=a\\b",
            "https://raptcards.com/\t",
            "https://raptcards.com/\u007f",
            "https://raptcards.com/\u0000",
            "https://raptcards.com/" + "a".repeat(4097 - "https://raptcards.com/".length()),
            "https://raptcards.com/\n",
            "https://raptcards.com/caf\u00e9",
            " https://raptcards.com/",
            "intent://raptcards.com/#Intent;scheme=https;end",
            "javascript:alert(1)",
            "",
            null,
        }) {
            assertFalse(String.valueOf(url), SiteUrl.isSite(url));
        }
    }

    @Test
    public void originIsExact() {
        assertTrue(SiteUrl.isSiteOrigin("https://raptcards.com"));
        assertTrue(SiteUrl.isSiteOrigin("https://raptcards.com/"));
        for (String origin : new String[] {
            "http://raptcards.com",
            "https://www.raptcards.com",
            "https://.raptcards.com",
            "https://raptcards.com:443",
            "https://raptcards.com:8443",
            "https://raptcards.com.evil.example",
            "https://evil.example",
            "https://raptcards.com/path",
            "null",
            "",
            null,
        }) {
            assertFalse(String.valueOf(origin), SiteUrl.isSiteOrigin(origin));
        }
    }
}
