import { verifySignal, SIGNAL_TTL } from "./protocol.mjs";
const result=(body,status=200)=>({body,status});
export function initSignals(sql) {
  sql.exec("CREATE TABLE IF NOT EXISTS signal_nonces (sender TEXT NOT NULL, nonce TEXT NOT NULL, expires INTEGER NOT NULL, PRIMARY KEY(sender,nonce))");
  sql.exec("CREATE INDEX IF NOT EXISTS nonce_expiry ON signal_nonces(expires)");
  sql.exec("CREATE TABLE IF NOT EXISTS signals (id TEXT PRIMARY KEY, sender TEXT NOT NULL, recipient TEXT NOT NULL, expires INTEGER NOT NULL, envelope TEXT NOT NULL)");
  sql.exec("CREATE INDEX IF NOT EXISTS signal_inbox ON signals(recipient,expires)");
  sql.exec("CREATE INDEX IF NOT EXISTS signal_expiry ON signals(expires)");
}
export async function handleSignal(sql, transaction, body, now=Date.now()) {
  if (!body || typeof body.sender!=="string" || !/^[0-9a-f]{64}$/.test(body.sender)) return result({error:"invalid_signal"},400);
  const owner=sql.exec("SELECT public_key FROM names WHERE fingerprint=?",body.sender).toArray()[0];
  if (!owner) return result({error:"unregistered_key"},403);
  let signal;
  try { signal=await verifySignal(body,owner.public_key,now); }
  catch { return result({error:"invalid_signal"},400); }
  return transaction(()=>{
    sql.exec("DELETE FROM signals WHERE expires <= ?",now);
    sql.exec("DELETE FROM signal_nonces WHERE expires <= ?",now);
    const {sender,recipient,nonce,action,session}=signal;
    if (sql.exec("SELECT 1 FROM signal_nonces WHERE sender=? AND nonce=?",sender,nonce).toArray().length) return result({error:"replay"},409);
    if (sql.exec("SELECT COUNT(*) AS n FROM signal_nonces WHERE sender=?",sender).toArray()[0].n>=120) return result({error:"rate_limit"},429);
    sql.exec("INSERT INTO signal_nonces VALUES(?,?,?)",sender,nonce,now+2*SIGNAL_TTL+1000);
    if(action==="poll") {
      // Read without deleting: the receiver acknowledges separately after processing.
      const rows=sql.exec("SELECT signals.id,signals.envelope,names.public_key FROM signals JOIN names ON names.fingerprint=signals.sender WHERE signals.recipient=? ORDER BY signals.rowid LIMIT 1",sender).toArray();
      return result({signals:rows.map(r=>({id:r.id,...JSON.parse(r.envelope),key:r.public_key}))});
    }
    if(action==="ack") {
      sql.exec("DELETE FROM signals WHERE id=? AND recipient=?",session,sender);
      return result({ok:true});
    }
    if(!sql.exec("SELECT 1 FROM names WHERE fingerprint=?",recipient).toArray().length) return result({error:"recipient_unknown"},404);
    if(sql.exec("SELECT COUNT(*) AS n FROM signals WHERE recipient=?",recipient).toArray()[0].n>=48 ||
       sql.exec("SELECT COUNT(*) AS n FROM signals WHERE sender=?",sender).toArray()[0].n>=48) return result({error:"mailbox_full"},429);
    const id=crypto.randomUUID();
    sql.exec("INSERT INTO signals VALUES(?,?,?,?,?)",id,sender,recipient,now+SIGNAL_TTL,JSON.stringify(signal));
    return result({id},201);
  });
}
