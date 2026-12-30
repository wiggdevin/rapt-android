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

test("in-app navigation stays on raptcards.com", () => {
  assert.deepEqual(config.server?.allowNavigation, ["raptcards.com", "*.raptcards.com"]);
});

test("release builds cannot be inspected and handle edge-to-edge", () => {
  assert.equal(config.android?.webContentsDebuggingEnabled, false);
  assert.equal(config.android?.adjustMarginsForEdgeToEdge, "auto");
});

test("the bundled fallback pages exist and load nothing remote", () => {
  assert.equal(config.webDir, "www");
  assert.equal(config.server?.errorPath, "offline.html");
  for (const page of ["www/index.html", "www/offline.html"]) {
    assert.ok(existsSync(`${root}${page}`), `${page} is missing`);
    const html = read(page);
    assert.doesNotMatch(html, /<script|<svg|<img|<link|url\(/i, `${page} must be plain text and inline styles`);
    assert.doesNotMatch(html, /http:\/\//, `${page} must not use cleartext links`);
  }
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
