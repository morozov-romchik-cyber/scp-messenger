import test from "node:test";
import assert from "node:assert/strict";
import { DatabaseSync } from "node:sqlite";
import { generateKeyPairSync, sign, createHash, randomUUID } from "node:crypto";
import { signalPayload } from "../src/protocol.mjs";
import { initSignals, handleSignal } from "../src/signals.mjs";
function device() {
  const {publicKey,privateKey}=generateKeyPairSync("ec",{namedCurve:"prime256v1"});
  const bytes=publicKey.export({type:"spki",format:"der"});
  return {privateKey,key:bytes.toString("base64"),id:createHash("sha256").update(bytes).digest("hex")};
}
test("signed mailbox: delivery, recipient binding, replay, tampering, acknowledgement, expiry",async()=>{
  const db=new DatabaseSync(":memory:");
  const sql={exec(q,...args){const stmt=db.prepare(q);return {toArray(){return stmt.all(...args)}}}};
  // Cloudflare executes eagerly, including queries whose results are ignored.
  sql.exec=(q,...args)=>{const stmt=db.prepare(q);const rows=stmt.columns().length?stmt.all(...args):(stmt.run(...args),[]);return {toArray:()=>rows};};
  const transaction=fn=>{db.exec("BEGIN");try{const out=fn();db.exec("COMMIT");return out;}catch(e){db.exec("ROLLBACK");throw e;}};
  db.exec("CREATE TABLE names (username TEXT PRIMARY KEY, fingerprint TEXT NOT NULL UNIQUE, public_key TEXT NOT NULL)");
  initSignals(sql);
  const a=device(),b=device(),c=device();
  for(const [name,d] of [["aaa",a],["bbb",b],["ccc",c]])sql.exec("INSERT INTO names VALUES(?,?,?)",name,d.id,d.key);
  const now=Date.now(),session=randomUUID();
  function envelope(d,action,extra={},time=now){
    const value={action,sender:d.id,recipient:"",session:"",kind:"",data:"",nonce:randomUUID(),issuedAt:time,...extra};
    return {...value,signature:sign("sha256",signalPayload(value),d.privateKey).toString("base64")};
  }
  const offer=envelope(a,"send",{recipient:b.id,session,kind:"offer",data:Buffer.from("test SDP").toString("base64")});
  const call=(value,time=now)=>handleSignal(sql,transaction,value,time);
  assert.equal((await call({...offer,recipient:c.id})).status,400);
  const sent=await call(offer);assert.equal(sent.status,201);
  assert.equal((await call(offer)).status,409);
  assert.deepEqual((await call(envelope(c,"poll"))).body.signals,[]);
  const poll=await call(envelope(b,"poll"));assert.equal(poll.body.signals[0].id,sent.body.id);
  await call(envelope(c,"ack",{session:sent.body.id}));
  assert.equal((await call(envelope(b,"poll"))).body.signals.length,1);
  await call(envelope(b,"ack",{session:sent.body.id}));
  assert.deepEqual((await call(envelope(b,"poll"))).body.signals,[]);
  await call(envelope(a,"send",{recipient:b.id,session,kind:"ice",data:"YQ=="}));
  assert.deepEqual((await call(envelope(b,"poll",{},now+121000),now+121000)).body.signals,[]);
  assert.equal((await call(envelope(a,"poll"),now+121000)).status,400);
  db.close();
});
