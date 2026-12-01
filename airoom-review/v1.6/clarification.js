  function examine(task,rules,scoped) {
    const diagnosis={};
    const parsed=RoomCore.parse(task,rules,diagnosis);
    if(parsed)return {result:parsed,trade:parsed.args,remaining:[]};
    const research=inspect(task,diagnosis,scoped);
    const result=compile(task,research,new Map())?.result;
    const fixed=compile(task,{...research,parts:research.parts.filter(part=>part.fixed)},new Map())?.result;
    return {result,trade:(result??fixed)?.args??research.known,
      remaining:research.parts.filter(part=>!part.fixed).map(part=>part.raw)};
  }

  function formalAnswer(term,realm) {
    const rows=[['stat',RoomCatalog.stats],['category',RoomCatalog.categories]].flatMap(([kind,items])=>
      items.filter(row=>row.id===term||row.label===term||row.words.includes(term))
        .map(row=>({kind,id:row.id,label:row.label})));
    if(!rows.length)rows.push(...RoomAffix.exact(term,realm).map(row=>({...row,kind:'stat',
      label:RoomAffix.charge(row.id)&&row.id.startsWith('implicit.')?'隱性'+RoomAffix.word(row.id,'tw'):row.label})));
    return rows.length===1?rows[0]:null;
  }

  function incorporate(task,research,answer,rules,scoped=[]) {
    const remaining=research.parts.filter(part=>!part.fixed);
    const unknown=remaining[0]?.raw;
    if(!unknown)return null;
    const resistance=unknown.match(/^(三抗|全抗|全元素抗性)\s*(\d{1,5})\s*%?(?:以上)?$/u);
    const original=splitMeasurement(unknown), proposed=splitMeasurement(answer);
    let replacement=answer, target;
    if(resistance){
      if(!['三種各自達標','三抗總和','各自','總和'].includes(answer))return null;
      replacement='三抗'+(['三抗總和','總和'].includes(answer)?'總和':'各')+resistance[2];
    }else{
      target=formalAnswer(proposed?.label??answer,task.realm);
      if(!target)return null;
      if(original){
        if(proposed&&JSON.stringify(original.value)!==JSON.stringify(proposed.value))return null;
        replacement=target.label+original.raw;
      }else{
        if(/\d/u.test(unknown))return null;
        replacement=target.label+(proposed?.raw??'');
      }
    }
    const updated=replacePart(task,unknown,replacement);
    if(!updated)return null;
    const known=compile(task,{...research,parts:research.parts.filter(part=>part.fixed)},new Map())?.result?.args??research.known;
    const checked=examine(updated,rules,scoped);
    if(!preserve(known,{action:'trade_search',args:checked.trade}))return null;
    if(!checked.result&&checked.remaining.length>=remaining.length)return null;
    let rule;
    const name=original?.label??unknown.trim();
    if(target&&!RoomAffix.exact(name,task.realm).length){
      try{
        const candidate=RoomCore.rule(name,target.kind,target.id);
        const replay=examine(task,[candidate,...rules],scoped);
        if(JSON.stringify(replay.trade)===JSON.stringify(checked.trade)&&
          JSON.stringify(replay.remaining)===JSON.stringify(checked.remaining))rule=candidate;
      }catch{
        // Unverified generalizations are only used for the current task.
      }
    }
    return checked.result?{result:checked.result,rule}:{nextTask:updated,rule};
  }
