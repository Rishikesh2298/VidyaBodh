import test from 'node:test'
import assert from 'node:assert/strict'
import {learn,retrieve,validateQuiz} from './learning.mjs'
import {createStudyServer} from './server.mjs'
import {provider} from './provider.mjs'
import {randomUUID} from 'node:crypto'

const source='[Page 1] Energy is conserved. [Page 2] Speed equals distance divided by time.'
const topic='Speed', difficulty='Medium'
const formats=['MCQ','Multiple select','True or false','Fill in the blank','Matching','Short answer','Numerical','Assertion and reason','Case study','Application']
const row={topic,difficulty,type:'MCQ',prompt:'Which expression gives speed?',options:['d/t','dt','t/d','d+t'],answers:['d/t'],ref:0,quote:'Speed equals distance',explanation:'Divide distance by time.'}
const quiz={source,task:'quiz',topics:[{title:topic,score:60}],type:'MCQ',count:1,difficulty}
test('all ten format contracts and adaptive planning',async()=>{
  const output=await learn({...quiz,type:'Mixed',count:10,difficulty:'Adaptive'},async(_,ctx)=>{
    if(ctx.rows) return {valid:true}
    assert.deepEqual(ctx.plan.map(p=>p.type).sort(),formats.slice().sort())
    return {rows:ctx.plan.map(p=>{
      const i=formats.indexOf(p.type)
      const q={...row,...p,prompt:'Check the expression ___ number '+i}
      if(i===1) q.answers=['d/t','dt']
      if(i===2) { q.options=['True','False'];q.answers=['False'] }
      if([3,5,6].includes(i)) {q.options=[];q.answers=[i===6?'0.4':'speed']}
      return q
    })}
  })
  assert.equal(output.rows.length,10)
})
test('reject unsupported evidence, duplicate options, hints in blanks and invalid keys',()=>{
  for(const change of [{quote:'invented'}, {answers:['z']},{answers:['d/t','dt']},{options:['a','b','c','c']},{ref:2},
    {type:'Fill in the blank',prompt:'Speed ___',options:[],answers:['Speed']}]) {
    const q={...row,...change}
    assert.throws(()=>validateQuiz([q],[q],{source}))
  }
  assert.throws(()=>validateQuiz([row,row],[row,row],{source}))
})
test('semantic review failure triggers one regeneration',async()=>{
  let calls=0
  await learn(quiz,async(_,ctx)=>ctx.rows?{valid:++calls===2}:{rows:[row]})
  assert.equal(calls,2)
  await assert.rejects(learn(quiz,async()=>({rows:[]})),{status:422})
})
test('web mode rejects missing and fabricated citations',async()=>{
  const data={task:'summary',mode:'Web-Enhanced Summary',web:true,source}
  for(const text of ['missing','wrong [2]','https://example.org [1]']) {
    await assert.rejects(learn(data,async()=>({query:'speed',text}),async()=>[{url:'https://example.edu'}]),{status:422})
  }
  const result=await learn(data,async()=>({query:'speed',text:'Reference [1]'}),async()=>[{url:'https://example.edu'}])
  assert.equal(result.refs[0].url,'https://example.edu')
})
test('retrieval preserves late page labels',()=>{
  assert.match(retrieve('a '.repeat(16000)+'[Page 16] Momentum','momentum'),/\[Page 16\] Momentum/)
})
test('service authorizes and isolates streamed requests, suppresses upstream error bodies',async t=>{
  const token=randomUUID()
  const server=createStudyServer({token,apiKey:randomUUID(),model:'test',fetchUpstream:async(url,init)=>{
    if(init.body.includes('Classify the latest')) return Response.json({candidates:[{content:{parts:[{text:JSON.stringify({educational:true})}]}}]})
    if(!url.includes('streamGenerateContent')) return new Response('private failure',{status:400})
    assert.match(init.body,/history/)
    return new Response('data: '+JSON.stringify({candidates:[{content:{parts:[{text:'hello'}]},finishReason:'STOP'}]})+'\n\n')
  }})
  await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve))
  t.after(()=>server.close())
  const post=(data,key=token)=>fetch('http://127.0.0.1:'+server.address().port+'/v2/learn',
    {method:'POST',body:JSON.stringify(data),headers:{Authorization:'Bearer '+key}})
  assert.equal((await post({},'wrong')).status,401)
  assert.equal((await post({task:'pages',images:['bad']})).status,400)
  const res=await post({task:'chat',question:'Explain speed',stream:true})
  assert.deepEqual((await res.text()).trim().split('\n').map(JSON.parse),[{delta:'hello'},{done:true}])
  assert.doesNotMatch(await (await post({task:'summary',mode:'Quick Revision',source})).text(),/private failure/)
  for(let i=0;i<7;i++) await post({})
  assert.equal((await post({})).status,429)
})
test('search ranks academic results and drops unsafe schemes',async()=>{
  const api=provider({searchKey:randomUUID(),fetchUpstream:async()=>Response.json({web:{results:['javascript:bad','https://example.org','https://example.edu'].map(url=>({url,description:'example',title:'title'}))}})})
  const results=await api.search('test')
  assert.equal(results.length,2)
  assert.equal(results[0].url,'https://example.edu')
})

test('off-topic gate redirects before search and retains academic follow-ups',async()=>{
  const declined=await learn({task:'chat',question:'Do my shopping',web:true},async()=>({educational:false}))
  assert.match(declined.text,/Study Buddy/)
  const chat={task:'chat',question:'Explain it',history:[{role:'user',text:'Momentum'}]}
  const answer=await learn(chat,async(_,data)=>({educational:true,text:data.history[0].text}))
  assert.equal(answer.text,'Momentum')
})
test('keyless research uses article URLs and captions from Wikipedia',async()=>{
  const client=provider({fetchUpstream:async url=>{
    assert.equal(url.host,'en.wikipedia.org')
    return Response.json({query:{pages:[{title:'Speed',fullurl:'https://en.wikipedia.org/wiki/Speed',extract:'Distance per unit time.',index:1}]}})
  }})
  const [result]=await client.search('Speed')
  assert.equal(result.title,'Wikipedia · Speed')
  assert.equal(result.url,'https://en.wikipedia.org/wiki/Speed')
})
