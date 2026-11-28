import assert from "node:assert/strict";
import { test } from "node:test";
import { isCompletePng, readPngHeader } from "../src/png.js";
import { fakePng } from "./fixtures.js";

test("reads PNG dimensions and color type", () => {
  const header = readPngHeader(fakePng(1024));
  assert.deepEqual(header, { width: 1024, height: 1024, colorType: 6 });
});

test("rejects a non-PNG and a truncated header", () => {
  assert.throws(() => readPngHeader(Buffer.from("not a png")), /complete PNG header/);
  const bad = fakePng(64);
  bad[0] = 0;
  assert.throws(() => readPngHeader(bad), /Not a PNG/);
});

test("requires a terminating IEND chunk", () => {
  const complete = fakePng(64);
  assert.equal(isCompletePng(complete), true);
  assert.equal(isCompletePng(complete.subarray(0, 33)), false);
  assert.equal(isCompletePng(Buffer.concat([complete, Buffer.from([1, 2, 3])])), false);
});
