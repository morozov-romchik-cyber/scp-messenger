import test from "node:test";
import assert from "node:assert/strict";
import { DatabaseSync } from "node:sqlite";
import { generateKeyPairSync, sign, createHash, randomUUID } from "node:crypto";
import { initRelay, handleRelay, relayPayload } from "../src/relay.mjs";

test("Android wire format: bidirectional messages, delivery and read receipts", async () => {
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
  const poll = async d => (await call(d,"poll")).body;
  const {execFileSync}=await import('node:child_process');
  const {verify,createPublicKey}=await import('node:crypto');
  const cryptoBox = (mode,key,aad,data)=>execFileSync('python',['-c',`
import json,sys,base64,os
from cryptography.hazmat.primitives.asymmetric import padding
from cryptography.hazmat.primitives import hashes,serialization
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
mode,key,aad,data=json.load(sys.stdin)
pad=padding.OAEP(mgf=padding.MGF1(hashes.SHA1()),algorithm=hashes.SHA256(),label=None)
if mode=="encrypt":
 k,iv=os.urandom(32),os.urandom(12)
 w=serialization.load_der_public_key(base64.b64decode(key)).encrypt(k,pad)
 print(base64.b64encode(w+iv+AESGCM(k).encrypt(iv,data.encode(),aad.encode())).decode())
else:
 b=base64.b64decode(data)
 k=serialization.load_der_private_key(base64.b64decode(key),None).decrypt(b[:256],pad)
 print(AESGCM(k).decrypt(b[256:268],b[268:],aad.encode()).decode())
`],{input:JSON.stringify([mode,key,aad,data])}).toString().trim()
  for(const d of [a,b,c]){
    const pair=generateKeyPairSync("rsa",{modulusLength:2048});
    d.secret=pair.privateKey.export({type:"pkcs8",format:"der"}).toString('base64');
    const pub=pair.publicKey.export({type:"spki",format:"der"}).toString("base64");
    assert.equal((await call(d,"key","","",pub)).status,200);
  }
  function check(proof,key,expected){
    const bytes=Buffer.from(key,'base64');
    assert.equal(createHash('sha256').update(bytes).digest('hex'),expected);
    assert.ok(verify('sha256',relayPayload(proof),createPublicKey({key:bytes,type:'spki',format:'der'}),Buffer.from(proof.signature,'base64')));
  }
  async function exchange(x,y,body,id=randomUUID(),capture=null){
    const {proof,key}=(await call(x,"get",y.id)).body;
    check(proof,key,y.id);
    const aad=["scp-envelope-v1",x.id,y.id,id].join("\n");
    const data=cryptoBox('encrypt',proof.data,aad,JSON.stringify(body));
    assert.ok(data.length<=180000); assert.equal((await call(x,"send",y.id,id,data)).status,201);
    const item=(await poll(y)).item;
    assert.equal(item.id,id);
    check({...item,action:'send',...JSON.parse(item.signature)},item.key,x.id);
    const decoded=JSON.parse(cryptoBox('decrypt',y.secret,aad,item.data));assert.deepEqual(decoded,body); if(capture)capture(decoded);
    assert.equal((await call(y,'ack',x.id,id)).status,200);
    assert.equal((await poll(y)).item,null);
    return id;
  }
  for(const [x,y] of [[a,b],[b,a]]){
    const target=await exchange(x,y,{kind:"text",body:"Привет 👋",time:now});
    await exchange(y,x,{kind:"receipt",target});
    const read=await exchange(y,x,{kind:"control",body:JSON.stringify({op:"read",target}),time:now});
    await exchange(x,y,{kind:"receipt",target:read});
  }
  // Simulated attachment bytes. This checks transport and reassembly only.
  for(const bytes of [Buffer.alloc(5001,11),Buffer.alloc(88000,255)]) {
    const audio=bytes.toString("base64").replaceAll("+","-").replaceAll("/","_");
    const target=await exchange(a,b,{kind:"voice",body:"voice-123.m4a",time:now,audio});
    await exchange(b,a,{kind:"receipt",target});
  }
  const clip=Buffer.alloc(392190).map((_,i)=>i%251), target=randomUUID(), blocks=[];
  assert.equal(Math.ceil(clip.length/88000),5);
  for(const index of [0,2,1,4,3]){
    const uuid=createHash("md5").update("scp-clip-v1:"+target+":"+index).digest();
    uuid[6]=uuid[6]&15|48;uuid[8]=uuid[8]&63|128;
    const id=uuid.toString("hex").replace(/(.{8})(.{4})(.{4})(.{4})(.{12})/,"$1-$2-$3-$4-$5");
    const block=clip.subarray(index*88000,(index+1)*88000).toString('base64').replaceAll("+","-").replaceAll("/","_");
    await exchange(a,b,{kind:"clip",target,body:"round-123.mp4",index,size:clip.length,time:now,block},id,decoded=>{
        blocks[decoded.index]=Buffer.from(decoded.block,"base64url");
    });
  }
  assert.ok(Buffer.concat(blocks).equals(clip));
  await exchange(b,a,{kind:"receipt",target});
  console.log("Video round trip OK, 5 blocks, bytes",clip.length);
  await exchange(a,b,{kind:"typing",time:now});
  await exchange(a,b,{kind:"profileRequest"});
  await exchange(b,a,{kind:"profile",card:{username:"bbb",name:"Тест",description:"Работает 👋",avatar:Buffer.alloc(8192,63).toString("base64"),showcase:{emoji:"🧪",portraitLoop:Buffer.alloc(23500,42).toString("base64"),coverLoop:Buffer.alloc(23500,53).toString("base64")}}});
  console.log("Typing, request and profile with avatar bytes round trip OK");
  for (const n of [0,1,88000,88001,176019]) {
    const file=Buffer.alloc(n,42);
    const hash=x=>createHash("sha256").update(x).digest("base64");
    const id=await exchange(a,b,{kind:"offer",body:"doc.bin",size:n,hash:hash(file),time:now,username:"aaa"});
    const got=[];
    for (let offset=0;offset<Math.max(n,1);offset+=88000){
      await exchange(b,a,{kind:"pull",target:id,offset});
      const bytes=file.subarray(offset,offset+88000).toString("base64url");
      await exchange(a,b,{kind:"part",target:id,offset,bytes},randomUUID(),d=>got.push(Buffer.from(d.bytes,"base64url")));
    }
    assert.equal(hash(Buffer.concat(got)),hash(file));
    console.log("Attachment OK",n);
    now+=62000;
  }
  const info={title:"Группа",seed:randomUUID(),members:[a.id,b.id,c.id].sort().join(","),sender:a.id,text:"Тест"};
  for(const recipient of [b,c]){
    const target=await exchange(a,recipient,{kind:"fanout",body:JSON.stringify(info),time:now});
    await exchange(recipient,a,{kind:"receipt",target});
  }
  for(const mode of ["audio","video","data"]){
    const packet={kind:"rtc",call:randomUUID(),video:mode==="video",direct:mode==="data",time:now};
    await exchange(a,b,{...packet,event:"offer",sdp:"v=0 test"});
    await exchange(b,a,{...packet,event:"answer",sdp:"v=0 test"});
    await exchange(b,a,{...packet,event:"end",sdp:""});
  }
  console.log("Group envelopes and WebRTC signalling transport OK");
  db.close();
});
