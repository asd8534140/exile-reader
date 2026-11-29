'use strict';
// Item/variant facts checked against bilingual PoEDB and the official TW trade UI.
globalThis.PoeNamedCatalog={
  variants:{foulborn:{names:['穢生','秽生','foulborn'],label:'穢生'}},
  items:[{
    key:'mageblood',aliases:['魔血','mageblood'],tw:'魔血',international:'Mageblood',baseTw:'重革腰帶',baseInternational:'Heavy Belt',
    variants:{
      foulborn:{
        rolls:[{key:'utility_flask_count',id:'explicit.stat_2651470813',
          label:'最右邊的魔法功能藥劑數量',min:2,max:4,
          convention:{suffix:'水',source:'https://pathofexile.tw/forum/view-thread/292848'},
          source:'https://poedb.tw/tw/Mageblood'}]
      },
      normal:{rolls:[]}
    }
  }]
};
