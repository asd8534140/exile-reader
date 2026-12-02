async function studioBuyout(request,context) {
  const origin=new URL(request.url).origin;
  if(request.method!=="POST"||request.headers.get("Origin")!==origin)return json({error:"來源不符"},403);
  const input=await body(request);
  const realm=RoomMarket.realm(input?.realm);
  if(!realm||!RoomPlan.valid(input.plan))return json({error:"搜尋條件無效"},400);
  const plan=RoomMarket.buyout(input.plan);
  const key=new Request(origin+"/api/studio/buyout?key="+hex(await sha(JSON.stringify([input.realm,plan]))));
  const cache=globalThis.caches?.default;
  const existing=await cache?.match(key);
  if(existing)return existing;
  const result=await marketPrices(realm,plan);
  const response=Response.json(result,{headers:{"Cache-Control":result.status==="unavailable"?"no-store":"public, max-age=45"}});
  if(cache&&result.status!=="unavailable")context.waitUntil(cache.put(key,response.clone()).catch(()=>{}));
  return response;
}

async function marketPrices(realm,plan) {
  const api="https://"+realm.host+"/api/trade/";
  const headers={"User-Agent":"AIROOM/1.6.6 (read-only Path of Exile trade search)","Accept":"application/json"};
  const token=value=>typeof value==="string"&&/^[a-zA-Z0-9_-]{1,512}$/u.test(value);
  const unavailable=(reason,upstreamStatus,id)=>({status:"unavailable",prices:[],reason,upstreamStatus,id});
  let stage="search",searchId;
  try{
    const signal=AbortSignal.timeout(7500);
    const search=await fetch(api+"search/"+encodeURIComponent(realm.league),{
      method:"POST",headers:{...headers,"Content-Type":"application/json"},body:JSON.stringify(plan),
      redirect:"manual",signal});
    if(!search.ok)return unavailable(stage,search.status);
    const data=await search.json();
    if(!token(data.id)||!Array.isArray(data.result))return unavailable("invalid_search");
    searchId=data.id;
    if(data.total===0&&!data.result.length)return {status:"empty",id:data.id,prices:[]};
    const ids=data.result.slice(0,1);
    if(!ids.length||!ids.every(token))return unavailable("invalid_listings",undefined,searchId);
    stage="listing";
    const response=await fetch(api+"fetch/"+ids.join(",")+"?query="+encodeURIComponent(data.id),{
      headers,redirect:"manual",signal});
    if(!response.ok)return unavailable(stage,response.status,searchId);
    const {result}=await response.json();
    if(!Array.isArray(result))return unavailable("invalid_listing",undefined,searchId);
    const prices=result.map(row=>row?.listing?.price).filter(price=>price&&
      ["~b/o","~price"].includes(price.type)&&Number.isFinite(price.amount)&&price.amount>0&&
      typeof price.currency==="string"&&/^[a-z0-9-]{1,40}$/u.test(price.currency))
      .map(({amount,currency})=>({amount,currency}));
    return {status:prices.length?"ok":"empty",id:data.id,prices};
  }catch(error){
    return unavailable(stage+(error.name==="TimeoutError"?"_timeout":"_network"),undefined,searchId);
  }
}
