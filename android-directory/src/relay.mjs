import {premiumMark,rewardMail,initCredits,ledger,premiumEnd,settings} from "./credits.mjs";
import {initBots,botStaff,welcomeBot,checkDiscussion} from "./bots.mjs";
import { derToRaw } from "./protocol.mjs";
const fp=/^[0-9a-f]{64}$/;
export function ownerFingerprint(value) {
  const normalized=String(value??"").replace(/[\s:-]/g,"").toLowerCase();
  return fp.test(normalized)?normalized:null;
}
const uuid=/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
const ttl=7*86400000;
// The authenticated id marks only short-lived, regenerable file / presence packets.
// Version 8 is distinct from legacy v3 chunk and v4 message ids.
const temporary123="f123????-????-8???-????-????????????";
const queues123=[
 {name:"temporary",where:"id GLOB '"+temporary123+"'",limit:48},
 {name:"large",where:"id NOT GLOB '"+temporary123+"' AND length(data)>8192",limit:128},
 {name:"compact",where:"id NOT GLOB '"+temporary123+"' AND length(data)<=8192",limit:1024}
];
const perMinute123=180, drainReserve123=30;
const b64=/^[A-Za-z0-9+/]+={0,2}$/;
const bytes=s=>Uint8Array.from(atob(s),x=>x.charCodeAt(0));
const result=(body,status=200)=>({body,status});
function badgeName(data){
        let title;
        try{title=new TextDecoder("utf-8",{fatal:true}).decode(bytes(data.split(":")[2].replaceAll("-","+").replaceAll("_","/"))).normalize("NFKC").trim().replace(/ +/g," ")}
        catch{return null}
        const slug=title.toLowerCase().replace(/[ _.-]/g,"");
        if(!/^[\p{L}\p{N}][\p{L}\p{N} ._-]{0,23}$/u.test(title)||["admin","moderator","helper","user","sysadmin","systemadmin","scphelper","админ","модератор","администратор","сисадмин","системныйадминистратор"].includes(slug))return null;
        return {title,slug};
}
function badge(sql,owner){
 const row=sql.exec("SELECT t.id,t.title FROM badge_assignments a JOIN badge_titles t ON t.id=a.title_id WHERE a.owner=?",owner).toArray()[0];
 return {badge:row?.title||"",badgeId:row?.id||""};
}
export function publicBadge(sql,owner,root){
 if(sql.exec("SELECT 1 FROM badge_hidden WHERE owner=?",owner).toArray().length)return {};
 const staff=sql.exec("SELECT role,clearance FROM personnel WHERE fingerprint=?",owner).toArray()[0];
 if(root===owner){const title=badge(sql,owner).badge;return title?{badge:title,clearance:5}:{role:"sysadmin",clearance:5};}
 const title=badge(sql,owner).badge;
 return {...(title?{badge:title}:{role:staff?.role??"user"}),clearance:staff?.clearance??1};
}
export function initRelay(sql){
 sql.exec("CREATE TABLE IF NOT EXISTS channel_exclusions(feed TEXT,person TEXT,PRIMARY KEY(feed,person))");
 sql.exec("CREATE TABLE IF NOT EXISTS edition243(post INTEGER PRIMARY KEY,token TEXT UNIQUE,price INTEGER,content TEXT,prizes INTEGER)");
 sql.exec("CREATE TABLE IF NOT EXISTS unlock243(token TEXT,person TEXT,PRIMARY KEY(token,person))");
 sql.exec("CREATE TABLE IF NOT EXISTS login_devices(owner TEXT, sid TEXT, model TEXT, seen INTEGER, revoked INTEGER DEFAULT 0, PRIMARY KEY(owner,sid))");
 sql.exec("CREATE TABLE IF NOT EXISTS scp_awards(ref TEXT PRIMARY KEY,owner TEXT,amount INTEGER,stamp INTEGER)");
 sql.exec("CREATE INDEX IF NOT EXISTS scp_awards_owner ON scp_awards(owner)");
 sql.exec("CREATE TABLE IF NOT EXISTS scp_cards(serial INTEGER PRIMARY KEY AUTOINCREMENT,owner TEXT UNIQUE,division INTEGER DEFAULT 0,skin INTEGER DEFAULT 0)");
 sql.exec("CREATE TABLE IF NOT EXISTS scp_sales(ref TEXT PRIMARY KEY,owner TEXT,amount INTEGER,stamp INTEGER)");
 sql.exec("CREATE INDEX IF NOT EXISTS scp_sales_owner ON scp_sales(owner)");
 sql.exec("CREATE TABLE IF NOT EXISTS scp_skins(owner TEXT,skin INTEGER,cost INTEGER,PRIMARY KEY(owner,skin))");
 sql.exec("CREATE TABLE IF NOT EXISTS scp_briefs(id INTEGER PRIMARY KEY AUTOINCREMENT,level INTEGER,body TEXT,stamp INTEGER)");
 sql.exec("CREATE TABLE IF NOT EXISTS privacy_rules(owner TEXT PRIMARY KEY, hidden INTEGER NOT NULL, invites INTEGER NOT NULL)");
 initBots(sql);
 sql.exec("CREATE TABLE IF NOT EXISTS xp_grants(owner TEXT PRIMARY KEY,total INTEGER NOT NULL)");

 sql.exec("CREATE TABLE IF NOT EXISTS policies(owner TEXT PRIMARY KEY,mask INTEGER,expires INTEGER,prior TEXT,level INTEGER,label TEXT,previousMask INTEGER)");
 sql.exec("CREATE INDEX IF NOT EXISTS policy_expiry ON policies(expires)");
 sql.exec("CREATE TABLE IF NOT EXISTS controls(id INTEGER PRIMARY KEY,paused INTEGER,threshold INTEGER,minutes INTEGER)");
 sql.exec("INSERT OR IGNORE INTO controls VALUES(1,0,3,60)");
 sql.exec("CREATE TABLE IF NOT EXISTS traces(owner TEXT, kind TEXT, note TEXT, stamp INTEGER)");
 sql.exec("CREATE INDEX IF NOT EXISTS trace_owner ON traces(owner,kind,stamp)");
 sql.exec("CREATE INDEX IF NOT EXISTS trace_expiry ON traces(stamp)");
 sql.exec("CREATE TABLE IF NOT EXISTS appeals(owner TEXT PRIMARY KEY,detail TEXT,stamp INTEGER,decision TEXT)");

 sql.exec("CREATE TABLE IF NOT EXISTS badge_titles (id TEXT PRIMARY KEY,title TEXT NOT NULL,base TEXT NOT NULL,slug TEXT UNIQUE)");
 sql.exec("CREATE TABLE IF NOT EXISTS badge_assignments (owner TEXT PRIMARY KEY,title_id TEXT NOT NULL)");
 sql.exec("CREATE INDEX IF NOT EXISTS badge_usage ON badge_assignments(title_id)");
 sql.exec("CREATE TABLE IF NOT EXISTS badge_hidden (owner TEXT PRIMARY KEY)");
 sql.exec("CREATE TABLE IF NOT EXISTS removed_accounts (owner TEXT PRIMARY KEY)");
 sql.exec("CREATE TABLE IF NOT EXISTS wipe_marker (slot INTEGER PRIMARY KEY, stamp INTEGER)");
 sql.exec("CREATE TABLE IF NOT EXISTS agent_codes (owner TEXT PRIMARY KEY, code TEXT UNIQUE, next INTEGER)");
 sql.exec("CREATE TABLE IF NOT EXISTS helper_mail (id TEXT PRIMARY KEY, dest TEXT, feed TEXT, note TEXT, stamp INTEGER, UNIQUE(dest,feed))");
 sql.exec("CREATE TABLE IF NOT EXISTS feed_icons (feed TEXT PRIMARY KEY, image TEXT)");
 sql.exec("CREATE TABLE IF NOT EXISTS feed_profile (feed TEXT PRIMARY KEY, created INTEGER, code TEXT UNIQUE, expires INTEGER)");
 sql.exec("CREATE TABLE IF NOT EXISTS helper_hidden (owner TEXT PRIMARY KEY, bulletin_id TEXT)");
 sql.exec("CREATE TABLE IF NOT EXISTS feeds (id TEXT PRIMARY KEY, owner TEXT, title TEXT)");
 sql.exec("CREATE TABLE IF NOT EXISTS subscribers (feed TEXT, owner TEXT, PRIMARY KEY(feed,owner))");
 sql.exec("CREATE TABLE IF NOT EXISTS access_codes (code TEXT PRIMARY KEY, feed TEXT, expires INTEGER)");
 sql.exec("CREATE TABLE IF NOT EXISTS editors (feed TEXT, person TEXT, nickname TEXT, PRIMARY KEY(feed,person))");
 sql.exec("CREATE TABLE IF NOT EXISTS posts (feed TEXT, body TEXT, stamp INTEGER, byline TEXT)");
 if(!sql.exec("PRAGMA table_info(posts)").toArray().some(c=>c.name==="byline"))sql.exec("ALTER TABLE posts ADD COLUMN byline TEXT");
 sql.exec("CREATE TABLE IF NOT EXISTS post_covers(id TEXT PRIMARY KEY,feed TEXT,post INTEGER UNIQUE,image TEXT)");
 sql.exec("CREATE TRIGGER IF NOT EXISTS remove_cover AFTER DELETE ON posts BEGIN DELETE FROM post_covers WHERE post=OLD.rowid; END");
 sql.exec("CREATE TABLE IF NOT EXISTS suspensions (owner TEXT PRIMARY KEY, until_ms INTEGER)");
 sql.exec("CREATE TABLE IF NOT EXISTS last_visit(owner TEXT PRIMARY KEY,stamp INTEGER NOT NULL,ip TEXT)");
 sql.exec("CREATE TABLE IF NOT EXISTS profile_reports(id TEXT PRIMARY KEY,target TEXT,actor TEXT,detail TEXT,stamp INTEGER,closed INTEGER DEFAULT 0)");
 sql.exec("CREATE INDEX IF NOT EXISTS reports_by_target ON profile_reports(target,stamp)");
 sql.exec("CREATE TABLE IF NOT EXISTS tickets (id TEXT PRIMARY KEY, actor TEXT, kind TEXT, detail TEXT, stamp INTEGER)");
 sql.exec("CREATE TABLE IF NOT EXISTS bulletin (slot INTEGER PRIMARY KEY, id TEXT, detail TEXT, stamp INTEGER)");
 sql.exec("CREATE TABLE IF NOT EXISTS personnel (fingerprint TEXT PRIMARY KEY, role TEXT NOT NULL, clearance INTEGER NOT NULL, blocked INTEGER NOT NULL DEFAULT 0)");
 sql.exec("CREATE TABLE IF NOT EXISTS metric_start (metric TEXT PRIMARY KEY, stamp INTEGER)");
 sql.exec("CREATE TABLE IF NOT EXISTS staff_log (actor TEXT, target TEXT, change TEXT, stamp INTEGER)");
 sql.exec("CREATE TABLE IF NOT EXISTS relay_receipts (sender TEXT NOT NULL, id TEXT NOT NULL, recipient TEXT NOT NULL, expires INTEGER NOT NULL, PRIMARY KEY(sender,id))");
 sql.exec("CREATE TABLE IF NOT EXISTS relay_keys (owner TEXT PRIMARY KEY, key TEXT NOT NULL, proof TEXT NOT NULL)");
 sql.exec("CREATE TABLE IF NOT EXISTS relay_items (sender TEXT NOT NULL, id TEXT NOT NULL, recipient TEXT NOT NULL, data TEXT NOT NULL, signature TEXT NOT NULL, expires INTEGER NOT NULL, PRIMARY KEY(sender,id))");
 sql.exec("CREATE TABLE IF NOT EXISTS cache998(sender TEXT,recipient TEXT,id TEXT,data TEXT,proof TEXT,expires INTEGER,PRIMARY KEY(sender,recipient,id))");
 sql.exec("CREATE INDEX IF NOT EXISTS cache_expiry998 ON cache998(expires)");
 // Partial indexes cover quota checks without scanning encrypted bodies on each send.
 for(const q of queues123)for(const col of ["sender","recipient"]){
  sql.exec(`CREATE INDEX IF NOT EXISTS queue123_${q.name}_${col} ON relay_items(${col}) WHERE ${q.where}`);
 }
 sql.exec("CREATE INDEX IF NOT EXISTS relay_fifo ON relay_items(recipient)");
 sql.exec("CREATE INDEX IF NOT EXISTS relay_inbox ON relay_items(recipient,expires)");
 sql.exec("CREATE TABLE IF NOT EXISTS relay_links (sender TEXT NOT NULL, recipient TEXT NOT NULL, state TEXT NOT NULL, expires INTEGER NOT NULL, PRIMARY KEY(sender,recipient))");
 sql.exec("CREATE INDEX IF NOT EXISTS relay_links_inbox ON relay_links(recipient,state)");
 sql.exec("CREATE TABLE IF NOT EXISTS relay_presence (owner TEXT PRIMARY KEY, expires INTEGER NOT NULL)");
 sql.exec("CREATE TABLE IF NOT EXISTS relay_nonces (owner TEXT NOT NULL, nonce TEXT NOT NULL, expires INTEGER NOT NULL, PRIMARY KEY(owner,nonce))");
 sql.exec("CREATE INDEX IF NOT EXISTS relay_owner_time ON relay_nonces(owner,expires)");
 // Keep each expiry sweep proportional to the expired subset.
 for(const [table,column] of [["last_visit","stamp"],["profile_reports","stamp"],["relay_receipts","expires"],["relay_items","expires"],["relay_links","expires"],["relay_presence","expires"],["helper_mail","stamp"],["tickets","stamp"],["access_codes","expires"],["suspensions","until_ms"]]){
   sql.exec("CREATE INDEX IF NOT EXISTS "+table+"_expiry ON "+table+"("+column+")");
 }
 sql.exec("CREATE INDEX IF NOT EXISTS subscriber_feed ON subscribers(feed)");
 sql.exec("CREATE INDEX IF NOT EXISTS subscriber_owner ON subscribers(owner,feed)");
 sql.exec("CREATE INDEX IF NOT EXISTS publication_time ON posts(feed,stamp)");
 sql.exec("CREATE TABLE IF NOT EXISTS polls(post INTEGER PRIMARY KEY, choices TEXT)");
 sql.exec("CREATE TABLE IF NOT EXISTS engagement(post INTEGER, person TEXT, reaction INTEGER DEFAULT 0, vote INTEGER DEFAULT 0, PRIMARY KEY(post,person))");
 sql.exec("CREATE TABLE IF NOT EXISTS post_stats(post INTEGER PRIMARY KEY,views INTEGER DEFAULT 0,replies INTEGER DEFAULT 0,r1 INTEGER DEFAULT 0,r2 INTEGER DEFAULT 0,r3 INTEGER DEFAULT 0,v1 INTEGER DEFAULT 0,v2 INTEGER DEFAULT 0,v3 INTEGER DEFAULT 0,v4 INTEGER DEFAULT 0,v5 INTEGER DEFAULT 0,v6 INTEGER DEFAULT 0)");
 sql.exec("CREATE TRIGGER IF NOT EXISTS watch_post AFTER INSERT ON engagement BEGIN INSERT OR IGNORE INTO post_stats(post) VALUES(NEW.post); UPDATE post_stats SET views=views+1 WHERE post=NEW.post; END");
 sql.exec("CREATE TRIGGER IF NOT EXISTS update_post_counts AFTER UPDATE ON engagement BEGIN UPDATE post_stats SET r1=r1+(NEW.reaction=1)-(OLD.reaction=1),r2=r2+(NEW.reaction=2)-(OLD.reaction=2),r3=r3+(NEW.reaction=3)-(OLD.reaction=3),v1=v1+(NEW.vote=1)-(OLD.vote=1),v2=v2+(NEW.vote=2)-(OLD.vote=2),v3=v3+(NEW.vote=3)-(OLD.vote=3),v4=v4+(NEW.vote=4)-(OLD.vote=4),v5=v5+(NEW.vote=5)-(OLD.vote=5),v6=v6+(NEW.vote=6)-(OLD.vote=6) WHERE post=NEW.post; END");
 sql.exec("CREATE TABLE IF NOT EXISTS feed_chat(feed TEXT, author TEXT, body TEXT, stamp INTEGER)");
 sql.exec("CREATE INDEX IF NOT EXISTS feed_chat_order ON feed_chat(feed,stamp)");
 sql.exec("CREATE TRIGGER IF NOT EXISTS drop_feed_chat AFTER DELETE ON feeds BEGIN DELETE FROM feed_chat WHERE feed=OLD.id; END");
 sql.exec("CREATE TABLE IF NOT EXISTS discussion(post INTEGER, author TEXT, body TEXT, stamp INTEGER)");
 sql.exec("CREATE TRIGGER IF NOT EXISTS reply_count AFTER INSERT ON discussion BEGIN INSERT OR IGNORE INTO post_stats(post) VALUES(NEW.post); UPDATE post_stats SET replies=replies+1 WHERE post=NEW.post; END");
 sql.exec("CREATE INDEX IF NOT EXISTS discussion_post ON discussion(post)");
 sql.exec("CREATE TABLE IF NOT EXISTS highlights(feed TEXT PRIMARY KEY, post INTEGER)");
 sql.exec("CREATE TRIGGER IF NOT EXISTS clean_social AFTER DELETE ON posts BEGIN DELETE FROM post_stats WHERE post=OLD.rowid; DELETE FROM engagement WHERE post=OLD.rowid; DELETE FROM discussion WHERE post=OLD.rowid; DELETE FROM polls WHERE post=OLD.rowid; DELETE FROM highlights WHERE post=OLD.rowid; END");
 sql.exec("CREATE TABLE IF NOT EXISTS channel_rules(feed TEXT PRIMARY KEY,slug TEXT UNIQUE,mode TEXT DEFAULT 'private',slow INTEGER DEFAULT 0,filtering INTEGER DEFAULT 0,verified INTEGER DEFAULT 0)");
 sql.exec("CREATE TABLE IF NOT EXISTS applicants(feed TEXT, person TEXT, PRIMARY KEY(feed,person))");
 sql.exec("CREATE TABLE IF NOT EXISTS privileges(feed TEXT,person TEXT,flags INTEGER,PRIMARY KEY(feed,person))");
 sql.exec("CREATE TABLE IF NOT EXISTS last_reply(feed TEXT,person TEXT,stamp INTEGER,PRIMARY KEY(feed,person))");
 sql.exec("CREATE TABLE IF NOT EXISTS arrivals(feed TEXT,person TEXT,stamp INTEGER,PRIMARY KEY(feed,person))");
 sql.exec("CREATE INDEX IF NOT EXISTS recent_arrivals ON arrivals(feed,stamp)");
 initCredits(sql);
 sql.exec("CREATE TABLE IF NOT EXISTS beta500(owner TEXT PRIMARY KEY,stamp INTEGER NOT NULL)");
 sql.exec("CREATE TABLE IF NOT EXISTS draws(post INTEGER PRIMARY KEY,winner TEXT)");
 sql.exec("CREATE TABLE IF NOT EXISTS entrants(post INTEGER,person TEXT,PRIMARY KEY(post,person))");
 sql.exec("CREATE TRIGGER IF NOT EXISTS clean243 AFTER DELETE ON posts BEGIN DELETE FROM unlock243 WHERE token=(SELECT token FROM edition243 WHERE post=OLD.rowid); DELETE FROM edition243 WHERE post=OLD.rowid; END");
 sql.exec("CREATE TRIGGER IF NOT EXISTS clean_draw AFTER DELETE ON posts BEGIN DELETE FROM entrants WHERE post=OLD.rowid; DELETE FROM draws WHERE post=OLD.rowid; END");
 sql.exec("CREATE TRIGGER IF NOT EXISTS clean_rules AFTER DELETE ON feeds BEGIN DELETE FROM channel_rules WHERE feed=OLD.id;DELETE FROM applicants WHERE feed=OLD.id;DELETE FROM last_reply WHERE feed=OLD.id;DELETE FROM privileges WHERE feed=OLD.id;DELETE FROM arrivals WHERE feed=OLD.id;END");
 sql.exec("CREATE TRIGGER IF NOT EXISTS clean_rights AFTER DELETE ON editors BEGIN DELETE FROM privileges WHERE feed=OLD.feed AND person=OLD.person;END");
 sql.exec("CREATE INDEX IF NOT EXISTS posts_feed ON posts(feed)");
}
export function purgeRelay(sql,now,nonceOwner=null){
 for(const p of sql.exec("SELECT * FROM policies WHERE expires<=?",now).toArray()){
   sql.exec("UPDATE personnel SET role=?,clearance=? WHERE fingerprint=?",p.prior,p.level,p.owner);
   sql.exec("DELETE FROM badge_assignments WHERE owner=?",p.owner);
   if(p.label)sql.exec("INSERT INTO badge_assignments SELECT ?,id FROM badge_titles WHERE id=?",p.owner,p.label);
   if(p.previousMask===null)sql.exec("DELETE FROM policies WHERE owner=?",p.owner);
   else sql.exec("UPDATE policies SET mask=?,expires=NULL WHERE owner=?",p.previousMask,p.owner);
 }
 if(!nonceOwner)sql.exec("DELETE FROM bot_events WHERE stamp<=?",now-86400000);
 if(!nonceOwner)sql.exec("DELETE FROM traces WHERE stamp<?",now-30*86400000);
 sql.exec("DELETE FROM helper_mail WHERE stamp<=?",now-86400000);
 sql.exec("DELETE FROM access_codes WHERE expires<=?",now);
 sql.exec("UPDATE personnel SET blocked=0 WHERE fingerprint IN (SELECT owner FROM suspensions WHERE until_ms<=?)",now);
 sql.exec("DELETE FROM suspensions WHERE until_ms<=?",now);
 sql.exec("DELETE FROM last_visit WHERE stamp<?",now-30*86400000);
 sql.exec("DELETE FROM profile_reports WHERE stamp<?",now-30*86400000);
 sql.exec("DELETE FROM tickets WHERE stamp<?",now-30*86400000);
 sql.exec("DELETE FROM relay_items WHERE expires<=?",now);
 sql.exec("DELETE FROM cache998 WHERE expires<=?",now);
 sql.exec("DELETE FROM relay_receipts WHERE expires<=?",now);
 // The alarm also collects nonces of owners who no longer poll.
 if(nonceOwner)sql.exec("DELETE FROM relay_nonces WHERE owner=? AND expires<=?",nonceOwner,now);
 else sql.exec("DELETE FROM relay_nonces WHERE expires<=?",now);
 sql.exec("DELETE FROM relay_presence WHERE expires<=?",now);
 sql.exec("DELETE FROM relay_links WHERE expires>0 AND expires<=?",now);
}
export function relayPayload(b){
 const {action,sender,recipient,id,data,nonce,issuedAt}=b;
 if(!["put998","get998","key","get","send","poll","quiet","ack","ackNext","defer","staff","invite","accept","forget"].includes(action)||!fp.test(sender)||!uuid.test(nonce)||!Number.isSafeInteger(issuedAt)||![recipient,id,data].every(v=>typeof v==="string"))throw Error("invalid");
 if(action==="staff"){
  if(id || !fp.test(recipient) || !/^(?:bindadmin:(?:none|[a-f0-9]{64})|ledger:[A-Za-z0-9_,:]{1,800}|devices|terminate:[a-f0-9]{32}|credit:[a-zA-Z0-9_]{3,32}:[1-9][0-9]{0,5}:[a-f0-9]{32}|foundation|unit:[0-4]|skin:[0-3]|paid:[a-zA-Z0-9_]{3,32}:(?:50|100|250):[a-zA-Z0-9_-]{6,64}|vault:[2-5]|dispatch:[2-5]:[a-zA-Z0-9_-]{1,1100}|beta500:[01]|beta500|feedback500:[a-zA-Z0-9_-]{1,1200}|sysadmin:[01]|grantxp:[1-9][0-9]{0,5}(?::[a-f0-9]{32})?|bot:[a-zA-Z0-9_-]{1,16000}|console|pause:(?:0|15|60|180)|penalty:[1-9]:[1-9][0-9]{0,3}|appealstatus|(?:appeal|warn|alias):[A-Za-z0-9_-]{1,1200}|(?:pardon|rejectban):[0-9]{1,16}|inspect|status|shared|member|members:[a-f0-9-]{36}:[0-9]{1,16}|dossier:[0-9]{1,10}|mybadge|hidebadge:[01]|badges|appoint:(?:admin|moderator|helper|user):[a-zA-Z0-9_-]{1,160}(?::[0-9]{1,6}:[0-9]{1,2})?|newbadge:(?:admin|moderator|helper|user):[a-zA-Z0-9_-]{1,160}|dropbadge:[a-f0-9-]{36}|pin:(?:[a-f0-9-]{36}|-)|assign:[a-f0-9-]{36}:[1-5]|ban:(?:-1|[1-9][0-9]{0,7})|erase|wipe|rtcconfig|mycode|rotate|inbox|clearbot|offer:[a-f0-9-]{36}:SCP-[A-F0-9]{16}|(?:take|skip):[a-f0-9-]{36}|feeds|create:[A-Za-z0-9_-]{1,320}|(?:read|code):[a-f0-9-]{36}|join:[a-f0-9-]{36}(?::[a-f0-9-]{36})?|avatar:[a-f0-9-]{36}:[A-Za-z0-9_-]{1,8000}|editor:[a-f0-9-]{36}:[a-z0-9_]{3,32}:[A-Za-z0-9_-]{1,192}|cover:[a-f0-9-]{36}|(?:resolve|follow):[a-z][a-z0-9_-]{2,31}|rules:[a-f0-9-]{36}:(?:private:-|(?:public|request):[a-z][a-z0-9_-]{2,31}):(?:0|10|30|60|300):[01]|verify:[a-f0-9-]{36}:[01]|(?:approve|reject):[a-f0-9-]{36}:[a-z0-9_]{3,32}|rights:[a-f0-9-]{36}:[a-z0-9_]{3,32}:[0-3]|insights:[a-f0-9-]{36}|social:[a-f0-9-]{36}:[0-9]{1,15}:(?:view|pin|unpin|draw|enter|thread|room|say[A-Za-z0-9_-]{1,1200}|react[0-3]|vote[1-6]|comment[A-Za-z0-9_-]{1,1200})|(?:exclude|restore243):[a-f0-9-]{36}:[a-z0-9_]{3,32}|unlock243:[a-f0-9-]{36}:[a-f0-9-]{36}:[1-9][0-9]{0,2}|(?:post|publish243):[a-f0-9-]{36}:(?:opts[A-Za-z0-9_-]{1,2000}:)?(?:_9j_[A-Za-z0-9_-]{1,59996}:)?[A-Za-z0-9_-]{1,1600}|stats|people:[0-9]{1,9}|metrics|reset:(?:all|packets|top|people)|audit|roster|reports|council|close:[0-9a-f-]{36}|(?:report|o5|alert):[A-Za-z0-9_-]{1,1200}|block(?::(?:1|24|72|168))?|unblock|(?:user|helper|moderator|admin):[1-5])$/.test(data))throw Error("invalid");
 }
 else if(action==="key"){if(recipient||id||data.length>1024||!b64.test(data))throw Error("invalid");}
 else if(["get","invite","accept","forget"].includes(action)){if(!fp.test(recipient)||recipient===sender||id||data)throw Error("invalid");}
 else if(action==="send"||action==="put998"){if(!fp.test(recipient)||recipient===sender||!uuid.test(id)||data.length>180000||!b64.test(data))throw Error("invalid");}
 else if(action==="get998"||action==="ack"||action==="ackNext"||action==="defer"){if(!fp.test(recipient)||!uuid.test(id)||data)throw Error("invalid");}
 else if(recipient||id||(data && data!=="lite" && !/^privacy[01][012]$/.test(data) && !(/^(?:privacy[01][012]:[a-f0-9]{32}:[a-zA-Z0-9_-]{1,192}|lite:[a-f0-9]{32})$/.test(data) && ["poll","quiet"].includes(action))))throw Error("invalid");
 return new TextEncoder().encode(["scp-relay-v1",action,sender,recipient,id,data,nonce,issuedAt].join("\n"));
}
export async function handleRelay(sql,transaction,b,now=Date.now(),root=null,clientIp=null){
 root=ownerFingerprint(root);
 let owner,payload;
 try{
  payload=relayPayload(b);
  if(Math.abs(now-b.issuedAt)>120000||typeof b.signature!=="string"||b.signature.length>128||!b64.test(b.signature))throw Error("invalid");
  owner=sql.exec("SELECT public_key FROM names WHERE fingerprint=?",b.sender).toArray()[0];
  if(!owner)return result(sql.exec("SELECT 1 FROM removed_accounts WHERE owner=?",b.sender).toArray().length?{error:"removed",subject:b.sender}:{error:"unregistered_key"},403);
  const key=await crypto.subtle.importKey("spki",bytes(owner.public_key),{name:"ECDSA",namedCurve:"P-256"},false,["verify"]);
  if(!await crypto.subtle.verify({name:"ECDSA",hash:"SHA-256"},key,derToRaw(bytes(b.signature)),payload))throw Error("invalid");
  if(b.action==="key"){
   const rsa=await crypto.subtle.importKey("spki",bytes(b.data),{name:"RSA-OAEP",hash:"SHA-256"},false,["encrypt"]);
   if(rsa.algorithm.modulusLength!==2048)throw Error("invalid");
  }
 }catch{return result({error:"invalid_request"},400);}
 return transaction(()=>{
  purgeRelay(sql,now,b.sender);
  const {action,sender,recipient,id,data,nonce,issuedAt,signature}=b;
  if(sql.exec("SELECT 1 FROM relay_nonces WHERE owner=? AND nonce=?",sender,nonce).toArray().length)return result({error:"replay"},409);
  // Preserve the 241s replay window, but count traffic over the last minute.
  const budget=perMinute123+(["ack","ackNext","defer"].includes(action)?drainReserve123:0);
  if(sql.exec("SELECT COUNT(*) AS n FROM relay_nonces WHERE owner=? AND expires>?",sender,now+241000-60000).toArray()[0].n>=budget)return result({error:"rate_limit"},429);
  sql.exec("INSERT INTO relay_nonces VALUES(?,?,?)",sender,nonce,now+241000);
  function personnel(who) {
   if(who===root)return {role:"sysadmin",clearance:5,blocked:0};
   return sql.exec("SELECT role,clearance,blocked FROM personnel WHERE fingerprint=?",who).toArray()[0]??{role:"user",clearance:1,blocked:0};
  }
  const removed=id=>!!sql.exec("SELECT 1 FROM removed_accounts WHERE owner=?",id).toArray().length;
  const until=id=>sql.exec("SELECT until_ms FROM suspensions WHERE owner=?",id).toArray()[0]?.until_ms??-1;
  if(removed(sender))return result({error:"removed",subject:sender},403);
  const actor=personnel(sender);
  const canHidePresence=actor.role==="admin" || actor.role==="sysadmin";
  const concealed=(owner,role)=>(role==="admin" || role==="sysadmin") &&
    sql.exec("SELECT hidden FROM privacy_rules WHERE owner=?",owner).toArray()[0]?.hidden===1;
  const granted260=id=>sql.exec("SELECT total FROM xp_grants WHERE owner=?",id).toArray()[0]?.total??0;
  function credits260(id){
    const sum=(table,col)=>sql.exec("SELECT COALESCE(SUM("+col+"),0) n FROM "+table+" WHERE owner=?",id).toArray()[0].n;
    return sum("scp_awards","amount")+sum("scp_sales","amount")-sum("scp_skins","cost");
  }
  const control=sql.exec("SELECT * FROM controls WHERE id=1").toArray()[0];
  const decodeNote=arg=>{
    try{
      const v=new TextDecoder("utf8",{fatal:true}).decode(bytes(arg.replaceAll("-","+").replaceAll("_","/"))).trim();
      if(v.length<=200&&!/[\x00-\x1f]/.test(v))return v;
    }catch{}
  };
  if(action==="staff" && sender===recipient && actor.blocked && (data==="appealstatus"||data.startsWith("appeal:"))){
    const last=sql.exec("SELECT * FROM appeals WHERE owner=?",sender).toArray()[0];
    if(data==="appealstatus")return result({decision:last?.decision??(last?"На рассмотрении":"")});
    const detail=decodeNote(data.slice(7));
    if(!detail)return result({error:"invalid"},400);
    if(last)return result({error:"already"},409);
    sql.exec("INSERT INTO appeals VALUES(?,?,?,NULL)",sender,detail,now);
    return result({decision:"На рассмотрении"});
  }
  if(control.paused>now && sender!==root && !(action==="staff" && ["status","mybadge","inspect","console"].includes(data)))return result({error:"maintenance",until:control.paused},503);
  if(actor.blocked)return result({error:"blocked",subject:sender,until:until(sender)},403);
  if(action==="staff"){
    const rank={sysadmin:5,admin:4,moderator:3,helper:2,user:1};
    const rows=(q,...args)=>sql.exec(q,...args).toArray();
    const count=(q,...args)=>rows(q,...args)[0].n;
    const [op,arg]=data.split(":");
    const excluded=(f,who)=>rows("SELECT 1 FROM channel_exclusions WHERE feed=? AND person=?",f,who).length>0;
    const balance=()=>credits260(sender);
    const policy=id=>rows("SELECT * FROM policies WHERE owner=?",id)[0];
    const mask=sender===root?63:policy(sender)?.mask??63;
    const gates={warn:1,block:2,ban:2,unblock:2,alert:4,reports:8,council:8,close:8,dossier:8,pardon:8,rejectban:8,appoint:16,assign:16,pin:16,admin:16,moderator:16,helper:16,user:16,newbadge:16,dropbadge:16,audit:32};
    if(gates[op] && !(mask&gates[op]))return result({error:"permission"},403);
    if(op==="rtcconfig"||op==="shared"){
      if(sender===recipient||personnel(recipient).blocked)return result({error:"forbidden"},403);
      if(!rows("SELECT 1 FROM relay_links WHERE state='accepted' AND ((sender=? AND recipient=?) OR (sender=? AND recipient=?))",sender,recipient,recipient,sender).length)return result({error:"forbidden"},403);
      if(op==="shared")return result({items:rows("SELECT f.title FROM subscribers a JOIN subscribers b ON a.feed=b.feed JOIN feeds f ON f.id=a.feed WHERE a.owner=? AND b.owner=? ORDER BY f.title LIMIT 100",sender,recipient)});
      return result({rtcAllowed:true});
    }
    // Signed public card. Keep presence out of anonymous username lookups.
    if(op==="member"){
      if(!rows("SELECT 1 FROM names WHERE fingerprint=?",recipient).length || removed(recipient))return result({error:"not_found"},404);
      const person=personnel(recipient);
      const title=badge(sql,recipient).badge;
      const end=premiumEnd(sql,recipient);const plus=end>now?{premiumEnd:end,premiumMark:premiumMark(sql,recipient)}:{};
      if(concealed(recipient,person.role))return result({...plus,role:person.role,clearance:person.clearance,badge:title,presenceHidden:true});
      const online=!person.blocked && rows("SELECT 1 FROM relay_presence WHERE owner=? AND expires>?",recipient,now).length>0;
      return result({...plus,role:person.role,clearance:person.clearance,badge:title,online,...(recipient!==root && root && rank[actor.role]>=4?{review:true}:{})});
    }
    if(op==="status")return sender===recipient?result({ok:true}):result({error:"forbidden"},403);
    const logAction=change=>sql.exec("INSERT INTO staff_log VALUES(?,?,?,?)",sender,recipient,change,now);
    const deny=()=>result({error:"forbidden"},403);
    if(op==="beta500" || op==="feedback500"){
      const allowed=id=>id===root||!!rows("SELECT 1 FROM beta500 WHERE owner=?",id).length;
      if(op==="feedback500"){
        if(sender!==recipient||!allowed(sender))return deny();
        const note=decodeNote(arg);
        if(!note || note.length>180 || /[\x00-\x1f]/.test(note))return result({error:"invalid"},400);
        if(count("SELECT count(*) n FROM tickets WHERE actor=?",sender)>=5)return result({error:"ticket_limit"},429);
        sql.exec("INSERT INTO tickets VALUES(?,?,?,?,?)",nonce,sender,"o5","[BETA 0.5.0.0] "+note,now);
        return result({ok:true});
      }
      if(arg===undefined)return sender===recipient?result({allowed:allowed(sender)}):deny();
      if(sender!==root || recipient===root || removed(recipient) || !rows("SELECT 1 FROM names WHERE fingerprint=?",recipient).length)return deny();
      if(arg==="1")sql.exec("INSERT OR REPLACE INTO beta500 VALUES(?,?)",recipient,now);
      else sql.exec("DELETE FROM beta500 WHERE owner=?",recipient);
      logAction(data);
      return result({allowed:allowed(recipient)});
    }
    if(op==="ledger")return ledger({sql,rows,sender,recipient,root,rank:rank[actor.role],mask,now,data,balance,removed,personnel,deny,result,ttl});
    if(op==="devices"||op==="terminate"){
      if(sender!==recipient)return deny();
      if(op==="terminate")sql.exec("UPDATE login_devices SET revoked=1 WHERE owner=? AND sid=?",sender,arg);
      return result({devices:rows("SELECT sid,model,seen FROM login_devices WHERE owner=? AND revoked=0 AND seen>? ORDER BY seen DESC LIMIT 50",sender,now-30*86400000)});
    }
    if(["foundation","unit","skin","paid","vault","dispatch","credit"].includes(op)){
      let receipt260={};
      if(op==="credit"){
        if(actor.role!=="sysadmin"||recipient!==sender)return deny();
        const [,username,amount,ref]=data.split(":");
        const target=rows("SELECT fingerprint FROM names WHERE username=? COLLATE NOCASE",username)[0]?.fingerprint;
        if(!target||removed(target))return result({error:"missing_staff"},404);
        const old=rows("SELECT owner,amount FROM scp_awards WHERE ref=?",ref)[0];
        if(old && (old.owner!==target||old.amount!==Number(amount)))return result({error:"conflict"},409);
        if(!old){
          sql.exec("INSERT INTO scp_awards VALUES(?,?,?,?)",ref,target,Number(amount),now);
          rewardMail(sql,target,now,"Фонд SCP",Number(amount));
          sql.exec("INSERT INTO staff_log VALUES(?,?,?,?)",sender,target,"credit:"+username+":"+amount,now);
        }
        receipt260={creditRef:ref,creditedTo:username,recipientCredits:credits260(target)};
      }
      if(sender!==recipient)return deny();
      const prices=[0,50,100,150];
      if(op==="paid"){
        if(actor.role!=="sysadmin")return deny();
        const [,username,amount,ref]=data.split(":");
        const target=rows("SELECT fingerprint FROM names WHERE username=? COLLATE NOCASE",username)[0]?.fingerprint;
        if(!target||removed(target))return result({error:"missing_staff"},404);
        if(rows("SELECT 1 FROM scp_sales WHERE ref=?",ref.toLowerCase()).length)return result({error:"used_receipt"},409);
        sql.exec("INSERT INTO scp_sales VALUES(?,?,?,?)",ref.toLowerCase(),target,Number(amount),now);
        rewardMail(sql,target,now,"Пополнение",Number(amount));
        logAction("paid:"+target+":"+amount);
      }
      sql.exec("INSERT OR IGNORE INTO scp_cards(owner) VALUES(?)",sender);
      if(op==="unit")sql.exec("UPDATE scp_cards SET division=? WHERE owner=?",Number(arg),sender);
      if(op==="skin"){
        const skin=Number(arg);
        if(skin && !rows("SELECT 1 FROM scp_skins WHERE owner=? AND skin=?",sender,skin).length){
          if(!settings(rows).shop)return result({error:"sc_closed"},409);
          if(balance()<prices[skin])return result({error:"no_credits"},409);
          sql.exec("INSERT INTO scp_skins VALUES(?,?,?)",sender,skin,prices[skin]);
          sql.exec("INSERT OR REPLACE INTO sc_skin_times VALUES(?,?,?)",sender,skin,now);
        }
        sql.exec("UPDATE scp_cards SET skin=? WHERE owner=?",skin,sender);
      }
      const card=rows("SELECT serial,division,skin FROM scp_cards WHERE owner=?",sender)[0];
      const response={...card,...receipt260,premiumMark:premiumMark(sql,sender),granted:granted260(sender),config:settings(rows),premiumEnd:premiumEnd(sql,sender),address:rows("SELECT username FROM names WHERE fingerprint=?",sender)[0].username,credits:balance(),owned:rows("SELECT skin FROM scp_skins WHERE owner=?",sender).map(x=>x.skin),clearance:actor.clearance,root:actor.role==="sysadmin"};
      if(op==="vault"||op==="dispatch"){
        const level=Number(arg);
        if(actor.clearance<level)return deny();
        if(op==="dispatch"){
          if(!["sysadmin","admin"].includes(actor.role))return deny();
          const body=decodeNote(data.split(":")[2]);
          if(!body)return result({error:"brief"},400);
          sql.exec("INSERT INTO scp_briefs(level,body,stamp) VALUES(?,?,?)",level,body,now);
          sql.exec("DELETE FROM scp_briefs WHERE level=? AND id NOT IN (SELECT id FROM scp_briefs WHERE level=? ORDER BY id DESC LIMIT 40)",level,level);
        }
        response.level=level;
        response.publish=["sysadmin","admin"].includes(actor.role);
        response.posts=rows("SELECT body,stamp FROM scp_briefs WHERE level=? ORDER BY id DESC LIMIT 40",level);
      }
      return result(response);
    }
    if(op==="bot")return sender===recipient?botStaff(sql,sender,arg,now):deny();
    if(op==="alias" && sender===recipient){
      const note=decodeNote(arg);
      if(!note||note.length>64)return result({error:"invalid"},400);
      if(sender!==root && rows("SELECT note FROM traces WHERE owner=? AND kind='name' ORDER BY stamp DESC LIMIT 1",sender)[0]?.note!==note){
        if(count("SELECT COUNT(*) n FROM traces WHERE owner=? AND kind='name' AND stamp>?",sender,now-86400000)>=20)return result({error:"rate_limit"},429);
        sql.exec("INSERT INTO traces VALUES(?,'name',?,?)",sender,note,now);
      }
      return result({ok:true});
    }
    if(["console","pause","penalty"].includes(op)){
      if(sender!==recipient||rank[actor.role]<4||(op!=="console"&&sender!==root))return deny();
      if(op==="pause")sql.exec("UPDATE controls SET paused=? WHERE id=1",Number(arg)?now+Number(arg)*60000:0);
      if(op==="penalty")sql.exec("UPDATE controls SET threshold=?,minutes=? WHERE id=1",Number(arg),Number(data.split(":")[2]));
      if(op!=="console")logAction(data);
      const appeals=mask&8?rows("SELECT n.username,a.owner,a.detail,a.stamp FROM appeals a JOIN names n ON n.fingerprint=a.owner JOIN personnel p ON p.fingerprint=a.owner WHERE decision IS NULL AND p.blocked=1 AND a.owner!=? AND (?=1 OR p.role!='admin') ORDER BY stamp LIMIT 25",root??"",Number(sender===root)):[];
      return result({...rows("SELECT * FROM controls")[0],appeals,monitor:true});
    }
    if(op==="mybadge" || op==="hidebadge"){
      if(sender!==recipient)return deny();
      if(op==="hidebadge"){
        if(arg==="1")sql.exec("INSERT OR IGNORE INTO badge_hidden VALUES(?)",sender);
        else sql.exec("DELETE FROM badge_hidden WHERE owner=?",sender);
      }
      return result({...actor,...badge(sql,sender),hidden:!!count("SELECT COUNT(*) n FROM badge_hidden WHERE owner=?",sender)});
    }
    if(["badges","newbadge","dropbadge"].includes(op)){
      if(sender!==recipient || rank[actor.role]<4)return deny();
      if(op==="newbadge"){
        if(rank[arg]>=rank[actor.role])return deny();
        const name=badgeName(data);
        if(!name)return result({error:"badge_name"},400);
        const {title,slug}=name;
        if(rows("SELECT 1 FROM badge_titles WHERE slug=?",slug).length || count("SELECT COUNT(*) n FROM badge_titles")>=50)return result({error:"badge_limit"},409);
        sql.exec("INSERT INTO badge_titles VALUES(?,?,?,?)",nonce,title,arg,slug);
        logAction("newbadge:"+title+" • "+arg);
      }
      if(op==="dropbadge"){
        const def=rows("SELECT title,base FROM badge_titles WHERE id=?",arg)[0];
        if(!def||rank[def.base]>=rank[actor.role])return deny();
        if(rows("SELECT 1 FROM badge_assignments WHERE title_id=? LIMIT 1",arg).length)return result({error:"badge_used"},409);
        sql.exec("DELETE FROM badge_titles WHERE id=?",arg);
        logAction("dropbadge:"+def.title);
      }
      return result({items:rows("SELECT id,title,base FROM badge_titles ORDER BY title").filter(t=>rank[t.base]<rank[actor.role])});
    }
    if(op==="clearbot"){
      if(sender!==recipient)return deny();
      sql.exec("DELETE FROM helper_mail WHERE dest=?",sender);
      sql.exec("INSERT OR REPLACE INTO helper_hidden SELECT ?,id FROM bulletin WHERE slot=1",sender);
      return result({ok:true});
    }
    if(["mycode","rotate","inbox","offer","take","skip"].includes(op)){
      if(sender!==recipient)return deny();
      if(op==="mycode"||op==="rotate"){
        const current=rows("SELECT code,next FROM agent_codes WHERE owner=?",sender)[0];
        const unlimited=rank[actor.role]>=3;
        if(current && op==="mycode")return result({...current,unlimited,next:unlimited?0:current.next});
        if(!unlimited && current && current.next>now)return result({error:"cooldown",next:current.next},429);
        const code="SCP-"+crypto.randomUUID().replaceAll("-","").slice(0,16).toUpperCase();
        const next=op==="rotate"?now+86400000:0;
        sql.exec("INSERT OR REPLACE INTO agent_codes VALUES(?,?,?)",sender,code,next);
        return result({code,unlimited,next:unlimited?0:next});
      }
      if(op==="inbox")return result({rewards994:true,items:rows("SELECT m.id,m.note,m.stamp,f.title,n.username,g.amount,g.days,g.sender AS giftFrom,g.until_ms FROM helper_mail m LEFT JOIN helper_rewards g ON g.id=m.id LEFT JOIN feeds f ON f.id=m.feed LEFT JOIN names n ON f.owner=n.fingerprint WHERE dest=? ORDER BY m.rowid DESC LIMIT 60",sender),alert:rows("SELECT detail FROM bulletin WHERE stamp>? AND NOT EXISTS(SELECT 1 FROM helper_hidden WHERE owner=? AND bulletin_id=bulletin.id)",now-86400000,sender)[0]?.detail||""});
      if(op==="offer"){
        if(!rows("SELECT id FROM feeds WHERE id=? AND owner=?",arg,sender).length)return deny();
        const dest=rows("SELECT owner FROM agent_codes WHERE code=?",data.split(":")[2])[0]?.owner;
        if(!dest||personnel(dest).blocked)return result({error:"invalid_code"},404);
        const rule=rows("SELECT invites FROM privacy_rules WHERE owner=?",dest)[0]?.invites;
        if(rule===2 || (rule===1 && !rows("SELECT 1 FROM relay_links WHERE state='accepted' AND ((sender=? AND recipient=?) OR (sender=? AND recipient=?))",dest,sender,sender,dest).length))return deny();
        if(rows("SELECT 1 FROM subscribers WHERE feed=? AND owner=?",arg,dest).length)return result({error:"member"},409);
        if(rows("SELECT 1 FROM helper_mail WHERE dest=? AND feed=?",dest,arg).length)return result({offered:true,existing:true});
        if(count("SELECT count(*) n FROM helper_mail WHERE dest=? AND feed IS NOT NULL",dest)>=40)return result({error:"limit"},429);
        sql.exec("INSERT OR IGNORE INTO helper_mail VALUES(?,?,?,?,?)",nonce,dest,arg,"",now);
        return result({offered:true});
      }
      const msg=rows("SELECT feed FROM helper_mail WHERE dest=? AND id=?",sender,arg)[0];
      if(!msg)return result({error:"expired"},404);
      if(op==="take"){
        if(excluded(msg.feed,sender)||!rows("SELECT id FROM feeds WHERE id=?",msg.feed).length)return deny();
        subscribe(msg.feed,sender);
      }
      sql.exec("DELETE FROM helper_mail WHERE id=?",arg);
      return result(op==="take"?{ok:true,feed:msg.feed}:{ok:true});
    }
    if(op==="members"){
      if(sender!==recipient || !rows("SELECT 1 FROM subscribers WHERE feed=? AND owner=?",arg,sender).length)return deny();
      const cursor=Number(data.split(":")[2]);
      if(!Number.isSafeInteger(cursor))return result({error:"invalid"},400);
      const page=rows(`SELECT s.rowid AS pos,n.username,f.owner=s.owner AS creator,e.nickname
        FROM subscribers s JOIN names n ON n.fingerprint=s.owner JOIN feeds f ON f.id=s.feed
        LEFT JOIN editors e ON e.feed=s.feed AND e.person=s.owner
        WHERE s.feed=? AND s.rowid>? ORDER BY s.rowid LIMIT 51`,arg,cursor);
      return result({items:page.slice(0,50).map(({username,creator,nickname})=>({username,creator,nickname})),
        next:page.length>50?page[49].pos:0});
    }
    const owns=f=>rows("SELECT 1 FROM feeds WHERE id=? AND owner=?",f,sender).length>0;
    const flags=f=>owns(f)?3:rows("SELECT coalesce(flags,3) bits FROM editors LEFT JOIN privileges USING(feed,person) JOIN subscribers s ON s.feed=editors.feed AND s.owner=person WHERE editors.feed=? AND person=?",f,sender)[0]?.bits??0;
    const rules=f=>rows("SELECT * FROM channel_rules WHERE feed=?",f)[0]??{mode:"private",slow:0,filtering:0,verified:0};
    function subscribe(f,person){
      if(!rows("SELECT 1 FROM subscribers WHERE feed=? AND owner=?",f,person).length)welcomeBot(sql,f,person,now);
      sql.exec("INSERT OR IGNORE INTO subscribers VALUES(?,?)",f,person);
      sql.exec("INSERT OR IGNORE INTO arrivals VALUES(?,?,?)",f,person,now);
      sql.exec("DELETE FROM applicants WHERE feed=? AND person=?",f,person);
    }
    if(op==="exclude"||op==="restore243"){
      if(sender!==recipient||!owns(arg))return deny();
      const person=rows("SELECT fingerprint FROM names WHERE username=?",data.split(":")[2])[0]?.fingerprint;
      if(!person||person===sender)return deny();
      if(op==="exclude"){
        if(!rows("SELECT 1 FROM subscribers WHERE feed=? AND owner=?",arg,person).length)return deny();
        sql.exec("INSERT OR IGNORE INTO channel_exclusions VALUES(?,?)",arg,person);
        sql.exec("DELETE FROM subscribers WHERE feed=? AND owner=?",arg,person);
        for(const table of ["applicants","editors","privileges"])sql.exec("DELETE FROM "+table+" WHERE feed=? AND person=?",arg,person);
        sql.exec("DELETE FROM helper_mail WHERE feed=? AND dest=?",arg,person);
      }else sql.exec("DELETE FROM channel_exclusions WHERE feed=? AND person=?",arg,person);
      return result({ok:true});
    }
    if(op==="unlock243"){
      const [,,token,price]=data.split(":");
      const item=rows("SELECT f.owner,e.price FROM edition243 e JOIN posts p ON p.rowid=e.post JOIN feeds f ON f.id=p.feed JOIN subscribers s ON s.feed=p.feed WHERE e.token=? AND p.feed=? AND p.stamp<=? AND s.owner=?",token,arg,now,sender)[0];
      if(sender!==recipient||!item||item.price!==Number(price)||item.owner===sender)return deny();
      if(!rows("SELECT 1 FROM unlock243 WHERE token=? AND person=?",token,sender).length){
        if(balance()<item.price)return result({error:"no_credits"},409);
        sql.exec("INSERT INTO unlock243 VALUES(?,?)",token,sender);
        const ref="publication:"+token+":"+sender;
        sql.exec("INSERT INTO scp_awards VALUES(?,?,?,?)",ref,sender,-item.price,now);
        sql.exec("INSERT INTO scp_awards VALUES(?,?,?,?)",ref+":creator",item.owner,item.price,now);
        if(item.price>0)rewardMail(sql,item.owner,now,"Публикация",item.price);
      }
      return result({ok:true});
    }
    if(["resolve","follow","rules","verify","approve","reject","rights","insights"].includes(op)){
      if(sender!==recipient)return deny();
      const [,,value,slug,slow,filter]=data.split(":");
      if(op==="resolve"||op==="follow"){
        const f=rows("SELECT id,title,mode,verified FROM feeds JOIN channel_rules ON feed=id WHERE slug=? AND mode!='private'",arg)[0];
        if(!f)return result({error:"missing_channel"},404);
        if(rows("SELECT 1 FROM subscribers WHERE feed=? AND owner=?",f.id,sender).length)return result({feed:f.id});
        if(excluded(f.id,sender))return deny();
        if(op==="resolve")return result({preview:f});
        if(f.mode==="request"){
          sql.exec("INSERT OR IGNORE INTO applicants VALUES(?,?)",f.id,sender);
          return result({pending:true});
        }
        subscribe(f.id,sender);
        return result({feed:f.id});
      }
      if(op==="verify"){
        if(sender!==root||!rows("SELECT 1 FROM feeds WHERE id=?",arg).length)return deny();
        sql.exec("INSERT INTO channel_rules(feed,verified) VALUES(?,?) ON CONFLICT(feed) DO UPDATE SET verified=excluded.verified",arg,Number(value));
        logAction(data);
        return result({ok:true});
      }
      if(!owns(arg))return deny();
      if(op==="insights"){
        const totals=rows("SELECT sum(views) views,sum(replies) replies,sum(r1+r2+r3) reactions,sum(v1+v2+v3+v4+v5+v6) votes FROM posts p JOIN post_stats t ON t.post=p.rowid WHERE p.feed=? AND p.stamp<=?",arg,now)[0];
        const chart=rows("SELECT p.stamp,coalesce(t.views,0) views,coalesce(t.replies,0) replies,coalesce(t.r1+t.r2+t.r3,0) reactions FROM posts p LEFT JOIN post_stats t ON t.post=p.rowid WHERE p.feed=? AND p.stamp<=? ORDER BY p.stamp DESC,p.rowid DESC LIMIT 14",arg,now);
        const sales=rows("SELECT count(*) sold,coalesce(sum(e.price),0) income FROM edition243 e JOIN posts p ON p.rowid=e.post JOIN unlock243 u ON u.token=e.token WHERE p.feed=?",arg)[0];
        return result({totals:{...totals,...sales,chart,week:count("SELECT count(*) n FROM arrivals WHERE feed=? AND stamp>=?",arg,now-604800000)}});
      }
      if(op==="rules"){
        if(rows("SELECT 1 FROM channel_rules WHERE slug=? AND feed<>?",slug,arg).length)return result({error:"taken"},409);
        sql.exec("INSERT INTO channel_rules(feed,mode,slug,slow,filtering) VALUES(?,?,?,?,?) ON CONFLICT(feed) DO UPDATE SET mode=excluded.mode,slug=excluded.slug,slow=excluded.slow,filtering=excluded.filtering",arg,value,slug==="-"?null:slug,Number(slow),Number(filter));
        if(value!=="request")sql.exec("DELETE FROM applicants WHERE feed=?",arg);
        return result({ok:true});
      }
      const person=rows("SELECT fingerprint FROM names WHERE username=?",value)[0]?.fingerprint;
      if(!person)return deny();
      if(op==="rights"){
        if(!rows("SELECT 1 FROM editors WHERE feed=? AND person=?",arg,person).length)return deny();
        sql.exec("INSERT OR REPLACE INTO privileges VALUES(?,?,?)",arg,person,Number(slug));
      }else{
        if(!rows("SELECT 1 FROM applicants WHERE feed=? AND person=?",arg,person).length)return deny();
        if(excluded(arg,person))return deny();
        if(op==="approve")subscribe(arg,person);
        else sql.exec("DELETE FROM applicants WHERE feed=? AND person=?",arg,person);
      }
      return result({ok:true});
    }
    if(op==="social"){
      const pid=Number(data.split(":")[2]),act=data.split(":")[3];
      const chat=act==="room"||act.startsWith("say");
      if(chat){
        if(pid!==0||sender!==recipient||!rows("SELECT 1 FROM subscribers s JOIN feeds f ON f.id=s.feed WHERE s.feed=? AND s.owner=?",arg,sender).length)return deny();
      }else if(sender!==recipient||!rows("SELECT 1 FROM posts p JOIN subscribers s ON s.feed=p.feed WHERE p.rowid=? AND p.feed=? AND p.stamp<=? AND s.owner=?",pid,arg,now,sender).length)return deny();
      if(act==="pin"||act==="unpin"){
        if(!(flags(arg)&2))return deny();
        if(act==="pin")sql.exec("INSERT OR REPLACE INTO highlights VALUES(?,?)",arg,pid);
        else sql.exec("DELETE FROM highlights WHERE feed=? AND post=?",arg,pid);
      }else if(act==="draw"||act==="enter"){
        const draw=rows("SELECT winner FROM draws WHERE post=?",pid)[0];
        if(!draw||draw.winner)return result({error:"closed"},409);
        if(act==="enter")sql.exec("INSERT OR IGNORE INTO entrants VALUES(?,?)",pid,sender);
        else{
          if(!owns(arg))return deny();
          const prizes=rows("SELECT prizes FROM edition243 WHERE post=?",pid)[0]?.prizes??1;
          const winners=rows("SELECT username FROM entrants JOIN names ON fingerprint=person JOIN subscribers s ON s.owner=person WHERE post=? AND s.feed=? ORDER BY random() LIMIT ?",pid,arg,prizes);
          const winner=winners.length===prizes?winners.map(w=>w.username).join(", @"):"";
          if(!winner)return result({error:"empty_draw"},409);
          sql.exec("UPDATE draws SET winner=? WHERE post=?",winner,pid);
        }
        return result({ok:true});
      }else if(chat||act==="thread"||act.startsWith("comment")){
        let body;
        if(act!=="thread" && act!=="room"){
          try{body=new TextDecoder("utf-8",{fatal:true}).decode(bytes(act.slice(chat?3:7).replaceAll("-","+").replaceAll("_","/"))).trim()}catch{}
          if(!body||body.length>200)return result({error:"invalid"},400);
        }
        const moderation=checkDiscussion(sql,arg,sender,now,body,!!body&&owns(arg),!!body&&!!(flags(arg)&2));
        if(moderation.kind==="ban")return result({moderation,comments:[]});
        if(body&&!moderation.rejected){
          const policy=rules(arg);
          if(policy.filtering && /(?:^|[^а-яё])(?:ху[йеяию]|пизд|бля[дт]|еб[ауё]|ёб|сука|мудак)/iu.test(body))return result({error:"language"},400);
          if(policy.slow && rows("SELECT 1 FROM last_reply WHERE feed=? AND person=? AND stamp>?",arg,sender,now-policy.slow*1000).length)return result({error:"slow"},429);
          sql.exec("INSERT OR REPLACE INTO last_reply VALUES(?,?,?)",arg,sender,now);
          if(chat)sql.exec("INSERT INTO feed_chat VALUES(?,?,?,?)",arg,sender,body,now);
          else sql.exec("INSERT INTO discussion VALUES(?,?,?,?)",pid,sender,body,now);
        }
        if(chat)return result({moderation,comments:rows(`SELECT n.username,m.body,m.stamp,m.pid,m.quote,m.author=? mine FROM (
          SELECT author,body,stamp,0 pid,NULL quote FROM feed_chat WHERE feed=?
          UNION ALL SELECT d.author,d.body,d.stamp,d.post,substr(p.body,1,400) FROM discussion d JOIN posts p ON p.rowid=d.post WHERE p.feed=? AND p.stamp<=?
          ) m LEFT JOIN names n ON n.fingerprint=m.author ORDER BY m.stamp DESC LIMIT 35`,sender,arg,arg,now)});
        return result({moderation,comments:rows("SELECT username,body,stamp,author=? mine FROM discussion LEFT JOIN names ON fingerprint=author WHERE post=? ORDER BY discussion.rowid DESC LIMIT 50",sender,pid)});
      }else{
        const n=Number(act.at(-1));
        if(act.startsWith("vote")&&n>JSON.parse(rows("SELECT choices FROM polls WHERE post=?",pid)[0]?.choices||"[]").length)return result({error:"invalid"},400);
        sql.exec("INSERT OR IGNORE INTO engagement(post,person) VALUES(?,?)",pid,sender);
        if(act.startsWith("react"))sql.exec("UPDATE engagement SET reaction=? WHERE post=? AND person=?",n,pid,sender);
        if(act.startsWith("vote"))sql.exec("UPDATE engagement SET vote=? WHERE post=? AND person=?",n,pid,sender);
      }
      return result({ok:true});
    }
    if(op==="cover"){
      if(sender!==recipient)return deny();
      const image=rows("SELECT image FROM post_covers c WHERE c.id=? AND EXISTS(SELECT 1 FROM posts WHERE rowid=c.post AND stamp<=?) AND EXISTS(SELECT 1 FROM subscribers s WHERE s.feed=c.feed AND s.owner=?)",arg,now,sender)[0];
      return image?result(image):deny();
    }
    if(["avatar","editor","feeds","join","create","post","publish243","code","read","wipe"].includes(op)){
      if(recipient!==sender)return deny();
      if(op==="wipe"){
        if(sender!==root)return deny();
        sql.exec("DELETE FROM relay_items");sql.exec("DELETE FROM cache998");
        sql.exec("DELETE FROM relay_receipts");
        sql.exec("DELETE FROM feed_chat");sql.exec("DELETE FROM posts");
        sql.exec("DELETE FROM bulletin");sql.exec("DELETE FROM helper_mail");
        sql.exec("INSERT OR REPLACE INTO wipe_marker VALUES(1,?)",now);
        logAction("wipe");return result({ok:true});
      }
      if(op==="feeds"){
        const rights={clearance:actor.clearance,canCreate:actor.clearance>=4};
        try{
          const feeds=rows("SELECT id,title,owner,image,coalesce((SELECT verified FROM channel_rules WHERE feed=feeds.id),0) verified FROM feeds LEFT JOIN feed_icons ON feed_icons.feed=feeds.id WHERE owner=? OR id IN (SELECT feed FROM subscribers WHERE owner=?) ORDER BY feeds.rowid DESC LIMIT 100",sender,sender);
          // Keep the signed directory response below the Android 64 KiB limit.
          let remaining=32000;
          return result({...rights,items:feeds.map(f=>{
            const image=f.image || "";
            const avatar=image.length<=remaining?image:"";
            remaining-=avatar.length;
            return {id:f.id,title:f.title,verified:f.verified,mine:Number(f.owner===sender),avatar};
          })});
        }catch(error){
          console.error("Channel list failed",error.name);
          return result({...rights,listUnavailable:true,items:[]});
        }
      }
      if(op==="join"){
        const code=rows("SELECT feed FROM feed_profile WHERE code=? AND expires>?",arg,now)[0]??rows("SELECT feed FROM access_codes WHERE code=? AND expires>?",arg,now)[0];
        if(!code || (data.split(":")[2] && data.split(":")[2]!==code.feed))return result({error:"invalid_code"},404);
        if(excluded(code.feed,sender))return deny();
        if(rules(code.feed).mode==="request"&&!rows("SELECT 1 FROM subscribers WHERE feed=? AND owner=?",code.feed,sender).length){
          sql.exec("INSERT OR IGNORE INTO applicants VALUES(?,?)",code.feed,sender);
          return result({pending:true});
        }
        subscribe(code.feed,sender);
        sql.exec("DELETE FROM access_codes WHERE code=?",arg);
        return result({ok:true,feed:code.feed});
      }
      if(op==="avatar"){
        if(!rows("SELECT 1 FROM feeds WHERE id=? AND owner=?",arg,sender).length)return deny();
        const image=data.split(":")[2];
        if(image==="-")sql.exec("DELETE FROM feed_icons WHERE feed=?",arg);
        else if(image.startsWith("_9j_"))sql.exec("INSERT OR REPLACE INTO feed_icons VALUES(?,?)",arg,image);
        else return result({error:"image"},400);
        return result({ok:true});
      }
      if(op==="editor"){
        if(!rows("SELECT 1 FROM feeds WHERE id=? AND owner=?",arg,sender).length)return deny();
        const [,,name,value]=data.split(":");
        const person=rows("SELECT fingerprint FROM names JOIN subscribers ON owner=fingerprint WHERE feed=? AND username=?",arg,name)[0]?.fingerprint;
        if(!person || sender===person)return result({error:"subscriber"},404);
        if(value==="-")sql.exec("DELETE FROM editors WHERE person=? AND feed=?",person,arg);
        else{
          let nick;
          try{nick=new TextDecoder("utf-8",{fatal:true}).decode(bytes(value.replaceAll("-","+").replaceAll("_","/"))).trim()}catch{return result({error:"nickname"},400)}
          if(!nick || nick.length>32 || /[\x00-\x1f\u202a-\u202e\u2066-\u2069]/.test(nick))return result({error:"nickname"},400);
          sql.exec("INSERT INTO editors VALUES(?,?,?) ON CONFLICT(feed,person) DO UPDATE SET nickname=excluded.nickname",arg,person,nick);
        }
        return result({ok:true});
      }
      if(op==="create" || op==="post" || op==="publish243"){
        let text;
        try{text=new TextDecoder("utf-8",{fatal:true}).decode(bytes(data.split(":").at(-1).replaceAll("-","+").replaceAll("_","/"))).trim()}catch{return result({error:"invalid"},400)}
        if(!text || text.length>(op==="create"?48:400))return result({error:"invalid"},400);
        const availability=settings(rows);
        if(op==="create"){
          if(!availability.channels)return result({error:"sc_closed"},409);
          if(actor.clearance<4)return result({error:"clearance",clearance:actor.clearance},403);
          if(count("SELECT COUNT(*) n FROM feeds WHERE owner=?",sender)>=30)return result({error:"feed_limit"},409);
          sql.exec("INSERT INTO feeds VALUES(?,?,?)",nonce,sender,text);
          sql.exec("INSERT INTO subscribers VALUES(?,?)",nonce,sender);
          sql.exec("INSERT INTO feed_profile VALUES(?,?,?,?)",nonce,now,crypto.randomUUID(),now+43200000);
          return result({id:nonce});
        }
        const owner=rows("SELECT 1 FROM feeds WHERE id=? AND owner=?",arg,sender).length;
        const nick=rows("SELECT nickname FROM editors JOIN subscribers USING(feed) WHERE feed=? AND person=? AND owner=person",arg,sender)[0]?.nickname;
        if(!(flags(arg)&1))return deny();
        const parts=data.split(":").slice(2,-1);
        let delay=0,choices=[],raffle=false,partner="",price=0,prizes=1;
        if(parts[0]?.startsWith("opts")){
          try{
            ({delay,choices,raffle=false,partner="",price=0,prizes=1}=JSON.parse(new TextDecoder().decode(bytes(parts.shift().slice(4).replaceAll("-","+").replaceAll("_","/")))));
            if(typeof raffle!=="boolean"||typeof partner!=="string"||(partner && !/^[a-z][a-z0-9_-]{2,31}$/.test(partner))||!Number.isInteger(delay)||delay<0||delay>43200||!Array.isArray(choices)||choices.length===1||choices.length>6||choices.some(x=>typeof x!=="string"||!x.trim()||x.length>40)||new Set(choices).size!==choices.length)throw Error();
          }catch{return result({error:"invalid"},400)}
        }
        if(!availability.posting || (raffle && !availability.draws))return result({error:"sc_closed"},409);
        if(!Number.isInteger(price)||price<0||price>999||!Number.isInteger(prizes)||prizes<1||prizes>10)return deny();
        if(price && (!owner||parts.length||choices.length||raffle||partner||op!=="publish243"))return deny();
        const pair=partner?rows("SELECT feed FROM channel_rules WHERE slug=?",partner)[0]?.feed:null;
        if(partner&&(!pair||pair===arg||!(flags(pair)&1)))return result({error:"partner"},403);
        const targets=pair?[arg,pair]:[arg];
        for(const f of targets){
          const other=f===arg?pair:arg;
          const byline=other?"Совместно с "+rows("SELECT title FROM feeds WHERE id=?",other)[0].title:owner?"Создатель":"Помощник · "+nick;
          sql.exec("INSERT INTO posts(feed,body,stamp,byline) VALUES(?,?,?,?)",f,price?"Закрытая публикация":text,now+delay*60000,byline);
          const pid=rows("SELECT last_insert_rowid() id")[0].id;
          if(price||raffle)sql.exec("INSERT INTO edition243 VALUES(?,?,?,?,?)",pid,crypto.randomUUID(),price,price?text:null,prizes);
          if(parts.length)sql.exec("INSERT INTO post_covers VALUES(?,?,?,?)",f===arg?nonce:crypto.randomUUID(),f,pid,parts[0]);
          if(choices.length)sql.exec("INSERT INTO polls VALUES(?,?)",pid,JSON.stringify(choices));
          if(raffle)sql.exec("INSERT INTO draws(post) VALUES(?)",pid);
        }
        return result({ok:true});
      }
      if(!rows("SELECT 1 FROM subscribers WHERE feed=? AND owner=?",arg,sender).length)return deny();
      const channel=rows("SELECT title,username,owner=? AS mine FROM feeds JOIN names ON fingerprint=owner WHERE id=?",sender,arg)[0];
      if(!channel)return deny();
      const period=43200000;
      let profile=rows("SELECT created,code,expires FROM feed_profile WHERE feed=?",arg)[0];
      if(!profile || profile.expires<=now){
        const expires=profile?now+period-((now-profile.expires)%period):now+period;
        profile={created:profile?.created??null,code:crypto.randomUUID(),expires};
        sql.exec("INSERT OR REPLACE INTO feed_profile VALUES(?,?,?,?)",arg,profile.created,profile.code,expires);
      }
      if(op==="code")return result(profile);
      return result({profile:{...profile,...channel,serverTime:now,channels243:true,
        excluded:channel.mine?rows("SELECT username FROM channel_exclusions JOIN names ON fingerprint=person WHERE feed=? ORDER BY username LIMIT 100",arg):[],
        agenda:channel.mine?rows("SELECT stamp,substr(coalesce(content,body),1,90) preview FROM posts p LEFT JOIN edition243 e ON e.post=p.rowid WHERE feed=? AND stamp>? ORDER BY stamp LIMIT 60",arg,now):[],
        policy:rules(arg),rights:flags(arg),canVerify:sender===root,
        applications:channel.mine?rows("SELECT username FROM applicants JOIN names ON fingerprint=person WHERE feed=? ORDER BY applicants.rowid LIMIT 30",arg):[],
        avatar:rows("SELECT image FROM feed_icons WHERE feed=?",arg)[0]?.image||"",
        editor:rows("SELECT nickname FROM editors WHERE feed=? AND person=?",arg,sender)[0]?.nickname||"",
        editors:channel.mine?rows("SELECT username,nickname,coalesce(flags,3) rights FROM editors LEFT JOIN privileges USING(feed,person) JOIN names ON fingerprint=person WHERE feed=? ORDER BY username LIMIT 100",arg):[],
        members:count("SELECT COUNT(*) n FROM subscribers WHERE feed=?",arg),
        posts:count("SELECT COUNT(*) n FROM posts WHERE feed=? AND stamp<=?",arg,now)},
        items:rows(`SELECT p.rowid pid,CASE WHEN x.price>0 AND (?=1 OR u.person IS NOT NULL) THEN x.content ELSE p.body END body,
          x.prizes,x.token,CASE WHEN ?=0 AND u.person IS NULL THEN coalesce(x.price,0) ELSE 0 END locked,stamp,byline,h.post IS NOT NULL pinned,
          (SELECT id FROM post_covers WHERE post=p.rowid) cover,
          (SELECT choices FROM polls WHERE post=p.rowid) choices,
          d.post IS NOT NULL raffle,d.winner,
          (SELECT count(*) FROM entrants WHERE post=p.rowid) participants,
          EXISTS(SELECT 1 FROM entrants WHERE post=p.rowid AND person=?) entered,
          (SELECT group_concat(username, ',') FROM (SELECT DISTINCT n.username FROM discussion c JOIN names n ON c.author=n.fingerprint WHERE c.post=p.rowid ORDER BY c.rowid DESC LIMIT 3)) commenters,
          t.*,e.person IS NOT NULL seen,e.reaction mineReaction,e.vote mineVote
          FROM posts p LEFT JOIN edition243 x ON x.post=p.rowid LEFT JOIN unlock243 u ON u.token=x.token AND u.person=? LEFT JOIN draws d ON d.post=p.rowid LEFT JOIN highlights h ON h.feed=p.feed AND h.post=p.rowid
          LEFT JOIN post_stats t ON t.post=p.rowid LEFT JOIN engagement e ON e.post=p.rowid AND e.person=?
          WHERE p.feed=? AND stamp<=? ORDER BY pinned DESC,stamp DESC,p.rowid DESC LIMIT 30`,channel.mine,channel.mine,sender,sender,sender,arg,now)});
    }
    if(["report","o5","alert"].includes(op)){
      if((sender!==recipient && op!=="report") || (op==="alert" && rank[actor.role]<4))return deny();
      let detail;
      try { detail=new TextDecoder("utf-8",{fatal:true}).decode(bytes(arg.replaceAll("-","+").replaceAll("_","/"))).trim(); }
      catch{return result({error:"invalid"},400)}
      if(!detail || detail.length>200 || /[\x00-\x1f]/.test(detail))return result({error:"invalid"},400);
      if(op==="alert"){
        sql.exec("INSERT OR REPLACE INTO bulletin VALUES(1,?,?,?)",nonce,detail,now);
        logAction("alert");
      }else{
        if(count("SELECT count(*) n FROM tickets WHERE actor=?",sender)>=5)return result({error:"ticket_limit"},429);
        if(op==="report"){
          const name=detail.match(/^@([a-z0-9_]{3,32})\b/i)?.[1]?.toLowerCase();
          const target=recipient!==sender ? recipient : name ? rows("SELECT fingerprint FROM names WHERE username=?",name)[0]?.fingerprint : null;
          if(target){
            if(!rows("SELECT 1 FROM names WHERE fingerprint=?",target).length)return result({error:"not_found"},404);
            sql.exec("INSERT INTO profile_reports VALUES(?,?,?,?,?,0)",nonce,target,sender,detail,now);
          }
        }
        sql.exec("INSERT INTO tickets VALUES(?,?,?,?,?)",nonce,sender,op,detail,now);
      }
      return result({ok:true});
    }
    if(rank[actor.role]<3)return result({error:!root && recipient===sender && data==="inspect"?"owner_unconfigured":"forbidden"},403);
    if(op==="dossier"){
      if(!root || !["admin","sysadmin"].includes(actor.role) || recipient===root)return deny();
      if(!rows("SELECT 1 FROM names WHERE fingerprint=?",recipient).length)return result({error:"not_found"},404);
      const visit=rows("SELECT ip,stamp AS lastSeen FROM last_visit WHERE owner=?",recipient)[0];
      const list=rows("SELECT p.rowid AS cursor,p.detail,p.stamp,p.closed,n.username FROM profile_reports p LEFT JOIN names n ON n.fingerprint=p.actor WHERE p.target=? AND p.rowid<? ORDER BY p.rowid DESC LIMIT 21",recipient,Number(arg)||Number.MAX_SAFE_INTEGER);
      return result({...visit,items:list.slice(0,20),next:list.length>20?list[19].cursor:0});
    }
    if(op==="reset"){
      if(sender!==root || recipient!==sender)return deny();
      for(const key of arg==="all"?["packets","top","people"]:[arg])
        sql.exec("INSERT OR REPLACE INTO metric_start VALUES(?,?)",key,now);
      logAction(data);
      return result({ok:true});
    }
    const start=key=>rows("SELECT stamp FROM metric_start WHERE metric=?",key)[0]?.stamp||0;
    const cutoff=key=>Math.max(now,start(key)+ttl);
    if(op==="bindadmin"){
      // Only a signed request from the configured owner may reclaim this reserved name.
      if(!root || sender!==root || recipient!==sender)return deny();
      const mine=rows("SELECT username FROM names WHERE fingerprint=?",sender)[0]?.username;
      const previous=rows("SELECT fingerprint FROM names WHERE username='admin'")[0]?.fingerprint;
      if(previous===sender)return result({ok:true,address:"admin",repeat:true});
      if(mine!=="user_"+sender.slice(0,16) || (previous??"none")!==arg)
        return result({error:"binding_changed"},409);
      if(previous){
        const alias="user_"+previous.slice(0,16);
        if(rows("SELECT 1 FROM names WHERE username=?",alias).length)return result({error:"alias_taken"},409);
        sql.exec("UPDATE names SET username=? WHERE fingerprint=?",alias,previous);
        sql.exec("INSERT INTO staff_log VALUES(?,?,?,?)",sender,previous,"address:"+alias,now);
      }
      sql.exec("UPDATE names SET username='admin' WHERE fingerprint=?",sender);
      logAction("address:admin");
      return result({ok:true,address:"admin"});
    }
    if(op==="people"){
      const items=rows("SELECT username,fingerprint FROM names ORDER BY username LIMIT 51 OFFSET ?",Number(arg));
      return result({items:items.slice(0,50),more:items.length>50});
    }
    if(op==="metrics"){
      if(recipient===root && sender!==root)return deny();
      const profile=rows("SELECT username FROM names WHERE fingerprint=?",recipient)[0];
      if(!profile)return result({error:"not_found"},404);
      const person=personnel(recipient),after=cutoff("people");
      return result({...profile,...person,...badge(sql,recipient),until:person.blocked?until(recipient):0,
        online:count("SELECT count(*) n FROM relay_presence WHERE owner=? AND expires>?",recipient,now),
        sent:count("SELECT count(*) n FROM relay_receipts WHERE sender=? AND expires>?",recipient,after),
        received:count("SELECT count(*) n FROM relay_receipts WHERE recipient=? AND expires>?",recipient,after),
        outgoing:count("SELECT count(*) n FROM relay_items WHERE sender=?",recipient),
        incoming:count("SELECT count(*) n FROM relay_items WHERE recipient=?",recipient),
        channels:count("SELECT count(*) n FROM feeds WHERE owner=?",recipient),
        subscriptions:count("SELECT count(*) n FROM subscribers WHERE owner=?",recipient),since:start("people")});
    }
    if(op==="stats")return result({users:count("SELECT count(*) n FROM names"),online:count("SELECT count(*) n FROM relay_presence WHERE expires>?",now),pending:count("SELECT count(*) n FROM relay_items"),blocked:count("SELECT count(*) n FROM personnel WHERE blocked=1"),packetStart:start("packets"),topStart:start("top"),packets:count("SELECT count(*) n FROM relay_receipts WHERE expires>?",cutoff("packets")),top:rows("SELECT username,count(*) n FROM relay_receipts JOIN names ON fingerprint=sender WHERE expires>? AND sender IS NOT ? GROUP BY sender ORDER BY n DESC LIMIT 5",cutoff("top"),root)});
    if(op==="audit")return result({items:rows("SELECT a.username actor,t.username target,change,stamp FROM staff_log LEFT JOIN names a ON a.fingerprint=actor LEFT JOIN names t ON t.fingerprint=target ORDER BY staff_log.rowid DESC LIMIT 40")});
    if(op==="roster")return result({items:rows("SELECT username,COALESCE(t.title,'') badge,CASE WHEN n.fingerprint=? THEN 'sysadmin' ELSE role END role,CASE WHEN n.fingerprint=? THEN 5 ELSE clearance END level FROM names n LEFT JOIN personnel p ON p.fingerprint=n.fingerprint LEFT JOIN badge_assignments a ON a.owner=n.fingerprint LEFT JOIN badge_titles t ON t.id=a.title_id WHERE n.fingerprint=? OR role!='user' OR t.id IS NOT NULL ORDER BY username LIMIT 100",root,root,root)});
    if(op==="reports"||op==="council"){
      if(rank[actor.role]<4)return deny();
      return result({items:rows("SELECT t.id,n.username,t.detail,t.stamp,u.username AS subject FROM tickets t JOIN names n ON n.fingerprint=t.actor LEFT JOIN profile_reports p ON p.id=t.id LEFT JOIN names u ON u.fingerprint=p.target WHERE t.kind=? ORDER BY t.stamp LIMIT 12",op==="reports"?"report":"o5")});
    }
    if(op==="close"){
      const item=rows("SELECT kind,actor FROM tickets WHERE id=?",arg)[0];
      if(!item || rank[actor.role]<4)return deny();
      sql.exec("UPDATE profile_reports SET closed=1 WHERE id=?",arg);
      sql.exec("INSERT INTO helper_mail VALUES(?,?,NULL,?,?)",nonce,item.actor,item.kind==="o5"?"Обращение в Совет O5 закрыто":"Ваша жалоба закрыта администрацией",now);
      sql.exec("DELETE FROM tickets WHERE id=?",arg);
      logAction(data);return result({ok:true});
    }
    const target=sql.exec("SELECT username FROM names WHERE fingerprint=?",recipient).toArray()[0];
    if(!target)return result({error:"not_found"},404);
    const old=personnel(recipient);
    if(op==="sysadmin"){
      if(!root || sender!==root || recipient===root || removed(recipient) ||
         (arg==="1" ? old.blocked || old.role==="sysadmin" : old.role!=="sysadmin"))return deny();
      sql.exec("DELETE FROM policies WHERE owner=?",recipient);
      sql.exec("DELETE FROM badge_assignments WHERE owner=?",recipient);
      sql.exec("INSERT OR REPLACE INTO personnel VALUES(?,?,?,?)",recipient,arg==="1"?"sysadmin":"user",arg==="1"?5:1,old.blocked);
      logAction(data);
    }else if(op==="grantxp"){
      if(actor.role!=="sysadmin"||Number(arg)>100000||removed(recipient))return deny();
      const ref=data.split(":")[2]||nonce;
      const command="xp:"+recipient+":"+arg;
      const previous=rows("SELECT command FROM sc_ops WHERE actor=? AND ref=?",sender,ref)[0];
      if(previous && previous.command!==command)return result({error:"sc_conflict"},409);
      if(!previous){
        sql.exec("INSERT INTO sc_ops VALUES(?,?,?)",sender,ref,command);
        sql.exec("INSERT INTO xp_grants VALUES(?,?) ON CONFLICT(owner) DO UPDATE SET total=total+excluded.total",recipient,Number(arg));
        logAction("grantxp:"+arg);
        sql.exec("INSERT INTO helper_mail VALUES(?,?,NULL,?,?)",nonce,recipient,"SYSADMIN начислил вам "+arg+" XP.",now);
      }
    }else if(["warn","pardon","rejectban"].includes(op)){
      if(sender===recipient||recipient===root||rank[actor.role]<=rank[old.role])return deny();
      if(op==="warn"){
        const note=decodeNote(arg);
        if(!note||old.blocked)return result({error:"invalid"},400);
        const total=count("SELECT COUNT(*) n FROM traces WHERE owner=? AND kind='warn' AND stamp>?",recipient,now-604800000)+1;
        sql.exec("INSERT INTO traces VALUES(?,'warn',?,?)",recipient,note,now);
        sql.exec("INSERT INTO helper_mail VALUES(?,?,NULL,?,?)",nonce,recipient,"Предупреждение "+total+"/"+control.threshold+" • "+note,now);
        logAction("warn:"+total+":"+note);
        if(total>=control.threshold){
          sql.exec("DELETE FROM traces WHERE owner=? AND kind='warn'",recipient);
          sql.exec("INSERT OR REPLACE INTO personnel VALUES(?,?,?,1)",recipient,old.role,old.clearance);
          sql.exec("INSERT OR REPLACE INTO suspensions VALUES(?,?)",recipient,now+control.minutes*60000);
          sql.exec("DELETE FROM relay_presence WHERE owner=?",recipient);
          sql.exec("DELETE FROM appeals WHERE owner=?",recipient);
          logAction("ban:"+control.minutes);
        }
      }else{
        if(rank[actor.role]<4||!old.blocked||!(mask&2)||!rows("SELECT 1 FROM appeals WHERE owner=? AND decision IS NULL AND stamp=?",recipient,Number(arg)).length)return deny();
        const decision=op==="pardon"?"Блокировка снята":"Апелляция отклонена";
        sql.exec("UPDATE appeals SET decision=? WHERE owner=?",decision,recipient);
        sql.exec("INSERT INTO helper_mail VALUES(?,?,NULL,?,?)",nonce,recipient,decision,now);
        if(op==="pardon"){
          sql.exec("UPDATE personnel SET blocked=0 WHERE fingerprint=?",recipient);
          sql.exec("DELETE FROM suspensions WHERE owner=?",recipient);
        }
        logAction(op);
        return result({decision});
      }
    }else if(op==="appoint"){
      const duration=Number(data.split(":")[3]??0),bits=Number(data.split(":")[4]??63);
      const prev=policy(recipient);
      if(bits>63||duration>525600||((bits&mask)!==bits && ["admin","moderator"].includes(arg))|| (duration && (prev?.expires || rank[old.role]>rank[arg])))return deny();
      if(rank[actor.role]<4 || rank[arg]>=rank[actor.role] || sender===recipient ||
          recipient===root || rank[old.role]>=rank[actor.role] || old.clearance>actor.clearance)return deny();
      const name=badgeName(data);
      if(!name)return result({error:"badge_name"},400);
      const {title,slug}=name;
      let def=rows("SELECT id,title,base FROM badge_titles WHERE slug=?",slug)[0];
      if(def && rank[def.base]>=rank[actor.role])return deny();
      if(!def){
        if(count("SELECT COUNT(*) n FROM badge_titles")>=50)return result({error:"badge_limit"},409);
        sql.exec("INSERT INTO badge_titles VALUES(?,?,?,?)",nonce,title,arg,slug);
        def={id:nonce,title};
      }
      const label=rows("SELECT title_id FROM badge_assignments WHERE owner=?",recipient)[0]?.title_id??null;
      sql.exec("INSERT OR REPLACE INTO policies VALUES(?,?,?,?,?,?,?)",recipient,bits,duration?now+duration*60000:null,old.role,old.clearance,label,prev?.mask??null);
      // A template supplies the label. The selected permissions belong to this recipient only.
      sql.exec("INSERT OR REPLACE INTO personnel VALUES(?,?,?,?)",recipient,arg,old.clearance,old.blocked);
      sql.exec("INSERT OR REPLACE INTO badge_assignments VALUES(?,?)",recipient,def.id);
      logAction("assign:"+def.title+" • "+arg+" • L"+old.clearance);
      return result({...target,...personnel(recipient),...badge(sql,recipient)});
    }
    if(op==="pin"){
      // A cosmetic badge never writes to personnel, even for the owner.
      if(rank[actor.role]<4 || (recipient!==sender && (recipient===root || rank[actor.role]<=rank[old.role])))return deny();
      if(arg==="-"){
        sql.exec("DELETE FROM badge_assignments WHERE owner=?",recipient);
        logAction("unpin");
      }else{
        const def=rows("SELECT title,base FROM badge_titles WHERE id=?",arg)[0];
        if(!def || rank[def.base]>=rank[actor.role])return deny();
        sql.exec("INSERT OR REPLACE INTO badge_assignments VALUES(?,?)",recipient,arg);
        logAction("pin:"+def.title);
      }
      return result({...target,...old,...badge(sql,recipient)});
    }
    if(op!=="sysadmin"&&data!=="inspect"&&op!=="warn"&&op!=="grantxp"){
      if(sender===recipient||recipient===root||rank[actor.role]<=rank[old.role])return result({error:"forbidden"},403);
      if(op==="erase"){
        if(sender!==root)return deny();
        sql.exec("DELETE FROM bot_events WHERE person=? OR handle IN (SELECT handle FROM bots WHERE owner=?)",recipient,recipient);
        sql.exec("DELETE FROM bot_channels WHERE handle IN (SELECT handle FROM bots WHERE owner=?)",recipient);
        sql.exec("UPDATE bots SET secret=NULL WHERE owner=?",recipient);
        for(const table of ["policies","traces","appeals","xp_grants","beta500"])sql.exec("DELETE FROM "+table+" WHERE owner=?",recipient);
        sql.exec("INSERT OR IGNORE INTO removed_accounts VALUES(?)",recipient);
        for(const table of ["relay_items","relay_receipts","relay_links","cache998"])sql.exec("DELETE FROM "+table+" WHERE sender=? OR recipient=?",recipient,recipient);
        if(rows("SELECT 1 FROM sqlite_master WHERE name='signals'").length)sql.exec("DELETE FROM signals WHERE sender=? OR recipient=?",recipient,recipient);
        sql.exec("DELETE FROM agent_codes WHERE owner=?",recipient);
        sql.exec("DELETE FROM helper_mail WHERE dest=? OR feed IN (SELECT id FROM feeds WHERE owner=?)",recipient,recipient);
        sql.exec("DELETE FROM editors WHERE person=?",recipient);
        for(const table of ["feed_icons","editors","feed_profile","posts","access_codes","subscribers"])sql.exec("DELETE FROM "+table+" WHERE feed IN (SELECT id FROM feeds WHERE owner=?)",recipient);
        for(const table of ["privacy_rules","helper_hidden","feeds","subscribers","relay_keys","relay_presence","suspensions"])sql.exec("DELETE FROM "+table+" WHERE owner=?",recipient);
        sql.exec("DELETE FROM badge_assignments WHERE owner=?",recipient);
        sql.exec("DELETE FROM badge_hidden WHERE owner=?",recipient);
        sql.exec("DELETE FROM personnel WHERE fingerprint=?",recipient);
        sql.exec("DELETE FROM tickets WHERE id IN (SELECT id FROM profile_reports WHERE target=?)",recipient);
        sql.exec("DELETE FROM profile_reports WHERE target=? OR actor=?",recipient,recipient);
        sql.exec("DELETE FROM last_visit WHERE owner=?",recipient);
        sql.exec("DELETE FROM tickets WHERE actor=?",recipient);
        sql.exec("DELETE FROM names WHERE fingerprint=?",recipient);
        logAction("erase");return result({ok:true});
      }
      const flag=op==="block"||op==="ban"||data==="unblock";
      const def=op==="assign"?rows("SELECT title,base FROM badge_titles WHERE id=?",arg)[0]:null;
      if(op==="assign" && !def)return deny();
      const [role,level]=flag?[old.role,old.clearance]:def?[def.base,data.split(":")[2]]:data.split(":");
      if(!flag&&(rank[actor.role]<4||rank[role]>=rank[actor.role]||Number(level)>actor.clearance))return result({error:"forbidden"},403);
      if(!flag){
        if(mask!==63 && role==="moderator")return deny();
        sql.exec("DELETE FROM policies WHERE owner=?",recipient);
      }else sql.exec("DELETE FROM appeals WHERE owner=?",recipient);
      sql.exec("INSERT OR REPLACE INTO personnel VALUES(?,?,?,?)",recipient,role,Number(level),flag?Number(op!=="unblock"):old.blocked);
      if(def)sql.exec("INSERT OR REPLACE INTO badge_assignments VALUES(?,?)",recipient,arg);
      else if(!flag)sql.exec("DELETE FROM badge_assignments WHERE owner=?",recipient);
      if(flag)sql.exec("DELETE FROM suspensions WHERE owner=?",recipient);
      if(op==="block" && arg)sql.exec("INSERT INTO suspensions VALUES(?,?)",recipient,now+Number(arg)*3600000);
      if(op==="ban" && arg!=="-1")sql.exec("INSERT INTO suspensions VALUES(?,?)",recipient,now+Number(arg)*60000);
      if(op==="block"||op==="ban")sql.exec("DELETE FROM relay_presence WHERE owner=?",recipient);
      logAction(def?"assign:"+def.title+" • "+role+" • L"+level:data);
    }
    const log=!(mask&32)?[]:sql.exec("SELECT names.username AS actor,change,stamp FROM staff_log JOIN names ON names.fingerprint=staff_log.actor WHERE target=? ORDER BY staff_log.rowid DESC LIMIT 10",recipient).toArray();
    const extra=recipient!==root && rank[actor.role]>rank[old.role]?{
      expires:policy(recipient)?.expires??0,mask:policy(recipient)?.mask??63,
      history:rank[actor.role]>=4&&(mask&32)?rows("SELECT note,stamp FROM traces WHERE owner=? AND kind='name' ORDER BY stamp DESC LIMIT 20",recipient):[],
      warnings:rows("SELECT note,stamp FROM traces WHERE owner=? AND kind='warn' AND stamp>? ORDER BY stamp DESC LIMIT 10",recipient,now-604800000)
    }:{};
    return result({beta500:sender===root&&!!rows("SELECT 1 FROM beta500 WHERE owner=?",recipient).length,owner:sender===root,canDelegate:sender===root&&recipient!==root&&!removed(recipient),self:sender===recipient,...(actor.role==="sysadmin"?{granted:granted260(recipient),recipientCredits:credits260(recipient)}:{}),...extra,...target,...personnel(recipient),...badge(sql,recipient),until:until(recipient),actor:actor.role,log});
  }
  if(recipient && removed(recipient))return result({error:"removed",subject:recipient},403);
  if(["send","invite","accept","put998","get998"].includes(action)&&personnel(recipient).blocked)return result({error:"blocked",subject:recipient,until:until(recipient)},403);
  if(action==="key"){
   const old=sql.exec("SELECT key FROM relay_keys WHERE owner=?",sender).toArray()[0];
   if(old&&old.key!==data)return result({error:"key_conflict"},409);
   sql.exec("INSERT OR IGNORE INTO relay_keys VALUES(?,?,?)",sender,data,JSON.stringify({action,sender,recipient,id,data,nonce,issuedAt,signature}));
   return result({ok:true});
  }
  if(action==="put998" || action==="get998"){
   const rows=(q,...args)=>sql.exec(q,...args).toArray();
   const deny=()=>result({error:"forbidden"},403);
   if(sender===recipient||rows("SELECT 1 FROM relay_links WHERE state='declined' AND ((sender=? AND recipient=?) OR (sender=? AND recipient=?))",sender,recipient,recipient,sender).length)return deny();
   if(action==="get998"){
    const chunk=rows("SELECT data,proof,public_key AS key FROM cache998 JOIN names ON fingerprint=sender WHERE sender=? AND recipient=? AND id=? AND expires>?",recipient,sender,id,now)[0];
    return chunk?result(chunk):result({error:"not_cached"},404);
   }
   if(!rows("SELECT 1 FROM relay_keys WHERE owner=?",recipient).length)return result({error:"recipient_unavailable"},404);
   if(rows("SELECT 1 FROM cache998 WHERE sender=? AND recipient=? AND id=?",sender,recipient,id).length)return result({ok:true},201);
   if(rows("SELECT count(*) n FROM cache998 WHERE sender=?",sender)[0].n>=1024)return result({error:"storage_full"},409);
   sql.exec("INSERT INTO cache998 VALUES(?,?,?,?,?,?)",sender,recipient,id,data,JSON.stringify({nonce,issuedAt,signature}),now+86400000);
   return result({ok:true},201);
  }
  if(action==="get"){
   const row=sql.exec("SELECT relay_keys.proof,names.public_key FROM relay_keys JOIN names ON names.fingerprint=relay_keys.owner WHERE relay_keys.owner=?",recipient).toArray()[0];
   return row?result({proof:JSON.parse(row.proof),key:row.public_key}):result({error:"key_unavailable"},404);
  }
  // A signed, successfully queued envelope from the invited account back to
  // the inviter is evidence that it initiated communication. This reconciles
  // existing trusted conversations with clients predating contact invitations.
  // Never reopen an explicitly declined invitation.
  function reconcileInvites(owner){
   sql.exec(`UPDATE relay_links SET state='accepted',expires=0
     WHERE sender=? AND state='pending' AND (
       EXISTS(SELECT 1 FROM relay_items WHERE relay_items.sender=relay_links.recipient AND relay_items.recipient=relay_links.sender)
       OR EXISTS(SELECT 1 FROM relay_receipts WHERE relay_receipts.sender=relay_links.recipient AND relay_receipts.recipient=relay_links.sender)
     )`,owner);
  }
  if(action==="invite"){
   if(!sql.exec("SELECT 1 FROM names WHERE fingerprint=?",recipient).toArray().length)return result({error:"recipient_unavailable"},404);
   reconcileInvites(sender);
   const existing=sql.exec("SELECT state FROM relay_links WHERE sender=? AND recipient=?",sender,recipient).toArray()[0];
   const reverse=sql.exec("SELECT state FROM relay_links WHERE sender=? AND recipient=?",recipient,sender).toArray()[0];
   if(existing?.state==="declined"||reverse?.state==="declined")return result({ok:true,state:"declined"});
   if(reverse?.state==="pending"){
    sql.exec("UPDATE relay_links SET state='accepted',expires=0 WHERE sender=? AND recipient=?",recipient,sender);
    if(existing?.state==="pending")sql.exec("DELETE FROM relay_links WHERE sender=? AND recipient=?",sender,recipient);
    return result({ok:true,state:"accepted"});
   }
   if(reverse?.state==="accepted"||existing?.state==="accepted")return result({ok:true,state:"accepted"});
   if(existing)return result({ok:true,state:existing.state});
   if(sql.exec("SELECT COUNT(*) AS n FROM relay_links WHERE sender=?",sender).toArray()[0].n>=200||
      sql.exec("SELECT COUNT(*) AS n FROM relay_links WHERE recipient=?",recipient).toArray()[0].n>=200)return result({error:"contact_limit"},429);
   sql.exec("INSERT INTO relay_links VALUES(?,?,?,?)",sender,recipient,"pending",now+ttl);
   reconcileInvites(sender);
   const state=sql.exec("SELECT state FROM relay_links WHERE sender=? AND recipient=?",sender,recipient).toArray()[0].state;
   return result({ok:true,state});
  }
  if(action==="accept"){
   const link=sql.exec("SELECT state FROM relay_links WHERE sender=? AND recipient=?",recipient,sender).toArray()[0];
   if(!link||link.state==="declined")return result({error:"no_pending_invite"},404);
   sql.exec("UPDATE relay_links SET state='accepted',expires=0 WHERE sender=? AND recipient=?",recipient,sender);
   return result({ok:true});
  }
  if(action==="forget"){
   sql.exec("DELETE FROM relay_links WHERE sender=? AND recipient=?",sender,recipient);
   sql.exec("UPDATE relay_links SET state='declined',expires=? WHERE sender=? AND recipient=?",now+ttl,recipient,sender);
   return result({ok:true});
  }
  if(action==="poll" || action==="quiet"){
   const [,sid,model]=data.split(":");
   if(sid){
     const previous=sql.exec("SELECT revoked,seen FROM login_devices WHERE owner=? AND sid=?",sender,sid).toArray()[0];
     if(previous?.revoked)return result({error:"ended_session"},403);
     if(model && (!previous || now-previous.seen>=60000)){
       sql.exec("INSERT INTO login_devices(owner,sid,model,seen) VALUES(?,?,?,?) ON CONFLICT(owner,sid) DO UPDATE SET seen=excluded.seen,model=excluded.model",sender,sid,(decodeNote(model)||"Android").slice(0,48),now);
     }
   }
   if(data==="lite"||data.startsWith("lite:")){
    const wipe=sql.exec("SELECT stamp FROM wipe_marker WHERE slot=1").toArray()[0]?.stamp??0;
    return result({lite:true,granted:granted260(sender),wipe,item:nextEnvelope(),ackNext:true});
   }
   reconcileInvites(sender);
   if(data.startsWith("privacy")){
    sql.exec("INSERT INTO privacy_rules VALUES(?,?,?) ON CONFLICT(owner) DO UPDATE SET hidden=excluded.hidden,invites=excluded.invites WHERE hidden!=excluded.hidden OR invites!=excluded.invites",sender,Number(canHidePresence && data[7]==="1"),Number(data[8]));
   }
   const hiding=concealed(sender,actor.role);
   if(hiding)sql.exec("DELETE FROM relay_presence WHERE owner=?",sender);
   if(action==="poll"){
    if(root && sender!==root){
      const ip=typeof clientIp==="string" && /^[0-9a-f:.]{2,45}$/i.test(clientIp)?clientIp:null;
      sql.exec("INSERT INTO last_visit VALUES(?,?,?) ON CONFLICT(owner) DO UPDATE SET stamp=excluded.stamp,ip=excluded.ip WHERE last_visit.stamp<=excluded.stamp-10000 OR last_visit.ip IS NOT excluded.ip",sender,now,ip);
    }
    if(!hiding)sql.exec("INSERT INTO relay_presence VALUES(?,?) ON CONFLICT(owner) DO UPDATE SET expires=excluded.expires WHERE relay_presence.expires<=excluded.expires-10000",sender,now+45000);
   }
   const requests=sql.exec("SELECT names.username,relay_links.sender AS fingerprint FROM relay_links JOIN names ON names.fingerprint=relay_links.sender WHERE relay_links.recipient=? AND relay_links.state='pending' ORDER BY relay_links.rowid LIMIT 100",sender).toArray();
   const outgoing=sql.exec("SELECT recipient AS fingerprint,state FROM relay_links WHERE sender=? LIMIT 200",sender).toArray();
   const accepted=sql.exec("SELECT recipient AS fingerprint FROM relay_links WHERE sender=? AND state='accepted' UNION SELECT sender AS fingerprint FROM relay_links WHERE recipient=? AND state='accepted'",sender,sender).toArray().map(x=>x.fingerprint);
   // Only lookup accepted peers or existing outgoing requests. Never disclose presence to pending contacts.
   const peers400=[...new Set([...accepted,...outgoing.map(x=>x.fingerprint)])];
   const statuses400=peers400.length?sql.exec(`SELECT j.value AS peer,p.expires,u.blocked,s.until_ms
      FROM json_each(?) j LEFT JOIN relay_presence p ON p.owner=j.value
      LEFT JOIN personnel u ON u.fingerprint=j.value
      LEFT JOIN suspensions s ON s.owner=j.value`,JSON.stringify(peers400)).toArray():[];
   const visible400=new Set(statuses400.filter(p=>!p.blocked&&p.expires>now).map(p=>p.peer));
   const online=accepted.filter(peer=>visible400.has(peer));
   const bans={};
   for(const p of statuses400)if(p.blocked)bans[p.peer]=p.until_ms??-1;
   const wipe=sql.exec("SELECT stamp FROM wipe_marker WHERE slot=1").toArray()[0]?.stamp??0;
   const notices=sql.exec("SELECT m.id,m.feed FROM helper_mail m LEFT JOIN helper_rewards g ON m.id=g.id WHERE m.dest=? AND (m.feed IS NOT NULL OR g.id IS NOT NULL) ORDER BY m.rowid DESC LIMIT 80",sender).toArray();
   const invites=notices.filter(m=>m.feed);
   const rewards=notices.filter(m=>!m.feed);
   return result({credits:credits260(sender),premiumEnd:premiumEnd(sql,sender),sessionsSupported:true,canHidePresence,privacySupported:true,granted:sql.exec("SELECT total FROM xp_grants WHERE owner=?",sender).toArray()[0]?.total??0,liteSupported:true,rewardCount:rewards.length,rewardLast:rewards[0]?.id||"",inviteCount:invites.length,inviteLast:invites[0]?.id||"",bans,wipe,bulletin:sql.exec("SELECT id,detail FROM bulletin WHERE stamp>?",now-86400000).toArray()[0],quietSupported:true,ackNext:true,item:nextEnvelope(),requests,outgoing,accepted,online});
  }
  function nextEnvelope(){
   const row=sql.exec("SELECT relay_items.*,names.public_key,names.username FROM relay_items JOIN names ON names.fingerprint=relay_items.sender WHERE recipient=? ORDER BY relay_items.rowid LIMIT 1",sender).toArray()[0];
   return row?{sender:row.sender,id:row.id,recipient:row.recipient,data:row.data,signature:row.signature,key:row.public_key,username:row.username}:null;
  }
  if(action==="defer"){
   // Move only this authenticated recipient's failed envelope behind the rest.
   // Preserve expiry and deduplication, and never create a delivery receipt.
   sql.exec("UPDATE relay_items SET rowid=(SELECT MAX(rowid)+1 FROM relay_items) WHERE recipient=? AND sender=? AND id=?",sender,recipient,id);
   return result({ok:true});
  }
  if(action==="ack"||action==="ackNext"){
   const item=sql.exec("SELECT 1 FROM relay_items WHERE recipient=? AND sender=? AND id=?",sender,recipient,id).toArray()[0];
   if(item){sql.exec("INSERT OR IGNORE INTO relay_receipts VALUES(?,?,?,?)",recipient,id,sender,now+ttl);sql.exec("DELETE FROM relay_items WHERE recipient=? AND sender=? AND id=?",sender,recipient,id);}
   return result(action==="ackNext"?{ok:true,item:nextEnvelope()}:{ok:true});
  }
  if(!sql.exec("SELECT 1 FROM relay_keys WHERE owner=?",recipient).toArray().length)return result({error:"recipient_unavailable"},404);
  const consumed=sql.exec("SELECT recipient FROM relay_receipts WHERE sender=? AND id=?",sender,id).toArray()[0];
  if(consumed)return consumed.recipient===recipient?result({ok:true,consumed:true},201):result({error:"conflict"},409);
  const previous=sql.exec("SELECT recipient FROM relay_items WHERE sender=? AND id=?",sender,id).toArray()[0];
  if(previous)return previous.recipient===recipient?result({ok:true},201):result({error:"conflict"},409);
  const transient=/^f123[0-9a-f]{4}-[0-9a-f]{4}-8/.test(id);
  const queue=queues123[transient?0:data.length>8192?1:2];
  for(const [col,who] of [["sender",sender],["recipient",recipient]]){
   const full=sql.exec(`SELECT 1 FROM relay_items WHERE ${col}=? AND ${queue.where} LIMIT 1 OFFSET ${queue.limit-1}`,who).toArray().length;
   if(full)return result({error:"mailbox_full",queue:queue.name},429);
  }
  sql.exec("INSERT INTO relay_items VALUES(?,?,?,?,?,?)",sender,id,recipient,data,JSON.stringify({nonce,issuedAt,signature}),now+(transient?120000:ttl));
  return result({ok:true},201);
 });
}

