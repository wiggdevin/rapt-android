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
