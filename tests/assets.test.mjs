import assert from "node:assert/strict";
import { test } from "node:test";
import { pngSize, read, trackedFiles } from "./helpers.mjs";

const res = "android/app/src/main/res";
const densities = { mdpi: 1, hdpi: 1.5, xhdpi: 2, xxhdpi: 3, xxxhdpi: 4 };
const tracked = trackedFiles();

/** @param {string} rel */
const dims = (rel) => {
  const { width, height } = pngSize(rel);
  return { width, height };
};

test("launcher icons exist at every density with the right pixel size", () => {
  for (const [name, scale] of Object.entries(densities)) {
    assert.deepEqual(dims(`${res}/mipmap-${name}/ic_launcher.png`), { width: 48 * scale, height: 48 * scale });
    assert.deepEqual(dims(`${res}/mipmap-${name}/ic_launcher_round.png`), { width: 48 * scale, height: 48 * scale });
    assert.deepEqual(dims(`${res}/mipmap-${name}/ic_launcher_foreground.png`), { width: 108 * scale, height: 108 * scale });
  }
});

test("adaptive icons point at the PNG artwork and a flat colour", () => {
  for (const file of ["ic_launcher.xml", "ic_launcher_round.xml"]) {
    const xml = read(`${res}/mipmap-anydpi-v26/${file}`);
    assert.match(xml, /<foreground android:drawable="@mipmap\/ic_launcher_foreground"\s*\/>/);
    assert.match(xml, /<background android:drawable="@color\/ic_launcher_background"\s*\/>/);
  }
});

test("splash images exist for portrait and landscape at every density", () => {
  for (const name of Object.keys(densities)) {
    const port = dims(`${res}/drawable-port-${name}/splash.png`);
    const land = dims(`${res}/drawable-land-${name}/splash.png`);
    assert.ok(port.height > port.width, `port-${name} must be portrait`);
    assert.deepEqual(land, { width: port.height, height: port.width });
  }
  pngSize(`${res}/drawable/splash.png`);
  assert.match(read(`${res}/values/styles.xml`), /<item name="android:background">@drawable\/splash<\/item>/);
});

test("the source artwork and Play listing icon are the documented sizes", () => {
  assert.deepEqual(dims("resources/icon.png"), { width: 1024, height: 1024 });
  // Google Play asks for a 512x512, 32-bit PNG: 8 bits per channel, RGBA (PNG colour type 6).
  assert.deepEqual(pngSize("resources/play-store-icon-512.png"), { width: 512, height: 512, bitDepth: 8, colorType: 6 });
  assert.match(read("resources/SOURCE.txt"), /No new artwork was drawn/);
});

// This covers the sources in this repository. AndroidX libraries ship their own vector and shape
// resources inside the built APK; those are not Rapt artwork and are out of scope here.
test("no drawn graphics in this repository: no SVG files and no vector or shape drawables", () => {
  assert.deepEqual(tracked.filter((f) => /\.svg$/i.test(f)), []);
  for (const file of tracked.filter((f) => f.startsWith(`${res}/`) && f.endsWith(".xml"))) {
    assert.doesNotMatch(read(file), /<(vector|shape|path|animated-vector|layer-list)\b/, `${file} draws a graphic`);
  }
  assert.deepEqual(tracked.filter((f) => /^android\/app\/src\/main\/res\/drawable[^/]*\/.*\.xml$/.test(f)), []);
});
