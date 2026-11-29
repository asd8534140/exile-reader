'use strict';
globalThis.RoomPlan=(()=>{
 const key=/^[a-z_][a-z0-9_.]{0,100}$/u;
 const object=value=>value&&typeof value==='object'&&!Array.isArray(value);
 const keys=(value,allowed)=>object(value)&&Object.keys(value).every(field=>allowed.includes(field));
 const limit=value=>typeof value==='number'&&Number.isFinite(value)&&Math.abs(value)<=1e9;
 const bound=value=>keys(value,['min','max','option'])&&Object.keys(value).length>0&&
   (value.min===undefined||limit(value.min))&&(value.max===undefined||limit(value.max))&&
   (value.min===undefined||value.max===undefined||value.min<=value.max)&&
   (value.option===undefined||['string','number','boolean'].includes(typeof value.option)&&
    String(value.option).length<=160);
 const text=value=>typeof value==='string'&&value.length>0&&value.length<=160;
 function valid(plan){
   if(!keys(plan,['query','sort'])||!keys(plan.sort,['price'])||plan.sort.price!=='asc')return false;
   const q=plan.query;
   return keys(q,['status','name','type','stats','filters'])&&keys(q.status,['option'])&&
     ['online','any'].includes(q.status.option)&&
     (q.name===undefined||text(q.name))&&(q.type===undefined||text(q.type))&&
     Array.isArray(q.stats)&&q.stats.length>0&&q.stats.length<=24&&q.stats.every(group=>
      keys(group,['type','filters','value','disabled'])&&['and','count','not','if','weight'].includes(group.type)&&
      (group.value===undefined||bound(group.value))&&
      (group.disabled===undefined||typeof group.disabled==='boolean')&&
      Array.isArray(group.filters)&&group.filters.length<=80&&group.filters.every(filter=>
        keys(filter,['id','value','disabled'])&&typeof filter.id==='string'&&key.test(filter.id)&&
        (filter.value===undefined||bound(filter.value))&&
        (filter.disabled===undefined||typeof filter.disabled==='boolean')))&&
     object(q.filters)&&Object.entries(q.filters).every(([section,value])=>
       key.test(section)&&keys(value,['filters','disabled'])&&
       (value.disabled===undefined||typeof value.disabled==='boolean')&&object(value.filters)&&
       Object.entries(value.filters).every(([field,param])=>key.test(field)&&bound(param)))&&
     Boolean(q.name||q.type||Object.keys(q.filters).length||q.stats.some(group=>group.filters.length));
 }
 function url(task,plan){
   if(!valid(plan))throw Error('語意解析器回傳了無法核對的交易格式');
   const host=task.realm==='tw'?'pathofexile.tw':'www.pathofexile.com';
   return 'https://'+host+'/trade/search/'+encodeURIComponent(task.league)+'?q='+encodeURIComponent(JSON.stringify(plan));
 }
 return {valid,url};
})();
