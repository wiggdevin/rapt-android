import type { CapacitorConfig } from "@capacitor/cli";

/**
 * Thin native shell: every screen is served by https://raptcards.com.
 * The bundled `www/` page is only the offline / first-paint fallback.
 */
const config: CapacitorConfig = {
  appId: "com.zerosum.raptcards",
  appName: "Rapt cARds",
  webDir: "www",
  // Never forward page console output or URLs to Logcat: a card page URL contains the card code.
  loggingBehavior: "none",
  server: {
    url: "https://raptcards.com",
    androidScheme: "https",
    cleartext: false,
    // No allowNavigation: every entry there is also an origin allowed to call the native bridge.
    // The server URL's own origin is the only one, and RaptShellPlugin decides navigation.
    errorPath: "offline.html",
  },
  android: {
    loggingBehavior: "none",
    allowMixedContent: false,
    captureInput: true,
    webContentsDebuggingEnabled: false,
    // Older WebViews cannot limit the native bridge to one origin. Below this the shell shows the
    // bundled error page and opens the site in the browser.
    minWebViewVersion: 83,
    // A service worker's requests would reach Capacitor's local file routes without passing
    // RaptWebViewClient, which refuses them.
    resolveServiceWorkerRequests: false,
    // targetSdk 36 always draws edge to edge; keep the page clear of the system bars and cut-outs.
    adjustMarginsForEdgeToEdge: "auto",
  },
};

export default config;
