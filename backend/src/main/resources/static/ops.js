// The optional loopback launcher supplies disposable keys for the isolated preview only.
async function setupLocalRoles(){
 if(location.origin!=='http://127.0.0.1:18087')return
 const response=await fetch('/preview-roles.json',{cache:'no-store'})
 if(!response.ok)return
 const keys=await response.json()
 $('localRoles').hidden=false
 for(const id of ['Admin','Writer','Approver']){
  $('local'+id).onclick=()=>run(async()=>{token=keys[id]})
 }
}
const kst=value=>value?new Date(value).toLocaleString('ko-KR',{timeZone:'Asia/Seoul'}):'미정'
async function opsFetch(path){
 const response=await fetch('/api/ops/'+path,{headers:{'X-Report-Key':token}})
 if(!response.ok)throw Error('운영 정보 조회 실패 '+response.status)
 return response
}
async function auditOps(){
 const params=new FormData($('filters'))
 const rows=demo.active?demo.operations(Object.fromEntries(params)).audit:
  await (await opsFetch('audit?'+new URLSearchParams(params))).json()
 $('auditOps').replaceChildren()
 for(const r of rows){
  const change=r.action==='COLLECT'?r.before_state:(r.before_state||'—')+' → '+(r.after_state||'—')
  const label=(field,v)=>Array.from($('filters').elements[field].options).find(o=>o.value===v)?.textContent||v
  add($('auditOps'),'p',[kst(r.at_time),label('user',r.actor),label('action',r.action),r.target,change].join(' · '))
 }
 if(!rows.length)$('auditOps').textContent='해당 기록이 없습니다.'
}
async function reloadOps(){
 if(demo.active){
  const {counts,runs}=demo.operations()
  $('opsTitle').textContent=selected+' 데모 운영 현황'
  $('meters').replaceChildren()
  for(const [label,value] of Object.entries(counts))add(add($('meters'),'div',label),'b',value)
  $('scheduleInfo').textContent='현재 탭의 모의 계좌와 작업 기록만 표시합니다. 실제 서버 지표와 감사 기록은 포함하지 않습니다.'
  $('runsOps').replaceChildren()
  for(const r of runs)add($('runsOps'),'p',[kst(r.created_at),r.source,r.status,r.count?r.count+'건':''].filter(Boolean).join(' · '))
  if(!runs.length)$('runsOps').textContent='아직 수집 기록이 없습니다.'
  return auditOps()
 }
 const s=await (await opsFetch('status')).json()
 $('meters').replaceChildren()
 for(const [label,value] of Object.entries({'서버':s.server,'데이터베이스':s.database===1?'정상':'오류','AI 모드':s.ai,'최근 AI 호출':s.aiLast,'평균 응답':s.avgMs==null?'—':s.avgMs+' ms','서버 오류':s.errors+'건','보고서':s.reports+'건'})){
  add(add($('meters'),'div',label),'b',value)
 }
 $('scheduleInfo').textContent='서버 시작 이후 요청 '+s.requests+'건 · 다음 정규 수집 예정 '+kst(s.next)+' (한국 시간) · 내장 스케줄 '+(s.localSchedule==='true'?'켜짐':'꺼짐')
 $('runsOps').replaceChildren()
 for(const r of s.runs){
  const d=add($('runsOps'),'details','')
  const entries=r.after_state?r.after_state.split(' · '):[]
  add(d,'summary',kst(r.at_time)+' · '+r.target+' · '+r.before_state+' · '+entries.filter(e=>e.includes(' OK/')).length+'/'+entries.length)
  add(d,'p','종목별 결과 / 시도 횟수　'+r.after_state)
 }
 if(!s.runs.length)$('runsOps').textContent='아직 수집 기록이 없습니다.'
 await auditOps()
}
let streaming=false
async function streamOps(){
 if(streaming)return
 streaming=true
 while(staffRole==='ADMIN'){
  try{
   const reader=(await opsFetch('stream')).body.pipeThrough(new TextDecoderStream()).getReader()
   let buf=''
   while(true){
    const {value,done}=await reader.read()
    if(done)break
    buf+=value
    const events=buf.split(/\r?\n\r?\n/)
    buf=events.pop()
    for(const event of events){
     if(!event.startsWith('data:')||event.includes('CONNECTED'))continue
     $('alertOps').textContent=event.slice(5)+(event.includes('SUCCESS')?' · 수집 완료':' · 수집 실패, 해당 월을 선택해 재수집하세요.')
     await reloadOps()
    }
   }
  }catch{ $('alertOps').textContent='알림 재연결 중…' }
  await new Promise(resolve=>setTimeout(resolve,4000))
 }
 streaming=false
}
async function showOps(role){
 const admin=role==='ADMIN'
 $('who').textContent={ADMIN:'관리자 · 종목 관리, 수집, 작성, 운영 현황',WRITER:'운용 담당자 · 수집 및 작성',APPROVER:'승인 담당자 · 검토 및 공개'}[role]
 document.body.classList.toggle('readOnlyFunds',!admin)
 $('ops').hidden=!admin
 for(const id of ['collect','all'])$(id).hidden=role==='APPROVER'
 if(!admin)return
 const error=e=>notify(e.message,'error')
 $('recover').onclick=collect
 $('reloadOps').onclick=()=>reloadOps().catch(error)
 $('filters').onsubmit=e=>{e.preventDefault();auditOps().catch(error)}
 await reloadOps().catch(error)
 if(!demo.active)streamOps()
}