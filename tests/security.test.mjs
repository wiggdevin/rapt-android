import assert from "node:assert/strict";
import { test } from "node:test";
import { read, trackedFiles } from "./helpers.mjs";

const tracked = trackedFiles();

test("no signing or credential files are tracked", () => {
  const banned = /\.(jks|keystore|p12|pfx|pem|key|aab|apk)$|(^|\/)(keystore\.properties|google-services\.json|local\.properties|\.env(\..*)?)$|service-account.*\.json$/i;
  assert.deepEqual(tracked.filter((f) => banned.test(f) && !f.endsWith(".env.example")), []);
});

test(".gitignore blocks keystores and Play credentials", () => {
  const ignore = read(".gitignore");
  for (const rule of ["*.jks", "*.keystore", "keystore.properties", "google-services.json", "*service-account*.json"]) {
    assert.ok(ignore.split("\n").includes(rule), `.gitignore lacks ${rule}`);
  }
});

test("workflows pin actions to a commit and keep the token read-only", () => {
  for (const file of [".github/workflows/ci.yml", ".github/workflows/android-release.yml"]) {
    const yml = read(file);
    assert.match(yml, /^permissions:\n  contents: read$/m, `${file} must default to a read-only token`);
    for (const use of yml.matchAll(/uses:\s*(\S+)/g)) assert.match(use[1], /@[0-9a-f]{40}$/, `${file}: ${use[1]} is not pinned to a commit SHA`);
    assert.doesNotMatch(yml, /pull_request_target/, `${file} must not run with secrets on fork pull requests`);
    assert.match(yml, /npm ci --ignore-scripts/);
    assert.doesNotMatch(yml, /npm (ci|install)(?! --ignore-scripts)/);
  }
});

test("CI runs the full gate and never touches secrets", () => {
  const ci = read(".github/workflows/ci.yml");
  for (const step of ["npm run typecheck", "npm test", "npm run build", "testDebugUnitTest", "lintDebug", "assembleDebug", "bundleRelease", "scripts/verify-apk.mjs"]) {
    assert.ok(ci.includes(step), `ci.yml lacks ${step}`);
  }
  assert.doesNotMatch(ci, /secrets\./);
  assert.doesNotMatch(ci, /^\s*environment:/m);
});

test("the release workflow signs only inside the protected environment", () => {
  const release = read(".github/workflows/android-release.yml");
  assert.match(release, /^    environment: play-release$/m);
  assert.doesNotMatch(release, /^\s*pull_request:/m);
  assert.match(release, /workflow_dispatch:/);
  assert.match(release, /default: draft/);
  assert.match(release, /rm -f "\$\{RUNNER_TEMP\}\/upload\.jks"/);
  assert.match(release, /jarsigner -verify/);
  // Secrets reach steps through env or `with`, never interpolated into a shell script.
  for (const block of release.matchAll(/run: \|\n((?:\s{10,}.*\n?)+)/g)) assert.doesNotMatch(block[1], /\$\{\{\s*secrets\./);
  assert.doesNotMatch(release, /run: .*\$\{\{\s*secrets\./);
});

test("native code exposes no JavaScript-callable methods and refuses non-Scene-Viewer intents", () => {
  const plugin = read("android/app/src/main/java/com/zerosum/raptcards/RaptShellPlugin.java");
  assert.doesNotMatch(plugin, /@PluginMethod/);
  assert.match(plugin, /IntentLinkPolicy\.isSceneViewer/);
  assert.match(plugin, /intent\.setComponent\(null\)/);
  assert.match(plugin, /intent\.setSelector\(null\)/);
  assert.match(plugin, /DeepLinkRouter\.resolve/);
});
