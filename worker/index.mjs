// Single-owner gateway. Clients choose from these model IDs, never an upstream host.
const whisper = '@cf/openai/whisper-large-v3-turbo'
const scribe = 'elevenlabs/scribe-v3'
const live = 'scribe_v3_live'
const editor = '@cf/openai/gpt-oss-20b'
const editors = [editor, '@cf/openai/gpt-oss-120b']
const languages = new Set(['en', 'tr', 'es', 'de', 'fr', 'pt', 'it', 'nl', 'ar', 'ru', 'hi', 'ja', 'ko', 'zh',
  'pl', 'sv', 'no', 'da', 'fi', 'el', 'cs', 'hu', 'ro', 'uk', 'bg', 'hr', 'sr', 'sk', 'ca', 'he', 'id', 'ms', 'vi', 'th', 'ta', 'ur'])
const maxWavBytes = 44 + 300 * 16000 * 2
const maxMultipartBytes = maxWavBytes + 8192
const maxChatBytes = 131072
const maxMessage = 32768
const noStore = {'Cache-Control':'no-store'}
const error = status => new Response(null, {status, headers:noStore})
const json = obj => Response.json(obj, {headers:noStore})

function base64(bytes) {
  if (typeof bytes.toBase64 === 'function') return bytes.toBase64()
  let result = ''
  // Slice on multiples of 3 so there is padding only at the end.
  for (let i=0; i<bytes.length; i+=12288)
    result += btoa(String.fromCharCode(...bytes.subarray(i, i+12288)))
  return result
}

// Accept final results only, including the envelope used by third-party models.
function complete(value) {
  return value && typeof value === 'object' && !Array.isArray(value) && !value.error &&
    (value.errors == null || (Array.isArray(value.errors) && !value.errors.length)) &&
    value.success !== false && value.incomplete_details == null &&
    (value.state === undefined || value.state === 'Completed') &&
    (value.status === undefined || value.status === 'completed')
}

async function infer(ai, model, input) {
  // Await this request directly. No queueRequest, background jobs, automatic retries or tools.
  const response = await ai.run(model, input, {rejectIfBusy:true})
  if (!complete(response)) return null
  const value = response.result ?? response
  return complete(value) ? value : null
}

function finalText(response) {
  if (!response) return null
  let text
  if (response.output !== undefined) {
    if (!Array.isArray(response.output) || !response.output.every(complete)) return null
    // A reasoning item may contain sensitive analysis even when its type is text.
    const messages = response.output.filter(item => item?.type !== 'reasoning')
    const message = messages[0]
    if (messages.length !== 1 || message?.type !== 'message' || message.role !== 'assistant' ||
        message.status !== 'completed' || !Array.isArray(message.content) ||
        message.content.some(part => part?.type !== 'output_text' || typeof part.text !== 'string')) return null
    text = message.content.map(part => part.text).join('')
  } else if (response.status === 'completed') {
    // Some Responses clients expose only the aggregated final text.
    text = response.output_text
  }
  if (typeof text !== 'string' || !text.trim() || text.length > maxMessage ||
      /<\/?(?:think|thinking|analysis|reasoning)\b|<\|(?:channel|start|end|message|return|constrain|call)\|>/i.test(text)) return null
  return text.trim()
}

async function write(req, ai) {
  let body
  try { body = await req.json() } catch { return error(400) }
  // The original v2 protocol allowed the client to omit its editor.
  const model = body?.model === undefined ? editor : body.model
  if (!editors.includes(model)) return error(400)
  const messages = body?.messages
  if (!Array.isArray(messages) || messages.length !== 2 ||
      messages.some(m => typeof m?.content !== 'string' || !m.content.trim() ||
        m.content.length > maxMessage)) return error(400)
  // Project the two positional messages into Responses. Ignore client generation options.
  const input = messages[1].content
  const response = await infer(ai, model, {
    instructions:messages[0].content, input, stream:false, reasoning:{effort:'low'},
    max_output_tokens:input.length <= 1200 ? 2048 : input.length <= 2400 ? 4096 : 8192,
    temperature:0.1
  })
  const content = finalText(response)
  if (!content) return error(502)
  return json({choices:[{message:{role:'assistant',content},finish_reason:'stop'}]})
}

async function transcribe(req, ai) {
  let form
  try { form = await req.formData() } catch { return error(400) }
  const file = form.get('file'), model = form.get('model'), language = form.get('language')
  if (language !== null && !languages.has(language)) return error(400)
  if ((model !== whisper && model !== scribe) || !(file instanceof File) ||
      file.size < 44 || file.type !== 'audio/wav') return error(400)
  if (file.size > maxWavBytes) return error(413)
  const audio = base64(new Uint8Array(await file.arrayBuffer()))
  const input = model === whisper
    ? {audio, task:'transcribe', ...(language ? {language} : {})}
    : {file:'data:audio/wav;base64,' + audio, tag_audio_events:false, diarize:false,
       timestamps_granularity:'none', ...(language ? {language_code:language} : {})}
  const result = await infer(ai, model, input)
  const text = result?.text
  // An empty transcript lets the client distinguish silence from a failed request.
  return typeof text === 'string' && text.length <= maxMessage ? json({text}) : error(502)
}

async function stream(req, url, key, send) {
  if (req.headers.get('Upgrade')?.toLowerCase() !== 'websocket') return error(426)
  if (!key) return error(503)
  const upstream = new URL('https://api.elevenlabs.io/v1/speech-to-text/realtime')
  upstream.search = new URLSearchParams({model_id:live, audio_format:'pcm_16000',
    commit_strategy:'manual', include_timestamps:'false'})
  const language = url.searchParams.get('language')
  if (language !== null && !languages.has(language)) return error(400)
  if (language) upstream.searchParams.set('language_code',language)
  else upstream.searchParams.set('multilang_mode','true')
  const response = await send(upstream.toString(), {headers:{
    Upgrade:'websocket', 'xi-api-key':key
  },redirect:'manual'})
  // Return the WebSocket upgrade directly. Never follow or forward redirects.
  return response.status === 101 ? response : error(response.status >= 400 ? response.status : 502)
}

async function route(req, env, send) {
  if (typeof env.SESLE_TOKEN !== 'string' || env.SESLE_TOKEN.length < 32 ||
      req.headers.get('Authorization') !== 'Bearer '+env.SESLE_TOKEN) return error(401)
  if (typeof env.AI?.run !== 'function') return error(503)
  const url = new URL(req.url)
  if (req.method === 'GET' && url.pathname === '/models') {
    const ids = env.ELEVENLABS_KEY ? [whisper, scribe, live] : [whisper, scribe]
    return json({sesle:2, editor, editors, data:ids.map(id=>({id}))})
  }
  if (req.method === 'GET' && url.pathname === '/live')
    return stream(req, url, env.ELEVENLABS_KEY, send)
  if (req.method !== 'POST') return error(404)
  const size = Number(req.headers.get('Content-Length'))
  if (!Number.isSafeInteger(size) || size <= 0 || size > maxMultipartBytes) return error(413)
  if (url.pathname === '/chat/completions')
    return size > maxChatBytes ? error(413) : write(req, env.AI)
  if (url.pathname === '/audio/transcriptions') return transcribe(req, env.AI)
  return error(404)
}

export async function handle(req, env, send = fetch) {
  try { return await route(req, env, send) }
  catch (failure) {
    // The binding can throw exceptions containing provider details. Report only safe status codes.
    if ([3036,3040].includes(failure?.code)) return error(429)
    const status = failure?.httpStatusCode ?? failure?.status
    return error([400,402,403,413,429,503].includes(status) ? status : 502)
  }
}

export default {
  fetch(request, env) { return handle(request,env) }
}
