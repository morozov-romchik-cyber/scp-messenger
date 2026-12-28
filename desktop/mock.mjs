import {DatabaseSync} from "node:sqlite";
import {createInterface} from "node:readline";
import {verifyClaim} from "../android-directory/src/protocol.mjs";
import {initRelay,handleRelay} from "../android-directory/src/relay.mjs";
const db=new DatabaseSync(":memory:");
const sql={exec(q,...args){const s=db.prepare(q);const rows=s.columns().length?s.all(...args):(s.run(...args),[]);return {toArray:()=>rows}}};
db.exec("CREATE TABLE names(username TEXT PRIMARY KEY,fingerprint TEXT UNIQUE NOT NULL,public_key TEXT NOT NULL)");
initRelay(sql);
for await(const line of createInterface({input:process.stdin})){
 const [path,data]=JSON.parse(line);
 if(path==="/v1/claim"){
  const row=await verifyClaim(data);
  db.prepare("INSERT INTO names VALUES(?,?,?)").run(row.username,row.fingerprint,row.key);
  console.log(JSON.stringify({body:row,status:201}));
 }else if(path.startsWith("/v1/lookup?")){
  console.log(JSON.stringify({body:db.prepare("SELECT username, fingerprint, public_key AS key FROM names WHERE username=?").get(path.split("=")[1]),status:200}));
 }else console.log(JSON.stringify(await handleRelay(sql,f=>f(),data)));
}
