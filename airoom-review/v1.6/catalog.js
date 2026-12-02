'use strict';
globalThis.RoomAffix = (() => {
  const rows = __ITEMDB_ROWS__;
  const ringSources = new Map(Object.entries(__RING_CHARGE_SOURCES__));
  const chargeIds = new Set(__CHARGE_IDS__);
  const labels = new Map();
  const index = new Map();
  const ambiguous = new Set(__AMBIGUOUS_TERMS__);
  let longest = 0;
  for (const [id,tw,en,terms] of rows) {
    labels.set(id,{tw,international:en});
    for (const term of terms) {
      if (!index.has(term)) index.set(term,[]);
      index.get(term).push(id);
      longest=Math.max(longest,term.length);
    }
  }
  for (const term of ambiguous) longest=Math.max(longest,term.length);

  const clean = text => text.normalize('NFKC').toLowerCase().replace(/\+?#%?|\s+/gu,'');
  const label = (id,realm) => labels.get(id)?.[realm];
  const word = (id,realm) => label(id,realm)?.replace(/\+?\s*#%?\s*/u,'').trim();
  function dictionaryEntry(index,realm){
    const [id,tw,en,terms]=rows[index];
    return {kind:'stat',id,label:label(id,realm),alternate:realm==='tw'?en:tw,
      replay:word(id,realm),words:[tw,en,...terms]};
  }
  const exact = (text,realm) => {
    const term=clean(text);
    const ids=labels.has(text)?[text]:ambiguous.has(term)?[]:index.get(term)??[];
    return ids.map(id=>({id,label:word(id,realm)}));
  };
  const charge = id => /^(explicit|implicit)\.stat_/u.test(id) && chargeIds.has(id.split('_').at(-1));
  function forItem(id,item,realm) {
    if(!charge(id)||!id.startsWith('explicit.')||!item?.name)return id;
    const en=realm==='tw'?RoomHandoffKnowledge.pairs.find(pair=>pair[1]===item.name)?.[0]:item.name;
    const intrinsic=ringSources.get(en?.toLowerCase());
    return intrinsic&&!intrinsic.includes(id.split('_').at(-1))?id.replace('explicit.','implicit.'):id;
  }
  function head(raw, amountFirst = false) {
    let key='', match;
    for (let i=0;i<raw.length && key.length<longest;i++) {
      const char=raw[i];
      if (/\s/u.test(char)) continue;
      if (!/\p{L}/u.test(char)) break;
      key+=char;
      const ids=index.get(key)??(ambiguous.has(key)?[]:null);
      if (!ids) continue;
      const rest=raw.slice(i+1);
      // English aliases must end at a word boundary. In name-first mode
      // a numeric filter must immediately follow the confirmed term.
      if (/[a-z]/u.test(char) && /^[a-z]/u.test(rest)) continue;
      const amount=/^\s*(?:(?:至少|最多|不低於|不超過|介於|總和|>=|<=|≥|≤)\s*)?\+?\d/u.test(rest);
      if(!amountFirst&&!amount&&!(ids.length===1&&charge(ids[0])&&/^\s*(?:$|[、,，。；;])/u.test(rest)))continue;
      const single=ids.length===1&&!ambiguous.has(key);
      match={t:raw.slice(0,i+1),k:single?'stat':'ambiguous',v:single?ids[0]:undefined,ids,
        percent:label(ids[0],'international')?.includes('#%')};
    }
    return match;
  }

  function fixedTalisman(input,realm) {
    const bases=[
      ['Carrion Queen Talisman','食腐蟲后魔符',/(?:最大\s*)?幽魂(?:數量)?|(?:maximum(?: number of)? )?spectres?/u],
      ['Retch Talisman','反芻鳥魔符',/(?:最大\s*)?(?:暴擊球|爆球|藍球|蓝球)(?:數量|上限)?|(?:maximum )?power charges?/u],
      ['Cobra Talisman','眼鏡蛇魔符',/(?:最大\s*)?(?:狂怒球|綠球|绿球)(?:數量|上限)?|(?:maximum )?frenzy charges?/u],
      ['Taurus Talisman','金牛人魔符',/(?:最大\s*)?(?:耐力球|紅球|红球)(?:數量|上限)?|(?:maximum )?endurance charges?/u],
    ];
    const forward=/(^|[\s、,，])\+?\s*(\d{1,5})\s*(?:隻|顆)?\s*([^\d、,，]+?)\s*(?:的\s*)?(?:魔符|talisman)(?=$|[\s、,，。])/u;
    const reverse=/(^|[\s、,，])(?:魔符|talisman)\s*\+?\s*(\d{1,5})\s*(?:隻|顆)?\s*([^\d、,，]+?)(?=$|[、,，。])/u;
    return input.replace(forward,(full,boundary,value,term)=>replace(full,boundary,value,term))
      .replace(reverse,(full,boundary,value,term)=>replace(full,boundary,value,term));

    function replace(full,boundary,value,term) {
      if (Number(value)!==1) return full;
      const row=bases.find(([, , name])=>new RegExp('^(?:'+name.source+')$','u').test(term.trim()));
      const base=row?.[realm==='tw'?1:0];
      return base && RoomHandoff.identity(base,realm) ? boundary+base : full;
    }
  }
  return {label,word,dictionaryEntry,exact,head,charge,forItem,fixedTalisman};
})();
