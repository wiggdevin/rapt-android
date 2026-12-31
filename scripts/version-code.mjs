// The rule that keeps versionCode going up from one release to the next.
//
//   versionCode = the release workflow's run number + the number in android/version-code-offset.txt
//
// GitHub numbers the runs of one workflow 1, 2, 3 and so on, and the offset may only be raised, so
// each release gets a higher code than the one before. It is enforced twice:
//   release-source.mjs, before any job that can see a secret: the commit being released must carry
//     the highest offset main has ever had;
//   verify-apk.mjs, on the signed build: its versionCode must be the run number plus that offset.
//
// Neither asks Google Play. Renaming or replacing .github/workflows/android-release.yml starts its
// run numbers again at 1, and moving the offset file forgets its history. Before either, raise the
// offset past the last code Play accepted.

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

/**
 * What is wrong with the versionCode of a signed build. Empty means nothing.
 * @param {{ versionCode: string | null, runNumber: string | undefined, offset: number }} build
 * @returns {string[]}
 */
export function versionCodeProblems({ versionCode, runNumber, offset }) {
  if (!runNumber || !/^[1-9]\d*$/.test(runNumber)) {
    return [`GITHUB_RUN_NUMBER is ${JSON.stringify(runNumber ?? null)}, so the versionCode cannot be checked`];
  }
  const expected = Number(runNumber) + offset;
  if (expected > PLAY_MAX_VERSION_CODE) return [`versionCode would be ${expected}, above what Google Play accepts`];
  if (versionCode !== String(expected)) {
    return [
      `versionCode is ${versionCode}, expected ${expected} (run number ${runNumber} + ${offset} from ${OFFSET_FILE}). ` +
        `RAPT_VERSION_CODE_OFFSET in the play-release environment must be ${offset} (unset means 0)`,
    ];
  }
  return [];
}
