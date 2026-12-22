import test from "node:test";
import assert from "node:assert/strict";
import { DatabaseSync } from "node:sqlite";
import { generateKeyPairSync, sign, createHash, randomUUID } from "node:crypto";
import { publicBadge, initRelay, handleRelay, relayPayload } from "../src/relay.mjs";

test("bot builder, menu, channel policy and scoped API", async () => {
  const db = new DatabaseSync(":memory:");
  const sql = { exec(q,...args) {
    const stmt = db.prepare(q);
    const rows = stmt.columns().length ? stmt.all(...args) : (stmt.run(...args),[]);
    return {toArray:()=>rows,[Symbol.iterator]:()=>rows.values()};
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
  const handle="news_bot";
  const run=(user,op,params={})=>staff(user,user,"bot:"+Buffer.from(JSON.stringify({op,handle,...params})).toString("base64url"));
  const config={title:"Новости",fallback:"?",welcome:"Добро пожаловать",words:["spam"],external:true,rules:[{trigger:"/start",answer:"Hello",button:"Начать"}]};
  assert.equal((await run(a,"create",{config})).status,200);
  assert.equal((await run(c,"create",{config})).status,409);
  assert.equal((await run(c,"save",{config,revision:1})).status,403);
  assert.equal((await run(c,"chat")).body.buttons[0].button,"Начать");
  assert.equal((await run(c,"send",{text:" /START "})).body.answer,"Hello");
  assert.equal((await run(c,"chat")).body.commands[0].trigger,"/start");
  assert.deepEqual((await run(c,"search",{handle:"НОВО"})).body.items,[{handle,title:"Новости",mine:false}]);
  assert.equal((await run(a,"search")).body.items[0].mine,true);
  assert.equal((await run(c,"delete",{revision:1})).status,403);
  const feed=(await staff(a,a,"create:"+Buffer.from("News").toString("base64url"))).body;
  const fid=sql.exec("SELECT id FROM feeds").toArray()[0].id;
  assert.equal((await run(a,"bind",{feed:fid})).status,200);
  assert.equal((await run(c,"bind",{feed:fid,handle:""})).status,403);
  const {digest,botApi,moderated,welcomeBot}=await import("../src/bots.mjs");
  assert.equal(moderated(sql,fid,"SpAm"),true);
  welcomeBot(sql,fid,c.id,now);
  assert.match(db.prepare("SELECT note FROM helper_mail WHERE dest=?").get(c.id).note,/Добро/);
  const hash=await digest("example");
  assert.equal((await run(a,"key",{hash})).status,200);
  const api=(method,args={})=>botApi(sql,hash,{method,...args},now);
  assert.equal(api("getMe").body.handle,handle);
  assert.equal(api("setCommands",{revision:1,rules:[]}).status,200);
  assert.equal(api("setCommands",{revision:1,rules:[]}).status,409);
  assert.equal((await run(c,"send",{text:"ask"})).status,409);
  assert.equal((await run(c,"send",{text:"ask",consent:true})).status,200);
  const event=api("getUpdates").body.items[0];
  assert.equal(event.person,undefined);
  assert.equal(api("reply",{id:event.id,text:"ok"}).status,200);
  assert.equal(api("reply",{id:event.id,text:"ok"}).status,404);
  await run(a,"key",{hash:""});
  assert.equal(api("getMe").status,401);
  await run(a,"key",{hash});
  assert.equal((await run(a,"delete",{revision:1})).status,409);
  assert.equal((await run(a,"delete",{revision:2})).status,200);
  assert.equal(api("getMe").status,401);
  assert.equal((await run(c,"search")).body.items.length,0);
  assert.equal(sql.exec("SELECT * FROM bot_channels").toArray().length,0);
});
