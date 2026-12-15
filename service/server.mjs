import { learn } from './learning.mjs'
import { provider } from './provider.mjs'
import { timingSafeEqual } from 'node:crypto'
import { createServer } from 'node:http'
import { pathToFileURL } from 'node:url'

const maxBodyBytes = 12 * 1024 * 1024
const maxTextChars = 110_000

function reply(response, status, body) {
  response.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Cache-Control': 'no-store',
  })
  response.end(JSON.stringify(body))
}

function authorized(header, token) {
  const provided = Buffer.from(header ?? '')
  const expected = Buffer.from('Bearer ' + token)
  return provided.length === expected.length && timingSafeEqual(provided, expected)
}

function validatedContents(body) {
  const contents = body?.contents
  if (!Array.isArray(contents) || contents.length !== 1 || contents[0]?.role !== 'user') return null
  const parts = contents[0].parts
  if (!Array.isArray(parts) || parts.length < 1 || parts.length > 3) return null

  let audioParts = 0
  for (const part of parts) {
    if (!part || typeof part !== 'object') return null
    if (typeof part.text === 'string' && part.text.length > 0 && part.text.length <= maxTextChars) continue
    const audio = part.inlineData
    if (audio?.mimeType !== 'audio/aac' || typeof audio.data !== 'string' || audio.data.length < 80
      || audio.data.length > Math.ceil(8 * 1024 * 1024 / 3) * 4 || ++audioParts > 1) return null
  }
  return [{ role: 'user', parts: parts.map(part => typeof part.text === 'string'
    ? { text: part.text }
    : { inlineData: { mimeType: 'audio/aac', data: part.inlineData.data } }) }]
}

async function readRequest(request, limit) {
  const chunks = []
  let bytes = 0
  // Leave the socket open long enough to return 413 when chunked input exceeds the cap.
  for await (const chunk of request.iterator({ destroyOnReturn: false })) {
    bytes += chunk.length
    if (bytes > limit) return null
    chunks.push(chunk)
  }
  return JSON.parse(Buffer.concat(chunks).toString('utf8'))
}

export function createStudyServer({ apiKey, token, model, fastModel, searchKey, fetchUpstream = fetch }) {
  if ((fastModel && !/^[\w.-]{1,80}$/.test(fastModel)) || !apiKey || typeof token !== 'string' || token.length < 24 || !/^[\w.-]{1,80}$/.test(model ?? '')) {
    throw new Error('Set GEMINI_API_KEY, VIDYABODH_ACCESS_TOKEN (24+ characters), and a valid GEMINI_MODEL.')
  }
  const upstream = 'https://generativelanguage.googleapis.com/v1beta/models/' + model + ':generateContent'
  const usage=new Map()
  const tokens=token.split(',').map(t=>t.trim())
  if(tokens.some(t=>t.length<24)) throw new Error('Invalid access token')
  let activeRequests = 0
  return createServer({ requestTimeout: 30_000, headersTimeout: 15_000 }, async (request, response) => {
    if (request.method === 'GET' && request.url === '/health') {
      reply(response, 200, { status: 'ok' })
      return
    }
    if (request.method !== 'POST' || !['/v1/study','/v2/learn'].includes(request.url)) {
      reply(response, 404, { error: 'Route not found' })
      return
    }
    const user=tokens.findIndex(t=>authorized(request.headers.authorization,t))
    if (user<0) {
      reply(response, 401, { error: 'Invalid access token' })
      return
    }
    if (Number(request.headers['content-length']) > maxBodyBytes) {
      reply(response, 413, { error: 'Request is too large' })
      return
    }
    const now=Date.now()
    const recent=(usage.get(user)??[]).filter(t=>now-t<86400000)
    if (activeRequests >= 4 || recent.length>=120 || recent.filter(t=>now-t<60000).length>=10) {
      reply(response, 429, { error: 'Service is busy' })
      return
    }
    usage.set(user,[...recent,now])
    activeRequests++
    try {
      let body
      try {
        body = await readRequest(request, maxBodyBytes)
      } catch {
        reply(response, 400, { error: 'Invalid JSON' })
        return
      }
      if (body === null) {
        reply(response, 413, { error: 'Request is too large' })
        return
      }
      if(request.url==='/v2/learn') {
        const control=new AbortController()
        response.on('close',()=>control.abort())
        const client=provider({apiKey,model,fastModel,searchKey,fetchUpstream,signal:AbortSignal.any([control.signal,AbortSignal.timeout(90000)])})
        const stream=body.stream===true ? async (system,data)=>{
          await client.stream(system,data,part=>{
            if(!response.headersSent) response.writeHead(200,{'Content-Type':'application/x-ndjson','Cache-Control':'no-store','X-Accel-Buffering':'no'})
            response.write(JSON.stringify(part)+'\n')
          })
          response.end()
        }:null
        const output=await learn(body,client.generate,client.search,stream)
        if(output) reply(response,200,output)
        return
      }
      const contents = validatedContents(body)
      if (!contents) {
        reply(response, 400, { error: 'Invalid study request' })
        return
      }
      const generationConfig = { responseMimeType: 'application/json', maxOutputTokens: 8192 }
      const schema = body.generationConfig?.responseJsonSchema
      if (schema && schema.type === 'object' && JSON.stringify(schema).length <= 8192) {
        generationConfig.responseJsonSchema = schema
      }
      const result = await fetchUpstream(upstream, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'x-goog-api-key': apiKey },
        body: JSON.stringify({ contents, generationConfig }),
        redirect: 'error',
        signal: AbortSignal.timeout(90_000),
      })
      if (!result.ok) {
        reply(response, result.status, { error: 'Study processing request failed' })
        return
      }
      reply(response, 200, await result.json())
    } catch (error) {
      if(response.headersSent) { response.end(); return }
      const status=[400,422,424,429,503].includes(error.status)?error.status:502
      console.warn('Study request failed',status)
      reply(response, status, { error: 'Study processing service is unavailable' })
    } finally {
      activeRequests--
    }
  })
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const port = Number(process.env.PORT || 8080)
  const server = createStudyServer({
    apiKey: process.env.GEMINI_API_KEY,
    token: process.env.VIDYABODH_ACCESS_TOKEN,
    model: process.env.GEMINI_MODEL,
    fastModel: process.env.GEMINI_FAST_MODEL,
    searchKey: process.env.BRAVE_SEARCH_API_KEY,
  })
  server.listen(port, '0.0.0.0', () => process.stdout.write('VidyaBodh service listening on port ' + port + '\n'))
}
