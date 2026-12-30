const funds=(()=>{
 const el=id=>document.getElementById(id)
 const groups=['주식','채권','원자재','부동산','현금성']
 let items=[],editing=null,version=0
 for(const g of groups){
  el('category').add(new Option(g,g))
  el('group').add(new Option(g,g))
 }
 async function fetchCatalog(){
  const r=await fetch('/api/etfs',{cache:'no-store'})
  if(!r.ok)throw Error('종목 목록을 읽지 못했습니다.')
  return r.json()
 }
 async function post(path,body,auth=false){
  const headers={'Content-Type':'application/json'}
  if(auth)headers['X-Report-Key']=token
  const r=await fetch(path,{method:'POST',headers,body:JSON.stringify(body)})
  if(!r.ok)throw Error(({401:'다시 로그인하세요.',403:'관리자 권한이 필요합니다.',409:'중복 티커 또는 이미 변경된 종목입니다.',422:'미국 달러 표시 ETF인지 확인하세요. SPY는 주식으로 유지해야 합니다.'})[r.status]||'시세 또는 종목 정보를 확인하지 못했습니다.')
  return r.json()
 }
 function render(list,m){
  items=list
  const active=list.filter(i=>i.active)
  const selectedFunds=active.filter(i=>i.firstMonth<=m)
  el('count').textContent='수집 대상 '+selectedFunds.length+' / 등록 '+list.length
  const skipped=active.filter(i=>i.firstMonth>m).map(i=>i.symbol)
  el('scope').textContent=(demo.active?'이 탭의 체험에만 반영됩니다.':'관리자 변경은 DB에 저장됩니다.')+
   ' 변경하면 선택 월의 시세를 다시 수집합니다.'+(skipped.length?' 상장 이력 부족으로 제외 · '+skipped.join(', '):'')
  listFunds()
 }
 function listFunds(){
  const box=el('funds')
  box.replaceChildren()
  const q=el('search').value.trim().toUpperCase()
  for(const e of items){
   if(el('group').value&&el('group').value!==e.category)continue
   if(!(e.symbol+' '+e.name).toUpperCase().includes(q))continue
   const row=add(box,'div','')
   const label=add(row,'div','')
   add(label,'b',e.symbol+'　'+e.name)
   add(label,'small',e.category+' · '+(!e.active?'비활성':e.firstMonth>selected?e.firstMonth+'부터 사용':'수집 대상'))
   const edit=add(row,'button','수정')
   edit.className='alt'
   edit.onclick=()=>editor(e)
   if(e.symbol!=='SPY'){
    const toggle=add(row,'button',e.active?'비활성화':'활성화')
    toggle.className=e.active?'alt':''
    toggle.onclick=()=>save({...e,active:!e.active},false).catch(err=>notify(err.message,'error'))
   }
  }
  if(!box.childElementCount)box.textContent='검색 결과가 없습니다.'
 }
 function editor(e){
  editing=e
  el('editTitle').textContent=e?'ETF 수정':'ETF 추가'
  el('ticker').value=e?.symbol||''
  el('ticker').readOnly=!!e
  el('fundName').value=e?.name||''
  el('category').value=e?.category||groups[0]
  el('category').disabled=e?.symbol==='SPY'
  el('editError').textContent=''
  el('editor').showModal()
 }
 async function save(e,create){
  const change={symbol:e.symbol.trim().toUpperCase(),name:e.name.trim(),category:e.category,active:e.active,create}
  if(!change.name)throw Error('표시 이름을 입력하세요.')
  if(create&&items.some(i=>i.symbol===change.symbol))throw Error('이미 등록된 티커입니다.')
  const controls=[...document.querySelectorAll('button:enabled,#month:enabled')]
  controls.forEach(c=>c.disabled=true)
  let updated
  try{
   el('editError').textContent='종목 확인 중…'
   updated=demo.active?await demo.api('edit',change):await post('/api/admin/etfs',change,true)
  }finally{controls.forEach(c=>c.disabled=false)}
  if(el('editor').open)el('editor').close()
  el('search').value=''
  el('group').value=''
  render(updated,selected)
  clearAnalysis()
  await collect()
  if(el('collection').dataset.kind==='success')notify(change.symbol+' 변경 및 시세 수집 완료')
 }
 el('search').oninput=listFunds
 el('group').onchange=listFunds
 el('newFund').onclick=()=>editor(null)
 el('cancelEdit').onclick=()=>el('editor').close()
 el('editForm').onsubmit=event=>{
  event.preventDefault()
  save({symbol:el('ticker').value,name:el('fundName').value,category:el('category').value,
        active:editing?.active??true},!editing).catch(err=>el('editError').textContent=err.message)
 }
 function profile(box,p){
  const bar=add(box,'div','')
  bar.className='weights'
  for(const [i,g] of groups.entries()){
   const part=add(bar,'span','')
   part.style.width=p.targets[g]+'%'
   part.title=g+' '+p.targets[g]+'%'
  }
  add(box,'small','목표 비중　'+groups.map(g=>g+' '+p.targets[g]+'%').join(' · '))
 }
 function clearAnalysis(){
  version++
  el('analysisStatus').textContent=''
  el('results').hidden=true
 }
 function tab(corr){
  el('correlation').hidden=!corr
  el('persistence').hidden=corr
  el('corr').className=corr?'':'alt'
  el('persist').className=corr?'alt':''
 }
 el('corr').onclick=()=>tab(true)
 el('persist').onclick=()=>tab(false)
 function table(parent,cols){
  const wrap=add(parent,'div','')
  wrap.className='scrollTable'
  const t=add(wrap,'table','')
  const row=add(t,'tr','')
  for(const name of cols)add(row,'th',name)
  return t
 }
 function show(data){
  const {rows,start,end}=data
  const status=el('analysisStatus')
  const missing=data.missing||[]
  status.replaceChildren()
  if(data.error){
   add(status,'strong','공통 일수익률이 2개 미만이라 분석을 중단했습니다.')
  }else{
   add(status,'strong','공통 기준일　'+end+'　·　'+rows.length+'개 ETF')
   add(status,'span','분석 기간　'+start+' ~ '+end+'　·　공통 일수익률 '+data.n.toLocaleString('ko-KR')+'개')
   add(status,'span','수정주가 결측 '+missing.length+'일　·　전체 종목에서 제외한 일수익률 '+data.excluded+'개')
  }
  if(missing.length){
   const list=add(status,'details','')
   add(list,'summary','결측 날짜와 종목 보기')
   for(const item of missing)add(list,'div',item.date+'　'+item.symbols.join(', '))
  }
  if(data.error)return
  const a=el('correlation'),b=el('persistence')
  a.replaceChildren()
  b.replaceChildren()
  add(a,'p','모든 종목의 전일·당일 수정주가가 있는 거래일만 사용합니다. σ는 일별 수익률의 표본 표준편차입니다. 연환산은 √252를 곱합니다. 상관계수가 +1에 가까울수록 함께, −1에 가까울수록 반대로 움직였습니다.')
  const detail=add(a,'p','색상 칸을 선택하면 두 종목의 상관계수와 공통 표본 수가 표시됩니다.')
  detail.className='pairDetail'
  const matrix=table(a,['ETF','일 σ','연 σ',...rows.map(r=>r.symbol)])
  for(const r of rows){
   const tr=add(matrix,'tr','')
   add(tr,'th',r.symbol)
   for(const value of [r.daily,r.annual])add(tr,'td',value==null?'—':value+'%').title=r.n+'개 수익률'
   r.pairs.forEach((pair,i)=>{
    const cell=add(tr,'td','')
    const v=pair.r
    if(v==null){cell.textContent='—';return}
    const button=add(cell,'button',v.toFixed(2))
    button.style.background=(v<0?'rgba(30,115,204,':'rgba(255,110,32,')+(0.04+Math.abs(v)*.55)+')'
    button.title=r.symbol+' × '+rows[i].symbol+'　'+v.toFixed(3)+' · 공통 일수익률 '+pair.n+'개'
    button.setAttribute('aria-label',button.title)
    button.onclick=()=>detail.textContent=button.title
   })
  }
  add(b,'p','직전 기간 수익률이 양수였던 경우 중 다음 달에도 상승한 비율입니다. 괄호는 상승 횟수 / 조건을 충족한 횟수입니다. 진행 중인 월은 제외합니다.')
  const rates=table(b,['ETF','1개월','3개월','6개월','12개월'])
  for(const r of rows){
   const tr=add(rates,'tr','')
   add(tr,'th',r.symbol)
   for(const k of [1,3,6,12]){
    const v=r.periods[k]
    add(tr,'td',v.samples?v.rate+'% ('+v.wins+'/'+v.samples+')':'표본 없음')
   }
  }
  add(b,'small','겹치는 관측 기간이 포함됩니다. 과거 빈도이며 미래 수익을 보장하지 않습니다.')
  el('results').hidden=false
  tab(true)
 }
 el('analyze').onclick=async()=>{
  clearAnalysis()
  const current=version
  el('analyze').disabled=true
  el('analysisStatus').textContent='일별 수정주가를 수집하고 수익률을 계산하고 있습니다…'
  try{
   const data=await post('/api/market/analysis?month='+selected,items)
   if(current===version)show(data)
  }catch(e){if(current===version)el('analysisStatus').textContent='분석 데이터 조회 실패 · 잠시 후 다시 시도하세요.'}
  finally{el('analyze').disabled=false}
 }
 return {render,profile,fetchCatalog,post,clearAnalysis}
})()
