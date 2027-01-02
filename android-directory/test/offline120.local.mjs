import test from "node:test";
import assert from "node:assert/strict";
import { DatabaseSync } from "node:sqlite";
import { generateKeyPairSync, sign, createHash, randomUUID } from "node:crypto";
import { initRelay, handleRelay, relayPayload } from "../src/relay.mjs";

test("two offline attachments, idempotent retry, text delivery, cache isolation and expiry", async () => {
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
  const photos=[randomUUID(),randomUUID()], text=randomUUID();
  const blocks=photos.map(()=>Array.from({length:6},()=>randomUUID()));
  for(const id of photos)assert.equal((await call(a,'send',b.id,id,'YQ==')).status,201);
  const data=Buffer.alloc(118000,77).toString('base64');
  for(const batch of [0,3])for(const photo of blocks){
    const results=await Promise.all(photo.slice(batch,batch+3).map(id=>call(a,'put998',b.id,id,data)));
    assert.deepEqual(results.map(r=>r.status),[201,201,201]);
  }
  assert.equal((await call(a,'put998',b.id,blocks[0][1],data)).status,201);
  assert.equal((await call(a,'send',b.id,text,'Yg==')).status,201);
  assert.equal(db.prepare('select count(*) n from relay_items').get().n,3);
  assert.equal(db.prepare('select count(*) n from cache998').get().n,12);
  now+=600000;
  for(const id of [...photos,text]){
    assert.equal((await poll(b)).item.id,id);
    assert.equal((await call(b,'ack',a.id,id)).status,200);
  }
  for(const id of blocks.flat())assert.equal((await call(b,'get998',a.id,id)).body.data,data);
  assert.equal((await call(c,'get998',a.id,blocks[0][0])).status,404);
  // 3 x 88000 verified bytes is 51% of this file. Omit block 3,
  // then replay the same upload after a simulated lost acknowledgement.
  const source=Buffer.alloc(515000);
  for(let i=0;i<source.length;i++)source[i]=i%251;
  const keys=Array.from({length:6},()=>randomUUID());
  const put=i=>call(a,"put998",b.id,keys[i],source.subarray(i*88000,(i+1)*88000).toString("base64"));
  const get=i=>call(b,"get998",a.id,keys[i]);
  for(const i of [0,1,2,4,5])assert.equal((await put(i)).status,201);
  const bytes=[];
  const readBlock=async i=>{
    const row=await get(i);
    assert.equal(row.status,200);
    bytes.push(Buffer.from(row.body.data,"base64"));
  };
  for(const i of [0,1,2])await readBlock(i);
  assert.equal(Math.floor(100*Buffer.concat(bytes).length/source.length),51);
  assert.equal((await get(3)).status,404);
  assert.equal((await put(3)).status,201);
  assert.equal((await put(3)).status,201);
  for(const i of [3,4,5])await readBlock(i);
  assert.deepEqual(Buffer.concat(bytes),source);
  assert.equal(db.prepare("select count(*) n from cache998").get().n,18);
  now+=86400000;
  assert.equal((await call(b,'get998',a.id,blocks[0][0])).status,404);
});
