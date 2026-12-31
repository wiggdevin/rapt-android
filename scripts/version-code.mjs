// How a release's versionCode is made, and what is checked about it.
//
//   versionCode = the release workflow's run number + the number in android/version-code-offset.txt
//
// GitHub numbers the runs of one workflow 1, 2, 3 and so on, and the offset may only be raised, so
// a run started later gets a higher code. The release workflow runs this file to work the code out,
// and two checks hold it to the rule:
//   release-source.mjs, before any job that can see a secret: the commit being released must carry
//     the highest offset main has ever had;
//   verify-apk.mjs, on the signed build: its versionCode must be the run number plus that offset.
//
// Nothing here compares one release with another, or asks Google Play, so codes can reach Play out
// of order (docs/RELEASE.md). Renaming or replacing .github/workflows/android-release.yml starts its
// run numbers again at 1, and moving the offset file forgets its history. Before either, raise the
// offset to at least the highest code Play has.
//
//   node scripts/version-code.mjs >> "$GITHUB_ENV"
import { readFileSync, realpathSync } from "node:fs";
import { fileURLToPath } from "node:url";

export const OFFSET_FILE = "android/version-code-offset.txt";

/** The highest versionCode Google Play accepts. */
export const PLAY_MAX_VERSION_CODE = 2_100_000_000;

/**
 * Nine digits at most. A longer number is a typo, and refusing it keeps one that slips into main's
 * history from using up the codes left below Play's maximum.
 *
 * @param {string} text Contents of the offset file.
 * @returns {number} The offset. Throws on anything but one such whole number.
 */
export function parseOffset(text) {
  const digits = /^(0|[1-9]\d{0,8})\n?$/.exec(text)?.[1];
  if (digits === undefined) {
    throw new Error(`${OFFSET_FILE} must hold one whole number of at most nine digits, not ${JSON.stringify(text)}`);
  }
  return Number(digits);
}

/** The offset of the checked out commit. */
export const readOffset = () => parseOffset(readFileSync(new URL(`../${OFFSET_FILE}`, import.meta.url), "utf8"));

/**
 * The versionCode of one run. Throws when there is none that Google Play would take.
 * @param {string | undefined} runNumber
 * @param {number} offset
 */
export function versionCodeFor(runNumber, offset) {
  if (!runNumber || !/^[1-9]\d*$/.test(runNumber)) {
    throw new Error(`GITHUB_RUN_NUMBER is ${JSON.stringify(runNumber ?? null)}, so there is no versionCode to work out`);
  }
  const code = Number(runNumber) + offset;
  if (code > PLAY_MAX_VERSION_CODE) throw new Error(`versionCode would be ${code}, above what Google Play accepts`);
  return code;
}

/**
 * What is wrong with the versionCode of a signed build. Empty means nothing.
 * @param {{ versionCode: string | null, runNumber: string | undefined, offset: number }} build
 * @returns {string[]}
 */
export function versionCodeProblems({ versionCode, runNumber, offset }) {
  let expected;
  try {
    expected = versionCodeFor(runNumber, offset);
  } catch (error) {
    return [error instanceof Error ? error.message : String(error)];
  }
  if (versionCode === String(expected)) return [];
  return [`versionCode is ${versionCode}, expected ${expected} (run number ${runNumber} + ${offset} from ${OFFSET_FILE})`];
}

// Compared as real paths: reached through a symlink, the step must not do nothing and succeed.
if (process.argv[1] && realpathSync(process.argv[1]) === fileURLToPath(import.meta.url)) {
  try {
    console.log(`RAPT_VERSION_CODE=${versionCodeFor(process.env.GITHUB_RUN_NUMBER, readOffset())}`);
  } catch (error) {
    console.error(`::error::${error instanceof Error ? error.message : error} (docs/RELEASE.md)`);
    process.exitCode = 1;
  }
}
