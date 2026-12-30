const $=id=>document.getElementById(id)
let token='', staffRole=demo.active?demo.role:null
const month=$('month')
const nyMonth=()=>new Intl.DateTimeFormat('sv-SE',{timeZone:'America/New_York',year:'numeric',month:'2-digit'}).format(new Date())
month.max=nyMonth()
month.value=sessionStorage.getItem('invest.month')||month.max
if(!month.value||!month.validity.valid)month.value=month.max
let selected=month.value, lastUpdate=0, lastCheck=0

// POST keeps the access key in a header, never in the stream URL.
async function streamSuggestion(body,signal,append){
 if(demo.active)return demo.suggest(body,signal,append)
 const response=await fetch('/api/admin/reports/ai/stream',{
  method:'POST',signal,headers:{'X-Report-Key':token,'Content-Type':'application/json','Accept':'text/event-stream, application/json'},
  body:JSON.stringify({...body,month:selected})
 })
 if(!response.ok)throw Error(({401:'다시 로그인하세요.',403:'관리자 권한이 필요합니다.',422:'검수 문장과 개인정보 포함 여부를 확인하세요.',429:'잠시 후 다시 시도하세요.'})[response.status]||'서버 오류 '+response.status)
 const reader=response.body.getReader(),decoder=new TextDecoder()
 let buffer=''
 try{
  while(true){
   const {value,done}=await reader.read()
   if(done)throw Error('완료 전에 연결이 끊어졌습니다.')
   buffer+=decoder.decode(value,{stream:true})
   const frames=buffer.split(/\r?\n\r?\n/)
   buffer=frames.pop()
   for(const frame of frames){
    const lines=frame.split(/\r?\n/)
    const event=lines.find(l=>l.startsWith('event:'))?.slice(6).trim()
    if(!event||event==='start')continue
    const data=JSON.parse(lines.filter(l=>l.startsWith('data:')).map(l=>l.slice(5)).join('\n'))
    if(event==='delta')append(data.text)
    if(event==='failed')throw Error(data.message)
    if(event==='done'&&data.text?.trim())return data
   }
  }
 }finally{await reader.cancel().catch(()=>{});reader.releaseLock()}
}
async function api(path,body){
 if(demo.active)return demo.api(path,body)
 if(path==='etfs')return funds.fetchCatalog()
 const r=await fetch('/api/admin/'+path+'?month='+selected,{method:body?'POST':'GET',
 headers:{'X-Report-Key':token,'Content-Type':'application/json'},body:JSON.stringify(body)})
 if(!r.ok)throw Error(({401:'접속 코드를 확인하세요.',403:'관리자 권한이 필요합니다.',409:'수집 상태 또는 승인 상태를 확인하세요.',422:'수집 또는 검증 실패. 작업 내역을 확인하고 다시 수집하세요.'})[r.status]||'서버 오류 '+r.status)
 return r.json()
}
let filter='전체 고객',noticeTimer
function notify(message,kind='success'){
 clearTimeout(noticeTimer)
 $('msg').dataset.kind=kind
 $('msg').textContent=message
 if(kind==='success')noticeTimer=setTimeout(()=>$('msg').textContent='',4500)
}
function applyFilter(value){
 filter=value
 let visible=0
 for(const stat of $('stats').children)stat.setAttribute('aria-pressed',String(stat.dataset.filter===filter))
 for(const card of $('reports').children){
  card.hidden=filter!=='전체 고객'&&card.dataset.status!==filter
  if(!card.hidden)visible++
 }
 $('selection').textContent=filter+' · '+visible+'명'
 $('empty').hidden=visible!==0
}
async function run(job,progress='처리 중…',changedId){
 const controls=[...document.querySelectorAll('button:enabled,textarea:enabled,#month:enabled')]
 controls.forEach(b=>b.disabled=true)
 notify(progress,'busy')
 let result
 try{
  result=await job()
  if(result===false){notify('재계산을 취소했습니다.');return}
  await refresh(changedId)
  notify(typeof result==='string'?result:'')
 }catch(e){
  notify(typeof result==='string'?result+' 화면 갱신 실패. 새로고침해 주세요.':e.message,'error')
  if($('login').hidden&&!result)await refresh().catch(()=>{})
 }finally{
  controls.forEach(b=>{if(b!==$('all'))b.disabled=false})
  $('all').disabled=$('all').dataset.empty==='true'
 }
}
function add(parent,tag,text,fn){
 const n=document.createElement(tag);n.textContent=text
 if(fn)n.onclick=()=>run(fn,text+' 처리 중…',parent.dataset.id)
 parent.append(n);return n
}
async function refresh(changedId){
 const edits=new Map()
 for(const card of $('reports').children){
  if(card.dataset.id===changedId)continue
  const fields=[...card.querySelectorAll('textarea')]
  if(fields.some(f=>f.value!==f.defaultValue))edits.set(card.dataset.id,fields.map(f=>f.value))
 }
 if(!demo.active)staffRole=(await api('role')).role
 const [users,rows,h,items]=await Promise.all(['customers','reports','history','etfs'].map(p=>api(p)))
 funds.render(items,selected)
 $('login').hidden=true;document.querySelector('main').hidden=false
 $('stats').replaceChildren()
 const approved=rows.filter(r=>r.status==='APPROVED').length
 for(const [title,count] of [['전체 고객',users.length],['미생성',users.length-rows.length],['검토 대기',rows.length-approved],['승인 완료',approved]]){
  const stat=add($('stats'),'button',title)
  stat.dataset.filter=title
  stat.setAttribute('aria-controls','reports')
  stat.onclick=()=>{
   applyFilter(title)
   $('review').scrollIntoView({block:'start'})
  }
  add(stat,'strong',count)
 }
 const days=[...new Set(h.prices.map(q=>q.price_date))].sort()
 $('asOf').textContent=days.length?days.join(' ~ ')+' · '+(selected===nyMonth()?'최근 거래일 기준':'월간 종가'):'선택한 월의 시세가 없습니다.'
 lastUpdate=Date.parse(h.collectedAt)||0
 $('updated').textContent=h.collectedAt?'마지막 업데이트　'+new Date(h.collectedAt).toLocaleString('ko-KR',{timeZone:'Asia/Seoul'})+' (한국 시간)':'아직 수집된 시세가 없습니다.'
 $('prices').replaceChildren()
 for(const symbol of new Set(h.prices.map(q=>q.symbol))){
  const card=add($('prices'),'div','')
  add(card,'b',symbol)
  add(card,'small',items.find(i=>i.symbol===symbol)?.name||'')
  for(const q of h.prices.filter(q=>q.symbol===symbol))add(card,'div',q.price_date+'　 $'+q.price)
 }
 if(demo.active&&h.failed){
  $('collection').dataset.kind='error'
  $('collection').textContent='시세 수집 실패 · 운용 담당자 또는 관리자가 시세를 다시 수집해야 합니다.'
 }
 if(!h.prices.length)$('prices').textContent='먼저 시장 데이터를 수집하세요.'
 $('log').textContent=[...h.runs,...h.events].sort((a,b)=>b.created_at.localeCompare(a.created_at))
 .map(v=>new Date(v.created_at).toLocaleString('ko-KR')+'　'+(v.source?v.source+' · '+v.status:(v.actor||'직원')+' · '+(v.customer||'고객 '+v.customer_id)+' · '+v.event)).join('\n')
 $('reports').replaceChildren()
 const missing=users.filter(u=>!rows.some(r=>r.customerId===u.id))
 $('all').dataset.empty=String(!missing.length)
 $('all').disabled=!missing.length
 $('all').textContent=missing.length?'미생성 고객 일괄 생성 ('+missing.length+'명)':'모든 보고서 생성 완료'
 $('all').onclick=()=>run(async()=>{
  let count=0
  for(const u of missing){
   notify(u.name+' 보고서 생성 중 · '+(count+1)+' / '+missing.length,'busy')
   try{await api('reports/generate',{customerId:u.id});count++}
   catch(e){throw Error(count+'명 생성 후 중단 · '+e.message)}
  }
  return count+'명의 보고서를 생성했습니다.'
 })
 for(const u of users){
  const row=rows.find(r=>r.customerId===u.id), done=row?.status==='APPROVED'
  const box=add($('reports'),'article','')
  box.dataset.id=String(u.id)
  box.dataset.status=done?'승인 완료':row?'검토 대기':'미생성'
  const top=add(box,'header','')
  add(top,'b',u.name+' · '+u.profile.label)
  funds.profile(box,u.profile)
  add(top,'span',box.dataset.status).className=done?'ok':'pending'
  add(box,'p',(done?row.holdings:u.holdings).map(h=>h.symbol+' '+h.shares+'주').join(' · '))
  if(row)add(box,'p',row.summary)
  const stale=row&&(row.asOf!==days.at(-1)||JSON.stringify(row.holdings)!==JSON.stringify(u.holdings))
  if(stale)add(box,'p',done?'승인 당시 기준으로 보존된 보고서입니다.':'새 시세가 있습니다. 승인 전에 재계산하세요.').className='pending'
  if(done){
   for(const text of [row.note,row.easy,row.expert])if(text)add(box,'p',text)
   if(demo.active){
    const customerRole={1:'A',2:'B',3:'C',5:'D',6:'E'}[u.id]
    if(customerRole)add(box,'button',u.name+' 화면에서 확인').onclick=()=>demo.switchRole(customerRole)
   }
   continue
  }
  const generate=async()=>{
   await api('reports/generate',{customerId:u.id})
   return u.name+' 보고서를 '+(row?'재계산했습니다.':'생성했습니다.')
  }
  if(staffRole==='APPROVER'){
   if(row){
    for(const s of [row.note,row.easy,row.expert])if(s)add(box,'p',s)
    if(demo.active&&(stale||h.failed)){
     add(box,'button','운용 담당자로 전환').onclick=()=>demo.switchRole('WRITER')
     continue
    }
    add(box,'button','승인 및 공개',async()=>{
     await api('reports/review',{customerId:u.id,approve:true,note:row.note||'',easy:row.easy,expert:row.expert})
     if(demo.active)filter='승인 완료'
     return u.name+' 보고서를 공개했습니다.'
    })
   }
   continue
  }
  if(!row){add(box,'button','보고서 생성',generate);continue}
  const note=add(box,'textarea',row.note)
  note.maxLength=500;note.placeholder='담당자 설명을 입력하세요. 계산 수치는 수정할 수 없습니다.'
  const tools=add(box,'details','')
  add(tools,'summary','AI 작성 · 검수 · 고객 맞춤 설명')
  add(tools,'p',demo.active?'체험용 예시 문구입니다. 외부 AI 호출과 비용이 없습니다.':'모의 계좌 전용 · 타임리 호출 시 크레딧 사용. 검수할 설명에 개인정보를 넣지 마세요. 제안은 직접 확인 후 반영하세요.')
  const buttons=add(tools,'div','')
  const output=add(tools,'div','')
  output.setAttribute('aria-live','polite')
  const fields={DRAFT:note}
  for(const [mode,label,value] of [['EASY','쉽게 설명',row.easy],['EXPERT','전문가 설명',row.expert]]){
   const field=add(tools,'label',label+' · 승인 후 고객에게 공개')
   fields[mode]=add(field,'textarea',value||'')
   fields[mode].maxLength=500
  }
  for(const [mode,label] of Object.entries({DRAFT:'AI 초안 작성',CHECK:'AI 검수',EASY:'쉽게 설명',EXPERT:'전문가 설명'})){
   const button=add(buttons,'button',label)
   button.type='button'
   button.onclick=async()=>{
    const memo=mode==='CHECK'?note.value.trim():''
    if(mode==='CHECK'&&!memo){output.textContent='검수할 담당자 설명을 먼저 입력하세요.';return}
    if(!demo.active&&memo&&!confirm('실연동 모드에서는 설명을 타임리로 전송합니다. 개인정보를 제거했나요?'))return
    output.replaceChildren()
    const status=add(output,'strong',label+' 준비 중…')
    const preview=add(output,'p','')
    const controller=new AbortController()
    const timeout=setTimeout(()=>controller.abort('timeout'),48000)
    const controls=[...document.querySelectorAll('button, textarea, #month')].filter(x=>!x.disabled)
    controls.forEach(x=>x.disabled=true)
    const stop=add(output,'button','생성 중단')
    stop.type='button'
    stop.onclick=()=>controller.abort('user')
    try{
     const result=await streamSuggestion({customerId:u.id,mode,memo},controller.signal,chunk=>{
      status.textContent=label+' 진행 중 · 미완성'
      preview.textContent+=chunk
     })
     controller.signal.throwIfAborted()
     output.replaceChildren()
     add(output,'strong',({MOCK:'모의 응답 · API 사용량 0',TIMELY:'AI 제안 · 직원 확인 필요',FALLBACK:'AI 미연결 · 기본 규칙 사용'})[result.source])
     add(output,'p',result.text)
     for(const warning of result.warnings)add(output,'p','⚠ '+warning)
     if(fields[mode]){
      const apply=add(output,'button',label+' 반영')
      apply.onclick=()=>{
       const target=fields[mode]
       if(target.value&&!confirm('입력한 설명을 제안으로 교체할까요?'))return
       target.value=result.text
       output.textContent='편집란에 반영했습니다. 내용을 확인하고 설명 저장을 눌러 주세요.'
       target.focus()
      }
     }
    }catch(e){
     output.textContent=controller.signal.aborted
       ?(controller.signal.reason==='user'?'생성을 중단했습니다. 기존 입력은 유지됩니다.':'응답 시간이 초과되었습니다. 다시 시도하세요.')
       :'제안을 가져오지 못했습니다. '+e.message
    }finally{clearTimeout(timeout);controls.forEach(x=>x.disabled=false)}
   }
  }
  const draft=edits.get(box.dataset.id)
  if(draft)[note,fields.EASY,fields.EXPERT].forEach((field,i)=>field.value=draft[i])
  add(box,'button','설명 저장',async()=>{
   await api('reports/review',{customerId:u.id,note:note.value,approve:false,easy:fields.EASY.value,expert:fields.EXPERT.value})
   return u.name+' 설명을 저장했습니다.'+(demo.active?' 승인 담당자로 전환해 공개하세요.':'')
  }).className='alt'

  if(demo.active&&!stale&&!h.failed){
   const switchBtn=add(box,'button','승인 담당자로 전환')
   switchBtn.className='alt'
   switchBtn.onclick=()=>demo.switchRole('APPROVER')
  }
  add(box,'button','재계산',()=>confirm('초안의 설명을 초기화하고 다시 계산할까요?')?generate():false).className='alt'
 }
 applyFilter(filter)
 await showOps(staffRole)
}
$('clearFilter').onclick=()=>applyFilter('전체 고객')
if(!demo.active)setupLocalRoles()
$('enter').onclick=()=>run(async()=>{token=$('key').value.trim();$('key').value=''})
$('exit').onclick=()=>location.replace('/?roles')
if(demo.active){
 $('trial').hidden=false
 $('roleTip').textContent={
  WRITER:'고객 B의 설명을 저장한 뒤 승인 담당자로 전환하세요.',
  APPROVER:'검토 대기 중인 보고서를 승인한 뒤 고객 선택에서 같은 고객을 확인하세요.',
  ADMIN:'종목을 관리하거나 감사 기록에서 역할별 작업을 확인하세요.'
 }[staffRole]+' 작업은 이 탭에만 저장됩니다.'
 $('exit').onclick=$('viewCustomers').onclick=()=>demo.switchRole()
 document.body.classList.toggle('readOnlyFunds',staffRole!=='ADMIN')
 for(const id of ['collect','all'])$(id).hidden=staffRole==='APPROVER'
 $('login').hidden=true
 document.querySelector('main').hidden=false
 $('exit').textContent='역할 변경'
 const link=document.querySelector('nav a')
 link.href='/?roles'
 link.removeAttribute('target')
 link.textContent='역할 변경 →'
 link.onclick=e=>{e.preventDefault();demo.switchRole()}
 run(demo.ensureMonth,'데모 데이터를 준비하고 있습니다…').then(()=>{
  if(staffRole==='APPROVER'&&$('reports').querySelector('article[data-status="검토 대기"]')){
   applyFilter('검토 대기')
  }
 })
}
function collect(){
 const status=$('collection')
 status.dataset.kind='busy'
 status.textContent=selected+' Yahoo Finance 종가 수집 중…'
 return run(async()=>{
  try{
   const collected=await api('collect',{})
   status.dataset.kind='success'
   status.textContent='수집 완료 · '+selected+' 종가 '+(collected.quotes||collected.prices).length+'건'
   return status.textContent
  }catch(e){
   status.dataset.kind='error'
   status.textContent='수집 실패 · '+e.message
   throw e
  }
 },status.textContent)
}
$('collect').onclick=collect

async function changeMonth(){
 month.max=nyMonth()
 if(!month.value||!month.validity.valid){
  month.value=selected
  notify('2007년 5월부터 이번 달까지 선택하세요.','error')
  return
 }
 if(month.value!==selected&&[...document.querySelectorAll('#reports textarea')].some(f=>f.value!==f.defaultValue)
    &&!confirm('저장하지 않은 설명을 버리고 다른 월을 조회할까요?')){
  month.value=selected
  return
 }
 selected=month.value
 funds.clearAnalysis()
 sessionStorage.setItem('invest.month',selected)
 filter='전체 고객'
 for(const id of ['prices','reports','log','stats','asOf','updated','selection'])$(id).replaceChildren()
 $('empty').hidden=true
 $('all').dataset.empty='true'
 $('all').onclick=null
 $('collection').textContent=''
 if(demo.active)await run(demo.ensureMonth,'데모 데이터를 준비하고 있습니다…')
 else if(staffRole==='APPROVER')await run(async()=>{})
 else await collect()
}
// Re-read after the scheduled close, without interrupting an edit or a stream.
function checkClose(){
 month.max=nyMonth()
 if(document.hidden||document.querySelector('main').hidden||month.disabled||selected!==month.max)return
 const now=Date.now()
 const parts=new Intl.DateTimeFormat('sv-SE',{timeZone:'America/New_York',year:'numeric',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit'})
 const local=parts.format(now)
 if(local.slice(11)<'16:31'||parts.format(lastUpdate)>=local.slice(0,10)+' 16:30'||now-lastCheck<300000)return
 if(document.querySelector('#reports details[open],textarea:focus'))return
 lastCheck=now
 if(demo.active&&staffRole==='APPROVER')return
 if(demo.active)collect()
 else run(async()=>{},'자동 수집 결과를 확인하고 있습니다…')
}
setInterval(checkClose,60000)
document.addEventListener('visibilitychange',checkClose)
month.onchange=changeMonth
$('latest').onclick=()=>{month.value=nyMonth();changeMonth()}
