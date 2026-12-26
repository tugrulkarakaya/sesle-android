// Single-owner gateway. The client can choose a model, never an upstream address.
const groq = 'https://api.groq.com/openai/v1/'
const turbo = '@cf/openai/whisper-large-v3-turbo'
const scribe = 'elevenlabs/scribe-v3'
const languages = new Set(['en', 'tr', 'es', 'de', 'fr', 'pt', 'it', 'nl', 'ar', 'ru', 'hi', 'ja', 'ko', 'zh',
  'pl', 'sv', 'no', 'da', 'fi', 'el', 'cs', 'hu', 'ro', 'uk', 'bg', 'hr', 'sr', 'sk', 'ca', 'he', 'id', 'ms', 'vi', 'th', 'ta', 'ur'])
const supported = ['whisper-large-v3', 'whisper-large-v3-turbo', turbo, scribe]
const maxWavBytes = 44 + 300 * 16000 * 2
const maxMultipartBytes = maxWavBytes + 8192
const error = status => new Response(null, {status})
const json = obj => Response.json(obj, {headers: {'Cache-Control':'no-store'}})

function base64(bytes) {
  if (typeof bytes.toBase64 === 'function') return bytes.toBase64()
  let result = ''
  // Slice on multiples of 3 so there is padding only at the end.
  for (let i=0; i<bytes.length; i+=12288)
    result += btoa(String.fromCharCode(...bytes.subarray(i, i+12288)))
  return result
}

async function callGroq(env, route, body, send) {
  if (!env.GROQ_KEY) return error(503)
  const headers = {Authorization: 'Bearer '+env.GROQ_KEY}
  if (typeof body === 'string') headers['Content-Type'] = 'application/json'
  // Workers at our compatibility date support manual redirects. Never forward keys to a new URL.
  const response = await send(groq + route, {method:'POST', headers, body, redirect:'manual'})
  if (!response.ok) return error(response.status >= 400 ? response.status : 502)
  return json(await response.json())
}

export async function handle(req, env, send = fetch) {
  if (!env.SESLE_TOKEN || env.SESLE_TOKEN.length < 32 ||
      req.headers.get('Authorization') !== 'Bearer '+env.SESLE_TOKEN) return error(401)
  const url = new URL(req.url)
  if (req.method === 'GET' && url.pathname === '/models')
    return json({data: supported.map(id=>({id})), sesle:1})
  if (req.method === 'GET' && url.pathname === '/live') {
    if (req.headers.get('Upgrade')?.toLowerCase() !== 'websocket') return error(426)
    if (!env.ELEVENLABS_KEY) return error(503)
    const upstream = new URL('https://api.elevenlabs.io/v1/speech-to-text/realtime')
    upstream.search = new URLSearchParams({model_id:'scribe_v3_live', audio_format:'pcm_16000',
      commit_strategy:'manual', include_timestamps:'false'})
    const language = url.searchParams.get('language')
    if (language !== null && !languages.has(language)) return error(400)
    if (language) upstream.searchParams.set('language_code',language)
    else upstream.searchParams.set('multilang_mode','true')
    const response = await send(upstream.toString(), {headers:{
      Upgrade:'websocket', 'xi-api-key':env.ELEVENLABS_KEY
    },redirect:'manual'})
    // Return the WebSocket upgrade directly; no transcript buffering in the Worker.
    return response.status === 101 ? response : error(response.status >= 400 ? response.status : 502)
  }
  if (req.method !== 'POST') return error(404)
  const size = Number(req.headers.get('Content-Length'))
  if (!Number.isSafeInteger(size) || size <= 0 || size > maxMultipartBytes) return error(413)
  if (url.pathname === '/chat/completions') {
    if (size > 131072) return error(413)
    const {messages} = await req.json()
    if (!Array.isArray(messages) || messages.length !== 2 ||
        messages.some(m => typeof m?.content !== 'string' || m.content.length > 32768)) return error(400)
    return callGroq(env, 'chat/completions', JSON.stringify({
      messages:messages.map((m,i)=>({role:i?'user':'system',content:m.content})),
      model:'openai/gpt-oss-20b', reasoning_effort:'low', include_reasoning:false,
      max_completion_tokens:messages[1].content.length <= 1200 ? 2048 : messages[1].content.length <= 2400 ? 4096 : 8192, temperature:0.1
    }),send)
  }
  if (url.pathname !== '/audio/transcriptions') return error(404)
  const form = await req.formData()
  const file = form.get('file'), model = form.get('model'), language = form.get('language')
  if (language !== null && !languages.has(language)) return error(400)
  if (!supported.includes(model) || !(file instanceof File) || file.size < 44 ||
      file.type !== 'audio/wav') return error(400)
  if (file.size > maxWavBytes) return error(413)
  if (model === turbo || model === scribe) {
    const audio = base64(new Uint8Array(await file.arrayBuffer()))
    const input = model === turbo
      ? {audio, task:'transcribe', ...(language ? {language} : {})}
      : {file:'data:audio/wav;base64,' + audio, tag_audio_events:false, diarize:false,
         timestamps_granularity:'none', ...(language ? {language_code:language} : {})}
    const out = await env.AI.run(model, input)
    const text = out?.text ?? out?.result?.text
    return typeof text === 'string' ? json({text}) : error(502)
  }
  const body = new FormData()
  body.set('model',model)
  body.set('file',file,'ses.wav')
  body.set('temperature','0')
  if (language) body.set('language',language)
  return callGroq(env,'audio/transcriptions',body,send)
}

export default {
  async fetch(request, env) {
    try { return await handle(request,env) }
    catch { return error(502) }
  }
}
