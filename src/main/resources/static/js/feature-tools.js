(() => {
    const count=document.getElementById('bulk-count');
    const boxes=[...document.querySelectorAll('input[name="selected"][form="bulk-form"]')];
    const tools=document.getElementById('bulk-tools');
    if(tools){const show=()=>boxes.forEach(box=>{box.closest('label').hidden=!tools.open;});tools.addEventListener('toggle',show);show();}
    for(const box of boxes)box.addEventListener('change',()=>{if(count)count.textContent=`選択${boxes.filter(item=>item.checked).length}件（表示中ページのみ）`;});
    const dialog=document.getElementById('delete-confirmation');
    if(dialog?.open){dialog.removeAttribute('open');dialog.showModal();dialog.addEventListener('cancel',()=>{const cancel=dialog.querySelector('a');if(cancel)location.assign(cancel.href);});}
})();
