import edge from './index.mjs'

const editors = ['@cf/openai/gpt-oss-20b','@cf/openai/gpt-oss-120b']
const env = {
  SESLE_TOKEN:'a'.repeat(40), ELEVENLABS_KEY:'offline',
  AI:{async run(id,input,options) {
    if (!options.rejectIfBusy) throw Error('Expected immediate execution')
    if (id === '@cf/openai/whisper-large-v3-turbo' && input.audio) return {text:'Whisper'}
    if (id === 'elevenlabs/scribe-v3' && input.file.startsWith('data:audio/wav;base64,'))
      return {state:'Completed',result:{text:'Scribe'}}
    if (editors.includes(id) && input.instructions === 'Compose' && input.input === 'Write a note')
      return {status:'completed',output:[{type:'reasoning',summary:[]},{type:'message',role:'assistant',
        status:'completed',content:[{type:'output_text',text:'draft from '+id}]}]}
    throw Error('Unexpected binding call')
  }}
}
const headers = {Authorization:'Bearer '+env.SESLE_TOKEN}
const base = 'https://gateway.invalid'
const live = () => new Request(base+'/live',{headers:{...headers,Upgrade:'websocket'}})
async function post(path,data,status=200) {
  const req = new Request(base+path,{method:'POST',headers,body:data})
  const body = await req.arrayBuffer()
  req.headers.set('Content-Length',body.byteLength)
  const res = await edge.fetch(new Request(req.url,{method:'POST',headers:req.headers,body}),env)
  if (res.status !== status) throw Error(path+' returned '+res.status)
  if (status !== 200) {
    if (await res.text()) throw Error('Expected empty error')
    return
  }
  return res.json()
}

export default {
  async test() {
    const models = await (await edge.fetch(new Request(base+'/models',{headers}),env)).json()
    if (models.sesle !== 2 || models.data.length !== 3 || models.editor !== editors[0] ||
        JSON.stringify(models.editors) !== JSON.stringify(editors)) throw Error('Wrong manifest')
    for (const [id,text] of [['@cf/openai/whisper-large-v3-turbo','Whisper'],['elevenlabs/scribe-v3','Scribe']]) {
      const form = new FormData()
      form.append('file',new File([new Uint8Array(15677)],'test.wav',{type:'audio/wav'}))
      form.append('model',id)
      if ((await post('/audio/transcriptions',form)).text !== text) throw Error('Wrong model')
    }
    const messages = [{role:'system',content:'Compose'},{role:'user',content:'Write a note'}]
    for (const model of [undefined,...editors]) {
      const draft = await post('/chat/completions',JSON.stringify({messages,model}))
      if (draft.choices[0].message.content !== 'draft from '+(model ?? editors[0]) ||
          draft.choices[0].finish_reason !== 'stop') throw Error('Wrong draft')
    }
    await post('/chat/completions',JSON.stringify({messages,model:'unknown'}),400)
    const redirect = await edge.fetch(live(),{...env,ELEVENLABS_KEY:'redirect'})
    if (redirect.status !== 502 || redirect.headers.has('Location') || await redirect.text()) throw Error('Unsafe redirect')
    const result = await edge.fetch(live(),env)
    if (result.status !== 101) throw Error('Upgrade failed')
    const ws = result.webSocket
    await new Promise((resolve,reject)=>{
      let echoed = false
      ws.addEventListener('message',e=>{ echoed = e.data === 'ok'; ws.close(1000,'done') })
      ws.addEventListener('close',()=>echoed ? resolve() : reject(Error('No echo')))
      ws.addEventListener('error',reject)
      ws.accept()
      ws.send('hello')
    })
  }
}
