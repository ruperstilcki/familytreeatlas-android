// SPEC §14 risk 3: the Kotlin/JS build of `core` must be usable from plain JavaScript (and later React).
// Run with: ./gradlew :core:jsSmokeTest   (builds the library, then runs `node --test js-smoke/`)
import { test } from "node:test";
import assert from "node:assert/strict";
import { formatVersion, canReadFormat } from "../build/dist/js/productionLibrary/familytreeatlas-core.mjs";

test("exported functions are callable from JS", () => {
  assert.equal(typeof formatVersion, "function");
  assert.equal(formatVersion(), 1);
});

test("Kotlin Int and Boolean map to JS number and boolean", () => {
  assert.equal(canReadFormat(1), true);
  assert.equal(canReadFormat(formatVersion() + 1), false);
});
