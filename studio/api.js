import {accounts,stats} from './accounts.js'
const unit=1048576, cap=950000000
const json=(v,status=200)=>Response.json(v,{status,headers:{'Cache-Control':'no-store'}})
const fail=(msg,status=400)=>json({error:msg},status)
export default {async fetch(req,env){
try{
const u=new URL(req.url),p=u.pathname,db=env.DB,k=env.MUSIC
const sql=(q,...a)=>db.prepare(q).bind(...a)
if(p.startsWith('/auth/'))return await accounts(req,env)
if(p.startsWith('/admin/')){
 const token=req.headers.get('Authorization')||''
 const enc=new TextEncoder(),a=enc.encode(token),b=enc.encode('Bearer '+env.ADMIN)
 if(!env.ADMIN||a.length!==b.length||!crypto.subtle.timingSafeEqual(a,b))return fail('Check your admin key',401)
 if(p==='/admin/stats')return json(await stats(db))
 if(p==='/admin/list')return json((await sql('SELECT * FROM library ORDER BY id DESC').all()).results)
 if(req.method!=='POST')return fail('POST required',405)
 if(p==='/admin/start')return json({asset:crypto.randomUUID()})
 const path=p.match(/^\/admin\/put\/([a-f0-9-]{36})\/(cover|[0-9]{1,2})$/)
 if(path){
 if(!req.body||!Number(req.headers.get('content-length'))||Number(req.headers.get('content-length'))>unit)return fail('Invalid upload size')
 if(await sql('SELECT id FROM library WHERE asset=?',path[1]).first())return fail('Already saved')
 await k.put(path[1]+'/'+path[2],req.body)
 return json(true)
 }
 const t=await req.json()
 if(p==='/admin/delete'){
 const row=await sql('SELECT * FROM library WHERE id=?',t.id).first()
 if(!row)return fail('Track missing')
 await sql('UPDATE library SET published=0 WHERE id=?',t.id).run()
 await Promise.all(Array.from({length:Math.ceil(row.bytes/unit)},(_,i)=>k.delete(row.asset+'/'+i)))
 if(row.cover)await k.delete(row.asset+'/cover')
 await sql('DELETE FROM library WHERE id=?',t.id).run()
 return json(true)
 }
 const meta=[t.title,t.artist,t.album].map(x=>String(x||'').trim().slice(0,150))
 if(!meta[0]||!meta[1])return fail('Enter title and artist')
 if(p==='/admin/edit'){await sql('UPDATE library SET title=?,artist=?,album=?,published=? WHERE id=?',...meta,t.published?1:0,t.id).run();return json(true)}
 if(p==='/admin/save'&&/^[a-f0-9-]{36}$/.test(t.asset)&&Number.isInteger(t.bytes)&&t.bytes>0&&t.bytes<=25*unit&&t.duration_seconds>0&&t.duration_seconds<=86400){
 await sql('INSERT INTO library(title,artist,album,duration_seconds,asset,bytes,cover) SELECT ?,?,?,?,?,?,? WHERE (SELECT coalesce(sum(bytes+cover),0) FROM library)+?<=?',...meta,t.duration_seconds,t.asset,t.bytes,t.cover,t.bytes+t.cover,cap).run()
 if(!await sql('SELECT id FROM library WHERE asset=?',t.asset).first())return fail('Storage full')
 return json(true)
 }
 return fail('Invalid details')
}
if(!['GET','HEAD'].includes(req.method))return fail('Read only',405)
if(p==='/tracks')return json((await sql('SELECT id,title,artist,album,duration_seconds,cover FROM library WHERE published=1 AND id<? ORDER BY id DESC LIMIT 100',Number(u.searchParams.get('before')||2147483648)).all()).results)
const m=p.match(/^\/(audio|cover)\/(\d+)$/)
if(!m)return fail('Missing',404)
const row=await sql('SELECT * FROM library WHERE published=1 AND id=?',Number(m[2])).first()
if(!row)return fail('Missing',404)
const get=i=>k.get(row.asset+'/'+i,'arrayBuffer')
if(m[1]==='cover'){
 const img=row.cover&&await get('cover')
 return img?new Response(img,{headers:{'Content-Type':'image/jpeg','Cache-Control':'public,max-age=300'}}):fail('Missing',404)
}
let n=row.bytes,start=0,end=n-1,r=req.headers.get('Range')
const headers={'Content-Type':'audio/mpeg','Accept-Ranges':'bytes','Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}
if(r){
 const q=/^bytes=(\d*)-(\d*)$/.exec(r)
 if(q&&q[1]){start=+q[1];if(q[2])end=Math.min(end,+q[2])}
 else start=q&&q[2]?Math.max(0,n-Number(q[2])):n
 if(start>end)return new Response(null,{status:416,headers:{'Content-Range':'bytes */'+n}})
 headers['Content-Range']='bytes '+start+'-'+end+'/'+n
}
const len=end-start+1
headers['Content-Length']=String(len)
if(req.method==='HEAD')return new Response(null,{headers})
const stream=new FixedLengthStream(len),writer=stream.writable.getWriter()
;(async()=>{try{for(let i=Math.floor(start/unit);i<=Math.floor(end/unit);i++){
 const buf=await get(i)
 if(!buf)throw Error('Pending replication')
 await writer.write(new Uint8Array(buf,Math.max(0,start-i*unit),Math.min(end+1,(i+1)*unit)-Math.max(start,i*unit)))
}await writer.close()}catch(e){await writer.abort(e).catch(()=>{})}})()
return new Response(stream.readable,{headers,status:r?206:200})
}catch(e){return fail('Storage unavailable. Check free limits and retry.',503)}
}}
