import { execFileSync } from "node:child_process";
import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

export const root = fileURLToPath(new URL("..", import.meta.url));

/** @param {string} rel */
export const read = (rel) => readFileSync(new URL(`../${rel}`, import.meta.url), "utf8");

/** @param {string} rel */
export const readBytes = (rel) => readFileSync(new URL(`../${rel}`, import.meta.url));

/** Files tracked or staged in the repository (what would be published). */
export const trackedFiles = () =>
  execFileSync("git", ["ls-files", "--cached", "--others", "--exclude-standard"], { cwd: root, encoding: "utf8" }).split("\n").filter(Boolean);

/**
 * Width and height from a PNG header.
 * @param {string} rel
 */
export function pngSize(rel) {
  const b = readBytes(rel);
  if (b.subarray(0, 8).toString("hex") !== "89504e470d0a1a0a") throw new Error(`${rel} is not a PNG`);
  return { width: b.readUInt32BE(16), height: b.readUInt32BE(20), bitDepth: b[24], colorType: b[25] };
}
