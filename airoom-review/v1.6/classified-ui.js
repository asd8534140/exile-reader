const teachingForm=$('classified');
const teachingLabels={equipment:'裝備 / 基底',implicit:'瓦詞 / 隱性',stat:'一般詞綴',status:'其他 / 狀態'};
let teachingSelections={},teachingIgnore=[],teachingRevision=0;
for(const button of document.querySelectorAll('[data-realm]'))button.addEventListener('click',()=>{
 teachingSelections={};teachingIgnore=[];teachingRevision++;
 $('classifiedChoices').replaceChildren();
});
teachingForm.addEventListener('input',event=>{
 const slot=event.target.name;
 delete teachingSelections[slot];
 teachingIgnore=teachingIgnore.filter(field=>field!==slot);
 teachingRevision++;
 $('classifiedChoices').replaceChildren();
});
async function submitClassified(){
 const output=$('classifiedChoices');
 if(!cloudConnected){
  $('developerPanel').open=true;$('cloudControls').open=true;$('cloudCode').focus();
  output.replaceChildren();
  el('p','連線工作室後即可使用雲端記憶。',output);
  return;
 }
 const fields=Object.fromEntries(new FormData(teachingForm));
 const stamp=++teachingRevision,realm=$('realm').value;
 const submit=teachingForm.querySelector('[type=submit]');
 submit.disabled=true;
 output.replaceChildren();
 el('p','核對分類條件…',output);
 try{
  const outcome=await cloud('classify',{fields,realm,league:RoomMarket.realm(realm).league,
   selections:teachingSelections,ignore:teachingIgnore});
  if(stamp!==teachingRevision||$('realm').value!==realm)return;
  teachingSelections=outcome.confirmed;
  output.replaceChildren();
  if(outcome.reply){
   await write(s=>{
    const task=outcome.task;
    applyResult(task,outcome.reply);
    task.received=true;
    task.cloudInference=outcome.inference;
    task.modelRequests=outcome.inference.requests;
    s.tasks.unshift(task);
    if(s.tasks.length>100)s.tasks.pop();
    selected=task.id;
   });
   el('p','已記住通過核對的分類條件。',output);
  }
  for(const [slot,options] of Object.entries(outcome.pending)){
   const group=el('div','',output);
   el('strong',teachingLabels[slot],group);
   for(const option of options){
    const choose=action(group,option.label,()=>{
     teachingSelections[slot]=option.ticket;
     return submitClassified();
    });
    choose.type='button';
   }
   action(group,'修改這格',()=>teachingForm.elements[slot].focus()).type='button';
   if(options.length<2)action(group,'略過這格',()=>{
    teachingIgnore.push(slot);
    return submitClassified();
   }).type='button';
  }
 }finally{submit.disabled=false;}
}
teachingForm.onsubmit=guard(event=>{event.preventDefault();return submitClassified();});
