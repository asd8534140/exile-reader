function updateSearchLocation(){
 const realm=$('realm'), league=$('league').value.trim();
 $('searchLocation').textContent=realm.selectedOptions[0].textContent+' ／ '+(league||'未選聯盟');
}

function searchComplete(task){
 return task&&(task.state!=='pending'||task.expires<=Date.now()||task.tradePlan||
  task.result&&task.result.action!=='clarify'||task.received&&!task.question);
}

function renderPrimary(task){
 updateSearchLocation();
 const active=task?.state==='pending'&&task.expires>Date.now();
 const waiting=active&&(task.question||task.relay&&!task.received&&!task.relayError);
 $('submit').hidden=Boolean(waiting);
 $('submit').textContent=searchComplete(task)?'重新查詢':'解析需求';
}

function primaryAction(){
 if(!searchComplete(current(load())))return begin();
 selected='';clearDraft();$('sentence').value='';render();$('sentence').focus();
}

function readFollowUp(){
 const field=$('followUpAnswer');
 if(field)return {key:field.dataset.question,value:field.value,focused:document.activeElement===field,
  start:field.selectionStart,end:field.selectionEnd};
}

function renderFollowUp(parent,task,draft){
 const form=el('form','',parent);
 const label=el('label','補充回答',form);
 label.htmlFor='followUpAnswer';
 const field=el('textarea','',label);
 field.id='followUpAnswer';field.rows=2;field.required=true;field.maxLength=220;
 field.dataset.question=task.id+':'+task.question.id;
 field.disabled=!task.received;
 field.placeholder=task.question.options?.map(option=>option.label).join(' ／ ')||'';
 const sameQuestion=draft?.key===field.dataset.question;
 if(sameQuestion)field.value=draft.value;
 const send=el('button','送出補答',form);send.type='submit';send.disabled=field.disabled;
 form.onsubmit=guard(event=>{event.preventDefault();return answerCloud(task,field.value);});
 action(form,'取消',()=>finishTask(task,'cancelled')).type='button';
 if(sameQuestion&&draft.focused&&!field.disabled){
  field.focus({preventScroll:true});field.setSelectionRange(draft.start,draft.end);
 }
}
