(() => {
    const draft=SharedState.draft;
    const root=document.getElementById('notice-extra-options');
    if(!draft||!root)return;
    draft.noticeOptions??={tomorrow:false,near:false,overdue:false,days:3};
    for(const key of ['tomorrow','near','overdue']){
        const field=root.querySelector(`[name="notice-extra-${key}"]`);
        field.checked=draft.noticeOptions[key];
        field.addEventListener('change',()=>{draft.noticeOptions[key]=field.checked;});
    }
    const days=root.querySelector('[name="notice-extra-days"]');days.value=draft.noticeOptions.days;
    days.addEventListener('change',()=>{draft.noticeOptions.days=Number(days.value);});
})();
