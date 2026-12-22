// Bot identities use a separate namespace from directory keys and staff roles.
export function initBots(sql){
 sql.exec("CREATE TABLE IF NOT EXISTS bot_strikes(feed TEXT,person TEXT,strikes INTEGER,kind TEXT,until_ms INTEGER,PRIMARY KEY(feed,person))");
 sql.exec("CREATE TABLE IF NOT EXISTS bots(handle TEXT PRIMARY KEY,owner TEXT NOT NULL,config TEXT NOT NULL,secret TEXT UNIQUE,revision INTEGER NOT NULL)");
 sql.exec("CREATE INDEX IF NOT EXISTS bot_owner ON bots(owner)");
 sql.exec("CREATE TABLE IF NOT EXISTS bot_channels(feed TEXT PRIMARY KEY,handle TEXT)");
 sql.exec("CREATE INDEX IF NOT EXISTS bot_binding ON bot_channels(handle)");
 sql.exec("CREATE TABLE IF NOT EXISTS bot_events(id TEXT PRIMARY KEY,handle TEXT,person TEXT,body TEXT,stamp INTEGER)");
 sql.exec("CREATE INDEX IF NOT EXISTS bot_queue ON bot_events(handle,stamp)");
 sql.exec("CREATE INDEX IF NOT EXISTS bot_expiry ON bot_events(stamp)");
 sql.exec("CREATE INDEX IF NOT EXISTS bot_user ON bot_events(person,stamp)");
}
export async function digest(token){
 const bytes=await crypto.subtle.digest("SHA-256",new TextEncoder().encode(token));
 return Array.from(new Uint8Array(bytes),b=>b.toString(16).padStart(2,"0")).join("");
}
const ok=body=>({status:200,body});
const fail=(error="bot_invalid",status=400)=>({status,body:{error}});
const norm=s=>s.normalize("NFKC").toLowerCase().replace(/\s+/g," ").trim();
const valid=(s,n)=>typeof s==="string"&&s.length<=n&&!/[\x00-\x09\x0b-\x1f\x7f\u202a-\u202e\u2066-\u2069]/u.test(s);
function parseConfig(c){
 if(!c||!valid(c.title,36)||!c.title.trim()||!valid(c.welcome,200)||!valid(c.fallback,400)||
    !Array.isArray(c.rules)||c.rules.length>20||!Array.isArray(c.words)||c.words.length>24)return;
 const rules=[],seen=new Set();
 for(const r of c.rules){
   if(!r||!valid(r.trigger,50)||!valid(r.answer,400)||!valid(r.button,32)||!norm(r.trigger)||!r.answer.trim()||seen.has(norm(r.trigger)))return;
   rules.push({trigger:r.trigger.trim(),answer:r.answer.trim(),button:r.button.trim()});
   seen.add(norm(r.trigger));
 }
 if(!c.words.every(w=>valid(w,32)&&norm(w)))return;
 const penalty=c.penalty??"mute",minutes=c.minutes??60;
 if(!["mute","ban"].includes(penalty)||!Number.isInteger(minutes)||minutes>525600||minutes<(penalty==="ban"?0:1))return;
 const config=JSON.stringify({penalty,minutes,title:c.title.trim(),welcome:c.welcome.trim(),fallback:c.fallback.trim(),rules,words:c.words.map(norm),external:c.external===true});
 if(new TextEncoder().encode(config).length<=10000)return config;
}
const get=(sql,q,...args)=>sql.exec(q,...args).toArray()[0];
const active="NOT EXISTS(SELECT 1 FROM personnel p WHERE p.fingerprint=b.owner AND p.blocked=1) AND NOT EXISTS(SELECT 1 FROM removed_accounts r WHERE r.owner=b.owner)";
export function channelBot(sql,feed){
 const b=get(sql,"SELECT b.handle,b.config FROM bot_channels x JOIN bots b ON b.handle=x.handle JOIN feeds f ON f.id=x.feed AND f.owner=b.owner WHERE x.feed=? AND "+active,feed);
 return b&&{handle:b.handle,...JSON.parse(b.config)};
}
export function welcomeBot(sql,feed,user,now){
 const b=channelBot(sql,feed);
 if(b?.welcome){
   const f=get(sql,"SELECT title FROM feeds WHERE id=?",feed);
   sql.exec("INSERT INTO helper_mail VALUES(?,?,NULL,?,?)",crypto.randomUUID(),user,"Бот @"+b.handle+" · "+f.title+"\n"+b.welcome,now);
 }
}
export function moderated(sql,feed,text){
 const b=channelBot(sql,feed);
 return b?.words.some(word=>norm(text).includes(word));
}
export function checkDiscussion(sql,feed,person,now,text){
 const prev=get(sql,"SELECT strikes,kind,until_ms FROM bot_strikes WHERE feed=? AND person=?",feed,person);
 if(prev?.kind){
   if(!prev.until_ms||prev.until_ms>now)return {...prev,rejected:!!text};
   sql.exec("DELETE FROM bot_strikes WHERE feed=? AND person=?",feed,person);
 }
 const count=prev?.kind?0:(prev?.strikes||0);
 if(!text)return {strikes:count};
 const bot=channelBot(sql,feed);
 if(!bot?.words.some(w=>norm(text).includes(w)))return {strikes:count};
 const strikes=count+1,kind=strikes===3?(bot.penalty||"mute"):"";
 const mins=bot.minutes??60,until_ms=kind&&mins?now+mins*60000:0;
 sql.exec("INSERT OR REPLACE INTO bot_strikes VALUES(?,?,?,?,?)",feed,person,strikes,kind,until_ms);
 return {strikes,kind,until_ms,rejected:true};
}
function save(sql,b,c,rev){
 const value=parseConfig(c);
 if(!value)return fail();
 if(rev!==b.revision)return fail("bot_changed",409);
 sql.exec("UPDATE bots SET config=?,revision=revision+1 WHERE handle=?",value,b.handle);
 if(!JSON.parse(value).external)sql.exec("DELETE FROM bot_events WHERE handle=?",b.handle);
 return ok({revision:rev+1});
}
export function botStaff(sql,user,encoded,now){
 let req;
 try{req=JSON.parse(new TextDecoder("utf-8",{fatal:true}).decode(Uint8Array.from(atob(encoded.replaceAll("-","+").replaceAll("_","/")),x=>x.charCodeAt(0))))}catch{return fail()}
 if(!req||typeof req!=="object")return fail();
 const {op,handle,feed}=req;
 if(op==="search"){
   if(!valid(handle,36)||norm(handle).length<2)return fail();
   const q=norm(handle),items=[];
   for(const b of sql.exec("SELECT b.handle,b.owner,json_extract(b.config,'$.title') AS title FROM bots b WHERE "+active+" ORDER BY (b.handle=?) DESC,b.handle",q)){
     if(b.handle.includes(q)||norm(b.title).includes(q))items.push({handle:b.handle,title:b.title,mine:b.owner===user});
     if(items.length===20)break;
   }
   return ok({items});
 }
 if(op==="mine")return ok({items:sql.exec("SELECT handle,config FROM bots WHERE owner=? ORDER BY handle",user).toArray().map(b=>({handle:b.handle,title:JSON.parse(b.config).title}))});
 if(op==="bind"||op==="binding"||op==="forgive"){
   if(typeof feed!=="string"||!get(sql,"SELECT 1 FROM feeds WHERE id=? AND owner=?",feed,user))return fail("forbidden",403);
   if(op==="forgive"){
     if(typeof handle!=="string"||!/^\w{3,32}$/.test(handle))return fail();
     sql.exec("DELETE FROM bot_strikes WHERE feed=? AND person=(SELECT fingerprint FROM names WHERE username=? COLLATE NOCASE)",feed,handle);
     return ok({cleared:get(sql,"SELECT changes() n").n>0});
   }
   if(op==="binding")return ok({handle:channelBot(sql,feed)?.handle||""});
   if(handle===""){sql.exec("DELETE FROM bot_channels WHERE feed=?",feed);return ok({handle})}
 }
 if(typeof handle!=="string"||!/^[a-z][a-z0-9_]{1,24}bot$/.test(handle)||/^(scp_?|sysadmin|admin|helper|botfather)/.test(handle))return fail("bot_name");
 const b=get(sql,"SELECT * FROM bots b WHERE handle=? AND "+active,handle);
 if(op==="create"){
   if(b||get(sql,"SELECT 1 FROM bots WHERE handle=?",handle))return fail("bot_taken",409);
   if(get(sql,"SELECT count(*) n FROM bots WHERE owner=?",user).n>=10)return fail("bot_limit",409);
   const value=parseConfig(req.config);
   if(!value)return fail();
   sql.exec("INSERT INTO bots VALUES(?,?,?,NULL,1)",handle,user,value);
   return ok({revision:1});
 }
 if(!b)return fail("bot_missing",404);
 const c=JSON.parse(b.config);
 if(op==="chat"||op==="send"){
   const view={title:c.title,mine:b.owner===user,commands:c.rules.filter(r=>r.trigger.startsWith("/")).map(({trigger,button})=>({trigger,button})),external:c.external,buttons:c.rules.filter(r=>r.button).map(({trigger,button})=>({trigger,button}))};
   if(op==="chat")return ok(view);
   if(!valid(req.text,400)||!req.text.trim())return fail();
   const match=c.rules.find(r=>norm(r.trigger)===norm(req.text));
   if(match)return ok({...view,answer:match.answer});
   if(c.external&&b.secret){
     if(req.consent!==true)return fail("bot_consent",409);
     if(get(sql,"SELECT COUNT(*) n FROM bot_events WHERE person=? AND stamp>?",user,now-86400000).n>=25||
        get(sql,"SELECT COUNT(*) n FROM bot_events WHERE handle=? AND stamp>?",handle,now-86400000).n>=250)return fail("bot_limit",429);
     sql.exec("INSERT INTO bot_events VALUES(?,?,?,?,?)",crypto.randomUUID(),handle,user,req.text,now);
     return ok({...view,answer:"Сообщение передано разработчику. Ответ придёт в SCP-Helper."});
   }
   return ok({...view,answer:c.fallback||"Команда не найдена. Попробуйте /start."});
 }
 if(b.owner!==user)return fail("forbidden",403);
 if(op==="delete"){
   if(req.revision!==b.revision)return fail("bot_changed",409);
   sql.exec("DELETE FROM bot_events WHERE handle=?",handle);
   sql.exec("DELETE FROM bot_channels WHERE handle=?",handle);
   sql.exec("DELETE FROM bots WHERE handle=?",handle);
   return ok({deleted:true});
 }
 if(op==="get")return ok({config:c,revision:b.revision,hasKey:!!b.secret});
 if(op==="save")return save(sql,b,req.config,req.revision);
 if(op==="bind"){sql.exec("INSERT OR REPLACE INTO bot_channels VALUES(?,?)",feed,handle);return ok({handle})}
 if(op==="key"){
   if(typeof req.hash!=="string"||!/^([0-9a-f]{64})?$/.test(req.hash))return fail();
   if(req.hash&&get(sql,"SELECT 1 FROM bots WHERE secret=?",req.hash))return fail();
   sql.exec("UPDATE bots SET secret=? WHERE handle=?",req.hash||null,handle);
   sql.exec("DELETE FROM bot_events WHERE handle=?",handle);
   return ok({hasKey:!!req.hash});
 }
 return fail();
}
export function botApi(sql,hash,req,now){
 if(get(sql,"SELECT paused FROM controls WHERE id=1").paused>now)return fail("maintenance",503);
 const b=get(sql,"SELECT * FROM bots b WHERE secret=? AND "+active,hash);
 if(!b)return fail("unauthorized",401);
 const c=JSON.parse(b.config);
 if(req?.method==="getMe")return ok({handle:b.handle,revision:b.revision,config:c});
 if(req?.method==="setCommands")return save(sql,b,{...c,rules:req.rules},req.revision);
 if(!c.external)return fail("external_disabled",403);
 if(req?.method==="getUpdates")return ok({items:sql.exec("SELECT id,body AS text,stamp FROM bot_events WHERE handle=? AND stamp>? ORDER BY stamp LIMIT 20",b.handle,now-86400000).toArray()});
 if(req?.method==="reply"&&valid(req.text,400)&&req.text.trim()&&valid(req.id,36)){
   const e=get(sql,"SELECT person FROM bot_events WHERE id=? AND handle=? AND stamp>?",req.id,b.handle,now-86400000);
   if(!e)return fail("event_missing",404);
   sql.exec("INSERT INTO helper_mail VALUES(?,?,NULL,?,?)",crypto.randomUUID(),e.person,"Ответ бота @"+b.handle+"\n"+req.text,now);
   sql.exec("DELETE FROM bot_events WHERE id=?",req.id);
   return ok({ok:true});
 }
 return fail();
}
