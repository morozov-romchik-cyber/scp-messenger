import { DurableObject } from "cloudflare:workers";
import { normalize, verifyClaim } from "./protocol.mjs";
const json = (body,status=200) => Response.json(body,{status,headers:{"Cache-Control":"no-store"}});
async function smallJson(request) {
  if (!request.body) throw new Error("empty_body");
  const reader=request.body.getReader();
  const bytes=new Uint8Array(2048); let pos=0;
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
    this.sql=ctx.storage.sql;
    this.sql.exec("CREATE TABLE IF NOT EXISTS names (username TEXT PRIMARY KEY, fingerprint TEXT NOT NULL UNIQUE, public_key TEXT NOT NULL)");
  }
  async fetch(request) {
    const url=new URL(request.url);
    if(request.method==="GET" && url.pathname==="/v1/lookup") {
      let name;
      try {name=normalize(url.searchParams.get("username"));} catch {return json({error:"invalid_username"},400);}
      const row=this.sql.exec("SELECT username, fingerprint, public_key AS key FROM names WHERE username=?",name).toArray()[0];
      return row ? json(row) : json({error:"not_found"},404);
    }
    if(request.method==="POST" && url.pathname==="/v1/claim") {
      let claim;
      try {claim=await verifyClaim(await smallJson(request));} catch {return json({error:"invalid_claim"},400);}
      // The operator must explicitly reserve administrative names for a known public key.
      if(["admin","sysadmin","moderator","helper"].includes(claim.username) && this.env.ADMIN_FINGERPRINT!==claim.fingerprint)
        return json({error:"reserved_username"},403);
      return this.ctx.storage.transactionSync(()=>{
        const row=this.sql.exec("SELECT fingerprint FROM names WHERE username=?",claim.username).toArray()[0];
        if(row) return row.fingerprint===claim.fingerprint ? json(claim) : json({error:"username_taken"},409);
        const existing=this.sql.exec("SELECT username FROM names WHERE fingerprint=?",claim.fingerprint).toArray()[0];
        if(existing) return json({error:"key_already_registered"},409);
        this.sql.exec("INSERT INTO names (username,fingerprint,public_key) VALUES (?,?,?)",claim.username,claim.fingerprint,claim.key);
        return json(claim,201);
      });
    }
    return json({error:"not_found"},404);
  }
}
export default {
  async fetch(request,env) {
    const url=new URL(request.url);
    if(!((request.method==="GET"&&url.pathname==="/v1/lookup")||(request.method==="POST"&&url.pathname==="/v1/claim"))) return json({error:"not_found"},404);
    return env.REGISTRY.get(env.REGISTRY.idFromName("scp-global-v1")).fetch(request);
  }
};
