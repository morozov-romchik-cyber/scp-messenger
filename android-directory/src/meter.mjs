// Count only this Registry's SQL. Persist in batches to limit metering overhead.
export function metered(raw, clock=Date.now){
 raw.exec("CREATE TABLE IF NOT EXISTS registry_meter(id INTEGER PRIMARY KEY,day INTEGER,reads INTEGER,writes INTEGER,requests INTEGER)");
 let day, reads, writes, requests, pending=0;
 function refresh(){
   const today=Math.floor(clock()/86400000);
   if(today===day)return;
   const previous=raw.exec("SELECT * FROM registry_meter WHERE id=1 AND day=?",today).toArray()[0];
   reads=previous?.reads||0; writes=previous?.writes||0; requests=previous?.requests||0;
   day=today;pending=0;
 }
 function save(){
   raw.exec("INSERT OR REPLACE INTO registry_meter VALUES(1,?,?,?,?)",day,reads,writes,requests);
   pending=0;
 }
 return {
   tick(){refresh();requests++;if(++pending>=50)save()},
   usage(){refresh();save();return {reads,writes,requests,size:raw.databaseSize}},
   exec(...args){
     refresh();
     const cursor=raw.exec(...args);
     let r=0,w=0;
     function record(){
       reads+=(cursor.rowsRead??0)-r; writes+=(cursor.rowsWritten??0)-w;
       r=cursor.rowsRead??0;w=cursor.rowsWritten??0;
     }
     record();
     return {toArray(){const a=cursor.toArray();record();return a}};
   }
 };
}
