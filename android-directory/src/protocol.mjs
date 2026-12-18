// Public key ownership only; never accepts passwords or message content.
export const normalize = name => {
  if (typeof name !== "string" || !/^[a-zA-Z0-9_]{3,32}$/.test(name)) throw new Error("invalid_username");
  return name.toLowerCase();
};
export function claimPayload(name, time) {
  return new TextEncoder().encode("scp-directory-claim-v1\n" + normalize(name) + "\n" + time);
}
function decode(s, max) {
  if (typeof s !== "string" || s.length > max || !/^[A-Za-z0-9+/]+={0,2}$/.test(s)) throw new Error("invalid_encoding");
  return Uint8Array.from(atob(s), c => c.charCodeAt(0));
}
// Android ECDSA signatures are DER, while WebCrypto expects fixed-size r || s.
export function derToRaw(der) {
  if (der.length < 8 || der.length > 72 || der[0] !== 48 || der[1] !== der.length - 2) throw new Error("invalid_signature");
  let p = 2;
  const raw = new Uint8Array(64);
  for (let i = 0; i < 2; i++) {
    if (der[p++] !== 2) throw new Error("invalid_signature");
    let n = der[p++];
    if (n < 1 || n > 33 || p + n > der.length || (der[p] & 128)) throw new Error("invalid_signature");
    if (n > 1 && der[p] === 0) {
      if (!(der[p + 1] & 128)) throw new Error("invalid_signature");
      p++; n--;
    }
    if (n > 32) throw new Error("invalid_signature");
    raw.set(der.subarray(p,p+n), i*32+32-n);
    p+=n;
  }
  if (p !== der.length) throw new Error("invalid_signature");
  return raw;
}
export async function verifyClaim(body, now = Date.now()) {
  const name = normalize(body.username);
  const time = body.issuedAt;
  if (!Number.isSafeInteger(time) || Math.abs(now-time) > 120000) throw new Error("expired_claim");
  const encoded = decode(body.key, 256);
  const signature = derToRaw(decode(body.signature, 128));
  const key = await crypto.subtle.importKey("spki",encoded,{name:"ECDSA",namedCurve:"P-256"},false,["verify"]);
  if (!await crypto.subtle.verify({name:"ECDSA",hash:"SHA-256"},key,signature,claimPayload(name,time))) throw new Error("invalid_signature");
  const hash = new Uint8Array(await crypto.subtle.digest("SHA-256",encoded));
  return { username:name, fingerprint:Array.from(hash,b=>b.toString(16).padStart(2,"0")).join(""), key:btoa(String.fromCharCode(...encoded)) };
}

export const SIGNAL_TTL = 120000;
export const MAX_SIGNAL_BYTES = 16384;
const fp = /^[0-9a-f]{64}$/;
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
const kinds = ["offer","answer","ice"];
export function signalPayload(body) {
  const { action, sender, recipient, session, kind, data, nonce, issuedAt } = body;
  if (!["send","poll","ack"].includes(action) || typeof sender !== "string" || !fp.test(sender) ||
      typeof nonce !== "string" || !uuid.test(nonce) || !Number.isSafeInteger(issuedAt)) throw new Error("invalid_signal");
  if (![recipient,session,kind,data].every(v=>typeof v==="string")) throw new Error("invalid_signal");
  if (action==="send") {
    if (!fp.test(recipient) || recipient===sender || !uuid.test(session) || !kinds.includes(kind) ||
        decode(data, 21848).length > MAX_SIGNAL_BYTES) throw new Error("invalid_signal");
  } else if (action==="ack") {
    if (recipient!=="" || !uuid.test(session) || kind!=="" || data!=="") throw new Error("invalid_signal");
  } else if (recipient!=="" || session!=="" || kind!=="" || data!=="") throw new Error("invalid_signal");
  return new TextEncoder().encode(["scp-signal-v1",action,sender,recipient,session,kind,data,nonce,issuedAt].join("\n"));
}
export async function verifySignal(body, publicKey, now=Date.now()) {
  const payload=signalPayload(body);
  if (Math.abs(now-body.issuedAt)>SIGNAL_TTL) throw new Error("expired_signal");
  const encoded=decode(publicKey,256);
  const digest=new Uint8Array(await crypto.subtle.digest("SHA-256",encoded));
  if (Array.from(digest,b=>b.toString(16).padStart(2,"0")).join("")!==body.sender) throw new Error("wrong_key");
  const key=await crypto.subtle.importKey("spki",encoded,{name:"ECDSA",namedCurve:"P-256"},false,["verify"]);
  if (!await crypto.subtle.verify({name:"ECDSA",hash:"SHA-256"},key,derToRaw(decode(body.signature,128)),payload)) throw new Error("invalid_signature");
  // Only protocol fields are persisted; discard extra client fields.
  return Object.fromEntries(["action","sender","recipient","session","kind","data","nonce","issuedAt","signature"].map(k=>[k,body[k]]));
}
