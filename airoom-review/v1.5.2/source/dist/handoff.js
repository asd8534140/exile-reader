'use strict';
globalThis.RoomHandoff = (() => {
  const data = globalThis.RoomHandoffKnowledge;
  const realmKey = realm => realm === 'tw' ? 'tw' : 'en';
  const normalize = text => text.normalize('NFKC').trim().toLowerCase();
  const index = new Map();
  function add(text, realm, name) {
    const key = realm + ':' + normalize(text);
    if (!index.has(key)) index.set(key, name);
    else if (index.get(key) !== name) index.set(key, null);
  }
  if (data) {
    for (const [realm, names] of Object.entries(data.identities))
      for (const name of Object.keys(names)) add(name, realm, name);
    for (const [en, tw] of data.pairs) {
      add(en, 'tw', tw);
      add(tw, 'en', en);
    }
    for (const [alias, en, tw] of data.aliases) {
      add(alias, 'tw', tw);
      add(alias, 'en', en);
    }
    for (const {term,en,tw} of data.confirmedAliases??[]) {
      add(term,'tw',tw);
      add(term,'en',en);
    }
  }
  function identity(text, realm) {
    const name = index.get(realmKey(realm) + ':' + normalize(text));
    const row = name && item(name, realm);
    return row ? { type: row[1], ...(row[0] === 'unique' ? { name } : {}) } : null;
  }
  function partialIdentity(text, realm) {
    const matches = [];
    let boundary = /[\s,，、的%\d≥≤<>]/u;
    for (let length=Math.min(80,text.length-1); length>=2; length--) {
      const candidates = [];
      if (boundary.test(text[length])) candidates.push([text.slice(0,length),text.slice(length)]);
      if (boundary.test(text.at(-length-1))) candidates.push([text.slice(-length),text.slice(0,-length)]);
      for (const [name,rest] of candidates) {
        const found=identity(name,realm);
        if(found)matches.push({term:name.trim(),item:found,rest:rest.replace(/^(?:\s|[,，、]|的)+|(?:\s|[,，、]|的)+$/gu,'')});
      }
      if (matches.length) break;
    }
    if (matches.length===1) return matches[0];
    return null;
  }
  function item(name, realm) {
    const items = data?.identities[realmKey(realm)];
    return items && Object.hasOwn(items, name) ? items[name] : null;
  }
  function category(id, realm) {
    const categories = data?.categories[realmKey(realm)];
    return categories && Object.hasOwn(categories, id) ? categories[id] : null;
  }
  function categories(realm) {
    const target = realmKey(realm), alternate = target === 'tw' ? 'en' : 'tw';
    return Object.entries(data?.categories[target] ?? {}).map(([id, label]) =>
      ({ id, label, words: [...new Set([label, data.categories[alternate][id]].filter(Boolean))] }));
  }
  return { identity, partialIdentity, item, category, categories, statAliases: data?.statAliases ?? [], confirmedAliases: data?.confirmedAliases ?? [] };
})();
