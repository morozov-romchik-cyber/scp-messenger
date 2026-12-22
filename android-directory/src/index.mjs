import {digest,botApi} from "./bots.mjs";
import { metered } from "./meter.mjs";
import updates from "../../app/src/main/assets/update_history.json";
import { DurableObject } from "cloudflare:workers";
import { normalize, verifyClaim } from "./protocol.mjs";
import { initSignals, handleSignal } from "./signals.mjs";
import { publicBadge, ownerFingerprint, initRelay, handleRelay, purgeRelay } from "./relay.mjs";
const json = (body,status=200) => Response.json(body,{status,headers:{"Cache-Control":"no-store"}});
async function smallJson(request, max=2048) {
  if (!request.body) throw new Error("empty_body");
  const reader=request.body.getReader();
  const bytes=new Uint8Array(max); let pos=0;
  try {
    while(true) {
      const {done,value}=await reader.read();
      if(done) break;
      if(pos+value.length>bytes.length) { await reader.cancel(); throw new Error("body_too_large"); }
      bytes.set(value,pos); pos+=value.length;
    }
  } finally {reader.releaseLock();}
  return JSON.parse(new TextDecoder("utf-8",{fatal:true}).decode(bytes.subarray(0,pos)));
}
export class Registry extends DurableObject {
  constructor(ctx,env) {
    super(ctx,env);
    this.sql=metered(ctx.storage.sql);
    this.state=ctx;
    this.sql.exec("CREATE TABLE IF NOT EXISTS names (username TEXT PRIMARY KEY, fingerprint TEXT NOT NULL UNIQUE, public_key TEXT NOT NULL)");
    this.sql.exec("CREATE TABLE IF NOT EXISTS personnel (fingerprint TEXT PRIMARY KEY, role TEXT NOT NULL, clearance INTEGER NOT NULL, blocked INTEGER NOT NULL DEFAULT 0)");
    initSignals(this.sql);
    initRelay(this.sql);
    const root=ownerFingerprint(env.ADMIN_FINGERPRINT);
    if(root){
      this.sql.exec("DELETE FROM last_visit WHERE owner=?",root);
      this.sql.exec("DELETE FROM relay_presence WHERE owner=?",root);
    }
  }
  async fetch(request) {
    this.sql.tick();
    const url=new URL(request.url);
    if(request.method==="GET" && url.pathname==="/v1/lookup") {
      let name;
      try {name=normalize(url.searchParams.get("username"));} catch {return json({error:"invalid_username"},400);}
      const row=this.sql.exec("SELECT username, fingerprint, public_key AS key FROM names WHERE username=?",name).toArray()[0];
      if (!row) return json({error:"not_found"},404);
      if(this.sql.exec("SELECT 1 FROM removed_accounts WHERE owner=?",row.fingerprint).toArray().length)return json({error:"not_found"},404);
      return json({...row,...publicBadge(this.sql,row.fingerprint,ownerFingerprint(this.env.ADMIN_FINGERPRINT))});
    }
    if(request.method==="POST" && url.pathname==="/v1/bot"){
      const token=request.headers.get("Authorization")?.match(/^Bearer (scpb_[a-f0-9]{64})$/)?.[1];
      if(!token)return json({error:"unauthorized"},401);
      let body;
      try{body=await smallJson(request,16384)}catch{return json({error:"invalid_request"},400)}
      const hash=await digest(token);
      const response=this.state.storage.transactionSync(()=>botApi(this.sql,hash,body,Date.now()));
      return json(response.body,response.status);
    }
    if(request.method==="POST" && url.pathname==="/v1/relay") {
      let body;
      try {body=await smallJson(request,190000);} catch {return json({error:"invalid_request"},400);}
      const response=await handleRelay(this.sql,fn=>this.state.storage.transactionSync(fn),body,Date.now(),ownerFingerprint(this.env.ADMIN_FINGERPRINT),request.headers.get("CF-Connecting-IP"));
      if(await this.state.storage.getAlarm()===null) await this.state.storage.setAlarm(Date.now()+120000);
      if(response.body?.rtcAllowed===true && body.action==="staff" && body.data==="rtcconfig"){
        const {TURN_KEY_ID,TURN_API_TOKEN}=this.env;
        if(!TURN_KEY_ID||!TURN_API_TOKEN)return json({iceServers:[]});
        this.iceCache??=new Map();
        const cached=this.iceCache.get(body.sender);
        if(cached && cached.until>Date.now())return json(cached.value);
        if(this.iceCache.size>=500)this.iceCache.delete(this.iceCache.keys().next().value);
        this.iceCache.set(body.sender,{until:Date.now()+15000,value:{iceServers:[]}});
        try{
          const r=await fetch("https://rtc.live.cloudflare.com/v1/turn/keys/"+encodeURIComponent(TURN_KEY_ID)+"/credentials/generate-ice-servers",{
            method:"POST",headers:{Authorization:"Bearer "+TURN_API_TOKEN,"Content-Type":"application/json"},
            body:JSON.stringify({ttl:14400}),signal:AbortSignal.timeout(3500)});
          if(r.ok){
            const {iceServers}=await r.json();
            if(Array.isArray(iceServers)){
              this.iceCache.set(body.sender,{until:Date.now()+1800000,value:{iceServers}});
              return json({iceServers});
            }
          }
        }catch{}
        return json({iceServers:[]});
      }
      if(response.body?.monitor===true && body.action==="staff" && ["console","pause","penalty"].includes(body.data.split(":")[0]))response.body.usage=this.sql.usage();
      return json(response.body,response.status);
    }
    if(["/v1/signal","/v1/claim"].includes(url.pathname) && this.sql.exec("SELECT 1 FROM controls WHERE paused>?",Date.now()).toArray().length)return json({error:"maintenance"},503);
    if(request.method==="POST" && url.pathname==="/v1/signal") {
      let body;
      try {body=await smallJson(request,24576);} catch {return json({error:"invalid_signal"},400);}
      purgeRelay(this.sql,Date.now());
      for (const who of [body?.sender,body?.recipient]) {
        if(typeof who==="string" && who!==ownerFingerprint(this.env.ADMIN_FINGERPRINT) && this.sql.exec("SELECT 1 FROM personnel WHERE fingerprint=? AND blocked=1",who).toArray().length) return json({error:"blocked"},403);
      }
      const response=await handleSignal(this.sql,fn=>this.state.storage.transactionSync(fn),body);
      // Expired signaling metadata is purged even if traffic stops.
      if(await this.state.storage.getAlarm()===null) await this.state.storage.setAlarm(Date.now()+120000);
      if(response.body?.monitor===true && body.action==="staff" && ["console","pause","penalty"].includes(body.data.split(":")[0]))response.body.usage=this.sql.usage();
      return json(response.body,response.status);
    }
    if(request.method==="POST" && url.pathname==="/v1/claim") {
      let claim;
      try {claim=await verifyClaim(await smallJson(request));} catch {return json({error:"invalid_claim"},400);}
      if(this.sql.exec("SELECT 1 FROM removed_accounts WHERE owner=?",claim.fingerprint).toArray().length)return json({error:"removed"},403);
      // The operator must explicitly reserve administrative names for a known public key.
      if(["admin","sysadmin","moderator","helper"].includes(claim.username) && ownerFingerprint(this.env.ADMIN_FINGERPRINT)!==claim.fingerprint)
        return json({error:"reserved_username"},403);
      return this.state.storage.transactionSync(()=>{
        const row=this.sql.exec("SELECT fingerprint FROM names WHERE username=?",claim.username).toArray()[0];
        if(row) return row.fingerprint===claim.fingerprint ? json(claim) : json({error:"username_taken"},409);
        const existing=this.sql.exec("SELECT username FROM names WHERE fingerprint=?",claim.fingerprint).toArray()[0];
        if(existing) return json({error:"key_already_registered",username:existing.username},409);
        this.sql.exec("INSERT INTO names (username,fingerprint,public_key) VALUES (?,?,?)",claim.username,claim.fingerprint,claim.key);
        return json(claim,201);
      });
    }
    return json({error:"not_found"},404);
  }
  async alarm() {
    purgeRelay(this.sql,Date.now());
    this.sql.exec("DELETE FROM signals WHERE expires <= ?",Date.now());
    this.sql.exec("DELETE FROM signal_nonces WHERE expires <= ?",Date.now());
    if(this.sql.exec("SELECT 1 FROM relay_receipts LIMIT 1").toArray().length || this.sql.exec("SELECT 1 FROM relay_items LIMIT 1").toArray().length || this.sql.exec("SELECT 1 FROM relay_nonces LIMIT 1").toArray().length ||
       this.sql.exec("SELECT 1 FROM signal_nonces LIMIT 1").toArray().length ||
       this.sql.exec("SELECT 1 FROM signals LIMIT 1").toArray().length)
      await this.state.storage.setAlarm(Date.now()+120000);
  }
}
export default {
  async fetch(request,env) {
    const url=new URL(request.url);
    if(request.method==="GET" && url.pathname==="/v1/updates"){
      return json({items:[...updates].sort((a,b)=>b.code-a.code).slice(0,6)});
    }
    if(!((request.method==="GET"&&url.pathname==="/v1/lookup")||(request.method==="POST"&&["/v1/claim","/v1/signal","/v1/relay","/v1/bot"].includes(url.pathname)))) return json({error:"not_found"},404);
    try{
      return await env.REGISTRY.get(env.REGISTRY.idFromName("scp-global-v1")).fetch(request);
    }catch(error){
      if(!/Exceeded allowed rows (read|written) in Durable Objects free tier/i.test(String(error)))throw error;
      const reset=(Math.floor(Date.now()/86400000)+1)*86400000;
      return Response.json({error:"daily_storage_limit",reset},{status:503,headers:{
        "Cache-Control":"no-store","Retry-After":String(Math.max(1,Math.ceil((reset-Date.now())/1000)))
      }});
    }
  }
};

