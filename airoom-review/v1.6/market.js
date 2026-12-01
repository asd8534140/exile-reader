globalThis.RoomMarket = (() => {
  const realms = {
    tw: {host: 'pathofexile.tw', league: '巫影密會', label: '巫影密會'},
    international: {host: 'www.pathofexile.com', league: 'Covens', label: 'Covens of Umbra'},
  };
  const realm = name => Object.hasOwn(realms, name) ? realms[name] : null;
  const url = (name, query, searchId) => {
    const config = realm(name);
    const path = 'https://' + config.host + '/trade/search/' + encodeURIComponent(config.league);
    return searchId ? path + '/' + encodeURIComponent(searchId) : path + '?q=' + encodeURIComponent(JSON.stringify(query));
  };
  const buyout = plan => {
    const filters=plan.query.filters, trade=filters.trade_filters;
    return {...plan,query:{...plan.query,status:{option:'securable'},filters:{...filters,
      trade_filters:{filters:{...trade?.filters,sale_type:{option:'priced'}}}}}};
  };
  return {realm,url,buyout};
})();
