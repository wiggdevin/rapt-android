/** @type {import('@capacitor/cli').CapacitorConfig} */
const config = {
  appId: "com.zerosum.raptcards",
  appName: "Rapt cARds",
  webDir: "www",
  server: {
    url: "https://raptcards.com",
    androidScheme: "https",
    cleartext: false,
    allowNavigation: ["raptcards.com", "*.raptcards.com"],
  },
  android: {
    allowMixedContent: false,
    captureInput: true,
    webContentsDebuggingEnabled: false,
  },
};

export default config;
