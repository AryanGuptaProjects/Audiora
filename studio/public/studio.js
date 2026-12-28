const $=id=>document.getElementById(id),say=s=>$('msg').textContent=s
let token='',rows=[],editing=null,used=0
async function api(path,data){
 const r=await fetch('/admin/'+path,{method:data?'POST':'GET',headers:{Authorization:'Bearer '+token},body:data instanceof Blob?data:JSON.stringify(data)})
 const j=await r.json()
 if(!r.ok)throw Error(j.error)
 return j
}
function edit(t){
 editing=t;$('editor').reset()
 for(const k of ['title','artist','album'])$(k).value=t?.[k]||''
 $('files').hidden=!!t;$('mp3').required=!t;$('actions').hidden=!t
 $('heading').textContent=t?'Edit song':'Add a song'
 $('hide').textContent=t?.published?'Hide':'Publish'
 $('save').textContent=t?'Save details':'Publish song'
 window.scrollTo(0,0)
}
function draw(){
 const list=$('list');list.replaceChildren()
 for(const t of rows.filter(x=>(x.title+' '+x.artist).toLowerCase().includes($('search').value.toLowerCase()))){
 const el=document.createElement('article'),d=document.createElement('div'),s=document.createElement('small')
 if(t.cover&&t.published){const i=new Image();i.loading='lazy';i.src='/cover/'+t.id;el.append(i)}
 d.textContent=t.title;s.textContent=t.artist+(t.published?'':' · Hidden');d.append(document.createElement('br'),s);el.append(d)
 function add(name,cb){const b=document.createElement('button');b.textContent=name;b.onclick=cb;el.append(b)}
 if(t.published)add('Play',()=>{const a=$('player');a.hidden=false;a.src='/audio/'+t.id;a.play().catch(()=>say('Try playback again in a minute.'))})
 add('Edit',()=>edit(t));list.append(el)
 }
 if(!list.children.length)list.textContent=rows.length?'No matching songs':'Your first song will appear here.'
}
async function refresh(){
 const stats=await api('stats');$('statistics').textContent=stats.total+' accounts · '+stats.today+' active today (UTC) · '+stats.week+' in 7 days · '+stats.month+' in 30 days'
 $('daily').replaceChildren(...stats.days.map(({day,active})=>{const tr=document.createElement('tr');for(const value of [day,active])tr.insertCell().textContent=value;return tr}))
 rows=await api('list');used=rows.reduce((v,t)=>v+t.bytes+t.cover,0)
 $('meter').value=used;$('used').textContent=(used/1e6).toFixed(1)+' MB of 950 MB for saved songs'
 $('count').textContent='Library · '+rows.length;draw()
}
$('login').onsubmit=async e=>{e.preventDefault();token=$('key').value.trim();try{await refresh();$('login').hidden=true;$('studio').hidden=$('exit').hidden=false;$('key').value='';say('')}catch(err){say(err.message)}}
$('exit').onclick=()=>location.reload()
$('search').oninput=draw;$('cancel').onclick=()=>edit(null)
$('mp3').onchange=()=>{$('title').value=$('mp3').files[0]?.name.replace(/\.mp3$/i,'')||''}
async function cover(file){
 if(!file)return null
 const i=await createImageBitmap(file),c=document.createElement('canvas'),n=Math.min(i.width,i.height)
 c.width=c.height=600;c.getContext('2d').drawImage(i,(i.width-n)/2,(i.height-n)/2,n,n,0,0,600,600)
 return new Promise(resolve=>c.toBlob(resolve,'image/jpeg',.85))
}
async function save(mode){
 const t=editing
 for(const b of document.querySelectorAll('button'))b.disabled=true
 try{
 const meta=Object.fromEntries(['title','artist','album'].map(k=>[k,$(k).value.trim()]))
 if(mode==='delete'){if(!confirm('Permanently delete '+t.title+' and its files?'))return;await api('delete',{id:t.id})}
 else if(t)await api('edit',mode==='toggle'?{...t,published:!t.published}:{...t,...meta})
 else{
 const f=$('mp3').files[0],img=await cover($('image').files[0]),unit=1048576
 if(!meta.title||!meta.artist||!f||!f.name.toLowerCase().endsWith('.mp3')||f.size>25*unit||used+f.size+(img?.size||0)>950000000)throw Error('Check song details, MP3 size and available space.')
 const a=new Audio(),url=URL.createObjectURL(f)
 try{await new Promise((ok,no)=>{a.onloadedmetadata=ok;a.onerror=()=>no(Error('Cannot read MP3'));a.src=url})}finally{URL.revokeObjectURL(url)}
 const duration_seconds=Math.max(1,Math.round(a.duration))
 if(!Number.isFinite(duration_seconds)||duration_seconds>86400)throw Error('Invalid song duration')
 const {asset}=await api('start',{})
 for(let i=0;i*unit<f.size;i++){say('Uploading '+Math.round(100*i*unit/f.size)+'%');await api('put/'+asset+'/'+i,f.slice(i*unit,(i+1)*unit))}
 if(img)await api('put/'+asset+'/cover',img)
 await api('save',{...meta,asset,bytes:f.size,cover:img?.size||0,duration_seconds})
 }
 edit(null);say('Library updated. Allow a minute for changes to reach listeners.');await refresh()
 }catch(err){say(err.message)}finally{for(const b of document.querySelectorAll('button'))b.disabled=false}
}
$('editor').onsubmit=e=>{e.preventDefault();save('save')}
$('hide').onclick=()=>save('toggle');$('remove').onclick=()=>save('delete')
