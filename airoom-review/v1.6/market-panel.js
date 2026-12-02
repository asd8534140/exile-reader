const quotes=new Map();
function renderBuyout(parent,task,plan){
 const checked=RoomMarket.buyout(plan);
 if(task.trace?.unapplied?.length)
  el('p','尚未套用：'+task.trace.unapplied.map(part=>part.slice(0,80)).join('、'),parent);
 const price=el('p','正在查詢直購價…',parent);
 const market=link(parent,'前往官方市集',RoomMarket.url(task.realm,checked));
 const cacheKey=JSON.stringify([task.realm,checked]);
 let quote=quotes.get(cacheKey);
 if(!quote||Date.now()-quote.at>45000){
  if(quotes.size>=100)quotes.delete(quotes.keys().next().value);
  quote={at:Date.now(),pending:cloud('buyout',{realm:task.realm,plan}).catch(()=>({status:'unavailable'}))};
  quotes.set(cacheKey,quote);
 }
 quote.pending.then(outcome=>{
  if(!price.isConnected)return;
  if(outcome.id)market.href=RoomMarket.url(task.realm,checked,outcome.id);
  const currency={divine:'神聖石',chaos:'混沌石',exalted:'崇高石',mirror:'卡蘭德魔鏡'};
  if(outcome.status==='ok'){
   const listings=outcome.prices.map(row=>row.amount+' '+(currency[row.currency]??row.currency));
   price.textContent='直購價 '+listings[0];
   if(listings.length>1)el('small',listings.slice(1).join(' ／ '),price);
  }else price.textContent=outcome.status==='empty'?'目前沒有符合條件的直購掛單':'暫時無法取得直購價';
 });
 const debug=$('taskDiagnostics');
 el('h3','交易 JSON',debug);
 el('pre',JSON.stringify(checked,null,2),debug).id='buyoutQuery';
}

function selectRealm(realm){
 if($('realm').value===realm)return;
 const previous=current(load());
 $('realm').value=realm;
 $('league').value=RoomMarket.realm(realm).league;
 selected='';clearDraft();render();
 if(previous?.tradePlan||['trade_search','unique_trade'].includes(previous?.result?.action))
  return begin(previous.text,true);
}

function updateSearchLocation(){
 for(const button of document.querySelectorAll('[data-realm]')){
  button.setAttribute('aria-pressed',String(button.dataset.realm===$('realm').value));
  button.title=RoomMarket.realm(button.dataset.realm).label;
 }
}
