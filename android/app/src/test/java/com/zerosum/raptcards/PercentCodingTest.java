package com.zerosum.raptcards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** The decoder on its own: callers screen their text first, which would hide a looser rule here. */
public class PercentCodingTest {

    @Test
    public void decodesEscapedUtf8AndKeepsAPlus() {
        assertEquals("a b+c", PercentCoding.decode("a%20b+c"));
        assertEquals("caf\u00e9", PercentCoding.decode("caf%C3%A9"));
    }

    @Test
    public void refusesTextThatIsNotAscii() {
        assertNull(PercentCoding.decode("a\u007fb"));
        assertNull(PercentCoding.decode("caf\u00e9"));
    }

    @Test
    public void refusesBytesThatAreNotUtf8() {
        for (String text : new String[] { "%FF", "%C0%AF", "%C3", "a%80b", "%ED%A0%80" }) {
            assertNull(text, PercentCoding.decode(text));
        }
    }

    @Test
    public void refusesABrokenEscape() {
        for (String text : new String[] { "%", "%2", "%2G", "%G2", "a%" }) {
            assertNull(text, PercentCoding.decode(text));
        }
    }
}
