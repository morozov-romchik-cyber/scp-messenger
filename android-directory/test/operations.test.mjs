import test from "node:test";
import assert from "node:assert/strict";
import { DatabaseSync } from "node:sqlite";
import { generateKeyPairSync, sign, createHash, randomUUID } from "node:crypto";
import { publicBadge, initRelay, handleRelay, relayPayload } from "../src/relay.mjs";

test("temporary staff, restrictions, appeals and maintenance", async () => {
  const db = new DatabaseSync(":memory:");
  const sql = { exec(q,...args) {
    const stmt = db.prepare(q);
    const rows = stmt.columns().length ? stmt.all(...args) : (stmt.run(...args),[]);
    return {toArray:()=>rows};
  }};
  const tx = fn => { db.exec("BEGIN"); try { const r=fn(); db.exec("COMMIT"); return r; } catch(e) { db.exec("ROLLBACK"); throw e; }};
  db.exec("CREATE TABLE names (username TEXT PRIMARY KEY, fingerprint TEXT NOT NULL UNIQUE, public_key TEXT NOT NULL)");
  db.exec("CREATE TABLE posts(feed TEXT,body TEXT,stamp INTEGER)");
  initRelay(sql);
  initRelay(sql);
  for(const table of ["relay_receipts","relay_items","relay_links","relay_presence","access_codes"]){
    const plan=db.prepare("EXPLAIN QUERY PLAN DELETE FROM "+table+" WHERE expires<=?").all(1);
    assert.ok(plan.some(r=>r.detail.includes("SEARCH") && r.detail.includes(table+"_expiry")),table);
  }
  assert.match(db.prepare("EXPLAIN QUERY PLAN DELETE FROM relay_nonces WHERE owner=? AND expires<=?").get("user",1).detail,/SEARCH .*relay_owner_time/);
  function device(name) {
    const {publicKey,privateKey}=generateKeyPairSync("ec",{namedCurve:"prime256v1"});
    const key=publicKey.export({type:"spki",format:"der"});
    const id=createHash("sha256").update(key).digest("hex");
    sql.exec("INSERT INTO names VALUES(?,?,?)",name,id,key.toString("base64"));
    return {id,privateKey};
  }
  const a=device("aaa"), b=device("bbb"), c=device("ccc");
  let now=Date.now();
  function envelope(d,action,recipient="",id="",data="") {
    const body={action,sender:d.id,recipient,id,data,nonce:randomUUID(),issuedAt:now};
    return {...body,signature:sign("sha256",relayPayload(body),d.privateKey).toString("base64")};
  }
  const call = (d,action,recipient="",id="",data="") => handleRelay(sql,tx,envelope(d,action,recipient,id,data),now);
  const staff=(actor,target,action)=>handleRelay(sql,tx,envelope(actor,"staff",target.id,"",action),now,a.id);
  const encode=v=>Buffer.from(v).toString("base64url");
  const reason=encode("spam");
  const sid="a".repeat(32), mobile="privacy00:"+sid+":"+encode("Android phone");
  assert.equal((await call(c,"poll","","",mobile)).body.sessionsSupported,true);
  assert.equal((await staff(c,c,"devices")).body.devices[0].model,"Android phone");
  assert.equal((await staff(b,c,"terminate:"+sid)).status,403);
  assert.equal((await staff(c,c,"terminate:"+sid)).body.devices.length,0);
  assert.equal((await call(c,"quiet","","","lite:"+sid)).status,403);
  assert.equal((await call(c,"poll","","",mobile)).body.error,"ended_session");
  assert.equal((await call(c,"poll","","",mobile.replace(sid,"b".repeat(32)))).status,200);
  assert.equal((await staff(b,b,"credit:bbb:500:"+sid)).status,403);
  assert.equal((await staff(a,a,"credit:aaa:500:"+sid)).body.credits,500);
  assert.equal((await staff(a,a,"credit:aaa:500:"+sid)).body.credits,500);
  assert.equal((await staff(a,a,"credit:ccc:90:"+sid)).status,409);
  assert.equal((await staff(a,a,"credit:ccc:90:"+"c".repeat(32))).status,200);
  assert.equal((await staff(c,c,"foundation")).body.credits,90);
  assert.equal((await staff(b,b,"foundation")).body.credits,0);
  assert.equal((await staff(b,b,"unit:3")).body.division,3);
  assert.equal((await staff(b,b,"vault:2")).status,403);
  assert.equal((await staff(b,b,"dispatch:2:"+reason)).status,403);
  assert.equal((await staff(a,a,"dispatch:5:"+reason)).body.posts[0].body,"spam");
  assert.equal((await staff(b,b,"paid:bbb:100:receipt1")).status,403);
  assert.equal((await staff(b,b,"skin:1")).status,409);
  assert.equal((await staff(a,a,"paid:bbb:100:receipt1")).status,200);
  assert.equal((await staff(a,a,"paid:ccc:250:RECEIPT1")).status,409);
  assert.equal((await staff(b,b,"skin:1")).body.credits,50);
  assert.equal((await staff(b,b,"skin:1")).body.credits,50);
  assert.equal((await staff(b,b,"skin:3")).status,409);
  assert.equal((await call(c,"poll","","","privacy12")).body.privacySupported,true);
  assert.equal(db.prepare("SELECT hidden FROM privacy_rules WHERE owner=?").get(c.id).hidden,0);
  db.prepare("UPDATE privacy_rules SET hidden=1 WHERE owner=?").run(c.id);
  db.prepare("DELETE FROM relay_presence WHERE owner=?").run(c.id);
  await call(c,"poll");
  assert.equal(db.prepare("SELECT count(*) n FROM relay_presence WHERE owner=?").get(c.id).n,1);
  assert.equal(db.prepare("SELECT invites FROM privacy_rules WHERE owner=?").get(c.id).invites,2);
  await call(c,"poll","","","privacy00");
  assert.equal(db.prepare("SELECT count(*) n FROM relay_presence WHERE owner=?").get(c.id).n,1);
  assert.equal((await staff(c,c,"alias:"+encode("Ник"))).status,200);
  assert.equal((await staff(a,c,"inspect")).body.history[0].note,"Ник");
  assert.equal((await staff(a,b,"helper:2")).status,200);
  assert.equal((await staff(a,b,"appoint:admin:"+encode("Друг")+":5:1")).status,200);
  assert.equal((await staff(b,c,"grantxp:500")).status,403);
  assert.equal((await staff(a,c,"grantxp:100001")).status,403);
  assert.equal((await staff(a,c,"grantxp:500")).body.granted,500);
  assert.equal((await staff(a,c,"grantxp:15")).body.granted,515);
  assert.equal((await call(c,"poll")).body.granted,515);
  assert.equal((await staff(a,c,"inspect")).body.role,"user");
  assert.equal((await staff(b,c,"ban:60")).status,403);
  assert.equal((await staff(b,b,"pause:60")).status,403);
  assert.equal((await staff(b,b,"audit")).status,403);
  assert.equal((await staff(b,c,"warn:"+reason)).body.warnings.length,1);
  assert.equal((await staff(b,a,"warn:"+reason)).status,403);
  now+=300001;
  assert.equal((await staff(a,b,"inspect")).body.role,"helper");
  assert.equal((await staff(b,c,"warn:"+reason)).status,403);
  assert.equal((await staff(a,a,"penalty:2:15")).status,200);
  assert.equal((await staff(a,c,"warn:"+reason)).body.until,now+900000);
  assert.equal((await staff(c,c,"status")).status,403);
  assert.equal((await staff(c,c,"appeal:"+reason)).status,200);
  assert.equal((await staff(c,c,"appeal:"+reason)).status,409);
  const pending=(await staff(a,a,"console")).body.appeals[0];
  assert.equal((await staff(a,c,"pardon:"+pending.stamp)).status,200);
  assert.equal((await staff(c,c,"status")).status,200);
  assert.equal((await staff(a,a,"pause:15")).status,200);
  assert.equal((await call(c,"poll")).status,503);
  now+=900001;
  assert.equal((await call(c,"poll")).status,200);
});

import {metered} from "../src/meter.mjs";
test("Registry SQL counts, snapshot restore and midnight rollover",()=>{
 const db=new DatabaseSync(":memory:");
 const raw={databaseSize:4096,exec(q,...args){
   const stmt=db.prepare(q);
   const result=stmt.columns().length?stmt.all(...args):[];
   const changed=stmt.columns().length?0:stmt.run(...args).changes;
   return {rowsRead:0,rowsWritten:changed,toArray(){this.rowsRead=result.length;return result}};
 }};
 let now=0;
 const sql=metered(raw,()=>now);
 sql.tick();
 sql.exec("CREATE TABLE sample(value INTEGER)");
 sql.exec("INSERT INTO sample VALUES(1),(2)");
 sql.exec("SELECT * FROM sample").toArray();
 assert.deepEqual(sql.usage(),{reads:2,writes:2,requests:1,size:4096});
 assert.equal(metered(raw,()=>now).usage().requests,1);
 now=86400000;
 assert.equal(sql.usage().reads,0);
});
