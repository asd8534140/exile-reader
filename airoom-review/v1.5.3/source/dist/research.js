'use strict';
globalThis.RoomResearch = (() => {
  const profiles = globalThis.RoomResearchProfiles;
  const clean = text => text.normalize('NFKC').toLowerCase().trim().replace(/[。？?]+$/u,'').trim();
  const profileIndex = Object.fromEntries(['tw','international'].map(realm=>
    [realm,new Map(profiles.map(profile=>[profile.names[realm],profile]))]));
  const profileFor = (item, realm) => profileIndex[realm]?.get(item?.name);
  const supported = (profile, id) => profile?.stats.find(stat=>stat.id===id);
  const statLabel = (id,item,realm) => supported(profileFor(item,realm),id)?.label;
  const numeric = /^(至少|不低於|最多|不超過|恰好|剛好|>=|<=|≥|≤)?\s*([+-]?\d{1,5})\s*(%)?\s*(以上|以下)?$/u;
  const interval = /^(?:介於\s*)?([+-]?\d{1,5})\s*(%)?\s*(?:~|～|–|-|到|至)\s*(\d{1,5})\s*(%)?$/u;

  function measure(text) {
    const range=text.match(interval);
    if(range) {
      if(Number(range[1])>Number(range[3]))return null;
      return {min:Number(range[1]),max:Number(range[3]),unit:range[2]||range[4]||''};
    }
    const n=text.match(numeric);
    if(!n||(n[1]&&n[4]))return null;
    const value=Number(n[2]);
    if(['恰好','剛好'].includes(n[1]))return {min:value,max:value,unit:n[3]||''};
    const upper=['最多','不超過','<=','≤','以下'].includes(n[1]||n[4]);
    return {min:upper?null:value,max:upper?value:null,unit:n[3]||''};
  }

  function namedMeasure(text, stat) {
    for(const alias of [...stat.aliases,stat.label].sort((a,b)=>b.length-a.length)){
      const index=text.indexOf(alias);
      if(index<0)continue;
      const prefix=text.slice(0,index).replace(/^增加\s*/u,'').replace(/你\s*$/u,'').trim();
      const suffix=text.slice(index+alias.length).trim();
      if(prefix&&suffix)continue;
      const value=measure(prefix||suffix);
      if(value&&(!value.unit||value.unit===stat.unit))return value;
    }
    return null;
  }

  function inspect(task, diagnosis, rules) {
    const known=diagnosis.known??{stats:[]};
    const profile=profileFor(known.item,task.realm);
    const parts=(diagnosis.fragments??[task.text]).map((raw,index)=>{
      const text=clean(raw);
      const value=measure(text);
      const candidates=(profile?.stats??[]).flatMap(stat=>{
        const explicit=namedMeasure(text,stat);
        if(explicit)return [{stat,bounds:explicit,explicit:true}];
        return value?.unit==='%'&&stat.unit==='%'?[{stat,bounds:value,explicit:false}]:[];
      });
      const learned=rules.find(rule=>rule.item===profile?.key&&rule.pattern==='implicit-percent'&&profile.percentCount===1);
      const fixed=candidates.find(c=>c.explicit||c.stat.id===learned?.stat);
      return {raw,index,candidates,fixed};
    });
    return {known,parts,profile:profile?.key,percentCount:profile?.percentCount??0,currentRollBounds:profile?.currentRollBounds};
  }

  function choices(research) {
    if(research.parts.length!==1)return [];
    return research.parts[0].candidates.map(({stat})=>({key:stat.id,label:stat.label}));
  }

  function compile(task, research, selections) {
    if(!research.parts.length||!(research.known.item||research.known.category))return null;
    const filters=new Map(research.known.stats.map(filter=>[filter.id,filter]));
    let lesson;
    for(const part of research.parts){
      const supplied=selections.get(part.index);
      const c=part.fixed??part.candidates.find(option=>option.stat.id===supplied);
      if(!c||(supplied&&supplied!==c.stat.id))return null;
      const {stat,bounds}=c,old=filters.get(stat.id);
      const min=bounds.min===null?old?.min??null:Math.max(old?.min??bounds.min,bounds.min);
      const max=bounds.max===null?old?.max??null:Math.min(old?.max??bounds.max,bounds.max);
      if((min!==null&&max!==null&&min>max)||(research.currentRollBounds&&((min!==null&&min>stat.max)||(max!==null&&max<stat.min))))
        return {range:{label:stat.label,min:stat.min,max:stat.max}};
      filters.set(stat.id,{id:stat.id,min,max});
      if(!part.fixed&&!c.explicit&&research.percentCount===1&&part.candidates.length===1)
        lesson={item:research.profile,pattern:'implicit-percent',stat:stat.id};
    }
    const result=RoomCore.validate(task,{v:1,id:task.id,realm:task.realm,action:'trade_search',
      args:{...research.known,stats:[...filters.values()]}});
    return {result,lesson};
  }

  function study(task,research) {
    const unresolved=research.parts.filter(p=>!p.fixed).map(part=>({
      index:part.index,text:part.raw,
      candidates:part.candidates.map(({stat,bounds})=>({
        id:stat.id,label:stat.label,bounds,roll:[stat.min,stat.max],sources:stat.sources,
      })),
    }));
    return {id:task.id,realm:task.realm,known:research.known,unresolved};
  }

  function decision(task,research,answer) {
    const keys=answer&&Object.keys(answer).sort().join(',');
    if(keys==='verdict'&&['uncertain','ambiguous'].includes(answer.verdict))return {verdict:answer.verdict};
    if(keys!=='matches,verdict'||answer.verdict!=='matched'||!Array.isArray(answer.matches))return null;
    const pending=research.parts.filter(p=>!p.fixed);
    const parsed=new Map();
    for(const row of answer.matches){
      if(!row||Object.keys(row).sort().join(',')!=='id,index'||!pending.some(p=>p.index===row.index)||
        parsed.has(row.index)||!pending.find(p=>p.index===row.index).candidates.some(c=>c.stat.id===row.id))return null;
      parsed.set(row.index,row.id);
    }
    if(parsed.size!==pending.length)return null;
    if(research.percentCount>1&&pending.some(p=>p.candidates.some(c=>!c.explicit)))return {verdict:'ambiguous'};
    const compiled=compile(task,research,parsed);
    return compiled?{...compiled,verdict:'matched'}:null;
  }

  function answerChoice(task,research,answer) {
    const all=choices(research);
    const selected=all.find(entry=>entry.key===answer||clean(entry.label)===clean(answer))??
      all.find(entry=>research.parts[0].candidates.some(c=>c.stat.id===entry.key&&c.stat.aliases.includes(clean(answer))));
    return selected?compile(task,research,new Map([[research.parts[0].index,selected.key]])):null;
  }

  function preserve(known,result) {
    if(result?.action!=='trade_search')return false;
    const args=result.args;
    if(known.item&&(args.item?.name!==known.item.name||args.item?.type!==known.item.type))return false;
    if(known.category&&args.category!==known.category)return false;
    if(known.price&&(args.price?.currency!==known.price.currency||args.price?.max!==known.price.max))return false;
    return known.stats.every(before=>args.stats.some(after=>before.id===after.id&&
      (before.min===null||after.min!==null&&after.min>=before.min)&&
      (before.max===null||after.max!==null&&after.max<=before.max)));
  }

  function answerText(text) {
    return clean(text).replace(/^(?:我的意思是|我是指|我指的是|就是指|就是|指的是|是指)\s*/u,'')
      .replace(/\s*(?:的意思(?:啦|啊)?|就好|啦|啊)$/u,'').trim();
  }

  function clarifiedUnit(task, research, answer, rules) {
    const next=research.parts.find(p=>!p.fixed);
    const old=next&&measure(clean(next.raw));
    if(!old||old.unit)return null;
    const value=answerText(answer).replace(/^百分之/u,'').replace(/^(\d+)\s*趴$/u,'$1%');
    const same=measure(value);
    const bareNumber=clean(next.raw).match(/^[+-]?\d{1,5}$/u);
    if(!['%','百分比','百分數','趴'].includes(value)){
      if(!same||same.unit!=='%'&& !/^百分之/u.test(answerText(answer)))return null;
      if(bareNumber){
        if((same.min??same.max)!==Number(bareNumber[0])||
          (same.min!==null&&same.max!==null&&same.min!==same.max))return null;
      }else if(old.min!==same.min||old.max!==same.max)return null;
    }
    const fragment=same?value.includes('%')?value:value+'%':
      clean(next.raw).replace(/([+-]?\d{1,5})(?=\s*(?:以上|以下)?$)/u,'$1%');
    const replaced=inspect(task,{known:research.known,
      fragments:research.parts.map(p=>p.index===next.index?fragment:p.raw)},rules);
    const entry=replaced.parts[next.index];
    const candidates=entry.candidates;
    const selection=replaced.percentCount===1&&candidates.length===1?
      new Map([[entry.index,candidates[0].stat.id]]):new Map();
    const compiled=compile(task,replaced,selection);
    return {research:replaced,compiled};
  }

  function splitMeasurement(text) {
    const number=text.search(/\d/u);
    if(number<0)return null;
    for(let start=Math.max(1,number-12);start<=number;start++){
      const raw=text.slice(start).trim();
      const value=measure(raw);
      if(value)return {label:text.slice(0,start).trim(),raw,value};
    }
    return null;
  }

  function incorporate(task,research,answer,rules) {
    const open=research.parts.filter(part=>!part.fixed);
    if(!open.length)return null;
    const unknown=open[0].raw;
    const raw=task.text.normalize('NFKC').toLowerCase();
    const position=raw.indexOf(unknown);
    if(position<0||position!==raw.lastIndexOf(unknown))return null;
    let replacement=answer;
    const resistance=unknown.match(/^(三抗|全抗|全元素抗性)\s*(\d{1,5})\s*%?(?:以上)?$/u);
    if(resistance){
      if(!['三種各自達標','三抗總和','各自','總和'].includes(answer))return null;
      replacement='三抗'+(['三抗總和','總和'].includes(answer)?'總和':'各')+resistance[2];
    } else {
      const original=splitMeasurement(unknown);
      if(original&&!/\d/u.test(answer))replacement=answer+original.raw;
      if(original){
        const proposed=splitMeasurement(replacement);
        if(!proposed||JSON.stringify(original.value)!==JSON.stringify(proposed.value))return null;
      }else if(/\d/u.test(unknown))return null;
    }
    const updated={...task,text:raw.slice(0,position)+replacement+raw.slice(position+unknown.length)};
    const diagnosis={};
    const result=RoomCore.parse(updated,rules,diagnosis);
    if(!result){
      if(diagnosis.fragments?.length<research.parts.length&&preserve(research.known,
        {action:'trade_search',args:diagnosis.known}))return {nextTask:updated};
      return null;
    }
    if(!preserve(research.known,result))return null;
    let rule;
    if(!resistance&&!/\d/u.test(answer)){
      const name=splitMeasurement(unknown)?.label??unknown.trim();
      const targets=[['stat',RoomCatalog.stats],['category',RoomCatalog.categories]].flatMap(([kind,rows])=>
        rows.filter(row=>row.label===answer||row.words.includes(answer)).map(row=>({kind,id:row.id})));
      if(name&&targets.length===1){
        try {
          const candidate=RoomCore.rule(name,targets[0].kind,targets[0].id);
          const replay=RoomCore.parse(task,[candidate,...rules]);
          if(replay&&JSON.stringify(replay.args)===JSON.stringify(result.args))rule=candidate;
        }catch{
          // The exact query still runs if this interpretation is not safe to reuse as an alias.
        }
      }
    }
    return {result,rule};
  }

  return {answerText,clarifiedUnit,statLabel,scopeKey:(item,realm)=>profileFor(item,realm)?.key,inspect,compile,study,decision,choices,answerChoice,incorporate};
})();
