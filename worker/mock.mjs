// Local workerd service. A redirect followed to this service would yield a failing 403.
export default {async fetch(req) {
  const url = new URL(req.url)
  const token = req.headers.get('xi-api-key')
  if (url.hostname !== 'api.elevenlabs.io' || req.headers.has('Authorization') ||
      req.headers.get('Upgrade') !== 'websocket') return new Response(null,{status:403})
  if (token === 'redirect') return Response.redirect('https://trap.invalid/',307)
  if (token !== 'offline') return new Response(null,{status:401})
  const pair = new WebSocketPair()
  pair[1].accept()
  pair[1].addEventListener('message', e => pair[1].send(e.data === 'hello' ? 'ok' : 'error'))
  pair[1].addEventListener('close', () => pair[1].close(1000,'done'))
  return new Response(null,{status:101,webSocket:pair[0]})
}}
