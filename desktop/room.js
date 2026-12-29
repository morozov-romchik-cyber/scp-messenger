const $=id=>document.getElementById(id),big=$('big'),state=$('state')
const words=['Микрофон|Mic|麦克风|Mikrofon|Micro|Micrófono','Камера|Camera|摄像头|Kamera|Caméra|Cámara','Показать экран|Share screen|共享屏幕|Bildschirm teilen|Partager l’écran|Compartir pantalla','Остановить показ|Stop sharing|停止共享|Freigabe beenden|Arrêter le partage|Dejar de compartir','Завершить|Hang up|挂断|Auflegen|Raccrocher|Colgar','Звонок завершён|Call ended|通话结束|Anruf beendet|Appel terminé|Llamada finalizada','Вызов…|Calling…|呼叫中…|Anruf…|Appel…|Llamando…','Соединено|Connected|已连接|Verbunden|Connecté|Conectado','Нажмите для звука|Click for sound|点击开启声音|Ton aktivieren|Activer le son|Activar sonido']
const t=i=>words[i].split('|')[lang]
async function post(data){const r=await fetch('./',{method:'POST',body:JSON.stringify(data),keepalive:!!data.closed||data.event==='end'});if(!r.ok)throw Error('SCP');return r.json()}
let lang=0,host,ctx,mic,cam,screen,selected,stopped=false
const links=[],tiles=[$('remote'),$('display')],live=()=>links.filter(l=>!l.closed)
const warn=e=>state.textContent=e.message
const controls=disabled=>{for(const id of ['mic','cam','share'])$(id).disabled=disabled}
controls(true)
function pick(v){selected=v;big.srcObject=v.srcObject}
function show(v,x){
 v.hidden=!x
 v.srcObject=x?new MediaStream([x]):null
 if(selected===v||!selected)pick(x?v:tiles[0])
}
$('full').onclick=big.onclick=()=>document.fullscreenElement?document.exitFullscreen():big.requestFullscreen()
for(const v of document.querySelectorAll('aside video'))v.onclick=()=>pick(v)
function status(){
 if(stopped)return
 const n=live().filter(l=>l.pc.connectionState==='connected').length
 state.textContent=(n?t(7):t(6))+' · '+(host?(n+1)+'/3':links[0]?.name||'')
}
function closeLink(l){
 if(l.closed)return
 l.closed=true;l.pc.close();l.sound.srcObject=null
 l.source?.disconnect()
 if(host){
  const other=links[1-l.i]
  if(other&&!other.closed)other.pc.getTransceivers()[2]?.sender.replaceTrack(null).catch(warn)
  show(tiles[l.i],null)
  if(selected===tiles[l.i])pick(tiles[1-l.i])
 }
 if(!live().length)finish()
 else status()
}
function finish(){
 if(stopped)return
 stopped=true
 for(const l of live()){
  l.pc.close()
 }
 for(const x of [mic,cam,screen])x?.stop()
 ctx?.close()
 state.textContent=t(5)
 document.querySelector('footer').style.display='none'
 post({closed:true,leave:live().map(l=>l.i)}).catch(()=>{})
}
window.addEventListener('pagehide',finish)
$('end').onclick=finish
async function replace(index,x){
 await Promise.all(live().map(l=>l.pc.getTransceivers()[index].sender.replaceTrack(x)))
}
async function capture(video){
 const btn=$(video?'cam':'mic')
 btn.disabled=true
 try{
  let x=video?cam:mic
  if(x?.readyState==='live'){x.enabled=!x.enabled}
  else{
   if(host&&!video)await ctx.resume()
   const stream=await navigator.mediaDevices.getUserMedia(video?{video:{width:640,height:360,frameRate:24}}:{audio:{echoCancellation:true,noiseSuppression:true,autoGainControl:true}})
   x=stream.getTracks()[0]
   if(stopped){x.stop();return}
   if(video){cam=x;show($('local'),x);await replace(1,x)}
   else{
    mic=x
    if(host){
     const source=ctx.createMediaStreamSource(stream)
     for(const l of live())source.connect(l.bus)
    }else await replace(0,x)
   }
  }
  btn.classList.toggle('on',x.enabled)
 }finally{btn.disabled=false}
}
$('cam').onclick=()=>capture(true).catch(warn)
$('mic').onclick=()=>capture(false).catch(warn)
async function share(){
 const btn=$('share')
 if(!host||btn.disabled)return
 btn.disabled=true
 try{
  if(screen){
   screen.onended=null;screen.stop();screen=null
   show($('mine'),null);btn.textContent=t(2)
   await replace(3,null)
  }else{
   const h=+$('res').value,f=+$('fps').value,w=Math.round(h*16/9)
   const s=await navigator.mediaDevices.getDisplayMedia({video:{height:{ideal:h,max:h},width:{ideal:w,max:w},frameRate:{ideal:f,max:f}}})
   screen=s.getVideoTracks()[0]
   if(stopped){screen.stop();return}
   screen.onended=()=>share().catch(warn)
   show($('mine'),screen);btn.textContent=t(3)
   await replace(3,screen)
  }
  await Promise.all(live().map(l=>l.send('screen995',screen?'1':'-1')))
 }finally{btn.disabled=false;if(screen?.readyState==='ended')share().catch(warn)}
}
$('share').onclick=()=>share().catch(warn)
function connect(i,name,ice){
 const pc=new RTCPeerConnection({iceServers:[{urls:'stun:stun.cloudflare.com:3478'},...ice]})
 const sound=document.createElement('audio')
 sound.autoplay=true;document.body.append(sound)
 const l={pc,i,name,sound,send:(event,sdp='')=>post({slot:i,event,sdp})}
 links.push(l)
 if(host){
  l.bus=ctx.createMediaStreamDestination()
  pc.addTransceiver(l.bus.stream.getAudioTracks()[0])
  for(const direction of ['sendrecv','sendonly','sendonly'])pc.addTransceiver('video',{direction})
 }
 pc.onconnectionstatechange=()=>{
  if(stopped||l.closed)return
  if(pc.connectionState==='failed')closeLink(l)
  if(pc.connectionState==='disconnected')setTimeout(()=>{if(!stopped&&pc.connectionState==='disconnected')closeLink(l)},12000)
  status()
 }
 pc.onicecandidate=({candidate:c})=>{if(c&&l.ready&&!stopped)l.send('ice',JSON.stringify(c.toJSON())).catch(warn)}
 pc.ontrack=e=>{
  const x=e.track,index=pc.getTransceivers().indexOf(e.transceiver)
  if(index===0){
   sound.srcObject=new MediaStream([x])
   sound.play().catch(()=>{state.textContent=t(8);document.addEventListener('click',()=>sound.play(),{once:true})})
   if(host){
    l.source=ctx.createMediaStreamSource(sound.srcObject)
    l.source.connect(links[1-i].bus)
   }
  }else if(host&&index===1){
   show(tiles[i],x)
   const other=links[1-i]
   if(!other.closed)other.pc.getTransceivers()[2].sender.replaceTrack(x).catch(warn)
  }else if(!host&&index===3){
   l.shared=x
   if(l.sharing){show($('mine'),x);pick($('mine'))}
  }else if(!host&&index<=2)show(tiles[index-1],x)
 }
 setTimeout(()=>{if(!stopped&&!l.closed&&pc.connectionState!=='connected'){l.send('end').catch(()=>{});closeLink(l)}},60000)
 return l
}
async function describe(l){
 const pc=l.pc
 await pc.setLocalDescription(host?await pc.createOffer():await pc.createAnswer())
 if(pc.iceGatheringState!=='complete')await new Promise(done=>{
  pc.onicegatheringstatechange=()=>{if(pc.iceGatheringState==='complete')done()}
  setTimeout(done,2400)
 })
 if(stopped||l.closed)return
 await l.send(host?'groupOffer':'answer',pc.localDescription.sdp)
 l.ready=true
}
async function handle(p){
 const l=links[p.slot]
 if(!l||l.closed)return
 if(['end','busy','decline'].includes(p.event))return closeLink(l)
 if(p.event==='ice')return l.pc.addIceCandidate(JSON.parse(p.sdp))
 if(!host&&p.event==='screen995'){
  l.sharing=Number(p.sdp)>0
  show($('mine'),l.sharing?l.shared:null)
  if(l.sharing&&l.shared)pick($('mine'))
 }
 if(p.event===(host?'answer':'groupOffer')&&!l.pc.remoteDescription){
  await l.pc.setRemoteDescription({type:host?'answer':'offer',sdp:p.sdp})
  if(!host){
   const tr=l.pc.getTransceivers()
   tr[0].direction=tr[1].direction='sendrecv'
   await describe(l);controls(false)
  }
 }
}
async function start(){
 let batch=await post({poll:true})
 lang=batch.lang;host=!batch.answer
 $('sys').parentNode.hidden=true
 for(const id of ['share','fps','res'])$(id).hidden=!host
 for(const [id,i] of [['mic',0],['cam',1],['share',2],['end',4]])$(id).textContent=t(i)
 if(host){
  ctx=new AudioContext()
  document.addEventListener('click',()=>ctx.resume(),{once:true})
 }
 batch.members.forEach((name,i)=>connect(i,name,batch.ice))
 status()
 if(host){await Promise.all(links.map(describe));controls(false)}
 while(!stopped){
  for(const p of batch.events){await handle(p).catch(warn);if(stopped)return}
  await new Promise(r=>setTimeout(r,200))
  if(!stopped)batch=await post({poll:true})
 }
}
setInterval(async()=>{
 if(stopped)return
 const lines=[]
 for(const l of live()){
  const stats=await l.pc.getStats()
  const media=[]
  for(const r of stats.values()){
   if(r.type==='inbound-rtp'&&r.frameWidth)media.push(r.frameWidth+'×'+r.frameHeight+' '+(r.framesPerSecond||0)+' FPS')
   if(r.type==='candidate-pair'&&r.nominated)media.push('RTT '+Math.round((r.currentRoundTripTime||0)*1000)+' ms')
  }
  lines.push(l.name+' · '+media.join(' / '))
 }
 $('info').textContent=lines.join('   |   ')
},1000)
start().catch(e=>{finish();warn(e)})
