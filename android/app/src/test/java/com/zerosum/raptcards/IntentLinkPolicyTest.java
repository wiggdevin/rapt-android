package com.zerosum.raptcards;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class IntentLinkPolicyTest {

    @Test
    public void allowsSceneViewerInGoogleAppOrArCore() {
        assertTrue(IntentLinkPolicy.isSceneViewer("arvr.google.com", "/scene-viewer/1.0", "com.google.android.googlequicksearchbox"));
        assertTrue(IntentLinkPolicy.isSceneViewer("arvr.google.com", "/scene-viewer/1.2", "com.google.ar.core"));
        assertTrue(IntentLinkPolicy.isSceneViewer("ARVR.google.com", "/scene-viewer", null));
    }

    @Test
    public void refusesEverythingElse() {
        assertFalse(IntentLinkPolicy.isSceneViewer("arvr.google.com", "/scene-viewer/1.0", "com.evil.app"));
        assertFalse(IntentLinkPolicy.isSceneViewer("arvr.google.com", "/scene-viewerx", null));
        assertFalse(IntentLinkPolicy.isSceneViewer("arvr.google.com", "/other", null));
        assertFalse(IntentLinkPolicy.isSceneViewer("arvr.google.com.evil.example", "/scene-viewer/1.0", null));
        assertFalse(IntentLinkPolicy.isSceneViewer("evil.example", "/scene-viewer/1.0", "com.google.ar.core"));
        assertFalse(IntentLinkPolicy.isSceneViewer(null, "/scene-viewer/1.0", null));
        assertFalse(IntentLinkPolicy.isSceneViewer("arvr.google.com", null, null));
    }

    @Test
    public void inAppFallbackStaysOnRaptOverHttps() {
        assertTrue(IntentLinkPolicy.isInAppUrl("https", "raptcards.com"));
        assertTrue(IntentLinkPolicy.isInAppUrl("https", "cdn.raptcards.com"));
        assertFalse(IntentLinkPolicy.isInAppUrl("http", "raptcards.com"));
        assertFalse(IntentLinkPolicy.isInAppUrl("https", "evilraptcards.com"));
        assertFalse(IntentLinkPolicy.isInAppUrl("https", "raptcards.com.evil.example"));
        assertFalse(IntentLinkPolicy.isInAppUrl(null, "raptcards.com"));
        assertFalse(IntentLinkPolicy.isInAppUrl("https", null));
    }

    @Test
    public void browserFallbackIsHttpsOnly() {
        assertTrue(IntentLinkPolicy.isBrowsableUrl("https", "example.com"));
        assertFalse(IntentLinkPolicy.isBrowsableUrl("http", "example.com"));
        assertFalse(IntentLinkPolicy.isBrowsableUrl("javascript", "x"));
        assertFalse(IntentLinkPolicy.isBrowsableUrl("file", ""));
        assertFalse(IntentLinkPolicy.isBrowsableUrl("https", ""));
        assertFalse(IntentLinkPolicy.isBrowsableUrl("intent", "example.com"));
        assertFalse(IntentLinkPolicy.isBrowsableUrl(null, null));
    }
}
