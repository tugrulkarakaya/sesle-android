import test from 'node:test'
import assert from 'node:assert/strict'
import {handle} from './index.mjs'

const whisper='@cf/openai/whisper-large-v3-turbo'
const scribe='elevenlabs/scribe-v3'
const editor='@cf/openai/gpt-oss-20b'
const large='@cf/openai/gpt-oss-120b'
const env={SESLE_TOKEN:'a'.repeat(40),ELEVENLABS_KEY:'live-test',AI:{run:async()=>assert.fail('Unexpected inference')}}
const headers={Authorization:'Bearer '+env.SESLE_TOKEN}
const base='https://example.invalid'
const models=()=>new Request(base+'/models',{headers})
const live=(lang)=>new Request(base+'/live'+(lang?'?language='+lang:''),{headers:{...headers,Upgrade:'websocket'}})
function upload(model, language, bytes=15677, value=0){
  const body=new FormData()
  body.set('file',new Blob([new Uint8Array(bytes).fill(value)],{type:'audio/wav'}),'a.wav')
  body.set('model',model)
  if(language) body.set('language',language)
  return new Request(base+'/audio/transcriptions',{method:'POST',body,headers:{...headers,'Content-Length':String(bytes+500)}})
}
function chat(text='Write a note',overrides={}){
  const body=JSON.stringify({messages:[{role:'system',content:'Compose'},{role:'user',content:text}],...overrides})
  return new Request(base+'/chat/completions',{method:'POST',body,headers:{...headers,
    'Content-Length':String(Buffer.byteLength(body)),'Content-Type':'application/json'}})
}
const message=(text='Draft')=>({type:'message',role:'assistant',status:'completed',content:[{type:'output_text',text}]})
const final={status:'completed',output:[message()]}
function fixture(response){
  const calls=[]
  const AI={run:async(...args)=>{calls.push(args); return response}}
  return {calls,request:req=>handle(req,{...env,AI})}
}
async function empty(res,status){
  assert.equal(res.status,status)
  assert.equal(res.headers.get('Cache-Control'),'no-store')
  assert.equal(res.headers.get('Location'),null)
  assert.equal(await res.text(),'')
}

test('v2 advertises both editors and keeps the original default without running inference',async()=>{
  await empty(await handle(new Request(base+'/models'),env),401)
  await empty(await handle(models(),{...env,SESLE_TOKEN:'short'}),401)
  for(const req of [models(),chat(),upload(whisper),live()]) await empty(await handle(req,{...env,AI:undefined}),503)
  for(const enabled of [false,true]){
    const {calls,request}=fixture(null)
    const data=(enabled?[whisper,scribe,'scribe_v3_live']:[whisper,scribe]).map(id=>({id}))
    const res=enabled?await request(models()):await handle(models(),{...env,ELEVENLABS_KEY:''})
    assert.deepEqual(await res.json(),{sesle:2,editor,editors:[editor,large],data})
    assert.equal(calls.length,0)
  }
})
test('unsupported routes and old speech model IDs never call inference',async()=>{
  const {calls,request}=fixture(null)
  for(const id of ['other','whisper-large-v3','whisper-large-v3-turbo','scribe_v3_live',editor,large])
    await empty(await request(upload(id)),400)
  await empty(await request(new Request(base+'/other',{headers})),404)
  await empty(await request(upload(whisper,'invalid')),400)
  await empty(await request(live('invalid')),400)
  assert.equal(calls.length,0)
})
test('Live uses only the dedicated credential, fixed host and manual redirects',async()=>{
  await empty(await handle(live(),{...env,ELEVENLABS_KEY:''}),503)
  await empty(await handle(new Request(base+'/live',{headers}),env),426)
  for(const status of [101,301,302,303,307,308,403]){
    const calls=[]
    const result=await handle(live(),env,async(url,opts)=>{
      calls.push([new URL(url),opts])
      return status===101?{status}:new Response('private',{status,headers:{Location:'https://redirect.invalid/'}})
    })
    assert.equal(calls.length,1)
    const [[url,opts]]=calls
    assert.equal(url.origin+url.pathname,'https://api.elevenlabs.io/v1/speech-to-text/realtime')
    assert.equal(url.searchParams.get('model_id'),'scribe_v3_live')
    assert.equal(url.searchParams.get('multilang_mode'),'true')
    assert.deepEqual(opts,{headers:{Upgrade:'websocket','xi-api-key':'live-test'},redirect:'manual'})
    if(status===101) assert.equal(result.status,101)
    else await empty(result,status===403?403:502)
  }
})
test('30 concurrent uploads stay separate and return only the corresponding transcript',async()=>{
  const AI={run:async(id,input)=>{
    const bytes=Buffer.from(id===whisper?input.audio:input.file.split(',')[1],'base64')
    return {text:String(bytes[0]),segments:['sensitive']}
  }}
  const requests=Array.from({length:30},(_,n)=>handle(upload(n%2?whisper:scribe,null,15677,n),{...env,AI}))
  for(const [i,res] of (await Promise.all(requests)).entries()) assert.deepEqual(await res.json(),{text:String(i)})
})
test('both audio bindings accept native formats and final result envelopes, including silence',async()=>{
  const data=Buffer.alloc(15677).toString('base64')
  for(const [id,input,output] of [
    [whisper,{audio:data,task:'transcribe'},{text:'sample'}],
    [scribe,{file:'data:audio/wav;base64,'+data,tag_audio_events:false,diarize:false,timestamps_granularity:'none'},
      {state:'Completed',result:{text:'sample'}}]
  ]){
    const {calls,request}=fixture(output)
    assert.deepEqual(await (await request(upload(id))).json(),{text:'sample'})
    assert.deepEqual(calls,[[id,input,{rejectIfBusy:true}]])
  }
  assert.deepEqual(await (await fixture({text:''}).request(upload(whisper))).json(),{text:''})
  for(const value of [{state:'Pending',result:{text:'partial'}},{success:false,text:'partial'},{text:1},null])
    await empty(await fixture(value).request(upload(scribe)),502)
})
test('all 36 manual hints reach Whisper, Scribe and Live',async()=>{
  for(const lang of ['en','tr','es','de','fr','pt','it','nl','ar','ru','hi','ja','ko','zh',
    'pl','sv','no','da','fi','el','cs','hu','ro','uk','bg','hr','sr','sk','ca','he','id','ms','vi','th','ta','ur']){
    const {calls,request}=fixture({text:'ok'})
    for(const id of [whisper,scribe]) assert.equal((await request(upload(id,lang))).status,200)
    assert.equal(calls[0][1].language,lang)
    assert.equal(calls[1][1].language_code,lang)
    let params
    assert.equal((await handle(live(lang),env,async url=>{params=new URL(url).searchParams;return {status:101}})).status,101)
    assert.equal(params.get('language_code'),lang)
    assert.equal(params.has('multilang_mode'),false)
  }
})
test('five minutes of PCM WAV fit, oversized requests are rejected before inference',async()=>{
  const limit=44+300*16000*2
  const {calls,request}=fixture({text:'ok'})
  assert.equal((await request(upload(whisper,'tr',limit))).status,200)
  assert.equal(Buffer.from(calls[0][1].audio,'base64').length,limit)
  await empty(await request(upload(whisper,'tr',limit+2)),413)
  await empty(await request(upload(scribe,null,limit+10000)),413)
  assert.equal(calls.length,1)
})
test('both editor IDs route independently and omitted model defaults to 20B',async()=>{
  const {calls,request}=fixture(final)
  for(const model of [large,undefined,editor,large]){
    const res=await request(chat('Draft',{model}))
    assert.equal(res.status,200)
    assert.equal((await res.json()).choices[0].message.content,'Draft')
  }
  assert.deepEqual(calls.map(call=>call[0]),[large,editor,editor,large])
})
test('unknown or malformed editor IDs are rejected before calling the binding',async()=>{
  const {calls,request}=fixture(final)
  for(const model of [null,false,0,'',' '+editor,'openai/gpt-oss-120b','custom',[editor],{id:large},whisper,scribe])
    await empty(await request(chat('Draft',{model})),400)
  assert.equal(calls.length,0)
})
test('Responses accepts no tools and bounds output for both editors, even with custom client options',async()=>{
  for(const [count,budget] of [[35,2048],[1600,4096],[22000,8192],[32768,8192]]){
    const {calls,request}=fixture(final)
    const input='あ'.repeat(count)
    const model=count>2000 ? large : editor
    const res=await request(chat(input,{model,tools:[{}],stream:true,max_output_tokens:999999}))
    assert.deepEqual(calls,[[model,{instructions:'Compose',input,stream:false,reasoning:{effort:'low'},
      max_output_tokens:budget,temperature:0.1},{rejectIfBusy:true}]])
    assert.deepEqual(await res.json(),{choices:[{message:{role:'assistant',content:'Draft'},finish_reason:'stop'}]})
  }
  const {calls,request}=fixture(null)
  for(const req of [chat(' '),chat('a'.repeat(32769)),chat('',{messages:[]}),chat('',{messages:[{},{}]})])
    await empty(await request(req),400)
  await empty(await request(chat('a'.repeat(131072))),413)
  assert.equal(calls.length,0)
})
test('only the completed assistant text reaches the client, with JSON drafts and line breaks intact',async()=>{
  const text='{"drafts":[{"language":"en","text":"Good morning!"}]}'
  const parts=[text.slice(0,10),text.slice(10)].map(text=>({type:'output_text',text}))
  const output=[{type:'reasoning',summary:[{text:'private'}]},{...message(),content:parts}]
  for(const value of [{status:'completed',output,output_text:'ignore'}, {state:'Completed',result:{output}},
    {status:'completed',output_text:text},{status:'completed',output:[message('Summary\n- Action')]}]){
    const res=await fixture(value).request(chat())
    const expected=value.output?.[0].type==='message'?'Summary\n- Action':text
    assert.deepEqual(await res.json(),{choices:[{message:{role:'assistant',content:expected},finish_reason:'stop'}]})
  }
})
test('partial, refused, malformed or non-text Responses never leak or appear successful',async()=>{
  for(const value of [null,{},{...final,status:'incomplete'},{...final,status:'queued'},{...final,error:{message:'private'}},
    {...final,incomplete_details:{reason:'max_output_tokens'}},{state:'Pending',result:final},
    {output:[{type:'reasoning',status:'incomplete'},message()]},{output:[{type:'reasoning',text:'private'}]},{output:[message(),message()]},
    {output:[{...message(),role:'user'}]},{output:[{...message(),status:'incomplete'}]},
    {output:[message(),{type:'function_call'}]},{output:[{...message(),content:[{type:'refusal'}]}]},
    {output:[message('<think>private</think>')]},{output:[message('<|channel|>analysis')]},
    {output:[message('  ')]},{output:[message('a'.repeat(32769))]},{output_text:'missing completion status'}])
    await empty(await fixture(value).request(chat()),502)
})
test('binding exceptions expose only safe status codes',async()=>{
  for(const [failure,status] of [[{code:3040},429],[{code:3036},429],[{httpStatusCode:403},403],[{status:503},503],[{},502]]){
    const AI={run:async()=>{throw Object.assign(new Error('sensitive upstream details'),failure)}}
    for(const req of [chat(),upload(whisper)]) await empty(await handle(req,{...env,AI}),status)
  }
})
