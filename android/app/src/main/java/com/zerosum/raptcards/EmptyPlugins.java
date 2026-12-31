package com.zerosum.raptcards;

import com.getcapacitor.Plugin;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * Empty stand-ins for the three plugins Capacitor always registers, which a page on the site can
 * otherwise call: move or save the folder the bundled pages are read from, read and set cookies,
 * and send requests from native code. The site calls none of them.
 *
 * <p>Capacitor keys plugins by name and registers its own first, so each class here takes the
 * place of the plugin it is named after. What is left are the methods every plugin inherits.
 * Capacitor's own instances still run their start-up step; {@link RaptShellPlugin} removes the two
 * page objects that step adds.
 */
public final class EmptyPlugins {

    private EmptyPlugins() {}

    @CapacitorPlugin(name = "WebView")
    public static class NoWebView extends Plugin {}

    @CapacitorPlugin(name = "CapacitorCookies")
    public static class NoCookies extends Plugin {}

    @CapacitorPlugin(name = "CapacitorHttp")
    public static class NoHttp extends Plugin {}
}
