function searchComplete(task){
 return task&&(task.state!=='pending'||task.expires<=Date.now()||task.tradePlan||
  task.result&&task.result.action!=='clarify'||task.received&&!task.question);
}

function renderPrimary(task){
 updateSearchLocation();
 const active=task?.state==='pending'&&task.expires>Date.now();
 const waiting=active&&(task.question||task.relay&&!task.received&&!task.relayError);
 const draft=$('sentence').value.trim();
 const complete=searchComplete(task)&&(!draft||draft===task.text.trim());
 $('submit').hidden=Boolean(waiting||complete);
 $('newSearch').hidden=Boolean(waiting||!complete);
}

function hasSearchDraft(){
 const field=$('sentence');
 return document.activeElement===field||field.value.length>0;
}

function resetSearch(){
 selected='';clearDraft();$('sentence').value='';render();$('sentence').focus();
}

function readFollowUp(){
 const field=$('followUpAnswer');
 if(field)return {key:field.dataset.question,value:field.value,focused:document.activeElement===field,
  start:field.selectionStart,end:field.selectionEnd};
}

function researchCloud(task){
 return submitCloud(task,false,undefined,false,Boolean(task.question||task.received&&task.relayError));
}

const geminiStorageKey='airoom.gemini.apiKey';
function savedGeminiKey(){
 try{return localStorage.getItem(geminiStorageKey)||'';}catch{return '';}
}
function geminiHeaders(op,data){
 if(op!=='research'&&op!=='classify'&&(op!=='resolve'||data.autoResearch!==true))return {};
 const key=savedGeminiKey();
 return key?{'X-AIROOM-Gemini-Key':key}:{};
}
function showGeminiSetting(){
 $('geminiStatus').textContent=savedGeminiKey()?'已儲存自訂金鑰。':'使用 Worker 環境金鑰。';
}
$('geminiSettings').onsubmit=guard(event=>{
 event.preventDefault();
 const input=$('geminiKey'),key=input.value.trim();
 if(key&&!/^[A-Za-z0-9_-]{20,200}$/u.test(key))throw Error('Gemini API Key 格式不符');
 if(key)localStorage.setItem(geminiStorageKey,key);
 else localStorage.removeItem(geminiStorageKey);
 input.value='';
 showGeminiSetting();
});
$('geminiRemove').onclick=guard(()=>{
 localStorage.removeItem(geminiStorageKey);
 $('geminiKey').value='';
 showGeminiSetting();
});
showGeminiSetting();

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
 const research=action(form,'交給 AI 解析',()=>researchCloud(task));
 research.type='button';research.disabled=field.disabled;
 action(form,'取消',()=>finishTask(task,'cancelled')).type='button';
 if(sameQuestion&&draft.focused&&!field.disabled){
  field.focus({preventScroll:true});field.setSelectionRange(draft.start,draft.end);
 }
}
