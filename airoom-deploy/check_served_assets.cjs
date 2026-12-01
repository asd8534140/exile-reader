"use strict";
const assert = require("node:assert/strict");
const path = require("node:path");
const directory = process.argv[2];
for (const file of [
  "catalog.js", "poe-catalog.js", "poe-named.js", "handoff-knowledge.js", "handoff.js",
  "core.js", "research-data.js", "research.js", "plan.js",
]) {
  require(path.resolve(directory, file));
}

const task = text => RoomCore.create(text, "tw", "巫影密會");
const ring = task("幫我買 生命80～120、三抗各30的戒指，2D以內");
const found = RoomCore.compile(ring, RoomCore.parse(ring)).query;
assert.equal(found.filters.type_filters.filters.category.option, "accessory.ring");
assert.deepEqual(found.filters.trade_filters.filters.price, {option: "divine", max: 2});
assert.equal(found.stats[0].filters.length, 4);
assert.deepEqual(found.stats[0].filters[0], {id: "pseudo.pseudo_total_life", value: {min: 80, max: 120}});
const talisman = task("+1幽魂的魔符");
assert.equal(RoomCore.parse(talisman).args.item.type, "食腐蟲后魔符");
const guide = task("編年史：永恆珠寶");
assert.equal(RoomCore.parse(guide).action, "chronicle");
console.log("Production-served assets verified offline: trade bounds, price and Chronicle navigation.");
