const demo = (() => {
 const key='invest.demo.v3', roleKey='invest.role'
 const month=()=>document.getElementById('month').value
 const read=()=>JSON.parse(sessionStorage.getItem(key)) || {reports:[],months:{}}
 const save=state=>sessionStorage.setItem(key,JSON.stringify(state))
 const names={ADMIN:'관리자',WRITER:'운용 담당자',APPROVER:'승인 담당자'}
 const staff=r=>Object.hasOwn(names,r)
 function permit(...roles){
  if(!roles.includes(role))throw Error('이 역할로는 실행할 수 없습니다.')
 }
 function log(state,action,target,before,after,actor=role){
  const events=state.audit??=[]
  events.unshift({at_time:new Date().toISOString(),actor,action,target,before_state:before,after_state:after})
  events.length=Math.min(events.length,100)
 }
 function operations(filters={}){
  permit('ADMIN')
  const s=read(),h=s.months[month()]
  const audit=(s.audit||[]).filter(e=>{
   const day=new Date(Date.parse(e.at_time)+9*3600000).toISOString().slice(0,10)
   return (!filters.user||e.actor===filters.user)&&(!filters.action||e.action===filters.action)&&
    (!filters.from||day>=filters.from)&&(!filters.until||day<=filters.until)
  })
  const reports=s.reports.filter(r=>r.month===month())
  return {audit,runs:(h?.runs||[]).slice(0,5),counts:{
   '시세 보유 종목':new Set((h?.prices||[]).map(p=>p.symbol)).size+'개',
   '검토 대기':reports.filter(r=>r.status==='DRAFT').length+'건',
   '승인 완료':reports.filter(r=>r.status==='APPROVED').length+'건',
   'AI 모드':'예시 응답'
  }}
 }
 function create(u,h,status='DRAFT'){
  return {...h.templates.find(t=>t.customerId===u.id),status}
 }
 async function ensureMonth(){
  if(!read().months[month()]?.prices?.length)await perform('collect',null,true)
 }
 async function api(path,body){
  if(path==='edit')permit('ADMIN')
  if(['collect','reports/generate'].includes(path))permit('ADMIN','WRITER')
  if(path==='reports/review'){
   if(body.approve===true)permit('APPROVER')
   else if(body.approve===false)permit('ADMIN','WRITER')
   else throw Error('승인 여부를 확인하세요.')
  }
  return perform(path,body,false)
 }
 async function perform(path,body,initial){
  const state=read(),m=month()
  const h=state.months[m]??={events:[],runs:[],prices:[]}
  const rows=state.reports.filter(r=>r.month===m)
  if(path==='etfs')return state.catalog||await funds.fetchCatalog()
  if(path==='edit'){
   const items=state.catalog||await funds.fetchCatalog()
   state.catalog=await funds.post('/api/etfs/preview',{items,change:body})
   log(state,'ETF',body.symbol,items.find(x=>x.symbol===body.symbol)?.category,body.active?body.category:'비활성')
   save(state)
   return state.catalog
  }
  const users=h.customers||[]
  if(path==='customers')return users
  if(path==='reports')return rows
  if(path==='history')return role==='ADMIN'?h:{...h,events:[]}
  const created_at=new Date().toISOString()
  if(path==='collect'){
   const actor=initial?'SYSTEM':role
   const source=initial?'데모 초기 조회':'Yahoo Finance'
   let data
   try{
    const res=state.catalog?await fetch('/api/market/preview?month='+m,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(state.catalog)}):await fetch('/api/market?month='+m,{cache:'no-store'})
    if(!res.ok)throw Error()
    data=await res.json()
   }catch{
    h.failed=true
    h.runs.unshift({created_at,source,status:'수집 실패',actor})
    log(state,'COLLECT',m,'수집 실패','',actor)
    save(state)
    throw Error('시세 조회 실패 · 기준월을 확인하거나 운용 담당자로 재수집하세요.')
   }
   h.failed=false
   Object.assign(h,data)
   h.version=JSON.stringify(state.catalog)
   h.runs.unshift({created_at,source,status:'수집 완료',actor,count:data.prices.length})
   log(state,'COLLECT',m,'수집 완료',data.prices.length+'건',actor)
   if(!rows.length){
    const [a,b]=h.customers
    state.reports.push(create(a,h,'APPROVED'),create(b,h))
   }
   state.reports.sort((a,b)=>b.month.localeCompare(a.month))
   save(state)
   return data
  }
  if(h.failed)throw Error('최근 시세 수집이 실패했습니다. 재수집 후 진행하세요.')
  if(state.catalog&&h.version!==JSON.stringify(state.catalog))throw Error('종목 변경 후 시세를 다시 수집하세요.')
  if(!h.prices.length)throw Error('먼저 시장 데이터를 수집하세요.')
  const id=body.customerId,row=rows.find(r=>r.customerId===id)
  if(row?.status==='APPROVED')throw Error('이미 승인된 보고서입니다.')
  let event
  if(path==='reports/generate'){
   const next=create(users.find(u=>u.id===id),h)
   if(row)Object.assign(row,next)
   else state.reports.push(next)
   event='보고서 생성'
  }else if(path==='reports/review'&&row){
   const {note,easy,expert,approve}=body
   if(approve){
    if(['note','easy','expert'].some(k=>(row[k]??'')!==(body[k]??'')))
     throw Error('승인 시 설명을 수정할 수 없습니다. 운용 담당자로 저장하세요.')
    const latest=create(users.find(u=>u.id===id),h)
    if(row.asOf!==latest.asOf||JSON.stringify(row.holdings)!==JSON.stringify(latest.holdings))
     throw Error('가격 기준이 바뀌었습니다. 재계산 후 승인하세요.')
   }
   if(approve)row.status='APPROVED'
   else Object.assign(row,{note,easy,expert})
   event=approve?'승인':'저장'
  }else throw Error('지원하지 않는 체험 작업입니다.')
  const customer=users.find(u=>u.id===id).name
  h.events.unshift({created_at,customer_id:id,event,customer,actor:names[role]})
  log(state,body.approve?'APPROVE':row&&path==='reports/review'?'EDIT':'GENERATE',
      m+' / '+customer,row?'검토 대기':'미생성',body.approve?'승인 완료':'검토 대기')
  save(state)
 }
 async function suggest({customerId,mode,memo},signal,append){
  permit('WRITER','ADMIN')
  const row=read().reports.find(r=>r.customerId===customerId&&r.month===month())
  const p=row.performance
  const text={
   DRAFT:row.summary+' 배당과 거래 비용은 제외했습니다.',
   EASY:p.start+'달러에서 '+p.end+'달러로 바뀌었어요. 배당과 거래 비용은 제외했어요.',
   EXPERT:'SPY 대비 초과수익률은 '+p.excessPp+'%p입니다. 월초 평가액은 '+p.start+'달러입니다.',
   CHECK:/보장|무조건/.test(memo)?'보장 표현을 삭제해 주세요.':'월간 수익률 '+p.portfolioPct+'%와 문장을 대조해 주세요.'
  }[mode]
  for(const chunk of text.match(/.{1,4}/gu)){
   await new Promise(resolve=>setTimeout(resolve,65))
   signal.throwIfAborted()
   append(chunk)
  }
  return {text,source:'MOCK',warnings:[]}
 }
 async function choose(role){
  if(!staff(role)&&!read().months[month()]?.prices?.length){
   const msg=document.getElementById('msg')
   msg.textContent='Yahoo Finance 종가를 조회 중입니다…'
   document.querySelectorAll('[data-role]').forEach(b=>b.disabled=true)
   try{await ensureMonth()}catch(e){
    msg.textContent=e.message
    document.querySelectorAll('[data-role]').forEach(b=>b.disabled=false)
    return
   }
  }
  sessionStorage.setItem(roleKey,role)
  location.replace(staff(role)?'/':'/app/index.html?demo='+role)
 }
 if(new URLSearchParams(location.search).has('roles')){
  sessionStorage.removeItem(roleKey)
  history.replaceState(null,'','/')
 }
 const stored=sessionStorage.getItem(roleKey)
 const role=stored==='staff'?'WRITER':stored
 if(staff(role)){
  for(const b of document.querySelectorAll('#roleBar [data-role]'))b.setAttribute('aria-pressed',String(b.dataset.role===role))
 }
 function switchRole(next){
  if(next===role)return
  if(staff(role)&&[...document.querySelectorAll('#reports textarea')].some(f=>f.value!==f.defaultValue)
    &&!confirm('저장하지 않은 설명이 있습니다. 저장하지 않고 역할을 변경할까요?'))return
  if(next)choose(next)
  else location.replace('/?roles')
 }
 document.querySelectorAll('[data-role]').forEach(b=>b.onclick=()=>switchRole(b.dataset.role))
 document.getElementById('reset').onclick=()=>{
  if(confirm('이 탭의 체험 데이터를 초기화할까요?')){
   sessionStorage.removeItem(key)
   location.reload()
  }
 }
 if(['A','B','C','D','E'].includes(role))queueMicrotask(()=>choose(role))
 return {active:staff(role),role,names,api,suggest,ensureMonth,operations,switchRole}
})()
