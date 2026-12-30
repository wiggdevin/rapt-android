import type { CapacitorConfig } from "@capacitor/cli";

/**
 * Thin native shell: every screen is served by https://raptcards.com.
 * The bundled `www/` page is only the offline / first-paint fallback.
 */
const config: CapacitorConfig = {
  appId: "com.zerosum.raptcards",
  appName: "Rapt cARds",
  webDir: "www",
  server: {
    url: "https://raptcards.com",
    androidScheme: "https",
    cleartext: false,
    allowNavigation: ["raptcards.com", "*.raptcards.com"],
    errorPath: "offline.html",
  },
  android: {
    allowMixedContent: false,
    captureInput: true,
    webContentsDebuggingEnabled: false,
    // targetSdk 36 always draws edge to edge; keep the page clear of the system bars and cut-outs.
    adjustMarginsForEdgeToEdge: "auto",
  },
};

export default config;
