import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { chmodSync, copyFileSync, mkdirSync, mkdtempSync, realpathSync, rmSync, symlinkSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { after, before, test } from "node:test";
import { read, root } from "./helpers.mjs";
import { EXPECTED } from "../scripts/verify-apk.mjs";
import { OFFSET_FILE, parseOffset, PLAY_MAX_VERSION_CODE, versionCodeProblems } from "../scripts/version-code.mjs";

test("the offset file holds one whole number of at most nine digits", () => {
  assert.doesNotThrow(() => parseOffset(read(OFFSET_FILE)), "the committed file");
  assert.equal(parseOffset("0"), 0);
  assert.equal(parseOffset("0\n"), 0);
  assert.equal(parseOffset("999999999\n"), 999_999_999);
  for (const text of ["", "\n", "-1", "+1", "1.0", "1e3", "0x10", "010", " 1", "1 ", "1\n\n", "1\r\n", "1 2", "1000000000", String(PLAY_MAX_VERSION_CODE)]) {
    assert.throws(() => parseOffset(text), /must hold one whole number/, JSON.stringify(text));
  }
});

test("a signed build must carry the run number plus the committed offset", () => {
  assert.deepEqual(versionCodeProblems({ versionCode: "12", runNumber: "12", offset: 0 }), []);
  assert.deepEqual(versionCodeProblems({ versionCode: "112", runNumber: "12", offset: 100 }), []);
  for (const versionCode of ["12", "111", "113", "0112", null]) {
    assert.match(versionCodeProblems({ versionCode, runNumber: "12", offset: 100 }).join(), /expected 112 \(run number 12 \+ 100 /, String(versionCode));
  }
  for (const runNumber of [undefined, "", "0", "-3", "1.5", "twelve"]) {
    assert.match(versionCodeProblems({ versionCode: "12", runNumber, offset: 0 }).join(), /no versionCode to work out/, String(runNumber));
  }
  assert.deepEqual(versionCodeProblems({ versionCode: String(PLAY_MAX_VERSION_CODE), runNumber: "1", offset: PLAY_MAX_VERSION_CODE - 1 }), []);
  assert.match(versionCodeProblems({ versionCode: "2100000001", runNumber: "2", offset: PLAY_MAX_VERSION_CODE - 1 }).join(), /above what Google Play accepts/);
});

// The command of the compute step, on a copy with an offset of its own, so that ignoring the file would show.
test("the release job's versionCode is the run number plus the offset in the file, and nothing else", (t) => {
  // The real path: the temporary directory is itself behind a symlink on macOS.
  const copy = realpathSync(mkdtempSync(join(tmpdir(), "version-code-")));
  t.after(() => rmSync(copy, { recursive: true, force: true }));
  mkdirSync(join(copy, "scripts"));
  mkdirSync(join(copy, "android"));
  copyFileSync(`${root}scripts/version-code.mjs`, join(copy, "scripts", "version-code.mjs"));
  /** @param {string} text @param {Record<string, string>} runner @param {string} [dir] */
  const compute = (text, runner, dir = copy) => {
    writeFileSync(join(copy, OFFSET_FILE), text);
    return spawnSync(process.execPath, [join(dir, "scripts", "version-code.mjs")], { encoding: "utf8", env: { PATH: process.env.PATH, ...runner } });
  };
  // A variable left in the environment settings from before changes nothing.
  const good = compute("100\n", { GITHUB_RUN_NUMBER: "12", RAPT_VERSION_CODE_OFFSET: "7" });
  assert.deepEqual([good.status, good.stdout], [0, "RAPT_VERSION_CODE=112\n"], good.stderr);
  symlinkSync(copy, join(copy, "link"));
  assert.equal(compute("100\n", { GITHUB_RUN_NUMBER: "12" }, join(copy, "link")).stdout, "RAPT_VERSION_CODE=112\n", "through a symlink");
  // Nothing on stdout when it fails, so nothing reaches the job's environment.
  for (const [text, runner] of /** @type {const} */ ([["100\n", {}], ["ten\n", { GITHUB_RUN_NUMBER: "12" }]])) {
    const bad = compute(text, runner);
    assert.deepEqual([bad.status, bad.stdout], [1, ""]);
    assert.match(bad.stderr, /^::error::/);
  }
});

// The command the release job runs, with a stand-in for the SDK's aapt2 that describes a conforming APK.
let sdk = "";

/** @param {string} versionCode */
function writeApk(versionCode) {
  const badging = [
    `package: name='${EXPECTED.packageName}' versionCode='${versionCode}' versionName='0.1.0'`,
    `sdkVersion:'${EXPECTED.minSdk}'`,
    `targetSdkVersion:'${EXPECTED.targetSdk}'`,
    ...EXPECTED.requiredPermissions.map((p) => `uses-permission: name='${p}'`),
  ].join("\n");
  const name = (/** @type {string} */ element, /** @type {string} */ value) => [`        E: ${element} (line=1)`, `          A: android:name(0x01010003)="${value}"`];
  const data = (/** @type {string} */ attribute, /** @type {string} */ value) => [`        E: data (line=1)`, `          A: android:${attribute}(0x0101002b)="${value}"`];
  // The checkout-return change adds fields to the contract. Read them when present, so this holds either way.
  const links = /** @type {{ appLinkActions?: string[], appLinkCategories?: string[], appLinkPaths?: string[] }} */ (/** @type {object} */ (EXPECTED));
  const xmltree = [
    "E: manifest (line=1)",
    "  E: application (line=1)",
    "    E: activity (line=1)",
    "      E: intent-filter (line=1)",
    "        A: android:autoVerify(0x010104ee)=true",
    ...(links.appLinkActions ?? ["android.intent.action.VIEW"]).flatMap((a) => name("action", a)),
    ...(links.appLinkCategories ?? ["android.intent.category.DEFAULT", "android.intent.category.BROWSABLE"]).flatMap((c) => name("category", c)),
    ...data("scheme", "https"),
    ...data("host", EXPECTED.appLinkHost),
    ...EXPECTED.appLinkPathPrefixes.flatMap((p) => data("pathPrefix", p)),
    ...(links.appLinkPaths ?? []).flatMap((p) => data("path", p)),
  ].join("\n");
  writeFileSync(join(sdk, "badging.txt"), `${badging}\n`);
  writeFileSync(join(sdk, "xmltree.txt"), `${xmltree}\n`);
}

before(() => {
  sdk = realpathSync(mkdtempSync(join(tmpdir(), "fake-sdk-")));
  const tools = join(sdk, "build-tools", "36.0.0");
  mkdirSync(tools, { recursive: true });
  writeFileSync(join(tools, "aapt2"), `#!/bin/sh\nexec cat "$ANDROID_HOME/$2.txt"\n`);
  chmodSync(join(tools, "aapt2"), 0o755);
  writeFileSync(join(sdk, "app.apk"), "");
  // The check runs from a copy with an offset that is not 0, so that ignoring the file would show.
  mkdirSync(join(sdk, "repo", "scripts"), { recursive: true });
  mkdirSync(join(sdk, "repo", "android"));
  for (const script of ["verify-apk.mjs", "version-code.mjs"]) copyFileSync(`${root}scripts/${script}`, join(sdk, "repo", "scripts", script));
  writeFileSync(join(sdk, "repo", OFFSET_FILE), "100\n");
});

after(() => rmSync(sdk, { recursive: true, force: true }));

/**
 * @param {string} versionCode
 * @param {Record<string, string>} releaseEnv What the release workflow would have set.
 * @param {string[]} [flags]
 */
function verify(versionCode, releaseEnv, flags = ["--release"]) {
  writeApk(versionCode);
  return spawnSync(process.execPath, [join(sdk, "repo", "scripts", "verify-apk.mjs"), ...flags, join(sdk, "app.apk")], {
    encoding: "utf8",
    env: { PATH: process.env.PATH, ANDROID_HOME: sdk, ...releaseEnv },
  });
}

const signed = { RAPT_UPLOAD_KEYSTORE_FILE: "upload.jks", GITHUB_RUN_NUMBER: "12" };

test("the release job's APK check passes the run number plus the offset and refuses any other", () => {
  const good = verify("112", signed);
  assert.equal(good.status, 0, good.stderr);
  assert.match(good.stdout, /APK OK/);
  for (const flags of [["--release"], []]) {
    const bad = verify("113", signed, flags);
    assert.equal(bad.status, 1);
    assert.match(bad.stderr, /^FAIL: versionCode is 113, expected 112 /);
    assert.doesNotMatch(bad.stdout, /APK OK/);
  }
  const unnumbered = verify("112", { RAPT_UPLOAD_KEYSTORE_FILE: "upload.jks" });
  assert.equal(unnumbered.status, 1);
  assert.match(unnumbered.stderr, /no versionCode to work out/);
});

test("an unsigned build is not held to a run number", () => {
  const result = verify("1", { GITHUB_RUN_NUMBER: "12" });
  assert.equal(result.status, 0, result.stderr);
});

// The versionCode of a release rests on these lines of the release workflow.
test("the release workflow builds the checked code and verifies it before anything leaves the runner", () => {
  const workflow = read(".github/workflows/android-release.yml");
  // Runs do not overlap. That does not order them: a run keeps the number it got when it was started.
  assert.match(workflow, /^concurrency:\n  group: android-release\n  cancel-in-progress: false$/m);
  const release = workflow.split(/^  release:\n/m)[1];
  // The whole step: no `if:` that could skip it, and nothing after the command that could hide a failure.
  assert.match(release, /^      - name: Verify the release APK[^\n]*\n        run: node scripts\/verify-apk\.mjs --release \S+\.apk\n\n/m);
  const at = (/** @type {string} */ text) => {
    const index = release.indexOf(text);
    assert.notEqual(index, -1, `the release job lacks: ${text}`);
    assert.equal(release.indexOf(text, index + 1), -1, `the release job has twice: ${text}`);
    return index;
  };
  const order = [
    'run: node scripts/version-code.mjs >> "$GITHUB_ENV"',
    'echo "RAPT_UPLOAD_KEYSTORE_FILE=${RUNNER_TEMP}/upload.jks" >> "$GITHUB_ENV"',
    "./gradlew --no-daemon testReleaseUnitTest lintRelease assembleRelease bundleRelease",
    "node scripts/verify-apk.mjs --release android/app/build/outputs/apk/release/app-release.apk",
    "uses: actions/upload-artifact@",
    "uses: r0adkll/upload-google-play@",
  ].map(at);
  assert.deepEqual(order, [...order].sort((a, b) => a - b));
  // An upload happens only when the person starting the run asks for one.
  assert.match(workflow, /^      upload:\n        description: [^\n]*\n        type: boolean\n        default: false$/m);
  assert.match(release, /^        if: \$\{\{ inputs\.upload && env\.HAS_PLAY_CREDENTIALS == 'true' \}\}\n        uses: r0adkll\/upload-google-play@/m);
  // Nothing else sets the code, and the committed file is the only copy of the offset.
  assert.doesNotMatch(workflow, /RAPT_VERSION_CODE_OFFSET|RAPT_VERSION_CODE[=:]/);
  // Only the keystore is removed after a failure. Nothing is published after one.
  const afterFailure = release.split(/^      - /m).filter((step) => /always\(\)|failure\(\)|cancelled\(\)|success\(\)|continue-on-error/.test(step));
  assert.equal(afterFailure.length, 1);
  assert.match(afterFailure[0], /^name: Remove the keystore\n/);
});
