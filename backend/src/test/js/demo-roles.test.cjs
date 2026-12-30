const test = require('node:test')
const assert = require('node:assert/strict')
const vm = require('node:vm')
const fs = require('node:fs')
const path = require('node:path')
const source = fs.readFileSync(path.join(__dirname, '../../main/resources/static/demo.js'), 'utf8')

function tab(){
 const data=new Map()
 const sessionStorage={getItem:key=>data.get(key)??null,setItem:(key,value)=>data.set(key,value)}
 let fetches=0,offline=false
 async function fetch(url){
  assert.equal(url,'/api/market?month=2026-11')
  fetches++
  return {ok:!offline,json:async()=>({
   prices:[{symbol:'SPY'}],
   customers:[{id:1,name:'A'},{id:2,name:'B'}],
   templates:[1,2].map(customerId=>({customerId,month:'2026-11',holdings:[],note:''}))
  })}
 }
 function open(role){
  data.set('invest.role',role)
  return vm.runInNewContext(source+'\ndemo',{
   sessionStorage,fetch,location:{search:''},URLSearchParams,
   document:{getElementById:()=>({value:'2026-11'}),querySelectorAll:()=>[]}
  })
 }
 return {open,count:()=>fetches,disconnect:value=>offline=value}
}

test('writer saves and approver publishes only the saved draft in the same tab', async()=>{
 const t=tab(),writer=t.open('WRITER')
 await writer.ensureMonth()
 const edit={customerId:2,approve:false,note:'검토 요청'}
 const approve={...edit,approve:true}
 await writer.api('reports/review',edit)
 await assert.rejects(writer.api('reports/review',approve))
 await assert.rejects(writer.api('edit',{}))
 assert.throws(()=>writer.operations())
 const approver=t.open('APPROVER')
 await approver.ensureMonth()
 assert.equal(t.count(),1)
 await assert.rejects(approver.api('collect'))
 await assert.rejects(approver.api('reports/generate',{customerId:2}))
 await assert.rejects(approver.api('reports/review',edit))
 await assert.rejects(approver.api('reports/review',{...approve,note:'다른 설명'}))
 await approver.api('reports/review',approve)
 await assert.rejects(approver.api('reports/review',approve))
 const admin=t.open('ADMIN')
 await assert.rejects(admin.api('reports/review',approve),/역할/)
 assert.equal(admin.operations({user:'APPROVER',action:'APPROVE'}).audit.length,1)
 assert.equal(admin.operations({user:'WRITER',action:'EDIT'}).audit.length,1)
 assert.equal(admin.operations().counts['승인 완료'],'2건')
 const other=tab().open('ADMIN')
 await other.ensureMonth()
 assert.equal(other.operations().counts['승인 완료'],'1건')
})

test('failed quote refresh blocks approval until successful recovery',async()=>{
 const t=tab(),writer=t.open('WRITER')
 await writer.ensureMonth()
 t.disconnect(true)
 await assert.rejects(writer.api('collect'))
 const approval={customerId:2,approve:true,note:''}
 await assert.rejects(t.open('APPROVER').api('reports/review',approval),/수집/)
 t.disconnect(false)
 await t.open('WRITER').api('collect')
 await t.open('APPROVER').api('reports/review',approval)
})
