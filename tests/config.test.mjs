import assert from "node:assert/strict";
import { existsSync } from "node:fs";
import { test } from "node:test";
import config from "../capacitor.config.ts";
import { read, root } from "./helpers.mjs";

test("the shell wraps raptcards.com over HTTPS only", () => {
  assert.equal(config.appId, "com.zerosum.raptcards");
  assert.equal(config.appName, "Rapt cARds");
  assert.equal(config.server?.url, "https://raptcards.com");
  assert.equal(config.server?.androidScheme, "https");
  assert.equal(config.server?.cleartext, false);
  assert.equal(config.android?.allowMixedContent, false);
});

test("no extra origin can reach the native bridge", () => {
  // Capacitor adds every allowNavigation entry to the bridge's origin allow-list.
  assert.deepEqual(config.server?.allowNavigation ?? [], []);
  assert.doesNotMatch(JSON.stringify(config), /\*/, "no wildcard anywhere in the config");
});

test("no Capacitor plugin is installed beyond the runtime", () => {
  // A plugin is callable from the page. Add one only with the page that calls it named in README.md.
  const { dependencies } = JSON.parse(read("package.json"));
  assert.deepEqual(Object.keys(dependencies).sort(), ["@capacitor/android", "@capacitor/core"]);
});

test("release builds cannot be inspected and handle edge-to-edge", () => {
  assert.equal(config.android?.webContentsDebuggingEnabled, false);
  assert.equal(config.android?.adjustMarginsForEdgeToEdge, "auto");
  // 83 is the first WebView that can limit the native bridge to one origin.
  assert.ok((config.android?.minWebViewVersion ?? 0) >= 83);
});

test("service workers cannot reach Capacitor's local file routes", () => {
  assert.equal(config.android?.resolveServiceWorkerRequests, false);
});

test("page console output and URLs never reach Logcat", () => {
  assert.equal(config.loggingBehavior, "none");
  assert.equal(config.android?.loggingBehavior, "none");
});

test("the bundled fallback pages exist and load nothing remote", () => {
  assert.equal(config.webDir, "www");
  assert.equal(config.server?.errorPath, "offline.html");
  for (const page of ["www/index.html", "www/offline.html"]) {
    assert.ok(existsSync(`${root}${page}`), `${page} is missing`);
    const html = read(page);
    assert.doesNotMatch(html, /<script|<svg|<img|<link|<iframe|url\(/i, `${page} must be plain text and inline styles only`);
    assert.doesNotMatch(html, /http:\/\//, `${page} must not use cleartext links`);
  }
});

test("the error page retries through the one link the shell intercepts", () => {
  const html = read("www/offline.html");
  const hrefs = [...html.matchAll(/href="([^"]*)"/g)].map((m) => m[1]);
  assert.deepEqual(hrefs, ["https://raptcards.com/"]);
  const memory = read("android/app/src/main/java/com/zerosum/raptcards/RetryMemory.java");
  assert.match(memory, /RETRY_LINK = SiteUrl\.ORIGIN \+ "\/"/);
  // The page cannot know why the load failed, so it must not name a cause.
  assert.doesNotMatch(html, /offline|our side|no longer valid|onLine/i);
});

test("package scripts cover the gate run before every upload", () => {
  const pkg = JSON.parse(read("package.json"));
  for (const script of ["typecheck", "test", "build"]) assert.ok(pkg.scripts[script], `missing npm script ${script}`);
  assert.equal(pkg.scripts.build, "cap sync android");
  for (const dep of ["@capacitor/android", "@capacitor/core", "@capacitor/cli"]) {
    const range = pkg.dependencies[dep] ?? pkg.devDependencies[dep];
    assert.match(range, /^\^7\./, `${dep} must stay on Capacitor 7`);
  }
});
