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

for (const [text, type] of [
  ["+1幽魂的魔符", "食腐蟲后魔符"],
  ["+1藍球的魔符", "反芻鳥魔符"],
]) {
  const request = task(text);
  assert.equal(RoomCore.compile(request, RoomCore.parse(request)).query.type, type);
}
const composite = task("3D內100血40總抗20混抗戒指");
const compact = RoomCore.compile(composite, RoomCore.parse(composite)).query;
assert.deepEqual(compact.filters.trade_filters.filters.price, {option: "divine", max: 3});
assert.deepEqual(compact.stats[0].filters, [
  {id: "pseudo.pseudo_total_life", value: {min: 100}},
  {id: "pseudo.pseudo_total_resistance", value: {min: 40}},
  {id: "pseudo.pseudo_total_chaos_resistance", value: {min: 20}},
]);
const elemental = task("生命80 混抗20 全抗70 紫晶戒指");
const jewelry = RoomCore.compile(elemental, RoomCore.parse(elemental)).query;
assert.equal(jewelry.type, "紫晶戒指");
assert.deepEqual(jewelry.stats[0].filters.at(-1), {
  id: "pseudo.pseudo_total_elemental_resistance", value: {min: 70},
});

const bow = task('250趴 箭袋弓');
const bowDiagnosis = {};
RoomCore.parse(bow, [], bowDiagnosis);
const bowReply = RoomResearch.compile(bow, RoomResearch.inspect(bow, bowDiagnosis, []), new Map()).result;
const bowQuery = RoomCore.compile(bow, bowReply).query;
assert.equal(bowQuery.name, '鰥寡之托');
assert.deepEqual(bowQuery.stats[0].filters, [
  {id: 'explicit.stat_1200678966', value: {min: 250}},
]);

for (const [realm, league, expected] of [
  ['tw', '巫影密會', '失落同心'], ['international', 'Covens', 'Lost Unity'],
]) {
  const item = RoomCore.create('失落同心 最大爆球', realm, league);
  const query = RoomCore.compile(item, RoomCore.parse(item)).query;
  assert.equal(query.name, expected);
  assert.deepEqual(query.stats[0].filters, [
    {id: 'implicit.stat_227523295', value: {min: 1}},
  ]);
}

function itemQuery(text) {
  const request = task(text);
  return RoomCore.compile(request, RoomCore.parse(request)).query;
}
const enlighten = itemQuery('21等 20品 啟蒙');
assert.equal(enlighten.type, '啟蒙輔助');
assert.deepEqual(enlighten.filters.misc_filters.filters, {gem_level:{min:21,max:21},quality:{min:20,max:20}});
const cluster = itemQuery('8天賦 大型星團珠寶 弓類傷害');
assert.equal(cluster.type, '巨型星團珠寶');
assert.deepEqual(cluster.stats[0].filters, [
  {id:'enchant.stat_3086156145',value:{min:8,max:8}},
  {id:'enchant.stat_3948993189',value:{option:4}},
]);
const belt = itemQuery('獵首 瓦出力量');
assert.equal(belt.name, '獵首');
assert.deepEqual(belt.filters.misc_filters.filters, {corrupted:{option:'true'}});
assert.deepEqual(belt.stats[0].filters, [{id:'implicit.stat_734614379',value:{min:1}}]);
