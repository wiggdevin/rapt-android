package com.zerosum.raptcards;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CameraPolicyTest {

    private static final String[] VIDEO = { "android.webkit.resource.VIDEO_CAPTURE" };
    private static final String[] AUDIO = { "android.webkit.resource.AUDIO_CAPTURE" };
    private static final String[] BOTH = { "android.webkit.resource.VIDEO_CAPTURE", "android.webkit.resource.AUDIO_CAPTURE" };

    @Test
    public void grantsVideoToTheRaptOriginOnly() {
        assertTrue(CameraPolicy.mayGrant("https://raptcards.com", VIDEO));
        assertTrue(CameraPolicy.mayGrant("https://raptcards.com/", VIDEO));
    }

    @Test
    public void deniesOtherOrigins() {
        for (String origin : new String[] {
            "https://evil.example/",
            "https://cdn.raptcards.com/",
            "https://www.raptcards.com/",
            "https://raptcards.com.evil.example/",
            "http://raptcards.com/",
            "https://raptcards.com:8443/",
            "https://localhost/",
            "null",
            "",
            null,
        }) {
            assertFalse(String.valueOf(origin), CameraPolicy.mayGrant(origin, VIDEO));
        }
    }

    @Test
    public void deniesEveryOtherResource() {
        assertFalse(CameraPolicy.mayGrant("https://raptcards.com/", AUDIO));
        assertFalse(CameraPolicy.mayGrant("https://raptcards.com/", BOTH));
        assertFalse(CameraPolicy.mayGrant("https://raptcards.com/", new String[] { "android.webkit.resource.MIDI_SYSEX" }));
        assertFalse(CameraPolicy.mayGrant("https://raptcards.com/", new String[] { "android.webkit.resource.PROTECTED_MEDIA_ID" }));
        assertFalse(CameraPolicy.mayGrant("https://raptcards.com/", new String[] {}));
        assertFalse(CameraPolicy.mayGrant("https://raptcards.com/", null));
    }
}
