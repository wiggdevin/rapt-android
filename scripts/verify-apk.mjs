#!/usr/bin/env node
// Checks a built APK against the release contract: package id, SDK levels, verified App Links
// and permissions. It reads the compiled manifest with aapt2 from the Android SDK, so it proves
// what actually ships after Gradle merged every plugin manifest.
//
//   node scripts/verify-apk.mjs android/app/build/outputs/apk/debug/app-debug.apk
//
// On a signed release build it also checks the versionCode (see version-code.mjs).
import { execFileSync } from "node:child_process";
import { existsSync, readdirSync } from "node:fs";
import { join } from "node:path";
import { pathToFileURL } from "node:url";
import { readOffset, versionCodeProblems } from "./version-code.mjs";

export const EXPECTED = Object.freeze({
  packageName: "com.zerosum.raptcards",
  minSdk: 23,
  targetSdk: 36,
  requiredPermissions: ["android.permission.INTERNET", "android.permission.CAMERA"],
  // The shell must never ask for these. A plugin that starts adding one fails the build.
  forbiddenPermissions: [
    "android.permission.RECORD_AUDIO",
    "android.permission.ACCESS_FINE_LOCATION",
    "android.permission.ACCESS_COARSE_LOCATION",
    "android.permission.ACCESS_BACKGROUND_LOCATION",
    "android.permission.READ_CONTACTS",
    "android.permission.WRITE_CONTACTS",
    "android.permission.READ_EXTERNAL_STORAGE",
    "android.permission.WRITE_EXTERNAL_STORAGE",
    "android.permission.READ_MEDIA_IMAGES",
    "android.permission.READ_MEDIA_VIDEO",
    "android.permission.READ_PHONE_STATE",
    "android.permission.READ_SMS",
    "android.permission.SYSTEM_ALERT_WINDOW",
    "android.permission.REQUEST_INSTALL_PACKAGES",
    "android.permission.QUERY_ALL_PACKAGES",
    "com.google.android.gms.permission.AD_ID",
  ],
  appLinkHost: "raptcards.com",
  appLinkPathPrefixes: ["/c/", "/e/"],
  // Exact paths, so nothing that merely starts with one of them is claimed.
  appLinkPaths: ["/order-status", "/order-status/"],
  appLinkActions: ["android.intent.action.VIEW"],
  appLinkCategories: ["android.intent.category.BROWSABLE", "android.intent.category.DEFAULT"],
});

/**
 * @param {string} badging Output of `aapt2 dump badging <apk>`.
 */
export function parseBadging(badging) {
  const pick = (/** @type {RegExp} */ re) => badging.match(re)?.[1] ?? null;
  const all = (/** @type {RegExp} */ re) => [...badging.matchAll(re)].map((m) => m[1]);
  const minSdk = pick(/^(?:sdkVersion|minSdkVersion):'(\d+)'/m);
  const targetSdk = pick(/^targetSdkVersion:'(\d+)'/m);
  return {
    packageName: pick(/^package: name='([^']+)'/m),
    versionCode: pick(/^package: .*versionCode='([^']*)'/m),
    versionName: pick(/^package: .*versionName='([^']*)'/m),
    minSdk: minSdk === null ? null : Number(minSdk),
    targetSdk: targetSdk === null ? null : Number(targetSdk),
    permissions: all(/^uses-permission(?:-sdk-\d+)?: name='([^']+)'/gm),
    requiredFeatures: all(/^\s*uses-feature: name='([^']+)'/gm),
    debuggable: /^application-debuggable/m.test(badging),
  };
}

/**
 * Pulls every intent filter out of `aapt2 dump xmltree --file AndroidManifest.xml <apk>`.
 * @param {string} xmltree
 */
export function parseIntentFilters(xmltree) {
  /** @type {{autoVerify: boolean, actions: string[], categories: string[], schemes: string[], hosts: string[], pathPrefixes: string[], paths: string[], unexpected: string[]}[]} */
  const filters = [];
  /** @type {(typeof filters)[number] | null} */
  let current = null;
  let filterIndent = -1;
  let element = "";
  for (const line of xmltree.split(/\r?\n/)) {
    const el = line.match(/^(\s*)E: (\S+)/);
    if (el) {
      const indent = el[1].length;
      if (current && indent <= filterIndent) current = null;
      element = el[2];
      if (element === "intent-filter") {
        current = { autoVerify: false, actions: [], categories: [], schemes: [], hosts: [], pathPrefixes: [], paths: [], unexpected: [] };
        filterIndent = indent;
        filters.push(current);
      } else if (current && !["action", "category", "data"].includes(element)) {
        // A newer element (uri-relative-filter-group, say) can widen what the filter claims.
        current.unexpected.push(`<${element}>`);
      }
      continue;
    }
    if (!current) continue;
    const attr = line.match(/^\s*A: (?:\S*:)?([A-Za-z]+)(?:\(0x[0-9a-f]+\))?=(.*)$/);
    if (!attr) continue;
    const name = attr[1];
    const raw = attr[2].trim();
    const value = raw.match(/^"([^"]*)"/)?.[1] ?? raw.match(/\(Raw: "([^"]*)"\)/)?.[1] ?? raw;
    if (element === "intent-filter" && name === "autoVerify") current.autoVerify = /^(true|\(type 0x12\)0xffffffff|0xffffffff)/.test(raw) || value === "true";
    else if (element === "action" && name === "name") current.actions.push(value);
    else if (element === "category" && name === "name") current.categories.push(value);
    else if (element === "data" && name === "scheme") current.schemes.push(value);
    else if (element === "data" && name === "host") current.hosts.push(value);
    else if (element === "data" && name === "pathPrefix") current.pathPrefixes.push(value);
    else if (element === "data" && name === "path") current.paths.push(value);
    // Anything else on a data tag matches links too: port, mimeType, pathPattern, ssp, query...
    else if (element === "data") current.unexpected.push(`${name}=${value}`);
  }
  return filters;
}

/**
 * @param {ReturnType<typeof parseBadging>} badging
 * @param {ReturnType<typeof parseIntentFilters>} filters
 * @param {{ release?: boolean }} [options]
 * @returns {string[]} Problems found. Empty means the APK meets the contract.
 */
export function checkApk(badging, filters, options = {}) {
  const problems = [];
  if (badging.packageName !== EXPECTED.packageName) problems.push(`package is ${badging.packageName}, expected ${EXPECTED.packageName}`);
  if (badging.minSdk !== EXPECTED.minSdk) problems.push(`minSdk is ${badging.minSdk}, expected ${EXPECTED.minSdk}`);
  if (badging.targetSdk !== EXPECTED.targetSdk) problems.push(`targetSdk is ${badging.targetSdk}, expected ${EXPECTED.targetSdk}`);
  for (const p of EXPECTED.requiredPermissions) if (!badging.permissions.includes(p)) problems.push(`missing permission ${p}`);
  for (const p of EXPECTED.forbiddenPermissions) if (badging.permissions.includes(p)) problems.push(`forbidden permission ${p}`);
  for (const f of badging.requiredFeatures) if (f.startsWith("android.hardware.camera")) problems.push(`camera feature ${f} must be optional`);
  if (options.release && badging.debuggable) problems.push("release build is debuggable");

  const view = filters.filter((f) => f.actions.includes("android.intent.action.VIEW"));
  if (view.length !== 1) {
    problems.push(`expected exactly one VIEW intent filter, found ${view.length}`);
    return problems;
  }
  const [links] = view;
  /** Same entries in any order, compared one by one. */
  const same = (/** @type {readonly string[]} */ a, /** @type {readonly string[]} */ b) => JSON.stringify([...a].sort()) === JSON.stringify([...b].sort());
  if (!links.autoVerify) problems.push("App Links intent filter is not autoVerify");
  for (const c of EXPECTED.appLinkCategories) if (!links.categories.includes(c)) problems.push(`App Links intent filter lacks ${c}`);
  if (!same(links.categories, EXPECTED.appLinkCategories)) problems.push(`App Links categories are [${links.categories}], expected [${EXPECTED.appLinkCategories}]`);
  if (!same(links.actions, EXPECTED.appLinkActions)) problems.push(`App Links actions are [${links.actions}], expected [${EXPECTED.appLinkActions}]`);
  if (links.schemes.join() !== "https") problems.push(`App Links schemes are [${links.schemes}], expected [https]`);
  if (links.hosts.join() !== EXPECTED.appLinkHost) problems.push(`App Links hosts are [${links.hosts}], expected [${EXPECTED.appLinkHost}]`);
  if (!same(links.pathPrefixes, EXPECTED.appLinkPathPrefixes)) problems.push(`App Links path prefixes are [${links.pathPrefixes}], expected [${EXPECTED.appLinkPathPrefixes}]`);
  if (!same(links.paths, EXPECTED.appLinkPaths)) problems.push(`App Links paths are [${links.paths}], expected [${EXPECTED.appLinkPaths}]`);
  if (links.unexpected.length > 0) problems.push(`App Links intent filter has unexpected matching rules: ${links.unexpected}`);
  return problems;
}

/** Newest aapt2 in the installed Android SDK build-tools. */
export function findAapt2() {
  const sdk = process.env.ANDROID_HOME || process.env.ANDROID_SDK_ROOT;
  if (!sdk) throw new Error("ANDROID_HOME is not set; aapt2 comes from the Android SDK build-tools");
  const dir = join(sdk, "build-tools");
  const versions = existsSync(dir) ? readdirSync(dir).sort((a, b) => a.localeCompare(b, undefined, { numeric: true })) : [];
  for (const v of versions.reverse()) {
    const candidate = join(dir, v, process.platform === "win32" ? "aapt2.exe" : "aapt2");
    if (existsSync(candidate)) return candidate;
  }
  throw new Error(`no aapt2 found under ${dir}`);
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const args = process.argv.slice(2);
  const release = args.includes("--release");
  const apk = args.find((a) => !a.startsWith("--"));
  if (!apk || !existsSync(apk)) {
    console.error("Usage: node scripts/verify-apk.mjs [--release] <path to .apk>");
    process.exit(2);
  }
  const aapt2 = findAapt2();
  const run = (/** @type {string[]} */ a) => execFileSync(aapt2, a, { encoding: "utf8", maxBuffer: 64 * 1024 * 1024 });
  const badging = parseBadging(run(["dump", "badging", apk]));
  const filters = parseIntentFilters(run(["dump", "xmltree", "--file", "AndroidManifest.xml", apk]));
  const problems = checkApk(badging, filters, { release });
  // Only the release workflow has the upload keystore, so this is a build that could reach Play.
  if (process.env.RAPT_UPLOAD_KEYSTORE_FILE) {
    problems.push(...versionCodeProblems({ versionCode: badging.versionCode, runNumber: process.env.GITHUB_RUN_NUMBER, offset: readOffset() }));
  }
  console.log(JSON.stringify({ apk, ...badging, appLinks: filters.filter((f) => f.autoVerify) }, null, 2));
  if (problems.length > 0) {
    for (const p of problems) console.error(`FAIL: ${p}`);
    process.exit(1);
  }
  console.log("APK OK");
}
