import assert from "node:assert/strict";
import { execFileSync, spawnSync } from "node:child_process";
import { test } from "node:test";
import { PACKAGE_NAME, buildAssetLinks, normalizeFingerprint } from "../scripts/assetlinks.mjs";
import { root } from "./helpers.mjs";

const hex = "ab".repeat(32);
const colon = Array(32).fill("AB").join(":");

test("normalizes fingerprints with or without colons", () => {
  assert.equal(normalizeFingerprint(hex), colon);
  assert.equal(normalizeFingerprint(colon.toLowerCase()), colon);
  assert.equal(normalizeFingerprint(`  ${colon}\n`), colon);
});

test("rejects anything that is not a SHA-256 fingerprint", () => {
  for (const bad of ["", "abc", "ab".repeat(20), "zz".repeat(32), `${hex}00`]) assert.throws(() => normalizeFingerprint(bad));
  assert.throws(() => buildAssetLinks([]));
});

test("builds the statement Android verifies for App Links", () => {
  const other = "cd".repeat(32);
  const links = buildAssetLinks([hex, colon, other]);
  assert.equal(links.length, 1);
  assert.deepEqual(links[0].relation, ["delegate_permission/common.handle_all_urls"]);
  assert.equal(links[0].target.namespace, "android_app");
  assert.equal(links[0].target.package_name, PACKAGE_NAME);
  assert.equal(PACKAGE_NAME, "com.zerosum.raptcards");
  assert.deepEqual(links[0].target.sha256_cert_fingerprints, [colon, normalizeFingerprint(other)]);
});

test("the CLI prints JSON, and fails without a fingerprint", () => {
  const out = execFileSync(process.execPath, ["scripts/assetlinks.mjs", hex], { cwd: root, encoding: "utf8" });
  assert.deepEqual(JSON.parse(out), buildAssetLinks([hex]));
  assert.equal(spawnSync(process.execPath, ["scripts/assetlinks.mjs"], { cwd: root }).status, 1);
});
