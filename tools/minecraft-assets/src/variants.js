import path from "node:path";

export function localName(id) {
  const colon = id.indexOf(":");
  return colon < 0 ? id : id.slice(colon + 1);
}

function job(base, id, file, extra) {
  return {
    id,
    renderId: id,
    kind: "item",
    variant: null,
    variantId: null,
    file,
    displayName: base.name,
    model: base.model ?? null,
    potionEffect: null,
    leatherColor: null,
    fireworkColor: null,
    fluid: null,
    portal: null,
    ...extra,
  };
}

export function buildVariantJobs(catalog) {
  const byId = new Map(catalog.items.map((entry) => [entry.id, entry]));
  const jobs = [];
  const potionForms = [
    ["minecraft:potion", "Potion"],
    ["minecraft:splash_potion", "Splash Potion"],
    ["minecraft:lingering_potion", "Lingering Potion"],
  ];

  for (const [itemId, label] of potionForms) {
    const base = byId.get(itemId);
    if (!base) continue;
    for (const effect of catalog.effects) {
      const effectName = localName(effect.id);
      jobs.push(job(base, itemId, `items/${localName(itemId)}_${effectName}.png`, {
        variant: effectName,
        variantId: `${itemId}#${effectName}`,
        displayName: `${label} of ${effect.name}`,
        potionEffect: effect.id,
      }));
    }
  }

  const arrow = byId.get("minecraft:tipped_arrow");
  if (arrow) {
    for (const effect of catalog.effects) {
      const effectName = localName(effect.id);
      jobs.push(job(arrow, arrow.id, `items/tipped_arrow_${effectName}.png`, {
        variant: effectName,
        variantId: `${arrow.id}#${effectName}`,
        displayName: `${arrow.name} of ${effect.name}`,
        potionEffect: effect.id,
      }));
    }
  }

  for (const piece of [
    "minecraft:leather_helmet",
    "minecraft:leather_chestplate",
    "minecraft:leather_leggings",
    "minecraft:leather_boots",
  ]) {
    const base = byId.get(piece);
    if (!base) continue;
    for (const dye of catalog.dyes) {
      const dyeName = localName(dye.id);
      jobs.push(job(base, piece, `items/${localName(piece)}_${dyeName}.png`, {
        variant: dyeName,
        variantId: `${piece}#${dyeName}`,
        displayName: `${base.name} (${dye.name})`,
        leatherColor: dye.argb,
      }));
    }
  }

  const star = byId.get("minecraft:firework_star");
  if (star) {
    for (const dye of catalog.dyes) {
      const dyeName = localName(dye.id);
      jobs.push(job(star, star.id, `items/firework_star_${dyeName}.png`, {
        variant: dyeName,
        variantId: `${star.id}#${dyeName}`,
        displayName: `${star.name} (${dye.name})`,
        fireworkColor: dye.argb,
      }));
    }
  }

  const states = [
    ["minecraft:bow", "pulling_0", "Pulling 0"],
    ["minecraft:bow", "pulling_1", "Pulling 1"],
    ["minecraft:bow", "pulling_2", "Pulling 2"],
    ["minecraft:crossbow", "pulling_0", "Pulling 0"],
    ["minecraft:crossbow", "pulling_1", "Pulling 1"],
    ["minecraft:crossbow", "pulling_2", "Pulling 2"],
    ["minecraft:crossbow", "arrow", "Loaded Arrow"],
    ["minecraft:crossbow", "firework", "Loaded Firework"],
  ];
  for (const [baseId, state, label] of states) {
    const base = byId.get(baseId);
    if (!base) continue;
    const renderId = `minecraft:${localName(baseId)}_${state}`;
    jobs.push(job(base, baseId, `items/${localName(baseId)}_${state}.png`, {
      renderId,
      variant: state,
      variantId: `${baseId}#${state}`,
      displayName: `${base.name} (${label})`,
    }));
  }

  return jobs.sort((a, b) => a.file.localeCompare(b.file) || (a.variantId ?? "").localeCompare(b.variantId ?? ""));
}

export function uniqueFiles(jobs) {
  return new Set(jobs.map((entry) => entry.file)).size === jobs.length;
}

export function variantBaseNames(jobs) {
  return new Set(jobs.map((entry) => path.basename(entry.file)));
}
