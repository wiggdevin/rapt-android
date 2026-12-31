import assert from "node:assert/strict";
import { test } from "node:test";
import { EXPECTED } from "../scripts/verify-apk.mjs";
import { read } from "./helpers.mjs";

const manifest = read("android/app/src/main/AndroidManifest.xml");
const withoutComments = manifest.replace(/<!--[\s\S]*?-->/g, "");

/** @param {string} tag */
const elements = (tag) => [...withoutComments.matchAll(new RegExp(`<${tag}\\b[^>]*>`, "g"))].map((m) => m[0]);
/** @param {string} el @param {string} name */
const attr = (el, name) => el.match(new RegExp(`android:${name}="([^"]*)"`))?.[1] ?? null;

const intentFilters = [...withoutComments.matchAll(/<intent-filter\b([^>]*)>([\s\S]*?)<\/intent-filter>/g)].map((m) => ({ open: m[1], body: m[2] }));
const appLinks = intentFilters.filter((f) => f.body.includes("android.intent.action.VIEW"));

test("exactly one VIEW intent filter, and it is a verified App Link", () => {
  assert.equal(appLinks.length, 1);
  assert.match(appLinks[0].open, /android:autoVerify="true"/);
  assert.match(appLinks[0].body, /android\.intent\.category\.DEFAULT/);
  assert.match(appLinks[0].body, /android\.intent\.category\.BROWSABLE/);
});

test("App Links cover only https://raptcards.com/c/*, /e/* and /order-status", () => {
  const data = [...appLinks[0].body.matchAll(/<data\b[^>]*>/g)].map((m) => m[0]);
  const values = (/** @type {string} */ name) => data.map((d) => attr(d, name)).filter((v) => v !== null);
  assert.deepEqual(values("scheme"), ["https"]);
  assert.deepEqual(values("host"), ["raptcards.com"]);
  assert.deepEqual(values("pathPrefix").sort(), ["/c/", "/e/"]);
  // Exact paths: a prefix would also claim /order-status-anything.
  assert.deepEqual(values("path").sort(), ["/order-status", "/order-status/"]);
  // The APK check must demand the same ones.
  assert.deepEqual(values("pathPrefix").sort(), [...EXPECTED.appLinkPathPrefixes].sort());
  assert.deepEqual(values("path").sort(), [...EXPECTED.appLinkPaths].sort());
  // One attribute per <data> tag, so Android never builds a wider match than intended.
  for (const d of data) assert.equal((d.match(/android:/g) ?? []).length, 1, d);
});

test("the App Links filter has no other matching rule", () => {
  const [{ open, body }] = appLinks;
  const names = (/** @type {string} */ text) => [...text.matchAll(/([\w:.-]+)\s*=/g)].map((m) => m[1]);
  assert.deepEqual(names(open), ["android:autoVerify"]);
  // A new element or attribute (ssp, port, mimeType, a relative filter group) could widen the claim.
  assert.deepEqual([...new Set([...body.matchAll(/<([\w-]+)/g)].map((m) => m[1]))].sort(), ["action", "category", "data"]);
  const inside = (/** @type {string} */ tag) => [...body.matchAll(new RegExp(`<${tag}\\b[^>]*>`, "g"))].map((m) => m[0]);
  assert.deepEqual(inside("action").map((e) => attr(e, "name")), EXPECTED.appLinkActions);
  assert.deepEqual(inside("category").map((e) => attr(e, "name")).sort(), EXPECTED.appLinkCategories);
  for (const d of inside("data")) {
    for (const name of names(d)) assert.ok(["android:scheme", "android:host", "android:path", "android:pathPrefix"].includes(name), `unexpected ${name}`);
  }
});

test("no custom URL scheme is registered", () => {
  for (const f of intentFilters) {
    for (const d of f.body.matchAll(/android:scheme="([^"]*)"/g)) assert.equal(d[1], "https");
  }
});

test("permissions are exactly internet and camera", () => {
  const permissions = elements("uses-permission").map((el) => attr(el, "name")).sort();
  assert.deepEqual(permissions, ["android.permission.CAMERA", "android.permission.INTERNET"]);
});

test("camera and AR hardware are optional", () => {
  const features = elements("uses-feature");
  const names = features.map((el) => attr(el, "name"));
  for (const name of ["android.hardware.camera", "android.hardware.camera.autofocus", "android.hardware.camera.ar"]) assert.ok(names.includes(name), `missing uses-feature ${name}`);
  for (const el of features) assert.equal(attr(el, "required"), "false", el);
});

test("the application is hardened: no backup, no cleartext, HTTPS-only network config", () => {
  const [app] = elements("application");
  assert.equal(attr(app, "allowBackup"), "false");
  assert.equal(attr(app, "usesCleartextTraffic"), "false");
  assert.equal(attr(app, "networkSecurityConfig"), "@xml/network_security_config");
  assert.equal(attr(app, "debuggable"), null);
  const net = read("android/app/src/main/res/xml/network_security_config.xml");
  assert.match(net, /<base-config cleartextTrafficPermitted="false">/);
  assert.doesNotMatch(net, /src="user"|cleartextTrafficPermitted="true"|<debug-overrides/);
});

test("only the launcher activity is exported and the file provider is private", () => {
  const exported = [...withoutComments.matchAll(/<(activity|service|receiver|provider)\b[^>]*android:exported="true"[^>]*>/g)].map((m) => m[0]);
  assert.equal(exported.length, 1);
  assert.match(exported[0], /android:name="\.MainActivity"/);
  assert.match(exported[0], /android:launchMode="singleTask"/);
});

test("the activity has its own task affinity", () => {
  const [activity] = elements("activity");
  assert.equal(attr(activity, "taskAffinity"), "");
});

test("the file provider shares only the camera capture folder", () => {
  const xml = read("android/app/src/main/res/xml/file_paths.xml").replace(/<!--[\s\S]*?-->/g, "");
  const shared = [...xml.matchAll(/<([a-z-]+-path)\b[^>]*\bpath="([^"]*)"/g)].map((m) => [m[1], m[2]]);
  assert.deepEqual(shared, [["external-files-path", "Pictures/"]]);
});

test("the in-process link rules match the manifest", () => {
  const site = read("android/app/src/main/java/com/zerosum/raptcards/SiteUrl.java");
  assert.match(site, /HOST = "raptcards\.com"/);
  const router = read("android/app/src/main/java/com/zerosum/raptcards/DeepLinkRouter.java");
  assert.ok(router.includes('/(?:c|e)/[A-Za-z0-9_-]{1,128}'), "router pattern must cover exactly /c/ and /e/");
  assert.ok(router.includes('"^https://raptcards\\\\.com(?::443)?/order-status/?$"'), "router pattern must cover exactly /order-status and /order-status/");
  assert.ok(router.includes('"^cs_(test|live)_[A-Za-z0-9]+$"'), "router must keep only a well formed session id");
});
