'use strict';
const C=RoomCore,cat=RoomCatalog,$=id=>document.getElementById(id);
const key='exile-room-v1';let selected='',timer,relay=false,watch,planConnected=false,centerOnline=false,workerReady=false;
const cloudMode=location.protocol==='https:'&&location.pathname.startsWith('/studio/');
let cloudConnected=false;
const cloudPosts=new Set();
const blank=()=>({v:1,tasks:[],own:[],pack:[],packVersion:0});
let sessionOnly=false,volatileState=null;
try{localStorage.setItem(key+'.probe','1');localStorage.removeItem(key+'.probe');}catch{sessionOnly=true;}
const load=()=>JSON.parse((sessionOnly?volatileState:localStorage.getItem(key))||'null')||blank();
const privateWords=s=>[...s.own,...s.pack.filter(p=>!s.own.some(w=>w.t===p.t))];
const knowledgeKey=key+'.knowledge';
const freshKnowledge=()=>({stream:null,cursor:0,aliases:{},scoped:{}});
let cache=freshKnowledge(), synchronizing;
try{cache=JSON.parse(localStorage.getItem(knowledgeKey)||'null')??cache;}catch{}
const ownWords=s=>privateWords(s).filter(r=>!C.isRetired?.(r.t));
function scopedWords(){
 const builtIn=location.protocol==='https:'&&(!cloudMode||!cloudConnected)?RoomVerifiedKnowledge.map(e=>e.rule):[];
 return [...Object.values(cache.scoped),...builtIn];
}
function words(s){
 const own=ownWords(s), keys=new Set(own.map(x=>x.t));
 return [...own,...Object.values(cache.aliases).filter(r=>!C.isRetired(r.t)&&!keys.has(r.t))];
}
async function syncCenter(){
 if(!centerOnline)return;
 if(synchronizing)return synchronizing;
 synchronizing=(async()=>{
  let page;
  do{
   page=await remote('knowledge',{stream:cache.stream,after:cache.cursor});
   if(page.schema!==1||typeof page.stream!=='string'||!Array.isArray(page.events)||
      !Number.isSafeInteger(page.cursor))throw Error('知識同步格式不符');
   const next=page.reset?freshKnowledge():structuredClone(cache);
   for(const event of page.events){
    if(event.game!=='poe1'||event.catalogVersion!=='poe1-3.30')continue;
    const known=event.collection==='alias'?next.aliases:event.collection==='scoped'?next.scoped:null;
    if(!known)continue;
    const id='rule:'+event.key;
    if(event.operation==='delete'||(event.collection==='alias'&&C.isRetired(event.key)))delete known[id];
    else if(event.operation==='upsert')known[id]=event.rule;
   }
   next.stream=page.stream;next.cursor=page.cursor;
   if(!sessionOnly)localStorage.setItem(knowledgeKey,JSON.stringify(next));
   cache=next;
  }while(page.hasMore);
  render();
 })();
 try{await synchronizing;}finally{synchronizing=null;}
}
async function pushRules(entries){
 if(!centerOnline||cloudMode)return;
 if(entries.length)await remote('rules',{rules:entries});
 await syncCenter();
}
const current=s=>s.tasks.find(t=>t.id===selected);
function notify(msg){$('notice').textContent=msg;clearTimeout(timer);timer=setTimeout(()=>$('notice').textContent='',7000);}
function guard(fn){return async(...args)=>{try{await fn(...args);}catch(err){notify(err.message||String(err));}};}
async function write(fn){
  const run=()=>{const s=load();fn(s);const raw=JSON.stringify(s);if(sessionOnly)volatileState=raw;else localStorage.setItem(key,raw);};
  if(navigator.locks)await navigator.locks.request(key,run);else run();
  render();
}
function el(tag,text,parent){const n=document.createElement(tag);n.textContent=text;if(parent)parent.append(n);return n;}
function action(parent,label,fn){const n=el('button',label,parent);n.onclick=guard(fn);return n;}
function clearDraft(){$('handoff').value='';$('incoming').value='';}
function openTab(id){for(const k of ['desk','queue','knowledge'])$(k).hidden=k!==id;
  for(const b of document.querySelectorAll('[data-tab]'))b.setAttribute('aria-current',String(b.dataset.tab===id));render();}
function showTask(t){selected=t.id;clearDraft();$('sentence').value=t.text;$('realm').value=t.realm;$('league').value=t.league;openTab('desk');}
function saveJSON(name,data){const a=document.createElement('a'),u=URL.createObjectURL(new Blob([JSON.stringify(data,null,2)],{type:'application/json'}));a.href=u;a.download=name;a.click();setTimeout(()=>URL.revokeObjectURL(u),2000);}
function addRow(p,k,v){const d=el('div','',p);d.className='row';el('span',k,d);el('strong',v,d);}
function link(p,label,url){const a=el('a',label,p);a.href=url;a.target='_blank';a.rel='noopener noreferrer';return a;}
function applyResult(t,r){C.validate(t,r);t.result=r;}
async function begin(text=$('sentence').value){
 await write(s=>{
 const t=C.create(text,$('realm').value,$('league').value.trim());
 const existing=s.tasks.find(x=>x.state==='pending'&&!x.result&&!x.tradePlan&&!x.received&&x.expires>Date.now()&&x.realm===t.realm&&x.league===t.league&&x.text===t.text);
 if(existing){selected=existing.id;return;}
 if(s.tasks.length>=100)throw Error('已達 100 筆，請匯出備份後清理舊紀錄');
 const start=performance.now(),diagnosis={};
 const named=C.moduleFor(t.text)==='poe1'&&!/^(編年史|資料)[:：]/u.test(t.text.normalize('NFKC'))?
   PoeNamed.analyze(t.text,scopedWords()):null;
 if(named)t.trace={known:{item:named.known.item,variant:named.known.variant},unknown:named.unknown};
 t.result=named?.args?
   C.validate(t,{v:1,id:t.id,realm:t.realm,action:'unique_trade',args:named.args}):named?.invalidRange?C.validate(t,{v:1,id:t.id,realm:t.realm,action:'clarify',
     args:{text:'這個變體的功能藥劑數量為 '+named.invalidRange.min+'–'+named.invalidRange.max+' 瓶。'}})
   :C.parse(t,words(s),diagnosis);
 if(!t.result&&!named&&!diagnosis.categories&&!diagnosis.identity&&C.moduleFor(t.text)==='poe1'){
  const study=RoomResearch.inspect(t,diagnosis,scopedWords());
  const local=RoomResearch.compile(t,study,new Map());
  t.trace={trade:study.known,unknown:study.parts.filter(part=>!part.fixed).map(part=>part.raw).join('、')};
  if(local?.result)applyResult(t,local.result);
 }
 const clarification=!t.result&&C.clarification(t,diagnosis);
 if(clarification&&!cloudConnected){
  t.result=clarification.reply;t.choices=clarification.choices;t.failureCode=clarification.code;
 }
 t.localMs=Number((performance.now()-start).toFixed(2));if(t.result)t.modelRequests=0;s.tasks.unshift(t);selected=t.id;clearDraft();
});
 const t=current(load());
 if(cloudMode){if(t&&!t.result&&!t.tradePlan)await submitCloud(t);return;}
 if(centerOnline&&t?.result)syncCenter().catch(()=>{});
 if(centerOnline&&t&&!t.relay&&!t.result){
  const start=performance.now();
  const outcome=await resolveCenter(t);
  if(outcome.trace)await write(s=>{const x=s.tasks.find(x=>x.id===t.id);x.trace=outcome.trace;});
  if(outcome.status==='local'){
   await write(s=>{const task=s.tasks.find(x=>x.id===t.id);C.live(task);applyResult(task,outcome.reply);
      task.localMs=Number((performance.now()-start).toFixed(2));task.modelRequests=0;});
   return;
  }
 }
 if((workerReady||planConnected&&$('includedOnly').checked)&&t&&!t.result&&t.outbox.length===0)await queueWork(workerReady?'worker':'gpt');
}
function envelope(t){
 return {studio:'exile-room',v:1,id:t.id,realm:t.realm,league:t.league,expires:t.expires,command:t.result,...(relay&&location.port==='8765'?{returnTo:'local'}:{})};
}
function render(){
 const s=load(),t=current(s),r=$('result');r.replaceChildren();el('h2','條件與執行',r);
 if(!t){el('p','輸入需求後，這裡會列出裝備種類、數值和可執行的下一步。',r);}
 else{
 const closed=t.state!=='pending'||Date.now()>=t.expires;
 const status=t.state==='cancelled'?'已取消':t.state==='done'?'已結案':closed?'已逾時':
  t.relay&&!t.received?'等候回覆':t.relayError?'處理失敗':t.result?.action==='clarify'?'等候你的回答':
    t.result||t.tradePlan?'待你確認':'待釐清';
 addRow(r,t.realm==='tw'?'台服':'國際服',t.league);el('p',t.text,r);addRow(r,'狀態',status);
 const out=t.result;
 if(out?.action==='unique_trade'){
 const item=PoeNamed.display(out.args);
 addRow(r,'物品',item.variant+' '+item.name);
 for(const roll of item.rolls)addRow(r,roll.label,roll.value+' 瓶');
 }else if(out?.action==='trade_search'){
 if(out.args.item){
  if(out.args.item.name)addRow(r,'傳奇',out.args.item.name);
  addRow(r,'基底',out.args.item.type);
 }else addRow(r,'種類',cat.categories.find(x=>x.id===out.args.category)?.label||globalThis.RoomHandoff?.category(out.args.category,t.realm)||'未知');
 if(out.args.price)addRow(r,'預算上限',out.args.price.max+(out.args.price.currency==='divine'?' 神聖石':' 混沌石'));
 for(const f of out.args.stats){addRow(r,cat.stats.find(c=>c.id===f.id)?.label||RoomResearch.statLabel(f.id,out.args.item,t.realm)||f.id,[f.min!==null?'≥ '+f.min:'',f.max!==null?'≤ '+f.max:''].filter(Boolean).join('　'));}
 }else if(t.tradePlan){
  for(const node of t.trace?.semantic?.known??[])addRow(r,'搜尋條件',node.text??node.category??node.concept??'');
 }else if(out){el('p',out.args.text||'原始物品文字已保留，可分享給查閱器查價。',r).className='ai-result';}
 else el('p',t.relay&&!t.received?'正在核對查詢條件。':
  cloudMode?(cloudConnected?'這句還有未理解的條件。':'請先在「雲端工作室」連線，才能使用共用知識。'):
  centerOnline?'這句還有未理解的條件。':'此頁可以直接解析已收錄的規則。可補上正式名稱，或到雲端工作室查共用知識。',r);
 if(!closed){
 const a=el('div','',r);a.className='actions';
 if(['trade_search','unique_trade'].includes(out?.action))link(a,'在官方交易站搜尋',C.tradeURL(t,out));
 if(t.tradePlan)link(a,'在官方交易站搜尋',RoomPlan.url(t,t.tradePlan));
 if(out?.action==='lookup'){
 const q=out.args.text.toLowerCase();
 const matches=[...cat.stats,...cat.categories].filter(c=>c.label.includes(q)||c.words.includes(q)||words(s).some(w=>w.t===q&&w.v===c.id));
 if(matches.length)for(const x of matches)addRow(r,x.label,x.id);else el('small','本機沒有精確對應，可交還查閱器或查編年史。',r);
 }
 if(['chronicle','lookup'].includes(out?.action))link(a,'在編年史查詢','https://poedb.tw/tw/search?q='+encodeURIComponent(out.args.text));
 if(out?.action==='clarify'&&(!t.relay||t.received)){
  if(t.question){
   for(const option of t.question.options)action(a,option.label,()=>answerCloud(t,option.key));
   const form=el('form','',r),label=el('label','你的回答',form);
   const field=el('textarea','',label);field.rows=2;field.required=true;field.maxLength=220;
   const send=el('button','送出回答',form);send.type='submit';
   form.onsubmit=guard(event=>{event.preventDefault();return answerCloud(t,field.value);});
  }else{
   for(const choice of t.choices??[])action(a,'查'+choice,()=>begin(choice));
   if(t.confirmation)action(a,'確認並記住',()=>submitCloud(t,true));
   const form=el('form','',r),label=el('label','補充查詢條件',form);
   const field=el('textarea','',label);field.rows=2;field.required=true;field.value=t.text;
   const send=el('button','重新解析',form);send.type='submit';
   form.onsubmit=guard(event=>{event.preventDefault();return begin(field.value);});
  }
 }
 const compatibleTrade=out?.action!=='trade_search'||(!out.args.item&&!out.args.price&&cat.categories.some(c=>c.id===out.args.category));
 if(out && out.action!=='clarify' && compatibleTrade){
 action(a,'交還查閱器',()=>share(t));
 action(a,'複製 App 指令',async()=>{await navigator.clipboard.writeText(JSON.stringify(envelope(t)));await write(s=>{const x=current(s);C.live(x);x.sent=true;});notify('已複製；整合版可在「工作室」貼入指令');});
 }
 if(!out && !t.tradePlan && !t.relay && t.text.length<=120)action(a,'交查閱器本機解析',()=>write(s=>{const x=current(s);applyResult(x,{v:1,id:x.id,realm:x.realm,action:'lookup',args:{text:x.text}});}));
 if(t.relayError)addRow(r,'處理狀態',t.relayError);
 else if(t.failureCode==='parse_failed')addRow(r,'解析狀態','有條件需要補充');
 else if(t.failureCode==='ambiguous_equipment')addRow(r,'解析狀態','裝備範圍需要確認');
 action(a,'結案',()=>finishTask(t,'done'));
 action(a,'取消任務',()=>finishTask(t,'cancelled'));
 }
 const log=el('details','',r);
 el('summary','解析・AI・學習紀錄',log);
 if(t.trace?.known?.item){
  const shown=PoeNamed.display({item:t.trace.known.item,variant:t.trace.known.variant,rolls:[]});
  addRow(log,'已辨識',shown.name+' · '+shown.variant);
  addRow(log,'未解片段',t.trace.unknown||'無');
 }else if(t.trace?.trade){
  const {item,category,price,stats}=t.trace.trade;
  if(item)addRow(log,'已辨識裝備',item.name??item.type);
  if(category)addRow(log,'已辨識種類',cat.categories.find(c=>c.id===category)?.label??RoomHandoff.category(category,t.realm));
  if(price)addRow(log,'已辨識預算',price.max+(price.currency==='divine'?' 神聖石':' 混沌石'));
  for(const stat of stats)addRow(log,cat.stats.find(c=>c.id===stat.id)?.label??stat.id,
    [stat.min===null?'':'≥ '+stat.min,stat.max===null?'':'≤ '+stat.max].filter(Boolean).join('　'));
  if(t.trace.unknown)addRow(log,'待核對片段',t.trace.unknown);
 }
 addRow(r,'本機解析',String(t.localMs??'—')+' ms');
 if(!cloudMode&&centerOnline)addRow(log,'官方 AI 回覆',t.turns.length+' 輪 ／ 最多 2 輪');
 if(t.outbox.length>t.turns.length&&!t.relay&&!$('handoff').value)$('handoff').value=t.outbox.at(-1).prompt;
 if(t.modelRequests===0)el('small','0 次 AI 請求',log);
 if(t.cloudInference){
  const i=t.cloudInference;
  const providerNames=(i.providers??(i.provider?[i.provider]:[])).map(model=>model==='openai'?'GPT':'Claude');
  addRow(log,providerNames.join(' → ')||'AI API',String(i.requests??0)+' 次');
  if(i.tokens)addRow(log,'Token',i.tokens.input_tokens+' 輸入 / '+i.tokens.output_tokens+' 輸出');
  if(i.costUsd!=null)addRow(log,'D1 帳本', 'US$'+i.costUsd.toFixed(6));
  if(i.reservedUsd!=null)addRow(log,'D1 暫留額度', 'US$'+i.reservedUsd.toFixed(6));
  if(i.shared)el('small','沿用同一項研究，本次未重新呼叫 AI。',log);
  if(i.elapsedMs!=null)addRow(log,'雲端耗時',i.elapsedMs+' ms');
  if(i.stopReason)addRow(log,'AI 停止原因',i.stopReason);
  if(i.validationReason)addRow(log,'驗證原因',i.validationReason);
  if(i.learned)el('small','已驗證並保存 '+(i.learned.suffix??i.learned.t??'物品詞綴用法'),log);
 }
 if(t.ack)el('small','App 回執 · '+t.ack,log);
 if(t.review){
  el('h3','Claude 複核',log);
  if(t.review.args.text)el('p',t.review.args.text,log).className='ai-result';
  else el('pre',JSON.stringify(t.review.args,null,2),log);
  if(!closed&&t.review.action!=='clarify')action(log,'採用複核版本',()=>write(s=>{const x=current(s);applyResult(x,x.review);}));
 }
 for(const turn of t.turns){
  const usage=turn.inference?.tokens||{};
  const tokenCount=usage.total_tokens??(Number.isSafeInteger(usage.input_tokens)&&Number.isSafeInteger(usage.output_tokens)?usage.input_tokens+usage.output_tokens:null);
  if(turn.inference?.learned)el('small','已驗證並保存 '+(turn.inference.learned.suffix??turn.inference.learned.t),log);
  el('small',turn.role+' · '+Math.round(turn.ms/1000)+' 秒 · '+(Number.isSafeInteger(tokenCount)?tokenCount+' tokens':'token 未提供'),log);
 }
 
 }
 $('tasks').replaceChildren();if(!s.tasks.length)el('p','尚無任務。',$('tasks'));
 for(const x of s.tasks){const b=action($('tasks'),x.text.slice(0,85)+'　·　'+(x.state==='pending'?(x.expires>Date.now()?'處理中':'逾時'):x.state==='done'?'已結案':'已取消'),()=>showTask(x));b.className='task';
 if(x.state!=='pending'||x.expires<=Date.now())action($('tasks'),'移除這筆紀錄',async()=>{if(confirm('移除這筆已結束的任務？'))await write(s=>{s.tasks=s.tasks.filter(t=>t.id!==x.id);});});}
 $('counts').textContent=cat.categories.length+' 個裝備種類 · '+cat.stats.length+' 組詞綴 · '+words(s).length+' 個已確認別名';
 $('rules').replaceChildren();for(const a of words(s))addRow($('rules'),a.t,a.v);
 schedulePoll();
}
async function finishTask(task,state){
 const stored=load().tasks.find(x=>x.id===task.id);
 if(!stored||stored.state!=='pending')return;
 await write(s=>{
  const x=s.tasks.find(x=>x.id===task.id);
  if(x?.state==='pending'){x.state=state;x.received=true;x.question=undefined;x.relayError='';}
 });
 if(selected===task.id)clearDraft();
 if(task.relay&&cloudMode){
  try{
   const stop=await cloud(state==='done'?'close':'cancel',{id:task.id,expires:task.expires});
   if(['closed','cancelled'].includes(stop.status))await write(s=>{
    const x=s.tasks.find(x=>x.id===task.id);
    if(x)x.state=stop.status==='closed'?'done':'cancelled';
   });
   else notify('這筆已在本機停止。雲端狀態無法確認。');
  }catch{notify('這筆已在本機停止。雲端狀態無法確認。');}
 }else if(task.relay&&!task.received){
  try{await remote('cancel',{id:task.relayId||task.id});}catch{notify('這筆已在本機停止。雲端狀態無法確認。');}
 }
}
async function share(t){
 C.live(t);const raw=t.result.action==='price_item'&&!relay?t.result.args.item:JSON.stringify(envelope(t));
 await write(s=>{const x=s.tasks.find(j=>j.id===t.id);C.live(x);x.sent=true;});
 if(navigator.share){await navigator.share({text:raw});notify('已交給系統分享。請選取流亡查閱器。');}
 else{saveJSON('exile-room-command.json',envelope(t));notify('已匯出命令。可複製 JSON 後，以 Android 純文字分享給整合版。');}
}
for(const b of document.querySelectorAll('[data-tab]'))b.onclick=()=>openTab(b.dataset.tab);
for(const b of document.querySelectorAll('[data-example]'))b.onclick=()=>{$('sentence').value=b.dataset.example;$('sentence').focus();};
$('submit').onclick=guard(()=>begin());
$('prepare').onclick=guard(async()=>{
 let output='';
 await write(s=>{const t=current(s);C.live(t);const role=$('role').value;
 const old=t.outbox.at(-1);
 if(t.relay&&!t.received)throw Error('等待本機 GPT 回覆中');
 if(old && t.outbox.length>t.turns.length){if(old.role!==role)throw Error('已有未完成的交接，請先貼回或取消任務');output=old.prompt;return;}
 if(t.outbox.length>=2)throw Error('已達兩輪上限');
 if(role.includes('複核')&&!t.turns.length)throw Error('先取得第一輪分析才能複核');
 output=C.prompt(t,role,words(s),t.turns);t.outbox.push({role,prompt:output,at:Date.now()});
 });$('handoff').value=output;
});
$('copy').onclick=guard(async()=>{if(!$('handoff').value)throw Error('請先產生交接文字');await navigator.clipboard.writeText($('handoff').value);notify('已複製');});
$('accept').onclick=guard(async()=>{const text=$('incoming').value.trim().replace(/^```(?:json)?\s*|\s*```$/g,'');if(text.length>30000)throw Error('回覆過長');
 const result=JSON.parse(text);await write(s=>{const t=current(s);C.live(t);if(t.relay&&!t.received)throw Error('等待本機 GPT 回覆中');if(t.outbox.length!==t.turns.length+1)throw Error('請先產生本輪交接，或這個回覆已收過');
 applyResult(t,result);const job=t.outbox.at(-1);t.turns.push({role:job.role,response:result,ms:Date.now()-job.at});});clearDraft();notify('回覆通過驗證，請核對後執行');});
for(const [k,set] of [['category',cat.categories],['stat',cat.stats]])for(const x of set){const op=el('option',x.label,$('target'));op.value=k+'|'+x.id;}
$('teach').onclick=guard(async()=>{await write(s=>{const [k,v]=$('target').value.split('|'),a=C.rule($('term').value.trim(),k,v);if(s.own.some(x=>x.t===a.t))throw Error('已存在同名教學');s.own.push(a);$('term').value='';});await pushRules(privateWords(load()));});
async function fileJSON(input){const f=input.files[0];if(!f||f.size>4*1024*1024)throw Error('限 4 MiB JSON');return JSON.parse(await f.text());}
$('rulefile').onchange=guard(async()=>{const p=await fileJSON($('rulefile')),rows=C.unpack(p);if(!confirm('套用 '+rows.length+' 筆規則？個人別名優先。'))return;
 await write(s=>{if(p.meta.pack_version<=s.packVersion)throw Error('已有相同或較新的規則包');s.pack=rows;s.packVersion=p.meta.pack_version;});await pushRules(privateWords(load()));});
$('backup').onclick=guard(async()=>{
 const state=load();
 if(centerOnline){await syncCenter();state.centerRules=Object.values(cache.aliases);}
 if(cloudConnected){await syncCenter();state.centerRules=Object.values(cache.aliases);state.centerScoped=Object.values(cache.scoped);}
 saveJSON('exile-room-project.json',state);
});
$('restore').onchange=guard(async()=>{const x=await fileJSON($('restore'));if(x.v!==1||!Array.isArray(x.tasks)||x.tasks.length>100)throw Error('備份格式不符');
 if(!Array.isArray(x.own)||!Array.isArray(x.pack)||x.own.length>5000||x.pack.length>5000||new Set(x.tasks.map(t=>t.id)).size!==x.tasks.length)throw Error('備份清單異常');
 const own=x.own.map(a=>C.rule(a.t,a.k,a.v)),pack=x.pack.map(a=>C.rule(a.t,a.k,a.v));
 const restored=x.tasks.map(t=>{const y=C.create(t.text,t.realm,t.league,t.id);if(t.result)C.validate(y,t.result);
 if(!Array.isArray(t.outbox)||!Array.isArray(t.turns)||t.outbox.length>2||t.turns.length>t.outbox.length||!['pending','done','cancelled'].includes(t.state))throw Error('備份任務異常');
 if(!Number.isSafeInteger(t.created)||!Number.isSafeInteger(t.expires)||t.expires-t.created!==1800000)throw Error('備份時間不符');
 for(const job of t.outbox)if(typeof job.prompt!=='string'||typeof job.role!=='string'||!Number.isSafeInteger(job.at))throw Error('交接紀錄異常');
 for(const turn of t.turns)C.validate(y,turn.response);
 return {...y,result:t.result,state:t.state,created:t.created,expires:Math.min(y.expires,t.expires),outbox:t.outbox,turns:t.turns,localMs:t.localMs,ack:typeof t.ack==='string'?t.ack:'',review:t.review&&C.validate(y,t.review),sent:t.sent===true,relay:false,received:false,relayId:null};});
 if(!confirm('以這份備份取代目前專案？'))return;
 await write(s=>Object.assign(s,{tasks:restored,own,pack,packVersion:Number(x.packVersion)||0}));selected='';openTab('queue');await pushRules([...privateWords(load()),...(Array.isArray(x.centerRules)?x.centerRules:[])]);
});
window.addEventListener('storage',render);
async function inbound(){
 if(!location.hash)return;const frag=new URLSearchParams(location.hash.slice(1));history.replaceState(null,'',location.pathname+location.search);
 if(frag.has('draft')){$('sentence').value=frag.get('draft').slice(0,20000);notify('已收到 App 草稿，請核對後解析');}
 if(frag.has('ack')){const id=frag.get('ack');await write(s=>{const t=s.tasks.find(x=>x.id===id);if(!t||!t.sent||!C.validId(id))throw Error('找不到對應任務');t.ack='使用者開啟了 App 的回傳連結（已接收）';selected=id;});}
}
openTab('desk');guard(inbound)();
async function remote(op,body){
 if(cloudMode)return cloud(op,body);
 const response=await fetch('/bridge/'+op,{method:'POST',headers:{'Content-Type':'application/json','X-Exile-Room':'1'},body:JSON.stringify(body),signal:AbortSignal.timeout(5000)});
 const data=await response.json();if(!response.ok)throw Error(data.error||'本機連線失敗');return data;
}
function resolveCenter(t,confirmAlias=false){
 return remote('resolve',{id:t.id,text:t.text,realm:t.realm,league:t.league,expires:t.expires,...(confirmAlias?{confirmAlias}:{} )});
}
async function refreshJobs(){
 if(!relay||document.hidden)return;
 if(cloudMode){
  const pending=load().tasks.filter(t=>t.relay&&!t.received&&!cloudPosts.has(t.id)&&t.state==='pending'&&t.expires>Date.now()).slice(0,4);
  await Promise.allSettled(pending.map(async t=>{
   if(Date.now()>(t.pollUntil??(t.created+45000))){
    await applyCloud(t,{status:'failed',inference:{error:'雲端回覆逾時。可結案、取消或重新解析。'}});
   }else await applyCloud(t,await cloud('get',{id:t.id}));
  }));
  return;
 }
 const candidates=load().tasks.filter(t=>t.relay&&t.state==='pending'&&!t.received&&t.expires>Date.now());
 for(const t of candidates.slice(0,4)){
  const status=await remote('get',{id:t.relayId||t.id});
  if(['done','failed','cancelled','expired'].includes(status.status))await write(s=>{
   const job=s.tasks.find(j=>j.id===t.id);
   if(!job||job.state!=='pending'||job.received||job.relayId!==t.relayId)return;
   job.received=true;
   if(status.status==='done'){
    const response={...status.reply,id:job.id};
    C.validate(job,response);
    const role=job.outbox.at(-1).role;
    job.turns.push({role,response,ms:status.elapsedMs,inference:status.inference});
    if(role.includes('複核'))job.review=response;
    else applyResult(job,response);
   }else{
    job.outbox.pop();
    job.relayError=status.inference?.error||'這個請求已結束，可重新送出';
   }
  });
  if(status.inference?.learned){
   await syncCenter();
   notify('新別名已驗證並保存，下次可由共用中樞解析');
  }
 }
}
async function queueWork(provider){
 const t=current(load());C.live(t);
 if(t.relay&&!t.received)throw Error('已有任務送出');
 if(t.outbox.length!==t.turns.length||t.outbox.length>=2)throw Error('尚有交接或已達輪數上限');
 const review=provider==='claude', worker=provider==='worker';
 if(review&&t.turns.length!==1)throw Error('請先取得第一輪 GPT 回覆');
 if(!review&&!worker&&!$('includedOnly').checked)throw Error('請確認只用既有方案額度');
 if(!review&&!worker&&!planConnected)throw Error('請先完成官方 ChatGPT 方案授權');
 const id=t.outbox.length===0&&!t.relayId?t.id:crypto.randomUUID();
 const role=review?'Claude Code · 複核':worker?'Claude · 既有 Worker':'GPT · ChatGPT 方案';
 const game=C.moduleFor(t.text);
 let prompt;
 if(!review&&centerOnline){
  const outcome=await resolveCenter({...t,id});
  if(outcome.status==='local'){
   await write(s=>{const stored=s.tasks.find(x=>x.id===t.id);applyResult(stored,{...outcome.reply,id:t.id});stored.modelRequests=0;});
   return;
  }
  prompt=outcome.prompt;
 }else prompt=C.automaticPrompt({...t,id},game,words(load()),t.turns,review);
 const job={id,realm:t.realm,prompt,expires:t.expires,text:t.text,league:t.league};
 if(!review){job.model=worker?'worker-claude':$('planModel').value;job.includedOnly=$('includedOnly').checked;}
 await write(s=>{
  const stored=s.tasks.find(x=>x.id===t.id);C.live(stored);
  if(stored.outbox.length!==t.outbox.length||(stored.relay&&!stored.received))throw Error('這項任務已送出');
  stored.outbox.push({role,prompt:job.prompt,at:Date.now()});
  stored.relay=true;stored.received=false;stored.relayId=id;stored.relayError='';
 });
 try{
  const queued=await remote('enqueue',job);
  if(queued.status==='local')await write(s=>{
   const stored=s.tasks.find(x=>x.id===t.id);
   if(stored?.relayId===id&&!stored.received){stored.outbox.pop();stored.received=true;
      applyResult(stored,{...queued.reply,id:t.id});stored.modelRequests=0;}
  });
 }
 catch(error){
  // The server may have accepted a request before the browser disconnected.
  // A readable status is authoritative. Only an explicit unknown job releases the reservation.
  try{await remote('get',{id});}
  catch(check){
   if(check.message==='unknown job')await write(s=>{
    const stored=s.tasks.find(x=>x.id===t.id);
    if(stored?.relayId===id&&!stored.received){stored.outbox.pop();stored.received=true;stored.relayError=error.message;}
   });
  }
  throw error;
 }
 if(review)notify('複核已排入。請在官方 Claude Code 要求領取一筆。');
}
async function probeLocal(){
 if(location.origin!== 'http://127.0.0.1:'+location.port){
  if(cloudMode)await probeCloud();
  else if(location.protocol==='https:'){
   $('cloudControls').hidden=false;$('cloudLink').hidden=false;
   $('cloudState').textContent='需要研究新詞時，請開啟已部署的雲端工作室。';
  }
  return;
 }
 const response=await fetch('/bridge/status',{signal:AbortSignal.timeout(4000)});
 const info=await response.json();
 if(info.mode!=='local-mcp')return;
 workerReady=!!info.workerConfigured;
 $('agent').hidden=false;relay=true;centerOnline=info.center===true;$('appPair').hidden=!centerOnline;$('localRelay').hidden=false;$('planControls').hidden=!info.plan;
 planConnected=!!info.plan?.connected;
 $('planLogin').hidden=planConnected;$('planLogout').hidden=!planConnected;
 $('planModels').hidden=!planConnected;
 const models=$('planModel');models.replaceChildren();
 for(const m of info.plan?.models??[]){const o=el('option',m.name,models);o.value=m.slug;}
 if(planConnected)$('includedOnly').checked=sessionStorage.getItem('includedOnly')==='yes';
 const own=privateWords(load());
 if(own.length && !sessionOnly && !localStorage.getItem(key+'.imported.'+(info.centerStream??'legacy'))){
  await pushRules(own);
  localStorage.setItem(key+'.imported.'+(info.centerStream??'legacy'),'1');
 }else await syncCenter();
 $('planState').textContent=planConnected?'已取得官方方案授權。':'登入後可在本機送出 GPT 任務。';
 render();
}
$('planLogin').onclick=guard(async()=>{
 if(!$('includedOnly').checked)throw Error('先確認帳號只使用既有方案額度');
 sessionStorage.setItem('includedOnly','yes');
 const answer=await remote('authorize',{includedOnly:true});
 const url=new URL(answer.url);
 if(url.origin!=='https://auth.openai.com')throw Error('登入網域不符');
 location.assign(url.href);
});
$('planLogout').onclick=guard(async()=>{await remote('logout',{});sessionStorage.removeItem('includedOnly');await probeLocal();});
$('pairApp').onclick=guard(async()=>{
 const approved=planConnected&&$('includedOnly').checked;
 const data=await remote('app_pair',{model:approved?$('planModel').value:null,includedOnly:approved});
 $('pairCode').hidden=false;$('pairCode').value=data.code;
 notify('把此配對碼填入查閱器的工作室設定');
});
$('queueAi').onclick=guard(()=>queueWork(workerReady?'worker':'gpt'));
$('queueReview').onclick=guard(()=>queueWork('claude'));
async function cloud(op,data){
 const r=await fetch('/api/studio/'+op,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(data),signal:AbortSignal.timeout(9000)});
 const info=await r.json();
 if(!r.ok)throw Error(info.error||'雲端暫時無法連線');
 return info;
}
async function probeCloud(){
 $('cloudControls').hidden=false;
 const info=await fetch('/api/studio/status',{signal:AbortSignal.timeout(5000)}).then(r=>r.json());
 cloudConnected=info.connected===true;centerOnline=cloudConnected;relay=cloudConnected;
 $('cloudLogin').hidden=cloudConnected;
 $('mode').textContent=cloudConnected?'v1.5.3 · 雲端已連線':'v1.5.3 · 本機解析';
 $('cloudState').textContent=cloudConnected?
  '已知條件優先用既有知識。未解片段由已啟用的 AI 核對。':
  '請使用原聊天室存取碼連線。';
 if(cloudConnected)await syncCenter();
 else render();
}
$('cloudLogin').onsubmit=guard(async e=>{
 e.preventDefault();
 const code=$('cloudCode').value;$('cloudCode').value='';
 await cloud('login',{code});
 await probeCloud();
 const t=current(load());
 if(t&&!t.result&&t.state==='pending'&&t.expires>Date.now())await submitCloud(t);
});
$('cloudLink').onsubmit=guard(e=>{
 e.preventDefault();
 const url=new URL($('cloudURL').value);
 if(url.protocol!=='https:'||url.username||url.password||url.port||url.search||url.hash)
  throw Error('請輸入已部署的 HTTPS Worker 網址');
 location.assign(new URL('/studio/',url.origin));
});
async function applyCloud(t,outcome){
 await write(s=>{
  const x=s.tasks.find(x=>x.id===t.id);
  if(!x||x.state!=='pending'||x.received||x.expires<=Date.now()||x.pollUntil!==t.pollUntil)return;
  if(outcome.trace)x.trace=outcome.trace;
  if(outcome.inference){x.cloudInference=outcome.inference;x.failureCode=outcome.inference.code;}
  x.choices=outcome.choices;x.confirmation=outcome.confirmation;x.question=outcome.question;
  if(outcome.tradePlan){
   if(!RoomPlan.valid(outcome.tradePlan))throw Error('語意解析器交易格式無效');
   x.tradePlan=outcome.tradePlan;x.modelRequests=outcome.inference?.requests??0;x.received=true;x.relayError='';
  }else if(outcome.reply){
   applyResult(x,outcome.reply);x.relayError='';x.modelRequests=outcome.inference?.requests??0;x.received=true;
  }else if(['closed','cancelled'].includes(outcome.status)){
   x.received=true;x.state=outcome.status==='closed'?'done':'cancelled';x.relayError='';
  }else if(['failed','expired'].includes(outcome.status)){
   x.received=true;x.relayError=outcome.inference?.error||'雲端任務已結束';
  }
 });
 if(outcome.inference?.learned)await syncCenter();
}
async function submitCloud(t,confirmAlias=false,answer){
 if(!cloudConnected){$('cloudControls').open=true;return;}
 if(cloudPosts.has(t.id))return;
 cloudPosts.add(t.id);
 try{
  const pollUntil=Date.now()+45000;
  await write(s=>{
   const x=s.tasks.find(x=>x.id===t.id);
   if(!x||x.state!=='pending')return;
   x.relay=true;x.received=false;x.relayError='';x.pollUntil=pollUntil;
  });
  if(load().tasks.find(x=>x.id===t.id)?.state!=='pending')return;
  const outcome=answer===undefined?await resolveCenter(t,confirmAlias):
    await cloud('answer',{id:t.id,questionId:t.question.id,answer});
  await applyCloud({...t,pollUntil},outcome);
 }catch(error){
  await write(s=>{
   const x=s.tasks.find(x=>x.id===t.id);
   if(x?.state==='pending'&&!x.received)x.relayError=error.message;
  });
 }finally{cloudPosts.delete(t.id);schedulePoll();}
}
function answerCloud(t,answer){
 if(answer.trim())return submitCloud(t,false,answer.trim());
}

probeLocal().catch(()=>{if(cloudMode)$('cloudState').textContent='暫時無法連到雲端工作室。';});
$('realm').onchange=()=>{$('league').value=$('realm').value==='tw'?'巫影密會':'Standard';};

function schedulePoll(){
 clearTimeout(watch);
 if(!relay||document.hidden)return;
 if(load().tasks.some(t=>t.relay&&!t.received&&t.state==='pending'&&t.expires>Date.now()))
  watch=setTimeout(async()=>{try{await refreshJobs();}catch{}finally{schedulePoll();}},3500);
}
document.addEventListener('visibilitychange',schedulePoll);

if(sessionOnly)notify('此瀏覽器無法保存資料，離開前請匯出備份。');
