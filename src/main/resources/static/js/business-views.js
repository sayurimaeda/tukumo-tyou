(() => {
  const taskRoot = document.querySelector('#biz-report-tasks');

  const tasks = [...(taskRoot?.children ?? [])].map(node => ({...node.dataset}));
  const notes = new Map([...document.querySelectorAll('#biz-report-notes li')].map(n => [n.dataset.date, n.dataset]));
  const $ = id => document.getElementById(id);
  const siteMatch = (task, site) => !site || (site === 'NONE' ? !task.site : task.site === site);
  const dateOf = value => value ? value.slice(0, 10) : '';
  const dayMatches = (t, day) => t.daily === 'true' || dateOf(t.start) === day || (t.start && t.end && dateOf(t.start) <= day && (dateOf(t.end)>day || (dateOf(t.end)===day && t.end.slice(11,16)>"00:00"))) || (t.workEnd && t.scheduled <= day && day <= t.workEnd) || t.scheduled === day || t.due === day;
  const statusText = value => ({COMPLETED:'完了',IN_PROGRESS:'進行中',NOT_STARTED:'未着手',NOT_COMPLETED:'未完了'})[value] || value || '状態未設定';
  const selected = selector => tasks.filter(t => siteMatch(t, selector.value));
  const weatherButton=document.querySelector('#biz-weather-load');
  if(weatherButton) weatherButton.addEventListener('click',async()=>{const root=$('biz-weather-result'),id=$('biz-weather-site').value;if(!id){root.textContent='現場を選択してください。';return;}root.textContent='予報を取得しています…';try{const response=await fetch(`/api/construction/weather?id=${encodeURIComponent(id)}`);if(!response.ok)throw new Error();const data=await response.json();root.replaceChildren();const heading=document.createElement('p');heading.textContent=`${data.site}（${data.region}）`;root.append(heading);for(const day of data.forecast.days){const p=document.createElement('p');p.textContent=`${day.date} ${day.weather||''} ${day.low??'—'}〜${day.high??'—'}℃ 降水確率 ${day.rain??'—'}%`;root.append(p);}}catch{root.textContent='天気予報を取得できませんでした。現場の地域名と通信状態を確認してください。';}});
  function renderGantt() {
    const root = $('biz-gantt'), from = $('biz-gantt-from').value, to = $('biz-gantt-to').value; root.replaceChildren();
    if (!from || !to || to < from) { root.textContent = '表示期間を確認してください。'; return; }
    const first = new Date(from + 'T00:00:00Z'), span = Math.floor((new Date(to + 'T00:00:00Z') - first) / 86400000) + 1;
    const visible = selected($('biz-gantt-site')).map(t=>t.workEnd ? {...t,start:t.scheduled,end:t.workEnd} : t).filter(t => t.start && t.end && dateOf(t.end) >= from && dateOf(t.start) <= to);
    if (!visible.length) { root.textContent = '期間内に開始・終了を指定した予定はありません。'; return; }
    for (const t of visible) {
      const row=document.createElement('div'); row.className='biz-gantt-row';
      const label=document.createElement('div'); label.className='biz-gantt-label'; label.textContent=`${t.name} · ${t.siteName} · ${t.start.replace("T"," ").slice(0,16)}〜${t.end.replace("T"," ").slice(0,16)} · ${statusText(t.status)}${t.due?` · 期限 ${t.due}`:''}`;
      const track=document.createElement('div'); track.className='biz-gantt-track';
      const bar=document.createElement('span'); bar.className='biz-gantt-bar'+(t.status==='COMPLETED'?' is-complete':'')+(t.due&&t.due<new Date().toLocaleDateString('sv-SE',{timeZone:'Asia/Tokyo'})&&t.status!=='COMPLETED'?' is-overdue':'');
      const start=new Date(dateOf(t.start)+'T00:00:00Z'), end=new Date(dateOf(t.end)+'T00:00:00Z');
      const left=Math.max(0,Math.floor((start-first)/86400000)), right=Math.min(span,Math.floor((end-first)/86400000)+1);
      bar.style.left=`${left/span*100}%`; bar.style.width=`${Math.max(1,(right-left)/span*100)}%`;
      bar.title=`${t.name} / ${statusText(t.status)}${t.due?` / 期限 ${t.due}`:''}`; track.append(bar); row.append(label,track); root.append(row);
    }
  }
  const displayTime = value => value.replace(/(\d{4})-(\d\d)-(\d\d)T(\d\d:\d\d)/g, '$1年$2月$3日 $4');
  function buildReport() {
    const day=$('biz-report-date').value, site=$('biz-report-site').value; if(!day)return;
    const rows=tasks.filter(t=>siteMatch(t,site)&&dayMatches(t,day)).map(t=>({name:t.name,site:t.siteName,scheduled:t.start&&t.end?`${t.start}〜${t.end}`:((t.workEnd ? t.scheduled+'〜'+t.workEnd : t.scheduled)||(t.daily==='true'?'繰り返し予定':'')),status:statusText(t.status),completed:t.status==='COMPLETED'&&t.completed?t.completed:'',memo:t.memo||''}));
    const note=notes.get(day)||{}; const lines=[`日報 ${day}`,...rows.map(r=>`予定: ${r.name} / ${r.site} / ${displayTime(r.scheduled||'日時未設定')} / 現在の状態: ${r.status}${r.completed?` / 確認可能な完了日時: ${displayTime(r.completed)}`:''}${r.memo?` / メモ: ${r.memo}`:''}`),`申し送り: ${note.handover||''}`,`本人追記: ${note.addition||''}`];
    const out=$('biz-report-output'); out.value=lines.join('\n'); out.dataset.rows=JSON.stringify(rows); out.dataset.notes=JSON.stringify({handover:note.handover||'',addition:note.addition||''}); out.dataset.date=day;
    $('biz-report-status').textContent=`${rows.length}件。完了実績は保存済み完了日時がある項目だけ表示しています。`;
  }
  const csvCell=value=>`"${String(value??'').replaceAll('"','""')}"`;
  $('biz-gantt-render')?.addEventListener('click',renderGantt); $('biz-gantt-site')?.addEventListener('change',renderGantt);
  $('biz-report-build')?.addEventListener('click',buildReport); $('biz-report-date')?.addEventListener('change',buildReport); $('biz-report-site')?.addEventListener('change',buildReport);
  $('biz-report-copy')?.addEventListener('click',async()=>{try{await navigator.clipboard.writeText($('biz-report-output').value);$('biz-report-status').textContent='日報をコピーしました。';}catch{$('biz-report-status').textContent='コピーできません。日報欄を選択してコピーしてください。';}});
  $('biz-report-csv')?.addEventListener('click',()=>{const out=$('biz-report-output');if(!out.dataset.date)buildReport();const rows=JSON.parse(out.dataset.rows||'[]'),note=JSON.parse(out.dataset.notes||'{}');const csv=[['対象日','お務め','現場','予定','現在の状態','確認可能な完了日時','詳細メモ'],...rows.map(r=>[out.dataset.date,r.name,r.site,r.scheduled,r.status,r.completed,r.memo]),[out.dataset.date,'申し送り','','','','',note.handover],[out.dataset.date,'本人追記','','','','',note.addition]].map(row=>row.map(csvCell).join(',')).join('\r\n');const a=document.createElement('a');a.href=URL.createObjectURL(new Blob(['\ufeff',csv],{type:'text/csv;charset=utf-8'}));a.download=`daily-report-${out.dataset.date}.csv`;a.click();URL.revokeObjectURL(a.href);});
  if ($('biz-gantt')) renderGantt();
  if ($('biz-report-output')) buildReport();
})();
