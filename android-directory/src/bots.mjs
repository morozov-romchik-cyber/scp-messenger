// Bot identities use a separate namespace from directory keys and staff roles.
export function initBots(sql){
 sql.exec("CREATE TABLE IF NOT EXISTS bot_audience(handle TEXT,person TEXT,sub INTEGER DEFAULT 0,uses INTEGER DEFAULT 0,PRIMARY KEY(handle,person))");
 sql.exec("CREATE TABLE IF NOT EXISTS bot_art(handle TEXT PRIMARY KEY,avatar TEXT DEFAULT '',cover TEXT DEFAULT '',sent INTEGER DEFAULT 0)");
 sql.exec("CREATE TABLE IF NOT EXISTS mod_log(feed TEXT,person TEXT,actor TEXT,reason TEXT,strikes INTEGER,kind TEXT,until_ms INTEGER,stamp INTEGER)");
 sql.exec("CREATE INDEX IF NOT EXISTS mod_feed ON mod_log(feed,stamp)");
 sql.exec("CREATE TABLE IF NOT EXISTS mod_rate(feed TEXT,person TEXT,recent TEXT,PRIMARY KEY(feed,person))");
 sql.exec("CREATE TABLE IF NOT EXISTS bot_strikes(feed TEXT,person TEXT,strikes INTEGER,kind TEXT,until_ms INTEGER,PRIMARY KEY(feed,person))");
 sql.exec("CREATE TABLE IF NOT EXISTS bots(handle TEXT PRIMARY KEY,owner TEXT NOT NULL,config TEXT NOT NULL,secret TEXT UNIQUE,revision INTEGER NOT NULL)");
 sql.exec("CREATE TRIGGER IF NOT EXISTS bot_cleanup AFTER DELETE ON bots BEGIN DELETE FROM bot_art WHERE handle=OLD.handle; DELETE FROM bot_audience WHERE handle=OLD.handle; END");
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
   if(!valid(r.parent??"",50))return;
   rules.push({parent:(r.parent??"").trim(),trigger:r.trigger.trim(),answer:r.answer.trim(),button:r.button.trim()});
   seen.add(norm(r.trigger));
 }
 if(!c.words.every(w=>valid(w,32)&&norm(w)))return;
 const penalty=c.penalty??"mute",minutes=c.minutes??60;
 if(!["mute","ban"].includes(penalty)||!Number.isInteger(minutes)||minutes>525600||minutes<(penalty==="ban"?0:1))return;
 const limit=c.limit??3;
 if(!Number.isInteger(limit)||limit<1||limit>10)return;
 const description=c.description??"",intro=c.intro??"";
 if(!valid(description,240)||!valid(intro,400))return;
 for(const r of rules){
   let node=r,depth=0;
   while(node.parent){
     node=rules.find(x=>norm(x.trigger)===norm(node.parent));
     if(!node||!node.button||++depth>rules.length)return;
   }
 }
 const config=JSON.stringify({description,intro,limit,spam:c.spam===true,flood:c.flood===true,raid:c.raid===true,links:c.links===true,ads:c.ads===true,exempt:c.exempt!==false,penalty,minutes,title:c.title.trim(),welcome:c.welcome.trim(),fallback:c.fallback.trim(),rules,words:c.words.map(norm),external:c.external===true});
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
function audit(sql,feed,person,actor,reason,strikes,kind,until,now){
 sql.exec("INSERT INTO mod_log VALUES(?,?,?,?,?,?,?,?)",feed,person,actor,reason,strikes,kind,until,now);
 sql.exec("DELETE FROM mod_log WHERE rowid IN (SELECT rowid FROM mod_log WHERE feed=? ORDER BY stamp DESC,rowid DESC LIMIT -1 OFFSET 100)",feed);
}
function clearPenalty(sql,feed,person,actor,now){
 sql.exec("DELETE FROM bot_strikes WHERE feed=? AND person=?",feed,person);
 const cleared=get(sql,"SELECT changes() n").n>0;
 sql.exec("DELETE FROM mod_rate WHERE feed=? AND person=?",feed,person);
 if(cleared)audit(sql,feed,person,actor,"Ограничения сняты",0,"",0,now);
 return cleared;
}
function current(sql,feed,person,now){
 const row=get(sql,"SELECT strikes,kind,until_ms FROM bot_strikes WHERE feed=? AND person=?",feed,person);
 if(row?.kind&&row.until_ms&&row.until_ms<=now){
   sql.exec("DELETE FROM bot_strikes WHERE feed=? AND person=?",feed,person);
   return {strikes:0};
 }
 return row||{strikes:0};
}
function strike(sql,feed,person,actor,now,bot,reason,forced="",minutes=bot.minutes??60){
 const before=current(sql,feed,person,now),limit=bot.limit??3;
 if(before.kind)return {...before,limit,rejected:true,notice:"Участник уже ограничен"};
 const strikes=forced?limit:Math.min(limit,before.strikes+1);
 const kind=forced||(strikes>=limit?(bot.penalty||"mute"):"");
 const until_ms=kind&&minutes?now+minutes*60000:0;
 sql.exec("INSERT OR REPLACE INTO bot_strikes VALUES(?,?,?,?,?)",feed,person,strikes,kind,until_ms);
 audit(sql,feed,person,actor,reason,strikes,kind,until_ms,now);
 return {strikes,limit,kind,until_ms,rejected:true,reason};
}
export function checkDiscussion(sql,feed,person,now,text,owner=false,editor=false){
 const prev=current(sql,feed,person,now);
 if(prev.kind)return {...prev,rejected:!!text,limit:prev.strikes};
 if(!text&&!prev.strikes)return prev;
 const bot=channelBot(sql,feed);
 const state={...prev,limit:bot?.limit??3};
 if(!text)return state;
 if(/^\/(warn|mute|ban|unban)(?:\s|$)/i.test(text)){
   const stop=notice=>({...state,rejected:true,notice});
   if(!owner)return stop("Команды доступны только владельцу канала");
   if(!bot)return stop("Сначала подключите бота-модератора");
   const m=/^\/(warn|mute|ban|unban)\s+@?(\w{3,32})(?:\s+(\d{1,6}))?$/i.exec(text);
   if(!m)return stop("Пример команды /mute @username 60");
   const cmd=m[1].toLowerCase(),minutes=Number(m[3]??(cmd==="ban"?0:60));
   if(minutes>525600||(cmd==="mute"&&!minutes)||(m[3]&&["warn","unban"].includes(cmd)))return stop("Укажите корректный срок в минутах");
   const target=get(sql,"SELECT fingerprint id FROM names JOIN subscribers ON owner=fingerprint WHERE feed=? AND username=? COLLATE NOCASE",feed,m[2])?.id;
   if(!target)return stop("Участник не найден");
   if(cmd==="unban")return stop(clearPenalty(sql,feed,target,person,now)?"Ограничения сняты":"Нет ограничений");
   if(person===target||(bot.exempt!==false&&get(sql,"SELECT 1 FROM editors LEFT JOIN privileges USING(feed,person) WHERE feed=? AND person=? AND (coalesce(flags,3) & 2)<>0",feed,target)))return stop("Нельзя ограничить администратора");
   const r=strike(sql,feed,target,person,now,bot,"/"+cmd,cmd==="warn"?"":cmd,cmd==="warn"?(bot.minutes??60):minutes);
   return stop(r.notice||("@"+m[2]+" · "+(r.kind==="mute"?"Мут":r.kind==="ban"?"Бан":"Предупреждение "+r.strikes+"/"+r.limit)));
 }
 if(!bot||((owner||editor)&&bot.exempt!==false))return state;
 if(bot.raid&&get(sql,"SELECT 1 FROM arrivals WHERE feed=? AND person=? AND stamp>? AND (SELECT count(*) FROM arrivals WHERE feed=? AND stamp>?)>=5",feed,person,now-60000,feed,now-60000))
   return {...state,rejected:true,notice:"Защита от рейда · повторите отправку через минуту"};
 const clean=norm(text).replace(/[\u200b-\u200f\ufeff]/gu,"");
 let reason=bot.words.some(w=>clean.includes(w))?"Стоп-слово":
   bot.links&&/(?:https?:\/\/|www\.|(?:[\p{L}\d-]+\.)+(?:[a-z]{2,24}|рф)(?![\p{L}\d]))/u.test(clean)?"Ссылка":
   bot.ads&&/(?:быстрый заработок|заработок без вложений|подпишись на мой канал|купить рекламу|промокод на скидку|easy money)/u.test(clean)?"Реклама":"";
 if(!reason&&(bot.flood||bot.spam)){
   const recent=JSON.parse(get(sql,"SELECT recent FROM mod_rate WHERE feed=? AND person=?",feed,person)?.recent||"[]").filter(([t])=>t>now-30000);
   let tag=0;
   for(let i=0;i<clean.length;i++)tag=(Math.imul(tag,31)+clean.charCodeAt(i))|0;
   if(bot.spam&&recent.filter(([,v])=>v===tag).length>=2)reason="Повтор сообщения";
   else if(bot.flood&&recent.filter(([t])=>t>now-10000).length>=5)reason="Флуд";
   if(!reason)sql.exec("INSERT OR REPLACE INTO mod_rate VALUES(?,?,?)",feed,person,JSON.stringify([...recent,[now,tag]].slice(-30)));
 }
 return reason?strike(sql,feed,person,null,now,bot,reason):state;
}
function save(sql,b,c,rev){
 const value=parseConfig(c);
 if(!value)return fail();
 if(rev!==b.revision)return fail("bot_changed",409);
 sql.exec("UPDATE bots SET config=?,revision=revision+1 WHERE handle=?",value,b.handle);
 if(!JSON.parse(value).external)sql.exec("DELETE FROM bot_events WHERE handle=?",b.handle);
 return ok({revision:rev+1});
}
function stats(sql,h){
 return get(sql,"SELECT count(*) users,coalesce(sum(uses),0) messages,coalesce(sum(sub),0) subscribers FROM bot_audience WHERE handle=?",h);
}
function broadcast(sql,h,text,now){
 if(!valid(text,400)||!text.trim())return fail();
 if((get(sql,"SELECT sent FROM bot_art WHERE handle=?",h)?.sent||0)>now-3600000)return fail("bot_limit",429);
 const count=stats(sql,h).subscribers;
 if(!count)return ok({sent:0});
 sql.exec("INSERT INTO helper_mail SELECT lower(hex(randomblob(16))),person,NULL,?,? FROM bot_audience WHERE handle=? AND sub=1","Рассылка @"+h+"\n"+text.trim(),now,h);
 sql.exec("INSERT INTO bot_art(handle,sent) VALUES(?,?) ON CONFLICT(handle) DO UPDATE SET sent=excluded.sent",h,now);
 return ok({sent:count});
}
function render(sql,user,text){
 return text.replace(/\{(username|balance)\}/g,(_,k)=>k==="username"?get(sql,"SELECT username FROM names WHERE fingerprint=?",user)?.username||"":
 get(sql,"SELECT coalesce((SELECT sum(amount) FROM scp_awards WHERE owner=?),0)+coalesce((SELECT sum(amount) FROM scp_sales WHERE owner=?),0)-coalesce((SELECT sum(cost) FROM scp_skins WHERE owner=?),0) n",user,user,user).n);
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
 if(op==="bind"||op==="binding"||op==="forgive"||op==="history"){
   if(typeof feed!=="string"||!get(sql,"SELECT 1 FROM feeds WHERE id=? AND owner=?",feed,user))return fail("forbidden",403);
   if(op==="history")return ok({items:sql.exec("SELECT m.reason,m.kind,m.strikes,m.stamp,m.until_ms,n.username,a.username actor FROM mod_log m LEFT JOIN names n ON n.fingerprint=m.person LEFT JOIN names a ON a.fingerprint=m.actor WHERE m.feed=? ORDER BY m.stamp DESC,m.rowid DESC LIMIT 100",feed).toArray()});
   if(op==="forgive"){
     if(typeof handle!=="string"||!/^\w{3,32}$/.test(handle))return fail();
     const id=get(sql,"SELECT fingerprint id FROM names WHERE username=? COLLATE NOCASE",handle)?.id;
     return ok({cleared:!!id&&clearPenalty(sql,feed,id,user,now)});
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
 if(op==="subscribe"){
   if(typeof req.enabled!=="boolean")return fail();
   sql.exec("INSERT INTO bot_audience(handle,person,sub) VALUES(?,?,?) ON CONFLICT(handle,person) DO UPDATE SET sub=excluded.sub",handle,user,Number(req.enabled));
   return ok({subscribed:req.enabled});
 }
 if(op==="chat"||op==="send"){
   const root=c.rules.filter(r=>r.button&&!r.parent);

   const view={title:c.title,mine:b.owner===user,commands:c.rules.filter(r=>r.trigger.startsWith("/")).map(({trigger,button})=>({trigger,button})),external:c.external,buttons:root.map(({trigger,button})=>({trigger,button}))};
   if(op==="chat")return ok({...view,...get(sql,"SELECT avatar,cover FROM bot_art WHERE handle=?",handle),description:c.description||"",intro:render(sql,user,c.intro||""),subscribed:!!get(sql,"SELECT sub FROM bot_audience WHERE handle=? AND person=?",handle,user)?.sub});
   if(!valid(req.text,400)||!req.text.trim())return fail();
   const match=c.rules.find(r=>norm(r.trigger)===norm(req.text));
   const record=()=>sql.exec("INSERT INTO bot_audience(handle,person,uses) VALUES(?,?,1) ON CONFLICT(handle,person) DO UPDATE SET uses=uses+1",handle,user);
   if(match){
     record();
     const children=c.rules.filter(r=>r.button&&r.parent&&norm(r.parent)===norm(match.trigger));
     return ok({...view,buttons:(children.length?children:root).map(({trigger,button})=>({trigger,button})),nested:!!children.length,answer:render(sql,user,match.answer)});
   }
   if(c.external&&b.secret){
     if(req.consent!==true)return fail("bot_consent",409);
     if(get(sql,"SELECT COUNT(*) n FROM bot_events WHERE person=? AND stamp>?",user,now-86400000).n>=25||
        get(sql,"SELECT COUNT(*) n FROM bot_events WHERE handle=? AND stamp>?",handle,now-86400000).n>=250)return fail("bot_limit",429);
     record();sql.exec("INSERT INTO bot_events VALUES(?,?,?,?,?)",crypto.randomUUID(),handle,user,req.text,now);
     return ok({...view,answer:"Сообщение передано разработчику. Ответ придёт в SCP-Helper."});
   }
   record();return ok({...view,answer:render(sql,user,c.fallback)||"Команда не найдена. Попробуйте /start."});
 }
 if(b.owner!==user)return fail("forbidden",403);
 if(op==="delete"){
   if(req.revision!==b.revision)return fail("bot_changed",409);
   sql.exec("DELETE FROM bot_events WHERE handle=?",handle);
   sql.exec("DELETE FROM bot_channels WHERE handle=?",handle);
   sql.exec("DELETE FROM bots WHERE handle=?",handle);
   return ok({deleted:true});
 }
 if(op==="broadcast")return broadcast(sql,handle,req.text,now);
 if(op==="art"){
   const field=req.field;
   if(!["avatar","cover"].includes(field)||typeof req.image!=="string"||! /^(?:_9j_[a-zA-Z0-9_-]{1,7996})?$/.test(req.image))return fail();
   sql.exec("INSERT INTO bot_art(handle,"+field+") VALUES(?,?) ON CONFLICT(handle) DO UPDATE SET "+field+"=excluded."+field,handle,req.image);
   return ok({saved:true});
 }
 if(op==="get")return ok({...get(sql,"SELECT avatar,cover FROM bot_art WHERE handle=?",handle),stats:stats(sql,handle),config:c,revision:b.revision,hasKey:!!b.secret});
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
 if(req?.method==="getStats")return ok(stats(sql,b.handle));
 if(req?.method==="broadcast")return broadcast(sql,b.handle,req.text,now);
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
