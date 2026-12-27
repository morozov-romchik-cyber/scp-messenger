// Called only inside the signed relay transaction. Every debit and its matching
// credit share a durable operation ID, including after the client reconnects.
export function initCredits(sql){
 for(const query of [
  "CREATE TABLE IF NOT EXISTS units995(owner TEXT PRIMARY KEY,tag TEXT NOT NULL)",
  "CREATE TABLE IF NOT EXISTS relics995(id INTEGER PRIMARY KEY AUTOINCREMENT,origin TEXT NOT NULL,period TEXT NOT NULL,owner TEXT NOT NULL,rarity INTEGER NOT NULL,price INTEGER DEFAULT 0,revision INTEGER DEFAULT 0,UNIQUE(origin,period))",
  "CREATE INDEX IF NOT EXISTS stock995 ON relics995(owner,id)",
  "CREATE INDEX IF NOT EXISTS sale995 ON relics995(price,id)",
  "CREATE TABLE IF NOT EXISTS premium_marks(owner TEXT PRIMARY KEY,mark INTEGER NOT NULL)",
  "CREATE TABLE IF NOT EXISTS helper_rewards(id TEXT PRIMARY KEY,amount INTEGER,days INTEGER,sender TEXT,until_ms INTEGER)",
  "CREATE TRIGGER IF NOT EXISTS clear_helper_reward AFTER DELETE ON helper_mail BEGIN DELETE FROM helper_rewards WHERE id=OLD.id; END",
  "CREATE INDEX IF NOT EXISTS helper_dest ON helper_mail(dest)",
  "CREATE TABLE IF NOT EXISTS shifts248(day INTEGER,owner TEXT,unit INTEGER,PRIMARY KEY(day,owner))",
  "CREATE TABLE IF NOT EXISTS sc_ops(actor TEXT,ref TEXT,command TEXT,PRIMARY KEY(actor,ref))",
  "CREATE TABLE IF NOT EXISTS sc_codes(code TEXT PRIMARY KEY,amount INTEGER,used TEXT)",
  "CREATE TABLE IF NOT EXISTS sc_gifts(serial INTEGER PRIMARY KEY AUTOINCREMENT,owner TEXT,sender TEXT,design INTEGER,stamp INTEGER)",
  "CREATE INDEX IF NOT EXISTS sc_collection ON sc_gifts(owner,serial)",
  "CREATE TABLE IF NOT EXISTS sc_premium(owner TEXT PRIMARY KEY,until_ms INTEGER)",
  "CREATE TABLE IF NOT EXISTS sc_skin_times(owner TEXT,skin INTEGER,stamp INTEGER,PRIMARY KEY(owner,skin))",
  "CREATE TABLE IF NOT EXISTS sc_settings(name TEXT PRIMARY KEY,value INTEGER)",
  "CREATE INDEX IF NOT EXISTS sc_admin_timeline ON staff_log(target,stamp)",
 ])sql.exec(query);
}
export function rewardMail(sql,dest,stamp,sender,amount,days=0,end=0){
 const id=crypto.randomUUID();
 const note=days?"Подарок Premium на "+days+" дн.":"Зачислено +"+amount+" SC";
 sql.exec("INSERT INTO helper_mail VALUES(?,?,NULL,?,?)",id,dest,note+" · "+sender,stamp);
 sql.exec("INSERT INTO helper_rewards VALUES(?,?,?,?,?)",id,amount,days,sender,end);
}
export const premiumMark=(sql,id)=>sql.exec("SELECT mark FROM premium_marks WHERE owner=?",id).toArray()[0]?.mark??0;
export const premiumEnd=(sql,id)=>sql.exec("SELECT until_ms FROM sc_premium WHERE owner=?",id).toArray()[0]?.until_ms??0;
const defaults={giftPrice:25,premiumPrice:100,shop:1,transfers:1,gifts:1,premium:1,codes:1,channels:1,posting:1,draws:1};
export function settings(rows){
 const config={...defaults};
 for(const row of rows("SELECT name,value FROM sc_settings"))config[row.name]=row.value;
 return config;
}
export function ledger({sql,rows,sender,recipient,root,rank,mask,now,data,balance,removed,personnel,deny,result,ttl}){
 if(sender!==recipient)return deny();
 const [,op,...args]=data.split(":");
 const isRoot=rank===5, cfg=settings(rows);
 const invalid=()=>result({error:"sc_invalid"},400);
 const closed=()=>result({error:"sc_closed"},409);
 const missing=()=>result({error:"missing_staff"},404);
 const user=name=>rows("SELECT fingerprint FROM names WHERE username=?",name)[0]?.fingerprint;
 const cursor=v=>/^[0-9]{1,15}$/.test(v??"");
 const save=(who,what)=>sql.exec("INSERT INTO staff_log VALUES(?,?,?,?)",sender,who,what,now);
 const day995=Math.floor(now/86400000);
 const monday=day995-(day995+3)%7;
 const month=new Date(now).toISOString().slice(0,7);
 if(op==="museum"){
  const week=rows("SELECT unit,COUNT(*) n FROM shifts248 WHERE day BETWEEN ? AND ? GROUP BY unit ORDER BY n DESC,unit",monday,day995);
  const completed=rows("SELECT COUNT(*) n FROM shifts248 WHERE owner=? AND day BETWEEN ? AND ?",sender,monday,day995)[0].n;
  const reputation=rows("SELECT COUNT(*) n FROM shifts248 WHERE owner=?",sender)[0].n;
  const clan=rows("SELECT tag FROM units995 WHERE owner=?",sender)[0]?.tag||"";
  const members=clan?rows("SELECT COUNT(*) n FROM units995 WHERE tag=?",clan)[0].n:0;
  const claimed=period=>!!rows("SELECT id FROM relics995 WHERE origin=? AND period=?",sender,period).length;
  return result({week,completed,reputation,clan,members,credits:balance(),
    weekly:completed>=3&&!claimed("w"+monday),monthly:premiumEnd(sql,sender)>now&&!claimed("m"+month),
    mine:rows("SELECT id,rarity,price,revision FROM relics995 WHERE owner=? ORDER BY id DESC LIMIT 100",sender),
    market:rows("SELECT id,rarity,price,revision FROM relics995 WHERE price>0 AND owner<>? ORDER BY price,id LIMIT 100",sender)});
 }
 if(op==="shift"){
  const day=Math.floor(now/86400000);
  const division=rows("SELECT division FROM scp_cards WHERE owner=?",sender)[0]?.division||0;
  const event=day%3;
  const challenge=(day+division)%4;
  let feedback="";
  if(args.length){
   if(!division||args[0]!==String(day)||args[1]!==String(division)||!/^[0-2]$/.test(args[2]))return result({error:"refresh"},409);
   if(Number(args[2])!==[1,2,0,1][challenge])feedback="Ответ неверный. Проверьте протокол.";
   else sql.exec("INSERT OR IGNORE INTO shifts248(day,owner,unit) VALUES(?,?,?)",day,sender,division);
  }
  const tally=rows("SELECT unit,COUNT(*) n FROM shifts248 WHERE day=? GROUP BY unit",day);
  const count=tally.reduce((s,x)=>s+x.n,0);
  const mine=rows("SELECT unit FROM shifts248 WHERE day=? AND owner=?",day,sender)[0];
  const scores=`WITH won AS (SELECT day FROM shifts248 GROUP BY day HAVING COUNT(*)>=2),
    scores AS (SELECT owner,COUNT(*) points,COUNT(DISTINCT unit) units FROM shifts248 JOIN won USING(day) GROUP BY owner)`;
  const me=rows(scores+" SELECT * FROM scores WHERE owner=?",sender)[0];
  const top=rows(scores+" SELECT username,points FROM scores JOIN names ON fingerprint=owner ORDER BY points DESC,username LIMIT 20");
  return result({day,event,division,challenge,count,feedback,submitted:mine?.unit||0,points:me?.points||0,units:me?.units||0,top,
    teams:rows("SELECT division,COUNT(*) n FROM scp_cards JOIN names ON fingerprint=owner WHERE division>0 GROUP BY division").map(t=>({...t,done:tally.find(x=>x.unit===t.division)?.n||0}))});
 }
 if(op==="history" && cursor(args[0])){
  const offset=Number(args[0]);
  return result({items:rows(`SELECT * FROM (
   SELECT stamp,amount,CASE WHEN ref LIKE 'publication:%' THEN 'Публикация' WHEN ref LIKE 'op:%' THEN substr(ref,102) ELSE 'Начисление' END label,ref FROM scp_awards WHERE owner=?
   UNION ALL SELECT stamp,amount,'Пополнение',ref FROM scp_sales WHERE owner=?
   UNION ALL SELECT coalesce((SELECT stamp FROM sc_skin_times st WHERE st.owner=scp_skins.owner AND st.skin=scp_skins.skin),0),-cost,'Оформление №'||skin,'skin'||skin FROM scp_skins WHERE owner=?)
   ORDER BY stamp DESC,ref DESC LIMIT 25 OFFSET ?`,sender,sender,sender,offset).map(({ref,...entry})=>{
     const match=/^op:([0-9a-f]{64}):([0-9a-f]{32}):От @/.exec(ref);
     if(entry.amount>0 && entry.label==="Начисление" && /^[a-f0-9]{32}$/.test(ref))return {...entry,operation:ref};
     return match && entry.amount>0 ? {...entry,source:match[1],operation:match[2]} : entry;
   }),credits:balance()});
 }
 if(op==="collection" && cursor(args[0]))return result({items:rows("SELECT serial,design,stamp,username,sender AS source FROM sc_gifts LEFT JOIN names ON fingerprint=sender WHERE owner=? ORDER BY serial DESC LIMIT 25 OFFSET ?",sender,Number(args[0]))});
 if(["lookup","activity","penalties","audit"].includes(op)&&rank<3)return deny();
 if(["penalties","audit"].includes(op)&&!(mask&32))return deny();
 if(op==="lookup" && rank>=3 && /^[0-9]{1,15}$/.test(args[0])){
  const row=rows("SELECT username FROM scp_cards JOIN names ON owner=fingerprint WHERE serial=?",Number(args[0]))[0];
  return row?result(row):missing();
 }
 if(op==="activity" && rank>=3){
  const first=Math.floor(now/86400000)-6;
  return result({first,config:cfg,items:rows("SELECT CAST((expires-?)/86400000 AS INTEGER) day,count(*) n FROM relay_receipts WHERE expires>=? GROUP BY day ORDER BY day",ttl,first*86400000+ttl)});
 }
 if((op==="penalties"||op==="audit") && rank>=3 && (mask&32)){
  const [name,before]=args;
  if(!cursor(before))return invalid();
  const target=op==="penalties"?user(name):null;
  if(op==="penalties"&&(!target||target===root))return deny();
  const where=target?" AND l.target=? AND (change='block' OR change LIKE 'block:%' OR change LIKE 'ban:%' OR change='unblock' OR change LIKE 'warn:%' OR change LIKE 'pardon%' OR change LIKE 'rejectban%')":"";
  return result({items:rows("SELECT l.rowid pos,a.username actor,t.username target,l.change,l.stamp FROM staff_log l LEFT JOIN names a ON l.actor=a.fingerprint LEFT JOIN names t ON l.target=t.fingerprint WHERE l.rowid<?"+where+" ORDER BY l.rowid DESC LIMIT 25",Number(before)||Number.MAX_SAFE_INTEGER,...(target?[target]:[]))});
 }
 if(op==="emblem"){
  if(premiumEnd(sql,sender)<=now)return deny();
  if(args.length!==1||!/^[0-6]$/.test(args[0]))return invalid();
  sql.exec("INSERT OR REPLACE INTO premium_marks VALUES(?,?)",sender,Number(args[0]));
  return result({ok:true,mark:Number(args[0])});
 }
 const ref=args.pop();
 if(!/^[a-f0-9]{32}$/.test(ref??""))return invalid();
 const old=rows("SELECT command FROM sc_ops WHERE actor=? AND ref=?",sender,ref)[0];
 if(old)return old.command===data?result({ok:true,repeat:true,credits:balance()}):result({error:"sc_conflict"},409);
 const award=(id,n,label)=>{
  sql.exec("INSERT INTO scp_awards VALUES(?,?,?,?)","op:"+sender+":"+ref+":"+label,id,n,now);
  if(n>0)rewardMail(sql,id,now,op==="transfer"?"@"+own:op==="redeem"?"Промокод":"Фонд SCP",n);
 };
 const [name,value,option]=args, amount=Number(value);
 const valid=/^[1-9][0-9]{0,5}$/.test(value??"");
 const own=rows("SELECT username FROM names WHERE fingerprint=?",sender)[0].username;
 if(op==="squad"){
  if(name==="0")sql.exec("DELETE FROM units995 WHERE owner=?",sender);
  else{
   if(!/^[A-Z0-9_]{3,16}$/.test(name))return invalid();
   sql.exec("INSERT OR REPLACE INTO units995 VALUES(?,?)",sender,name);
  }
 }else if(op==="relic"){
  if(name==="week"){
   if(rows("SELECT COUNT(*) n FROM shifts248 WHERE owner=? AND day BETWEEN ? AND ?",sender,monday,day995)[0].n<3)return deny();
  }else if(name!=="month"||premiumEnd(sql,sender)<=now)return deny();
  const period=name==="week"?"w"+monday:"m"+month;
  if(rows("SELECT id FROM relics995 WHERE origin=? AND period=?",sender,period).length)return closed();
  const draw=crypto.getRandomValues(new Uint8Array(1))[0];
  sql.exec("INSERT INTO relics995(origin,period,owner,rarity) VALUES(?,?,?,?)",sender,period,sender,draw<8?3:draw<64?2:1);
 }else if(op==="list995"||op==="buy995"){
  if(!cursor(name)||!cursor(option)||(!valid&&value!=="0"))return invalid();
  const item=rows("SELECT * FROM relics995 WHERE id=?",Number(name))[0];
  if(!item||item.revision!==Number(option))return closed();
  if(amount && (!cfg.shop||!cfg.transfers))return closed();
  if(op==="list995"){
   if(item.owner!==sender)return deny();
   sql.exec("UPDATE relics995 SET price=?,revision=revision+1 WHERE id=?",amount,item.id);
  }else{
   if(!amount||item.price!==amount||item.owner===sender||balance()<amount||removed(item.owner)||personnel(item.owner).blocked)return closed();
   award(sender,-amount,"SCP #"+item.id);award(item.owner,amount,"Продажа #"+item.id);
   sql.exec("UPDATE relics995 SET owner=?,price=0,revision=revision+1 WHERE id=?",sender,item.id);
  }
 }else if(op==="setting"){
  if(!isRoot)return deny();
  if(!Object.hasOwn(defaults,name)||!(name.endsWith("Price")?/^[1-9][0-9]{0,3}$/:/^[01]$/).test(value))return invalid();
  sql.exec("INSERT OR REPLACE INTO sc_settings VALUES(?,?)",name,amount);
  save(sender,"setting:"+name+":"+amount);
 }else if(op==="issue"||op==="redeem"){
  if(!cfg.codes)return closed();
  if(!/^[A-Z0-9]{12,32}$/.test(name))return invalid();
  const code=rows("SELECT amount,used FROM sc_codes WHERE code=?",name)[0];
  if(op==="issue"){
   if(!isRoot)return deny();
   if(!valid||code)return invalid();
   sql.exec("INSERT INTO sc_codes VALUES(?,?,NULL)",name,amount);
   save(sender,"promo:"+amount);
  }else{
   if(!code||code.used)return result({error:"sc_used"},409);
   sql.exec("UPDATE sc_codes SET used=? WHERE code=?",sender,name);
   award(sender,code.amount,"Промокод");
  }
 }else if(op==="batch"){
  if(!isRoot)return deny();
  const names=name.split(",");
  if(!valid||names.length>20||new Set(names).size!==names.length)return invalid();
  const ids=names.map(user);
  if(ids.some(id=>!id||removed(id)))return missing();
  ids.forEach((id,i)=>{award(id,amount,"Награда "+i);save(id,"reward:"+amount)});
 }else{
  if(!["transfer","gift","premium","grant"].includes(op)||!valid)return invalid();
  const id=user(name);
  if(!id||removed(id)||personnel(id).blocked)return missing();
  if(op==="grant"&&!isRoot)return deny();
  if(op!=="grant"&&balance()<amount)return result({error:"no_credits"},409);
  if(op==="transfer"){
   if(!cfg.transfers)return closed();
   if(id===sender)return invalid();
   award(sender,-amount,"Перевод @"+name);award(id,amount,"От @"+own);
  }else if(op==="gift"){
   if(!cfg.shop||!cfg.gifts||amount!==cfg.giftPrice)return closed();
   if(!/^[123]$/.test(option))return invalid();
   award(sender,-amount,"Подарок @"+name);
   sql.exec("INSERT INTO sc_gifts(owner,sender,design,stamp) VALUES(?,?,?,?)",id,sender,Number(option),now);
  }else{
   if(op==="premium"){
    if(!cfg.shop||!cfg.premium||amount!==cfg.premiumPrice)return closed();
    if(option!==undefined && (option!==id || id===sender))return missing();
    award(sender,-amount,"Premium @"+name);
   }else{
    if(amount>365)return invalid();
    save(id,"premium:"+amount);
   }
   const end=Math.max(now,premiumEnd(sql,id))+(op==="grant"?amount:30)*86400000;
   sql.exec("INSERT OR REPLACE INTO sc_premium VALUES(?,?)",id,end);
   if(op==="grant" || id!==sender)rewardMail(sql,id,now,op==="grant"?"Фонд SCP":"@"+own,0,op==="grant"?amount:30,end);
  }
 }
 sql.exec("INSERT INTO sc_ops VALUES(?,?,?)",sender,ref,data);
 return result({ok:true,credits:balance()});
}
