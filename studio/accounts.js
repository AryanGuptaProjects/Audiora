const json = (value, status = 200) => Response.json(value, {status, headers: {'Cache-Control':'no-store'}})
const random = () => crypto.randomUUID() + crypto.randomUUID()
async function digest(value) {
  const bytes = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(value))
  return Array.from(new Uint8Array(bytes), b => b.toString(16).padStart(2,'0')).join('')
}
export async function accounts(req, env) {
  const url = new URL(req.url)
  const sql = (query,...args) => env.DB.prepare(query).bind(...args)
  const callback = url.origin + '/auth/callback'
  if (url.pathname === '/auth/start' && req.method === 'POST') {
    if (!env.GOOGLE_CLIENT_ID || !env.GOOGLE_CLIENT_SECRET) return json({error:'Google sign-in is unavailable'},503)
    const state = random(), poll = random()
    await env.DB.batch([sql('DELETE FROM login_requests WHERE expires < unixepoch()'),sql('INSERT INTO login_requests(state,poll_hash,expires) VALUES(?,?,unixepoch()+600)',state,await digest(poll))])
    const params = new URLSearchParams({client_id:env.GOOGLE_CLIENT_ID,redirect_uri:callback,response_type:'code',scope:'openid profile',state,prompt:'select_account'})
    return json({url:'https://accounts.google.com/o/oauth2/v2/auth?'+params,poll})
  }
  if (url.pathname === '/auth/callback' && req.method === 'GET') {
    const state = url.searchParams.get('state'), code = url.searchParams.get('code')
    if (!code || !state || !await sql('SELECT 1 FROM login_requests WHERE state=? AND expires>=unixepoch() AND subject IS NULL',state).first()) return json({error:'Sign-in cancelled or expired. Return to Audiora.'},400)
    const token = await fetch('https://oauth2.googleapis.com/token',{method:'POST',body:new URLSearchParams({code,client_id:env.GOOGLE_CLIENT_ID,client_secret:env.GOOGLE_CLIENT_SECRET,redirect_uri:callback,grant_type:'authorization_code'})})
    if (!token.ok) return json({error:'Start sign-in again in Audiora'},400)
    const {access_token} = await token.json()
    const profile = await fetch('https://openidconnect.googleapis.com/v1/userinfo',{headers:{Authorization:'Bearer '+access_token}})
    if (!profile.ok) return json({error:'Could not read Google profile'},400)
    const {sub,name,picture} = await profile.json()
    if (!sub) return json({error:'Missing Google account ID'},400)
    const proof = random()
    await env.DB.batch([sql('INSERT INTO listeners(subject,name,photo) VALUES(?,?,?) ON CONFLICT(subject) DO UPDATE SET name=excluded.name,photo=excluded.photo',sub,name || 'Listener',picture || ''),sql('UPDATE login_requests SET subject=?,proof_hash=? WHERE state=? AND subject IS NULL',sub,await digest(proof),state)])
    return new Response('<meta name="viewport" content="width=device-width, initial-scale=1"><p>Continue on the phone where you started sign-in.</p><a href="'+url.origin+'/account/complete#'+proof+'">Return to Audiora</a>',{headers:{'Content-Type':'text/html;charset=UTF-8','Content-Security-Policy':"default-src 'none'; frame-ancestors 'none'",'Cache-Control':'no-store','Referrer-Policy':'no-referrer'}})
  }
  const bearer = req.headers.get('Authorization') || ''
  if (req.method !== 'POST' || !bearer.startsWith('Bearer ')) return json({error:'Unauthorized'},401)
  const hash = await digest(bearer.slice(7))
  if (url.pathname === '/auth/finish') {
    const proof = req.headers.get('X-Audiora-Proof') || ''
    if (!proof) return json({pending:true})
    const proofHash = await digest(proof)
    const session = random(), sessionHash = await digest(session)
    const [insert] = await env.DB.batch([sql('INSERT INTO sessions SELECT ?,subject FROM login_requests WHERE poll_hash=? AND proof_hash=? AND expires>=unixepoch() AND subject IS NOT NULL',sessionHash,hash,proofHash),sql('DELETE FROM login_requests WHERE poll_hash=? AND proof_hash=? AND subject IS NOT NULL',hash,proofHash)])
    return insert.meta.changes ? json({session}) : json({pending:true})
  }
  if (url.pathname === '/auth/logout') {
    await sql('DELETE FROM sessions WHERE token_hash=?',hash).run()
    return json({ok:true})
  }
  if (url.pathname !== '/auth/me') return json({},404)
  const user = await sql('SELECT subject,name,photo FROM listeners JOIN sessions USING(subject) WHERE token_hash=?',hash).first()
  if (!user) return json({error:'Sign in again'},401)
  await sql('INSERT OR IGNORE INTO daily_listeners(subject) VALUES(?)',user.subject).run()
  return json(user)
}
export async function stats(db) {
  const summary = await db.prepare(`SELECT (SELECT count(*) FROM listeners) AS total,
  count(DISTINCT CASE WHEN day=CURRENT_DATE THEN subject END) AS today,
  count(DISTINCT CASE WHEN day>=date('now','-6 days') THEN subject END) AS week,
  count(DISTINCT subject) AS month FROM daily_listeners WHERE day>=date('now','-29 days')`).first()
  const {results: days} = await db.prepare(`WITH RECURSIVE dates(day) AS (
    SELECT date('now','-29 days') UNION ALL SELECT date(day,'+1 day') FROM dates WHERE day<CURRENT_DATE
  ) SELECT dates.day, count(daily_listeners.subject) AS active FROM dates
    LEFT JOIN daily_listeners USING(day) GROUP BY dates.day ORDER BY dates.day DESC`).all()
  return {...summary,days}
}
