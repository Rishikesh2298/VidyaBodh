import { createStudyServer } from '../server.mjs'

let handler
export default async function route(req,res) {
  const env=process.env
  const path=new URL(req.url,'http://localhost')
  req.url=path.pathname==='/api/index'?'/'+path.searchParams.get('route'):path.pathname
  const apiKey=(env.GEMINI_API_KEY || env.GEMINI_KEY || '').trim()
  if(!apiKey || !env.VIDYABODH_ACCESS_TOKEN || !env.GEMINI_MODEL) {
    res.writeHead(503,{'Content-Type':'application/json','Cache-Control':'no-store'})
    res.end(JSON.stringify({error:'Service configuration pending'}))
    return
  }
  handler??=createStudyServer({
    apiKey,token:env.VIDYABODH_ACCESS_TOKEN,model:env.GEMINI_MODEL,
    fastModel:env.GEMINI_FAST_MODEL,searchKey:env.BRAVE_SEARCH_API_KEY
  }).listeners('request')[0]
  await handler(req,res)
}
