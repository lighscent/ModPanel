import assert from "node:assert/strict";
import { test } from "node:test";
import { fixtureCatalog } from "./fixtures.js";
import { buildVariantJobs } from "../src/variants.js";

test("builds the verified variant set", () => {
  const jobs = buildVariantJobs(fixtureCatalog);

  assert.equal(jobs.length, 26);
  assert.equal(new Set(jobs.map((entry) => entry.file)).size, jobs.length);

  const potion = jobs.find((entry) => entry.file === "items/potion_strength.png");
  assert.deepEqual(
    { id: potion.id, kind: potion.kind, variantId: potion.variantId, effect: potion.potionEffect },
    {
      id: "minecraft:potion",
      kind: "item",
      variantId: "minecraft:potion#strength",
      effect: "minecraft:strength",
    },
  );
  assert.equal(potion.displayName, "Potion of Strength");

  const leather = jobs.find((entry) => entry.file === "items/leather_helmet_red.png");
  assert.equal(leather.leatherColor, -65536);
  assert.equal(leather.displayName, "Leather Cap (Red)");

  const star = jobs.find((entry) => entry.file === "items/firework_star_blue.png");
  assert.equal(star.fireworkColor, -16776961);

  const bow = jobs.find((entry) => entry.file === "items/bow_pulling_0.png");
  assert.equal(bow.id, "minecraft:bow");
  assert.equal(bow.renderId, "minecraft:bow_pulling_0");
  assert.equal(bow.variant, "pulling_0");

  assert.equal(jobs.every((entry) => entry.variantId && entry.variant), true);
});
