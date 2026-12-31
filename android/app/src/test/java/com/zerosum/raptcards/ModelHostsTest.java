package com.zerosum.raptcards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import org.junit.Test;

public class ModelHostsTest {

    @Test
    public void theSiteAloneByDefault() {
        assertEquals(Collections.singleton("raptcards.com"), ModelHosts.with(""));
        assertEquals(Collections.singleton("raptcards.com"), ModelHosts.with(null));
    }

    @Test
    public void addsOneExactHost() {
        assertEquals(new HashSet<>(Arrays.asList("raptcards.com", "media.example.com")), ModelHosts.with("media.example.com"));
    }

    /** A host name of exactly this length, made of labels that are each allowed. */
    private static String hostOfLength(int length) {
        final String labels = ("a".repeat(63) + ".").repeat(3);
        return labels + "a".repeat(length - labels.length() - ".com".length()) + ".com";
    }

    @Test
    public void theLengthLimitIsExact() {
        assertEquals(253, hostOfLength(253).length());
        assertEquals(2, ModelHosts.with(hostOfLength(253)).size());
        assertThrows(IllegalArgumentException.class, () -> ModelHosts.with(hostOfLength(254)));
    }

    @Test
    public void refusesAnythingElse() {
        for (String host : new String[] {
            "*.example.com",
            "*",
            ".example.com",
            "example.com.",
            "Media.example.com",
            "https://media.example.com",
            "media.example.com/",
            "media.example.com:443",
            "a.example.com,b.example.com",
            "a.example.com b.example.com",
            "user@media.example.com",
            "localhost",
            "192.0.2.1",
            "-a.example.com",
            "media.example.com\n",
            " ",
        }) {
            assertThrows(host, IllegalArgumentException.class, () -> ModelHosts.with(host));
        }
    }
}
