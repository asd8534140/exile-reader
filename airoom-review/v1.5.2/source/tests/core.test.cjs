const {test}=require('node:test'),assert=require('node:assert/strict');
require('../dist/catalog');require('../dist/poe-catalog');require('../dist/poe-named');
require('../dist/handoff-knowledge');require('../dist/handoff');require('../dist/core');const C=RoomCore;
const t=(s='戒指')=>C.create(s,'tw','巫影密會');
test('TradeFinder 字典與雙條件',()=>{const j=t('生命至少80、三抗總和90的戒指'),r=C.parse(j),q=C.compile(j,r);assert.equal(q.query.filters.type_filters.filters.category.option,'accessory.ring');assert.deepEqual(q.query.stats[0].filters.map(f=>f.value),[{min:80},{min:90}]);assert.equal(new URL(C.tradeURL(j,r)).host,'pathofexile.tw');});
test('上界與未知條件不省略',()=>{assert.equal(C.parse(t('火抗30以下的腰帶')).args.stats[0].max,30);for(const s of ['三抗30戒指','召喚物生命80戒指','生命80戒指不要腐化','生命80%戒指','鞋子或手套','生命30','鞋子80','稀有戒指'])assert.equal(C.parse(t(s)),null,s);});
test('裝備原文',()=>{const j=t('Rarity: Rare\nSmall Ring\n--------\n+12 to maximum Life');const r=C.parse(j);assert.equal(r.args.item,j.text);assert.throws(()=>C.validate(j,{...r,args:{item:r.args.item+'!'}}));});
test('狀態、超時、身分與白名單',()=>{const j=t(),r=C.parse(j);for(const k of [{action:'shell'},{id:crypto.randomUUID()},{realm:'international'},{href:'https://example.org'},{args:{category:'oops',stats:[]}}])assert.throws(()=>C.validate(j,{...r,...k}));j.state='cancelled';assert.throws(()=>C.validate(j,r));j.state='pending';j.expires=0;assert.throws(()=>C.validate(j,r));});
test('上下限與重複詞綴',()=>{const j=t('生命80戒指'),r=C.parse(j),f=r.args.stats[0];for(const stats of [[f,f],[{...f,max:60}],[{...f,min:'80'}],[{...f,min:null}],[{...f,id:'unknown'}]])assert.throws(()=>C.validate(j,{...r,args:{...r.args,stats}}));});
test('教學與完整 Worker 快照',()=>{const a=C.rule('火炕','stat','pseudo.pseudo_total_fire_resistance');const p={v:1,terms:[a],meta:{complete:true,total:1,count:1,pack_version:1}};assert.equal(C.parse(t('火炕30戒指'),C.unpack(p)).args.stats[0].id,a.v);assert.throws(()=>C.unpack({...p,meta:{...p.meta,complete:false}}));assert.throws(()=>C.rule('戒指','category','accessory.belt'));});
test('導覽與多輪交接保留前一輪',()=>{const j=t('編年史：永恆珠寶');assert.equal(C.parse(j).action,'chronicle');assert.match(C.prompt(j,'GPT 複核',[],['上次回覆']),/上次回覆/);});
test('已記錄 Work 回應可編譯',()=>{const r=require('./work-bridge-live.json').reply,j=C.create('測試','tw','巫影密會',r.id);assert.deepEqual(C.compile(j,r).query.stats[0].filters.map(f=>f.value.min),[85,30]);});
test('真實配裝需求保留生命、三抗各自門檻和 2D 預算',()=>{
 const t=RoomCore.create('幫我買 生命80～120、三抗各30的戒指，2D以內','tw','巫影密會');
 const r=RoomCore.parse(t);
 const q=RoomCore.compile(t,r).query;
 assert.equal(q.filters.trade_filters.filters.price.option,'divine');
 assert.equal(q.filters.trade_filters.filters.price.max,2);
 assert.equal(q.stats[0].filters.length,4);
 assert.deepEqual(q.stats[0].filters[0],{id:'pseudo.pseudo_total_life',value:{min:80,max:120}});
});

test('GPT handoff.15 正式法壓 ID 可與生命及預算組合',()=>{
 const t=RoomCore.create('查價：生命80以上、法壓12%的手套，預算100C','tw','巫影密會');
 const r=RoomCore.parse(t);
 assert.ok(r?.args.stats.some(f=>f.id==='explicit.stat_3680664274'&&f.min===12));
 assert.equal(r.args.price.max,100);
});

test('正式詞包的火冰雙抗各30及三抗總和區間能編成正確條件',()=>{
 const create=text=>RoomCore.create(text,'tw','巫影密會');
 const dual=RoomCore.parse(create('幫我買 火冰雙抗各30以上的戒指，100C以內'));
 assert.ok(dual);
 assert.equal(dual.args.stats.length,2);
 assert.ok(dual.args.stats.every(x=>x.min===30));
 const total=RoomCore.parse(create('找 三抗總和90～120的戒指'));
 assert.ok(total?.args.stats.some(f=>f.id==='pseudo.pseudo_total_elemental_resistance'&&f.min===90&&f.max===120));
});

test('口語查價可落到具名傳奇，要求具體變體時不放寬',()=>{
 const count=PoeNamed.analyze('幫我查 4水穢生魔血多少錢', [{item:'mageblood',variant:'foulborn',suffix:'水',dimension:'utility_flask_count'}]);
 assert.equal(count.args.rolls[0].min,4);
});
