import test from 'node:test'
import assert from 'node:assert/strict'
import {handle} from './index.mjs'
const env={SESLE_TOKEN:'a'.repeat(40),GROQ_KEY:'private',ELEVENLABS_KEY:'private2'}
const headers={Authorization:'Bearer '+env.SESLE_TOKEN}
const base='https://example.org'
function upload(model, language, bytes=15677){
  const body=new FormData()
  body.set('file',new Blob([new Uint8Array(bytes)],{type:'audio/wav'}),'a.wav')
  body.set('model',model)
  if(language) body.set('language',language)
  return new Request(base+'/audio/transcriptions',{method:'POST',body,headers:{...headers,'Content-Length':String(bytes+500)}})
}
test('denies unauthorized requests and unknown models',async()=>{
 assert.equal((await handle(new Request(base+'/models'),env)).status,401)
 assert.equal((await handle(upload('other'),env)).status,400)
})
test('WebSocket upgrade uses only the ElevenLabs credential and fixed endpoint',async()=>{
 const res=await handle(new Request(base+'/live',{headers:{...headers,Upgrade:'websocket'}}),env,async(url,options)=>{
  assert.equal(new URL(url).hostname,'api.elevenlabs.io')
  assert.equal(new URL(url).searchParams.get('model_id'),'scribe_v3_live')
  assert.equal(new URL(url).searchParams.get('multilang_mode'),'true')
  assert.deepEqual(options.headers,{Upgrade:'websocket','xi-api-key':'private2'})
  return {status:101}
 })
 assert.equal(res.status,101)
})
test('Live, transcription and editing reject upstream redirects without following or relaying them',async()=>{
 const body=JSON.stringify({messages:[{content:'Compose'},{content:'Write a note'}]})
 const chat=()=>new Request(base+'/chat/completions',{method:'POST',body,headers:{...headers,
   'Content-Length':String(Buffer.byteLength(body)),'Content-Type':'application/json'}})
 const live=()=>new Request(base+'/live',{headers:{...headers,Upgrade:'websocket'}})
 for(const makeRequest of [live,()=>upload('whisper-large-v3'),chat]){
  for(const status of [301,302,303,307,308]){
   let calls=0
   const res=await handle(makeRequest(),env,async(url,opts)=>{
    calls++
    assert.equal(opts.redirect,'manual')
    assert.equal(new URL(url).hostname,makeRequest===live?'api.elevenlabs.io':'api.groq.com')
    return new Response('private',{status,headers:{Location:'https://redirect.invalid/'}})
   })
   assert.equal(calls,1)
   assert.equal(res.status,502)
   assert.equal(res.headers.get('Location'),null)
   assert.equal(await res.text(),'')
  }
 }
})
test('30 independent requests stay separate, no queue or batch submission',async()=>{
 const requests=Array.from({length:30},(_,n)=>handle(upload(n%2?'whisper-large-v3':'whisper-large-v3-turbo'),env,async (url,opts)=>{
  assert.equal(url,'https://api.groq.com/openai/v1/audio/transcriptions')
  assert.equal(opts.body.get('model'),n%2?'whisper-large-v3':'whisper-large-v3-turbo')
  assert.equal(opts.headers.Authorization,'Bearer private')
  return Response.json({text:String(n)})
 }))
 for(const [i,res] of (await Promise.all(requests)).entries()) assert.equal((await res.json()).text,String(i))
})
test('Cloudflare models receive audio in their native formats',async()=>{
 for(const model of ['@cf/openai/whisper-large-v3-turbo','elevenlabs/scribe-v3']){
  const AI={run:async(id,input)=>{
    assert.equal(id,model)
    const b64=id.startsWith('@')?input.audio:input.file.split(',')[1]
    assert.equal(Buffer.from(b64,'base64').length,15677)
    return {text:'sample'}
  }}
  assert.equal((await (await handle(upload(model),{...env,AI})).json()).text,'sample')
 }
})
test('Turkish Live forces one language and skips mixed mode',async()=>{
 await handle(new Request(base+'/live?language=tr',{headers:{...headers,Upgrade:'websocket'}}),env,async url=>{
  const params = new URL(url).searchParams
  assert.equal(params.get('language_code'),'tr')
  assert.equal(params.has('multilang_mode'),false)
  return {status:101}
 })
})
test('language hints reach Groq, Workers AI, Scribe and Live',async()=>{
 for (const lang of ['en','tr','es','de','fr','pt','it','nl','ar','ru','hi','ja','ko','zh',
  'pl', 'sv', 'no', 'da', 'fi', 'el', 'cs', 'hu', 'ro', 'uk', 'bg', 'hr', 'sr', 'sk', 'ca', 'he', 'id', 'ms', 'vi', 'th', 'ta', 'ur']) {
  const AI={run: async (id,body)=>{
    assert.equal(id.startsWith('@cf') ? body.language : body.language_code,lang)
    return {text:'ok'}
  }}
  for (const id of ['@cf/openai/whisper-large-v3-turbo','elevenlabs/scribe-v3'])
    assert.equal((await handle(upload(id,lang),{...env,AI})).status,200)
  await handle(upload('whisper-large-v3',lang),env,async (url,opts)=>{
    assert.equal(opts.body.get('language'),lang)
    return Response.json({text:'ok'})
  })
  const req=new Request(base+'/live?language='+lang,{headers:{...headers,Upgrade:'websocket'}})
  const res=await handle(req,env,async url=>{
    assert.equal(new URL(url).searchParams.get('language_code'),lang)
    return {status:101}
  })
  assert.equal(res.status,101)
 }
 assert.equal((await handle(upload('whisper-large-v3','invalid'),env)).status,400)
})
test('five minute WAV accepted and larger recordings rejected before forwarding',async()=>{
 const limit=44+300*16000*2
 const res=await handle(upload('whisper-large-v3','tr',limit),env,async (_,opts)=>{
   assert.equal(opts.body.get('file').size,limit)
   return Response.json({text:'okay'})
 })
 assert.equal(res.status,200)
 const reject=()=>assert.fail('oversize requests must stay local')
 assert.equal((await handle(upload('whisper-large-v3','tr',limit+2),env,reject)).status,413)
 assert.equal((await handle(upload('@cf/openai/whisper-large-v3-turbo','tr',limit+10000),env,reject)).status,413)
})
test('editing budgets are bounded and follow transcript length',async()=>{
 for(const [count,budget] of [[35,2048],[1600,4096],[22000,8192],[32769,null]]){
  const body=JSON.stringify({messages:[{content:'cleanup'},{content:'あ'.repeat(count)}]})
  const req=new Request(base+'/chat/completions',{method:'POST',headers:{...headers,
    'Content-Length':String(Buffer.byteLength(body)), 'Content-Type':'application/json'},body})
  const res=await handle(req,env,async(_,opts)=>{
    assert.equal(JSON.parse(opts.body).max_completion_tokens,budget)
    return Response.json({})
  })
  assert.equal(res.status,budget ? 200 : 400)
 }
})
