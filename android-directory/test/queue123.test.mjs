import test from "node:test";
import assert from "node:assert/strict";
import { DatabaseSync } from "node:sqlite";
import { generateKeyPairSync, sign, createHash, randomUUID } from "node:crypto";
import { initRelay, handleRelay, relayPayload } from "../src/relay.mjs";

test("queue isolation, offline backlog, retry, drain reserve, expiry", async () => {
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
  const tmp=()=>{const id=randomUUID();return "f123"+id.slice(4,14)+"8"+id.slice(15)};
  const put=(id,data="YQ==")=>call(a,"send",b.id,id,data);
  const large=Buffer.alloc(8000,77).toString("base64");
  const originalId=randomUUID();
  await put(originalId,large);
  for(let i=1;i<128;i++)assert.equal((await put(randomUUID(),large)).status,201);
  assert.equal((await put(randomUUID(),large)).body.queue,"large");
  assert.equal((await put(originalId,large)).status,201);
  now+=60001;
  for(let i=0;i<48;i++)assert.equal((await put(tmp())).status,201);
  assert.equal((await put(tmp())).body.queue,"temporary");
  const textId=randomUUID();
  assert.equal((await put(textId)).status,201);
  assert.equal((await put(textId)).status,201);
  assert.equal(db.prepare("SELECT count(*) n FROM relay_items").get().n,177);
  now+=120001;
  assert.equal((await poll(b)).item.id,originalId);
  assert.equal(db.prepare("SELECT count(*) n FROM relay_items").get().n,129);
  assert.equal(db.prepare("SELECT count(*) n FROM relay_items WHERE id=?").get(textId).n,1);
  for(let i=1;i<180;i++)assert.equal((await call(b,"quiet","","","lite")).status,200);
  assert.equal((await call(b,"poll")).status,429);
  assert.equal((await call(b,"ack",a.id,originalId)).status,200);
  assert.equal((await put(randomUUID(),large)).status,201);
  const insert=db.prepare("INSERT INTO relay_items VALUES(?,?,?,?,?,?)");
  for(let i=1;i<1024;i++)insert.run(a.id,randomUUID(),b.id,"YQ==","{}",now+60000);
  assert.equal((await put(randomUUID())).body.queue,"compact");
  assert.equal((await put(textId)).status,201);
  assert.equal((await put(tmp())).status,201);
  now+=60001;
  assert.equal((await put(randomUUID())).status,201);
});
