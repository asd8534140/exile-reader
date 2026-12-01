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
 const sameQuestion=draft?.key===field.dataset.question;
 if(sameQuestion)field.value=draft.value;
 const send=el('button','送出補答',form);send.type='submit';send.disabled=field.disabled;
 form.onsubmit=guard(event=>{event.preventDefault();return answerCloud(task,field.value);});
 if(task.question.options?.length){
  const options=el('div','',form);options.className='chips';
  for(const option of task.question.options){
   const button=action(options,option.label,()=>answerCloud(task,option.key));
   button.type='button';button.disabled=field.disabled;
  }
 }
 if(sameQuestion&&draft.focused&&!field.disabled){
  field.focus({preventScroll:true});field.setSelectionRange(draft.start,draft.end);
 }
}
