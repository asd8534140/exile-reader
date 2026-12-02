"""Assemble the v1.6 Worker overlay from the restored, verified v1.5.3 entry."""
import argparse
import gzip
import hashlib
import json
import shutil
from pathlib import Path

from catalog import forbidden_options, gemini_postings, runtime_catalog, scoped_options

HERE = Path(__file__).resolve().parent
BUILD = "1.7.1"
BASE = HERE.parent / "v1.5.3" / "candidate"
ENTRY_HASH = "69f59afd4ab7b55e84a528b4fa4fc126b27b4a1a22eab9a705625ea8c3f7019f"
DEPENDENCIES = {
    "teach-room-legacy.mjs": "26bd0d85328cf1444e53baec363c29cbc32f61dae6ee7cdde3aa0fe1c7419546",
    "d1-v1.5.sql": "0489817a1b9746dceaa0d1921152f5425165bf47d390169930bbdefe6821f7ae",
}


def splice(source, before, after):
    if source.count(before) != 1:
        raise SystemExit(f"Unexpected v1.5.3 source anchor: {before[:95]}")
    return source.replace(before, after, 1)


def mount_itemdb(source, catalogue):
    source = splice(source, "globalThis.RoomCore = (() => {", catalogue + "\n\nglobalThis.RoomCore = (() => {")
    source = splice(source, "    const itemName=input.replace(",
                    "    input=RoomAffix.fixedTalisman(input,t.realm);\n    const itemName=input.replace(")
    source = splice(source, "cat.stats.some(c=>c.id===f.id)||globalThis.RoomResearch",
                    "cat.stats.some(c=>c.id===f.id)||RoomAffix.label(f.id,t.realm)||globalThis.RoomResearch")
    source = splice(source, "(k==='stat'?cat.stats:cat.categories).some(c=>c.id===v)",
                    "((k==='stat'?cat.stats:cat.categories).some(c=>c.id===v)||k==='stat'&&RoomAffix.label(v,'tw'))")
    source = splice(
        source,
        "    const words = [...lexicon(rules), ...officialWords].sort((a,b)=>b.t.length-a.t.length);",
        """    const words = [...lexicon(rules), ...officialWords].sort((a,b)=>b.t.length-a.t.length);
    const wordAt=(raw,amountFirst=false)=>{
      const builtin=words.find(w=>(!amountFirst||w.k==='stat')&&raw.startsWith(w.t)&&
        (!/^[a-z]/u.test(w.t)||!/[a-z]/u.test(raw[w.t.length]??'')));
      const local=RoomAffix.head(raw,amountFirst);
      return local&&(!builtin||local.t.length>builtin.t.length)&&builtin?.k!=='category'?local:builtin;
    };""",
    )
    source = splice(source, r'raw.slice(0,end).matchAll(/\s+/gu)',
                    r'raw.slice(0,end).matchAll(/\s+|\d+%?(?=[\p{L}])/gu)')
    source = splice(
        source,
        r"""        if(amountFirst(next)||words.some(word=>word.k==='category'&&next.startsWith(word.t)||
          word.k==='stat'&&next.startsWith(word.t)&&
          /^(?:\s*(?:至少|最多|不低於|不超過|總和|[<>≥≤=])?\s*)[0-9]/u.test(next.slice(word.t.length)))){""",
        r"""        const nextWord=wordAt(next);
        if(amountFirst(next)||nextWord?.k==='category'||
          nextWord&&/^\s*(?:(?:至少|最多|不低於|不超過|總和|[<>≥≤=])\s*)?\d/u.test(next.slice(nextWord.t.length))){""",
    )
    source = splice(source, "          end=gap.index;",
                    r"          end=/^\s/u.test(gap[0])?gap.index:gap.index+gap[0].length;")
    source = splice(
        source,
        """      const word=words.find(w=>w.k==='stat'&&tail.startsWith(w.t)&&
        (!/^[a-z]/u.test(w.t)||!/[a-z]/u.test(tail[w.t.length]??'')));""",
        "      const word=wordAt(tail,true);",
    )
    source = splice(
        source,
        "        input=word.t+(prefix[1]??'')+prefix[2]+prefix[3]+tail.slice(word.t.length);",
        r"""        const rest=tail.slice(word.t.length);
        const direction=rest.match(/^\s*(以上|以下)/u);
        input=word.t+(prefix[1]??'')+prefix[2]+prefix[3]+(direction?.[1]??'')+
          '、'+rest.slice(direction?.[0].length??0);""",
    )
    source = splice(source, "      const w=words.find(w=>input.startsWith(w.t));", "      const w=wordAt(input);")
    source = splice(source, "      const w=wordAt(input);",
                    """      const identified=wordAt(input);
      const w=identified?.k==='stat'?{...identified,v:RoomAffix.forItem(identified.v,named?.item,t.realm)}:identified;""")
    source = splice(source, "      const range=input.match(",
                    r"""      if(RoomAffix.charge(w.v)){
        input=input.replace(/^(?=(?:[。.,，、；;]|$))/u,'1').replace(/^\+(?=\d)/u,'');
      }
      const range=input.match(""")
    source = splice(source, r'\s*(\d{1,5})(?![\d.])\s*(%?)\s*/u);',
                    r'\s*\+?(\d{1,5})(?![\d.])\s*(%?)\s*/u);')
    source = splice(source,
                    "&&['pseudo.pseudo_total_life','pseudo.pseudo_total_mana'].includes(w.v)",
                    "&&(w.percent===false||['pseudo.pseudo_total_life','pseudo.pseudo_total_mana'].includes(w.v))")
    source = splice(
        source,
        "      if(['三抗','全抗','全元素抗性'].includes(w.t)&&!input.startsWith('總和')){",
        """      if(w.k==='ambiguous'){
        diagnosis.affixAmbiguous=w.t;
        if(!capture(clause))return reject(clause);
        continue;
      }
      if(w.t==='三抗'&&!input.startsWith('總和')){""",
    )
    source = splice(
        source,
        "  function clarification(t, diagnosis) {",
        """  function clarification(t, diagnosis) {
    if(diagnosis.affixAmbiguous)return {
      reply:reply(t,'clarify',{text:'「'+diagnosis.affixAmbiguous+'」有多個正式詞綴，請補充完整名稱及詞綴來源。'}),
      code:'ambiguous_affix'
    };""",
    )
    return source


def restore_roll_resolution(source):
    source = splice(source, "  function measure(text) {\n",
                    r"""  function measure(text) {
    text=text.replace(/(\d)\s*趴(?=\s*(?:以上|以下|[~～–\-到至]|$))/gu,'$1%');
""")
    source = splice(source, "candidates.find(c=>c.explicit||c.stat.id===learned?.stat)",
                    "candidates.find(c=>c.explicit||c.stat.id===learned?.stat||"
                    "profile?.percentCount===1&&candidates.length===1)")
    source = splice(source, "if(!part.fixed&&!c.explicit&&research.percentCount===1",
                  "if(supplied===stat.id&&!c.explicit&&research.percentCount===1")
    source = splice(source, "    const compiled=compile(task,replaced,selection);\n    return {research:replaced,compiled};",
                    """    let compiled=compile(task,replaced,selection);
    if(!compiled&&selection.size){
      const accepted=compile(task,{...replaced,parts:[entry]},selection);
      const nextTask=accepted?.result&&replacePart(task,next.raw,fragment);
      if(nextTask)compiled={nextTask};
      else if(accepted?.range)compiled=accepted;
    }
    return compiled?{research:replaced,compiled}:null;""")
    source = splice(source, "  function incorporate(task,research,answer,rules) {",
              """  function replacePart(task,unknown,replacement) {
    const raw=task.text.normalize('NFKC').toLowerCase();
    const position=raw.indexOf(unknown);
    if(position<0||position!==raw.lastIndexOf(unknown))return null;
    return {...task,text:raw.slice(0,position)+replacement+raw.slice(position+unknown.length)};
  }

  function incorporate(task,research,answer,rules,scoped=[]) {""")
    source = splice(source, "  function splitMeasurement(text) {\n",
                    r"""  function splitMeasurement(text) {
    const prefix=text.match(/^([+-]?\d{1,5}\s*%?(?:以上|以下)?)\s*(\p{L}.*)$/u);
    if(prefix)return {label:prefix[2].trim(),raw:prefix[1].trim(),value:measure(prefix[1].trim())};
""")
    start = source.index("  function incorporate(task,research,answer,rules,scoped=[])")
    end = source.index("  return {answerText", start)
    source = source[:start] + (HERE / "clarification.js").read_text() + "\n" + source[end:]
    return splice(source, "  return {answerText,clarifiedUnit,",
                  r"""  function intrinsic(text,item,realm){
    const profile=profileFor(item,realm);
    if(!profile)return null;
    const clause=text.match(/^[^、,，；;]+/u)?.[0];
    if(!clause)return null;
    const matches=profile.stats.flatMap(stat=>{
      const bounds=namedMeasure(clean(clause),stat);
      return bounds?[{stat,bounds}]:[];
    });
    if(matches.length!==1)return null;
    const [{stat,bounds}]=matches;
    if(profile.currentRollBounds&&(bounds.min>stat.max||bounds.max!==null&&bounds.max<stat.min))return null;
    return {stat,bounds,rest:text.slice(clause.length).replace(/^[\s、,，；;]+/u,'')};
  }
  return {intrinsic,answerText,clarifiedUnit,""")



def mount_item_names(source, catalogue):
    source = splice(source, "globalThis.RoomCore = (() => {", catalogue + "\n\nglobalThis.RoomCore = (() => {")
    source = splice(source, "      exact(a,[identity===undefined?'category':'item','stats',...(a?.price===undefined?[]:['price'])]);",
                    """      const extras=['price','gem','corrupted','mirrored','identified','ilvl','links','defences','pair'].filter(field=>a[field]!==undefined);
      const scope=identity!==undefined?['item']:a.category!==undefined?['category']:[];
      exact(a,[...scope,'stats',...extras]);
      check(scope.length||a.stats?.length||['mirrored','corrupted','identified','ilvl','links'].some(key=>a[key]!==undefined),'缺少可核對的搜尋條件');
      if(a.defences!==undefined){
        const keys=Object.keys(a.defences??{});
        exact(a.defences,keys.filter(key=>['ar','ev','es'].includes(key)));
        check(keys.length>0&&keys.every(key=>{
          exact(a.defences[key],['min']);
          return a.defences[key].min===1;
        }),'防禦基底篩選無效');
      }
      if(a.pair!==undefined)check(a.category==='jewel'&&RoomItems.validPair(a.pair)&&a.stats?.length===0,'對碰配置無效');
      if(a.gem!==undefined){
        exact(a.gem,Object.keys(a.gem??{}).filter(key=>['level','quality'].includes(key)));
        check(identity&&RoomItems.verifies(identity,t.realm,'gem')&&
          Object.entries(a.gem).every(([key,value])=>Number.isInteger(value)&&value>=Number(key==='level')&&value<=100),
          '寶石等級或品質無效');
      }
      for(const field of ['corrupted','mirrored','identified'])
        if(a[field]!==undefined)check(typeof a[field]==='boolean','物品狀態條件無效');
      for(const [field,max] of [['ilvl',100],['links',6]])
        if(a[field]!==undefined)check(Number.isInteger(a[field])&&a[field]>=1&&a[field]<=max,'物品數值篩選無效');""")
    source = splice(source, "if (identity === undefined) {\n        check(equipment()?.category",
                    "if (identity === undefined && a.category!==undefined) {\n        check(equipment()?.category")
    source = splice(source, "      } else {\n        exact(identity,",
                    "      } else if(identity!==undefined) {\n        exact(identity,")
    source = splice(source, "check(confirmed && confirmed[0] === (named ? 'unique':'base') && confirmed[1] === identity.type,",
                    """check(confirmed && confirmed[0] === (named ? 'unique':'base') && confirmed[1] === identity.type||
          RoomItems.verifies(identity,t.realm),""")
    source = splice(source, "||RoomAffix.label(f.id,t.realm)||globalThis.RoomResearch",
                    """||RoomAffix.label(f.id,t.realm)||RoomItems.clusterStat(f.id,identity,t.realm)||RoomItems.exclusiveStat(f.id,identity)||
        a.corrupted&&RoomItems.vaalStat(f.id,identity,a.category)||globalThis.RoomResearch""")
    source = splice(source, "      const seen=new Set();\n      for(const f of a.stats){",
                    """      const cluster=identity&&RoomItems.verifies(identity,t.realm,'cluster');
      const seen=new Set();
      for(const f of a.stats){
        check(cluster?RoomItems.clusterStat(f.id,identity,t.realm):!RoomItems.isClusterStat(f.id),
          '詞綴不適用於鎖定的物品類別');
        check(!RoomItems.scopedOnly(f.id)||RoomItems.exclusiveStat(f.id,identity),'傳奇專屬詞綴與物品不符');""")
    source = splice(source, "rules.filter(r=>['stat','category'].includes(r.k)&&!isRetired(r.t))",
                    "rules.filter(r=>['stat','category'].includes(r.k)&&!isRetired(r.t)&&!RoomItems.isClusterStat(r.v))")
    source = splice(source, "||k==='stat'&&RoomAffix.label(v,'tw'))",
                    "||k==='stat'&&(RoomAffix.label(v,'tw')||RoomItems.isClusterStat(v)))")
    source = splice(source, "(f.min!==null || f.max!==null)",
                    "(f.min!==null || f.max!==null || RoomItems.clusterStat(f.id,identity,t.realm)&&RoomItems.option(f.id)||RoomItems.exclusiveStat(f.id,identity)||a.corrupted&&RoomItems.vaalStat(f.id,identity,a.category))")
    source = splice(source, """stats:[{type:'and',filters:r.args.stats.map(f=>({
      id:f.id,value:Object.fromEntries(['min','max'].filter(k=>f[k]!==null).map(k=>[k,f[k]]))
    }))}]""",
                    """stats:r.args.pair!==undefined?[RoomItems.pairedStats(r.args.pair)]:
      [{type:'and',filters:r.args.stats.map(RoomItems.tradeStat)}]""")
    source = splice(source, "      ...(r.args.price?{trade_filters:",
                    """      ...(r.args.defences?{armour_filters:{filters:r.args.defences}}:{}),
      ...(r.args.links!==undefined?{socket_filters:{filters:{links:{min:r.args.links}}}}:{}),
      ...(r.args.gem||['corrupted','mirrored','identified','ilvl'].some(key=>r.args[key]!==undefined)?{misc_filters:{filters:{
        ...Object.fromEntries(Object.entries(r.args.gem??{}).map(([key,value])=>
          [key==='level'?'gem_level':key,{min:value,max:value}])),
        ...Object.fromEntries(['corrupted','mirrored','identified'].filter(key=>r.args[key]!==undefined)
          .map(key=>[key,{option:String(r.args[key])}])),
        ...(r.args.ilvl!==undefined?{ilvl:{min:r.args.ilvl}}:{})
      }}}:{}),
      ...(r.args.price?{trade_filters:""")
    source = splice(source, "  function parse(t,rules=[],diagnosis={}) {",
                    "  function parseLocal(t,rules,diagnosis) {")
    source = splice(source, "    let input=t.text.normalize('NFKC').trim().toLowerCase();",
                    "    let input=RoomItems.prepare(t.text).text;")
    source = splice(source, "    const words = [...lexicon(rules), ...officialWords]",
                    """    for(const [id,aliases] of Object.entries({
      pseudo_total_life:['血','生命'],
      pseudo_total_elemental_resistance:['大抗'],
      pseudo_total_chaos_resistance:['混抗','混沌抗'],
      pseudo_increased_movement_speed:['跑','跑速'],
      pseudo_total_attack_speed:['攻速'],
      pseudo_total_cast_speed:['施速'],
      pseudo_global_critical_strike_multiplier:['爆傷','暴傷'],
      pseudo_global_critical_strike_chance:['爆率','暴率'],
    }))for(const t of aliases)officialWords.push({t,k:'stat',v:'pseudo.'+id,percent:id!=='pseudo_total_life'});
    const words = [...lexicon(rules), ...officialWords]""")
    source = splice(source, "    input=RoomAffix.fixedTalisman(input,t.realm);",
                    """    const defence=RoomItems.defence(input);
    if(defence)input=defence.rest;
    input=RoomAffix.fixedTalisman(input,t.realm);""")
    source = splice(source, "    const item = equipment()?.identity(itemName,t.realm);",
                    """    const prepared=RoomItems.prepare(itemName,wordAt);
    const exactItem=equipment()?.identity(itemName,t.realm);
    const legacy=exactItem?{term:itemName,item:exactItem,rest:''}:equipment()?.partialIdentity(itemName,t.realm);
    const nonGem=RoomItems.lockEquipment(prepared,t.realm,legacy);
    const pair=!nonGem&&!defence&&RoomItems.barePair(itemName);
    if(pair){
      diagnosis.itemCategory='unique';
      if(RoomItems.validPair(pair.option))
        return reply(t,'trade_search',{category:'jewel',stats:[],pair:pair.option,...(price?{price}:{})});
      diagnosis.localMessage='請補充對碰珠寶要配置的正式昇華名稱。';
      diagnosis.unknown=itemName;
      return null;
    }
    const categoryWord=itemName.split(/[\\s、，,；;。]+/u).some(term=>
      words.some(word=>word.k==='category'&&word.t===term));
    const lock=nonGem??(!categoryWord&&!defence?RoomItems.find(prepared,t.realm,'gem'):null);
    diagnosis.itemCategory=lock?.itemCategory;
    if(lock?.ambiguous){
      diagnosis.localMessage='符合多個正式物品名稱，請補充完整的物品名稱。';
      diagnosis.unknown=itemName;
      return null;
    }
    if(lock&&['gem','cluster'].includes(lock.itemCategory)){
      const {args,remaining}=RoomItems.special(lock,rules);
      if(!remaining.length)return reply(t,'trade_search',{...args,...(price?{price}:{})});
      diagnosis.itemSearch={lock,args,remaining};
      diagnosis.known={...args,...(price?{price}:{})};
      diagnosis.unknown=remaining[0];
      return null;
    }
    const item=lock?.rest===''?lock.item:null;""")
    source = splice(source, "    const partialItem=equipment()?.partialIdentity(itemName,t.realm);",
                    "    const partialItem=lock;")
    source = splice(source, "if (item) return reply(t,'trade_search',{item,stats:[],...(price?{price}:{})});",
                    """if (item) return reply(t,'trade_search',{item,stats:[],...(price?{price}:{}),
      ...(defence?{defences:defence.filters}:{})});""")
    source = splice(source, "    let category=null;\n    const stats=", "    let category=defence?.category??null,corrupted=false;\n    const stats=")
    source = splice(source, """(price?{price}:{})});
    const reject=fragment=>{""",
                    """(price?{price}:{}),...(corrupted?{corrupted:true}:{}),...(defence?{defences:defence.filters}:{})});
    const reject=fragment=>{""")
    source = splice(source, "      const leadingAmount=amountFirst(input);",
                    """      const vaal=RoomItems.vaal(input,named?.item,category);
      if(vaal?.ambiguous){
        diagnosis.affixAmbiguous=vaal.ambiguous;
        if(!capture(input))return reject(input);
        continue;
      }
      if(vaal?.unsupported){
        diagnosis.localMessage=vaal.message??'未找到適用於這件基底與數值格式的瓦爾隱性詞綴。';
        if(!capture(input))return reject(input);
        continue;
      }
      if(vaal){
        corrupted=true;
        const old=stats.get(vaal.id);
        const min=vaal.min===null?old?.min??null:Math.max(vaal.min,old?.min??vaal.min);
        stats.set(vaal.id,{id:vaal.id,min,max:null});
        input=vaal.rest;
        continue;
      }
      const exclusive=RoomItems.exclusive(input,named?.item);
      if(exclusive?.ambiguous){
        diagnosis.affixAmbiguous=exclusive.ambiguous;
        if(!capture(input))return reject(input);
        continue;
      }
      if(exclusive){
        const old=stats.get(exclusive.id);
        const min=exclusive.min===null?old?.min??null:Math.max(old?.min??exclusive.min,exclusive.min);
        stats.set(exclusive.id,{id:exclusive.id,min,max:null});input=exclusive.rest;
        continue;
      }
      const intrinsic=globalThis.RoomResearch?.intrinsic(input,named?.item,t.realm);
      if(intrinsic){
        const {stat,bounds,rest}=intrinsic,old=stats.get(stat.id);
        const min=bounds.min===null?old?.min??null:Math.max(old?.min??bounds.min,bounds.min);
        const max=bounds.max===null?old?.max??null:Math.min(old?.max??bounds.max,bounds.max);
        if(min!==null&&max!==null&&min>max)return reject(input);
        stats.set(stat.id,{id:stat.id,min,max});input=rest;
        continue;
      }
      const leadingAmount=amountFirst(input);""")
    return splice(source, "  function clarification(t, diagnosis) {",
                  """  function parse(t,rules=[],diagnosis={}){
    if(moduleFor(t.text)!=='poe1'||isItemText(t.text)||/^(編年史|資料)\\s*[:：]/u.test(t.text.trim()))
      return parseLocal(t,rules,diagnosis);
    const {filters,rest,conflict}=RoomItems.marketStatus(t.text.normalize('NFKC'));
    if(!rest&&!conflict&&Object.keys(filters).length)return reply(t,'trade_search',{stats:[],...filters});
    const normalized={...t,text:RoomItems.socketShorthand(rest)};
    const checkStatus=(result,trace)=>{
      if(conflict||filters.corrupted===false&&(result?.args.corrupted||trace.known?.corrupted)){
        trace.statusConflict=true;
        trace.localMessage='查詢中的污染狀態互相衝突，請確認要查已污染或未污染的裝備。';
        trace.unknown=t.text;
        return null;
      }
      if(trace.known)trace.known={...trace.known,...filters};
      return result?.action==='trade_search'?reply(t,'trade_search',{...result.args,...filters}):result;
    };
    const local=checkStatus(parseLocal(normalized,[],diagnosis),diagnosis);
    if(local||!rules.length||!diagnosis.unknown||diagnosis.localMessage)return local;
    const replay={};
    const learned=checkStatus(parseLocal(normalized,rules,replay),replay);
    const known=diagnosis.known??{stats:[]};
    const resolved=learned?.action==='trade_search'?learned.args:replay.known;
    if(!resolved||(diagnosis.itemCategory&&diagnosis.itemCategory!==replay.itemCategory)||
      (known.item&&JSON.stringify(known.item)!==JSON.stringify(resolved.item))||
      (known.category&&known.category!==resolved.category)||
      !known.stats.every(stat=>resolved.stats.some(next=>next.id===stat.id&&next.min===stat.min&&next.max===stat.max)))return null;
    Object.assign(diagnosis,replay);
    return learned;
  }
  function clarification(t, diagnosis) {
    if(diagnosis.localMessage)return {reply:reply(t,'clarify',{text:diagnosis.localMessage}),code:'unverified_implicit'};""")


def mount_follow_up(source):
    start = source.index(" if(out?.action==='clarify'&&(!t.relay||t.received)){")
    end = source.index(" const compatibleTrade=", start)
    fallback = source[source.index("   for(const choice of t.choices", start):end]
    source = source[:start] + " if(out?.action==='clarify'&&!t.question&&(!t.relay||t.received)){\n" + fallback.replace("  }\n }\n", " }\n", 1) + source[end:]
    source = splice(source, "!x.result&&!x.tradePlan&&!x.received", "(x.question||!x.result&&!x.tradePlan&&!x.received)")
    source = splice(source, "if(cloudMode){if(t&&!t.result&&!t.tradePlan)await submitCloud(t);return;}",
                    "if(cloudMode){if(t?.question)$('followUpAnswer')?.focus();else if(t&&!t.result&&!t.tradePlan)await submitCloud(t);return;}")
    source = splice(source, "function render(){\n", (HERE / "follow-up.js").read_text() + "\nfunction render(){\n")
    source = splice(source, "!diagnosis.categories&&!diagnosis.identity",
                    "!diagnosis.categories&&!diagnosis.identity&&!diagnosis.itemSearch")
    source = splice(source, "r.replaceChildren();el('h2'", "const draft=readFollowUp();r.replaceChildren();el('h2'")
    source = splice(source, "  t.relay&&!t.received&&!t.relayError?'等候回覆':tradeReady?'有找到':",
                    "  t.question?(t.received?'等候回覆':t.researching?'AI 正在解析':'正在送出補答'):\n"
                    "  t.relay&&!t.received&&!t.relayError?(t.researching?'AI 正在解析':'處理中'):tradeReady?'有找到':")
    source = splice(source, " if(!closed){\n const a=", " if(!closed){\n if(t.question)renderFollowUp(r,t,draft);\n const a=")
    source = splice(source, "x.expires>Date.now()?'處理中':'逾時'", "x.expires>Date.now()?(x.question&&x.received?'等候回覆':'處理中'):'逾時'")
    source = splice(source, "  x.choices=outcome.choices;x.confirmation=outcome.confirmation;x.question=outcome.question;",
                    """  if(outcome.status==='running'&&x.question)x.result=undefined;
  x.choices=outcome.choices;x.confirmation=outcome.confirmation;
  x.question=outcome.status==='needs_input'?outcome.question:undefined;""")
    source = splice(source, " if(cloudPosts.has(t.id))return;\n cloudPosts.add(t.id);\n try{\n  const pollUntil=Date.now()+45000;",
                    """ if(cloudPosts.has(t.id))return;
 cloudPosts.add(t.id);
 const pollUntil=Date.now()+45000;
 let started=false;
 try{""")
    source = splice(source, "   if(!x||x.state!=='pending')return;\n   x.relay=true;",
                    """   if(!x||x.state!=='pending'||x.expires<=Date.now())return;
   if(answer!==undefined&&(!x.received||!t.question?.id||x.question?.id!==t.question.id))return;
   started=true;
   x.relay=true;""")
    source = splice(source, "  if(load().tasks.find(x=>x.id===t.id)?.state!=='pending')return;",
                    "  if(!started||load().tasks.find(x=>x.id===t.id)?.state!=='pending')return;")
    source = splice(source, "   if(x?.state==='pending'&&!x.received)x.relayError=error.message;",
                    """   if(x?.state!=='pending'||x.received||x.pollUntil!==pollUntil)return;
   x.relayError=error.message;
   if(answer!==undefined)x.received=true;""")
    source = splice(source, "function answerCloud(t,answer){\n if(answer.trim())return submitCloud(t,false,answer.trim());\n}",
                    """function answerCloud(t,answer){
 const text=answer.trim();
 if(!text)throw Error('請填寫補充回答');
 return submitCloud(t,false,text);
}""")
    return source


def mobile_layout(assets):
    page = assets["index.html"]
    settings_start = page.index('<div class="cols">')
    settings_end = page.index('<button class="primary"', settings_start)
    settings = '<select id="realm" hidden><option value="tw">台服</option><option value="international">國際服</option></select>'
    settings += '<input id="league" type="hidden" value="巫影密會">'
    page = page[:settings_start] + page[settings_end:]
    page = splice(page, '<div class="chips"><button data-example="4水穢生魔血">試用 4水穢生魔血</button></div>\n', "")
    controls_start = page.index('<details id="planControls"')
    controls_end = page.index('<div class="chips" id="appPair"', controls_start)
    controls = page[controls_start:controls_end]
    page = page[:controls_start] + page[controls_end:]
    mode_start = page.index('<span class="mode" id="mode"')
    mode_end = page.index('</header>', mode_start)
    mode = page[mode_start:mode_end]
    page = page[:mode_start] + ('<div id="searchSettings" role="group" aria-label="伺服器">'
                               '<button type="button" data-realm="tw" aria-pressed="true">台服</button>'
                               '<button type="button" data-realm="international" aria-pressed="false">國際服</button>'
                               + settings + '</div>') + page[mode_end:]
    page = splice(page, '</main>', '<details class="panel" id="developerPanel"><summary>開發者除錯面板</summary>'
                  + mode + controls + '<div id="taskDiagnostics" hidden></div></details></main>')
    fields = (
        '<form id="classified"><h2>分類查詢與教學</h2>'
        '<label>裝備 / 基底<input name="equipment" maxlength="120" placeholder="例如：火袍"></label>'
        '<label>瓦詞 / 隱性<input name="implicit" maxlength="120" placeholder="例如：插槽+1"></label>'
        '<label>一般詞綴<input name="stat" maxlength="120" placeholder="例如：血100、火炕40"></label>'
        '<label>其他 / 狀態<input name="status" maxlength="120" placeholder="例如：6L 未瓦 未複製"></label>'
        '<button class="primary" type="submit">分類查詢並記住</button>'
        '<div id="classifiedChoices" aria-live="polite"></div></form>'
    )
    page = splice(page, '<label for="sentence">想找什麼裝備？</label>', '<label for="sentence">單格快查</label>')
    page = splice(page, '<div class="chips" id="appPair"', fields + '<div class="chips" id="appPair"')
    assets["index.html"] = page
    assets["studio.css"] += (HERE / "mobile-studio.css").read_text()

    script = (HERE / "market.js").read_text() + (HERE / "market-panel.js").read_text() + assets["studio.js"]
    script = splice(script, "r.replaceChildren();el('h2'",
                    "renderPrimary(t);$('taskDiagnostics').replaceChildren();$('taskDiagnostics').hidden=!t;"
                    "r.replaceChildren();el('h2'")
    script = splice(script, " addRow(r,t.realm==='tw'?'台服':'國際服',t.league);el('p',t.text,r);addRow(r,'狀態',status);",
                    " if(!tradeReady)addRow(r,'狀態',status);")
    script = splice(script, " if(status==='有找到')el('small','已找到可查的條件。掛單結果請看官方交易站。',r);\n", "")
    start = script.index(" const intent=t.trace?.intent;")
    end = script.index(" if(out?.action==='unique_trade'){", start)
    intent = script[start:end].replace("addRow(r,", "addRow(log,")
    script = script[:start] + script[end:]
    start = script.index(" if(out?.action==='unique_trade'){")
    end = script.index(" }else if(out){el('p'", start)
    script = script[:start] + """ if(tradeReady){
  renderBuyout(r,t,t.tradePlan??C.compile(t,out));
""" + script[end:]
    script = splice(script, " if(!closed){\n if(t.question)renderFollowUp(r,t,draft);\n const a=",
                    """ if(!closed&&t.question)renderFollowUp(r,t,draft);
 if(!closed&&!t.question&&!tradeReady){
 const a=""")
    script = splice(script, " action(a,'結案',()=>finishTask(t,'done'));\n action(a,'取消任務',()=>finishTask(t,'cancelled'));",
                    " if(t.relay&&!t.received)action(a,'取消',()=>finishTask(t,'cancelled'));")
    script = splice(script, " const log=el('details','',r);\n el('summary','解析・AI・學習紀錄',log);",
                    " const log=el('section','',$('taskDiagnostics'));\n el('h3','解析・AI・學習紀錄',log);\n" + intent)
    script = splice(script, " addRow(r,'本機解析',String(t.localMs??'—')+' ms');",
                    " addRow(log,'本機解析',String(t.localMs??'—')+' ms');")
    script = splice(script, "if(t.trace.unknown)addRow(log,tradeReady?'原先待核對':'待核對片段',t.trace.unknown);",
                    "if(!tradeReady&&t.trace.unknown)addRow(log,'待核對片段',t.trace.unknown);")
    script = splice(script, "$('submit').onclick=guard(()=>begin());",
                    """$('submit').onclick=guard(()=>begin());
$('newSearch').onclick=resetSearch;
$('sentence').addEventListener('input',()=>renderPrimary(current(load())));
for(const button of document.querySelectorAll('[data-realm]'))
 button.onclick=guard(()=>selectRealm(button.dataset.realm));""")
    script = splice(script, "$('sentence').value=t.text;", "")
    script = splice(script, """for(const b of document.querySelectorAll('[data-example]'))b.onclick=()=>{$('sentence').value=b.dataset.example;$('sentence').focus();};
""", "")
    script = splice(script, "if(frag.has('draft')){", "if(frag.has('draft')&&!hasSearchDraft()){")
    page = splice(page, '<button class="primary" id="submit">解析需求</button>',
                  '<button class="primary" id="submit">解析需求</button>'
                  '<button class="primary" id="newSearch" hidden>重新查詢</button>')
    page = splice(page, '<p id="cloudState" role="status"></p>',
                  '<p id="cloudState" role="status"></p>'
                  '<form id="geminiSettings"><label for="geminiKey">自訂 Gemini API Key</label>'
                  '<input id="geminiKey" type="password" autocomplete="off" maxlength="200" spellcheck="false">'
                  '<button type="submit">儲存在此瀏覽器</button><button id="geminiRemove" type="button">移除自訂金鑰</button>'
                  '<p id="geminiStatus" role="status"></p>'
                  '<small>請使用未啟用 Google Cloud Billing 的 Gemini 專案金鑰。</small></form>')
    assets["index.html"] = page
    script = splice(script, "if(!cloudConnected){$('cloudControls').open=true;return;}",
                    "if(!cloudConnected){$('developerPanel').open=true;$('cloudControls').open=true;$('cloudCode').focus();return;}")
    script = splice(script, "(x.question&&x.received?'等候回覆':'處理中')",
                    "(x.question&&x.received?'等候回覆':searchComplete(x)?'已完成':'處理中')")
    script = splice(script, "$('realm').onchange=()=>{$('league').value=$('realm').value==='tw'?'巫影密會':'Standard';};", "")
    script = splice(script, "async function begin(text=$('sentence').value){",
                    "async function begin(text=$('sentence').value,noAI=false){")
    script = splice(script, """ await write(s=>{
 const t=C.create(text,$('realm').value,$('league').value.trim());""",
                    """ const realm=$('realm').value;
 const queryTask=C.create(text,realm,RoomMarket.realm(realm).league);
 const remembered=cloudMode&&cloudConnected&&C.moduleFor(queryTask.text)==='poe1'
  ? await cloud('memory',{id:queryTask.id,text:queryTask.text,realm,league:queryTask.league}).catch(()=>null)
  : null;
 if($('realm').value!==realm)return;
 await write(s=>{
 const t=queryTask;""")
    script = splice(script, " if(existing){selected=existing.id;return;}",
                    """ if(existing&&!remembered?.reply){selected=existing.id;return;}""")
    script = splice(script, " const start=performance.now(),diagnosis={};",
                    """ if(remembered?.reply){
  applyResult(t,remembered.reply);t.trace=remembered.trace;t.modelRequests=0;
  s.tasks.unshift(t);selected=t.id;clearDraft();return;
 }
 const start=performance.now(),diagnosis={};""")
    script = splice(script, "else if(t&&!t.result&&!t.tradePlan)await submitCloud(t);",
                    "else if(t&&!t.result&&!t.tradePlan)await submitCloud(t,false,undefined,noAI);")
    script = splice(script, "async function submitCloud(t,confirmAlias=false,answer){",
                    "async function submitCloud(t,confirmAlias=false,answer,noAI=false,research=false){")
    script = splice(script, "function resolveCenter(t,confirmAlias=false){",
                    "function resolveCenter(t,confirmAlias=false,noAI=false){")
    script = splice(script, "expires:t.expires,...(confirmAlias?",
                    "expires:t.expires,...(cloudMode?{noAI,autoResearch:!noAI}:noAI?{noAI:true}:{}),...(confirmAlias?")
    script = splice(script, "已知條件優先用既有知識。未解片段由已啟用的 AI 核對。",
                    "先用本機資料核對。未辨識的條件會由 Gemini 接手。")
    script = splice(script, "'Content-Type':'application/json'},body:JSON.stringify(data),signal:AbortSignal.timeout(9000)",
                    "'Content-Type':'application/json',...geminiHeaders(op,data)},body:JSON.stringify(data),redirect:'error',signal:AbortSignal.timeout(op==='classify'?30000:9000)")
    script = splice(script, "await resolveCenter(t,confirmAlias):",
                    "await resolveCenter(t,confirmAlias,noAI):")
    script = splice(script, "   started=true;\n   x.relay=true;",
                    "   started=true;\n   x.researching=research||answer===undefined&&!noAI&&C.moduleFor(t.text)==='poe1';\n   x.relay=true;")
    script = splice(script, "  const outcome=answer===undefined?await resolveCenter",
                    "  const outcome=research?await cloud('research',{id:t.id,questionId:t.question?.id}):\n"
                    "    answer===undefined?await resolveCenter")
    script = splice(script, "   if(answer!==undefined)x.received=true;",
                    "   if(answer!==undefined||research)x.received=true;")
    script = splice(script, "  addRow(log,providerNames.join(' → ')||'AI API',String(i.requests??0)+' 次');",
                    """  addRow(log,'AI API 次數',String(i.requests??0)+' 次');
  if(i.model)addRow(log,'AI 模型',i.model);
  if(i.provider==='gemini')el('small','D1 依 Gemini 免費方案記錄用量，Google 計費以專案設定為準。',log);
  if(i.error)addRow(log,'AI 狀態',i.error);""")
    script = splice(script, "  const providerNames=(i.providers??(i.provider?[i.provider]:[])).map(model=>model==='openai'?'GPT':'Claude');\n","")
    script = splice(script, " if(t.relay&&!t.received)action(a,'取消',()=>finishTask(t,'cancelled'));",
                    """ if(t.relay&&!t.received)action(a,'取消',()=>finishTask(t,'cancelled'));
 if(cloudMode&&(!cloudConnected&&!t.result||t.received&&t.relayError))
   action(a,'交給 AI 解析',()=>researchCloud(t));""")
    assets["studio.js"] = script + "\n" + (HERE / "classified-ui.js").read_text()


def assemble(source, enable_r8=False):
    source = splice(source, 'const STUDIO_BUILD = "1.5.3";', f'const STUDIO_BUILD = "{BUILD}";')
    source = splice(source, 'const cfg = studio ? studioProvider(env, which) : realConfig(env)[which];',
                    '''const gemini=studio&&which==="gemini";
  const cfg=gemini?(options.geminiKey?{key:options.geminiKey,model:STUDIO_GEMINI_MODEL}:null):
    studio?studioProvider(env,which):realConfig(env)[which];''')
    source = splice(source, 'const providerLabel = which === "openai" ? "GPT" : "Claude";',
                    'const providerLabel=gemini?"Gemini":which==="openai"?"GPT":"Claude";')
    source = splice(source, 'const rsv = await reserve(env, which, cfg.model, maximum, maxOut, note);',
                    '''const rsv=gemini?await studioGeminiReserve(env,cfg.model,note):
    await reserve(env,which,cfg.model,maximum,maxOut,note);''')
    source = splice(source, '  try {\n  if (which === "openai") {',
                    '''  try {
  if(gemini){
    ({text,tin,tout,stopReason}=await studioGeminiRequest(cfg.key,system,user,maxOut,options.timeoutMs));
  }else if(which==="openai"){''')
    source = splice(source, '{studio:true,timeoutMs:providers.length>1?12000:18000}',
                    '{studio:true,timeoutMs:providers.length>1?12000:18000,geminiKey:analysis.geminiKey}')
    source = splice(source, 'lesson.source=which==="anthropic"?"claude-verified":"gpt-verified";',
                    'lesson.source=which==="gemini"?"gemini-verified":which==="anthropic"?"claude-verified":"gpt-verified";')
    source = splice(source, 'const usage = { requests: 1, tokens:',
                    'const usage = { requests: 1, model:cfg.model, tokens:')
    source = splice(source, 'error.studioUsage = { requests: 1, tokens:',
                    'error.studioUsage = { requests: 1, model:cfg.model, tokens:')
    source = splice(source, '      costUsd:(prior.costUsd??0)+(current.costUsd??0),',
                    '''      costUsd:(prior.costUsd??0)+(current.costUsd??0),
      reservedUsd:(prior.reservedUsd??0)+(current.reservedUsd??0)||undefined,''')
    source = splice(
        source,
        "function studioRange(task,range) {",
        (HERE / "research.js").read_text() + "\n" + (HERE / "gemini-catalog.js").read_text()
        + "\n" + (HERE / "classified.js").read_text()
        + "\nfunction studioRange(task,range) {",
    )
    # Preserve the existing named/local shortcuts and general-game inference.
    source = splice(
        source,
        "const prompt=analysis.study?studioStudyPrompt(task,analysis.study,analysis.semantic):"
        "analysis.prompt&&analysis.research?analysis.prompt:analysis.workerPrompt;",
        "const prompt=poe?studioResearchPrompt(task,analysis):analysis.workerPrompt;",
    )
    source = splice(source, "enc.encode(prompt).length>2400",
                    "enc.encode(prompt).length>(poe?STUDIO_RESEARCH_LIMIT:2400)")
    source = splice(
        source,
        "const inferred=await studioInfer(env,task,{...analysis,knowledge},prompt,providers,fingerprint);",
        """const input={...analysis,knowledge};
    const inferred=RoomCore.moduleFor(task.text)==="poe1"?
      await studioInferResearch(env,task,input,providers,fingerprint,started):
      await studioInfer(env,task,input,prompt,providers,fingerprint);""",
    )
    source = splice(
        source,
        "const {verified,which}=inferred;",
        """const {verified,which}=inferred;
    if(verified.intent)analysis.trace={...analysis.trace,intent:verified.intent};
    if(verified.unapplied?.length)analysis.trace={...analysis.trace,unapplied:verified.unapplied};
    analysis.researchReply=verified;""",
    )
    source = splice(
        source,
        '  return {status:"needs_input",reply:studioReply(task,questionText),trace:analysis.trace,',
        '''  const research=analysis.researchReply;
  return {status:"needs_input",reply:studioReply(task,research?.question??questionText),trace:analysis.trace,''',
    )
    source = splice(source, 'const questionText=followUp?', 'const questionText=followUp?.answer?')
    source = splice(
        source,
        "question:{id,options},\n    continuation:",
        "question:{id,options:research?.options??options},\n    continuation:",
    )
    source = splice(
        source,
        "initialText:followUp?.original??task.text,history:followUp?.history??[],noAI:analysis.noAI===true},",
        """initialText:followUp?.original??task.text,history:followUp?.history??[],noAI:analysis.noAI===true,
      researchPending:research?.pending,intent:analysis.trace?.intent},""",
    )
    source = splice(
        source,
        "let verified=analysis.result?{result:analysis.result}:null;",
        """const pending=original.continuation.researchPending;
  let verified=studioConfirmResearch(task,analysis,knowledge,pending,spoken)??
    (!pending&&analysis.result?{result:analysis.result}:null);
  const staleConfirmation=pending&&!verified&&studioResearchConfirmation(spoken);""",
    )
    source = splice(source, "if(!verified&&analysis.clarification&&selected){",
                    "if(!pending&&!verified&&analysis.clarification&&selected){")
    source = splice(source, "if(!verified&&analysis.study){", "if(!pending&&!verified&&analysis.study){")
    source = splice(
        source,
        "const dialogue={original:original.continuation.initialText??text,question:original.reply.args.text,\n"
        "    answer,history:[...history,{question:original.reply.args.text,answer}].slice(-3)};",
        """const dialogue={original:original.continuation.initialText??text,question:original.reply.args.text,
    answer,history:[...history,{question:original.reply.args.text,answer}],
    previousIntent:original.continuation.intent};""",
    )
    source = splice(source, "analysis.noAI=original.continuation.noAI===true||input.noAI===true;", "analysis.noAI=true;")
    start = source.index("    if(!verified?.range&&!repeated&&!analysis.noAI&&analysis.study){")
    end = source.index("    const response=studioOutcome", start)
    source = source[:start] + source[end:]
    source = splice(
        source,
        """    const response=studioOutcome(row,input.id,original.owner!==input.id);
    response.reply.args.text=verified?.range?studioRange(task,verified.range).args.text:
      repeated?response.reply.args.text:
        "我已收到你的補充。請選擇列出的效果，或描述這個百分比影響哪一項。";
    return json(response);
  }
  const lesson=studioStatEvidence(analysis,verified);
  let outcome;
  if(verified.nextTask){""",
        """    if(repeated)return json(studioOutcome(row,input.id,original.owner!==input.id));
    verified={ask:true,range:verified?.range};
  }
  const lesson=studioStatEvidence(analysis,verified);
  let outcome;
  if(verified.ask){
    analysis.trace={...analysis.trace,intent:original.continuation.intent};
    outcome=studioQuestion(task,analysis,"parse_failed");
    if(verified.range)outcome.reply=studioRange(task,verified.range);
  }else if(verified.nextTask){""",
    )
    source = splice(source, "delete outcome.continuation;", "delete outcome.continuation;\n  delete outcome.taskContext;")
    source = splice(
        source,
        "const finishAt = Date.now();",
        """if(RoomCore.moduleFor(task.text)==="poe1")
    outcome.taskContext={original:analysis.dialogue?.original??task.text,dialogue:analysis.dialogue,
      task:{text:task.text,realm:task.realm,league:task.league}};
  const finishAt = Date.now();""",
    )
    source = splice(
        source,
        "outcome={...outcome,owner:task.id,requestFingerprint,\n    inference:",
        "outcome={...outcome,owner:task.id,requestFingerprint,taskContext:{original:dialogue.original,dialogue},\n    inference:",
    )
    source = splice(
        source,
        "const repeated=history.length>0&&RoomResearch.answerText(history.at(-1).answer)===spoken;",
        """const previous=history.at(-1);
  const repeated=previous?.question===original.reply.args.text&&RoomResearch.answerText(previous.answer)===spoken;""",
    )
    source = splice(
        source,
        'outcome=studioQuestion(task,analysis,"parse_failed");',
        """outcome=studioQuestion(task,analysis,"parse_failed");
    outcome.reply=studioReply(task,staleConfirmation?
      "原本的詞義目前無法重新核對。請補充正式詞綴名稱。":
      "未能核對補答。請輸入正式詞綴名稱或 ID。");""",
    )
    # Retire the invalid test alias from clients' derived caches while retaining its D1 record.
    source = splice(source, "      env.DB.prepare(`DELETE FROM airoom_v15_knowledge WHERE ${predicate}`),\n", "")
    # Both r8 operations use the same service binding and connection verification.
    r8_start = source.index("async function studioSemanticPlan(")
    r8_end = source.index("function studioCompactPlan(", r8_start)
    r8_enabled = json.dumps(enable_r8)
    source = source[:r8_start] + f"const STUDIO_ENABLE_R8 = {r8_enabled};\n" + """function studioR8Configured(env){
  return STUDIO_ENABLE_R8&&Boolean(env.AIROOM_R8||(env.AIROOM_R8_URL&&env.AIROOM_R8_TOKEN));
}

async function studioR8Request(env,operation,body,timeout) {
  const service=env.AIROOM_R8;
  if(!studioR8Configured(env))return null;
  try{
    const url=service?new URL("https://airoom-r8.internal/"+operation):new URL(env.AIROOM_R8_URL);
    if(url.protocol!=="https:"||url.username||url.password||url.search||url.hash)return null;
    if(!service&&operation==="lookup")url.pathname=url.pathname.replace(/[^/]*$/, "lookup");
    const headers={"Content-Type":"application/json"};
    if(!service)headers.Authorization="Bearer "+env.AIROOM_R8_TOKEN;
    const request=new Request(url,{method:"POST",body:JSON.stringify(body),headers,
      redirect:"manual",signal:AbortSignal.timeout(timeout)});
    const response=await (service?service.fetch(request):fetch(request));
    return response.ok?await response.json():null;
  }catch{return null;}
}

async function studioSemanticPlan(env,task,knowledge){
  if(!studioR8Configured(env)||task.text.length>1000)return null;
  const plan=await studioR8Request(env,"plan",{text:task.text,realm:task.realm==="tw"?"tw":"en",
    aliases:knowledge.semanticRules.slice(0,128)},8500);
  if(plan?.engine!=="r8-dual-handoff.15"||!Array.isArray(plan.known)||!Array.isArray(plan.unresolved)||
    (plan.trade!==null&&!RoomPlan.valid(plan.trade)))return null;
  return plan;
}

""" + source[r8_end:]
    # A saved intent survives brief gateway errors or a later model abstention.
    source = splice(
        source,
        "analysis.dialogue=dialogue;",
        "analysis.dialogue=dialogue;\n  if(dialogue.previousIntent)analysis.trace={...analysis.trace,intent:dialogue.previousIntent};",
    )
    # Retain the POE task and diagnostics so a truncated answer can be clarified.
    source = splice(source, 'if(code==="validation_failed"&&RoomCore.moduleFor(task.text)==="poe1"){',
                    'if(!analysis.autoResearch&&["validation_failed","response_truncated"].includes(code)&&RoomCore.moduleFor(task.text)==="poe1"){')
    source = splice(source, '  const options=analysis.clarification?.choices?.map',
                    r'''  const unit=study?.currentRollBounds&&study.percentCount===1&&/^[+-]?\d{1,5}$/u.test(unknown??"");
  const options=analysis.clarification?.choices?.map''')
    source = splice(source, '    (resistance?["三種各自達標","三抗總和"]',
                    '    (unit?[{key:"百分比",label:"百分比"}]:resistance?["三種各自達標","三抗總和"]')
    source = splice(source, "RoomResearch.clarifiedUnit(task,analysis.study,spoken,knowledge.scoped)",
                    "RoomResearch.clarifiedUnit(task,analysis.study,selected?.key??spoken,knowledge.scoped)")
    source = splice(source, "RoomResearch.incorporate(task,analysis.study,selected?.key??spoken,knowledge.rules)",
                    "RoomResearch.incorporate(task,analysis.study,selected?.key??spoken,knowledge.rules,knowledge.scoped)")
    source = splice(source, "RoomResearch.incorporate(task,analysis.study,target.label,analysis.knowledge.rules)",
                    "RoomResearch.incorporate(task,analysis.study,target.label,analysis.knowledge.rules,analysis.knowledge.scoped)")
    source = splice(source, """  const knowledge = await studioRules(env, task);
  const analysis = RoomResolver.run({ task, ...knowledge });
  analysis.noAI=input.noAI===true;""",
                    """  const local=RoomResolver.run({task,rules:[],scoped:[]});
  const knowledge=local.result?null:await studioRules(env,task);
  const analysis=knowledge?RoomResolver.run({task,...knowledge}):local;
  analysis.noAI=RoomCore.moduleFor(task.text)==="poe1"?input.noAI!==false:input.noAI===true;
  analysis.autoResearch=input.autoResearch===true&&!analysis.noAI;
  analysis.geminiKey=analysis.autoResearch?geminiKey:null;""")
    source = splice(source, "  if(!pending&&!verified&&analysis.study){",
                    """  if(!pending&&!verified&&analysis.itemSearch)
    verified=RoomItems.answer(task,analysis.itemSearch,spoken,knowledge.rules);
  if(!pending&&!verified&&analysis.study){""")
    source = splice(source, " if(result)return {result};\n const clarification",
                    """ if(result)return {result};
 if(diagnosis.itemSearch)return {itemSearch:diagnosis.itemSearch,
   trace:{trade:diagnosis.known,unknown:diagnosis.unknown}};
 const clarification""")
    source = splice(source, '  const poe=RoomCore.moduleFor(task.text)==="poe1";\n  if(analysis.range)',
                    """  const poe=RoomCore.moduleFor(task.text)==="poe1";
  if(analysis.itemSearch&&!analysis.autoResearch){
    analysis.noAI=true;
    return studioWaitForAnswer(env,task,studioQuestion(task,analysis,"parse_failed"));
  }
  if(analysis.range)""")
    source = splice(source, '  if(poe&&(input.noAI===true||knownAmbiguity||!providers.length))',
                    r'''  const unitPending=analysis.study?.currentRollBounds&&analysis.study?.percentCount===1&&
    analysis.study.parts.some(part=>!part.fixed&&/^[+-]?\d{1,5}$/u.test(part.raw));
  if(poe&&(analysis.noAI||!analysis.autoResearch&&(knownAmbiguity||unitPending)||!providers.length))''')
    source = splice(source, '  if(analysis.clarification)return studioWaitForAnswer',
                    '  if(analysis.clarification&&!analysis.autoResearch)return studioWaitForAnswer')
    source = splice(source, '  const providers=["anthropic","openai"].filter(which=>studioProvider(env,which));\n  const unitPending=',
                    '''  const providers=analysis.autoResearch?(analysis.geminiKey?["gemini"]:[]):
    ["anthropic","openai"].filter(which=>studioProvider(env,which));
  const unitPending=''')
    source = splice(source, '  if(poe&&(analysis.noAI||!analysis.autoResearch&&(knownAmbiguity||unitPending)||!providers.length))',
                    '''  if(analysis.autoResearch&&poe&&!providers.length){
    return studioWaitForAnswer(env,task,studioGeminiFailure(task,analysis,"api_config","尚未設定有效的 Gemini API Key。"));
  }
  if(poe&&(analysis.noAI||!analysis.autoResearch&&(knownAmbiguity||unitPending)||!providers.length))''')
    source = splice(source, '  if(!prompt||enc.encode(prompt).length>(poe?STUDIO_RESEARCH_LIMIT:2400)){',
                    '''  if(!prompt||enc.encode(prompt).length>(poe?STUDIO_RESEARCH_LIMIT:2400)){
    if(poe&&analysis.autoResearch)return studioWaitForAnswer(env,task,
      studioGeminiFailure(task,analysis,"request_too_long","查詢內容過長，請縮短後重試。"));''')
    source = splice(source, '...(poe?[STUDIO_BUILD]:[]),task.realm,task.league,task.text.normalize("NFKC")',
                    '...(poe?[STUDIO_BUILD]:[]),...(analysis.geminiKey?["gemini",STUDIO_GEMINI_MODEL,hex(await sha(JSON.stringify([env.ROOM_TOKEN,analysis.geminiKey])))]:[]),task.realm,task.league,task.text.normalize("NFKC")')
    source = splice(source, 'async function studioResolve(env, ctx, input) {',
                    'async function studioResolve(env, ctx, input, geminiKey) {')
    source = splice(source, 'if (op === "resolve") return studioResolve(env, ctx, data);',
                    'if (op === "resolve") return studioResolve(env,ctx,data,studioGeminiKey(env,req));')
    source = splice(source, '  if (op === "knowledge") return studioKnowledge(env, data);',
                    '  if (op === "classify") return studioClassify(env,data,studioGeminiKey(env,req));\n'
                    '  if (op === "memory") return studioTeachingLookup(env,data);\n'
                    '  if (op === "knowledge") return studioKnowledge(env, data);')
    source = splice(source, '  const local=RoomResolver.run({task,rules:[],scoped:[]});',
                    '''  if(RoomCore.moduleFor(task.text)==="poe1"){
    const remembered=await studioTaughtQuick(env,task);
    if(remembered)return studioTaughtReply(remembered);
  }
  const local=RoomResolver.run({task,rules:[],scoped:[]});''')
    source = splice(source, '["cancel", "close", "get", "answer"].includes(op)',
                    '["cancel", "close", "get", "answer","research"].includes(op)')
    source = splice(source, '  if(op==="answer")return studioAnswer',
                    '  if(op==="research")return studioRetryResearch(env,ctx,row,data,studioGeminiKey(env,req));\n  if(op==="answer")return studioAnswer')
    source = splice(source, 'studioBuild:STUDIO_BUILD });',
                    'geminiConfigured:Boolean(env.GEMINI_API_KEY?.trim()),studioBuild:STUDIO_BUILD });')
    source = splice(source, ' if(clarification)return {clarification,diagnosis};',
                    ' if(clarification)return {clarification,diagnosis,trace:{trade:diagnosis.known,unknown:diagnosis.unknown}};')
    resolved = """function studioResolvedTrace(trace, reply) {
  if(!["trade_search","unique_trade"].includes(reply?.action))return trace;
  const {unknown, ...matched}=trace??{};
  if(reply.action==="trade_search")matched.trade=reply.args;
  return matched;
}

"""
    source = splice(source, "function studioOutcome(row, id, shared = true) {",
                    resolved + "function studioOutcome(row, id, shared = true) {")
    source = splice(source, "async function studioRoute(req, env, ctx, url) {",
                    (HERE / "market.js").read_text() + (HERE / "market-api.js").read_text()
                    + "\nasync function studioRoute(req, env, ctx, url) {\n"
                    + '  if(url.pathname==="/api/studio/buyout")return studioBuyout(req,ctx);')
    source = splice(source, 'reply: analysis.result, trace: analysis.trace,',
                    'reply: analysis.result, trace: studioResolvedTrace(analysis.trace,analysis.result),')
    source = splice(source, "    outcome={...outcome,owner:task.id,inference:{...usage,",
                    "    outcome={...outcome,trace:studioResolvedTrace(outcome.trace,outcome.reply),owner:task.id,inference:{...usage,")
    source = splice(source, "outcome={...outcome,owner:task.id,requestFingerprint,taskContext:",
                    "outcome={...outcome,trace:studioResolvedTrace(outcome.trace,outcome.reply),owner:task.id,requestFingerprint,taskContext:")
    source = splice(
        source,
        '  const official=catalogue.find(row=>row.id===proposal.target && (row.label===declared[3] || row.words.includes(declared[3])));',
        '''  const mounted=proposal.kind==='stat'&&RoomAffix.exact(declared[3],task.realm);
  const official=catalogue.find(row=>row.id===proposal.target && (row.label===declared[3] || row.words.includes(declared[3])))||
    (mounted?.length===1&&mounted[0].id===proposal.target ? mounted[0] : null);''',
    )
    source = splice(
        source,
        "rows.filter(r=>r.label===declared[3]||r.words.includes(declared[3])).map(r=>({kind,r})));",
        """rows.filter(r=>r.label===declared[3]||r.words.includes(declared[3])).map(r=>({kind,r})));
  if(!candidates.length)for(const r of RoomAffix.exact(declared[3],t.realm))candidates.push({kind:'stat',r});""",
    )
    # These are generated assets from the verified snapshot. Keep browser behavior otherwise identical.
    body, packed = source.split("const STUDIO_ASSETS = ", 1)
    assets = json.loads(packed.strip().removesuffix(";"))
    catalogue = runtime_catalog()
    body = restore_roll_resolution(mount_itemdb(body, catalogue))
    assets["core.js"] = mount_itemdb(assets["core.js"], catalogue)
    item_rows = gzip.decompress((HERE / "catalog/item-names.json.gz").read_bytes()).decode()
    items = (HERE / "items.js").read_text().replace(
        "__ITEM_IDENTITIES__", item_rows
    ).replace("__CLUSTER_STATS__", (HERE / "catalog/cluster-trade.json").read_text().strip()).replace(
        "__FORBIDDEN_OPTIONS__", json.dumps(forbidden_options(),ensure_ascii=False,separators=(",",":")))
    watcher, implicit = scoped_options()
    affix_rows, _ = json.JSONDecoder().raw_decode(catalogue.split("const rows = ", 1)[1])
    body = body.replace("__STUDIO_GEMINI_POSTINGS__", gemini_postings(json.loads(item_rows), affix_rows, implicit))
    items = items.replace("__WATCHER_OPTIONS__", json.dumps(watcher, ensure_ascii=False, separators=(",", ":")))
    items = items.replace("__IMPLICIT_OPTIONS__", json.dumps(implicit, ensure_ascii=False, separators=(",", ":")))
    body = mount_item_names(body, items)
    assets["core.js"] = mount_item_names(assets["core.js"], items)
    def named_flasks(script):
        return splice(
            script, "  if(!tok)return null;\n  return rules.find",
            """  if(!tok)return null;
  const fixed=p.variant==='normal'&&scope(p)?.rolls.find(roll=>roll.convention?.suffix===tok.suffix);
  if(fixed)return {dimension:fixed.key};
  return rules.find""")
    def named_catalog(script):
        script = splice(script, "aliases:['魔血','mageblood']", "aliases:['法師之血','法血','魔血','mageblood']")
        return splice(script, "normal:{rolls:[]}", """normal:{rolls:[{key:'utility_flask_count',id:'explicit.stat_2651470813',
          label:'最左邊的魔法功能藥劑數量',min:2,max:4,convention:{suffix:'水'},source:'https://poedb.tw/tw/Mageblood'}]}""")
    body = named_flasks(named_catalog(body))
    assets["poe-catalog.js"] = named_catalog(assets["poe-catalog.js"])
    assets["poe-named.js"] = named_flasks(assets["poe-named.js"])
    assets["research.js"] = restore_roll_resolution(assets["research.js"])
    assets["index.html"] = assets["index.html"].replace("v1.5.3 ·", f"v{BUILD} ·")
    assets["studio.js"] = assets["studio.js"].replace("v1.5.3 ·", f"v{BUILD} ·")
    # Instant Buyout is a link-only preference. Keep the compiled query and
    # original link unchanged for the fallback and non-browser callers.
    assets["core.js"] = splice(
        assets["core.js"],
        "function tradeURL(t,r){",
        """function tradeURL(t,r,hideout=false){
    const search=compile(t,r);
    if(hideout)search.query.status.option='securable';""",
    )
    assets["core.js"] = splice(assets["core.js"], "JSON.stringify(compile(t,r))", "JSON.stringify(search)")
    assets["plan.js"] = splice(
        assets["plan.js"],
        """ function url(task,plan){
   if(!valid(plan))throw Error('語意解析器回傳了無法核對的交易格式');""",
        """ function url(task,plan,hideout=false){
   if(!valid(plan))throw Error('語意解析器回傳了無法核對的交易格式');
   const search=hideout?{...plan,query:{...plan.query,status:{option:'securable'}}}:plan;""",
    )
    assets["plan.js"] = splice(assets["plan.js"], "JSON.stringify(plan)", "JSON.stringify(search)")
    assets["studio.js"] = splice(
        assets["studio.js"],
        """ if(['trade_search','unique_trade'].includes(out?.action))link(a,'在官方交易站搜尋',C.tradeURL(t,out));
 if(t.tradePlan)link(a,'在官方交易站搜尋',RoomPlan.url(t,t.tradePlan));""",
        """ if(['trade_search','unique_trade'].includes(out?.action)){
  link(a,'藏身處直購',C.tradeURL(t,out,true));
  link(a,'在官方交易站搜尋',C.tradeURL(t,out));
 }
 if(t.tradePlan){
  link(a,'藏身處直購',RoomPlan.url(t,t.tradePlan,true));
  link(a,'在官方交易站搜尋',RoomPlan.url(t,t.tradePlan));
 }""",
    )
    assets["studio.js"] = splice(
        assets["studio.js"],
        """ const status=t.state==='cancelled'?'已取消':t.state==='done'?'已結案':closed?'已逾時':
  t.relay&&!t.received?'等候回覆':t.relayError?'處理失敗':t.result?.action==='clarify'?'等候你的回答':
    t.result||t.tradePlan?'待你確認':'待釐清';
 addRow(r,t.realm==='tw'?'台服':'國際服',t.league);el('p',t.text,r);addRow(r,'狀態',status);
 const out=t.result;""",
        """ const out=t.result;
 const tradeReady=Boolean(t.tradePlan||['trade_search','unique_trade'].includes(out?.action));
 const status=t.state==='cancelled'?'已取消':t.state==='done'?'已結案':closed?'已逾時':
  t.relay&&!t.received&&!t.relayError?'等候回覆':tradeReady?'有找到':
  C.moduleFor(t.text)==='poe1'&&(!out||out.action==='clarify')?'沒找到':
  t.relayError?'處理失敗':out?.action==='clarify'?'等候你的回答':out?'待你確認':'待釐清';
 addRow(r,t.realm==='tw'?'台服':'國際服',t.league);el('p',t.text,r);addRow(r,'狀態',status);
 if(status==='有找到')el('small','已找到可查的條件。掛單結果請看官方交易站。',r);
 if(status==='沒找到')el('small','目前沒有可核對的搜尋條件。',r);""",
    )
    assets["studio.js"] = splice(
        assets["studio.js"],
        "if(t.trace.unknown)addRow(log,'待核對片段',t.trace.unknown);",
        "if(t.trace.unknown)addRow(log,tradeReady?'原先待核對':'待核對片段',t.trace.unknown);",
    )
    assets["studio.js"] = splice(
        assets["studio.js"],
        " if(out?.action==='unique_trade'){",
        """ const intent=t.trace?.intent;
 if(out?.action==='clarify'&&typeof intent?.request==='string'&&Array.isArray(intent.conditions)){
  addRow(r,'已理解需求',intent.request);
  if(typeof intent.equipment==='string')addRow(r,'可能的裝備',intent.equipment);
  for(const condition of intent.conditions)if(typeof condition==='string')addRow(r,'理解的條件',condition);
 }
 if(out?.action==='unique_trade'){""",
    )
    assets["studio.js"] = mount_follow_up(assets["studio.js"])
    mobile_layout(assets)
    return body + "const STUDIO_ASSETS = " + json.dumps(assets, ensure_ascii=False) + ";\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path, help="new local build directory")
    parser.add_argument("--enable-r8", action="store_true", help="include the optional r8 connection at runtime")
    args = parser.parse_args()
    entry = (BASE / "worker-v1.5.mjs").read_bytes()
    if hashlib.sha256(entry).hexdigest() != ENTRY_HASH:
        raise SystemExit("Expected the restored AIROOM v1.5.3 Worker from the handoff.")
    for name, digest in DEPENDENCIES.items():
        if digest and hashlib.sha256((BASE / name).read_bytes()).hexdigest() != digest:
            raise SystemExit(f"Base dependency differs: {name}")
    bundle = assemble(entry.decode("utf-8"), args.enable_r8)
    args.output.mkdir(parents=True)
    (args.output / "worker-v1.5.mjs").write_text(bundle, encoding="utf-8")
    for name in DEPENDENCIES:
        shutil.copyfile(BASE / name, args.output / name)
    print(f"Built local AIROOM v1.6 Worker in {args.output}")


if __name__ == "__main__":
    main()
