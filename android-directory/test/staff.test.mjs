import test from "node:test";
import assert from "node:assert/strict";
import { DatabaseSync } from "node:sqlite";
import { generateKeyPairSync, sign, createHash, randomUUID } from "node:crypto";
import { initRelay, handleRelay, relayPayload } from "../src/relay.mjs";

test("directory roles, clearance, protected owner and moderation", async () => {
  const db = new DatabaseSync(":memory:");
  const sql = { exec(q,...args) {
    const stmt = db.prepare(q);
    const rows = stmt.columns().length ? stmt.all(...args) : (stmt.run(...args),[]);
    return {toArray:()=>rows};
  }};
  const tx = fn => { db.exec("BEGIN"); try { const r=fn(); db.exec("COMMIT"); return r; } catch(e) { db.exec("ROLLBACK"); throw e; }};
  db.exec("CREATE TABLE names (username TEXT PRIMARY KEY, fingerprint TEXT NOT NULL UNIQUE, public_key TEXT NOT NULL)");
  initRelay(sql);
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
  assert.equal((await staff(c,b,"block")).status,403);
  assert.equal((await staff(a,b,"moderator:4")).body.role,"moderator");
  assert.equal((await staff(b,a,"block")).status,403);
  assert.equal((await staff(b,c,"admin:5")).status,403);
  assert.equal((await staff(b,c,"block")).body.blocked,1);
  assert.equal((await call(c,"poll")).status,403);
  assert.equal((await staff(a,c,"unblock")).body.blocked,0);
  assert.equal((await call(c,"poll")).status,200);
  assert.equal((await staff(a,c,"inspect")).body.log.length,2);
  assert.equal((await staff(a,b,"admin:4")).body.clearance,4);
  assert.equal((await staff(b,c,"helper:5")).status,403);
  assert.equal((await staff(b,c,"helper:3")).status,200);
  assert.equal((await staff(c,c,"inspect")).status,403);
  for (const role of ["moderator","admin","user"]) {
    assert.equal((await staff(a,b,role+":3")).status,200);
    const probe=await staff(b,b,"inspect");
    if(role==="user") assert.equal(probe.status,403);
    else {
      assert.equal(probe.body.actor,role);
      assert.equal(probe.body.role,role);
      assert.equal(probe.body.blocked,0);
    }
  }
  assert.equal((await staff(a,a,"inspect")).body.actor,"sysadmin");
  const inspect=root=>handleRelay(sql,tx,envelope(a,"staff",a.id,"","inspect"),now,root);
  assert.equal((await inspect(a.id.toUpperCase().match(/.{4}/g).join(" "))).body.actor,"sysadmin");
  assert.equal((await inspect("invalid")).body.error,"owner_unconfigured");
  assert.equal((await inspect(c.id)).status,403);
  const send=(op)=>op+":"+Buffer.from("Проверка").toString("base64url");
  assert.equal((await staff(b,b,"stats")).status,403);
  assert.equal((await staff(b,b,send("alert"))).status,403);
  assert.equal((await staff(b,b,send("report"))).status,200);
  const ticket=(await staff(a,a,"reports")).body.items[0];
  assert.equal(ticket.detail,"Проверка");
  assert.equal((await staff(a,a,"close:"+ticket.id)).status,200);
  assert.equal((await staff(a,a,"stats")).body.users,3);
  assert.ok((await staff(a,a,"audit")).body.items.length);
  assert.equal((await staff(a,a,"people:0")).body.items.length,3);
  assert.equal((await staff(b,a,"metrics")).status,403);
  assert.equal((await staff(b,b,"reset:all")).status,403);
  sql.exec("INSERT INTO relay_receipts VALUES(?,?,?,?)",a.id,"probe",b.id,now+604800000);
  now++;
  assert.equal((await staff(a,b,"metrics")).body.received,1);
  assert.equal((await staff(a,a,"reset:top")).status,200);
  const stats=(await staff(a,a,"stats")).body;
  assert.equal(stats.top.length,0);
  assert.equal(stats.packets,1);
  assert.equal((await staff(a,a,"reset:all")).status,200);
  assert.equal((await staff(a,a,"stats")).body.packets,0);
  assert.equal((await staff(a,b,"metrics")).body.received,0);
  assert.equal((await staff(a,a,"audit")).body.items[0].change,"reset:all");
  assert.equal(sql.exec("SELECT * FROM relay_receipts").toArray().length,1);
  sql.exec("DELETE FROM relay_receipts WHERE id='probe'");
  assert.ok((await staff(a,a,"roster")).body.items.length);
  assert.equal((await staff(a,a,send("alert"))).status,200);
  assert.equal((await call(b,"poll")).body.bulletin.detail,"Проверка");
  assert.equal((await staff(a,b,"block:1")).body.blocked,1);
  assert.equal((await call(b,"poll")).status,403);
  now+=3600001;
  assert.equal((await call(b,"poll")).status,200);
  const encode=text=>Buffer.from(text).toString("base64url");
  const feed=(await staff(a,a,"create:"+encode("SCP"))).body.id;
  assert.ok(feed);
  const code=(await staff(a,a,"code:"+feed)).body.code;
  assert.equal((await staff(b,b,"join:"+code)).status,200);
  assert.equal((await staff(c,c,"join:"+code)).status,404);
  assert.equal((await staff(b,b,"post:"+feed+":"+encode("test"))).status,403);
  await staff(a,a,"post:"+feed+":"+encode("test"));
  assert.equal((await staff(b,b,"read:"+feed)).body.items[0].body,"test");
  await staff(a,b,"ban:17");
  assert.equal((await call(b,"poll")).body.until,now+17*60000);
  now+=17*60000;
  assert.equal((await call(b,"poll")).status,200);
  await staff(a,b,"ban:-1");
  assert.equal((await call(b,"poll")).body.until,-1);
  await staff(a,b,"unblock");
  assert.equal((await staff(b,b,"wipe")).status,403);
  assert.equal((await staff(a,a,"wipe")).status,200);
  assert.equal((await call(b,"poll")).body.wipe,now);
  assert.equal((await staff(a,a,"erase")).status,403);
  assert.equal((await staff(a,b,"erase")).status,200);
  assert.equal((await call(b,"poll")).body.error,"removed");
  db.close();
});
