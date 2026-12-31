#!/usr/bin/env node
// Builds the Digital Asset Links file that verifies Android App Links for raptcards.com.
//
//   node scripts/assetlinks.mjs <SHA-256 fingerprint> [more fingerprints...] > assetlinks.json
//
// Publish the output at https://raptcards.com/.well-known/assetlinks.json (served as
// application/json, HTTP 200, no redirect). Pass the Play App Signing certificate fingerprint,
// plus the upload-key fingerprint if sideloaded release builds should verify too.
// Fingerprints are public values, not secrets.
import { pathToFileURL } from "node:url";

export const PACKAGE_NAME = "com.zerosum.raptcards";
export const RELATION = "delegate_permission/common.handle_all_urls";

const FINGERPRINT = /^([0-9A-F]{2}:){31}[0-9A-F]{2}$/;

/**
 * @param {string} raw SHA-256 certificate fingerprint, with or without colons, any case.
 * @returns {string} 32 upper-case hex pairs joined by colons.
 */
export function normalizeFingerprint(raw) {
  const hex = String(raw).trim().replace(/[:\s]/g, "").toUpperCase();
  if (!/^[0-9A-F]{64}$/.test(hex)) {
    throw new Error(`Not a SHA-256 certificate fingerprint (need 64 hex digits): ${JSON.stringify(raw)}`);
  }
  const out = /** @type {string[]} */ (hex.match(/.{2}/g)).join(":");
  if (!FINGERPRINT.test(out)) throw new Error("fingerprint normalisation failed");
  return out;
}

/**
 * @param {string[]} fingerprints
 * @param {string} [packageName]
 */
export function buildAssetLinks(fingerprints, packageName = PACKAGE_NAME) {
  if (!Array.isArray(fingerprints) || fingerprints.length === 0) {
    throw new Error("At least one SHA-256 certificate fingerprint is required");
  }
  const unique = [...new Set(fingerprints.map(normalizeFingerprint))];
  return [
    {
      relation: [RELATION],
      target: {
        namespace: "android_app",
        package_name: packageName,
        sha256_cert_fingerprints: unique,
      },
    },
  ];
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  try {
    process.stdout.write(`${JSON.stringify(buildAssetLinks(process.argv.slice(2)), null, 2)}\n`);
  } catch (error) {
    console.error(error instanceof Error ? error.message : error);
    console.error("Usage: node scripts/assetlinks.mjs <SHA-256 fingerprint> [more...]");
    process.exit(1);
  }
}
