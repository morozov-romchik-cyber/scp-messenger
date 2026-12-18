import test from "node:test";
import assert from "node:assert/strict";
import { webcrypto, generateKeyPairSync, sign } from "node:crypto";
import { normalize, verifyClaim, claimPayload } from "../src/protocol.mjs";
if (!globalThis.crypto) globalThis.crypto=webcrypto;
test("names are case insensitive and restricted",()=>{
  assert.equal(normalize("Agent_01"),"agent_01");
  assert.throws(()=>normalize("@admin"));
  assert.throws(()=>normalize("a"));
});
test("Android-compatible DER claim signature binds name and timestamp",async()=>{
  const {publicKey,privateKey}=generateKeyPairSync("ec",{namedCurve:"prime256v1"});
  const issuedAt=Date.now();
  const key=publicKey.export({type:"spki",format:"der"}).toString("base64");
  const signature=sign("sha256",claimPayload("Agent_01",issuedAt),privateKey).toString("base64");
  const claim={username:"Agent_01",issuedAt,key,signature};
  const verified=await verifyClaim(claim,issuedAt);
  assert.equal(verified.username,"agent_01");
  assert.match(verified.fingerprint,/^[0-9a-f]{64}$/);
  await assert.rejects(verifyClaim({...claim,username:"agent_02"},issuedAt));
  await assert.rejects(verifyClaim(claim,issuedAt+121000));
});
