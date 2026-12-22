import test from "node:test";
import assert from "node:assert/strict";
import { DatabaseSync } from "node:sqlite";
import { generateKeyPairSync, sign, createHash, randomUUID } from "node:crypto";
import { initRelay, handleRelay, relayPayload } from "../src/relay.mjs";

test("authenticated invitations, consent-scoped presence, offline relay and removal", async () => {
  const db = new DatabaseSync(":memory:");
  let queries400=0;
  const sql = { exec(q,...args) {
    queries400++;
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
  const poll = async d => (await call(d,"poll")).body;
  assert.equal((await call(a,"invite",b.id)).status,200);
  assert.deepEqual((await poll(b)).requests.map(x=>x.fingerprint),[a.id]);
  assert.deepEqual((await poll(c)).requests,[]);
  assert.equal((await call(c,"accept",a.id)).status,404);
  assert.deepEqual((await poll(a)).online,[]);
  assert.equal((await call(b,"accept",a.id)).status,200);
  assert.deepEqual((await poll(a)).online,[b.id]);
  assert.deepEqual((await poll(c)).online,[]);
  const rsa = generateKeyPairSync("rsa",{modulusLength:2048}).publicKey.export({type:"spki",format:"der"}).toString("base64");
  assert.equal((await call(b,"key","","",rsa)).status,200);
  now+=46000;
  assert.deepEqual((await poll(a)).online,[]);
  const id=randomUUID(), data=Buffer.from("opaque encrypted envelope").toString("base64");
  assert.equal((await call(a,"send",b.id,id,data)).status,201);
  assert.equal((await poll(c)).item,null);
  const received=(await poll(b)).item;
  assert.equal(received.id,id);
  assert.equal(received.username,"aaa");
  assert.equal((await call(b,"ack",a.id,id)).status,200);
  assert.equal((await poll(b)).item,null);
  assert.equal((await call(a,"send",b.id,id,data)).body.consumed,true);
  assert.equal((await call(b,"forget",a.id)).status,200);
  assert.deepEqual((await poll(a)).accepted,[]);
  assert.deepEqual((await poll(b)).requests,[]);
  assert.equal((await call(a,"invite",b.id)).body.state,"declined");
  // Legacy client sends before its contact invitation is accepted.
  // Server must reconcile an already authenticated conversation, without
  // accepting unrelated or explicitly declined contacts.
  assert.equal((await call(a,"key","","",rsa)).status,200);
  assert.equal((await call(c,"invite",a.id)).body.state,"pending");
  assert.deepEqual((await poll(c)).accepted,[]);
  const legacy=randomUUID();
  const cKey=generateKeyPairSync("rsa",{modulusLength:2048}).publicKey.export({type:"spki",format:"der"}).toString("base64");
  assert.equal((await call(c,"key","","",cKey)).status,200);
  assert.equal((await call(a,"send",c.id,legacy,data)).status,201);
  assert.equal((await poll(c)).item.id,legacy);
  assert.equal((await call(c,"ack",a.id,legacy)).status,200);
  assert.deepEqual((await poll(c)).accepted,[a.id]);
  assert.deepEqual((await poll(a)).accepted,[c.id]);
  assert.deepEqual((await poll(c)).online,[a.id]);
  assert.equal((await call(c,"send",a.id,randomUUID(),data)).status,201);
  assert.equal((await call(a,"invite",b.id)).body.state,"declined");
  // Two explicit invitations must also establish mutual consent.
  assert.equal((await call(b,"invite",c.id)).body.state,"pending");
  assert.equal((await call(c,"invite",b.id)).body.state,"accepted");
  assert.ok((await poll(b)).accepted.includes(c.id));
  assert.ok((await poll(c)).accepted.includes(b.id));
  const first = (await poll(a)).item;
  const next = randomUUID();
  assert.equal((await call(c,"send",a.id,next,data)).status,201);
  await call(b,"defer",c.id,first.id);
  assert.equal((await poll(a)).item.id,first.id);
  assert.equal((await call(a,"defer",c.id,first.id)).status,200);
  assert.equal((await poll(a)).item.id,next);
  await call(a,"ack",c.id,next);
  assert.equal((await poll(a)).item.id,first.id);
  assert.equal((await call(c,"send",a.id,first.id,data)).body.consumed,undefined);
  const busy=device("busy");
  const original=envelope(busy,"poll");
  assert.equal((await handleRelay(sql,tx,original,now)).status,200);
  for(let i=1;i<120;i++) assert.equal((await call(busy,"poll")).status,200);
  assert.equal((await call(busy,"poll")).status,429);
  now+=60001;
  assert.equal((await call(busy,"poll")).status,200);
  assert.equal((await handleRelay(sql,tx,original,now)).body.error,"replay");
  const hidden=await call(a,"quiet");
  assert.equal(hidden.status,200);
  assert.equal(hidden.body.item.id,first.id);
  assert.equal(hidden.body.quietSupported,true);
  assert.ok(!(await poll(c)).online.includes(a.id));
  const last=randomUUID();
  assert.equal((await call(c,"send",a.id,last,data)).status,201);
  assert.equal((await call(b,"ackNext",c.id,first.id)).body.item,null);
  assert.equal((await poll(a)).item.id,first.id);
  const chained=await call(a,"ackNext",c.id,first.id);
  assert.equal(chained.body.item.id,last);
  assert.equal((await poll(a)).item.id,last);
  assert.equal((await call(a,"ackNext",c.id,last)).body.item,null);
  queries400=0;
  await poll(a);
  const baseline=queries400;
  const ids=Array.from({length:100},(_,i)=>createHash("sha256").update("contact"+i).digest("hex"));
  for(const [i,id] of ids.entries()){
    sql.exec("INSERT INTO names VALUES(?,?,?)","contact"+i,id,"test");
    sql.exec("INSERT INTO relay_links VALUES(?,?,?,?)",a.id,id,i===99?"pending":"accepted",now+50000);
    sql.exec("INSERT INTO relay_presence VALUES(?,?)",id,now+50000);
  }
  sql.exec("INSERT INTO personnel VALUES(?,?,?,?)",ids[0],"user",1,1);
  queries400=0;
  const full=await poll(a);
  console.log("Poll SQL counts",baseline,queries400);
  assert.ok(queries400<=baseline+1);
  assert.equal(full.bans[ids[0]],-1);
  assert.equal(full.online.filter(x=>ids.includes(x)).length,98);
  assert.ok(!full.online.includes(ids[99]));
  db.close();
});

