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

function lockedQuery(text) {
  const request = task(text);
  const exactUnique = PoeNamed.analyze(text, []);
  const result = exactUnique?.args ? {
    v: 1, id: request.id, realm: request.realm, action: 'unique_trade', args: exactUnique.args,
  } : RoomCore.parse(request);
  return RoomCore.compile(request, result).query;
}
const stat = (id, min) => ({id, value:{min}});
const life = 'pseudo.pseudo_total_life';
const ele = 'pseudo.pseudo_total_elemental_resistance';
const chaos = 'pseudo.pseudo_total_chaos_resistance';
const speed = 'pseudo.pseudo_increased_movement_speed';
const notable = (id, option) => ({id, value:{option}});
for (const [text, identity, expected] of [
  ['血90 全抗80 混抗25 跑速30 異色鞋', {type:'異色鞋'},
    [stat(life,90),stat(ele,80),stat(chaos,25),stat(speed,30)]],
  ['中型星團 召喚物生命', {type:'中型星團珠寶'}, [notable('enchant.stat_3948993189',30)]],
  ['小型星團 火焰抗性', {type:'小型星團珠寶'}, [notable('enchant.stat_3948993189',46)]],
  ['法血 4水', {name:'魔血'}, [{id:'explicit.stat_2651470813',value:{min:4,max:4}}]],
  ['血100全抗90混沌抗25紫晶戒指', {type:'紫晶戒指'}, [stat(life,100),stat(ele,90),stat(chaos,25)]],
  ['三項 憎恨基礎暴率 紀律擊回', {name:'看守之眼',type:'三相珠寶'},
    [{id:'explicit.stat_2753985507'},{id:'explicit.stat_3765507527'}]],
  ['藍王對碰 屍骨盟約', {name:'禁忌血肉'}, [notable('explicit.stat_2460506030',23572)]],
  ['紅王對碰 屍骨盟約', {name:'禁忌烈焰'}, [notable('explicit.stat_1190333629',23572)]],
  ['三球鞋', {name:'芮勒蓋許的急躁',type:'儀式短靴'}, []],
  ['大CI', {name:'薛朗的護身長袍',type:'秘術長衣'}, []],
]) {
  const query = lockedQuery(text);
  for (const [field, value] of Object.entries(identity)) assert.equal(query[field], value, text);
  assert.deepEqual(query.stats[0].filters, expected, text);
}
const boots = lockedQuery('護甲鞋 30跑');
assert.deepEqual(boots.filters.armour_filters.filters, {ar:{min:1}});
assert.equal(boots.filters.type_filters.filters.category.option, 'armour.boots');
assert.deepEqual(boots.stats[0].filters,[stat(speed,30)]);
assert.deepEqual(lockedQuery('對碰 屍骨盟約').stats[0], {
  type:'count',value:{min:1},filters:[
    notable('explicit.stat_2460506030',23572),notable('explicit.stat_1190333629',23572),
  ],
});
